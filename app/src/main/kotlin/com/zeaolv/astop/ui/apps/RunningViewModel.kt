package com.zeaolv.astop.ui.apps

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.data.ViewPrefs
import com.zeaolv.astop.sdk.AppFilter
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppState
import com.zeaolv.astop.sdk.AppSummary
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.ExtensionState
import com.zeaolv.astop.sdk.ProcessQuery
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppStateFilter(val states: Set<AppState>?) {
    ALL(null),
    FOREGROUND(setOf(AppState.FOREGROUND)),
    BACKGROUND(setOf(AppState.BACKGROUND)),
    FROZEN(setOf(AppState.FROZEN)),
}

/** 进程扩展的单应用指标；[cached] 为 AMS 的"全部进程缓存"标志。 */
@Immutable
data class AppMetrics(
    val procCount: Int,
    val pssKb: Long,
    val cpuPercent: Float,
    val cached: Boolean,
)

/** 内存扩展的单应用回收累计：[full]、[anon]、[file] 为各类回收次数，[freedBytes] 为累计释放量。 */
@Immutable
data class ReclaimSummary(val full: Int, val anon: Int, val file: Int, val freedBytes: Long)

/**
 * 核心摘要 + 各扩展的附加数据。
 *
 * @param netRxBps 下载速率（字节 / 秒）；为 0 或未知时为 null。
 * @param netTxBps 上传速率（字节 / 秒）；为 0 或未知时为 null。
 */
@Immutable
data class RunningApp(
    val summary: AppSummary,
    val metrics: AppMetrics?,
    val reclaim: ReclaimSummary?,
    val netRxBps: Long?,
    val netTxBps: Long? = null,
) {
    val key: AppKey
        get() = summary.key
}

/** [apps] 只按范围过滤、不按状态筛选：状态筛选与分组在界面侧做，各段计数才准确。 */
@Immutable
data class RunningUiState(
    val scope: AppScope = AppScope.THIRD_PARTY,
    val stateFilter: AppStateFilter = AppStateFilter.ALL,
    val apps: List<RunningApp> = emptyList(),
    /** 进程扩展运行时才有内存 / CPU 药丸与"未缓存 / 缓存中"分组。 */
    val processExtRunning: Boolean = false,
    val loading: Boolean = true,
    val daemonUnreachable: Boolean = false,
    val message: UiMessage? = null,
) {
    fun countOf(filter: AppStateFilter): Int =
        if (filter.states == null) apps.size else apps.count { it.summary.state in filter.states }
}

/**
 * - 只取运行中的应用，一次取完全部页（数量有限）；
 * - 页面可见期间 [silentRefresh] 每 5 秒刷新应用状态与进程扩展指标（含 AMS cached 标志）；
 * - 内存扩展运行时按应用读取回收累计，节流为每 [RECLAIM_INTERVAL_MS] 一轮；
 * - "系统"范围在本地过滤（`AppFilter` 只有"是否包含系统应用"）。
 */
class RunningViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val viewPrefs: ViewPrefs = ViewPrefs(),
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : CoreViewModel(bus) {

    private val initialScope = viewPrefs.runningScope.value
    private val cachedInitial = cache.getRunning(initialScope)?.value
    private val _state =
        MutableStateFlow(
            if (cachedInitial != null) {
                RunningUiState(scope = initialScope, apps = cachedInitial, loading = false)
            } else {
                RunningUiState(scope = initialScope)
            }
        )
    val uiState: StateFlow<RunningUiState> = _state.asStateFlow()

    /** 通道 C 共享内存实时推送是否激活（激活时界面免 5s 轮询）。 */
    val liveShmActive: StateFlow<Boolean> = client.status.liveShmActive

    private var summaries: List<AppSummary> = emptyList()
    private var lastShmRunning: List<AppSummary>? = null
    private var metrics: Map<AppKey, AppMetrics> = emptyMap()
    private var reclaims: Map<AppKey, ReclaimSummary> = emptyMap()
    private var memoryExtRunning = false
    private var lastReclaimAt = 0L

    private var loadJob: Job? = null
    private var metricsJob: Job? = null
    private var reclaimJob: Job? = null

    init {
        // SHM 未激活时走首屏 RPC 加载；激活时由界面在 STARTED 调用 observeLiveWhileStarted 填充
        if (!liveShmActive.value) {
            reload(silent = cachedInitial != null)
        }
        viewModelScope.launch {
            client.extensions.installed.collect { list ->
                fun running(id: String) = list.any {
                    it.id.removePrefix("x.") == id && it.state == ExtensionState.RUNNING
                }
                val processRunning = running("process")
                val wasProcess = _state.value.processExtRunning
                memoryExtRunning = running("memory")
                if (!processRunning) metrics = emptyMap()
                if (!memoryExtRunning) reclaims = emptyMap()
                _state.update { it.copy(processExtRunning = processRunning) }
                if (summaries.isNotEmpty()) publish()
                if (processRunning && !wasProcess) refreshMetrics()
                if (memoryExtRunning) refreshReclaims(force = true)
            }
        }
    }

    /**
     * STARTED 期间挂载通道 C 的运行应用流：切后台或息屏时协程取消并退订 `Topic.SHM_DIRTY`，守护进程后台不再写入、不再 1Hz 采样；
     * 收到全量快照后按当前范围筛选并缓存，切换范围免 `apps.list` RPC。
     */
    suspend fun observeLiveWhileStarted() {
        try {
            client.status.liveRunningApps.collect { allRunning ->
                lastShmRunning = allRunning
                applyScopeFrom(allRunning)
                _state.update { it.copy(loading = false, daemonUnreachable = false) }
                publish()
                refreshReclaims(force = false)
            }
        } finally {
            lastShmRunning = null
        }
    }

    private fun applyScopeFrom(allRunning: List<AppSummary>) {
        summaries =
            when (_state.value.scope) {
                AppScope.THIRD_PARTY -> allRunning.filter { !it.system }
                AppScope.SYSTEM -> allRunning.filter { it.system }
                AppScope.ALL -> allRunning
            }
    }

    fun setScope(scope: AppScope) {
        if (scope == _state.value.scope) return
        viewPrefs.setRunningScope(scope)
        val cachedScope = cache.getRunning(scope)?.value
        _state.update {
            if (cachedScope != null && lastShmRunning == null) {
                it.copy(scope = scope, apps = cachedScope, loading = false)
            } else {
                it.copy(scope = scope)
            }
        }
        val cached = lastShmRunning
        if (liveShmActive.value && cached != null) {
            applyScopeFrom(cached)
            publish()
            refreshReclaims(force = false)
        } else {
            reload(silent = cachedScope != null)
        }
    }

    fun setStateFilter(filter: AppStateFilter) {
        if (filter == _state.value.stateFilter) return
        _state.update { it.copy(stateFilter = filter) } // 纯本地筛选，不重新加载
    }

    fun refresh() = reload(silent = false)

    /** 回到前台与定时的静默刷新；通道 C 激活时只刷扩展指标，免重复分页拉 `apps.list`。 */
    fun silentRefresh() {
        refreshMetrics()
        refreshReclaims(force = false)
        if (liveShmActive.value) return
        if (_state.value.loading) {
            if (loadJob?.isActive != true) reload(silent = false)
            return
        }
        reload(silent = true)
    }

    /** 仅刷新扩展指标与回收累计（SHM 激活后的低频补刷）。 */
    fun silentRefreshExtensions() {
        refreshMetrics()
        refreshReclaims(force = false)
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private fun reload(silent: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (!silent) _state.update { it.copy(loading = true) }
            val scope = _state.value.scope
            coreCatching { fetch(scope) }
                .onSuccess { list ->
                    summaries = list
                    _state.update { it.copy(loading = false, daemonUnreachable = false) }
                    publish()
                    refreshReclaims(force = false)
                }
                .onFailure { e ->
                    val unreachable = e is CoreException.DaemonUnreachable
                    val msg = if (unreachable) null else messageOf(e)
                    if (unreachable) summaries = emptyList()
                    _state.update {
                        it.copy(loading = false, daemonUnreachable = unreachable, message = msg)
                    }
                    publish()
                }
        }
    }

    private suspend fun fetch(scope: AppScope): List<AppSummary> {
        val filter =
            AppFilter(
                states = RUNNING_STATES,
                includeSystem = scope != AppScope.THIRD_PARTY,
            )
        val all = ArrayList<AppSummary>()
        var cursor: String? = null
        var pages = 0
        do {
            val page = client.apps.list(filter, cursor, MAX_LIMIT)
            cursor = page.nextCursor
            pages++
            all += page.items.filter { scope != AppScope.SYSTEM || it.system }
        } while (cursor != null && pages < MAX_PAGES)
        return all
    }

    /** 按 [AppKey] 合并进程扩展的整机聚合；失败时保留旧值，不打扰用户。 */
    private fun refreshMetrics() {
        if (!_state.value.processExtRunning) return
        if (metricsJob?.isActive == true) return
        metricsJob = viewModelScope.launch {
            coreCatching { client.extensions.process.list(ProcessQuery(includeAms = true)) }
                .onSuccess { list ->
                    if (!_state.value.processExtRunning) return@onSuccess
                    metrics =
                        list.apps.associate {
                            it.key to
                                AppMetrics(
                                    it.total.procCount,
                                    it.total.pssKb,
                                    it.total.cpuPercent,
                                    it.cached,
                                )
                        }
                    publish()
                }
        }
    }

    /** 单次 `x.memory.apps_stats` RPC 批量读取回收累计，节流；失败时保留旧值。 */
    private fun refreshReclaims(force: Boolean) {
        if (!memoryExtRunning || summaries.isEmpty()) return
        if (reclaimJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!force && now - lastReclaimAt < RECLAIM_INTERVAL_MS) return
        lastReclaimAt = now
        val keys = summaries.take(RECLAIM_MAX_APPS).map { it.key }
        reclaimJob = viewModelScope.launch {
            coreCatching { client.extensions.memory.appsStats(keys) }
                .onSuccess { map ->
                    if (!memoryExtRunning) return@onSuccess
                    val next = HashMap<AppKey, ReclaimSummary>(map.size * 2 + 1)
                    for ((key, s) in map) {
                        if (s.fullCount + s.anonCount + s.fileCount > 0 || s.freedBytes > 0) {
                            next[key] =
                                ReclaimSummary(s.fullCount, s.anonCount, s.fileCount, s.freedBytes)
                        }
                    }
                    reclaims = next
                    publish()
                }
        }
    }

    /** 核心每 5 秒采样；冻结或无流量时为 0，此时不显示药丸。 */
    private fun netRxBpsOf(app: AppSummary): Long? = app.netRxBps.takeIf { it > 0 }

    private fun netTxBpsOf(app: AppSummary): Long? = app.netTxBps.takeIf { it > 0 }

    private fun publish() {
        val rows = summaries.map {
            RunningApp(it, metrics[it.key], reclaims[it.key], netRxBpsOf(it), netTxBpsOf(it))
        }
        cache.putRunning(_state.value.scope, rows)
        _state.update { cur -> if (cur.apps == rows) cur else cur.copy(apps = rows) }
    }

    private companion object {
        val RUNNING_STATES = setOf(AppState.FOREGROUND, AppState.BACKGROUND, AppState.FROZEN)
        const val MAX_LIMIT = 200
        const val MAX_PAGES = 50
        const val RECLAIM_INTERVAL_MS = 15_000L
        const val RECLAIM_MAX_APPS = 60
    }
}
