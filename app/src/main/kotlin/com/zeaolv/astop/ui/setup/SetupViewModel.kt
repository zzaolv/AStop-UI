package com.zeaolv.astop.ui.setup

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.AppearanceStore
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.RootManagerType
import com.zeaolv.astop.sdk.SetupState
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SetupAction {
    /** `NO_ROOT` 时重试。 */
    REQUEST_ROOT,

    /** 界面层处理，不经 core-sdk。 */
    OPEN_ROOT_MANAGER,
    INSTALL_MODULE,
    DEPLOY_DAEMON,
    REQUEST_SCOPE,

    /** 需二次确认。 */
    TAKE_OVER,
    APPLY_DAEMON_UPDATE,
    REFRESH,
}

@Immutable
data class SetupPage(
    @StringRes val title: Int,
    @StringRes val body: Int,
    val primary: SetupAction?,
    val secondary: SetupAction? = null,
    /** 识别不唯一时提供"选择 root 管理器"入口。 */
    val canChooseRootManager: Boolean = false,
    /** 等待型状态显示进行中提示。 */
    val waiting: Boolean = false,
)

/** 状态到页面的映射；`READY` / `DEGRADED` 不显示引导页，返回 null。 */
object SetupPages {
    fun of(state: SetupState): SetupPage? =
        when (state) {
            SetupState.CONNECTING ->
                SetupPage(
                    R.string.setup_connecting_title,
                    R.string.setup_connecting_body,
                    SetupAction.REFRESH,
                    waiting = true,
                )
            SetupState.SECONDARY_USER ->
                SetupPage(
                    R.string.setup_secondary_user_title,
                    R.string.setup_secondary_user_body,
                    null,
                )
            SetupState.NO_ROOT ->
                SetupPage(
                    R.string.setup_no_root_title,
                    R.string.setup_no_root_body,
                    SetupAction.REQUEST_ROOT,
                    canChooseRootManager = true,
                )
            SetupState.ROOT_DENIED ->
                SetupPage(
                    R.string.setup_root_denied_title,
                    R.string.setup_root_denied_body,
                    SetupAction.OPEN_ROOT_MANAGER,
                    SetupAction.REQUEST_ROOT,
                    canChooseRootManager = true,
                )
            SetupState.UNSUPPORTED ->
                SetupPage(R.string.setup_unsupported_title, R.string.setup_unsupported_body, null)
            SetupState.CONTROLLER_OTHER ->
                SetupPage(
                    R.string.setup_controller_other_title,
                    R.string.setup_controller_other_body,
                    SetupAction.TAKE_OVER,
                )
            SetupState.MODULE_MISSING ->
                SetupPage(
                    R.string.setup_module_missing_title,
                    R.string.setup_module_missing_body,
                    SetupAction.INSTALL_MODULE,
                    canChooseRootManager = true,
                )
            SetupState.MODULE_PENDING_REBOOT ->
                SetupPage(
                    R.string.setup_module_pending_title,
                    R.string.setup_module_pending_body,
                    SetupAction.DEPLOY_DAEMON,
                )
            SetupState.MODULE_OUTDATED ->
                SetupPage(
                    R.string.setup_module_outdated_title,
                    R.string.setup_module_outdated_body,
                    SetupAction.INSTALL_MODULE,
                )
            SetupState.DAEMON_STOPPED ->
                SetupPage(
                    R.string.setup_daemon_stopped_title,
                    R.string.setup_daemon_stopped_body,
                    SetupAction.DEPLOY_DAEMON,
                    SetupAction.REFRESH,
                )
            SetupState.DAEMON_UPDATING ->
                SetupPage(
                    R.string.setup_daemon_updating_title,
                    R.string.setup_daemon_updating_body,
                    SetupAction.APPLY_DAEMON_UPDATE,
                    waiting = true,
                )
            SetupState.LSPOSED_MISSING ->
                SetupPage(
                    R.string.setup_lsposed_missing_title,
                    R.string.setup_lsposed_missing_body,
                    SetupAction.REFRESH,
                )
            SetupState.SCOPE_MISSING ->
                SetupPage(
                    R.string.setup_scope_missing_title,
                    R.string.setup_scope_missing_body,
                    SetupAction.REQUEST_SCOPE,
                )
            SetupState.PROBE_PENDING_REBOOT ->
                SetupPage(
                    R.string.setup_probe_pending_title,
                    R.string.setup_probe_pending_body,
                    SetupAction.REFRESH,
                    waiting = true,
                )
            SetupState.READY,
            SetupState.DEGRADED -> null
        }

    /** `DEGRADED` 也进主界面，由首页健康卡片列出缺失项。 */
    fun isMain(state: SetupState): Boolean =
        state == SetupState.READY || state == SetupState.DEGRADED
}

@Immutable
data class SetupUiState(
    val setup: SetupState,
    val page: SetupPage?,
    /** 同一时刻只允许一个操作，进行中按钮禁用。 */
    val busy: Boolean = false,
    /** 是否记录使用数据，默认勾选。 */
    val recordUsage: Boolean = true,
    val showUsagePrompt: Boolean = true,
    val message: UiMessage? = null,
    /** 留在页面上直到下一次操作。 */
    val failure: SetupFailure? = null,
)

/** 引导操作的一次失败；[detail] 非 null 时界面提供可展开的"详情"（已按 [SetupFailures.MAX_DETAIL_CHARS] 截断）。 */
@Immutable
data class SetupFailure(
    val message: UiMessage,
    val reason: String,
    val detail: String? = null,
) {
    fun copyText(): String = if (detail.isNullOrEmpty()) reason else reason + "\n" + detail
}

/** 引导页专用的 `FailedPrecondition.reason` 映射，其他页面走通用映射。 */
object SetupFailures {
    const val MAX_DETAIL_CHARS = 1500

    private val messages: Map<String, Int> =
        mapOf(
            "root_unavailable" to R.string.setup_err_root_unavailable,
            "root_manager_ambiguous" to R.string.setup_err_root_manager_ambiguous,
            "root_manager_unknown" to R.string.setup_err_root_manager_unknown,
            "magisk_too_old" to R.string.setup_err_magisk_too_old,
            "module_install_failed" to R.string.setup_err_module_install_failed,
            "daemon_asset_missing" to R.string.setup_err_daemon_asset_missing,
            "daemon_signature_invalid" to R.string.setup_err_daemon_signature_invalid,
            "daemon_deploy_failed" to R.string.setup_err_daemon_deploy_failed,
            "daemon_not_ready" to R.string.setup_err_daemon_not_ready,
            "daemon_handshake_failed" to R.string.setup_err_daemon_handshake_failed,
            "daemon_version_mismatch" to R.string.setup_err_daemon_version_mismatch,
            "controller_other" to R.string.setup_err_controller_other,
            "controller_register_failed" to R.string.setup_err_controller_register_failed,
            "take_over_failed" to R.string.setup_err_take_over_failed,
            "lsposed_missing" to R.string.setup_err_lsposed_missing,
            "scope_denied" to R.string.setup_err_scope_denied,
            "scope_failed" to R.string.setup_err_scope_failed,
        )

    /** 带细节的原因，界面显示可展开的详情。 */
    private val withDetail =
        setOf(
            "daemon_not_ready",
            "daemon_deploy_failed",
            "module_install_failed",
            "controller_register_failed",
            "take_over_failed",
            "daemon_handshake_failed",
            "scope_failed",
        )

    /** 超长时保留末尾（启动日志的结尾最有用），前面加省略号。 */
    fun truncate(text: String?): String {
        val t = text.orEmpty().trim()
        return if (t.length <= MAX_DETAIL_CHARS) t else "…" + t.takeLast(MAX_DETAIL_CHARS)
    }

    fun of(e: CoreException.FailedPrecondition): SetupFailure {
        val res = messages[e.reason]
        return when {
            res == null ->
                SetupFailure(
                    UiMessage(R.string.setup_err_unknown, listOf(e.reason)),
                    e.reason,
                    truncate(e.message),
                )
            e.reason in withDetail -> SetupFailure(UiMessage(res), e.reason, truncate(e.message))
            else -> SetupFailure(UiMessage(res), e.reason)
        }
    }
}

private data class LocalState(
    val busy: Boolean = false,
    val message: UiMessage? = null,
    val failure: SetupFailure? = null,
)

class SetupViewModel(
    private val client: CoreClient,
    private val store: AppearanceStore,
    bus: AppEventBus,
) : CoreViewModel(bus) {
    private val local = MutableStateFlow(LocalState())

    val uiState: StateFlow<SetupUiState> =
        combine(client.setup.state, store.prefs, local) { s, prefs, loc ->
                SetupUiState(
                    setup = s,
                    page = SetupPages.of(s),
                    busy = loc.busy,
                    recordUsage = prefs.pendingUsageChoice ?: true,
                    showUsagePrompt = !prefs.usagePromptShown,
                    message = loc.message,
                    failure = loc.failure,
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                SetupUiState(client.setup.state.value, SetupPages.of(client.setup.state.value)),
            )

    fun setRecordUsage(value: Boolean) {
        viewModelScope.launch { store.setPendingUsageChoice(value) }
    }

    /** 已有操作进行中时忽略；`OPEN_ROOT_MANAGER` 由界面层处理。 */
    fun perform(action: SetupAction) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.value = LocalState(busy = true)
            val result = coreCatching {
                when (action) {
                    SetupAction.REQUEST_ROOT -> client.setup.requestRoot()
                    SetupAction.INSTALL_MODULE -> client.setup.installModule()
                    SetupAction.DEPLOY_DAEMON -> client.setup.deployDaemon()
                    SetupAction.REQUEST_SCOPE -> client.setup.requestScope()
                    SetupAction.TAKE_OVER -> client.setup.takeOverController()
                    SetupAction.APPLY_DAEMON_UPDATE -> client.updates.applyDaemonUpdateNow()
                    SetupAction.REFRESH -> client.setup.refresh()
                    SetupAction.OPEN_ROOT_MANAGER -> Unit
                }
            }
            local.value = finished(result.exceptionOrNull())
        }
    }

    fun chooseRootManager(type: RootManagerType) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.value = LocalState(busy = true)
            val r = coreCatching { client.setup.chooseRootManager(type) }
            local.value = finished(r.exceptionOrNull())
        }
    }

    /** `FailedPrecondition` 显示具体原因（留在页面上），其他异常沿用通用提示条。 */
    private fun finished(error: Throwable?): LocalState =
        when (error) {
            null -> LocalState()
            is CoreException.FailedPrecondition -> LocalState(failure = SetupFailures.of(error))
            else -> LocalState(message = messageOf(error))
        }

    /** 跳过剩余步骤，先进主页。 */
    fun completeOnboarding() {
        viewModelScope.launch { store.completeOnboarding() }
    }

    fun messageShown() = local.update { it.copy(message = null) }
}
