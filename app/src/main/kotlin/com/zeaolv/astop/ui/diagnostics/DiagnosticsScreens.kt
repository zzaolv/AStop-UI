package com.zeaolv.astop.ui.diagnostics

import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.Channel
import com.zeaolv.astop.sdk.CoreStatus
import com.zeaolv.astop.sdk.ExtensionState
import com.zeaolv.astop.sdk.Health
import com.zeaolv.astop.sdk.HealthCheck
import com.zeaolv.astop.sdk.HealthLevel
import com.zeaolv.astop.sdk.KernelSource
import com.zeaolv.astop.sdk.RestartReason
import com.zeaolv.astop.ui.apps.extensionNameRes
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.settings.licenseSummary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@StringRes
internal fun levelRes(l: HealthLevel) =
    when (l) {
        HealthLevel.OK -> R.string.health_level_ok
        HealthLevel.DEGRADED -> R.string.health_level_degraded
        HealthLevel.DOWN -> R.string.health_level_down
        HealthLevel.UNKNOWN -> R.string.health_level_unknown
    }

@Composable
internal fun levelColor(l: HealthLevel): Color {
    val c = AStopTheme.colors
    return when (l) {
        HealthLevel.OK -> c.success
        HealthLevel.DEGRADED -> c.warning
        HealthLevel.DOWN -> c.danger
        HealthLevel.UNKNOWN -> c.onSurfaceVariant
    }
}

/** 已知检查项的标题；未知 id 与 `hook.*` 返回 null，由 [checkTitle] 兜底。 */
@StringRes
internal fun checkRes(id: String): Int? =
    when (id) {
        "daemon" -> R.string.diag_check_daemon
        "probe" -> R.string.diag_check_probe
        "license" -> R.string.diag_check_license
        "kernel_events" -> R.string.diag_check_kernel
        "database" -> R.string.diag_check_database
        "extensions" -> R.string.diag_check_extensions
        "btf" -> R.string.diag_check_btf
        "cgroup_freeze_node" -> R.string.diag_check_cgroup_freeze
        "binder_freeze" -> R.string.diag_check_binder_freeze
        "pidfd" -> R.string.diag_check_pidfd
        "kernel_source" -> R.string.diag_check_kernel_source
        "nobtf_pid_table" -> R.string.diag_check_nobtf_pid
        "gms_heartbeat" -> R.string.diag_check_gms_heartbeat
        else -> null
    }

@Composable
internal fun checkTitle(id: String): String {
    checkRes(id)?.let {
        return stringResource(it)
    }
    hookFeatureById(id)?.let {
        return stringResource(it.title)
    }
    if (id.startsWith("hook_ext.")) {
        val ext = id.removePrefix("hook_ext.")
        val nameRes = extensionNameRes(ext)
        val name = if (nameRes == R.string.ext_name_generic) ext else stringResource(nameRes)
        return stringResource(R.string.diag_hook_ext, name)
    }
    return if (id.startsWith("hook.")) {
        stringResource(R.string.diag_check_hook, id.removePrefix("hook."))
    } else id
}

private fun hookFeatureById(id: String): HookFeature? =
    if (id.startsWith("hook_feature.")) {
        HookFeature.entries.firstOrNull { it.name == id.removePrefix("hook_feature.") }
    } else null

/** gms 心跳修正的原因码转成可读文案。 */
@Composable
private fun gmsReasonText(detail: String): String =
    when (detail) {
        "version_too_old" -> stringResource(R.string.diag_gms_unsupported)
        "hook_install_failed" -> stringResource(R.string.diag_gms_install_failed)
        else -> stringResource(R.string.diag_gms_not_effective)
    }

/** 把检查项的原始 detail 转成可读文案；没有 detail 返回 null。 */
@Composable
internal fun checkSubtitle(id: String, detail: String?): String? {
    if (detail.isNullOrEmpty()) return null
    return when {
        id == "kernel_source" -> {
            val source = KernelSource.entries.firstOrNull { it.name.equals(detail, true) }
            if (source != null) stringResource(kernelSourceRes(source)) else detail
        }
        id == "nobtf_pid_table" ->
            detail.removePrefix("usage=").toFloatOrNull()?.let {
                stringResource(R.string.diag_detail_usage, (it * 100f).roundToInt())
            } ?: detail
        id == "gms_heartbeat" && !detail.startsWith("exceptions=") -> gmsReasonText(detail)
        id.startsWith("hook") || id == "gms_heartbeat" ->
            detail.removePrefix("exceptions=").toIntOrNull()?.let {
                stringResource(R.string.diag_detail_exceptions, it)
            }
        // 其余检查项的 detail 是机器串，不直接展示
        else -> null
    }
}

internal fun checkTile(id: String): Pair<ImageVector, Color> =
    when (id) {
        "daemon" -> AStopIcons.server.outline to TileColors.Blue
        "probe" -> AStopIcons.process.outline to TileColors.Purple
        "license" -> AStopIcons.key.outline to TileColors.Orange
        "kernel_events" -> AStopIcons.cpu.outline to TileColors.Indigo
        "database" -> AStopIcons.database.outline to TileColors.Teal
        "extensions" -> AStopIcons.extensions.outline to TileColors.Pink
        "btf" -> AStopIcons.file.outline to TileColors.Sky
        "cgroup_freeze_node" -> AStopIcons.frozen.outline to TileColors.Blue
        "binder_freeze" -> AStopIcons.link.outline to TileColors.Purple
        "pidfd" -> AStopIcons.process.outline to TileColors.Teal
        "kernel_source" -> AStopIcons.cpu.outline to TileColors.Indigo
        "nobtf_pid_table" -> AStopIcons.memory.outline to TileColors.Orange
        "gms_heartbeat" -> AStopIcons.cloud.outline to TileColors.Green
        else -> {
            val feature = hookFeatureById(id)
            when {
                feature != null -> feature.icon to feature.color
                id.startsWith("hook_ext.") -> AStopIcons.extensions.outline to TileColors.Pink
                id.startsWith("hook.") -> AStopIcons.shield.outline to TileColors.Pink
                else -> AStopIcons.info.outline to TileColors.Gray
            }
        }
    }

@StringRes
internal fun kernelSourceRes(s: KernelSource?) =
    when (s) {
        null -> R.string.value_none
        KernelSource.AUTO -> R.string.kernel_source_auto
        KernelSource.EBPF -> R.string.kernel_source_ebpf
        KernelSource.REKERNEL -> R.string.kernel_source_rekernel
        KernelSource.SYSTEM_HOOK -> R.string.kernel_source_hook
        KernelSource.OFF -> R.string.kernel_source_off
    }

@StringRes
internal fun channelRes(c: Channel?) =
    when (c) {
        null -> R.string.value_none
        Channel.BINDER -> R.string.channel_binder
        Channel.UDS -> R.string.channel_uds
        Channel.TCP -> R.string.channel_tcp
    }

@StringRes
internal fun restartRes(r: RestartReason) =
    when (r) {
        RestartReason.CRASH -> R.string.restart_crash
        RestartReason.UPDATE -> R.string.restart_update
        RestartReason.USER -> R.string.restart_user
        RestartReason.SUPERVISOR -> R.string.restart_supervisor
    }

internal enum class RowStatus {
    OK,
    WARN,
    ERROR,
    CHECKING,
    NEUTRAL,
}

private fun HealthLevel.toRowStatus(loading: Boolean) =
    when (this) {
        HealthLevel.OK -> RowStatus.OK
        HealthLevel.DEGRADED -> RowStatus.WARN
        HealthLevel.DOWN -> RowStatus.ERROR
        HealthLevel.UNKNOWN -> if (loading) RowStatus.CHECKING else RowStatus.NEUTRAL
    }

/** 排序用：错误在前、警告次之，其余同级。 */
private val RowStatus.rank: Int
    get() =
        when (this) {
            RowStatus.ERROR -> 0
            RowStatus.WARN -> 1
            else -> 2
        }

internal val RowStatus.isIssue: Boolean
    get() = this == RowStatus.ERROR || this == RowStatus.WARN

internal enum class ServiceKind {
    DAEMON,
    PROBE,
    KERNEL,
    DATABASE,
    EXTENSIONS,
    LICENSE,
}

internal sealed interface HomeItem {
    val status: RowStatus

    /** 服务行；[checks] 是与它指同一件事的检查项。 */
    data class Service(
        val kind: ServiceKind,
        override val status: RowStatus,
        val checks: List<HealthCheck> = emptyList(),
    ) : HomeItem

    data class Check(val check: HealthCheck, override val status: RowStatus) : HomeItem
}

private fun serviceKindOf(checkId: String): ServiceKind? =
    when (checkId) {
        "daemon" -> ServiceKind.DAEMON
        "probe" -> ServiceKind.PROBE
        "kernel_events",
        "kernel_source" -> ServiceKind.KERNEL
        "database" -> ServiceKind.DATABASE
        "extensions" -> ServiceKind.EXTENSIONS
        "license" -> ServiceKind.LICENSE
        else -> null
    }

/** 合并服务行与检查项：同一件事只留服务行并取更严重的状态，其余未通过项单列；异常在前，同级保持原顺序。 */
internal fun homeItems(
    services: List<Pair<ServiceKind, RowStatus>>,
    checks: List<HealthCheck>,
): List<HomeItem> {
    val kinds = services.map { it.first }.toSet()
    val (merged, others) =
        checks.partition { c -> serviceKindOf(c.id)?.let { it in kinds } == true }
    val rows = services.map { (kind, own) ->
        val same = merged.filter { serviceKindOf(it.id) == kind }
        val worst =
            (same.map { it.level.toRowStatus(false) }.filter { it.isIssue } + own).minBy { it.rank }
        // 同级时保留服务行自身的状态
        HomeItem.Service(kind, if (worst.rank < own.rank) worst else own, same)
    }
    val rest =
        others
            .filter { it.level != HealthLevel.OK }
            .map {
                val limited =
                    it.id == "gms_heartbeat" &&
                        it.detail == "version_too_old" &&
                        it.level == HealthLevel.DEGRADED
                HomeItem.Check(it, if (limited) RowStatus.NEUTRAL else it.level.toRowStatus(false))
            }
    return (rows + rest).sortedBy { it.status.rank }
}

/** 各服务行自身的状态；[core] 尚未取到时只有守护进程一行。 */
internal fun serviceStatuses(
    core: CoreStatus?,
    health: Health?,
    loading: Boolean,
    firstCheck: Boolean,
    daemonUnreachable: Boolean,
): List<Pair<ServiceKind, RowStatus>> {
    if (core == null) {
        val status = if (daemonUnreachable) RowStatus.ERROR else RowStatus.CHECKING
        return listOf(ServiceKind.DAEMON to status)
    }
    val level = core.daemon.level.toRowStatus(firstCheck)
    val daemon =
        when {
            daemonUnreachable -> RowStatus.ERROR
            core.safeMode && !level.isIssue -> RowStatus.WARN
            else -> level
        }
    val probe =
        when {
            core.probes.isEmpty() -> RowStatus.NEUTRAL
            core.probes.all { it.connected && !it.outdated } -> RowStatus.OK
            else -> RowStatus.WARN
        }
    val kernel =
        when {
            core.kernelSource == null || core.kernelSource == KernelSource.OFF -> RowStatus.WARN
            core.missingCapabilities.isNotEmpty() -> RowStatus.WARN
            else -> RowStatus.OK
        }
    val db = health?.checks?.firstOrNull { it.id == "database" }
    val database =
        when {
            db != null -> db.level.toRowStatus(loading)
            loading -> RowStatus.CHECKING
            else -> RowStatus.NEUTRAL
        }
    val ext = core.extensions.map { it.health.level.toRowStatus(false) }
    val extensions =
        ext.filter { it.isIssue }.minByOrNull { it.rank }
            ?: if (RowStatus.NEUTRAL in ext) RowStatus.NEUTRAL else RowStatus.OK
    return listOf(
        ServiceKind.DAEMON to daemon,
        ServiceKind.PROBE to probe,
        ServiceKind.KERNEL to kernel,
        ServiceKind.DATABASE to database,
        ServiceKind.EXTENSIONS to extensions,
        ServiceKind.LICENSE to core.license.level.toRowStatus(false),
    )
}

internal enum class HomeSummary {
    CHECKING,
    DAEMON_DOWN,
    ISSUES,
    OK,
}

internal fun homeSummary(
    daemonDown: Boolean,
    coreLoaded: Boolean,
    healthLoaded: Boolean,
    issues: Int,
): HomeSummary =
    when {
        daemonDown -> HomeSummary.DAEMON_DOWN
        !coreLoaded -> HomeSummary.CHECKING
        issues > 0 -> HomeSummary.ISSUES
        !healthLoaded -> HomeSummary.CHECKING
        else -> HomeSummary.OK
    }

/** 行首状态图标：正常 √、异常 !、检查中转圈；不只靠颜色区分。 */
@Composable
private fun StatusIcon(status: RowStatus) {
    val c = AStopTheme.colors
    when (status) {
        RowStatus.CHECKING ->
            Box(Modifier.size(STATUS_ICON_SIZE), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(STATUS_SPINNER_SIZE),
                    strokeWidth = 2.dp,
                    color = c.onSurfaceVariant,
                )
            }
        else -> {
            val (icon, tint) =
                when (status) {
                    RowStatus.OK -> AStopIcons.checkCircle.outline to c.success
                    RowStatus.WARN -> AStopIcons.warning.outline to c.warning
                    RowStatus.ERROR -> AStopIcons.error.outline to c.danger
                    else -> AStopIcons.info.outline to c.onSurfaceVariant
                }
            IconTile(icon = icon, tint = tint, size = STATUS_ICON_SIZE)
        }
    }
}

private val STATUS_ICON_SIZE = 36.dp
private val STATUS_SPINNER_SIZE = 20.dp
private const val RECHECK_INTERVAL_MS = 10_000L

/** STARTED 期间每 10 秒静默复查健康状态。 */
@Composable
internal fun RecheckEffect(vm: DiagnosticsViewModel) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, vm) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(RECHECK_INTERVAL_MS)
                vm.refresh(silent = true)
            }
        }
    }
}

@Composable
private fun ServiceRow(
    title: String,
    status: RowStatus,
    value: String,
    subValue: String? = null,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    ListRow(
        title,
        subtitle = subtitle,
        leading = { StatusIcon(status) },
        trailing = {
            Column(
                Modifier.widthIn(max = VALUE_MAX_WIDTH),
                horizontalAlignment = Alignment.End,
            ) {
                Text(
                    value,
                    style = AStopTheme.typography.body,
                    color = AStopTheme.colors.onSurface,
                    textAlign = TextAlign.End,
                )
                if (subValue != null)
                    Text(
                        subValue,
                        style = AStopTheme.typography.bodySmall,
                        color = AStopTheme.colors.onSurfaceVariant,
                        textAlign = TextAlign.End,
                    )
            }
        },
        showChevron = true,
        onClick = onClick,
    )
}

private val VALUE_MAX_WIDTH = 160.dp

@Composable
fun DiagnosticsScreen(
    vm: DiagnosticsViewModel,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenLogs: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenDatabase: () -> Unit = {},
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val resolver = LocalContext.current.contentResolver
    val exporter =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/zip")
        ) { uri ->
            if (uri != null) {
                // 导出失败时删掉 SAF 已创建的空文件，删除失败忽略
                vm.exportBundle(uri) {
                    runCatching { DocumentsContract.deleteDocument(resolver, it) }
                }
            }
        }
    RecheckEffect(vm)
    PageScaffold(
        stringResource(R.string.settings_diagnostics),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            GlassIconButton(
                AStopIcons.refresh.outline,
                stringResource(R.string.action_refresh),
                { vm.refresh() },
            )
        },
    ) { padding ->
        val services =
            serviceStatuses(
                state.core,
                state.health,
                state.loading,
                state.loading && state.lastChecked == null,
                state.daemonUnreachable,
            )
        val homeRows = homeItems(services, state.health?.checks.orEmpty())
        PageList(padding) {
            item(key = "summary", contentType = "card") { SummaryCard(state, homeRows) }
            if (state.daemonUnreachable)
                item(key = "daemon-unreachable", contentType = "notice") {
                    NoticeCard(
                        stringResource(R.string.health_daemon_unreachable),
                        tint = AStopTheme.colors.danger,
                    )
                }
            if (state.core?.safeMode == true)
                item(key = "safe-mode", contentType = "notice") {
                    NoticeCard(
                        stringResource(R.string.health_safe_mode),
                        tint = AStopTheme.colors.warning,
                    )
                }
            item(key = "checks", contentType = "card") {
                GroupCard(title = stringResource(R.string.diag_checks)) {
                    val own = services.toMap()
                    homeRows.forEach { row ->
                        when (row) {
                            is HomeItem.Check -> CheckRow(row.check)
                            is HomeItem.Service ->
                                ServiceEntry(
                                    row,
                                    upgraded = row.status != own[row.kind],
                                    state,
                                    onOpenDetail,
                                    onOpenExtensions,
                                    onOpenAccount,
                                    onOpenDatabase,
                                )
                        }
                    }
                    state.health?.let { h ->
                        ListRow(
                            stringResource(R.string.diag_checks_view_all, h.checks.size),
                            showChevron = true,
                            onClick = { onOpenDetail(SECTION_CHECKS) },
                        )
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
                    ListRow(
                        stringResource(R.string.diag_export_bundle),
                        subtitle = stringResource(R.string.diag_export_bundle_hint),
                        leadingIcon = AStopIcons.exportData.outline,
                        iconTint = TileColors.Blue,
                        onClick = { exporter.launch("astop-diagnostics.zip") },
                        enabled = !state.busy,
                    )
                }
            }
        }
    }
}

internal const val SECTION_DAEMON = "daemon"
internal const val SECTION_PROBES = "probes"
internal const val SECTION_KERNEL = "kernel"
internal const val SECTION_CHECKS = "checks"

/** 单项检查行，总览与「全部检查项」共用。 */
@Composable
internal fun CheckRow(c: com.zeaolv.astop.sdk.HealthCheck) {
    val (icon, tint) = checkTile(c.id)
    ListRow(
        checkTitle(c.id),
        subtitle = checkSubtitle(c.id, c.detail),
        leadingIcon = icon,
        iconTint = tint,
        trailing = {
            StatusBadge(
                stringResource(levelRes(c.level)),
                levelColor(c.level),
                size = BadgeSize.Small,
            )
        },
    )
}

/** 结论卡：状态图标、一句话结论与上次检查时间。 */
@Composable
private fun SummaryCard(state: DiagnosticsUiState, rows: List<HomeItem>) {
    val issues = rows.count { it.status.isIssue }
    val summary =
        homeSummary(
            daemonDown = state.daemonUnreachable || state.core?.daemon?.level == HealthLevel.DOWN,
            coreLoaded = state.core != null,
            healthLoaded = state.health != null,
            issues = issues,
        )
    val title =
        when (summary) {
            HomeSummary.CHECKING -> stringResource(R.string.diag_checking)
            HomeSummary.DAEMON_DOWN -> stringResource(R.string.diag_summary_daemon_down)
            HomeSummary.ISSUES ->
                pluralStringResource(R.plurals.diag_summary_issues, issues, issues)
            HomeSummary.OK -> stringResource(R.string.diag_summary_ok)
        }
    val status =
        when (summary) {
            HomeSummary.CHECKING -> RowStatus.CHECKING
            HomeSummary.DAEMON_DOWN -> RowStatus.ERROR
            HomeSummary.ISSUES ->
                if (rows.any { it.status == RowStatus.ERROR }) RowStatus.ERROR else RowStatus.WARN
            HomeSummary.OK -> RowStatus.OK
        }
    val last = state.lastChecked
    GroupCard {
        ListRow(
            title,
            subtitle =
                if (last != null) stringResource(R.string.diag_last_check, rememberTimeText(last))
                else null,
            leading = { StatusIcon(status) },
        )
    }
}

/** 状态对应的级别文字；非异常时用 [fallback]。 */
@StringRes
private fun statusLevelRes(status: RowStatus, fallback: HealthLevel): Int =
    levelRes(
        when (status) {
            RowStatus.ERROR -> HealthLevel.DOWN
            RowStatus.WARN -> HealthLevel.DEGRADED
            else -> fallback
        }
    )

/** 一个服务行；[upgraded] 表示状态被同名检查项提高，需补上级别文字。 */
@Composable
private fun ServiceEntry(
    row: HomeItem.Service,
    upgraded: Boolean,
    state: DiagnosticsUiState,
    onOpenDetail: (String) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenDatabase: () -> Unit,
) {
    val details = row.checks.mapNotNull { checkSubtitle(it.id, it.detail) }.distinct()
    val level = if (upgraded) stringResource(statusLevelRes(row.status, HealthLevel.OK)) else null

    @Composable
    fun Entry(title: Int, value: String, subValue: String? = level, onClick: () -> Unit) {
        ServiceRow(
            stringResource(title),
            row.status,
            value,
            subValue,
            // 与右侧值相同的说明不重复显示
            subtitle = details.filter { it != value }.joinToString(" · ").ifEmpty { null },
            onClick = onClick,
        )
    }

    val core = state.core
    if (core == null) {
        Entry(R.string.diag_daemon, stringResource(R.string.diag_checking)) {
            onOpenDetail(SECTION_DAEMON)
        }
        return
    }
    when (row.kind) {
        ServiceKind.DAEMON ->
            Entry(
                R.string.diag_daemon,
                stringResource(statusLevelRes(row.status, core.daemon.level)),
                stringResource(channelRes(core.channel)),
            ) {
                onOpenDetail(SECTION_DAEMON)
            }
        ServiceKind.PROBE ->
            Entry(
                R.string.diag_probe,
                stringResource(
                    R.string.diag_probes_value,
                    core.probes.count { it.connected },
                    core.probes.size,
                ),
                subValue =
                    if (core.probes.any { it.outdated })
                        stringResource(R.string.probe_pending_reboot)
                    else level,
            ) {
                onOpenDetail(SECTION_PROBES)
            }
        ServiceKind.KERNEL ->
            Entry(R.string.diag_kernel_source, stringResource(kernelSourceRes(core.kernelSource))) {
                onOpenDetail(SECTION_KERNEL)
            }
        ServiceKind.DATABASE -> {
            val db = state.health?.checks?.firstOrNull { it.id == "database" }
            Entry(
                R.string.diag_check_database,
                if (db != null) stringResource(statusLevelRes(row.status, db.level))
                else stringResource(R.string.diag_db_value_idle),
                subValue = null,
                onClick = onOpenDatabase,
            )
        }
        ServiceKind.EXTENSIONS ->
            Entry(
                R.string.diag_check_extensions,
                stringResource(
                    R.string.diag_ext_running_value,
                    core.extensions.count { it.state == ExtensionState.RUNNING },
                ),
                onClick = onOpenExtensions,
            )
        ServiceKind.LICENSE ->
            Entry(
                R.string.diag_check_license,
                licenseSummary(state.license),
                onClick = onOpenAccount,
            )
    }
}

@Composable
private fun rememberTimeText(instant: Instant): String =
    remember(instant) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM)
            .withZone(ZoneId.systemDefault())
            .format(instant)
    }
