package com.zeaolv.astop.ui.ext.process

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.ProcessAppSnapshot
import com.zeaolv.astop.sdk.ProcessServices
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * @param gone 应用已没有运行中的进程（或不存在）。
 * @param expandedPid 展开服务抽屉的进程；null 表示都收起。
 * @param services [expandedPid] 的服务列表；[servicesFailed] 为真表示取不到。
 */
@Immutable
data class ProcessAppState(
    val key: AppKey,
    val snapshot: ProcessAppSnapshot? = null,
    val loading: Boolean = true,
    val gone: Boolean = false,
    val notice: UiMessage? = null,
    val message: UiMessage? = null,
    val expandedPid: Int? = null,
    val services: ProcessServices? = null,
    val servicesLoading: Boolean = false,
    val servicesFailed: Boolean = false,
)

/** 应用进程拓扑页 ViewModel；不在 `init` 加载，由页面可见时调用 [refresh]（进入一次，之后每 3 秒静默刷新）。 */
class ProcessAppViewModel(
    client: CoreClient,
    bus: AppEventBus,
    private val key: AppKey,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : ProcessActionViewModel(client, bus) {
    private val _state =
        MutableStateFlow(
            cache.getProcessApp(key)?.value?.let { snap ->
                ProcessAppState(
                    key = key,
                    snapshot = snap,
                    loading = true,
                    gone = snap.app.procs.isEmpty(),
                )
            } ?: ProcessAppState(key)
        )
    val uiState: StateFlow<ProcessAppState> = _state.asStateFlow()
    private var refreshJob: Job? = null

    /** 服务抽屉展开时一并刷新其服务列表。 */
    fun refresh(silent: Boolean = false) {
        if (silent && refreshJob?.isActive == true) return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            coreCatching { client.extensions.process.app(key) }
                .onSuccess { snap ->
                    cache.putProcessApp(key, snap)
                    val alive = snap.app.procs.map { it.proc.pid }
                    _state.update {
                        val expanded = it.expandedPid?.takeIf { pid -> pid in alive }
                        it.copy(
                            snapshot = snap,
                            loading = false,
                            gone = alive.isEmpty(),
                            notice = null,
                            expandedPid = expanded,
                            services = if (expanded == null) null else it.services,
                        )
                    }
                    _state.value.expandedPid?.let { loadServices(it, silent = true) }
                }
                .onFailure { e ->
                    when {
                        e is CoreException.NotFound ->
                            _state.update {
                                it.copy(
                                    snapshot = null,
                                    loading = false,
                                    gone = true,
                                    expandedPid = null,
                                    services = null,
                                )
                            }
                        isUnavailableError(e) ->
                            _state.update {
                                it.copy(snapshot = null, loading = false, notice = messageOf(e))
                            }
                        else -> {
                            val msg = if (silent) null else messageOf(e)
                            _state.update {
                                it.copy(
                                    snapshot = if (it.loading) null else it.snapshot,
                                    loading = false,
                                    message = msg ?: it.message,
                                )
                            }
                        }
                    }
                }
        }
    }

    /** 展开时按需拉取服务列表。 */
    fun toggleServices(pid: Int) {
        if (_state.value.expandedPid == pid) {
            _state.update {
                it.copy(expandedPid = null, services = null, servicesFailed = false)
            }
            return
        }
        _state.update {
            it.copy(
                expandedPid = pid,
                services = null,
                servicesLoading = true,
                servicesFailed = false,
            )
        }
        loadServices(pid, silent = false)
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private fun loadServices(pid: Int, silent: Boolean) {
        viewModelScope.launch {
            coreCatching { client.extensions.process.services(pid) }
                .onSuccess { result ->
                    _state.update {
                        if (it.expandedPid != pid) it
                        else
                            it.copy(
                                services = result,
                                servicesLoading = false,
                                servicesFailed = false,
                            )
                    }
                }
                .onFailure {
                    _state.update {
                        if (it.expandedPid != pid) it
                        else
                            it.copy(
                                servicesLoading = false,
                                servicesFailed = !silent || it.services == null,
                            )
                    }
                }
        }
    }

    override fun onActionFinished() {
        cache.invalidateProcess()
        refresh(silent = true)
    }
}
