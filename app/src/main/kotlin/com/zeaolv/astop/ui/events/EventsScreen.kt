package com.zeaolv.astop.ui.events

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.ChipGroup
import com.zeaolv.astop.designsystem.components.FilterChip
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.SectionLabel
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.TimelineEntry
import com.zeaolv.astop.sdk.TimelineKind
import com.zeaolv.astop.ui.apps.TimelineText
import com.zeaolv.astop.ui.apps.netWakeDetailText
import com.zeaolv.astop.ui.apps.timelineLine
import com.zeaolv.astop.ui.apps.wakeCauseText
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatDateTime
import com.zeaolv.astop.ui.common.formatTime
import com.zeaolv.astop.ui.common.listItemMotion
import com.zeaolv.astop.ui.common.rememberAppLabel
import com.zeaolv.astop.ui.common.stackEffect
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 最近事件页：按应用聚合 / 日期时间线两种视图，按事件类型筛选。 */
@Composable
fun EventsRoute(vm: EventsViewModel, onBack: () -> Unit, onOpenApp: (AppKey) -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val zone = remember { ZoneId.systemDefault() }
    val timeline =
        remember(state.items, state.view, zone) {
            if (state.view == EventView.TIMELINE) groupByDay(state.items, zone) else emptyList()
        }
    val reduced = AStopTheme.motion.reduced

    PageScaffold(
        title = stringResource(R.string.events_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            GlassIconButton(
                AStopIcons.refresh.outline,
                stringResource(R.string.action_refresh),
                vm::refresh,
            )
        },
    ) { padding ->
        PageList(padding, state = listState) {
            item(key = "view", contentType = "segmented") {
                SegmentedControl(
                    options =
                        listOf(
                            stringResource(R.string.events_view_by_app),
                            stringResource(R.string.events_view_timeline),
                        ),
                    selectedIndex = state.view.ordinal,
                    onSelect = { vm.setView(EventView.entries[it]) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "filters", contentType = "chips") {
                ChipGroup {
                    EventFilter.entries.forEach { f ->
                        FilterChip(
                            text = stringResource(filterLabel(f)),
                            selected = state.filter == f,
                            onClick = { vm.setFilter(f) },
                        )
                    }
                }
            }
            if (state.loading && state.items.isEmpty()) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            } else if (state.items.isEmpty()) {
                item(key = "empty", contentType = "empty") {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        EmptyHint(
                            stringResource(
                                if (state.filter == EventFilter.ALL) R.string.timeline_empty
                                else R.string.events_empty_filtered
                            )
                        )
                        if (!state.endReached && !state.loadingMore) {
                            TextButton(stringResource(R.string.action_load_more), vm::loadMore)
                        }
                    }
                }
            } else if (state.view == EventView.BY_APP) {
                items(
                    state.groups.size,
                    key = {
                        "app-${state.groups[it].key.userId}-${state.groups[it].key.packageName}"
                    },
                    contentType = { "app_group" },
                ) { i ->
                    val g = state.groups[i]
                    val itemKey = "app-${g.key.userId}-${g.key.packageName}"
                    AppGroupCard(
                        group = g,
                        onClick = { onOpenApp(g.key) },
                        modifier =
                            listItemMotion(reduced).stackEffect(listState, itemKey, i, !reduced),
                    )
                }
            } else {
                items(
                    timeline.size,
                    key = { timeline[it].key },
                    contentType = { if (timeline[it] is TimelineListItem.Day) "day" else "event" },
                ) { i ->
                    // 时间线行没有卡片背景，不做堆叠，只做出入场
                    val motion = listItemMotion(reduced)
                    when (val item = timeline[i]) {
                        is TimelineListItem.Day -> DayHeader(item.date, zone, motion)
                        is TimelineListItem.Row ->
                            TimelineRow(item, motion) { onOpenApp(item.entry.key) }
                    }
                }
            }
            if (state.items.isNotEmpty()) {
                if (!state.endReached) {
                    item(key = "more", contentType = "loading") {
                        LaunchedEffect(state.items.size, state.loading, state.loadingMore) {
                            if (!state.loading) vm.loadMore()
                        }
                        LoadingBox()
                    }
                } else {
                    item(key = "end", contentType = "end") {
                        Text(
                            text = stringResource(R.string.events_end),
                            style = AStopTheme.typography.bodySmall,
                            color = AStopTheme.colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.Sm),
                        )
                    }
                }
            }
        }
    }
}

internal fun filterLabel(f: EventFilter): Int =
    when (f) {
        EventFilter.ALL -> R.string.events_filter_all
        EventFilter.FREEZE -> R.string.events_filter_freeze
        EventFilter.UNFREEZE -> R.string.events_filter_unfreeze
        EventFilter.PROCESS_ENDED -> R.string.events_filter_ended
        EventFilter.PAUSED -> R.string.events_filter_paused
    }

/** 记录类型对应的语义色：冻结 info、解冻 success、进程结束 warning、暂停 / 恢复 danger。 */
@Composable
internal fun kindColor(kind: TimelineKind): Color =
    when (kind) {
        TimelineKind.FREEZE -> AStopTheme.colors.info
        TimelineKind.UNFREEZE -> AStopTheme.colors.success
        TimelineKind.PROCESS_ENDED -> AStopTheme.colors.warning
        TimelineKind.FREEZE_PAUSED,
        TimelineKind.FREEZE_RESUMED -> AStopTheme.colors.danger
    }

/** 今天内显示时分，其余显示日期时间。 */
@Composable
internal fun rememberEventTime(time: Instant): String {
    val context = LocalContext.current
    return remember(time, context) {
        val zone = ZoneId.systemDefault()
        if (time.atZone(zone).toLocalDate() == LocalDate.now(zone)) formatTime(context, time)
        else formatDateTime(context, time)
    }
}

/** "按应用"视图的卡片。 */
@Composable
private fun AppGroupCard(group: AppEventGroup, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = rememberAppLabel(group.key.packageName)
    AStopCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            AppIcon(group.key, 44.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = AStopTheme.typography.titleSmall,
                    color = AStopTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = timelineLine(group.latest),
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = rememberEventTime(group.latest.time),
                    style = AStopTheme.typography.label,
                    color = AStopTheme.colors.onSurfaceVariant,
                )
            }
            StatusBadge(
                text = stringResource(R.string.events_count, group.count),
                color = kindColor(group.latest.kind),
                size = BadgeSize.Small,
            )
        }
    }
}

@Composable
internal fun DayHeader(date: LocalDate, zone: ZoneId, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val today = remember(zone) { LocalDate.now(zone) }
    val text =
        when (date) {
            today -> stringResource(R.string.events_day_today)
            today.minusDays(1) -> stringResource(R.string.events_day_yesterday)
            else ->
                remember(date, context) {
                    DateUtils.formatDateTime(
                        context,
                        date.atStartOfDay(zone).toInstant().toEpochMilli(),
                        DateUtils.FORMAT_SHOW_DATE or
                            DateUtils.FORMAT_SHOW_WEEKDAY or
                            DateUtils.FORMAT_ABBREV_ALL,
                    )
                }
        }
    SectionLabel(text, modifier)
}

/** 时间线一行：左侧时间，虚线 + 圆点，右侧应用与结果。 */
@Composable
private fun TimelineRow(row: TimelineListItem.Row, modifier: Modifier, onClick: () -> Unit) {
    val entry = row.entry
    val color = kindColor(entry.kind)
    val lineColor = AStopTheme.colors.outlineVariant
    val context = LocalContext.current
    val time = remember(entry.time, context) { formatTime(context, entry.time) }
    val label = rememberAppLabel(entry.key.packageName)
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .pressable(onClick = onClick, pressedScale = 0.98f)
    ) {
        Text(
            text = time,
            style = AStopTheme.typography.label,
            color = AStopTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier =
                Modifier.width(TIME_WIDTH).padding(top = Spacing.Sm + 2.dp, end = Spacing.Xs),
        )
        Spacer(Modifier.width(LINE_WIDTH).fillMaxHeight().drawTimelineLine(row, color, lineColor))
        Column(
            Modifier.weight(1f).padding(vertical = Spacing.Sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                AppIcon(entry.key, 22.dp)
                Text(
                    text = label,
                    style = AStopTheme.typography.body,
                    color = AStopTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                StatusBadge(
                    text = stringResource(TimelineText.kindRes(entry.kind)),
                    color = color,
                    size = BadgeSize.Small,
                )
                entry.reason?.let {
                    Text(
                        text = stringResource(TimelineText.reasonRes(it)),
                        style = AStopTheme.typography.bodySmall,
                        color = AStopTheme.colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val extraLine =
                entry.detail?.let { netWakeDetailText(it, entry.key.packageName) }
                    ?: entry.cause?.let { wakeCauseText(it, entry.key.packageName) }
            extraLine?.let {
                Text(
                    text = it,
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val TIME_WIDTH = 52.dp
private val LINE_WIDTH = 24.dp
private val DOT_Y = 20.dp
private val DOT_RADIUS = 4.dp

/** 画竖向虚线与圆点；非末行时向下多画一个卡片间距，使相邻行的线连成一条。 */
private fun Modifier.drawTimelineLine(
    row: TimelineListItem.Row,
    dot: Color,
    line: Color,
): Modifier = drawWithCache {
    val x = size.width / 2f
    val dotY = DOT_Y.toPx()
    val startY = if (row.first) dotY else 0f
    val endY = if (row.last) dotY else size.height + Spacing.CardGap.toPx()
    val strokeWidth = 1.5.dp.toPx()
    val dashLen = 4.dp.toPx()
    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(dashLen, dashLen))
    val dotRadius = DOT_RADIUS.toPx()
    val dotCenter = Offset(x, dotY)
    onDrawBehind {
        if (endY > startY) {
            drawLine(
                color = line,
                start = Offset(x, startY),
                end = Offset(x, endY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Butt,
                pathEffect = dashEffect,
            )
        }
        drawCircle(dot, radius = dotRadius, center = dotCenter)
    }
}

/** 一行紧凑的最近事件：应用图标、名称、结果文案与时间；供核心页卡片复用。 */
@Composable
fun RecentEventRow(entry: TimelineEntry, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ListRow(
        title = rememberAppLabel(entry.key.packageName),
        subtitle = timelineLine(entry),
        modifier = modifier,
        leading = { AppIcon(entry.key, 40.dp) },
        trailing = {
            Text(
                text = rememberEventTime(entry.time),
                style = AStopTheme.typography.label,
                color = AStopTheme.colors.onSurfaceVariant,
            )
        },
        onClick = onClick,
    )
}
