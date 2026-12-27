package com.zeaolv.astop.ui.ext.process

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopIconButton
import com.zeaolv.astop.designsystem.components.AppStatusKind
import com.zeaolv.astop.designsystem.components.DangerButton
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.SectionHeader
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.AmsProcessState
import com.zeaolv.astop.sdk.ProcessAppSnapshot
import com.zeaolv.astop.sdk.ProcessNode
import com.zeaolv.astop.sdk.ProcessService
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.rememberAppLabel
import com.zeaolv.astop.ui.common.rememberDuration
import java.time.Duration

@Composable
fun ProcessAppRoute(vm: ProcessAppViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val action by vm.action.collectAsStateWithLifecycle()
    RefreshWhileVisible { silent -> vm.refresh(silent) }
    ProcessAppScreen(
        state = state,
        action = action,
        onBack = onBack,
        onRefresh = { vm.refresh(false) },
        onToggleServices = vm::toggleServices,
        onOpenProcess = { onOpen(ProcessRoutes.detail(it)) },
        onAsk = vm::ask,
        onConfirm = vm::confirm,
        onCancelConfirm = vm::cancelConfirm,
        onMessageDismiss = {
            vm.messageShown()
            vm.actionMessageShown()
        },
    )
}

@Composable
fun ProcessAppScreen(
    state: ProcessAppState,
    action: ProcessActionState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onToggleServices: (Int) -> Unit,
    onOpenProcess: (Int) -> Unit,
    onAsk: (ProcessConfirm) -> Unit,
    onConfirm: () -> Unit,
    onCancelConfirm: () -> Unit,
    onMessageDismiss: () -> Unit,
) {
    PageScaffold(
        title = stringResource(R.string.ext_process_app_title),
        onBack = onBack,
        message = action.message ?: state.message,
        onMessageDismiss = onMessageDismiss,
        actions = {
            AStopIconButton(
                icon = AStopIcons.refresh.outline,
                contentDescription = stringResource(R.string.action_refresh),
                onClick = onRefresh,
            )
        },
    ) { padding ->
        PageList(padding) {
            val notice = state.notice
            val snap = state.snapshot
            if (notice != null) {
                item(key = "notice", contentType = "notice") {
                    NoticeCard(
                        text = notice.text(),
                        icon = AStopIcons.warning.outline,
                        tint = AStopTheme.colors.warning,
                    )
                }
            }
            if (snap == null) {
                if (state.loading) {
                    item(key = "loading", contentType = "loading") { LoadingBox() }
                } else if (state.gone) {
                    item(key = "gone", contentType = "empty") {
                        EmptyHint(stringResource(R.string.ext_process_app_gone))
                    }
                }
            } else {
                item(key = "header", contentType = "header") {
                    AppHeader(snap, action.busy || state.loading, onAsk)
                }
                if (!snap.amsAvailable) {
                    item(key = "ams-unavailable", contentType = "notice") {
                        NoticeCard(
                            text = stringResource(R.string.ext_process_ams_unavailable),
                            icon = AStopIcons.warning.outline,
                            tint = AStopTheme.colors.warning,
                        )
                    }
                } else if (snap.amsPartial) {
                    item(key = "ams-partial", contentType = "notice") {
                        NoticeCard(text = stringResource(R.string.ext_process_ams_partial))
                    }
                }
                if (!snap.cpuValid) {
                    item(key = "cpu-warming", contentType = "notice") {
                        NoticeCard(text = stringResource(R.string.ext_process_cpu_warming))
                    }
                }
                if (state.gone) {
                    item(key = "gone", contentType = "empty") {
                        EmptyHint(stringResource(R.string.ext_process_app_gone))
                    }
                } else {
                    item(key = "procs-header", contentType = "header") {
                        SectionHeader(stringResource(R.string.ext_process_section_processes))
                    }
                    items(
                        snap.app.procs,
                        key = { "proc:${it.proc.pid}" },
                        contentType = { "proc" },
                    ) { node ->
                        ProcessNodeCard(
                            node = node,
                            amsAvailable = snap.amsAvailable,
                            state = state,
                            onToggle = { onToggleServices(node.proc.pid) },
                            onOpenDetail = { onOpenProcess(node.proc.pid) },
                        )
                    }
                }
            }
        }
    }
    val confirm = action.confirm
    if (confirm != null) ProcessConfirmDialog(confirm, onConfirm, onCancelConfirm)
}

@Composable
private fun AppHeader(snap: ProcessAppSnapshot, busy: Boolean, onAsk: (ProcessConfirm) -> Unit) {
    val app = snap.app
    val pkg = app.key.packageName
    val label = rememberAppLabel(pkg)
    val summary =
        stringResource(
            R.string.ext_process_app_summary,
            app.total.procCount,
            rememberKb(app.total.pssKb),
            formatCpu(app.total.cpuPercent),
        )
    AStopCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(Spacing.Md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(pkg, 44.dp)
            Spacer(Modifier.size(Spacing.Md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = AStopTheme.typography.titleSmall,
                    color = AStopTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pkg,
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = summary,
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(Spacing.Sm))
            ProcessStateBadge(app.state, app.cached)
        }
        Spacer(Modifier.size(Spacing.Md))
        CardActions {
            DangerButton(
                text = stringResource(R.string.ext_process_force_stop),
                onClick = { onAsk(ProcessConfirm.ForceStop(app.key, app.system)) },
                enabled = !busy,
            )
        }
    }
}

/** 进程树节点：按深度缩进；点开展开服务抽屉与操作。 */
@Composable
private fun ProcessNodeCard(
    node: ProcessNode,
    amsAvailable: Boolean,
    state: ProcessAppState,
    onToggle: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val proc = node.proc
    val expanded = state.expandedPid == proc.pid
    val summary =
        stringResource(
            R.string.ext_process_native_summary,
            proc.pid,
            rememberKb(proc.memoryKb()),
            formatCpu(proc.cpuPercent),
        )
    AStopCard(
        modifier = Modifier.fillMaxWidth().padding(start = Spacing.Lg * node.depth.coerceAtMost(3)),
        onClick = onToggle,
        contentPadding = PaddingValues(Spacing.Md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = proc.displayName,
                    style = AStopTheme.typography.titleSmall,
                    color = AStopTheme.colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = summary,
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                )
                AmsLine(node.ams, amsAvailable, frozen = proc.frozen)
            }
            Icon(
                imageVector =
                    if (expanded) AStopIcons.chevronUp.outline else AStopIcons.chevronDown.outline,
                contentDescription = null,
                tint = AStopTheme.colors.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconMedium),
            )
        }
        if (expanded) {
            Spacer(Modifier.size(Spacing.Md))
            ServiceDrawer(state, onOpenDetail)
        }
    }
}

/** 应用侧状态；取不到时显示"暂不可用"。 */
@Composable
private fun AmsLine(ams: AmsProcessState?, amsAvailable: Boolean, frozen: Boolean) {
    val colors = AStopTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (frozen) {
            StatusBadge(
                text = stringResource(R.string.ext_process_frozen_badge),
                kind = AppStatusKind.Frozen,
                icon = AStopIcons.frozen.outline,
            )
        }
        when {
            !amsAvailable ->
                Text(
                    stringResource(R.string.ext_process_ams_unavailable_short),
                    style = AStopTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            ams == null ->
                Text(
                    stringResource(R.string.ext_process_ams_none),
                    style = AStopTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            else -> {
                if (ams.hasForegroundActivities) {
                    StatusBadge(
                        stringResource(R.string.ext_process_ams_foreground_activity),
                        AppStatusKind.Foreground,
                    )
                }
                if (ams.hasForegroundService) {
                    StatusBadge(
                        stringResource(R.string.ext_process_ams_foreground_service),
                        AppStatusKind.BackgroundRunning,
                    )
                }
                if (ams.cached) {
                    StatusBadge(
                        stringResource(R.string.ext_process_ams_cached),
                        AppStatusKind.NotRunning,
                    )
                }
                if (ams.serviceCount > 0) {
                    Text(
                        stringResource(R.string.ext_process_ams_services, ams.serviceCount),
                        style = AStopTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ServiceDrawer(state: ProcessAppState, onOpenDetail: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
        Text(
            stringResource(R.string.ext_process_services_title),
            style = AStopTheme.typography.titleSmall,
            color = AStopTheme.colors.onSurface,
        )
        val services = state.services
        when {
            state.servicesLoading && services == null -> LoadingBox()
            state.servicesFailed || (services != null && !services.amsAvailable) ->
                DrawerHint(stringResource(R.string.ext_process_services_unavailable))
            services != null -> {
                if (services.services.isEmpty()) {
                    DrawerHint(stringResource(R.string.ext_process_services_empty))
                } else {
                    services.services.forEach { ServiceRow(it) }
                }
                if (services.truncated) {
                    DrawerHint(stringResource(R.string.ext_process_services_truncated))
                }
            }
        }
        CardActions {
            SecondaryButton(
                text = stringResource(R.string.ext_process_open_detail),
                onClick = onOpenDetail,
                compact = true,
            )
        }
    }
}

@Composable
private fun DrawerHint(text: String) {
    Text(
        text = text,
        style = AStopTheme.typography.bodySmall,
        color = AStopTheme.colors.onSurfaceVariant,
    )
}

/** 前台服务类型位掩码（ServiceInfo.FOREGROUND_SERVICE_TYPE_*）到文案，按位序排列。 */
private val FGS_TYPES: List<Pair<Int, Int>> =
    listOf(
        0x1 to R.string.process_card_fgs_data_sync,
        0x2 to R.string.process_card_fgs_media_playback,
        0x4 to R.string.process_card_fgs_phone_call,
        0x8 to R.string.process_card_fgs_location,
        0x10 to R.string.process_card_fgs_connected_device,
        0x20 to R.string.process_card_fgs_media_projection,
        0x40 to R.string.process_card_fgs_camera,
        0x80 to R.string.process_card_fgs_microphone,
        0x100 to R.string.process_card_fgs_health,
        0x200 to R.string.process_card_fgs_remote_messaging,
        0x400 to R.string.process_card_fgs_system_exempted,
        0x800 to R.string.process_card_fgs_short_service,
        0x1000 to R.string.process_card_fgs_file_management,
        0x2000 to R.string.process_card_fgs_media_processing,
        0x40000000 to R.string.process_card_fgs_special_use,
    )

internal fun fgsTypeLabels(mask: Int): List<Int> =
    FGS_TYPES.filter { (bit, _) -> mask and bit != 0 }.map { it.second }

@Composable
internal fun ServiceRow(service: ProcessService) {
    val types = if (service.foreground) fgsTypeLabels(service.fgsType) else emptyList()
    val createdBootMs = service.createdBootMs
    val parts = types.map { stringResource(it) }.toMutableList()
    if (createdBootMs != null) {
        val elapsed = (SystemClock.elapsedRealtime() - createdBootMs).coerceAtLeast(0L)
        val uptime = rememberDuration(Duration.ofMillis(elapsed))
        parts += stringResource(R.string.process_card_service_uptime, uptime)
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = service.className.substringAfterLast('.'),
            style = AStopTheme.typography.body,
            color = AStopTheme.colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = service.className,
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (parts.isNotEmpty()) {
            Text(
                text = parts.joinToString(" · "),
                style = AStopTheme.typography.bodySmall,
                color = AStopTheme.colors.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
            if (service.foreground) {
                StatusBadge(
                    stringResource(R.string.ext_process_service_foreground),
                    AppStatusKind.Foreground,
                )
            }
            if (service.started) {
                StatusBadge(
                    stringResource(R.string.ext_process_service_started),
                    AppStatusKind.BackgroundRunning,
                )
            }
            if (service.boundClients > 0) {
                StatusBadge(
                    stringResource(R.string.ext_process_service_bound, service.boundClients),
                    AppStatusKind.NotRunning,
                )
            }
        }
    }
}
