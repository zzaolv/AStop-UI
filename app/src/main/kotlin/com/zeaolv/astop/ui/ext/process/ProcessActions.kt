package com.zeaolv.astop.ui.ext.process

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.KillGroupResult
import com.zeaolv.astop.sdk.ProcessActionResult
import com.zeaolv.astop.sdk.ProcessOutcome
import com.zeaolv.astop.sdk.ProcessRefusal
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import com.zeaolv.astop.ui.common.rememberAppLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
sealed interface ProcessConfirm {
    /** 结束单个进程；[startTimeMs] 防止 pid 复用误杀。 */
    data class Kill(val pid: Int, val startTimeMs: Long, val name: String) : ProcessConfirm

    data class KillGroup(val pid: Int, val startTimeMs: Long, val name: String) : ProcessConfirm

    /** 强制停止应用；[system] 为真时用系统应用的更强提醒。 */
    data class ForceStop(val key: AppKey, val system: Boolean) : ProcessConfirm
}

@Immutable
data class ProcessActionState(
    val confirm: ProcessConfirm? = null,
    val busy: Boolean = false,
    val message: UiMessage? = null,
)

/** 动作结果转提示：成功用 [done]，被拒绝按原因给文案，不暴露扩展的内部原因串。 */
fun processActionMessage(result: ProcessActionResult, done: UiMessage): UiMessage =
    when (result.outcome) {
        ProcessOutcome.OK -> done
        ProcessOutcome.NOT_FOUND -> UiMessage(R.string.ext_process_result_gone)
        ProcessOutcome.REFUSED -> UiMessage(refusalRes(result.refusal))
        ProcessOutcome.FAILED -> UiMessage(R.string.ext_process_result_failed)
    }

fun killGroupMessage(result: KillGroupResult): UiMessage =
    processActionMessage(
        result.result,
        UiMessage(R.string.ext_process_result_group_done, listOf(result.items.size.toString())),
    )

private fun refusalRes(refusal: ProcessRefusal?): Int =
    when (refusal) {
        ProcessRefusal.INVALID_PID,
        ProcessRefusal.KERNEL_THREAD,
        ProcessRefusal.SYSTEM_CORE -> R.string.ext_process_refused_core
        ProcessRefusal.EXTENSION_SELF,
        ProcessRefusal.DAEMON_SELF -> R.string.ext_process_refused_self
        ProcessRefusal.CRITICAL_APP -> R.string.ext_process_refused_critical
        ProcessRefusal.OTHER,
        null -> R.string.ext_process_refused_other
    }

/**
 * 危险操作的 ViewModel 基类：先 [ask] 弹确认，[confirm] 后执行，结果（含被拒绝）转成 [ProcessActionState.message]；执行完调用
 * [onActionFinished]。
 */
abstract class ProcessActionViewModel(protected val client: CoreClient, bus: AppEventBus) :
    CoreViewModel(bus) {
    private val _action = MutableStateFlow(ProcessActionState())
    val action: StateFlow<ProcessActionState> = _action.asStateFlow()

    fun ask(confirm: ProcessConfirm) {
        _action.update { it.copy(confirm = confirm) }
    }

    fun cancelConfirm() {
        _action.update { it.copy(confirm = null) }
    }

    fun actionMessageShown() {
        _action.update { it.copy(message = null) }
    }

    fun confirm() {
        val target = _action.value.confirm ?: return
        if (_action.value.busy) return
        _action.update { it.copy(confirm = null, busy = true) }
        viewModelScope.launch {
            val result = coreCatching { execute(target) }
            val shown = result.getOrElse { e -> messageOf(e) }
            _action.update { it.copy(busy = false, message = shown) }
            onActionFinished()
        }
    }

    /** 子类在此刷新数据（无论成败，目标状态都可能变了）。 */
    protected abstract fun onActionFinished()

    private suspend fun execute(target: ProcessConfirm): UiMessage =
        when (target) {
            is ProcessConfirm.Kill ->
                processActionMessage(
                    client.extensions.process.kill(target.pid, target.startTimeMs),
                    UiMessage(R.string.ext_process_result_killed),
                )
            is ProcessConfirm.KillGroup -> {
                val api = client.extensions.process
                val current = api.detail(target.pid).proc
                if (target.startTimeMs <= 0 || current.startTimeMs != target.startTimeMs) {
                    UiMessage(R.string.ext_process_result_gone)
                } else {
                    killGroupMessage(api.killGroup(target.pid))
                }
            }
            is ProcessConfirm.ForceStop ->
                processActionMessage(
                    client.extensions.process.forceStop(target.key),
                    UiMessage(R.string.ext_process_result_force_stopped),
                )
        }
}

/** 确认弹窗，确认按钮用危险色。 */
@Composable
fun ProcessConfirmDialog(confirm: ProcessConfirm, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    when (confirm) {
        is ProcessConfirm.Kill ->
            ConfirmDialog(
                title = stringResource(R.string.ext_process_confirm_kill_title),
                text = stringResource(R.string.ext_process_confirm_kill_text, confirm.name),
                confirmText = stringResource(R.string.ext_process_kill),
                onConfirm = onConfirm,
                onDismiss = onDismiss,
                danger = true,
            )
        is ProcessConfirm.KillGroup ->
            ConfirmDialog(
                title = stringResource(R.string.ext_process_confirm_group_title),
                text = stringResource(R.string.ext_process_confirm_group_text, confirm.name),
                confirmText = stringResource(R.string.ext_process_kill_group),
                onConfirm = onConfirm,
                onDismiss = onDismiss,
                danger = true,
            )
        is ProcessConfirm.ForceStop -> {
            val label = rememberAppLabel(confirm.key.packageName)
            ConfirmDialog(
                title =
                    stringResource(
                        if (confirm.system) R.string.ext_process_confirm_force_system_title
                        else R.string.ext_process_confirm_force_title
                    ),
                text =
                    stringResource(
                        if (confirm.system) R.string.ext_process_confirm_force_system_text
                        else R.string.ext_process_confirm_force_text,
                        label,
                    ),
                confirmText = stringResource(R.string.ext_process_force_stop),
                onConfirm = onConfirm,
                onDismiss = onDismiss,
                danger = true,
            )
        }
    }
}
