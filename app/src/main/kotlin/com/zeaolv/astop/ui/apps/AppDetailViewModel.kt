package com.zeaolv.astop.ui.apps

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.AppInfoSource
import com.zeaolv.astop.data.NoAppInfo
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.sdk.AmsProcessState
import com.zeaolv.astop.sdk.AppConfig
import com.zeaolv.astop.sdk.AppConfigPatch
import com.zeaolv.astop.sdk.AppCounters
import com.zeaolv.astop.sdk.AppDetail
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppState
import com.zeaolv.astop.sdk.AppSummary
import com.zeaolv.astop.sdk.ApplyResult
import com.zeaolv.astop.sdk.Clamped
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.ExtensionInfo
import com.zeaolv.astop.sdk.ExtensionState
import com.zeaolv.astop.sdk.FreezeMode
import com.zeaolv.astop.sdk.HealthLevel
import com.zeaolv.astop.sdk.NetworkWake
import com.zeaolv.astop.sdk.OomSetting
import com.zeaolv.astop.sdk.PolicySource
import com.zeaolv.astop.sdk.ProcessInfo
import com.zeaolv.astop.sdk.ProcessPolicy
import com.zeaolv.astop.sdk.ProcessPolicyKind
import com.zeaolv.astop.sdk.ProcessSample
import com.zeaolv.astop.sdk.ProcessServices
import com.zeaolv.astop.sdk.TimelineEntry
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import com.zeaolv.astop.ui.ext.process.processActionMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class AppDetailUiState(
    val key: AppKey,
    val detail: AppDetail? = null,
    val loading: Boolean = true,
    val notFound: Boolean = false,
    /** 守护进程不认识该应用（从未运行也没配置过）：[detail] 按默认值造，写入后以守护进程为准。 */
    val synthetic: Boolean = false,
    /** 守护进程未运行：业务配置只读并提示。 */
    val readOnly: Boolean = false,
    val timeline: List<TimelineEntry> = emptyList(),
    val timelineLoading: Boolean = false,
    val timelineEnd: Boolean = false,
    /** 写操作被夹取的明细：逐项提示，用户确认后清除。 */
    val clamped: List<Clamped> = emptyList(),
    /** 已安装的扩展，决定详情里出现哪些分区。 */
    val extensions: List<ExtensionInfo> = emptyList(),
    /** 没有 FCM 组件时隐藏"推送与通知唤醒"；查询前默认 true。 */
    val hasFcm: Boolean = true,
    /** 清单声明的进程名，只供配置页列出从未出现过的子进程；不并入 [detail]，运行时页不受影响。 */
    val declaredProcesses: List<String> = emptyList(),
    /** 进程扩展在运行时，运行时页才显示 CPU / 内存 / 优先级并允许强制停止。 */
    val processExtRunning: Boolean = false,
    /** 本应用各进程的采样，按 pid 索引；扩展不可用时为空。 */
    val samples: Map<Int, ProcessSample> = emptyMap(),
    /** 各进程的 AMS 状态，按 pid 索引；探针不可用时为空。 */
    val ams: Map<Int, AmsProcessState> = emptyMap(),
    val amsAvailable: Boolean = false,
    /** 已展开读取过的服务列表，按 pid 缓存。 */
    val services: Map<Int, ProcessServices> = emptyMap(),
    /** 正在读取服务列表的 pid。 */
    val servicesLoading: Set<Int> = emptySet(),
    /** 读取服务列表失败的 pid。 */
    val servicesFailed: Set<Int> = emptySet(),
    val busy: Boolean = false,
    val message: UiMessage? = null,
) {
    /** 关键应用不可改，守护进程未运行时只读。 */
    val editable: Boolean
        get() = !readOnly && detail?.config?.editable != false

    /** 生效状态，含乐观更新。 */
    val critical: Boolean
        get() = detail?.config?.critical == true
}

/**
 * 应用详情 ViewModel；错误按 [CoreException] 类型处理（不解析 message）：
 * - `Conflict`：重新订阅 `apps.observe`，提示"配置已变化，请重做"；
 * - `FailedPrecondition("critical_app")` / `("critical_locked")`：提示关键应用不能冻结 / 关键状态不能修改；
 * - `LicenseRequired`：发出跳转授权页事件；`ApplyResult.clamped` 非空：逐项提示。
 *
 * 写入为乐观更新：先合入本地详情，失败回滚；全部写完后重新订阅 `apps.observe` 以守护进程为准（开关类配置不改变应用状态，守护进程不发事件，不重新订阅界面就不会更新）。
 */
class AppDetailViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    val key: AppKey,
    private val appInfo: AppInfoSource = NoAppInfo,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : CoreViewModel(bus) {

    private val _state = MutableStateFlow(AppDetailUiState(key))
    val uiState: StateFlow<AppDetailUiState> = _state.asStateFlow()

    val liveShmActive: StateFlow<Boolean> = client.status.liveShmActive

    private var observeJob: Job? = null
    private var refreshDetailJob: Job? = null
    private var timelineCursor: String? = null
    private var timelineJob: Job? = null
    private var lastAppState: AppState? = null
    /** 上一次采样看到的进程 pid 集合；仅在相对上次真正变化且与当前详情不一致时回拉详情。 */
    private var lastSampledPids: Set<Int>? = null

    /** 进行中的写入数；归零时才同步详情或恢复订阅，避免旧数据冲掉后续写入的乐观值。 */
    private var pendingWrites = 0
    private var pendingNeedsRefresh = false
    private var pendingNeedsObserve = false
    private var hadSuccessInBatch = false

    init {
        observe()
        reloadTimeline()
        viewModelScope.launch {
            val fcm = appInfo.hasFcm(key.packageName, key.userId)
            _state.update { it.copy(hasFcm = fcm) }
        }
        viewModelScope.launch {
            val declared = appInfo.declaredProcesses(key.packageName)
            _state.update { it.copy(declaredProcesses = declared) }
        }
        viewModelScope.launch {
            client.status.core
                .map { it.daemon.level == HealthLevel.DOWN }
                .distinctUntilChanged()
                .collect { down ->
                    val wasReadOnly = _state.value.readOnly
                    _state.update { it.copy(readOnly = down) }
                    if (wasReadOnly && !down) observe() // 守护进程恢复后重新订阅
                }
        }
        viewModelScope.launch {
            client.extensions.installed.collect { list ->
                val running = list.any {
                    it.id.removePrefix("x.") == "process" && it.state == ExtensionState.RUNNING
                }
                if (!running) lastSampledPids = null
                _state.update {
                    it.copy(
                        extensions = list,
                        processExtRunning = running,
                        samples = if (running) it.samples else emptyMap(),
                    )
                }
            }
        }
    }

    private fun observe() {
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            client.apps
                .observe(key)
                .catch { e ->
                    when (e) {
                        is CoreException.NotFound -> synthesize()
                        else -> {
                            val msg = messageOf(e)
                            _state.update { it.copy(loading = false, message = msg) }
                        }
                    }
                }
                .collect { detail ->
                    _state.update {
                        it.copy(
                            detail = detail,
                            loading = false,
                            notFound = false,
                            synthetic = false,
                        )
                    }
                    val st = detail.summary.state
                    if (lastAppState != null && lastAppState != st) reloadTimeline()
                    lastAppState = st
                }
        }
    }

    /** 单次回拉详情，避免写配置后取消并重建 `apps.observe` 订阅。 */
    private fun refreshDetail() {
        refreshDetailJob?.cancel()
        refreshDetailJob = viewModelScope.launch {
            coreCatching { client.apps.get(key) }
                .onSuccess { detail ->
                    _state.update {
                        it.copy(
                            detail = detail,
                            loading = false,
                            notFound = false,
                            synthetic = false,
                        )
                    }
                    val st = detail.summary.state
                    if (lastAppState != null && lastAppState != st) reloadTimeline()
                    lastAppState = st
                }
                .onFailure { e ->
                    if (e is CoreException.NotFound) synthesize()
                }
        }
    }

    /** 造默认详情；已有乐观值时保留。 */
    private suspend fun synthesize() {
        if (_state.value.detail != null) {
            _state.update { it.copy(loading = false, notFound = false, synthetic = true) }
            return
        }
        val system = appInfo.isSystem(key.packageName) ?: false
        val summary = defaultSummary(key, system)
        val detail = AppDetail(summary, AppConfig(mode = summary.mode), emptyList(), AppCounters())
        _state.update {
            if (it.detail != null) it
            else it.copy(detail = detail, loading = false, notFound = false, synthetic = true)
        }
    }

    // ---- 配置写入 ----

    fun setMode(mode: FreezeMode) = write(AppConfigPatch(mode = mode))

    fun setNetworkWake(value: NetworkWake) = write(AppConfigPatch(networkWake = value))

    fun setPushWake(value: Boolean) = write(AppConfigPatch(pushWake = value))

    fun setKillOnTaskRemoved(value: Boolean) = write(AppConfigPatch(killOnTaskRemoved = value))

    fun setStrongProtect(value: Boolean) = write(AppConfigPatch(strongProtect = value))

    fun setActivityExempt(value: Boolean) = write(AppConfigPatch(activityExempt = value))

    fun setCutNetworkWhenFrozen(value: Boolean) =
        write(AppConfigPatch(cutNetworkWhenFrozen = value))

    fun setLenientForeground(value: Boolean) = write(AppConfigPatch(lenientForeground = value))

    fun setInteractionWake(value: Boolean) = write(AppConfigPatch(interactionWake = value))

    fun setOom(setting: OomSetting) = write(AppConfigPatch(oom = setting))

    /** 锁定的应用不发请求，直接提示；不受"关键应用只读"拦截。 */
    fun setCritical(value: Boolean) {
        if (_state.value.detail?.config?.criticalLocked == true) {
            _state.update { it.copy(message = UiMessage(R.string.cfg5_critical_locked)) }
            return
        }
        write(AppConfigPatch(critical = value), allowCritical = true)
    }

    fun setProcessPolicy(process: String, kind: ProcessPolicyKind) =
        apply(
            optimistic = { d ->
                val policy = ProcessPolicy(kind, PolicySource.USER)
                // 清单声明但守护进程还没见过的进程：补一条未运行条目，守护进程随后按已配置进程返回
                val processes =
                    if (d.processes.any { it.name == process }) {
                        d.processes.map { if (it.name == process) it.copy(policy = policy) else it }
                    } else {
                        d.processes +
                            ProcessInfo(
                                name = process,
                                pid = null,
                                main = false,
                                push = false,
                                frozen = false,
                                policy = policy,
                            )
                    }
                d.copy(processes = processes)
            }
        ) {
            client.apps.setProcessPolicy(key, process, kind)
        }

    /** 清除全部配置与关键覆盖；不受"关键应用只读"拦截。 */
    fun resetConfig() = apply(allowCritical = true) { client.apps.resetConfig(key) }

    private fun write(patch: AppConfigPatch, allowCritical: Boolean = false) =
        apply(allowCritical, optimistic = { it.withPatch(patch) }) {
            client.apps.setConfig(key, patch)
        }

    /** 运行时页可见时每 5 秒调用；扩展不可用或应用无进程时清空。 */
    fun refreshSamples() {
        if (!_state.value.processExtRunning) return
        viewModelScope.launch {
            coreCatching { client.extensions.process.app(key) }
                .onSuccess { snap ->
                    if (!_state.value.processExtRunning) return@onSuccess
                    val map = snap.app.procs.associate { it.proc.pid to it.proc }
                    val ams = buildMap {
                        snap.app.procs.forEach { n -> n.ams?.let { put(n.proc.pid, it) } }
                    }
                    val pids = map.keys.toSet()
                    val prevPids = lastSampledPids
                    if (pendingWrites == 0 && refreshDetailJob?.isActive != true) {
                        lastSampledPids = pids
                        val known = _state.value.detail?.processes?.mapNotNull { it.pid }?.toSet()
                        if (
                            prevPids != null && prevPids != pids && known != null && known != pids
                        ) {
                            refreshDetail()
                        }
                    } else if (prevPids == null) {
                        lastSampledPids = pids
                    }
                    _state.update {
                        if (it.processExtRunning) {
                            it.copy(
                                samples = map,
                                ams = ams,
                                amsAvailable = snap.amsAvailable,
                                // 进程退出后丢掉它的服务缓存
                                services =
                                    it.services.filterKeys { pid ->
                                        pid in map &&
                                            it.samples[pid]?.startTimeMs == map[pid]?.startTimeMs
                                    },
                            )
                        } else {
                            it
                        }
                    }
                }
                .onFailure { _state.update { it.copy(samples = emptyMap(), ams = emptyMap()) } }
        }
    }

    /** 展开进程时读取其服务列表；已有缓存或正在读取时不重复请求，[force] 为 true 时重读。 */
    fun loadServices(pid: Int, force: Boolean = false) {
        val s = _state.value
        if (!s.processExtRunning || pid in s.servicesLoading) return
        if (!force && pid in s.services) return
        _state.update { it.copy(servicesLoading = it.servicesLoading + pid) }
        viewModelScope.launch {
            coreCatching { client.extensions.process.services(pid) }
                .onSuccess { r ->
                    _state.update {
                        it.copy(
                            services = it.services + (pid to r),
                            servicesLoading = it.servicesLoading - pid,
                            servicesFailed = it.servicesFailed - pid,
                        )
                    }
                }
                .onFailure {
                    _state.update {
                        it.copy(
                            servicesLoading = it.servicesLoading - pid,
                            servicesFailed = it.servicesFailed + pid,
                        )
                    }
                }
        }
    }

    /** 经进程扩展强制停止；结果转成提示。 */
    fun forceStop() {
        if (!_state.value.processExtRunning) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val msg = coreCatching {
                client.extensions.process.forceStop(key)
            }
                .fold(
                    onSuccess = {
                        cache.invalidateRunning()
                        cache.invalidateProcess()
                        processActionMessage(
                            it,
                            UiMessage(R.string.ext_process_result_force_stopped),
                        )
                    },
                    onFailure = { e -> messageOf(e) },
                )
            _state.update { it.copy(busy = false, message = msg) }
            refreshSamples()
        }
    }

    /**
     * 写操作公共流程：只读拦截 → 乐观更新 → 调用 → 夹取提示 / 回滚 → 全部写完后重新订阅。
     *
     * @param allowCritical 为 true 时不受"关键应用不可改"拦截（设置 / 取消关键、恢复默认），仍受守护进程只读拦截。
     */
    private fun apply(
        allowCritical: Boolean = false,
        optimistic: ((AppDetail) -> AppDetail)? = null,
        call: suspend () -> ApplyResult,
    ) {
        val current = _state.value
        if (current.readOnly || (!allowCritical && !current.editable)) {
            _state.update {
                it.copy(
                    message =
                        UiMessage(
                            if (it.readOnly) R.string.detail_read_only_daemon
                            else R.string.detail_read_only_critical
                        )
                )
            }
            return
        }
        val wasSynthetic = current.synthetic
        val before = current.detail
        if (optimistic != null && before != null) {
            _state.update { st -> st.detail?.let { st.copy(detail = optimistic(it)) } ?: st }
        }
        if (optimistic == null) pendingNeedsRefresh = true
        if (wasSynthetic || observeJob?.isActive != true) pendingNeedsObserve = true
        pendingWrites++
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            coreCatching { call() }
                .onSuccess { result ->
                    cache.invalidateAppConfigList()
                    cache.invalidateRunning()
                    pendingWrites--
                    hadSuccessInBatch = true
                    if (result.clamped.isNotEmpty()) pendingNeedsRefresh = true
                    _state.update {
                        it.copy(
                            busy = pendingWrites > 0,
                            clamped = if (result.clamped.isEmpty()) it.clamped else result.clamped,
                        )
                    }
                    if (pendingWrites == 0) {
                        // 合成应用首次落盘或原订阅已结束时必须重启 observe()；订阅仍活跃且无乐观更新 / 夹取时单次 refreshDetail() 即可
                        val needObserve =
                            pendingNeedsObserve ||
                                _state.value.synthetic ||
                                observeJob?.isActive != true
                        val needRefresh = pendingNeedsRefresh
                        pendingNeedsObserve = false
                        pendingNeedsRefresh = false
                        hadSuccessInBatch = false
                        when {
                            needObserve -> {
                                refreshDetailJob?.cancel()
                                observe()
                            }
                            needRefresh -> refreshDetail()
                        }
                    }
                }
                .onFailure { e ->
                    pendingWrites--
                    if (optimistic != null && before != null) {
                        _state.update { it.copy(detail = before) }
                    }
                    handleWriteError(e)
                    if (pendingWrites == 0) {
                        val shouldRestartObserve =
                            hadSuccessInBatch &&
                                (pendingNeedsObserve ||
                                    _state.value.synthetic ||
                                    observeJob?.isActive != true)
                        pendingNeedsRefresh = false
                        pendingNeedsObserve = false
                        hadSuccessInBatch = false
                        if (shouldRestartObserve) {
                            refreshDetailJob?.cancel()
                            observe()
                        } else {
                            refreshDetail()
                        }
                    }
                }
        }
    }

    private fun handleWriteError(e: Throwable) {
        val msg =
            when (e) {
                is CoreException.Conflict -> UiMessage(R.string.err_conflict_redo)
                is CoreException.FailedPrecondition ->
                    if (e.reason == "critical_locked") UiMessage(R.string.cfg5_critical_locked)
                    else messageOf(e)
                else -> messageOf(e)
            }
        _state.update { it.copy(busy = pendingWrites > 0, message = msg) }
    }

    // ---- 时间线 ----

    private fun reloadTimeline() {
        timelineCursor = null
        _state.update { it.copy(timelineEnd = false) }
        loadTimeline(reset = true)
    }

    /** 页面可见期间静默刷新：仅在没点过"加载更多"时用第一页覆盖，新事件出现在顶部。 */
    fun refreshTimeline() {
        val s = _state.value
        if (s.timelineLoading || s.timeline.size > TIMELINE_PAGE) return
        timelineJob?.cancel()
        timelineJob = viewModelScope.launch {
            coreCatching { client.apps.timeline(key, null, TIMELINE_PAGE) }
                .onSuccess { page ->
                    timelineCursor = page.nextCursor
                    _state.update {
                        if (it.timelineLoading || it.timeline.size > TIMELINE_PAGE) it
                        else
                            it.copy(
                                timeline = page.items,
                                timelineEnd = page.nextCursor == null,
                            )
                    }
                }
        }
    }

    fun loadMoreTimeline() {
        val s = _state.value
        if (s.timelineLoading || s.timelineEnd) return
        loadTimeline(reset = false)
    }

    private fun loadTimeline(reset: Boolean) {
        timelineJob?.cancel()
        timelineJob = viewModelScope.launch {
            _state.update { it.copy(timelineLoading = true) }
            coreCatching {
                client.apps.timeline(key, if (reset) null else timelineCursor, TIMELINE_PAGE)
            }
                .onSuccess { page ->
                    timelineCursor = page.nextCursor
                    _state.update {
                        it.copy(
                            timeline = if (reset) page.items else it.timeline + page.items,
                            timelineLoading = false,
                            timelineEnd = page.nextCursor == null,
                        )
                    }
                }
                .onFailure { e ->
                    val msg = messageOf(e)
                    _state.update {
                        it.copy(timelineLoading = false, timelineEnd = true, message = msg)
                    }
                }
        }
    }

    fun dismissClamped() {
        _state.update { it.copy(clamped = emptyList()) }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private companion object {
        const val TIMELINE_PAGE = 20
    }
}

private fun AppSummary.defaultMode(): FreezeMode =
    if (system) FreezeMode.EXEMPT else FreezeMode.FREEZE

/** 把补丁合入详情（乐观更新）；设为关键 → 豁免，取消关键 → 按默认模式。 */
internal fun AppDetail.withPatch(patch: AppConfigPatch): AppDetail {
    var cfg =
        config.copy(
            mode = patch.mode ?: config.mode,
            networkWake = patch.networkWake ?: config.networkWake,
            pushWake = patch.pushWake ?: config.pushWake,
            killOnTaskRemoved = patch.killOnTaskRemoved ?: config.killOnTaskRemoved,
            strongProtect = patch.strongProtect ?: config.strongProtect,
            activityExempt = patch.activityExempt ?: config.activityExempt,
            cutNetworkWhenFrozen = patch.cutNetworkWhenFrozen ?: config.cutNetworkWhenFrozen,
            lenientForeground = patch.lenientForeground ?: config.lenientForeground,
            interactionWake = patch.interactionWake ?: config.interactionWake,
            oom = patch.oom ?: config.oom,
        )
    patch.critical?.let { value ->
        cfg =
            cfg.copy(
                critical = value,
                criticalOverride = value,
                editable = !value,
                mode =
                    when {
                        value -> FreezeMode.EXEMPT
                        else -> patch.mode ?: summary.defaultMode()
                    },
            )
    }
    return copy(summary = summary.copy(mode = cfg.mode, critical = cfg.critical), config = cfg)
}
