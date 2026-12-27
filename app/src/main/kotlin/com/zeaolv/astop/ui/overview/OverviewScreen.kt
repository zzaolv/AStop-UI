package com.zeaolv.astop.ui.overview

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.data.LocalAppContainer
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.SectionLabel
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.glass.GlassSurface
import com.zeaolv.astop.designsystem.glass.LocalChromeBackdrop
import com.zeaolv.astop.designsystem.glass.LocalLayerBackdrop
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardDensity
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.designsystem.theme.tnum
import com.zeaolv.astop.sdk.AccountSession
import com.zeaolv.astop.sdk.Channel
import com.zeaolv.astop.sdk.CoreStatus
import com.zeaolv.astop.sdk.DeviceMetrics
import com.zeaolv.astop.sdk.HealthLevel
import com.zeaolv.astop.sdk.KernelSource
import com.zeaolv.astop.sdk.LicenseState
import com.zeaolv.astop.ui.apps.RunningEntryCard
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LocalClock
import com.zeaolv.astop.ui.common.LocalTabActive
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.collectWhileActive
import com.zeaolv.astop.ui.diagnostics.SECTION_DAEMON
import com.zeaolv.astop.ui.diagnostics.SECTION_KERNEL
import com.zeaolv.astop.ui.diagnostics.SECTION_PROBES
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.log10
import kotlin.math.roundToInt

/** 概览页入口：收集状态并把导航事件交给外层。 */
@Composable
fun OverviewRoute(
    viewModel: OverviewViewModel,
    bottomInset: Dp,
    onOpenRunning: () -> Unit,
    onOpenLicense: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenHealth: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // 滑到别的标签页后停止实时指标（相邻页仍在组合中）
    val metrics = viewModel.metrics.collectWhileActive()
    val notices = LocalAppContainer.current.announcements
    val active = LocalTabActive.current
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(active, owner, notices) {
        if (active) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { notices.observe() }
    }
    val notice by notices.visible.collectAsStateWithLifecycle()
    OverviewScreen(
        state = state,
        metrics = { metrics.value },
        announcement =
            notice?.let { n ->
                @Composable {
                    AStopCard(Modifier.fillMaxWidth()) {
                        Text(n.title, style = AStopTheme.typography.titleSmall)
                        Text(n.body, style = AStopTheme.typography.body)
                        Row {
                            if (n.action == "updates")
                                TextButton(stringResource(R.string.settings_updates), onOpenUpdates)
                            if (n.action == "extensions")
                                TextButton(
                                    stringResource(R.string.ext_center_title),
                                    onOpenExtensions,
                                )
                            TextButton(
                                stringResource(R.string.action_dismiss),
                                { notices.dismiss(n) },
                            )
                        }
                    }
                }
            },
        bottomInset = bottomInset,
        onOpenRunning = onOpenRunning,
        onAction = { action ->
            when (action) {
                OverviewAction.OPEN_APPS -> onOpenRunning()
                OverviewAction.ACTIVATE_LICENSE -> onOpenLicense()
                OverviewAction.RETRY_CONNECTION -> viewModel.retryConnection()
                OverviewAction.OPEN_DIAGNOSTICS -> onOpenDiagnostics()
            }
        },
        onOpenAccount = onOpenAccount,
        onMessageDismiss = viewModel::messageShown,
        onOpenHealth = onOpenHealth,
    )
}

/**
 * 概览页：异常提示（仅异常时）→ 健康提示 → 实时指标 → 正在运行卡 → 系统信息卡；右上角头像进入账号中心。 [metrics] 以 lambda 传入，只有指标卡读取它，刷新（2～5
 * 秒随机间隔）不会重组整页。
 */
@Composable
fun OverviewScreen(
    state: OverviewUiState,
    metrics: () -> DeviceMetrics?,
    bottomInset: Dp,
    onAction: (OverviewAction) -> Unit,
    onOpenRunning: () -> Unit,
    onOpenAccount: () -> Unit,
    onMessageDismiss: () -> Unit,
    versions: SystemVersions = SystemVersions.current(),
    announcement: (@Composable () -> Unit)? = null,
    onOpenHealth: (String) -> Unit = {},
) {
    val clock = LocalClock.current
    val now = remember(clock) { clock.instant() }
    PageScaffold(
        title = stringResource(R.string.tab_overview),
        hosted = true,
        bottomInset = bottomInset,
        actions = {
            AvatarButton(
                session = state.session,
                attention = licenseNeedsAttention(state.license, now),
                onClick = onOpenAccount,
            )
        },
        message = state.message,
        onMessageDismiss = onMessageDismiss,
    ) { padding ->
        PageList(padding) {
            if (state.primaryAction != OverviewAction.OPEN_APPS) {
                item(key = "attention", contentType = "notice") {
                    AttentionNotice(state.primaryAction, onAction)
                }
            }
            if (state.hasHealthIssues) {
                item(key = "health", contentType = "health") {
                    HealthCard(state, onOpenHealth)
                }
            }
            if (announcement != null)
                item(key = "announcement", contentType = "notice") { announcement() }
            item(key = "metrics", contentType = "metrics") { MetricsCard(metrics) }
            item(key = "running", contentType = "running") {
                RunningEntryCard(state.runningCounts, state.runningIcons, onOpenRunning)
            }
            item(key = "system", contentType = "system") {
                SystemInfoCard(state.core, versions)
            }
        }
    }
}

/** 异常提示：未授权 / 守护进程不可达 / 安全模式时给出一句话和一个动作；正常时不显示。 */
@Composable
private fun AttentionNotice(action: OverviewAction, onAction: (OverviewAction) -> Unit) {
    val colors = AStopTheme.colors
    val (text, button, tint) =
        when (action) {
            OverviewAction.ACTIVATE_LICENSE ->
                Triple(R.string.protection_unlicensed, R.string.action_activate, colors.warning)
            OverviewAction.RETRY_CONNECTION ->
                Triple(R.string.protection_daemon_down, R.string.action_recheck, colors.danger)
            OverviewAction.OPEN_DIAGNOSTICS ->
                Triple(
                    R.string.protection_safe_mode,
                    R.string.action_open_diagnostics,
                    colors.warning,
                )
            OverviewAction.OPEN_APPS -> return
        }
    NoticeCard(
        text = stringResource(text),
        icon = AStopIcons.warning.outline,
        tint = tint,
        actionText = stringResource(button),
        onAction = { onAction(action) },
    )
}

/** 内核事件源名称：系统挂钩源按厂商显示 Hans / Millet / vivo，其余沿用通用名。 */
@StringRes
internal fun kernelSourceNameRes(source: KernelSource?, manufacturer: String, brand: String): Int {
    val maker = manufacturer.lowercase()
    val b = brand.lowercase()
    fun isAny(vararg names: String) = names.any { it == maker || it == b }
    return when (source) {
        null -> R.string.home_kernel_unknown
        KernelSource.EBPF -> R.string.home_kernel_astop
        KernelSource.REKERNEL -> R.string.home_kernel_rekernel
        KernelSource.OFF -> R.string.kernel_source_off
        KernelSource.AUTO -> R.string.kernel_source_auto
        KernelSource.SYSTEM_HOOK ->
            when {
                isAny("oppo", "oneplus", "realme") -> R.string.home_kernel_hans
                isAny("xiaomi", "redmi", "poco") -> R.string.home_kernel_millet
                isAny("vivo", "iqoo") -> R.string.home_kernel_vivo
                else -> R.string.kernel_source_hook
            }
    }
}

/** 系统信息卡显示的版本；截图测试传固定值（内核版本取自运行环境，各机器不同）。 */
@Immutable
data class SystemVersions(val androidRelease: String, val sdkInt: Int, val kernel: String) {
    companion object {
        fun current(): SystemVersions =
            SystemVersions(
                Build.VERSION.RELEASE,
                Build.VERSION.SDK_INT,
                System.getProperty("os.version").orEmpty(),
            )
    }
}

private val SHORT_KERNEL_REGEX = Regex("""^(\d+\.\d+(?:\.\d+)?(?:-android\d+)?)""")

/** 精简内核版本号：例如 `6.6.89-android15-8-g1a2b3c` → `6.6.89-android15`，无 `-androidXX` 时取 `X.Y.Z`。 */
internal fun formatShortKernelVersion(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return trimmed
    return SHORT_KERNEL_REGEX.find(trimmed)?.groupValues?.get(1) ?: trimmed.substringBefore(' ')
}

/** 系统信息卡：内核事件源（来源 + 接入方式与连接状态徽章）、守护进程通信通道、Android 版本、精简内核版本（不可复制）。 */
@Composable
private fun SystemInfoCard(core: CoreStatus?, versions: SystemVersions) {
    val colors = AStopTheme.colors
    val source = core?.kernelSource
    val connected =
        core != null &&
            core.daemon.level != HealthLevel.DOWN &&
            source != null &&
            source != KernelSource.OFF
    val name = stringResource(kernelSourceNameRes(source, Build.MANUFACTURER, Build.BRAND))
    val kernelMode =
        when (source) {
            KernelSource.EBPF -> stringResource(R.string.home_kernel_mode_ebpf)
            KernelSource.REKERNEL -> stringResource(R.string.home_kernel_mode_netlink)
            KernelSource.SYSTEM_HOOK -> stringResource(R.string.home_kernel_mode_hook)
            else -> null
        }
    val channel =
        when (core?.channel) {
            Channel.BINDER -> stringResource(R.string.home_channel_binder)
            Channel.UDS -> stringResource(R.string.home_channel_uds)
            Channel.TCP -> stringResource(R.string.home_channel_tcp)
            null -> stringResource(R.string.value_none)
        }
    val state =
        stringResource(
            if (connected) R.string.home_conn_connected else R.string.home_conn_disconnected
        )
    val kernelStatusBadge =
        if (kernelMode != null) stringResource(R.string.home_kernel_subtitle, kernelMode, state)
        else state
    val statusColor = if (connected) colors.success else colors.warning
    val shortKernel = remember(versions.kernel) { formatShortKernelVersion(versions.kernel) }
    val valueStyle = AStopTheme.typography.bodySmall.tnum()
    GroupCard(
        title = stringResource(R.string.home_system_title),
        density = CardDensity.Compact,
    ) {
        ListRow(
            title = stringResource(R.string.diag_check_kernel_source),
            leadingIcon = AStopIcons.cpu.outline,
            iconTint = TileColors.Indigo,
            trailing = {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = name,
                        style = valueStyle,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                    StatusBadge(
                        text = kernelStatusBadge,
                        color = statusColor,
                        icon =
                            if (connected) AStopIcons.checkCircle.outline
                            else AStopIcons.warning.outline,
                        size = BadgeSize.Small,
                    )
                }
            },
        )
        ListRow(
            title = stringResource(R.string.home_daemon_channel),
            leadingIcon = AStopIcons.link.outline,
            iconTint = TileColors.Blue,
            trailing = {
                Text(
                    text = channel,
                    style = valueStyle,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            },
        )
        ListRow(
            title = stringResource(R.string.home_android_version),
            leadingIcon = AStopIcons.info.outline,
            iconTint = TileColors.Green,
            trailing = {
                Text(
                    text =
                        stringResource(
                            R.string.home_android_value,
                            versions.androidRelease,
                            versions.sdkInt,
                        ),
                    style = valueStyle,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            },
        )
        ListRow(
            title = stringResource(R.string.home_kernel_version),
            leadingIcon = AStopIcons.terminal.outline,
            iconTint = TileColors.Orange,
            trailing = {
                Text(
                    text = shortKernel.ifEmpty { stringResource(R.string.value_none) },
                    style = valueStyle,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = KERNEL_TEXT_MAX_WIDTH),
                )
            },
        )
    }
}

private val KERNEL_TEXT_MAX_WIDTH = 200.dp

/** 已知缺失能力的说明；未知项给通用文案（不展示机器可读短串）。 */
@StringRes
internal fun capabilityRes(id: String): Int =
    when (id) {
        "btf" -> R.string.cap_btf
        "kernel_event_source" -> R.string.cap_kernel_event_source
        "selinux_rules" -> R.string.cap_selinux_rules
        "vendor_hook" -> R.string.cap_vendor_hook
        else -> R.string.cap_unknown
    }

/** 健康卡片：列出缺失项与影响（`DEGRADED`），点击进入对应诊断分区。 */
@Composable
private fun HealthCard(state: OverviewUiState, onOpenHealth: (String) -> Unit) {
    val colors = AStopTheme.colors
    Column {
        SectionLabel(stringResource(R.string.health_title))
        GroupCard {
            if (state.daemonUnreachable) {
                HealthRow(stringResource(R.string.health_daemon_unreachable), colors.danger) {
                    onOpenHealth(SECTION_DAEMON)
                }
            }
            if (state.core?.safeMode == true) {
                HealthRow(stringResource(R.string.health_safe_mode), colors.warning) {
                    onOpenHealth(SECTION_DAEMON)
                }
            }
            state.core
                ?.probes
                ?.filter { !it.connected }
                ?.forEach { probe ->
                    HealthRow(
                        stringResource(R.string.health_probe_disconnected, probe.process),
                        colors.warning,
                    ) {
                        onOpenHealth(SECTION_PROBES)
                    }
                }
            if (state.core?.probes?.any { it.outdated } == true) {
                HealthRow(stringResource(R.string.health_probe_outdated), colors.warning) {
                    onOpenHealth(SECTION_PROBES)
                }
            }
            state.core?.missingCapabilities?.forEach { id ->
                HealthRow(stringResource(capabilityRes(id)), colors.warning) {
                    onOpenHealth(SECTION_KERNEL)
                }
            }
        }
    }
}

@Composable
private fun HealthRow(text: String, tint: Color, onClick: () -> Unit) {
    ListRow(
        title = text,
        leading = {
            IconTile(
                icon = AStopIcons.warning.outline,
                tint = tint,
                size = 32.dp,
                iconSize = 18.dp,
            )
        },
        showChevron = true,
        onClick = onClick,
    )
}

/** 占用率档位。 */
internal enum class UsageLevel {
    NORMAL,
    HIGH,
    CRITICAL,
}

private const val USAGE_HIGH = 0.8f
private const val USAGE_CRITICAL = 0.9f

internal fun usageLevel(fraction: Float): UsageLevel =
    when {
        fraction >= USAGE_CRITICAL -> UsageLevel.CRITICAL
        fraction >= USAGE_HIGH -> UsageLevel.HIGH
        else -> UsageLevel.NORMAL
    }

/** 档位对应的颜色；未到档时用 [normal]。 */
@Composable
private fun usageColor(fraction: Float, normal: Color): Color =
    when (usageLevel(fraction)) {
        UsageLevel.NORMAL -> normal
        UsageLevel.HIGH -> AStopTheme.colors.warning
        UsageLevel.CRITICAL -> AStopTheme.colors.danger
    }

private const val SWAP_RING_ALPHA = 0.55f
private val RING_CELL_MAX_SIZE = 200.dp

/** 实时指标卡：左 CPU 单环+上传网速弧线，右内存/Swap 双环+下载网速弧线。 */
@Composable
private fun MetricsCard(metrics: () -> DeviceMetrics?) {
    val m = metrics()
    val cpuProgress = ((m?.cpuPercent ?: 0) / 100f).coerceIn(0f, 1f)
    val cpuText = if (m == null) "–" else "${m.cpuPercent.coerceIn(0, 100)}%"
    val memProgress =
        when {
            m == null -> 0f
            m.memTotalKb > 0L ->
                ((m.memTotalKb - m.memAvailableKb).coerceAtLeast(0L).toFloat() / m.memTotalKb)
                    .coerceIn(0f, 1f)
            else -> (m.memoryUsedPercent / 100f).coerceIn(0f, 1f)
        }
    val swapProgress =
        when {
            m == null || m.swapTotalKb <= 0L -> 0f
            else ->
                ((m.swapTotalKb - m.swapFreeKb).coerceAtLeast(0L).toFloat() / m.swapTotalKb)
                    .coerceIn(0f, 1f)
        }
    val memMainText =
        if (m == null) "–" else stringResource(R.string.home_metric_mem_main, memProgress * 100f)
    val memSwapText =
        if (m == null) "–" else stringResource(R.string.home_metric_mem_swap, swapProgress * 100f)
    val txBytes = m?.netTxBytesPerSec ?: 0L
    val rxBytes = m?.netRxBytesPerSec ?: 0L

    Column {
        SectionLabel(stringResource(R.string.metrics_title))
        AStopCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = Spacing.Xl, horizontal = Spacing.Md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetricDisplayUnit(
                    modifier = Modifier.weight(1f),
                    networkProgress = networkArcProgress(txBytes),
                    networkStartAngle = 135f,
                    mainContent = {
                        StatusRing(
                            modifier = Modifier.fillMaxSize(),
                            progress = cpuProgress,
                            label = stringResource(R.string.metric_cpu),
                            value = cpuText,
                        )
                    },
                    arrowRotationDeg = 90f,
                    speedBytesPerSec = m?.netTxBytesPerSec,
                )
                MetricDisplayUnit(
                    modifier = Modifier.weight(1f),
                    networkProgress = networkArcProgress(rxBytes),
                    networkStartAngle = -45f,
                    mainContent = {
                        DoubleStatusRing(
                            modifier = Modifier.fillMaxSize(),
                            outerProgress = memProgress,
                            innerProgress = swapProgress,
                            label = stringResource(R.string.metric_memory),
                            outerLabel = memMainText,
                            innerLabel = memSwapText,
                        )
                    },
                    arrowRotationDeg = -90f,
                    speedBytesPerSec = m?.netRxBytesPerSec,
                )
            }
        }
    }
}

private const val LINEAR_THRESHOLD_BPS = 1_000_000L
private const val MAX_BPS_FOR_SCALE = 100_000_000L
private const val PROGRESS_FOR_LINEAR_PART = 0.3f

private fun networkArcProgress(bytesPerSec: Long): Float {
    val speedBps = bytesPerSec.coerceAtLeast(0L) * 8L
    if (speedBps <= 0L) return 0f
    return if (speedBps < LINEAR_THRESHOLD_BPS) {
            (speedBps.toFloat() / LINEAR_THRESHOLD_BPS) * PROGRESS_FOR_LINEAR_PART
        } else {
            val clamped = speedBps.coerceIn(LINEAR_THRESHOLD_BPS, MAX_BPS_FOR_SCALE)
            val logRange =
                log10(MAX_BPS_FOR_SCALE.toFloat()) - log10(LINEAR_THRESHOLD_BPS.toFloat())
            val progressInLog =
                (log10(clamped.toFloat()) - log10(LINEAR_THRESHOLD_BPS.toFloat())) / logRange
            PROGRESS_FOR_LINEAR_PART + progressInLog * (1f - PROGRESS_FOR_LINEAR_PART)
        }
        .coerceIn(0f, 1f)
}

private fun formatSpeedParts(bytesPerSec: Long?): Pair<String, String> {
    if (bytesPerSec == null) return "–" to ""
    val b = bytesPerSec.coerceAtLeast(0L).toDouble()
    if (b < 1024.0) return String.format(Locale.US, "%.1f", b) to "B/s"
    val kb = b / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f", kb) to "KB/s"
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f", mb) to "MB/s"
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f", gb) to "GB/s"
}

@Composable
private fun MetricDisplayUnit(
    modifier: Modifier = Modifier,
    networkProgress: Float,
    networkStartAngle: Float,
    mainContent: @Composable BoxScope.() -> Unit,
    arrowRotationDeg: Float,
    speedBytesPerSec: Long?,
) {
    val networkColor = AStopTheme.colors.primary
    val containerColor = networkColor.copy(alpha = 0.14f)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        Box(
            modifier =
                Modifier.widthIn(max = RING_CELL_MAX_SIZE).aspectRatio(1f).padding(Spacing.Xs),
            contentAlignment = Alignment.Center,
        ) {
            NetworkArcDrawing(
                networkProgress = networkProgress,
                networkStartAngle = networkStartAngle,
            )
            Box(modifier = Modifier.fillMaxSize(0.7f), contentAlignment = Alignment.Center) {
                mainContent()
            }
        }
        val (speedVal, speedUnit) =
            remember(speedBytesPerSec) { formatSpeedParts(speedBytesPerSec) }
        val titleSmallStyle = AStopTheme.typography.titleSmall
        val tabularTitle =
            remember(titleSmallStyle) { titleSmallStyle.copy(fontFeatureSettings = "tnum") }
        Box(
            modifier = Modifier.defaultMinSize(minHeight = 40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
            ) {
                Box(
                    modifier = Modifier.size(28.dp).clip(CircleShape).background(containerColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AStopIcons.back.outline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp).graphicsLayer(rotationZ = arrowRotationDeg),
                        tint = networkColor,
                    )
                }
                Box(
                    modifier =
                        Modifier.clip(Radii.small)
                            .background(containerColor)
                            .padding(horizontal = Spacing.Sm, vertical = Spacing.Xs),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(text = speedVal, style = tabularTitle, color = networkColor)
                        if (speedUnit.isNotEmpty()) {
                            Text(
                                text = speedUnit,
                                style = AStopTheme.typography.label,
                                color = networkColor,
                                modifier = Modifier.padding(bottom = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkArcDrawing(networkProgress: Float, networkStartAngle: Float) {
    val motion = AStopTheme.motion
    val animatedState =
        animateFloatAsState(
            targetValue = (networkProgress.coerceIn(0f, 1f) * 200).roundToInt() / 200f,
            animationSpec =
                if (motion.reduced) snap() else tween(240, easing = FastOutSlowInEasing),
            label = "networkArc",
        )
    val trackColor = AStopTheme.colors.onSurface.copy(alpha = 0.08f)
    val arcColor = AStopTheme.colors.primary
    val strokeWidth = 8.dp
    Spacer(
        modifier =
            Modifier.fillMaxSize().graphicsLayer().drawWithCache {
                val diameter = size.minDimension
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val arcSize = Size(diameter, diameter)
                val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
                onDrawBehind {
                    val animated = animatedState.value
                    drawArc(
                        color = trackColor,
                        startAngle = networkStartAngle,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = stroke,
                    )
                    if (animated > 0.001f) {
                        drawArc(
                            color = arcColor,
                            startAngle = networkStartAngle,
                            sweepAngle = 180f * animated,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = stroke,
                        )
                    }
                }
            }
    )
}

@Composable
private fun StatusRing(
    modifier: Modifier = Modifier,
    progress: Float,
    label: String,
    value: String,
    strokeWidth: Dp = 12.dp,
) {
    val motion = AStopTheme.motion
    val animatedState =
        animateFloatAsState(
            targetValue = progress.coerceIn(0f, 1f),
            animationSpec =
                if (motion.reduced) snap() else spring(stiffness = Spring.StiffnessMediumLow),
            label = "statusRing",
        )
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val trackColor = colors.onSurface.copy(alpha = 0.08f)
    val valueStyle =
        remember(typography.headline) { typography.headline.copy(fontFeatureSettings = "tnum") }
    val ringColor = usageColor(progress, colors.primary)
    val valueColor = usageColor(progress, colors.onSurface)
    Box(modifier = modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Spacer(
            modifier =
                Modifier.fillMaxSize().graphicsLayer(rotationZ = -90f).drawWithCache {
                    val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
                    onDrawBehind {
                        val animated = animatedState.value
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = stroke,
                        )
                        if (animated > 0.001f) {
                            drawArc(
                                color = ringColor,
                                startAngle = 0f,
                                sweepAngle = 360f * animated,
                                useCenter = false,
                                style = stroke,
                            )
                        }
                    }
                }
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = label,
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            if (motion.reduced) {
                Text(text = value, style = valueStyle, color = valueColor)
            } else {
                AnimatedContent(
                    targetState = value,
                    transitionSpec = {
                        (slideInVertically { it } + fadeIn()).togetherWith(
                            slideOutVertically { -it } + fadeOut()
                        )
                    },
                    label = "cpuVal",
                ) { target ->
                    Text(text = target, style = valueStyle, color = valueColor)
                }
            }
        }
    }
}

@Composable
private fun DoubleStatusRing(
    modifier: Modifier = Modifier,
    outerProgress: Float,
    innerProgress: Float,
    label: String,
    outerLabel: String,
    innerLabel: String,
    strokeWidth: Dp = 12.dp,
) {
    val motion = AStopTheme.motion
    val animSpec =
        remember(motion.reduced) {
            if (motion.reduced) snap<Float>() else spring(stiffness = Spring.StiffnessMediumLow)
        }
    val animOuterState =
        animateFloatAsState(
            targetValue = outerProgress.coerceIn(0f, 1f),
            animationSpec = animSpec,
            label = "outerRing",
        )
    val animInnerState =
        animateFloatAsState(
            targetValue = innerProgress.coerceIn(0f, 1f),
            animationSpec = animSpec,
            label = "innerRing",
        )
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val trackColor = colors.onSurface.copy(alpha = 0.08f)
    val subStyle =
        remember(typography.label) { typography.label.copy(fontFeatureSettings = "tnum") }
    val outerColor = usageColor(outerProgress, colors.primary)
    val outerTextColor = usageColor(outerProgress, colors.onSurface)
    val innerColor = colors.primary.copy(alpha = SWAP_RING_ALPHA)
    Box(modifier = modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Spacer(
            modifier =
                Modifier.fillMaxSize().graphicsLayer(rotationZ = -90f).drawWithCache {
                    val outerPx = strokeWidth.toPx()
                    val innerPx = outerPx * 0.7f
                    val gapPx = outerPx * 0.4f
                    val outerStroke = Stroke(width = outerPx, cap = StrokeCap.Round)
                    val innerStroke = Stroke(width = innerPx, cap = StrokeCap.Round)
                    val innerDiameter =
                        (size.minDimension - (outerPx + gapPx) * 2f).coerceAtLeast(1f)
                    val innerTopLeft =
                        Offset(
                            (size.width - innerDiameter) / 2f,
                            (size.height - innerDiameter) / 2f,
                        )
                    val innerSize = Size(innerDiameter, innerDiameter)
                    onDrawBehind {
                        val animOuter = animOuterState.value
                        val animInner = animInnerState.value
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = outerStroke,
                        )
                        if (animOuter > 0.001f) {
                            drawArc(
                                color = outerColor,
                                startAngle = 0f,
                                sweepAngle = 360f * animOuter,
                                useCenter = false,
                                style = outerStroke,
                            )
                        }
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = innerTopLeft,
                            size = innerSize,
                            style = innerStroke,
                        )
                        if (animInner > 0.001f) {
                            drawArc(
                                color = innerColor,
                                startAngle = 0f,
                                sweepAngle = 360f * animInner,
                                useCenter = false,
                                topLeft = innerTopLeft,
                                size = innerSize,
                                style = innerStroke,
                            )
                        }
                    }
                }
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterVertically),
        ) {
            Text(
                text = label,
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            if (motion.reduced) {
                Text(text = outerLabel, style = subStyle, color = outerTextColor)
                Text(text = innerLabel, style = subStyle, color = colors.onSurfaceVariant)
            } else {
                AnimatedContent(
                    targetState = outerLabel,
                    transitionSpec = {
                        (slideInVertically { it } + fadeIn()).togetherWith(
                            slideOutVertically { -it } + fadeOut()
                        )
                    },
                    label = "memMain",
                ) { target ->
                    Text(text = target, style = subStyle, color = outerTextColor)
                }
                AnimatedContent(
                    targetState = innerLabel,
                    transitionSpec = {
                        (slideInVertically { it } + fadeIn()).togetherWith(
                            slideOutVertically { -it } + fadeOut()
                        )
                    },
                    label = "memSwap",
                ) { target ->
                    Text(text = target, style = subStyle, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

/** 授权需要留意：未授权、处于宽限期，或 7 天内到期。 */
internal fun licenseNeedsAttention(license: LicenseState?, now: Instant): Boolean {
    if (license == null) return false
    if (!license.authorized) return true
    if (license.graceUntil?.isAfter(now) == true) return true
    val expiry = license.expiry ?: return false
    return expiry.isBefore(now.plus(Duration.ofDays(LICENSE_WARN_DAYS)))
}

private const val LICENSE_WARN_DAYS = 7L

/** 顶栏头像按钮：36 dp 圆形玻璃；已登录显示账号首字母，否则显示用户图标；授权需留意时右上角有红点。 */
@Composable
private fun AvatarButton(session: AccountSession?, attention: Boolean, onClick: () -> Unit) {
    val colors = AStopTheme.colors
    val description = stringResource(R.string.account_avatar_cd)
    Box(
        Modifier.size(Sizes.MinTouch)
            .semantics { contentDescription = description }
            .pressable(onClick = onClick, pressedScale = 0.92f),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            modifier = Modifier.size(AVATAR_SIZE),
            shape = Radii.full,
            backdrop = LocalChromeBackdrop.current ?: LocalLayerBackdrop.current,
        ) {
            val initial = session?.account?.trim()?.firstOrNull()?.uppercaseChar()
            if (initial != null) {
                Text(
                    text = initial.toString(),
                    style = AStopTheme.typography.titleSmall,
                    color = colors.onSurface,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                Icon(
                    imageVector = AStopIcons.user.outline,
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.align(Alignment.Center).size(20.dp),
                )
            }
        }
        if (attention) {
            Box(
                Modifier.align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .size(9.dp)
                    .background(colors.danger, CircleShape)
            )
        }
    }
}

private val AVATAR_SIZE = 36.dp
