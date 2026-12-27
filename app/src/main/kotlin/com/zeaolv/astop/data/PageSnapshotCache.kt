package com.zeaolv.astop.data

import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppMemory
import com.zeaolv.astop.sdk.ButlerRecord
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.ExtensionState
import com.zeaolv.astop.sdk.HealthLevel
import com.zeaolv.astop.sdk.MemorySettingsInfo
import com.zeaolv.astop.sdk.MemoryStatus
import com.zeaolv.astop.sdk.Page
import com.zeaolv.astop.sdk.PowerPoint
import com.zeaolv.astop.sdk.PowerSessionDetail
import com.zeaolv.astop.sdk.PowerStatus
import com.zeaolv.astop.sdk.ProcessAppSnapshot
import com.zeaolv.astop.sdk.ProcessList
import com.zeaolv.astop.sdk.RankingKind
import com.zeaolv.astop.sdk.TimelineEntry
import com.zeaolv.astop.sdk.WakeStats
import com.zeaolv.astop.sdk.WakeStatus
import com.zeaolv.astop.sdk.ZramPoint
import com.zeaolv.astop.sdk.ZramStatus
import com.zeaolv.astop.ui.apps.AppScope
import com.zeaolv.astop.ui.apps.ConfigApp
import com.zeaolv.astop.ui.apps.RunningApp
import com.zeaolv.astop.ui.ext.wakechain.WakeHomeApp
import com.zeaolv.astop.ui.usage.UsageData
import com.zeaolv.astop.ui.usage.UsageRange
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 带单调时间戳的缓存条目，用于 Stale-While-Revalidate 与短新鲜窗口判定。 */
data class CachedEntry<T>(val value: T, val updatedAtMs: Long)

data class ZramSnapshot(val status: ZramStatus, val points: List<ZramPoint>)

data class PowerHomeSnapshot(
    val status: PowerStatus,
    val session: PowerSessionDetail?,
    val points: List<PowerPoint>,
)

data class WakeChainHomeSnapshot(
    val status: WakeStatus,
    val today: WakeStats?,
    val apps: List<WakeHomeApp>,
)

data class EventsSnapshot(val raw: List<TimelineEntry>, val nextCursor: String?)

data class UsageSnapshot(val data: UsageData, val pending: Boolean)

data class UsageCacheKey(
    val range: UsageRange,
    val excludeLauncher: Boolean,
    val rankingKind: RankingKind,
)

/**
 * 应用级页面快照缓存（纯内存，不落盘）。
 * - 实时页（内存 / 进程 / 运行中）：重进 0ms 立即展示上次快照并马上静默刷新；
 * - 配置 / 统计页（应用配置 / 内存设置 / 耗电 / 唤醒链 / 事件 / 使用统计）：重进 0ms 秒显，3–5s 短新鲜窗口内免重复全量拉取；
 * - 写操作、守护进程断连重建或对应扩展状态切换时精准失效。
 */
class PageSnapshotCache(private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L }) {
    // ---- 实时页 ----
    @Volatile
    var memoryStatus: CachedEntry<MemoryStatus>? = null
        private set

    @Volatile
    var zram: CachedEntry<ZramSnapshot>? = null
        private set

    @Volatile
    var processHome: CachedEntry<ProcessList>? = null
        private set

    private val runningByScope = ConcurrentHashMap<AppScope, CachedEntry<List<RunningApp>>>()

    // ---- 进程 / 内存子页 ----
    private val processApps = ConcurrentHashMap<AppKey, CachedEntry<ProcessAppSnapshot>>()
    private val memoryApps = ConcurrentHashMap<AppKey, CachedEntry<AppMemory>>()
    private val butlerHistories = ConcurrentHashMap<String, CachedEntry<Page<ButlerRecord>>>()

    // ---- 配置 / 统计页 ----
    @Volatile
    var memorySettings: CachedEntry<MemorySettingsInfo>? = null
        private set

    @Volatile
    var appConfigList: CachedEntry<List<ConfigApp>>? = null
        private set

    private val powerHomes = ConcurrentHashMap<Long, CachedEntry<PowerHomeSnapshot>>()

    @Volatile
    var wakeChainHome: CachedEntry<WakeChainHomeSnapshot>? = null
        private set

    private val eventsFirstPages = ConcurrentHashMap<String, CachedEntry<EventsSnapshot>>()
    private val usageSnapshots = ConcurrentHashMap<UsageCacheKey, CachedEntry<UsageSnapshot>>()

    fun isFresh(entry: CachedEntry<*>?, ttlMs: Long): Boolean {
        if (entry == null) return false
        val age = nowMs() - entry.updatedAtMs
        return age in 0..ttlMs
    }

    // ---- 内存扩展 ----

    fun putMemoryStatus(value: MemoryStatus) {
        memoryStatus = CachedEntry(value, nowMs())
    }

    fun putZram(status: ZramStatus, points: List<ZramPoint>) {
        zram = CachedEntry(ZramSnapshot(status, points), nowMs())
    }

    fun putMemorySettings(value: MemorySettingsInfo) {
        memorySettings = CachedEntry(value, nowMs())
    }

    fun getButlerHistory(key: AppKey?): CachedEntry<Page<ButlerRecord>>? =
        butlerHistories[historyKey(key)]

    fun putButlerHistory(key: AppKey?, page: Page<ButlerRecord>) {
        trimIfNeeded(butlerHistories, MAX_SUB_ENTRIES)
        butlerHistories[historyKey(key)] = CachedEntry(page, nowMs())
    }

    fun getMemoryApp(key: AppKey): CachedEntry<AppMemory>? = memoryApps[key]

    fun putMemoryApp(key: AppKey, value: AppMemory) {
        trimIfNeeded(memoryApps, MAX_SUB_ENTRIES)
        memoryApps[key] = CachedEntry(value, nowMs())
    }

    fun invalidateMemory() {
        memoryStatus = null
        zram = null
        memorySettings = null
        butlerHistories.clear()
        memoryApps.clear()
    }

    fun invalidateMemoryButler() {
        memoryStatus = null
        butlerHistories.clear()
        memoryApps.clear()
    }

    fun invalidateMemoryApp(key: AppKey) {
        memoryApps.remove(key)
        butlerHistories.remove(historyKey(key))
        butlerHistories.remove(historyKey(null))
    }

    // ---- 进程扩展 ----

    fun putProcessHome(list: ProcessList) {
        processHome = CachedEntry(list, nowMs())
    }

    fun getProcessApp(key: AppKey): CachedEntry<ProcessAppSnapshot>? = processApps[key]

    fun putProcessApp(key: AppKey, snapshot: ProcessAppSnapshot) {
        trimIfNeeded(processApps, MAX_SUB_ENTRIES)
        processApps[key] = CachedEntry(snapshot, nowMs())
    }

    fun invalidateProcess() {
        processHome = null
        processApps.clear()
    }

    // ---- 运行中 & 应用配置 ----

    fun getRunning(scope: AppScope): CachedEntry<List<RunningApp>>? = runningByScope[scope]

    fun putRunning(scope: AppScope, apps: List<RunningApp>) {
        runningByScope[scope] = CachedEntry(apps, nowMs())
    }

    fun invalidateRunning() {
        runningByScope.clear()
    }

    fun putAppConfigList(apps: List<ConfigApp>) {
        appConfigList = CachedEntry(apps, nowMs())
    }

    fun invalidateAppConfigList() {
        appConfigList = null
    }

    // ---- 耗电 ----

    fun getPowerHome(selectedId: Long): CachedEntry<PowerHomeSnapshot>? = powerHomes[selectedId]

    fun putPowerHome(selectedId: Long, snapshot: PowerHomeSnapshot) {
        trimIfNeeded(powerHomes, MAX_POWER_SESSIONS)
        powerHomes[selectedId] = CachedEntry(snapshot, nowMs())
    }

    fun invalidatePower() {
        powerHomes.clear()
    }

    // ---- 唤醒链 ----

    fun putWakeChainHome(snapshot: WakeChainHomeSnapshot) {
        wakeChainHome = CachedEntry(snapshot, nowMs())
    }

    fun invalidateWakeChain() {
        wakeChainHome = null
    }

    // ---- 事件 ----

    fun getEvents(app: AppKey?): CachedEntry<EventsSnapshot>? = eventsFirstPages[historyKey(app)]

    fun putEvents(app: AppKey?, snapshot: EventsSnapshot) {
        trimIfNeeded(eventsFirstPages, MAX_SUB_ENTRIES)
        eventsFirstPages[historyKey(app)] = CachedEntry(snapshot, nowMs())
    }

    fun invalidateEvents() {
        eventsFirstPages.clear()
    }

    // ---- 使用统计 ----

    fun getUsage(key: UsageCacheKey): CachedEntry<UsageSnapshot>? = usageSnapshots[key]

    fun putUsage(key: UsageCacheKey, snapshot: UsageSnapshot) {
        trimIfNeeded(usageSnapshots, MAX_USAGE_ENTRIES)
        usageSnapshots[key] = CachedEntry(snapshot, nowMs())
    }

    private val deletions = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val usageDeleted = deletions.asSharedFlow()

    fun onUsageDeleted() {
        invalidateUsage()
        deletions.tryEmit(Unit)
    }

    private fun invalidateUsage() {
        usageSnapshots.clear()
    }

    fun clearAll() {
        invalidateMemory()
        invalidateProcess()
        invalidateRunning()
        invalidateAppConfigList()
        invalidatePower()
        invalidateWakeChain()
        invalidateEvents()
        invalidateUsage()
    }

    /** 监听守护进程连接级别与扩展状态变化，断连 / 重启时精准失效对应缓存。 */
    fun attachLifecycleInvalidation(client: CoreClient, scope: CoroutineScope) {
        scope.launch {
            var prevLevel: HealthLevel? = null
            client.status.core
                .map { it.daemon.level }
                .distinctUntilChanged()
                .collect { level ->
                    if (
                        prevLevel != null &&
                            (level == HealthLevel.DOWN || prevLevel == HealthLevel.DOWN)
                    ) {
                        clearAll()
                    }
                    prevLevel = level
                }
        }
        scope.launch {
            var prevExtStates: Map<String, ExtensionState>? = null
            client.extensions.installed
                .map { list -> list.associate { it.id.removePrefix("x.") to it.state } }
                .distinctUntilChanged()
                .collect { states ->
                    val prev = prevExtStates
                    if (prev != null) {
                        val changed = (prev.keys + states.keys).filter { prev[it] != states[it] }
                        for (id in changed) {
                            when (id) {
                                "memory" -> invalidateMemory()
                                "process" -> invalidateProcess()
                                "power" -> invalidatePower()
                                "wakechain" -> invalidateWakeChain()
                            }
                        }
                    }
                    prevExtStates = states
                }
        }
    }

    private fun historyKey(key: AppKey?): String =
        if (key == null) GLOBAL_KEY else "${key.userId}:${key.packageName}"

    private fun <K, V> trimIfNeeded(map: ConcurrentHashMap<K, V>, max: Int) {
        if (map.size >= max) map.clear()
    }

    companion object {
        private const val GLOBAL_KEY = "__global__"
        private const val MAX_SUB_ENTRIES = 24
        private const val MAX_POWER_SESSIONS = 8
        private const val MAX_USAGE_ENTRIES = 16

        /** 配置与统计页的短新鲜窗口（毫秒）。 */
        const val CONFIG_FRESH_MS = 5_000L
        const val WAKECHAIN_FRESH_MS = 4_000L
        const val EVENTS_FRESH_MS = 4_000L
    }
}
