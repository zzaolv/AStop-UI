package com.zeaolv.astop.ui.ext.process

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.AppInfoSource
import com.zeaolv.astop.data.NoAppInfo
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.ProcessApp
import com.zeaolv.astop.sdk.ProcessList
import com.zeaolv.astop.sdk.ProcessQuery
import com.zeaolv.astop.sdk.ProcessSample
import com.zeaolv.astop.sdk.ProcessSort
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ProcessFilter {
    APPS,
    NATIVE,
    ALL,
}

/**
 * @param list 已按 [query]、[filter]、[sort] 处理好的列表，可直接展示；汇总字段仍是整机的。
 * @param expanded 已展开子进程的应用组。
 * @param notice 持续提示（守护进程不可达、扩展未运行等），此时列表为空。
 * @param message 一次性提示，底部短暂显示。
 */
@Immutable
data class ProcessHomeState(
    val query: String = "",
    val filter: ProcessFilter = ProcessFilter.ALL,
    val sort: ProcessSort = ProcessSort.CPU,
    val list: ProcessList? = null,
    val expanded: Set<AppKey> = emptySet(),
    val loading: Boolean = true,
    val notice: UiMessage? = null,
    val message: UiMessage? = null,
)

/** 每次取整机全部进程，分类、搜索与排序都在本地完成，改条件时立即生效。不在 `init` 加载，由页面可见时调用 [observeWhileVisible]。 */
class ProcessHomeViewModel(
    client: CoreClient,
    bus: AppEventBus,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
    private val appInfo: AppInfoSource = NoAppInfo,
) : ProcessActionViewModel(client, bus) {
    /** 未经筛选的最近一次结果。 */
    private var raw: ProcessList? = cache.processHome?.value

    private val _state =
        MutableStateFlow(
            ProcessHomeState(loading = raw == null).let { it.copy(list = arranged(it)) }
        )
    val uiState: StateFlow<ProcessHomeState> = _state.asStateFlow()

    private val _liveShmActive = MutableStateFlow(false)
    /** `ext_process.shm`（256 KiB）是否已激活；激活后关闭 3 秒轮询。 */
    val liveShmActive: StateFlow<Boolean> = _liveShmActive.asStateFlow()

    private var job: Job? = null
    private var labelJob: Job? = null

    /**
     * STARTED 期间挂载 `ext_process.shm` 实时流：有快照时停止 3 秒 RPC 轮询；SHM 不可用（发射 `null`）时回退到生命周期门控的轮询；
     * 页面离开或息屏（协程取消）时退订 `Topic.EXT_PROCESS_SHM_DIRTY`，扩展端随即停止 `/proc` 扫描。
     */
    suspend fun observeWhileVisible() = coroutineScope {
        var fallbackJob: Job? = null
        try {
            client.extensions.process.observeLive(MutableStateFlow(FULL_QUERY)).collect { liveList
                ->
                if (liveList != null) {
                    fallbackJob?.cancel()
                    fallbackJob = null
                    job?.cancel()
                    _liveShmActive.value = true
                    show(liveList)
                } else {
                    _liveShmActive.value = false
                    if (fallbackJob == null || fallbackJob?.isActive != true) {
                        fallbackJob = launch {
                            load(silent = raw != null)
                            while (true) {
                                delay(PROCESS_REFRESH_MS)
                                load(silent = true)
                            }
                        }
                    }
                }
            }
            // `observeLive` 提前结束（如 Fake / Unconnected 发射一个 null 就结束）时，仍保持回退轮询直到页面不可见
            fallbackJob?.join()
        } finally {
            fallbackJob?.cancel()
            _liveShmActive.value = false
        }
    }

    override fun onActionFinished() {
        cache.invalidateProcess()
        if (!_liveShmActive.value) {
            refresh(silent = true)
        }
    }

    fun setQuery(query: String) = changeConditions { it.copy(query = query) }

    fun setFilter(filter: ProcessFilter) = changeConditions { it.copy(filter = filter) }

    fun setSort(sort: ProcessSort) = changeConditions { it.copy(sort = sort) }

    fun toggleExpanded(key: AppKey) {
        _state.update {
            it.copy(expanded = if (key in it.expanded) it.expanded - key else it.expanded + key)
        }
    }

    /** [silent] 为真（定时刷新）时失败不弹一次性提示。 */
    fun refresh(silent: Boolean = false) = load(silent)

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private fun changeConditions(change: (ProcessHomeState) -> ProcessHomeState) {
        val cur = _state.value
        val next = change(cur)
        if (next == cur) return
        _state.update { change(it).let { s -> s.copy(list = arranged(s)) } }
        if (raw == null && !_liveShmActive.value && job?.isActive != true) load(silent = false)
    }

    private fun show(list: ProcessList) {
        raw = list
        cache.putProcessHome(list)
        _state.update { it.copy(list = arranged(it), loading = false, notice = null) }
        loadMissingLabels(list)
    }

    private fun arranged(state: ProcessHomeState): ProcessList? =
        raw?.arrange(state.query, state.filter, state.sort) {
            appInfo.cachedLabel(it) ?: it
        }

    /** 搜索与按名称排序要用应用名称：缺的在后台取齐后重算一次。 */
    private fun loadMissingLabels(list: ProcessList) {
        if (labelJob?.isActive == true) return
        val missing =
            list.apps.map { it.key.packageName }.filter { appInfo.cachedLabel(it) == null }
        if (missing.isEmpty()) return
        labelJob = viewModelScope.launch {
            missing.forEach { appInfo.label(it) }
            _state.update { it.copy(list = arranged(it)) }
        }
    }

    private fun load(silent: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            coreCatching { client.extensions.process.list(FULL_QUERY) }
                .onSuccess(::show)
                .onFailure { e ->
                    if (isUnavailableError(e)) {
                        cache.invalidateProcess()
                        raw = null
                        _state.update {
                            it.copy(list = null, loading = false, notice = messageOf(e))
                        }
                    } else {
                        val msg = if (silent) null else messageOf(e)
                        _state.update {
                            it.copy(loading = false, message = msg ?: it.message)
                        }
                    }
                }
        }
    }

    private companion object {
        val FULL_QUERY = ProcessQuery(includeNative = true, includeProcs = true)
    }
}

/**
 * 按条件整理整机列表。搜索不区分大小写，匹配应用名称、包名、进程名、命令行与 pid；排序所用的数值与界面显示的一致。
 *
 * @param label 包名对应的应用名称。
 */
internal fun ProcessList.arrange(
    query: String,
    filter: ProcessFilter,
    sort: ProcessSort,
    label: (String) -> String,
): ProcessList {
    val text = query.trim()
    // 先取一份固定的名称：缓存会在别的线程补齐，排序途中变化会让比较前后不一致
    val labels = apps.associate { it.key.packageName to label(it.key.packageName) }
    fun ProcessApp.label() = labels.getValue(key.packageName)
    fun ProcessSample.matches() =
        pid.toString().contains(text) ||
            name.contains(text, ignoreCase = true) ||
            cmdline.contains(text, ignoreCase = true)
    fun ProcessApp.matches() =
        label().contains(text, ignoreCase = true) ||
            key.packageName.contains(text, ignoreCase = true) ||
            procs.any { it.proc.matches() }

    val appOrder: Comparator<ProcessApp> =
        when (sort) {
            ProcessSort.CPU -> compareByDescending { it.total.cpuPercent }
            ProcessSort.PSS -> compareByDescending { it.residentKb() }
            ProcessSort.PID -> compareBy { app -> app.procs.minOfOrNull { it.proc.pid } ?: 0 }
            ProcessSort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.label() }
        }
    val nativeOrder: Comparator<ProcessSample> =
        when (sort) {
            ProcessSort.CPU -> compareByDescending { it.cpuPercent }
            ProcessSort.PSS -> compareByDescending { it.residentKb() }
            ProcessSort.PID -> compareBy { it.pid }
            ProcessSort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.shortName() }
        }
    return copy(
        apps =
            if (filter == ProcessFilter.NATIVE) emptyList()
            else
                apps
                    .filter { text.isEmpty() || it.matches() }
                    .sortedWith(appOrder.thenBy { it.key.packageName }.thenBy { it.key.userId }),
        natives =
            if (filter == ProcessFilter.APPS) emptyList()
            else
                natives
                    .filter { text.isEmpty() || it.matches() }
                    .sortedWith(nativeOrder.thenBy { it.pid }),
    )
}
