package com.zeaolv.astop.ui.apps

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.data.LocalAppInfo
import com.zeaolv.astop.designsystem.components.AppStatusKind
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.EmptyState
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.SkeletonBlock
import com.zeaolv.astop.designsystem.components.SkeletonGroup
import com.zeaolv.astop.designsystem.components.SkeletonLine
import com.zeaolv.astop.designsystem.components.SkeletonListRow
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.color
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.StatusTextStyle
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppState
import com.zeaolv.astop.sdk.AppSummary
import com.zeaolv.astop.sdk.HoldReason
import com.zeaolv.astop.sdk.RecoveryState
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatBytes
import com.zeaolv.astop.ui.common.formatRate
import com.zeaolv.astop.ui.common.listItemMotion
import com.zeaolv.astop.ui.common.rememberAppLabel
import com.zeaolv.astop.ui.ext.process.formatCpu
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.delay

/** `core/running` 入口：点按应用进运行详情。 */
@Composable
fun RunningRoute(
    viewModel: RunningViewModel,
    statusStyle: StatusTextStyle,
    clock: Clock,
    onBack: () -> Unit,
    onOpenRuntime: (AppKey) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val shmActive by viewModel.liveShmActive.collectAsStateWithLifecycle()

    // 通道 C 实时流绑定 STARTED 生命周期，切后台 / 息屏立即退订 TOPIC_SHM_DIRTY
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, viewModel) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.observeLiveWhileStarted()
        }
    }

    // 回到前台时刷新；SHM 激活时关闭 5s 轮询（应用状态由 SHM 推送），仅进程扩展在线时低频补刷扩展指标
    LaunchedEffect(owner, viewModel, shmActive, state.processExtRunning) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.silentRefresh()
            if (shmActive) {
                if (!state.processExtRunning) return@repeatOnLifecycle
                while (true) {
                    delay(SHM_EXT_METRICS_REFRESH_MS)
                    viewModel.silentRefreshExtensions()
                }
            } else {
                while (true) {
                    delay(AUTO_REFRESH_MS)
                    viewModel.silentRefresh()
                }
            }
        }
    }

    val ticking = state.apps.any { AppStatusLogic.isTicking(it.summary) }
    val now = rememberTicker(clock, active = ticking)
    RunningScreen(
        state = state,
        statusStyle = statusStyle,
        now = { now.value },
        onBack = onBack,
        onScopeChange = viewModel::setScope,
        onStateFilterChange = viewModel::setStateFilter,
        onRefresh = viewModel::refresh,
        onOpenRuntime = onOpenRuntime,
        onMessageDismiss = viewModel::messageShown,
    )
}

private const val AUTO_REFRESH_MS = 5_000L
private const val SHM_EXT_METRICS_REFRESH_MS = 15_000L

private enum class RunningSection(val id: String, @StringRes val titleRes: Int) {
    ACTIVE("active", R.string.home_running_group_active),
    CACHED("cached", R.string.running_section_cached),
}

/** 进程扩展在线且该应用有指标时按 AMS cached 标志分组；否则前台、或后台且有暂不冻结原因的为运行中，其余（倒计时、已冻结）为缓存中。 */
private fun RunningApp.section(byCache: Boolean): RunningSection {
    val m = metrics
    if (byCache && m != null) {
        return if (m.cached) RunningSection.CACHED else RunningSection.ACTIVE
    }
    val active =
        summary.state == AppState.FOREGROUND ||
            (summary.state == AppState.BACKGROUND && summary.hold != null)
    return if (active) RunningSection.ACTIVE else RunningSection.CACHED
}

/** 组内排序：前台 → 最近要冻结 → 冻结时间新 → 名称；名称只取已缓存的（排序不触发 IO），无缓存退回包名。 */
private fun sortApps(apps: List<RunningApp>, labelOf: (String) -> String): List<RunningApp> =
    apps.sortedWith(
        compareBy<RunningApp> { if (it.summary.state == AppState.FOREGROUND) 0 else 1 }
            .thenBy { it.summary.freezeAt ?: Instant.MAX }
            .thenByDescending { it.summary.frozenSince ?: Instant.MIN }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { labelOf(it.key.packageName) }
    )

/** 固定「运行中」「缓存中」两个可折叠分组；[now] 以 lambda 传入，只有状态行读取它，其余内容不随时钟重组。 */
@Composable
fun RunningScreen(
    state: RunningUiState,
    statusStyle: StatusTextStyle,
    now: () -> Instant,
    onBack: () -> Unit,
    onScopeChange: (AppScope) -> Unit,
    onStateFilterChange: (AppStateFilter) -> Unit,
    onRefresh: () -> Unit,
    onOpenRuntime: (AppKey) -> Unit,
    onMessageDismiss: () -> Unit,
) {
    val collapsedActive = rememberSaveable { mutableStateOf(false) }
    val collapsedCached = rememberSaveable { mutableStateOf(false) }

    val info = LocalAppInfo.current
    val byCache = state.processExtRunning
    val sections =
        remember(state.apps, state.stateFilter, byCache, info) {
            val filtered =
                state.apps.filter { state.stateFilter.states?.contains(it.summary.state) ?: true }
            val grouped = filtered.groupBy { it.section(byCache) }
            RunningSection.entries.mapNotNull { section ->
                val apps = grouped[section] ?: return@mapNotNull null
                section to sortApps(apps) { pkg -> info.cachedLabel(pkg) ?: pkg }
            }
        }
    val motion = AStopTheme.motion

    PageScaffold(
        title = "",
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
        actions = {
            ScopeMenu(state.scope, onScopeChange)
            GlassIconButton(
                icon = AStopIcons.refresh.outline,
                contentDescription = stringResource(R.string.action_refresh),
                onClick = onRefresh,
            )
        },
    ) { padding ->
        PageList(padding) {
            item(key = "filters", contentType = "filters") {
                StateSegments(state, onStateFilterChange)
            }
            if (state.daemonUnreachable) {
                item(key = "unreachable", contentType = "notice") {
                    NoticeCard(
                        text = stringResource(R.string.apps_daemon_unreachable),
                        icon = AStopIcons.warning.outline,
                        tint = AStopTheme.colors.warning,
                    )
                }
            }
            if (state.loading && state.apps.isEmpty()) {
                item(key = "loading", contentType = "loading") {
                    RunningSkeleton(state.processExtRunning)
                }
            }
            if (!state.loading && sections.isEmpty() && !state.daemonUnreachable) {
                item(key = "empty", contentType = "empty") {
                    EmptyState(
                        title = stringResource(R.string.running_empty),
                        icon = AStopIcons.apps.outline,
                    )
                }
            }
            // 分组标题用普通条目：玻璃上的 stickyHeader 需额外取样层，不划算
            sections.forEach { (section, apps) ->
                val collapsedState =
                    if (section == RunningSection.ACTIVE) collapsedActive else collapsedCached
                val isCollapsed = collapsedState.value
                item(key = "h:${section.id}", contentType = "section-header") {
                    GroupHeader(
                        title =
                            stringResource(
                                if (byCache && section == RunningSection.ACTIVE)
                                    R.string.running_non_cached
                                else section.titleRes
                            ),
                        count = apps.size,
                        expanded = !isCollapsed,
                        color =
                            if (section == RunningSection.ACTIVE) AStopTheme.colors.success
                            else AStopTheme.colors.onSurfaceVariant,
                        onToggle = { collapsedState.value = !isCollapsed },
                        modifier = listItemMotion(motion.reduced),
                    )
                }
                if (!isCollapsed) {
                    items(
                        apps,
                        key = { app -> "app:${app.key.userId}:${app.key.packageName}" },
                        contentType = { "running-app" },
                    ) { app ->
                        RunningAppCard(
                            app = app,
                            statusStyle = statusStyle,
                            now = now,
                            onOpenRuntime = onOpenRuntime,
                            modifier = listItemMotion(motion.reduced),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(
    title: String,
    count: Int,
    expanded: Boolean,
    color: Color,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = AStopTheme.motion
    val rotation by
        animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = motion.springDefault(),
            label = "groupArrow",
        )
    AStopCard(
        modifier = modifier.fillMaxWidth(),
        shape = Radii.header,
        onClick = onToggle,
        contentPadding = PaddingValues(horizontal = Spacing.Md, vertical = Spacing.Sm),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            Box(Modifier.size(4.dp, 16.dp).clip(Radii.full).background(color))
            Text(
                text = title,
                style = AStopTheme.typography.titleSmall,
                color = AStopTheme.colors.onSurface,
            )
            StatusBadge(text = count.toString(), color = color, size = BadgeSize.Small)
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = AStopIcons.chevronDown.outline,
                contentDescription = null,
                tint = AStopTheme.colors.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconLarge).graphicsLayer { rotationZ = rotation },
            )
        }
    }
}

private const val SKELETON_ROWS = 5

/** 首次加载占位：分组头 + 与应用卡同尺寸的行；[withMetrics] 时卡内多一行指标。 */
@Composable
private fun RunningSkeleton(withMetrics: Boolean) {
    SkeletonGroup(stringResource(R.string.apps_ui_loading)) {
        AStopCard(
            modifier = Modifier.fillMaxWidth(),
            shape = Radii.header,
            contentPadding = PaddingValues(horizontal = Spacing.Md, vertical = Spacing.Sm),
        ) {
            SkeletonLine(AStopTheme.typography.titleSmall, widthFraction = 0.25f)
        }
        repeat(SKELETON_ROWS) {
            AStopCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(Spacing.Md)) {
                SkeletonListRow(
                    iconSize = 44.dp,
                    verticalAlignment = Alignment.Top,
                    lineSpacing = Spacing.Xs,
                ) {
                    if (withMetrics) {
                        SkeletonBlock(Modifier.size(180.dp, 18.dp), Radii.full)
                    }
                }
            }
        }
    }
}

private val STATE_FILTERS =
    listOf(
        AppStateFilter.ALL to R.string.filter_all,
        AppStateFilter.FOREGROUND to R.string.filter_foreground,
        AppStateFilter.BACKGROUND to R.string.filter_background,
        AppStateFilter.FROZEN to R.string.filter_frozen,
    )

@Composable
private fun StateSegments(state: RunningUiState, onStateFilterChange: (AppStateFilter) -> Unit) {
    val counts =
        remember(state.apps) {
            var fg = 0
            var bg = 0
            var frozen = 0
            for (app in state.apps) {
                when (app.summary.state) {
                    AppState.FOREGROUND -> fg++
                    AppState.BACKGROUND -> bg++
                    AppState.FROZEN -> frozen++
                    AppState.NOT_RUNNING -> Unit
                }
            }
            intArrayOf(state.apps.size, fg, bg, frozen)
        }
    SegmentedControl(
        options =
            STATE_FILTERS.mapIndexed { idx, (_, label) ->
                stringResource(R.string.apps_filter_count, stringResource(label), counts[idx])
            },
        selectedIndex =
            STATE_FILTERS.indexOfFirst { it.first == state.stateFilter }.coerceAtLeast(0),
        onSelect = { onStateFilterChange(STATE_FILTERS[it].first) },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** CPU 占比达到该值（%）时转危险色。 */
private const val CPU_DANGER_PERCENT = 30f

/** 关键应用 60% 透明度。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunningAppCard(
    app: RunningApp,
    statusStyle: StatusTextStyle,
    now: () -> Instant,
    onOpenRuntime: (AppKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = app.summary
    val pkg = app.key.packageName
    val label = rememberAppLabel(pkg)
    val colors = AStopTheme.colors
    AStopCard(
        modifier = modifier.fillMaxWidth().alpha(if (summary.critical) CRITICAL_ALPHA else 1f),
        onClick = { onOpenRuntime(app.key) },
        contentPadding = PaddingValues(Spacing.Md),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            AppIcon(app.key, 44.dp)
            Spacer(Modifier.size(Spacing.Md))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    AppTitleLine(label, summary.critical, app.key.userId, Modifier.weight(1f))
                    RunningStateBadge(summary, statusStyle, now)
                }
                RunningDetailLine(summary, now)
                val metrics = app.metrics
                if (metrics != null || app.netRxBps != null || app.netTxBps != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
                    ) {
                        if (metrics != null) {
                            val memText = remember(metrics.pssKb) { formatMb(metrics.pssKb) }
                            val cpuText =
                                remember(metrics.cpuPercent) { formatCpu(metrics.cpuPercent) }
                            StatusBadge(
                                text =
                                    stringResource(R.string.home_running_procs, metrics.procCount),
                                color = colors.onSurfaceVariant,
                                icon = AStopIcons.process.outline,
                                size = BadgeSize.Small,
                            )
                            StatusBadge(
                                text = memText,
                                color = colors.onSurfaceVariant,
                                icon = AStopIcons.memory.outline,
                                size = BadgeSize.Small,
                            )
                            StatusBadge(
                                text = cpuText,
                                color =
                                    if (metrics.cpuPercent >= CPU_DANGER_PERCENT) colors.danger
                                    else colors.onSurfaceVariant,
                                icon = AStopIcons.cpu.outline,
                                size = BadgeSize.Small,
                            )
                        }
                        if (app.netRxBps != null || app.netTxBps != null) {
                            val context = LocalContext.current
                            val rx = app.netRxBps ?: 0L
                            val tx = app.netTxBps ?: 0L
                            val rxText = remember(context, rx) { formatRate(context, rx) }
                            val txText = remember(context, tx) { formatRate(context, tx) }
                            val rateText = stringResource(R.string.rt5_net_updown, rxText, txText)
                            StatusBadge(
                                text = rateText,
                                color = colors.onSurfaceVariant,
                                size = BadgeSize.Small,
                            )
                        }
                    }
                }
                app.reclaim?.let { ReclaimLine(it) }
            }
        }
    }
}

/** 右上角唯一权威状态徽章；倒计时态直接合并秒数，不再与正文重复显示状态。 */
@Composable
private fun RunningStateBadge(app: AppSummary, style: StatusTextStyle, now: () -> Instant) {
    val t = if (AppStatusLogic.isTicking(app)) now() else Instant.EPOCH
    val kind = AppStatusLogic.kindOf(app, t)
    val text =
        when (kind) {
            AppStatusKind.Grace,
            AppStatusKind.Observing,
            AppStatusKind.Countdown -> {
                val ms = (app.freezeAt?.toEpochMilli() ?: 0L) - t.toEpochMilli()
                val secs = ceil(ms.coerceAtLeast(0L) / 1000.0).toLong()
                stringResource(R.string.running_badge_freeze_in, secs)
            }
            else -> stringResource(AppStatusLogic.labelRes(kind, style))
        }
    StatusBadge(text = text, kind = kind, size = BadgeSize.Small)
}

private fun formatMb(kb: Long): String =
    String.format(Locale.getDefault(), "%d MB", (kb / 1024L).coerceAtLeast(0L))

/** 纯补充上下文行：只展示冻结机制与持续时长或后台暂不冻结原因，不重复"状态："字样；无补充信息时不占高度。 */
@Composable
private fun RunningDetailLine(app: AppSummary, now: () -> Instant) {
    val t = if (AppStatusLogic.isTicking(app)) now() else Instant.EPOCH
    val kind = AppStatusLogic.kindOf(app, t)
    val recovering = app.recoveryState == RecoveryState.RETRYING
    val detail =
        when {
            kind == AppStatusKind.NotRunning -> null
            kind == AppStatusKind.Foreground -> AppStatusLogic.activityText(app.activities, max = 2)
            // 解冻重试中隐藏实际机制与暂缓原因（确认阶段很短，不显示以免闪烁）。
            recovering -> stringResource(R.string.running_recovering)
            kind == AppStatusKind.Frozen -> {
                val mechanism = actualBackendRes(app.actualBackend)?.let { stringResource(it) }
                val duration =
                    app.frozenSince?.let { formatShortDuration(Duration.between(it, t).seconds) }
                when {
                    mechanism != null && duration != null ->
                        stringResource(R.string.running_status_frozen_for, mechanism, duration)
                    mechanism != null -> mechanism
                    duration != null -> stringResource(R.string.running_frozen_duration, duration)
                    else -> null
                }
            }
            kind == AppStatusKind.BackgroundRunning ->
                app.hold?.let { AppStatusLogic.holdText(it, app.activities, max = 2) }
            else -> null
        } ?: return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        Icon(
            imageVector = stateIcon(app, kind),
            contentDescription = null,
            tint = kind.color(),
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = detail,
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ReclaimLine(reclaim: ReclaimSummary) {
    val counts =
        listOfNotNull(
                reclaim.full.takeIf { it > 0 }?.let { "FULL×$it" },
                reclaim.anon.takeIf { it > 0 }?.let { "ANON×$it" },
                reclaim.file.takeIf { it > 0 }?.let { "FILE×$it" },
            )
            .joinToString(" ")
    val freed =
        if (reclaim.freedBytes > 0)
            stringResource(
                R.string.running_reclaim_freed,
                formatBytes(LocalContext.current, reclaim.freedBytes),
            )
        else null
    val text = listOfNotNull(counts.ifEmpty { null }, freed).joinToString(" · ")
    if (text.isEmpty()) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        Icon(
            imageVector = AStopIcons.memory.outline,
            contentDescription = null,
            tint = AStopTheme.colors.onSurfaceVariant,
            modifier = Modifier.size(Sizes.IconSmall),
        )
        Text(
            text = text,
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun stateIcon(app: AppSummary, kind: AppStatusKind): ImageVector =
    when (kind) {
        AppStatusKind.Frozen -> AStopIcons.frozen.outline
        AppStatusKind.Foreground -> AStopIcons.play.outline
        AppStatusKind.NotRunning -> AStopIcons.moon.outline
        AppStatusKind.Grace,
        AppStatusKind.Observing,
        AppStatusKind.Countdown -> AStopIcons.timer.outline
        AppStatusKind.BackgroundRunning ->
            when (app.hold) {
                HoldReason.EXEMPT -> AStopIcons.shield.outline
                HoldReason.CRITICAL -> AStopIcons.lock.outline
                HoldReason.ACTIVITY -> AStopIcons.bolt.outline
                HoldReason.WAKE_OBSERVATION -> AStopIcons.eye.outline
                HoldReason.SAFE_MODE -> AStopIcons.warning.outline
                HoldReason.CIRCUIT_BREAKER -> AStopIcons.pause.outline
                null -> AStopIcons.clock.outline
            }
    }
