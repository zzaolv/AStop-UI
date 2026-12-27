package com.zeaolv.astop.ui.license

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopDialog
import com.zeaolv.astop.designsystem.components.AStopIconButton
import com.zeaolv.astop.designsystem.components.AStopTextField
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.morph.liquidMorphAnchor
import com.zeaolv.astop.designsystem.morph.rememberLiquidMorphAnchor
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.ActivationResult
import com.zeaolv.astop.sdk.LicenseReason
import com.zeaolv.astop.sdk.LicenseRole
import com.zeaolv.astop.sdk.PendingOrder
import com.zeaolv.astop.sdk.RejectKind
import com.zeaolv.astop.ui.account.GlowingBackdrop
import com.zeaolv.astop.ui.account.LicenseHero
import com.zeaolv.astop.ui.account.copyCredential
import com.zeaolv.astop.ui.account.licenseTint
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatBytes
import com.zeaolv.astop.ui.common.rememberDateTime

@StringRes
internal fun reasonRes(reason: LicenseReason): Int =
    when (reason) {
        LicenseReason.NO_LEASE -> R.string.lic_reason_no_lease
        LicenseReason.TAMPERED -> R.string.lic_reason_tampered
        LicenseReason.SUSPENDED -> R.string.lic_reason_suspended
        LicenseReason.REVOKED -> R.string.lic_reason_revoked
        LicenseReason.EXPIRED,
        LicenseReason.LICENSE_EXPIRED -> R.string.lic_reason_expired
        LicenseReason.LEASE_EXPIRED,
        LicenseReason.STALE_LEASE -> R.string.lic_reason_lease_expired
        LicenseReason.CLOCK_ROLLBACK -> R.string.lic_reason_clock_rollback
        LicenseReason.ANCHOR_UNAVAILABLE,
        LicenseReason.LEASE_UNREADABLE -> R.string.lic_reason_unreadable
    }

@StringRes
internal fun rejectRes(kind: RejectKind): Int =
    when (kind) {
        RejectKind.ORDER_REJECTED -> R.string.reject_order_rejected
        RejectKind.ORDER_ALREADY_REDEEMED_BY_OTHERS -> R.string.reject_redeemed
        RejectKind.ORDER_ID_INVALID -> R.string.reject_invalid_id
        RejectKind.DEVICE_MISMATCH -> R.string.reject_device_mismatch
        RejectKind.OTHER -> R.string.reject_other
    }

/** 激活被拒绝时的说明：订单被驳回与未归类的失败优先用服务端给的原因，其余用固定文案。 */
@Composable
internal fun rejectText(result: ActivationResult.Rejected): String {
    val message = result.message
    val useMessage = result.kind == RejectKind.ORDER_REJECTED || result.kind == RejectKind.OTHER
    return if (useMessage && !message.isNullOrBlank()) message
    else stringResource(rejectRes(result.kind))
}

@Composable
fun LicenseRoute(viewModel: LicenseViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LicenseScreen(state, viewModel, onBack)
}

/** 授权页：状态、输入、激活结果各分支、试用、待验证订单、副设备、购买信息。 */
@Composable
fun LicenseScreen(state: LicenseUiState, vm: LicenseViewModel, onBack: () -> Unit) {
    val lic = state.license
    var unbinding by remember { mutableStateOf<String?>(null) }
    var transferDialogOpen by remember { mutableStateOf(false) }
    var transferOrderId by remember { mutableStateOf("") }
    var purchaseOpen by remember { mutableStateOf(false) }
    val purchaseAnchor = rememberLiquidMorphAnchor()
    var secondaryHelpOpen by remember { mutableStateOf(false) }
    var resetOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val copy: (String, String) -> Unit = { label, text ->
        if (copyCredential(context, label, text)) vm.copied(label)
    }
    val tint = licenseTint(lic, state.busy, AStopTheme.colors)
    // 每次激活成功递增一次，驱动英雄卡的彩纸
    var burst by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.outcome) {
        if (state.outcome is ActivationResult.Success) burst++
    }
    PageScaffold(
        stringResource(R.string.settings_license),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            GlowingBackdrop(tint, Modifier.matchParentSize())
            PageList(padding) {
                item(key = "hero", contentType = "hero") {
                    LicenseHero(lic, state.busy, celebrate = burst)
                }
                if (
                    (lic.reason != null && !lic.authorized) ||
                        lic.expiry != null ||
                        lic.graceUntil != null
                ) {
                    item(key = "status", contentType = "card") {
                        GroupCard(title = stringResource(R.string.license_status)) {
                            lic.reason
                                ?.takeIf { !lic.authorized }
                                ?.let {
                                    InfoRow(
                                        stringResource(R.string.license_reason),
                                        stringResource(reasonRes(it)),
                                    )
                                }
                            lic.expiry?.let {
                                InfoRow(
                                    stringResource(R.string.license_expiry),
                                    rememberDateTime(it),
                                )
                            }
                            lic.graceUntil?.let {
                                InfoRow(
                                    stringResource(R.string.license_grace),
                                    rememberDateTime(it),
                                )
                            }
                        }
                    }
                }
                item(key = "activate", contentType = "card") {
                    GroupCard(title = stringResource(R.string.license_activate)) {
                        AStopTextField(
                            value = state.input,
                            onValueChange = { vm.setInput(it.filterNot(Char::isWhitespace)) },
                            modifier =
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = Spacing.Lg, vertical = Spacing.Xs),
                            label = stringResource(R.string.license_input_label),
                            supportingText = stringResource(R.string.license_input_hint),
                            enabled = !state.busy,
                        )
                        CardBody {
                            CardActions {
                                TextButton(
                                    stringResource(R.string.license_recover_action),
                                    vm::recover,
                                    enabled = !state.busy,
                                )
                                PrimaryButton(
                                    stringResource(R.string.license_activate_action),
                                    vm::activate,
                                    enabled = state.input.isNotBlank() && !state.busy,
                                )
                            }
                            CardActions {
                                if (!lic.authorized) {
                                    SecondaryButton(
                                        stringResource(R.string.license_trial_action),
                                        vm::startTrial,
                                        enabled = !state.busy,
                                    )
                                }
                                SecondaryButton(
                                    stringResource(R.string.license_buy),
                                    { purchaseOpen = true },
                                    Modifier.liquidMorphAnchor(purchaseAnchor, isCircular = true),
                                )
                            }
                        }
                    }
                }
                state.outcome?.let { o ->
                    item(key = "outcome", contentType = "card") {
                        OutcomeCard(
                            result = o,
                            busy = state.busy,
                            vm = vm,
                            onRequestTransfer = {
                                transferOrderId = ""
                                transferDialogOpen = true
                            },
                        )
                    }
                }
                if (state.pending.isNotEmpty()) {
                    item(key = "pending", contentType = "card") {
                        GroupCard(title = stringResource(R.string.license_pending)) {
                            val orderIdLabel = stringResource(R.string.license_order_id)
                            state.pending.forEach { p ->
                                PendingOrderRow(p) { copy(orderIdLabel, p.orderId) }
                            }
                        }
                    }
                }
                if (state.credentials != null || lic.authorized) {
                    item(key = "credentials", contentType = "card") {
                        CredentialsCard(
                            credentials = state.credentials,
                            authorized = lic.authorized,
                            busy = state.busy || state.resetting,
                            onCopy = copy,
                            onReset = { resetOpen = true },
                        )
                    }
                }
                if (lic.role == LicenseRole.PRIMARY) {
                    item(key = "secondaries", contentType = "card") {
                        SecondaryManagementCard(
                            state = state,
                            onRefresh = vm::refreshSecondaries,
                            onHelp = { secondaryHelpOpen = true },
                            onCopy = copy,
                            onUnbind = { unbinding = it },
                        )
                    }
                }
                if (lic.role == LicenseRole.SECONDARY) {
                    item(key = "secondary-role", contentType = "card") {
                        GroupCard(title = stringResource(R.string.license_secondary_role_title)) {
                            lic.expiry?.let {
                                InfoRow(
                                    stringResource(R.string.license_secondary_lease_end),
                                    rememberDateTime(it),
                                )
                            }
                            CardBody {
                                BodyText(stringResource(R.string.license_secondary_role_hint))
                            }
                        }
                    }
                }
            }
        }
    }
    if (secondaryHelpOpen) {
        AStopDialog(
            onDismissRequest = { secondaryHelpOpen = false },
            title = stringResource(R.string.license_secondary_help_title),
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                    BodyText(stringResource(R.string.license_secondary_help_1))
                    BodyText(stringResource(R.string.license_secondary_help_2))
                    BodyText(stringResource(R.string.license_secondary_help_3))
                }
            },
            confirmButton = {
                TextButton(
                    stringResource(R.string.action_got_it),
                    { secondaryHelpOpen = false },
                )
            },
        )
    }
    if (purchaseOpen) {
        PurchaseDialog(
            purchase = state.purchase,
            anchor = purchaseAnchor,
            onDismiss = { purchaseOpen = false },
        )
    }
    if (resetOpen) {
        ConfirmDialog(
            title = stringResource(R.string.license_reset_title),
            text = stringResource(R.string.license_reset_text),
            confirmText = stringResource(R.string.license_reset_confirm),
            danger = true,
            onConfirm = {
                resetOpen = false
                vm.resetLicense()
            },
            onDismiss = { resetOpen = false },
        )
    }
    unbinding?.let { id ->
        ConfirmDialog(
            title = stringResource(R.string.license_unbind_title),
            text = stringResource(R.string.license_unbind_text),
            confirmText = stringResource(R.string.action_unbind),
            danger = true,
            onConfirm = {
                unbinding = null
                vm.unbindSecondary(id)
            },
            onDismiss = { unbinding = null },
        )
    }
    if (transferDialogOpen) {
        AStopDialog(
            onDismissRequest = { transferDialogOpen = false },
            title = stringResource(R.string.license_transfer_title),
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                    BodyText(stringResource(R.string.license_transfer_text))
                    AStopTextField(
                        value = transferOrderId,
                        onValueChange = { transferOrderId = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.license_transfer_order_label),
                        supportingText = stringResource(R.string.license_transfer_order_hint),
                        enabled = !state.busy,
                    )
                }
            },
            confirmButton = {
                PrimaryButton(
                    stringResource(R.string.outcome_transfer),
                    {
                        val id = transferOrderId
                        transferDialogOpen = false
                        transferOrderId = ""
                        vm.transferPrimary(id)
                    },
                    enabled = transferOrderId.isNotBlank() && !state.busy,
                )
            },
            dismissButton = {
                TextButton(stringResource(R.string.action_cancel), { transferDialogOpen = false })
            },
        )
    }
}

/** 一条待验证订单：等待中显示下次复查时间；已停止复查则标为未通过，并在下方完整显示原因。 */
@Composable
internal fun PendingOrderRow(order: PendingOrder, onCopy: () -> Unit) {
    val reason = order.stoppedReason
    val nextCheckAt = order.nextCheckAt
    ListRow(
        title = order.orderId,
        subtitle =
            when {
                reason != null -> stringResource(R.string.license_pending_stopped)
                nextCheckAt != null ->
                    stringResource(R.string.license_next_check, rememberDateTime(nextCheckAt))
                else -> stringResource(R.string.license_pending_hint)
            },
        leadingIcon = if (reason != null) AStopIcons.error.outline else AStopIcons.clock.outline,
        iconTint = if (reason != null) TileColors.Red else TileColors.Orange,
        trailing = {
            AStopIconButton(
                AStopIcons.copy.outline,
                stringResource(R.string.license_copy),
                onCopy,
                tint = AStopTheme.colors.onSurfaceVariant,
            )
        },
    )
    if (reason != null) CardBody { BodyText(reason) }
}

/** [ActivationResult] 各分支的界面。 */
@Composable
private fun OutcomeCard(
    result: ActivationResult,
    busy: Boolean,
    vm: LicenseViewModel,
    onRequestTransfer: () -> Unit,
) {
    val c = AStopTheme.colors
    when (result) {
        ActivationResult.Success ->
            NoticeCard(
                stringResource(R.string.outcome_success),
                icon = AStopIcons.checkCircle.outline,
                tint = c.success,
            )
        ActivationResult.NeedIdentityConfirmation ->
            NoticeCard(stringResource(R.string.outcome_need_identity), tint = c.info)
        is ActivationResult.PrimaryElsewhere ->
            GroupCard(title = stringResource(R.string.outcome_primary_elsewhere_title)) {
                CardBody {
                    BodyText(stringResource(R.string.outcome_primary_elsewhere))
                    CardActions {
                        if (result.canActivateAsSecondary) {
                            SecondaryButton(
                                stringResource(R.string.outcome_as_secondary),
                                vm::activateAsSecondary,
                                enabled = !busy,
                            )
                        }
                        if (result.canTransfer) {
                            SecondaryButton(
                                stringResource(R.string.outcome_transfer),
                                onRequestTransfer,
                                enabled = !busy,
                            )
                        }
                    }
                }
            }
        is ActivationResult.TransferCooldown ->
            NoticeCard(
                stringResource(R.string.outcome_cooldown, rememberDateTime(result.nextAt)),
                icon = AStopIcons.clock.outline,
                tint = c.warning,
            )
        is ActivationResult.OrderPending ->
            NoticeCard(
                stringResource(
                    R.string.outcome_pending,
                    result.orderId,
                    rememberDateTime(result.retryAt),
                ),
                icon = AStopIcons.clock.outline,
                tint = c.warning,
            )
        is ActivationResult.Rejected ->
            NoticeCard(
                rejectText(result),
                icon = AStopIcons.error.outline,
                tint = c.danger,
            )
        ActivationResult.NetworkError ->
            NoticeCard(
                stringResource(R.string.outcome_network_error),
                icon = AStopIcons.wifi.outline,
                tint = c.warning,
            )
    }
}

/** 副设备管理卡（主设备）：标题行带说明与刷新；已绑定的设备可复制编号、解绑。 */
@Composable
private fun SecondaryManagementCard(
    state: LicenseUiState,
    onRefresh: () -> Unit,
    onHelp: () -> Unit,
    onCopy: (String, String) -> Unit,
    onUnbind: (String) -> Unit,
) {
    val tint = AStopTheme.colors.onSurfaceVariant
    val idLabel = stringResource(R.string.license_device_id)
    GroupCard(title = stringResource(R.string.license_secondaries)) {
        ListRow(
            title = stringResource(R.string.license_secondaries_count, state.secondaries.size),
            leadingIcon = AStopIcons.shield.outline,
            iconTint = TileColors.Indigo,
            trailing = {
                AStopIconButton(
                    AStopIcons.help.outline,
                    stringResource(R.string.license_secondary_help_title),
                    onHelp,
                    tint = tint,
                )
                AStopIconButton(
                    AStopIcons.refresh.outline,
                    stringResource(R.string.action_refresh),
                    onRefresh,
                    enabled = !state.secondariesLoading,
                    tint = tint,
                )
            },
        )
        state.slot?.let { SlotQuotaBlock(it) }
        if (state.secondaries.isEmpty()) {
            EmptyHint(stringResource(R.string.license_secondaries_empty))
        }
        state.secondaries.forEach { d ->
            ListRow(
                title = d.name,
                leadingIcon = AStopIcons.user.outline,
                iconTint = TileColors.Indigo,
                subtitle = stringResource(R.string.license_bound_at, rememberDateTime(d.boundAt)),
                trailing = {
                    AStopIconButton(
                        AStopIcons.copy.outline,
                        stringResource(R.string.license_copy),
                        { onCopy(idLabel, d.id) },
                        tint = tint,
                    )
                    TextButton(
                        stringResource(R.string.action_unbind),
                        { onUnbind(d.id) },
                        compact = true,
                    )
                },
            )
        }
    }
}

@Composable
fun AccountScreen(vm: AccountViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var account by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    PageScaffold(
        stringResource(R.string.settings_account),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        PageList(padding) {
            item(key = "card-1", contentType = "card") {
                val s = state.session
                if (s != null) {
                    GroupCard(title = stringResource(R.string.account_signed_in)) {
                        ListRow(
                            title = s.account,
                            subtitle = stringResource(R.string.account_name),
                            leadingIcon = AStopIcons.user.outline,
                            iconTint = TileColors.Blue,
                        )
                        s.expiresAt?.let {
                            InfoRow(stringResource(R.string.account_expires), rememberDateTime(it))
                        }
                        CardBody {
                            CardActions {
                                SecondaryButton(
                                    stringResource(R.string.account_logout),
                                    vm::logout,
                                    enabled = !state.busy,
                                )
                            }
                        }
                    }
                } else {
                    GroupCard(title = stringResource(R.string.account_login_title)) {
                        AStopTextField(
                            account,
                            { account = it },
                            Modifier.fillMaxWidth()
                                .padding(horizontal = Spacing.Lg, vertical = Spacing.Xs),
                            label = stringResource(R.string.account_name),
                            enabled = !state.busy,
                        )
                        AStopTextField(
                            password,
                            { password = it },
                            Modifier.fillMaxWidth()
                                .padding(horizontal = Spacing.Lg, vertical = Spacing.Xs),
                            label = stringResource(R.string.account_password),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            enabled = !state.busy,
                            visualTransformation = PasswordVisualTransformation(),
                        )
                        CardBody {
                            val filled =
                                account.isNotBlank() && password.isNotEmpty() && !state.busy
                            CardActions {
                                SecondaryButton(
                                    stringResource(R.string.account_register),
                                    { vm.register(account, password) },
                                    enabled = filled,
                                )
                                PrimaryButton(
                                    stringResource(R.string.account_login),
                                    { vm.login(account, password) },
                                    enabled = filled,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BackupScreen(vm: BackupViewModel, onBack: () -> Unit, onOpenAccount: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var restoring by remember { mutableStateOf<Int?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val exporter =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json")
        ) {
            if (it != null) vm.exportLocal(it)
        }
    val importer =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            if (it != null) vm.importLocal(it)
        }
    PageScaffold(
        stringResource(R.string.settings_backup),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        PageList(padding) {
            state.report?.let { r ->
                item(key = "report", contentType = "card") {
                    GroupCard(title = stringResource(R.string.backup_report)) {
                        InfoRow(
                            stringResource(R.string.backup_report_apps),
                            r.appsImported.toString(),
                        )
                        InfoRow(
                            stringResource(R.string.backup_report_settings),
                            r.settingsImported.toString(),
                        )
                        if (r.skipped.isNotEmpty())
                            InfoRow(
                                stringResource(R.string.backup_report_skipped),
                                r.skipped.size.toString(),
                            )
                        if (r.clamped.isNotEmpty())
                            InfoRow(
                                stringResource(R.string.backup_report_clamped),
                                r.clamped.size.toString(),
                            )
                        TextButton(stringResource(R.string.action_got_it), vm::dismissReport)
                    }
                }
            }
            item(key = "cloud", contentType = "card") {
                GroupCard(title = stringResource(R.string.backup_cloud)) {
                    if (state.session == null) {
                        CardBody {
                            BodyText(stringResource(R.string.backup_need_login))
                            CardActions {
                                SecondaryButton(
                                    stringResource(R.string.account_login),
                                    onOpenAccount,
                                )
                            }
                        }
                    } else {
                        CardBody {
                            CardActions {
                                PrimaryButton(
                                    stringResource(R.string.backup_upload),
                                    vm::upload,
                                    enabled = !state.busy,
                                )
                            }
                        }
                        if (state.backups.isEmpty() && !state.loading)
                            EmptyHint(stringResource(R.string.backup_empty))
                        state.backups.forEach { b ->
                            ListRow(
                                title = stringResource(R.string.backup_version, b.version),
                                subtitle =
                                    rememberDateTime(b.createdAt) +
                                        " · " +
                                        formatBytes(context, b.sizeBytes),
                                trailing = {
                                    TextButton(
                                        stringResource(R.string.action_restore),
                                        { restoring = b.version },
                                        enabled = !state.busy,
                                        compact = true,
                                    )
                                },
                            )
                        }
                    }
                }
            }
            item(key = "local", contentType = "card") {
                GroupCard(title = stringResource(R.string.backup_local)) {
                    ListRow(
                        stringResource(R.string.backup_export),
                        leadingIcon = AStopIcons.exportData.outline,
                        iconTint = TileColors.Blue,
                        onClick = { exporter.launch("astop-backup.json") },
                    )
                    ListRow(
                        stringResource(R.string.backup_import),
                        leadingIcon = AStopIcons.importData.outline,
                        iconTint = TileColors.Green,
                        onClick = {
                            importer.launch(arrayOf("application/json", "application/octet-stream"))
                        },
                    )
                    ListRow(
                        stringResource(R.string.backup_restore_snapshot),
                        help = stringResource(R.string.backup_restore_snapshot_hint),
                        leadingIcon = AStopIcons.restore.outline,
                        iconTint = TileColors.Orange,
                        onClick = vm::restoreSnapshot,
                    )
                }
            }
        }
    }
    restoring?.let { v ->
        ConfirmDialog(
            title = stringResource(R.string.backup_restore_title),
            text = stringResource(R.string.backup_restore_text, v),
            confirmText = stringResource(R.string.action_restore),
            danger = true,
            onConfirm = {
                restoring = null
                vm.restore(v)
            },
            onDismiss = { restoring = null },
        )
    }
}
