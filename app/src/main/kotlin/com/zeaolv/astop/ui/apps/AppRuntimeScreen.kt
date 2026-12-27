package com.zeaolv.astop.ui.apps

import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.data.LocalAppContainer
import com.zeaolv.astop.designsystem.components.AppStatusKind
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.EmptyState
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.SectionLabel
import com.zeaolv.astop.designsystem.components.SkeletonBlock
import com.zeaolv.astop.designsystem.components.SkeletonGroup
import com.zeaolv.astop.designsystem.components.SkeletonLine
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.color
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardDensity
import com.zeaolv.astop.designsystem.theme.LocalCardDensity
import com.zeaolv.astop.designsystem.theme.Motion
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.StatusTextStyle
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.designsystem.theme.tnum
import com.zeaolv.astop.sdk.AppDetail
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppState
import com.zeaolv.astop.sdk.ExtensionInfo
import com.zeaolv.astop.sdk.HoldReason
import com.zeaolv.astop.sdk.RecoveryState
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.ClampedCard
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.SharedKeys
import com.zeaolv.astop.ui.common.appSharedBounds
import com.zeaolv.astop.ui.common.appSharedElement
import com.zeaolv.astop.ui.common.formatRate
import com.zeaolv.astop.ui.common.rememberAppLabel
import com.zeaolv.astop.ui.ext.memory.MemoryAppSection
import com.zeaolv.astop.ui.ext.process.ProcessAppSection
import com.zeaolv.astop.ui.ext.process.formatCpu
import com.zeaolv.astop.ui.ext.process.memoryKb
import com.zeaolv.astop.ui.ext.process.rememberKb
import com.zeaolv.astop.ui.ext.wakechain.WakeChainAppSection
import com.zeaolv.astop.ui.ext.wakechain.WakeChainRoutes
import com.zeaolv.astop.ui.nav.Routes
import java.time.Duration
import java.time.Instant

/** 页面可见期间进程采样的刷新间隔（毫秒）；SHM 激活时拉长，扩展未运行时不轮询。 */
private const val REFRESH_MS = 5_000L
private const val SHM_PROCESS_REFRESH_MS = 10_000L

private const val FADE_IN_MS = 400
private const val FADE_OUT_MS = 200

private const val SKELETON_METRIC_ROWS = 3

/** 从正在运行页进入；[now] 为每秒更新的时钟。 */
@Composable
fun AppRuntimeRoute(
    vm: AppDetailViewModel,
    statusStyle: StatusTextStyle,
    now: () -> Instant,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    AppRuntimeScreen(state, statusStyle, now, vm, onBack, onNavigate)
}

@Composable
fun AppRuntimeScreen(
    state: AppDetailUiState,
    statusStyle: StatusTextStyle,
    now: () -> Instant,
    vm: AppDetailViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val label = rememberAppLabel(state.key.packageName)
    val motion = AStopTheme.motion
    var showConfig by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // 头部卡滚出后顶栏才显示应用名
    val headerGone by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    // 仅在进程扩展运行时定向采样（x.process.app）；SHM 激活且未装进程扩展时不轮询
    val owner = LocalLifecycleOwner.current
    val shmActive by vm.liveShmActive.collectAsStateWithLifecycle()
    LaunchedEffect(owner, vm, shmActive, state.processExtRunning) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.refreshSamples()
            if (!state.processExtRunning) return@repeatOnLifecycle
            val interval = if (shmActive) SHM_PROCESS_REFRESH_MS else REFRESH_MS
            while (true) {
                kotlinx.coroutines.delay(interval)
                vm.refreshSamples()
            }
        }
    }

    PageScaffold(
        title = if (headerGone) label else "",
        onBack = onBack,
        largeTitle = false,
        // 配置抽屉打开时提示显示在抽屉里
        message = if (showConfig) null else state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            GlassIconButton(
                icon = AStopIcons.sliders.outline,
                contentDescription = stringResource(R.string.runtime_configure),
                onClick = { showConfig = true },
            )
        },
    ) { padding ->
        PageList(padding, state = listState) {
            item(key = "header", contentType = "card") {
                RuntimeHeader(state, label, statusStyle, now, vm)
            }
            if (state.notFound) {
                item(key = "notfound", contentType = "card") {
                    EmptyState(
                        title = stringResource(R.string.detail_not_found),
                        icon = AStopIcons.apps.outline,
                    )
                }
            }
            if (state.readOnly) {
                item(key = "ro-daemon", contentType = "card") {
                    NoticeCard(
                        stringResource(R.string.detail_read_only_daemon),
                        icon = AStopIcons.warning.outline,
                        tint = AStopTheme.colors.warning,
                    )
                }
            }
            if (state.clamped.isNotEmpty()) {
                item(key = "clamped", contentType = "card") {
                    ClampedCard(state.clamped, vm::dismissClamped)
                }
            }
            val detail = state.detail
            if (detail != null) {
                item(key = "entries", contentType = "card") {
                    EntryRows(state, onNavigate, itemMotion(motion))
                }
                val (memoryExts, otherExts) =
                    state.extensions.partition { it.id.removePrefix("x.") == "memory" }
                memoryExts.forEach { ext ->
                    item(key = "ext-${ext.id}", contentType = "card") {
                        CompositionLocalProvider(LocalCardDensity provides CardDensity.Compact) {
                            Column(
                                modifier = itemMotion(motion),
                                verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
                            ) {
                                SectionLabel(stringResource(R.string.runtime_memory_management))
                                ExtensionSection(ext, state.key, onNavigate)
                            }
                        }
                    }
                }
                // 进程管理 / 耗电 / 唤醒链路的分区不在此页显示；第三方扩展仍各占一张卡
                val officialHidden = setOf("process", "power", "wakechain")
                val behaviorExts = otherExts.filter { it.id.removePrefix("x.") !in officialHidden }
                behaviorExts.forEachIndexed { i, ext ->
                    item(key = "ext-${ext.id}", contentType = "card") {
                        Column(
                            modifier = itemMotion(motion),
                            verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
                        ) {
                            if (i == 0) SectionLabel(stringResource(R.string.runtime_behavior))
                            ExtensionSection(ext, state.key, onNavigate)
                        }
                    }
                }
                item(key = "proc-title", contentType = "label") {
                    SectionLabel(
                        stringResource(R.string.runtime_processes_services),
                        modifier = itemMotion(motion),
                    )
                }
                if (!state.processExtRunning) {
                    item(key = "proc-hint", contentType = "card") {
                        NoticeCard(
                            stringResource(R.string.runtime_process_ext_hint),
                            icon = AStopIcons.info.outline,
                            modifier = itemMotion(motion),
                        )
                    }
                } else if (!state.amsAvailable && state.samples.isNotEmpty()) {
                    item(key = "proc-ams", contentType = "card") {
                        NoticeCard(
                            stringResource(R.string.ext_process_ams_unavailable),
                            icon = AStopIcons.info.outline,
                            modifier = itemMotion(motion),
                        )
                    }
                }
                // 只列出正在运行的进程
                val runningProcesses = detail.processes.filter { it.pid != null }
                if (runningProcesses.isEmpty()) {
                    item(key = "proc-empty", contentType = "card") {
                        GroupCard(modifier = itemMotion(motion)) {
                            EmptyHint(
                                stringResource(
                                    if (detail.processes.isEmpty()) R.string.detail_no_processes
                                    else R.string.rt6_no_running_processes
                                )
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        runningProcesses,
                        key = { i, p -> "proc-${p.name}-${p.pid ?: -1}-$i" },
                        contentType = { _, _ -> "process" },
                    ) { _, p ->
                        val pid = p.pid
                        ProcessServiceCard(
                            p = p,
                            packageName = state.key.packageName,
                            sample = pid?.let { state.samples[it] },
                            ams = pid?.let { state.ams[it] },
                            services = pid?.let { state.services[it] },
                            servicesLoading = pid != null && pid in state.servicesLoading,
                            servicesFailed = pid != null && pid in state.servicesFailed,
                            extRunning = state.processExtRunning,
                            onExpand = vm::loadServices,
                            onOpen = onNavigate,
                            motion = motion,
                            modifier = itemMotion(motion),
                        )
                    }
                }
            }
        }
    }

    if (showConfig) {
        // 与本页共用 ViewModel，抽屉里的改动直接反映到头部卡
        AppConfigSheet(state.key, onDismiss = { showConfig = false }, onOpenRuntime = {}, vm = vm)
    }
}

/** 列表项出入场 / 位移动画；系统"移除动画"时不加。 */
private fun LazyItemScope.itemMotion(motion: Motion): Modifier =
    if (motion.reduced) {
        Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = null)
    } else {
        Modifier.animateItem(
            fadeInSpec = tween(FADE_IN_MS, easing = LinearOutSlowInEasing),
            fadeOutSpec = tween(FADE_OUT_MS),
            placementSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
        )
    }

/** 头部卡：应用身份、徽标、模式切换与运行指标；图标与名称参与共享元素转场。 */
@Composable
private fun RuntimeHeader(
    state: AppDetailUiState,
    label: String,
    statusStyle: StatusTextStyle,
    now: () -> Instant,
    vm: AppDetailViewModel,
) {
    val pkg = state.key.packageName
    val detail = state.detail
    AStopCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(state.key, 64.dp, Modifier.appSharedElement(SharedKeys.icon(pkg)))
            Spacer(Modifier.size(Spacing.Lg))
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = AStopTheme.typography.title,
                    color = AStopTheme.colors.onSurface,
                    modifier = Modifier.appSharedBounds(SharedKeys.name(pkg)),
                )
                Text(
                    pkg,
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                )
            }
        }
        if (detail != null) {
            RuntimeBadges(detail, state.key.userId, statusStyle, now)
            Spacer(Modifier.size(Spacing.Md))
            ConfigModeControl(state, vm)
            val hint =
                when {
                    detail.config.criticalLocked -> R.string.cfg5_critical_locked_hint
                    state.critical -> R.string.apps_ui_critical_notice
                    else -> null
                }
            if (hint != null) {
                Spacer(Modifier.size(Spacing.Xs))
                Text(
                    text = stringResource(hint),
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(Spacing.Md))
            RuntimeMetrics(detail, state, now)
        } else if (state.loading) {
            Spacer(Modifier.size(Spacing.Md))
            RuntimeHeaderSkeleton()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuntimeBadges(
    detail: AppDetail,
    userId: Int,
    statusStyle: StatusTextStyle,
    now: () -> Instant,
) {
    FlowRow(
        modifier = Modifier.padding(top = Spacing.Md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        val summary = detail.summary
        val kind =
            if (AppStatusLogic.isTimeDependent(summary)) AppStatusLogic.kindOf(summary, now())
            else AppStatusLogic.kindOf(summary, Instant.EPOCH)
        StatusBadge(
            text = stringResource(AppStatusLogic.labelRes(kind, statusStyle)),
            color = kind.color(),
            icon = if (kind == AppStatusKind.Frozen) AStopIcons.frozen.outline else null,
            size = BadgeSize.Small,
        )
        val count = detail.processes.count { it.pid != null }
        StatusBadge(
            text = stringResource(R.string.runtime_process_count, count),
            color = AStopTheme.colors.onSurfaceVariant,
            icon = AStopIcons.process.outline,
            size = BadgeSize.Small,
        )
        if (userId != 0) UserBadge(userId)
        if (summary.system) {
            StatusBadge(
                text = stringResource(R.string.filter_system),
                color = AStopTheme.colors.onSurfaceVariant,
                size = BadgeSize.Small,
            )
        }
        if (summary.critical) {
            StatusBadge(
                text = stringResource(R.string.hold_critical),
                color = AStopTheme.colors.warning,
                icon = AStopIcons.lock.outline,
                size = BadgeSize.Small,
            )
        }
    }
}

/** 首次加载时头部卡下半部分的占位。 */
@Composable
private fun RuntimeHeaderSkeleton() {
    val style = AStopTheme.typography.bodySmall
    SkeletonGroup(stringResource(R.string.apps_ui_loading), spacing = Spacing.Md) {
        SkeletonBlock(Modifier.size(160.dp, 18.dp), Radii.full)
        SkeletonBlock(Modifier.fillMaxWidth().height(Sizes.MinTouch), Radii.full)
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
            repeat(SKELETON_METRIC_ROWS) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Md)) {
                    SkeletonLine(style, Modifier.weight(1f), widthFraction = 0.6f)
                    SkeletonLine(style, Modifier.weight(1f), widthFraction = 0.6f)
                }
            }
        }
    }
}

/** 运行指标；每秒随时钟重组的范围只到这里。 */
@Composable
private fun RuntimeMetrics(detail: AppDetail, state: AppDetailUiState, now: () -> Instant) {
    val summary = detail.summary
    val current = now()
    val context = LocalContext.current
    val items = buildList {
        // 仅已冻结且不在恢复中时显示实际机制；未知显示"待确认"。
        if (summary.state == AppState.FROZEN && summary.recoveryState != RecoveryState.RETRYING) {
            add(
                stringResource(R.string.runtime_freeze_mechanism) to
                    stringResource(
                        actualBackendRes(summary.actualBackend) ?: R.string.running_mech_pending
                    )
            )
        }
        summary.frozenSince
            ?.takeIf { summary.state == AppState.FROZEN }
            ?.let {
                add(
                    stringResource(R.string.runtime_frozen_for) to
                        formatClock(Duration.between(it, current).seconds)
                )
            }
        if (AppStatusLogic.isTimeDependent(summary)) {
            summary.freezeAt?.let {
                add(
                    stringResource(R.string.runtime_freeze_in) to
                        formatClock(Duration.between(current, it).seconds)
                )
            }
        }
        summary.hold?.let {
            add(
                stringResource(R.string.runtime_hold) to
                    AppStatusLogic.holdText(it, summary.activities)
            )
        }
        if (summary.hold != HoldReason.ACTIVITY) {
            AppStatusLogic.activityText(summary.activities)?.let {
                add(stringResource(R.string.runtime_current_activity) to it)
            }
        }
        add(
            stringResource(R.string.runtime_counter_freeze) to
                detail.counters.freezeCount.toString()
        )
        add(stringResource(R.string.runtime_counter_wake) to detail.counters.wakeCount.toString())
        add(
            stringResource(R.string.runtime_counter_force_stop) to
                detail.counters.forceStopCount.toString()
        )
        if (state.processExtRunning && state.samples.isNotEmpty()) {
            add(
                stringResource(R.string.ext_process_field_pss) to
                    rememberKb(state.samples.values.sumOf { it.memoryKb() })
            )
            add(
                stringResource(R.string.ext_process_field_cpu) to
                    formatCpu(state.samples.values.sumOf { it.cpuPercent.toDouble() }.toFloat())
            )
        }
    }
    InfoGrid(items)
    if (summary.netRxBps > 0 || summary.netTxBps > 0) {
        Spacer(Modifier.size(Spacing.Sm))
        InfoCell(
            label = stringResource(R.string.rt5_net_speed),
            value =
                stringResource(
                    R.string.rt5_net_updown,
                    formatRate(context, summary.netRxBps),
                    formatRate(context, summary.netTxBps),
                ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (summary.partial) {
        Spacer(Modifier.size(Spacing.Sm))
        BodyText(stringResource(R.string.runtime_partial_thaw))
    }
    Spacer(Modifier.size(Spacing.Sm))
    Text(
        text = stringResource(R.string.runtime_counters_since_boot),
        style = AStopTheme.typography.bodySmall,
        color = AStopTheme.colors.onSurfaceVariant,
    )
}

/** 奇数个时末格右侧留空。 */
@Composable
private fun InfoGrid(items: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        items.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                InfoCell(pair[0].first, pair[0].second, Modifier.weight(1f))
                if (pair.size > 1) {
                    InfoCell(pair[1].first, pair[1].second, Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** 单行指标单元：标签与数值同一行（如「冻结次数 3」），紧凑清晰不换行。 */
@Composable
private fun InfoCell(label: String, value: String, modifier: Modifier = Modifier) {
    val typography = AStopTheme.typography
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = typography.bodySmall.copy(fontSize = 12.5.sp),
            color = AStopTheme.colors.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style =
                typography.bodySmall
                    .copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    .tnum(),
            color = AStopTheme.colors.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/** 入口行：实时事件、运行日志，以及唤醒链路（装了唤醒链扩展时）。 */
@Composable
private fun EntryRows(
    state: AppDetailUiState,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val key = state.key
    val wakeChain = state.extensions.any { it.id.removePrefix("x.") == "wakechain" }
    GroupCard(modifier = modifier) {
        ListRow(
            title = stringResource(R.string.runtime_events),
            leading = { IconTile(AStopIcons.history.outline, TileColors.Sky) },
            showChevron = true,
            onClick = { onNavigate(Routes.appEvents(key)) },
        )
        ListRow(
            title = stringResource(R.string.diag_logs),
            leading = { IconTile(AStopIcons.log.outline, TileColors.Indigo) },
            showChevron = true,
            onClick = { onNavigate(Routes.logSubject(key.packageName, key.userId, null)) },
        )
        if (wakeChain) {
            ListRow(
                title = stringResource(R.string.ext_name_wakechain),
                leading = { IconTile(AStopIcons.link.outline, TileColors.Orange) },
                showChevron = true,
                onClick = { onNavigate(WakeChainRoutes.app(key)) },
            )
        }
    }
}

/** 按扩展 id 分派到官方扩展的分区（`ui/ext/<id>/`）；未知扩展用占位卡。 */
@Composable
private fun ExtensionSection(ext: ExtensionInfo, key: AppKey, onOpen: (String) -> Unit) {
    val c = LocalAppContainer.current
    when (ext.id.removePrefix("x.")) {
        "process" -> ProcessAppSection(key, c, onOpen)
        "wakechain" -> WakeChainAppSection(key, c, onOpen)
        "memory" -> MemoryAppSection(key, c, onOpen)
        else ->
            GroupCard(title = stringResource(extensionNameRes(ext.id))) {
                CardBody { BodyText(stringResource(R.string.ext_section_placeholder)) }
            }
    }
}

@StringRes
internal fun clampFieldRes(field: String): Int =
    when {
        field.startsWith("oom") -> R.string.clamp_field_oom
        field.startsWith("usage.retention") -> R.string.clamp_field_retention
        else -> R.string.clamp_field_generic
    }

/** 未知扩展回退为通用名称。 */
@StringRes
fun extensionNameRes(id: String): Int =
    when (id.removePrefix("x.")) {
        "process" -> R.string.ext_name_process
        "wakechain" -> R.string.ext_name_wakechain
        "power" -> R.string.ext_name_power
        "memory" -> R.string.ext_name_memory
        else -> R.string.ext_name_generic
    }
