package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopIconButton
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.DangerButton
import com.zeaolv.astop.designsystem.components.GlassDropdownMenu
import com.zeaolv.astop.designsystem.components.GlassDropdownMenuItem
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.InsetPanel
import com.zeaolv.astop.designsystem.components.MetricTile
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SearchField
import com.zeaolv.astop.designsystem.components.SelectionTrigger
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.morph.rememberLiquidMorphAnchor
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.tnum
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.WakeEffect
import com.zeaolv.astop.sdk.WakeEvent
import com.zeaolv.astop.sdk.WakePackageStat
import com.zeaolv.astop.sdk.WakeSource
import com.zeaolv.astop.sdk.WakeStats
import com.zeaolv.astop.sdk.WakeTrigger
import com.zeaolv.astop.ui.apps.AppScope
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatTime
import com.zeaolv.astop.ui.common.rememberAppLabel
import kotlinx.coroutines.launch

@Composable
internal fun WakeChainTodayRoute(
    vm: WakeTodayViewModel,
    onBack: () -> Unit,
    onOpenApp: (AppKey) -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    WakeChainTodayScreen(
        state = state,
        onBack = onBack,
        onOpenApp = onOpenApp,
        onQueryChange = vm::setQuery,
        onScopeChange = vm::setScope,
        onRefresh = vm::refresh,
        onMessageDismiss = vm::messageShown,
    )
}

/** 今日应用唤醒链路记录一级页：三列指标卡 + 滑动收拢搜索筛选栏 + 应用汇总卡片。 */
@Composable
internal fun WakeChainTodayScreen(
    state: WakeTodayState,
    onBack: () -> Unit,
    onOpenApp: (AppKey) -> Unit,
    onQueryChange: (String) -> Unit,
    onScopeChange: (AppScope) -> Unit,
    onRefresh: () -> Unit,
    onMessageDismiss: () -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val motion = AStopTheme.motion
    val searchCollapsed by
        remember(listState) {
            derivedStateOf { listState.firstVisibleItemIndex > 1 }
        }

    PageScaffold(
        title = stringResource(R.string.ext_wakechain_today_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
        actions = {
            GlassIconButton(
                icon = AStopIcons.refresh.outline,
                contentDescription = stringResource(R.string.action_refresh),
                onClick = onRefresh,
            )
        },
        chromeOverlay = {
            // 列表下滑时显示轻盈居中收拢条，轻点滚回顶部展开搜索与筛选
            AnimatedVisibility(
                visible = searchCollapsed,
                enter = fadeIn(motion.fast()) + expandVertically(motion.fast()),
                exit = fadeOut(motion.fast()) + shrinkVertically(motion.fast()),
                modifier =
                    Modifier.align(Alignment.TopCenter).padding(top = Sizes.TopBarHeight + 34.dp),
            ) {
                Box(
                    modifier =
                        Modifier.clip(Radii.full)
                            .background(AStopTheme.colors.surfaceContainerHigh.copy(alpha = 0.92f))
                            .border(
                                0.8.dp,
                                AStopTheme.colors.outlineVariant.copy(alpha = 0.45f),
                                Radii.full,
                            )
                            .pressable(
                                onClick = {
                                    scope.launch { listState.animateScrollToItem(0) }
                                },
                                pressedScale = 0.96f,
                            )
                            .padding(horizontal = Spacing.Md, vertical = 5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                    ) {
                        Icon(
                            imageVector = AStopIcons.search.outline,
                            contentDescription = null,
                            tint = AStopTheme.colors.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.ext_wakechain_today_expand_search),
                            style = AStopTheme.typography.label,
                            color = AStopTheme.colors.onSurfaceVariant,
                        )
                    }
                }
            }
        },
    ) { padding ->
        PageList(padding, state = listState, cardGap = Spacing.CardGapCompact) {
            if (state.unavailable) {
                item(key = "unavailable", contentType = "card") { WakeUnavailableNotice(onRefresh) }
            }
            val stats = state.stats
            if (stats == null) {
                if (state.loading) item(key = "loading", contentType = "loading") { LoadingBox() }
            } else {
                item(key = "stats", contentType = "card") { TodayStatsCard(stats) }
                item(key = "search-scope", contentType = "controls") {
                    TodaySearchFilterBar(
                        query = state.query,
                        scope = state.scope,
                        onQueryChange = onQueryChange,
                        onScopeChange = onScopeChange,
                    )
                }
                if (state.targets.isEmpty()) {
                    item(key = "empty", contentType = "card") {
                        EmptyHint(
                            stringResource(
                                if (stats.topTargets.isEmpty()) R.string.ext_wakechain_today_empty
                                else R.string.ext_wakechain_today_filter_empty
                            )
                        )
                    }
                } else {
                    items(
                        state.targets,
                        key = { "app:${it.stat.userId}:${it.stat.packageName}" },
                        contentType = { "app" },
                    ) { item ->
                        TargetSummaryCard(
                            item = item,
                            onClick = { onOpenApp(item.stat.key) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayStatsCard(stats: WakeStats) {
    val colors = AStopTheme.colors
    AStopCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(Spacing.Md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            MetricTile(
                label = stringResource(R.string.ext_wakechain_today_total),
                value = wakeCount(stats.total),
                accent = colors.primary,
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = stringResource(R.string.ext_wakechain_stats_allowed),
                value = wakeCount(stats.allowed),
                accent = colors.success,
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = stringResource(R.string.ext_wakechain_stats_blocked),
                value = wakeCount(stats.blocked),
                accent = colors.danger,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TodaySearchFilterBar(
    query: String,
    scope: AppScope,
    onQueryChange: (String) -> Unit,
    onScopeChange: (AppScope) -> Unit,
) {
    var scopeOpen by remember { mutableStateOf(false) }
    val scopeAnchor = rememberLiquidMorphAnchor()
    val options =
        listOf(
            AppScope.ALL to R.string.running_scope_all,
            AppScope.THIRD_PARTY to R.string.running_scope_third_party,
            AppScope.SYSTEM to R.string.running_scope_system,
        )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        SearchField(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.ext_wakechain_today_search_hint),
            onClear = { onQueryChange("") },
            clearContentDescription = stringResource(R.string.action_clear),
            modifier = Modifier.weight(1f),
        )
        Box {
            SelectionTrigger(
                label = stringResource(options.first { it.first == scope }.second),
                onClick = { scopeOpen = true },
                morphAnchor = scopeAnchor,
            )
            GlassDropdownMenu(
                expanded = scopeOpen,
                onDismissRequest = { scopeOpen = false },
                anchor = scopeAnchor,
            ) {
                options.forEach { (value, labelRes) ->
                    GlassDropdownMenuItem(
                        text = stringResource(labelRes),
                        isSelected = value == scope,
                        onClick = {
                            scopeOpen = false
                            onScopeChange(value)
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetSummaryCard(
    item: WakeTodayTargetItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AStopTheme.colors
    val app: WakePackageStat = item.stat
    val displayLabel = rememberAppLabel(app.packageName)
    AStopCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding =
            PaddingValues(horizontal = Spacing.CardPaddingHorizontal, vertical = Spacing.Md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            AppIcon(app.key, 44.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                ) {
                    Text(
                        text = displayLabel,
                        style =
                            AStopTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    WakeUserBadge(app.userId)
                }
                Text(
                    text = app.packageName,
                    style =
                        AStopTheme.typography.label.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        ),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
                ) {
                    StatusBadge(
                        stringResource(R.string.ext_wakechain_pill_triggers, app.total.toInt()),
                        colors.info,
                        size = BadgeSize.Small,
                    )
                    StatusBadge(
                        stringResource(R.string.ext_wakechain_pill_allowed, app.allowed.toInt()),
                        colors.success,
                        size = BadgeSize.Small,
                    )
                    if (app.blocked > 0) {
                        StatusBadge(
                            stringResource(
                                R.string.ext_wakechain_pill_blocked,
                                app.blocked.toInt(),
                            ),
                            colors.danger,
                            size = BadgeSize.Small,
                        )
                    }
                }
            }
            Icon(
                imageVector = AStopIcons.chevronRight.outline,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconMedium),
            )
        }
    }
}

@Composable
internal fun WakeChainAppRecordsRoute(
    vm: WakeAppRecordsViewModel,
    key: AppKey,
    onBack: () -> Unit,
    onDiagnose: (String) -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    WakeChainAppRecordsScreen(
        key = key,
        state = state,
        onBack = onBack,
        onQueryChange = vm::setQuery,
        onFilterChange = vm::setFilter,
        onApplyRule = vm::applyDirectRule,
        onUndo = vm::undo,
        onLoadMore = vm::loadMore,
        onRefresh = vm::refresh,
        onDiagnose = onDiagnose,
        onMessageDismiss = vm::messageShown,
    )
}

/** 单应用今日记录二级页：应用概览顶卡 + 搜索与结果筛选 + 链路卡片（支持直接放行 / 拦截 + 撤销）。 */
@Composable
internal fun WakeChainAppRecordsScreen(
    key: AppKey,
    state: WakeAppRecordsState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (WakeTodayRecordFilter) -> Unit,
    onApplyRule: (WakeEvent, WakeEffect) -> Unit,
    onUndo: () -> Unit,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onDiagnose: (String) -> Unit,
    onMessageDismiss: () -> Unit,
) {
    val listState = rememberLazyListState()
    val appLabel = rememberAppLabel(key.packageName)

    PageScaffold(
        title = formatUserSuffix(appLabel, key.userId),
        onBack = onBack,
        largeTitle = false,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
        actions = {
            GlassIconButton(
                icon = AStopIcons.refresh.outline,
                contentDescription = stringResource(R.string.action_refresh),
                onClick = onRefresh,
            )
        },
    ) { padding ->
        PageList(padding, state = listState, cardGap = Spacing.CardGapCompact) {
            item(key = "app-summary", contentType = "hero") {
                AppRecordsSummaryCard(
                    key = key,
                    label = appLabel,
                    partial = state.daily == null && !state.endReached,
                    total = state.totalCount,
                    allowed = state.allowedCount,
                    blocked = state.blockedCount,
                )
            }
            if (state.undo != null) {
                item(key = "undo", contentType = "notice") {
                    WakeUndoNotice(onUndo = onUndo)
                }
            }
            item(key = "filter-bar", contentType = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                    SearchField(
                        query = state.query,
                        onQueryChange = onQueryChange,
                        placeholder = stringResource(R.string.ext_wakechain_records_search_hint),
                        onClear = { onQueryChange("") },
                        clearContentDescription = stringResource(R.string.action_clear),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                    ) {
                        RecordFilterChip(
                            label = "${stringResource(R.string.filter_all)} (${state.totalCount})",
                            selected = state.filter == WakeTodayRecordFilter.ALL,
                            accent = AStopTheme.colors.primary,
                            onClick = { onFilterChange(WakeTodayRecordFilter.ALL) },
                        )
                        RecordFilterChip(
                            label =
                                "${stringResource(R.string.ext_wakechain_effect_deny_done)} (${state.blockedCount})",
                            selected = state.filter == WakeTodayRecordFilter.BLOCKED,
                            accent = AStopTheme.colors.danger,
                            onClick = { onFilterChange(WakeTodayRecordFilter.BLOCKED) },
                        )
                        RecordFilterChip(
                            label =
                                "${stringResource(R.string.ext_wakechain_effect_allow_done)} (${state.allowedCount})",
                            selected = state.filter == WakeTodayRecordFilter.ALLOWED,
                            accent = AStopTheme.colors.success,
                            onClick = { onFilterChange(WakeTodayRecordFilter.ALLOWED) },
                        )
                    }
                }
            }
            if (state.unavailable) {
                item(key = "unavailable", contentType = "card") { WakeUnavailableNotice(onRefresh) }
            }
            if (state.loading && state.items.isEmpty()) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            } else if (state.items.isEmpty() && !state.unavailable && state.endReached) {
                item(key = "empty", contentType = "card") {
                    EmptyHint(
                        stringResource(
                            if (state.totalCount == 0L) R.string.ext_wakechain_today_app_empty
                            else R.string.ext_wakechain_today_filter_empty
                        )
                    )
                }
            }
            items(state.items, key = { it.id }, contentType = { "record" }) { event ->
                TodayRecordCard(
                    event = event,
                    appliedEffect = state.appliedRules[event.id],
                    busy = state.busy,
                    onAllow = { onApplyRule(event, WakeEffect.ALLOW) },
                    onBlock = { onApplyRule(event, WakeEffect.DENY) },
                    onDiagnose = { onDiagnose(event.id) },
                    modifier = Modifier.animateItem(),
                )
            }
            if (state.loadingMore) {
                item(key = "more", contentType = "loading") { LoadingBox() }
            }
        }
        if (!state.loading && !state.endReached) {
            LoadMoreEffect(
                listState,
                state.items.size,
                state.endReached,
                onLoadMore,
                state.nextCursor,
            )
        }
    }
}

@Composable
private fun AppRecordsSummaryCard(
    key: AppKey,
    label: String,
    partial: Boolean,
    total: Long,
    allowed: Long,
    blocked: Long,
) {
    val colors = AStopTheme.colors
    AStopCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(Spacing.Md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            AppIcon(key, 42.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                ) {
                    Text(
                        text = label,
                        style =
                            AStopTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    WakeUserBadge(key.userId)
                }
                Text(
                    text = key.packageName,
                    style =
                        AStopTheme.typography.label.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        ),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.size(Spacing.Sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            MetricTile(
                label =
                    stringResource(
                        if (partial) R.string.ext_wakechain_records_loaded
                        else R.string.ext_wakechain_today_total
                    ),
                value = total.toString(),
                accent = colors.primary,
                compact = true,
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = stringResource(R.string.ext_wakechain_stats_allowed),
                value = allowed.toString(),
                accent = colors.success,
                compact = true,
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = stringResource(R.string.ext_wakechain_stats_blocked),
                value = blocked.toString(),
                accent = colors.danger,
                compact = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayRecordCard(
    event: WakeEvent,
    appliedEffect: WakeEffect?,
    busy: Boolean,
    onAllow: () -> Unit,
    onBlock: () -> Unit,
    onDiagnose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = AStopTheme.colors
    val time = remember(event.time) { formatTime(context, event.time) }
    val callerName =
        wakePackageText(
            event.caller,
            event.callerUser,
            stringResource(R.string.ext_wakechain_system_caller),
        )
    val targetName =
        wakePackageText(
            event.target,
            event.targetUser,
            stringResource(R.string.ext_wakechain_system_caller),
        )
    val resultText = stringResource(wakeResultRes(event.reasonCode, event.blocked))
    val componentType = stringResource(wakeComponentRes(event.component))
    val targetStateText = event.targetState?.let { stringResource(wakeTargetStateRes(it)) }
    val shortComponent = event.componentName.substringAfterLast('/')

    AStopCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(Spacing.CardPaddingCompactHorizontal),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
            // 1. 结果徽章 + 原因 + 时间
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                WakeEventBadge(event)
                Text(
                    text = resultText,
                    style = AStopTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = time,
                    style = AStopTheme.typography.label.tnum(),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            // 2. 调用方 ➔ 目标链路可视化条
            InsetPanel(contentPadding = PaddingValues(horizontal = Spacing.Sm, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (event.caller.isNotBlank()) {
                            AppIcon(
                                event.caller,
                                22.dp,
                                userId = event.callerUser.takeIf { it >= 0 },
                            )
                        } else {
                            Icon(
                                imageVector = AStopIcons.cpu.outline,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Text(
                            text = callerName,
                            style =
                                AStopTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "➔",
                        style = AStopTheme.typography.label.copy(fontWeight = FontWeight.Bold),
                        color = colors.primary,
                    )
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AppIcon(
                            event.target,
                            22.dp,
                            userId = event.targetUser.takeIf { it >= 0 },
                        )
                        Text(
                            text = targetName,
                            style =
                                AStopTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 3. 组件名与触发详情
            if (shortComponent.isNotBlank()) {
                Text(
                    text = shortComponent,
                    style =
                        AStopTheme.typography.label.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                        ),
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val triggerLabel =
                when (event.trigger) {
                    WakeTrigger.ACTION -> "Action"
                    WakeTrigger.AUTHORITY -> "Authority"
                    WakeTrigger.NONE,
                    null -> null
                }
            val triggerDetail =
                listOfNotNull(
                        triggerLabel,
                        event.triggerValue.takeIf { it.isNotBlank() },
                    )
                    .joinToString(" · ")
            if (triggerDetail.isNotBlank()) {
                Text(
                    text = triggerDetail,
                    style = AStopTheme.typography.label,
                    color = colors.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // 4. 元数据徽章 + 诊断入口
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
                ) {
                    StatusBadge(componentType, colors.info, size = BadgeSize.Small)
                    if (targetStateText != null) {
                        StatusBadge(
                            targetStateText,
                            colors.onSurfaceVariant,
                            size = BadgeSize.Small,
                        )
                    }
                    val sourceLabel =
                        when (event.wakeupSource) {
                            WakeSource.DIRECT_SERVICE -> "Service"
                            WakeSource.SYSTEM_BIND -> "Bind"
                            WakeSource.BROADCAST -> "Broadcast"
                            WakeSource.PROVIDER -> "Provider"
                            WakeSource.ACTIVITY -> "Activity"
                            null -> null
                        }
                    if (sourceLabel != null) {
                        StatusBadge(sourceLabel, colors.onSurfaceVariant, size = BadgeSize.Small)
                    }
                }
                AStopIconButton(
                    icon = AStopIcons.info.outline,
                    contentDescription = stringResource(R.string.ext_wakechain_diagnose_title),
                    onClick = onDiagnose,
                    tint = colors.onSurfaceVariant,
                )
            }

            // 5. 已生效的直接操作反馈条
            if (appliedEffect != null) {
                val appliedTint =
                    if (appliedEffect == WakeEffect.ALLOW) colors.success else colors.danger
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(Radii.small)
                            .background(
                                appliedTint.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
                            )
                            .padding(horizontal = Spacing.Sm, vertical = 6.dp)
                ) {
                    Text(
                        text =
                            stringResource(
                                if (appliedEffect == WakeEffect.ALLOW)
                                    R.string.ext_wakechain_direct_allowed_tag
                                else R.string.ext_wakechain_direct_blocked_tag
                            ),
                        style = AStopTheme.typography.label.copy(fontWeight = FontWeight.Medium),
                        color = appliedTint,
                    )
                }
            }

            // 6. 单向快捷操作：已拦截仅显示「放行此链路」，已放行仅显示「拦截此链路」（按当前生效态翻转）
            if (event.target.isNotBlank()) {
                val effectiveBlocked =
                    when (appliedEffect) {
                        WakeEffect.ALLOW -> false
                        WakeEffect.DENY -> true
                        null -> event.blocked
                    }
                CardActions {
                    if (effectiveBlocked) {
                        PrimaryButton(
                            text = stringResource(R.string.ext_wakechain_allow_chain),
                            onClick = onAllow,
                            enabled = !busy,
                            icon = AStopIcons.check.outline,
                            compact = true,
                        )
                    } else {
                        DangerButton(
                            text = stringResource(R.string.ext_wakechain_block_chain),
                            onClick = onBlock,
                            enabled = !busy,
                            icon = AStopIcons.ban.outline,
                            compact = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordFilterChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val colors = AStopTheme.colors
    val bg =
        if (selected) accent.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
        else colors.onSurface.copy(alpha = if (colors.isDark) 0.08f else 0.05f)
    val border =
        if (selected) accent.copy(alpha = 0.55f) else colors.outlineVariant.copy(alpha = 0.30f)
    Box(
        modifier =
            Modifier.clip(Radii.full)
                .background(bg)
                .border(1.dp, border, Radii.full)
                .pressable(onClick = onClick, pressedScale = 0.96f)
                .padding(horizontal = Spacing.Md, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style =
                AStopTheme.typography.label.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
            color = if (selected) accent else colors.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}
