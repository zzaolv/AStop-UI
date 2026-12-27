package com.zeaolv.astop.ui.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.ChipGroup
import com.zeaolv.astop.designsystem.components.FilterChip
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.TimelineKind
import com.zeaolv.astop.ui.apps.AppTitleLine
import com.zeaolv.astop.ui.apps.TimelineText
import com.zeaolv.astop.ui.apps.netWakeDetailText
import com.zeaolv.astop.ui.apps.wakeCauseText
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatTime
import com.zeaolv.astop.ui.common.listItemMotion
import com.zeaolv.astop.ui.common.rememberAppLabel
import com.zeaolv.astop.ui.common.stackEffect
import java.time.ZoneId

/**
 * 单个应用的事件页：从运行详情、最近事件进入，只列 [key] 的冻结、解冻、进程结束等记录。
 *
 * [vm] 须以该应用的键创建（时间线视图）；事件卡片滚到顶部后堆叠。
 */
@Composable
fun AppEventsRoute(
    vm: EventsViewModel,
    key: AppKey,
    onBack: () -> Unit,
    onOpenRuntime: () -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val zone = remember { ZoneId.systemDefault() }
    val rows = remember(state.items, zone) { groupByDay(state.items, zone) }
    val reduced = AStopTheme.motion.reduced

    PageScaffold(
        title = stringResource(R.string.pg5_events_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            GlassIconButton(
                AStopIcons.process.outline,
                stringResource(R.string.pg5_open_runtime),
                onOpenRuntime,
            )
            GlassIconButton(
                AStopIcons.refresh.outline,
                stringResource(R.string.action_refresh),
                vm::refresh,
            )
        },
    ) { padding ->
        PageList(padding, state = listState) {
            item(key = "app", contentType = "app_header") { AppHeaderCard(key, onOpenRuntime) }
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
            when {
                state.loading && state.items.isEmpty() ->
                    item(key = "loading", contentType = "loading") { LoadingBox() }
                state.items.isEmpty() ->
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
                else ->
                    items(
                        rows.size,
                        key = { rows[it].key },
                        contentType = { if (rows[it] is TimelineListItem.Day) "day" else "event" },
                    ) { i ->
                        val motion = listItemMotion(reduced)
                        when (val row = rows[i]) {
                            // 日期标题没有卡片背景，只做出入场，不参与堆叠
                            is TimelineListItem.Day -> DayHeader(row.date, zone, motion)
                            is TimelineListItem.Row ->
                                EventCard(
                                    row,
                                    motion.stackEffect(listState, row.key, i, !reduced),
                                )
                        }
                    }
            }
            pagingFooter(state, vm)
        }
    }
}

/** 列表末尾：未到底时进入可见即加载下一页，到底后显示“没有更多了”。 */
private fun LazyListScope.pagingFooter(state: EventsUiState, vm: EventsViewModel) {
    if (state.items.isEmpty()) return
    if (!state.endReached) {
        item(key = "more", contentType = "loading") {
            LaunchedEffect(state.items.size, state.loadingMore) {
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

/** 页首的应用卡：图标、名称（分身角标）、包名；点按进入运行详情。 */
@Composable
internal fun AppHeaderCard(key: AppKey, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AStopCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            AppIcon(key, 48.dp)
            Column(Modifier.weight(1f)) {
                AppTitleLine(rememberAppLabel(key.packageName), false, key.userId)
                Text(
                    text = key.packageName,
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 一条事件：类型图标、类型与原因、时间。 */
@Composable
private fun EventCard(row: TimelineListItem.Row, modifier: Modifier) {
    val entry = row.entry
    val color = kindColor(entry.kind)
    val context = LocalContext.current
    val time = remember(entry.time, context) { formatTime(context, entry.time) }
    AStopCard(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            IconTile(kindIcon(entry.kind), color)
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(TimelineText.kindRes(entry.kind)),
                    style = AStopTheme.typography.titleSmall,
                    color = AStopTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                entry.reason?.let {
                    Text(
                        text = stringResource(TimelineText.reasonRes(it)),
                        style = AStopTheme.typography.bodySmall,
                        color = AStopTheme.colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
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
            Text(
                text = time,
                style = AStopTheme.typography.label,
                color = AStopTheme.colors.onSurfaceVariant,
            )
        }
    }
}

private fun kindIcon(kind: TimelineKind): ImageVector =
    when (kind) {
        TimelineKind.FREEZE -> AStopIcons.frozen.outline
        TimelineKind.UNFREEZE -> AStopIcons.thaw.outline
        TimelineKind.PROCESS_ENDED -> AStopIcons.stop.outline
        TimelineKind.FREEZE_PAUSED -> AStopIcons.pause.outline
        TimelineKind.FREEZE_RESUMED -> AStopIcons.play.outline
    }
