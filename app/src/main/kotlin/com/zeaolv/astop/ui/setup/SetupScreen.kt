package com.zeaolv.astop.ui.setup

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.LoadingState
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.RootManagerType
import com.zeaolv.astop.sdk.SetupState
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.GroupCard

@StringRes
internal fun actionLabel(a: SetupAction): Int =
    when (a) {
        SetupAction.REQUEST_ROOT -> R.string.setup_action_retry
        SetupAction.OPEN_ROOT_MANAGER -> R.string.setup_action_open_root_manager
        SetupAction.INSTALL_MODULE -> R.string.setup_action_install_module
        SetupAction.DEPLOY_DAEMON -> R.string.setup_action_deploy
        SetupAction.REQUEST_SCOPE -> R.string.setup_action_scope
        SetupAction.TAKE_OVER -> R.string.setup_action_take_over
        SetupAction.APPLY_DAEMON_UPDATE -> R.string.setup_action_update_now
        SetupAction.REFRESH -> R.string.setup_action_recheck
    }

/** 常见 root 管理器的包名，用于"打开 root 管理器"（不经 core-sdk）。 */
private val ROOT_MANAGER_PACKAGES =
    listOf("com.topjohnwu.magisk", "me.weishu.kernelsu", "me.bmax.apatch")

internal fun openRootManager(context: Context) {
    val intent = ROOT_MANAGER_PACKAGES.firstNotNullOfOrNull {
        context.packageManager.getLaunchIntentForPackage(it)
    }
    intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let {
        runCatching { context.startActivity(it) }
    }
}

internal fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    runCatching { cm.setPrimaryClip(ClipData.newPlainText("AStop", text)) }
}

/** 缺 root / 不支持用危险色，缺模块 / 需处理用警告色，等待型用信息色。 */
@Composable
internal fun heroTint(state: SetupState): Color {
    val c = AStopTheme.colors
    return when (state) {
        SetupState.NO_ROOT,
        SetupState.ROOT_DENIED,
        SetupState.UNSUPPORTED -> c.danger
        SetupState.CONNECTING,
        SetupState.SECONDARY_USER,
        SetupState.MODULE_PENDING_REBOOT,
        SetupState.PROBE_PENDING_REBOOT,
        SetupState.DAEMON_UPDATING -> c.info
        SetupState.CONTROLLER_OTHER,
        SetupState.MODULE_MISSING,
        SetupState.MODULE_OUTDATED,
        SetupState.DAEMON_STOPPED,
        SetupState.LSPOSED_MISSING,
        SetupState.SCOPE_MISSING -> c.warning
        else -> c.primary
    }
}

internal fun heroIcon(state: SetupState): ImageVector =
    when (state) {
        SetupState.NO_ROOT,
        SetupState.ROOT_DENIED -> AStopIcons.lock.outline
        SetupState.UNSUPPORTED -> AStopIcons.ban.outline
        SetupState.CONTROLLER_OTHER -> AStopIcons.warning.outline
        SetupState.MODULE_MISSING,
        SetupState.MODULE_OUTDATED -> AStopIcons.download.outline
        SetupState.MODULE_PENDING_REBOOT -> AStopIcons.power.outline
        SetupState.CONNECTING,
        SetupState.DAEMON_STOPPED -> AStopIcons.server.outline
        SetupState.DAEMON_UPDATING -> AStopIcons.update.outline
        SetupState.LSPOSED_MISSING -> AStopIcons.extensions.outline
        SetupState.SCOPE_MISSING -> AStopIcons.link.outline
        else -> AStopIcons.shield.outline
    }

/** 具体文案常驻；带细节时可展开"详情"（等宽、可选中、可复制）。 */
@Composable
internal fun FailureCard(failure: SetupFailure, onCopy: (String) -> Unit) {
    // 换了一次失败（新对象）就收起详情
    var expanded by remember(failure) { mutableStateOf(false) }
    GroupCard {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.Lg, vertical = Spacing.Sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            Text(
                stringResource(failure.message.res, *failure.message.args.toTypedArray()),
                style = AStopTheme.typography.body,
                color = AStopTheme.colors.danger,
            )
            if (failure.detail != null) {
                TextButton(
                    stringResource(
                        if (expanded) R.string.setup_err_detail_hide
                        else R.string.setup_err_detail_show
                    ),
                    { expanded = !expanded },
                )
                if (expanded) {
                    SelectionContainer {
                        Text(
                            failure.copyText(),
                            style = AStopTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = AStopTheme.colors.onSurfaceVariant,
                        )
                    }
                    CardActions {
                        SecondaryButton(
                            stringResource(R.string.setup_err_detail_copy),
                            { onCopy(failure.copyText()) },
                            compact = true,
                        )
                    }
                }
            }
        }
    }
}

/** 引导页与修复弹层共用的操作处理。 */
@Stable
internal class SetupActionHandler(private val context: Context, private val vm: SetupViewModel) {
    var confirmTakeOver by mutableStateOf(false)
    var choosing by mutableStateOf(false)

    fun onAction(a: SetupAction) {
        when (a) {
            SetupAction.OPEN_ROOT_MANAGER -> openRootManager(context)
            SetupAction.TAKE_OVER -> confirmTakeOver = true
            else -> vm.perform(a)
        }
    }

    fun copy(text: String) = copyToClipboard(context, text)
}

@Composable
internal fun rememberSetupActionHandler(vm: SetupViewModel): SetupActionHandler {
    val context = LocalContext.current
    return remember(context, vm) { SetupActionHandler(context, vm) }
}

@Composable
internal fun SetupActionDialogs(handler: SetupActionHandler, vm: SetupViewModel) {
    if (handler.confirmTakeOver) {
        ConfirmDialog(
            title = stringResource(R.string.setup_take_over_title),
            text = stringResource(R.string.setup_take_over_text),
            confirmText = stringResource(R.string.setup_action_take_over),
            danger = true,
            onConfirm = {
                handler.confirmTakeOver = false
                vm.perform(SetupAction.TAKE_OVER)
            },
            onDismiss = { handler.confirmTakeOver = false },
        )
    }
    if (handler.choosing) {
        com.zeaolv.astop.ui.common.ChoiceDialog(
            title = stringResource(R.string.setup_choose_root_manager),
            options =
                listOf(
                    RootManagerType.MAGISK to "Magisk",
                    RootManagerType.KERNELSU to "KernelSU",
                    RootManagerType.APATCH to "APatch",
                ),
            selected = RootManagerType.MAGISK,
            onSelect = { vm.chooseRootManager(it) },
            onDismiss = { handler.choosing = false },
        )
    }
}

/**
 * 某个状态的页面内容，引导页与修复弹层共用。
 *
 * @param compact 紧凑模式（引导页清单行内展开用）：不画图标和标题（清单行上已有），文字左对齐。
 */
@Composable
internal fun SetupPageContent(
    state: SetupUiState,
    page: SetupPage,
    handler: SetupActionHandler,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = if (compact) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        if (!compact) {
            IconTile(
                heroIcon(state.setup),
                heroTint(state.setup),
                size = 72.dp,
                iconSize = 36.dp,
                solid = true,
            )
            Text(
                stringResource(page.title),
                style = AStopTheme.typography.headline,
                color = AStopTheme.colors.onSurface,
                textAlign = TextAlign.Center,
            )
        }
        Text(
            stringResource(page.body),
            style = AStopTheme.typography.body,
            color = AStopTheme.colors.onSurfaceVariant,
            textAlign = if (compact) TextAlign.Start else TextAlign.Center,
        )
        if (state.busy || page.waiting) {
            LoadingState(
                message =
                    stringResource(
                        if (state.busy) R.string.setup_working else R.string.setup_waiting
                    )
            )
        }
        FlowRow(
            horizontalArrangement =
                Arrangement.spacedBy(
                    Spacing.Sm,
                    if (compact) Alignment.Start else Alignment.CenterHorizontally,
                )
        ) {
            page.primary?.let {
                PrimaryButton(
                    stringResource(actionLabel(it)),
                    { handler.onAction(it) },
                    enabled = !state.busy,
                )
            }
            page.secondary?.let {
                SecondaryButton(
                    stringResource(actionLabel(it)),
                    { handler.onAction(it) },
                    enabled = !state.busy,
                )
            }
            if (page.canChooseRootManager) {
                TextButton(
                    stringResource(R.string.setup_choose_root_manager),
                    { handler.choosing = true },
                    enabled = !state.busy,
                )
            }
        }
    }
}
