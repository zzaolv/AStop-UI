package com.zeaolv.astop.ui.ext.process

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopIconButton
import com.zeaolv.astop.designsystem.components.DangerButton
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardDensity
import com.zeaolv.astop.designsystem.theme.LocalCardDensity
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.ProcessDetail
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.rememberAppLabel

@Composable
fun ProcessDetailRoute(vm: ProcessDetailViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val action by vm.action.collectAsStateWithLifecycle()
    RefreshWhileVisible { silent -> vm.refresh(silent) }
    ProcessDetailScreen(
        state = state,
        action = action,
        onBack = onBack,
        onRefresh = { vm.refresh(false) },
        onOpenApp = { onOpen(ProcessRoutes.app(it)) },
        onAsk = vm::ask,
        onConfirm = vm::confirm,
        onCancelConfirm = vm::cancelConfirm,
        onCopied = vm::notifyCopied,
        onMessageDismiss = {
            vm.messageShown()
            vm.actionMessageShown()
        },
    )
}

@Composable
fun ProcessDetailScreen(
    state: ProcessDetailState,
    action: ProcessActionState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenApp: (AppKey) -> Unit,
    onAsk: (ProcessConfirm) -> Unit,
    onConfirm: () -> Unit,
    onCancelConfirm: () -> Unit,
    onMessageDismiss: () -> Unit,
    onCopied: () -> Unit = {},
) {
    val context = LocalContext.current
    val onCopy: (String, String) -> Unit = { label, text ->
        if (copyToClipboard(context, label, text)) onCopied()
    }
    PageScaffold(
        title = stringResource(R.string.ext_process_detail_title),
        onBack = onBack,
        message = action.message ?: state.message,
        onMessageDismiss = onMessageDismiss,
        actions = {
            state.detail?.let { d ->
                val summaryLabel = stringResource(R.string.ext_process_detail_title)
                AStopIconButton(
                    icon = AStopIcons.copy.outline,
                    contentDescription = stringResource(R.string.ext_process_copy_summary),
                    onClick = { onCopy(summaryLabel, formatProcessSummary(d)) },
                )
            }
            AStopIconButton(
                icon = AStopIcons.refresh.outline,
                contentDescription = stringResource(R.string.action_refresh),
                onClick = onRefresh,
            )
        },
    ) { padding ->
        CompositionLocalProvider(LocalCardDensity provides CardDensity.Compact) {
            PageList(padding, cardGap = Spacing.CardGapCompact) {
                val notice = state.notice
                val detail = state.detail
                if (notice != null) {
                    item(key = "notice", contentType = "notice") {
                        NoticeCard(
                            text = notice.text(),
                            icon = AStopIcons.warning.outline,
                            tint = AStopTheme.colors.warning,
                        )
                    }
                }
                if (detail == null) {
                    if (state.loading) {
                        item(key = "loading", contentType = "loading") { LoadingBox() }
                    } else if (state.gone) {
                        item(key = "gone", contentType = "empty") {
                            EmptyHint(stringResource(R.string.ext_process_result_gone))
                        }
                    }
                } else {
                    if (state.gone) {
                        item(key = "gone", contentType = "notice") {
                            NoticeCard(text = stringResource(R.string.ext_process_result_gone))
                        }
                    }
                    item(key = "basic", contentType = "group") { BasicCard(detail, onOpenApp) }
                    item(key = "trend", contentType = "group") {
                        TrendCard(detail.proc, state.cpuHistory, state.memHistory)
                    }
                    item(key = "system", contentType = "group") { SystemCard(detail, onCopy) }
                    if (detail.key != null) {
                        item(key = "ams", contentType = "group") { AmsCard(detail) }
                    }
                    if (!state.gone) {
                        item(key = "actions", contentType = "actions") {
                            ActionButtons(detail, action.busy, onAsk)
                        }
                    }
                }
            }
        }
    }
    val confirm = action.confirm
    if (confirm != null) ProcessConfirmDialog(confirm, onConfirm, onCancelConfirm)
}

@Composable
private fun BasicCard(detail: ProcessDetail, onOpenApp: (AppKey) -> Unit) {
    val proc = detail.proc
    GroupCard(title = stringResource(R.string.ext_process_detail_section_basic)) {
        val key = detail.key
        if (key != null) {
            val label = rememberAppLabel(key.packageName)
            ListRow(
                title = stringResource(R.string.ext_process_detail_app),
                subtitle = key.packageName,
                leading = { AppIcon(key, 32.dp) },
                trailing = { Text(label, style = AStopTheme.typography.body) },
                showChevron = true,
                onClick = { onOpenApp(key) },
            )
        } else {
            InfoRow(
                stringResource(R.string.ext_process_detail_app),
                stringResource(R.string.ext_process_detail_native),
            )
        }
        InfoRow(stringResource(R.string.ext_process_field_pid), proc.pid.toString())
        InfoRow(stringResource(R.string.ext_process_field_ppid), proc.ppid.toString())
        InfoRow(stringResource(R.string.ext_process_field_pgid), proc.pgid.toString())
        InfoRow(stringResource(R.string.ext_process_field_uid), proc.uid.toString())
        InfoRow(stringResource(R.string.ext_process_user_group), formatUidUserName(proc.uid))
        InfoRow(
            stringResource(R.string.ext_process_field_state),
            stringResource(runStateRes(proc.state)),
        )
        InfoRow(stringResource(R.string.ext_process_field_threads), proc.threads.toString())
        InfoRow(stringResource(R.string.ext_process_field_pss), rememberKb(proc.memoryKb()))
        InfoRow(stringResource(R.string.ext_process_field_rss), rememberKb(proc.rssKb))
        InfoRow(stringResource(R.string.ext_process_field_swap), rememberKb(proc.swapKb))
        InfoRow(stringResource(R.string.ext_process_field_cpu), formatCpu(proc.cpuPercent))
        InfoRow(stringResource(R.string.ext_process_field_cpu_avg), formatCpu(proc.cpuAvgPercent))
    }
}

@Composable
private fun SystemCard(detail: ProcessDetail, onCopy: (String, String) -> Unit) {
    val proc = detail.proc
    val unavailable = stringResource(R.string.ext_process_value_unavailable)
    GroupCard(title = stringResource(R.string.ext_process_detail_section_system)) {
        InfoRow(
            stringResource(R.string.process_detail_kernel_adj),
            validAdj(proc.oomScoreAdj)?.toString() ?: unavailable,
        )
        InfoRow(
            stringResource(R.string.ext_process_field_frozen),
            stringResource(
                if (proc.frozen) R.string.ext_process_value_frozen
                else R.string.ext_process_value_not_frozen
            ),
        )
        InfoRow(
            stringResource(R.string.ext_process_field_cpus),
            detail.cpusAllowed.ifEmpty { unavailable },
        )
        TextBlock(
            stringResource(R.string.ext_process_field_cgroup),
            detail.cgroup.ifEmpty { "/" },
            onCopy,
        )
        if (proc.cmdline.isNotEmpty()) {
            TextBlock(stringResource(R.string.ext_process_field_cmdline), proc.cmdline, onCopy)
        }
    }
}

/** 长文本字段：标题在上、内容可换行，带一键复制。 */
@Composable
private fun TextBlock(title: String, value: String, onCopy: (String, String) -> Unit) {
    CardBody {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                style = AStopTheme.typography.titleSmall,
                color = AStopTheme.colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            AStopIconButton(
                icon = AStopIcons.copy.outline,
                contentDescription = stringResource(R.string.ext_process_copy),
                onClick = { onCopy(title, value) },
            )
        }
        SelectionContainer {
            Text(
                value,
                style = AStopTheme.typography.bodySmall,
                color = AStopTheme.colors.onSurfaceVariant,
            )
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String): Boolean {
    val cm =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    return runCatching { cm.setPrimaryClip(ClipData.newPlainText(label, text)) }.isSuccess
}

/** 拼成可一键复制的详情文本。 */
internal fun formatProcessSummary(detail: ProcessDetail): String = buildString {
    val proc = detail.proc
    appendLine("Name: ${proc.displayName}")
    detail.key?.let { key ->
        appendLine("Package: ${key.packageName} (user ${key.userId})")
    }
    appendLine("PID: ${proc.pid}  PPID: ${proc.ppid}  PGID: ${proc.pgid}  UID: ${proc.uid}")
    appendLine("User group: ${formatUidUserName(proc.uid)}")
    appendLine("State: ${proc.state}  Threads: ${proc.threads}  Frozen: ${proc.frozen}")
    appendLine(
        "Memory: PSS=${proc.pssKb?.let { "${it} KB" } ?: "N/A"}  RSS=${proc.rssKb} KB  Swap=${proc.swapKb} KB"
    )
    appendLine("CPU: ${formatCpu(proc.cpuPercent)} (avg ${formatCpu(proc.cpuAvgPercent)})")
    appendLine("OOM Adj (kernel): ${validAdj(proc.oomScoreAdj) ?: "N/A"}")
    detail.ams?.let { ams ->
        appendLine(
            "AMS adj cur/set: ${validAdj(ams.curAdj) ?: "N/A"}/${validAdj(ams.setAdj) ?: "N/A"}"
        )
    }
    if (detail.cpusAllowed.isNotEmpty()) appendLine("CPUs: ${detail.cpusAllowed}")
    appendLine("cgroup: ${detail.cgroup.ifEmpty { "/" }}")
    if (proc.cmdline.isNotEmpty()) append("cmdline: ${proc.cmdline}")
}
    .trimEnd()

/** 应用侧状态；取不到时显示"暂不可用"。 */
@Composable
private fun AmsCard(detail: ProcessDetail) {
    val ams = detail.ams
    val unavailable = stringResource(R.string.ext_process_value_unavailable)
    GroupCard(title = stringResource(R.string.ext_process_detail_section_ams)) {
        when {
            !detail.amsAvailable ->
                CardBody {
                    Text(
                        stringResource(R.string.ext_process_ams_unavailable_short),
                        style = AStopTheme.typography.body,
                        color = AStopTheme.colors.onSurfaceVariant,
                    )
                }
            ams == null ->
                CardBody {
                    Text(
                        stringResource(R.string.ext_process_ams_none),
                        style = AStopTheme.typography.body,
                        color = AStopTheme.colors.onSurfaceVariant,
                    )
                }
            else -> {
                InfoRow(
                    stringResource(R.string.ext_process_field_ams_cur),
                    validAdj(ams.curAdj)?.toString() ?: unavailable,
                )
                InfoRow(
                    stringResource(R.string.ext_process_field_ams_set),
                    validAdj(ams.setAdj)?.toString() ?: unavailable,
                )
                InfoRow(
                    stringResource(R.string.ext_process_ams_foreground_activity),
                    yesNo(ams.hasForegroundActivities),
                )
                InfoRow(
                    stringResource(R.string.ext_process_ams_foreground_service),
                    yesNo(ams.hasForegroundService),
                )
                InfoRow(
                    stringResource(R.string.ext_process_ams_cached),
                    yesNo(ams.cached),
                )
                InfoRow(
                    stringResource(R.string.ext_process_services_title),
                    ams.serviceCount.toString(),
                )
                if (detail.amsPartial) {
                    CardBody {
                        Text(
                            stringResource(R.string.ext_process_ams_partial),
                            style = AStopTheme.typography.bodySmall,
                            color = AStopTheme.colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun yesNo(value: Boolean): String =
    stringResource(if (value) R.string.ext_process_value_yes else R.string.ext_process_value_no)

@Composable
private fun ActionButtons(detail: ProcessDetail, busy: Boolean, onAsk: (ProcessConfirm) -> Unit) {
    val proc = detail.proc
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DangerButton(
            text = stringResource(R.string.ext_process_kill),
            onClick = { onAsk(ProcessConfirm.Kill(proc.pid, proc.startTimeMs, proc.displayName)) },
            enabled = !busy,
            compact = true,
            modifier = Modifier.weight(1f),
        )
        DangerButton(
            text = stringResource(R.string.ext_process_kill_group),
            onClick = {
                onAsk(ProcessConfirm.KillGroup(proc.pid, proc.startTimeMs, proc.displayName))
            },
            enabled = !busy,
            compact = true,
            modifier = Modifier.weight(1f),
        )
    }
}
