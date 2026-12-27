package com.zeaolv.astop.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.CollapsibleSection
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.GateLeakInfo
import com.zeaolv.astop.sdk.Health
import com.zeaolv.astop.sdk.HealthLevel
import com.zeaolv.astop.sdk.HookStatusInfo
import com.zeaolv.astop.sdk.HookStatusState
import com.zeaolv.astop.sdk.KernelSource
import com.zeaolv.astop.sdk.UmmsRound
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatBytes
import com.zeaolv.astop.ui.common.rememberDateTime
import com.zeaolv.astop.ui.overview.capabilityRes

/** 每张卡片最多行数，避免卡片高度无界。 */
private const val CHUNK = 10

@StringRes
private fun sectionTitle(section: String): Int =
    when (section) {
        SECTION_DAEMON -> R.string.diag_daemon
        SECTION_PROBES -> R.string.diag_probe
        SECTION_KERNEL -> R.string.diag_kernel_source
        SECTION_CHECKS -> R.string.diag_checks
        else -> R.string.diag_detail_title
    }

@StringRes
private fun kernelExplainRes(s: KernelSource?): Int =
    when (s) {
        null -> R.string.diag_kernel_explain_none
        KernelSource.AUTO -> R.string.diag_kernel_explain_auto
        KernelSource.EBPF -> R.string.diag_kernel_explain_ebpf
        KernelSource.REKERNEL -> R.string.diag_kernel_explain_rekernel
        KernelSource.SYSTEM_HOOK -> R.string.diag_kernel_explain_hook
        KernelSource.OFF -> R.string.diag_kernel_explain_off
    }

@StringRes
private fun ummsSceneRes(scene: Int): Int? =
    when (scene) {
        1 -> R.string.diag_umms_scene_launch
        2 -> R.string.diag_umms_scene_pressure
        3 -> R.string.diag_umms_scene_scheduled
        4 -> R.string.diag_umms_scene_fast
        5 -> R.string.diag_umms_scene_selfcheck
        else -> null
    }

/** 最近一轮 UMMS 统计；无数据时调用方不绘制。 */
private fun LazyListScope.ummsCard(umms: UmmsRound) {
    item(key = "umms-round", contentType = "card") {
        val context = LocalContext.current
        GroupCard(title = stringResource(R.string.diag_umms_title)) {
            InfoRow(
                stringResource(R.string.diag_umms_scene),
                ummsSceneRes(umms.scene)?.let { stringResource(it) } ?: umms.scene.toString(),
            )
            InfoRow(
                stringResource(R.string.diag_umms_target),
                formatBytes(context, umms.targetKb * 1024),
            )
            InfoRow(
                stringResource(R.string.diag_umms_reclaimed),
                formatBytes(context, umms.reclaimedKb * 1024),
            )
            InfoRow(stringResource(R.string.diag_umms_candidates), umms.candidates.toString())
            InfoRow(stringResource(R.string.diag_umms_protected), umms.protectedCount.toString())
            InfoRow(stringResource(R.string.diag_umms_killed), umms.killed.toString())
        }
    }
}

/** 定位级别；不走规则定位、按固定签名装上的 hook 级别为 0 但状态正常，显示为"直接安装"。 */
@StringRes
private fun ruleLevelRes(h: HookStatusInfo): Int =
    when (h.level) {
        1 -> R.string.diag_rule_level_1
        2 -> R.string.diag_rule_level_2
        3 -> R.string.diag_rule_level_3
        else ->
            if (h.state == HookStatusState.OK) R.string.diag_rule_level_direct
            else R.string.diag_rule_level_0
    }

/** 问题规则：安装失败，或能力必需却未装上。 */
private fun HookStatusInfo.isProblem(): Boolean =
    state == HookStatusState.FAILED || (required && state != HookStatusState.OK)

/** 规则状态与漏网路径的纯文本，供一键复制。 */
internal fun hookRulesReport(hooks: List<HookStatusInfo>, leaks: List<GateLeakInfo>): String =
    buildString {
        appendLine("[rules] id | state | level | required | signature | reason")
        for (h in hooks.sortedBy { it.id }) {
            appendLine(
                "${h.id} | ${h.state.name} | L${h.level} | ${if (h.required) "req" else "-"} | ${h.signature} | ${h.reason}"
            )
        }
        appendLine("[gate_leaks]")
        for (l in leaks) {
            appendLine("uid=${l.uid} sig=${l.signature}")
            for (f in l.frames) appendLine("  $f")
        }
    }

private fun copyText(context: Context, text: String): Boolean {
    val cm =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    return runCatching { cm.setPrimaryClip(ClipData.newPlainText("astop-rules", text)) }.isSuccess
}

/** 复制规则状态与漏网路径。 */
@Composable
private fun CopyRulesButton(health: Health) {
    val context = LocalContext.current
    val copied = stringResource(R.string.diag_rules_copied)
    TextButton(
        stringResource(R.string.diag_rules_export),
        {
            if (copyText(context, hookRulesReport(health.hooks, health.gateLeaks))) {
                Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
            }
        },
        icon = AStopIcons.copy.outline,
        compact = true,
    )
}

/** 闸门漏网卡与规则定位卡，复制按钮在规则定位卡右下角；两者都没有数据时不绘制。 */
private fun LazyListScope.ruleDiagnostics(health: Health) {
    val hooks = health.hooks
    val leaks = health.gateLeaks
    if (hooks.isEmpty() && leaks.isEmpty()) return
    if (leaks.isNotEmpty()) {
        item(key = "gate-leaks", contentType = "card") {
            GroupCard(title = stringResource(R.string.diag_gate_leak_title)) {
                leaks.forEach { leak ->
                    var expanded by rememberSaveable(leak.signature) { mutableStateOf(false) }
                    CardBody {
                        CollapsibleSection(
                            title = stringResource(R.string.diag_gate_leak_uid, leak.uid),
                            subtitle = leak.signature,
                            expanded = expanded,
                            onToggle = { expanded = !expanded },
                        ) {
                            Text(
                                leak.frames.joinToString("\n"),
                                style = AStopTheme.typography.bodySmall,
                                color = AStopTheme.colors.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
                if (hooks.isEmpty()) CardBody { CardActions { CopyRulesButton(health) } }
            }
        }
    }
    // 只列问题项：失败，或能力必需却未装上
    val problems = hooks.filter { it.isProblem() }.sortedBy { it.id }
    if (hooks.isNotEmpty() && problems.isEmpty()) {
        item(key = "hook-rules-ok", contentType = "card") {
            GroupCard(title = stringResource(R.string.diag_rules_title)) {
                ListRow(
                    stringResource(R.string.diag_rules_all_ok, hooks.size),
                    trailing = { CopyRulesButton(health) },
                )
            }
        }
    }
    val chunks = problems.chunked(CHUNK)
    chunks.forEachIndexed { i, chunk ->
        item(key = "hook-rules-$i", contentType = "card") {
            GroupCard(title = if (i == 0) stringResource(R.string.diag_rules_title) else null) {
                chunk.forEach { h ->
                    val shown =
                        when {
                            h.isProblem() -> HealthLevel.DOWN
                            else -> HealthLevel.UNKNOWN
                        }
                    ListRow(
                        h.id,
                        subtitle = h.signature.ifEmpty { h.reason }.ifEmpty { null },
                        trailing = {
                            StatusBadge(
                                stringResource(ruleLevelRes(h)),
                                levelColor(shown),
                                size = BadgeSize.Small,
                            )
                        },
                    )
                }
                if (i == chunks.lastIndex) CardBody { CardActions { CopyRulesButton(health) } }
            }
        }
    }
}

/** 按 [section] 分派到各分区页；未知分区显示"未找到"。 */
@Composable
fun DiagnosticsDetailScreen(
    section: String,
    vm: DiagnosticsViewModel,
    monitor: HealthMonitorViewModel,
    onBack: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenNetApps: () -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val live by monitor.uiState.collectAsStateWithLifecycle()
    RecheckEffect(vm)
    if (section != SECTION_CHECKS) MonitorPollEffect(monitor)
    PageScaffold(
        stringResource(sectionTitle(section)),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            GlassIconButton(
                AStopIcons.refresh.outline,
                stringResource(R.string.action_refresh),
                {
                    vm.refresh()
                    monitor.refresh()
                },
            )
        },
    ) { padding ->
        PageList(padding) {
            when (section) {
                SECTION_DAEMON -> {
                    if (state.core?.safeMode == true)
                        item(key = "safe-mode", contentType = "notice") {
                            NoticeCard(
                                stringResource(R.string.health_safe_mode),
                                tint = AStopTheme.colors.warning,
                            )
                        }
                    daemonSection(state, vm, onOpenLogs)
                    live.health?.let { perfCard(it.perf) }
                    live.health?.umms?.let { ummsCard(it) }
                }
                SECTION_PROBES -> {
                    live.health?.let { probeDropNotice(it.probeChannels) }
                    probesCard(state.core?.probes, live.health?.probeChannels.orEmpty())
                    live.health?.let { ruleDiagnostics(it) }
                }
                SECTION_KERNEL -> {
                    kernelSection(state)
                    live.health?.let {
                        kernelAssistContent(it, live.core?.kernelSource, onOpenNetApps)
                    }
                }
                SECTION_CHECKS -> checksSection(state)
                else ->
                    item(key = "not-found", contentType = "card") {
                        EmptyHint(stringResource(R.string.diag_section_not_found))
                    }
            }
        }
    }
}

private fun LazyListScope.daemonSection(
    state: DiagnosticsUiState,
    vm: DiagnosticsViewModel,
    onOpenLogs: () -> Unit,
) {
    val core = state.core
    if (core == null) {
        item(key = "loading", contentType = "loading") { LoadingBox() }
        return
    }
    item(key = "daemon-status", contentType = "card") {
        GroupCard(title = stringResource(R.string.diag_status)) {
            ListRow(
                stringResource(R.string.diag_daemon),
                leadingIcon = AStopIcons.server.outline,
                iconTint = TileColors.Blue,
                trailing = {
                    StatusBadge(
                        stringResource(levelRes(core.daemon.level)),
                        levelColor(core.daemon.level),
                    )
                },
            )
            InfoRow(
                stringResource(R.string.diag_channel),
                stringResource(channelRes(core.channel)),
            )
        }
    }
    val vp = state.health?.vendorProps
    if (vp != null)
        item(key = "daemon-vendor-props", contentType = "card") {
            GroupCard(title = stringResource(R.string.diag_vendor_props)) {
                InfoRow(
                    stringResource(R.string.diag_vendor_rom),
                    if (vp.romGroups.isEmpty()) stringResource(R.string.diag_vendor_rom_generic)
                    else vp.romGroups.map { stringResource(vendorRomRes(it)) }.joinToString(" / "),
                )
                InfoRow(
                    stringResource(R.string.diag_vendor_applied),
                    stringResource(R.string.diag_vendor_applied_value, vp.applied, vp.desired),
                )
                if (vp.failed.isNotEmpty())
                    CardBody {
                        Text(
                            stringResource(R.string.diag_vendor_failed),
                            style = AStopTheme.typography.bodySmall,
                            color = AStopTheme.colors.onSurfaceVariant,
                        )
                        Text(
                            vp.failed.joinToString(separator = "\n"),
                            style = AStopTheme.typography.bodySmall,
                            color = AStopTheme.colors.onSurfaceVariant,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                if (vp.rebootRequired)
                    CardBody {
                        Text(
                            stringResource(R.string.diag_vendor_reboot),
                            style = AStopTheme.typography.bodySmall,
                            color = AStopTheme.colors.warning,
                        )
                    }
            }
        }
    if (core.daemonUpdatePending)
        item(key = "daemon-update", contentType = "notice") {
            NoticeCard(
                stringResource(R.string.diag_daemon_pending_text),
                icon = AStopIcons.refresh.outline,
                tint = AStopTheme.colors.info,
                actionText = if (state.busy) null else stringResource(R.string.updates_daemon_now),
                onAction = vm::applyDaemonUpdate,
            )
        }
    state.restarts.chunked(CHUNK).forEachIndexed { i, chunk ->
        item(key = "restarts-$i", contentType = "card") {
            GroupCard(title = if (i == 0) stringResource(R.string.diag_restarts) else null) {
                chunk.forEach { r ->
                    ListRow(
                        stringResource(restartRes(r.reason)),
                        subtitle = rememberDateTime(r.time),
                        leadingIcon = AStopIcons.history.outline,
                        iconTint = TileColors.Gray,
                    )
                }
            }
        }
    }
    item(key = "logs-entry", contentType = "card") {
        GroupCard {
            ListRow(
                stringResource(R.string.diag_logs),
                leadingIcon = AStopIcons.log.outline,
                iconTint = TileColors.Indigo,
                showChevron = true,
                onClick = onOpenLogs,
            )
        }
    }
}

private fun LazyListScope.kernelSection(state: DiagnosticsUiState) {
    val core = state.core
    if (core == null) {
        item(key = "loading", contentType = "loading") { LoadingBox() }
        return
    }
    item(key = "kernel-source", contentType = "card") {
        GroupCard {
            InfoRow(
                stringResource(R.string.diag_kernel_source),
                stringResource(kernelSourceRes(core.kernelSource)),
            )
            CardBody { BodyText(stringResource(kernelExplainRes(core.kernelSource))) }
        }
    }
    if (core.missingCapabilities.isEmpty()) return
    item(key = "kernel-missing", contentType = "card") {
        GroupCard(title = stringResource(R.string.diag_kernel_missing)) {
            core.missingCapabilities.take(CHUNK).forEach { id ->
                ListRow(
                    stringResource(capabilityRes(id)),
                    leadingIcon = AStopIcons.warning.outline,
                    iconTint = TileColors.Orange,
                )
            }
        }
    }
}

/** 每 10 行一张卡。 */
private fun LazyListScope.checksSection(state: DiagnosticsUiState) {
    val h = state.health
    if (h == null) {
        item(key = "loading", contentType = "loading") { LoadingBox() }
        return
    }
    if (h.checks.isEmpty())
        item(key = "checks-empty", contentType = "card") {
            EmptyHint(stringResource(R.string.diag_checks_empty))
        }
    h.checks.chunked(CHUNK).forEachIndexed { i, chunk ->
        item(key = "checks-$i", contentType = "card") {
            GroupCard { chunk.forEach { CheckRow(it) } }
        }
    }
}

/** 厂商属性的 ROM 分组名；未知分组按"通用"显示。 */
@StringRes
private fun vendorRomRes(group: String): Int =
    when (group) {
        "oplus" -> R.string.diag_vendor_rom_oplus
        "miui" -> R.string.diag_vendor_rom_miui
        "qti" -> R.string.diag_vendor_rom_qti
        else -> R.string.diag_vendor_rom_generic
    }
