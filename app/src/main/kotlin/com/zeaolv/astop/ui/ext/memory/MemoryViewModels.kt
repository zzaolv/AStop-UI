package com.zeaolv.astop.ui.ext.memory

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppMemory
import com.zeaolv.astop.sdk.ButlerCycle
import com.zeaolv.astop.sdk.ButlerRecord
import com.zeaolv.astop.sdk.ButlerSettings
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.DeviceMetrics
import com.zeaolv.astop.sdk.MemoryAppPolicy
import com.zeaolv.astop.sdk.MemorySettings
import com.zeaolv.astop.sdk.MemorySettingsInfo
import com.zeaolv.astop.sdk.MemoryStatus
import com.zeaolv.astop.sdk.ZramPoint
import com.zeaolv.astop.sdk.ZramSettings
import com.zeaolv.astop.sdk.ZramStatus
import com.zeaolv.astop.ui.common.AppDispatchers
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class MemoryHomeState(
    val status: MemoryStatus? = null,
    val loading: Boolean = true,
    /** 最近一次读取失败（已有旧数据时提示"数据可能已过期"）。 */
    val failed: Boolean = false,
    val running: Boolean = false,
    val lastRun: ButlerCycle? = null,
    val message: UiMessage? = null,
)

/** 内存管理主页；页面可见期间由界面定时调用 [refresh]。 */
class MemoryHomeViewModel(
    client: CoreClient,
    bus: AppEventBus,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : CoreViewModel(bus) {
    private val memory = client.extensions.memory
    private val _state =
        MutableStateFlow(
            cache.memoryStatus?.value?.let { MemoryHomeState(status = it, loading = false) }
                ?: MemoryHomeState()
        )
    val uiState: StateFlow<MemoryHomeState> = _state.asStateFlow()
    val liveShmActive: StateFlow<Boolean> = client.status.liveShmActive
    val liveMetrics: Flow<DeviceMetrics> = client.status.metrics
    private var job: Job? = null

    init {
        refresh()
    }

    /** 通道 C 的设备指标增量补丁：实时刷新内存 / Swap 读数，省去高频 `x.memory.status` RPC。 */
    fun patchLiveMetrics(m: DeviceMetrics) {
        var patched: MemoryStatus? = null
        _state.update { s ->
            val cur = s.status ?: return@update s
            if (
                cur.usedPercent == m.memoryUsedPercent &&
                    cur.memTotalKb == m.memTotalKb &&
                    cur.memAvailableKb == m.memAvailableKb &&
                    cur.swapTotalKb == m.swapTotalKb &&
                    cur.swapFreeKb == m.swapFreeKb
            ) {
                return@update s
            }
            val next =
                cur.copy(
                    usedPercent = m.memoryUsedPercent,
                    memTotalKb = m.memTotalKb,
                    memAvailableKb = m.memAvailableKb,
                    swapTotalKb = m.swapTotalKb,
                    swapFreeKb = m.swapFreeKb,
                )
            patched = next
            s.copy(status = next)
        }
        patched?.let { cache.putMemoryStatus(it) }
    }

    fun refresh() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            coreCatching { memory.status() }
                .onSuccess { s ->
                    cache.putMemoryStatus(s)
                    _state.update { cur ->
                        if (cur.status == s && !cur.loading && !cur.failed) cur
                        else cur.copy(status = s, loading = false, failed = false)
                    }
                }
                .onFailure { _state.update { it.copy(loading = false, failed = true) } }
        }
    }

    fun runOnce() {
        if (_state.value.running) return
        viewModelScope.launch {
            _state.update { it.copy(running = true) }
            coreCatching { memory.runButlerOnce(null) }
                .onSuccess { c ->
                    cache.invalidateMemoryButler()
                    _state.update { it.copy(lastRun = c) }
                }
                .onFailure { e -> _state.update { it.copy(message = messageOf(e)) } }
            _state.update { it.copy(running = false) }
            job?.cancel()
            refresh()
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

// 设置：全局管家设置与 ZRAM 设置共用一个草稿模型

@Immutable
data class MemorySettingsState(
    /** 扩展规整后的生效值与参考信息。 */
    val info: MemorySettingsInfo? = null,
    val draft: MemorySettings = MemorySettings(),
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val saving: Boolean = false,
    /** 上次保存时扩展夹取了某些值：提示用户，确认后清除。 */
    val adjusted: Boolean = false,
    /** 已保存的算法 / 容量改动在等待合适时机重建。 */
    val zramPending: Boolean = false,
    val message: UiMessage? = null,
) {
    val saved: MemorySettings?
        get() = info?.settings

    val dirty: Boolean
        get() = info != null && draft != info.settings

    val valid: Boolean
        get() = info == null || isSettingsValid(info, draft)

    val canSave: Boolean
        get() = dirty && valid && !saving

    val rebuildOnSave: Boolean
        get() = info != null && triggersZramRebuild(info.settings, draft)
}

/** 全局内存管理与 ZRAM 设置的 ViewModel：本地草稿 + 整体保存，保存后用规整结果回显，夹取时提示。两个页面各持有一个实例，只改自己的部分。 */
class MemorySettingsViewModel(
    client: CoreClient,
    bus: AppEventBus,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : CoreViewModel(bus) {
    private val memory = client.extensions.memory
    private val _state =
        MutableStateFlow(
            cache.memorySettings
                ?.takeIf { cache.isFresh(it, PageSnapshotCache.CONFIG_FRESH_MS) }
                ?.value
                ?.let {
                    MemorySettingsState(info = it, draft = it.settings, loading = false)
                } ?: MemorySettingsState()
        )
    val uiState: StateFlow<MemorySettingsState> = _state.asStateFlow()
    private var zramJob: Job? = null

    init {
        if (_state.value.info == null) load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            coreCatching { memory.settings(false) }
                .onSuccess { info ->
                    cache.putMemorySettings(info)
                    _state.value =
                        MemorySettingsState(
                            info = info,
                            draft = info.settings,
                            loading = false,
                            zramPending = _state.value.zramPending,
                        )
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(loading = false, loadFailed = true, message = messageOf(e))
                    }
                }
        }
    }

    fun edit(transform: (MemorySettings) -> MemorySettings) = _state.update {
        if (it.info == null) it else it.copy(draft = transform(it.draft))
    }

    fun editButler(transform: (ButlerSettings) -> ButlerSettings) = edit {
        it.copy(butler = transform(it.butler))
    }

    fun editZram(transform: (ZramSettings) -> ZramSettings) = edit {
        it.copy(zram = transform(it.zram))
    }

    fun discard() = _state.update { s -> s.info?.let { s.copy(draft = it.settings) } ?: s }

    /** 恢复全局管家部分的默认值（仍需保存）。 */
    fun resetButlerDefaults() = _state.update { s ->
        val d = s.info?.defaults ?: return@update s
        s.copy(draft = s.draft.copy(butler = d.butler, mglruTune = d.mglruTune))
    }

    /** 恢复 ZRAM 部分的默认值（仍需保存）。 */
    fun resetZramDefaults() = _state.update { s ->
        val d = s.info?.defaults ?: return@update s
        s.copy(draft = s.draft.copy(zram = d.zram, vendorProps = d.vendorProps))
    }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        val draft = s.draft
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            coreCatching { memory.updateSettings(draft) }
                .onSuccess { info ->
                    cache.putMemorySettings(info)
                    cache.invalidateMemoryButler()
                    _state.update {
                        it.copy(
                            info = info,
                            draft = info.settings,
                            adjusted = info.settings != draft,
                            message = UiMessage(R.string.ext_memory_saved),
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(message = messageOf(e)) } }
            _state.update { it.copy(saving = false) }
            refreshZram()
        }
    }

    /** 轻量刷新内核当前算法与等待重建标志；不动草稿、已保存设置与提示，失败静默。 */
    fun refreshZram() {
        if (zramJob?.isActive == true) return
        zramJob = viewModelScope.launch {
            coreCatching { memory.zramStatus(1) }
                .onSuccess { status ->
                    val c = status.controller
                    val before = _state.value.info
                    _state.update { s ->
                        val info = s.info ?: return@update s
                        val algo = c.kernelAlgorithm.ifEmpty { info.currentAlgorithm }
                        if (algo == info.currentAlgorithm && c.pendingRebuild == s.zramPending) {
                            s
                        } else {
                            s.copy(
                                info = info.copy(currentAlgorithm = algo),
                                zramPending = c.pendingRebuild,
                            )
                        }
                    }
                    _state.value.info?.takeIf { it != before }?.let { cache.putMemorySettings(it) }
                }
        }
    }

    fun dismissAdjusted() = _state.update { it.copy(adjusted = false) }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Immutable
data class ButlerHistoryState(
    val items: List<ButlerRecord> = emptyList(),
    val loading: Boolean = true,
    val end: Boolean = false,
    val message: UiMessage? = null,
)

/** 管家历史（按时间倒序分页）；[key] 不为空时只看该应用。 */
class ButlerHistoryViewModel(
    client: CoreClient,
    bus: AppEventBus,
    private val key: AppKey?,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : CoreViewModel(bus) {
    private val memory = client.extensions.memory
    private val cachedFirst = cache.getButlerHistory(key)
    private val _state =
        MutableStateFlow(
            cachedFirst?.value?.let { page ->
                ButlerHistoryState(
                    items = page.items,
                    loading = false,
                    end = page.nextCursor == null,
                )
            } ?: ButlerHistoryState()
        )
    val uiState: StateFlow<ButlerHistoryState> = _state.asStateFlow()
    private var cursor: String? = cachedFirst?.value?.nextCursor
    private var job: Job? = null

    init {
        if (cachedFirst == null) {
            loadMore()
        } else if (!cache.isFresh(cachedFirst, PageSnapshotCache.CONFIG_FRESH_MS)) {
            refreshFirstPageSilently()
        }
    }

    private fun refreshFirstPageSilently() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            coreCatching { memory.butlerHistory(null, PAGE_SIZE, key) }
                .onSuccess { page ->
                    cache.putButlerHistory(key, page)
                    cursor = page.nextCursor
                    _state.update { cur ->
                        if (cur.items == page.items && cur.end == (page.nextCursor == null)) cur
                        else
                            cur.copy(
                                items = page.items,
                                end = page.nextCursor == null,
                                loading = false,
                            )
                    }
                }
        }
    }

    fun loadMore() {
        if (job?.isActive == true || _state.value.end) return
        val requestedCursor = cursor
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            coreCatching { memory.butlerHistory(requestedCursor, PAGE_SIZE, key) }
                .onSuccess { page ->
                    if (requestedCursor == null) cache.putButlerHistory(key, page)
                    cursor = page.nextCursor
                    _state.update {
                        it.copy(
                            items =
                                if (requestedCursor == null) page.items else it.items + page.items,
                            end = page.nextCursor == null,
                            loading = false,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update { it.copy(loading = false, message = messageOf(e)) }
                }
        }
    }

    fun refresh() {
        job?.cancel()
        cursor = null
        _state.value = ButlerHistoryState()
        loadMore()
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    private companion object {
        const val PAGE_SIZE = 30
    }
}

@Immutable
data class ZramState(
    val status: ZramStatus? = null,
    val points: List<ZramPoint> = emptyList(),
    val loading: Boolean = true,
    val stale: Boolean = false,
    val message: UiMessage? = null,
)

/** ZRAM 详情：界面可见期间定时调用 [refresh]；状态每次取，趋势点每 5 次取一次增量，仅保留约 1 小时。 */
class ZramViewModel(
    client: CoreClient,
    bus: AppEventBus,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : CoreViewModel(bus) {
    private val memory = client.extensions.memory
    private val _state =
        MutableStateFlow(
            cache.zram?.value?.let { snap ->
                ZramState(status = snap.status, points = snap.points, loading = false)
            } ?: ZramState()
        )
    val uiState: StateFlow<ZramState> = _state.asStateFlow()
    private var job: Job? = null
    private var tick = 0

    fun refresh() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            val withHistory = tick % HISTORY_EVERY == 0
            tick++
            val since = if (withHistory) _state.value.points.lastOrNull()?.time else null
            coreCatching {
                coroutineScope {
                    val statusDeferred = async { memory.zramStatus(APP_LIMIT) }
                    val historyDeferred =
                        if (withHistory) async { memory.zramHistory(since) } else null
                    statusDeferred.await() to (historyDeferred?.await() ?: emptyList())
                }
            }
                .onSuccess { (status, fresh) ->
                    val existing = _state.value.points
                    val kept =
                        if (fresh.isEmpty()) {
                            existing
                        } else {
                            withContext(AppDispatchers.compute) {
                                val merged = (existing + fresh).distinctBy { it.time }
                                val last = merged.lastOrNull()?.time
                                if (last == null) merged
                                else merged.filter { it.time >= last.minusSeconds(WINDOW_SEC) }
                            }
                        }
                    cache.putZram(status, kept)
                    _state.update { s ->
                        if (s.status == status && s.points == kept && !s.loading && !s.stale) s
                        else s.copy(status = status, points = kept, loading = false, stale = false)
                    }
                }
                .onFailure { _state.update { it.copy(loading = false, stale = true) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    private companion object {
        const val APP_LIMIT = 20
        const val HISTORY_EVERY = 5
        const val WINDOW_SEC = 3_600L
    }
}

@Immutable
data class MemoryAppState(
    val data: AppMemory? = null,
    val loading: Boolean = true,
    val failed: Boolean = false,
    val saving: Boolean = false,
    val running: Boolean = false,
    val lastRun: ButlerCycle? = null,
    val message: UiMessage? = null,
)

class MemoryAppViewModel(
    client: CoreClient,
    bus: AppEventBus,
    private val key: AppKey,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : CoreViewModel(bus) {
    private val memory = client.extensions.memory
    private val _state =
        MutableStateFlow(
            cache.getMemoryApp(key)?.value?.let { MemoryAppState(data = it, loading = false) }
                ?: MemoryAppState()
        )
    val uiState: StateFlow<MemoryAppState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            coreCatching { memory.appMemory(key, RECENT_LIMIT) }
                .onSuccess { d ->
                    cache.putMemoryApp(key, d)
                    _state.update { cur ->
                        if (cur.data == d && !cur.loading && !cur.failed) cur
                        else cur.copy(data = d, loading = false, failed = false)
                    }
                }
                .onFailure { _state.update { it.copy(loading = false, failed = true) } }
        }
    }

    /** 基于当前策略修改后写回，成功后重读（生效值会变）。 */
    fun updatePolicy(transform: (MemoryAppPolicy) -> MemoryAppPolicy) {
        val current = _state.value.data?.policy ?: return
        if (_state.value.saving) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            coreCatching { memory.setAppPolicy(key, transform(current)) }
                .onSuccess {
                    cache.invalidateMemoryApp(key)
                    load()
                }
                .onFailure { e -> _state.update { it.copy(message = messageOf(e)) } }
            _state.update { it.copy(saving = false) }
        }
    }

    /** 忽略后台时长与冷却。 */
    fun runOnce() {
        if (_state.value.running) return
        viewModelScope.launch {
            _state.update { it.copy(running = true) }
            coreCatching { memory.runButlerOnce(key) }
                .onSuccess { c ->
                    cache.invalidateMemoryApp(key)
                    cache.invalidateMemoryButler()
                    _state.update { it.copy(lastRun = c) }
                }
                .onFailure { e -> _state.update { it.copy(message = messageOf(e)) } }
            _state.update { it.copy(running = false) }
            load()
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    /** 「立即整理」的结果提示已显示。 */
    fun lastRunShown() = _state.update { it.copy(lastRun = null) }

    private companion object {
        const val RECENT_LIMIT = 5
    }
}
