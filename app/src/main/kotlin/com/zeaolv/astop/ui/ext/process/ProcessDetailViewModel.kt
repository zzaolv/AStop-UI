package com.zeaolv.astop.ui.ext.process

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.ProcessDetail
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 趋势最多保留的采样点数（约 3 分钟）。 */
internal const val DETAIL_HISTORY_MAX = 60

/**
 * [gone] 为真表示进程已退出（或不存在）：保留最后一次的 [detail] 供查看，隐藏操作按钮。 [cpuHistory]/[memHistory] 仅在页面可见期间累计，不持久化。
 */
@Immutable
data class ProcessDetailState(
    val pid: Int,
    val detail: ProcessDetail? = null,
    val loading: Boolean = true,
    val gone: Boolean = false,
    val notice: UiMessage? = null,
    val message: UiMessage? = null,
    val cpuHistory: List<Float> = emptyList(),
    val memHistory: List<Float> = emptyList(),
)

class ProcessDetailViewModel(
    client: CoreClient,
    bus: AppEventBus,
    private val pid: Int,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : ProcessActionViewModel(client, bus) {
    private val _state = MutableStateFlow(ProcessDetailState(pid))
    val uiState: StateFlow<ProcessDetailState> = _state.asStateFlow()
    private var refreshJob: Job? = null

    /** 进入一次，之后每 3 秒静默刷新。 */
    fun refresh(silent: Boolean = false) {
        if (silent && refreshJob?.isActive == true) return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            coreCatching { client.extensions.process.detail(pid) }
                .onSuccess { d ->
                    _state.update {
                        // pid 被新进程复用：按原进程已退出处理，不混入新进程的数据
                        val prev = it.detail
                        if (prev != null && prev.proc.startTimeMs != d.proc.startTimeMs) {
                            return@update it.copy(loading = false, gone = true)
                        }
                        it.copy(
                            detail = d,
                            loading = false,
                            gone = false,
                            notice = null,
                            cpuHistory =
                                (it.cpuHistory + d.proc.cpuPercent).takeLast(DETAIL_HISTORY_MAX),
                            memHistory =
                                (it.memHistory + d.proc.memoryKb().toFloat()).takeLast(
                                    DETAIL_HISTORY_MAX
                                ),
                        )
                    }
                }
                .onFailure { e ->
                    when {
                        e is CoreException.NotFound ->
                            _state.update { it.copy(loading = false, gone = true) }
                        isUnavailableError(e) ->
                            _state.update { it.copy(loading = false, notice = messageOf(e)) }
                        else -> {
                            val msg = if (silent) null else messageOf(e)
                            _state.update { it.copy(loading = false, message = msg ?: it.message) }
                        }
                    }
                }
        }
    }

    fun notifyCopied() {
        _state.update { it.copy(message = UiMessage(R.string.ext_process_copied)) }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    override fun onActionFinished() {
        cache.invalidateProcess()
        refresh(silent = true)
    }
}
