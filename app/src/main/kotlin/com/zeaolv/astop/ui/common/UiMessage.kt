package com.zeaolv.astop.ui.common

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEvent
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.CoreException
import kotlin.coroutines.cancellation.CancellationException

/** 给用户的提示：资源 ID + 字符串参数，由界面在组合时解析；ViewModel 因此不持有 Context，测试可按资源 ID 断言。 */
@Immutable
data class UiMessage(@StringRes val res: Int, val args: List<String> = emptyList()) {
    @Composable fun text(): String = stringResource(res, *args.toTypedArray())
}

@Immutable
data class UiPlural(
    @PluralsRes val res: Int,
    val count: Int,
    val args: List<String> = emptyList(),
) {
    @Composable
    fun text(): String =
        pluralStringResource(res, count, *(listOf<Any>(count) + args).toTypedArray())
}

/** `Result` 的版本，不吞协程取消。 */
inline fun <T> coreCatching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

/**
 * 把 [CoreException] 按类型映射为用户提示（只按类型分支，不解析 message）：
 * - `LicenseRequired`：发出 [AppEvent.OpenLicense]，由根导航跳转授权页；
 * - `DaemonUnreachable`：提示守护进程未运行；
 * - `Conflict`：提示配置已变化、已刷新，请重做（刷新由各 ViewModel 负责）；
 * - `FailedPrecondition("critical_app")`：关键应用不能冻结。
 */
fun Throwable.toUiMessage(bus: AppEventBus?): UiMessage =
    when (this) {
        is CoreException.LicenseRequired -> {
            bus?.emit(AppEvent.OpenLicense)
            UiMessage(R.string.err_license_required)
        }
        is CoreException.DaemonUnreachable -> UiMessage(R.string.err_daemon_unreachable)
        is CoreException.Conflict -> UiMessage(R.string.err_conflict)
        is CoreException.FailedPrecondition ->
            if (reason == "critical_app") UiMessage(R.string.err_critical_app)
            else UiMessage(R.string.err_precondition)
        is CoreException.InvalidArgument -> UiMessage(R.string.err_invalid_argument)
        is CoreException.NotFound -> UiMessage(R.string.err_not_found)
        is CoreException.AlreadyExists -> UiMessage(R.string.err_already_exists)
        is CoreException.PermissionDenied -> UiMessage(R.string.err_permission_denied)
        is CoreException.Busy -> UiMessage(R.string.err_busy)
        is CoreException.Timeout -> UiMessage(R.string.err_timeout)
        is CoreException.UpdateRequired -> UiMessage(R.string.err_update_required)
        is CoreException.StorageFailure -> UiMessage(R.string.err_storage)
        is CoreException.ExtensionNotInstalled,
        is CoreException.ExtensionDisabled,
        is CoreException.ExtensionUnavailable -> UiMessage(R.string.err_extension_unavailable)
        is CoreException.ProbeUnavailable -> UiMessage(R.string.err_probe_unavailable)
        is CoreException.KernelUnsupported -> UiMessage(R.string.err_kernel_unsupported)
        is CoreException.UserLocked -> UiMessage(R.string.err_user_locked)
        is CoreException.SecondaryUser -> UiMessage(R.string.err_secondary_user)
        is CoreException.Internal -> UiMessage(R.string.err_internal)
        else -> UiMessage(R.string.err_internal)
    }

/** 持有事件总线，统一错误到提示的映射。 */
abstract class CoreViewModel(protected val bus: AppEventBus) : ViewModel() {
    /** `LicenseRequired` 同时发出跳转事件。 */
    protected fun messageOf(error: Throwable): UiMessage = error.toUiMessage(bus)
}
