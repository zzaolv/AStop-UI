package com.zeaolv.astop.ui.usage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.MetricText
import com.zeaolv.astop.designsystem.components.SectionLabel
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.UsageSession
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatDateTime
import com.zeaolv.astop.ui.common.formatDuration
import com.zeaolv.astop.ui.common.formatTime
import com.zeaolv.astop.ui.common.listItemMotion
import com.zeaolv.astop.ui.common.stackEffect
import com.zeaolv.astop.ui.events.AppHeaderCard
import com.zeaolv.astop.ui.events.DayHeader
import java.time.LocalDate
import java.time.ZoneId

/** 单个应用的使用页；会话卡片滚到顶部后堆叠。 */
@Composable
fun AppUsageRoute(
    vm: AppUsageViewModel,
    onBack: () -> Unit,
    onOpenRuntime: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val zone = remember { ZoneId.systemDefault() }
    val data = state.data
    val rows = remember(data, zone) { data?.let { sessionRows(it.sessions, zone) }.orEmpty() }
    val reduced = AStopTheme.motion.reduced

    PageScaffold(
        title = stringResource(R.string.pg5_usage_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            GlassIconButton(
                AStopIcons.process.outline,
                stringResource(R.string.pg5_open_runtime),
                onOpenRuntime,
            )
        },
    ) { padding ->
        PageList(padding, state = listState) {
            item(key = "app", contentType = "app_header") { AppHeaderCard(vm.key, onOpenRuntime) }
            if (!state.enabled) {
                item(key = "disabled", contentType = "notice") {
                    NoticeCard(
                        text = stringResource(R.string.usage_summary_disabled),
                        actionText = stringResource(R.string.usage_open_settings),
                        onAction = onOpenSettings,
                    )
                }
                return@PageList
            }
            if (state.pending) {
                item(key = "pending", contentType = "notice") {
                    NoticeCard(stringResource(R.string.usage_pending_hint))
                }
            }
            item(key = "range", contentType = "segmented") {
                SegmentedControl(
                    options =
                        listOf(
                            stringResource(R.string.usage_range_today),
                            stringResource(R.string.usage_range_7d),
                            stringResource(R.string.usage_range_30d),
                        ),
                    selectedIndex = state.range.ordinal,
                    onSelect = { vm.setRange(UsageRange.entries[it]) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            when {
                state.loading && data == null ->
                    item(key = "loading", contentType = "loading") { LoadingBox() }
                state.failed && data == null ->
                    item(key = "error", contentType = "notice") {
                        NoticeCard(
                            text = stringResource(R.string.usage_load_failed),
                            icon = AStopIcons.refresh.outline,
                            tint = AStopTheme.colors.danger,
                            actionText = stringResource(R.string.action_retry),
                            onAction = vm::refresh,
                        )
                    }
                data == null || data.isEmpty ->
                    item(key = "empty", contentType = "empty") {
                        EmptyHint(stringResource(R.string.usage_range_empty))
                    }
                else -> {
                    item(key = "total", contentType = "card") { AppTotalCard(data) }
                    if (data.days.size > 1) {
                        item(key = "daily", contentType = "card") { DailyCard(data.days) }
                    }
                    if (data.hourly.any { it > 0 }) {
                        item(key = "hourly", contentType = "card") { HourlyCard(data.hourly) }
                    }
                    if (data.entries.isNotEmpty()) {
                        item(key = "entries", contentType = "card") { EntriesCard(data) }
                    }
                    if (rows.isNotEmpty()) {
                        item(key = "sessions", contentType = "label") {
                            SectionLabel(stringResource(R.string.pg5_usage_sessions))
                        }
                        items(
                            rows.size,
                            key = { rows[it].key },
                            contentType = { if (rows[it] is SessionRow.Day) "day" else "session" },
                        ) { i ->
                            val motion = listItemMotion(reduced)
                            when (val row = rows[i]) {
                                is SessionRow.Day -> DayHeader(row.date, zone, motion)
                                is SessionRow.Item ->
                                    SessionCard(
                                        row.session,
                                        motion.stackEffect(listState, row.key, i, !reduced),
                                    )
                            }
                        }
                        if (data.sessionsCapped) {
                            item(key = "capped", contentType = "end") {
                                Text(
                                    text = stringResource(R.string.pg5_sessions_capped),
                                    style = AStopTheme.typography.bodySmall,
                                    color = AStopTheme.colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier =
                                        Modifier.fillMaxWidth().padding(vertical = Spacing.Sm),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppTotalCard(data: AppUsageData) {
    val context = LocalContext.current
    val dash = "–"
    GroupCard(title = stringResource(R.string.usage_total_title)) {
        CardBody {
            MetricText(value = formatDuration(context, data.foreground))
            CompareText(data.foreground, data.previousForeground)
            StatGrid(
                listOf(
                    stringResource(R.string.usage_stat_sessions) to
                        stringResource(R.string.usage_count_times, data.sessionCount),
                    stringResource(R.string.usage_stat_avg) to
                        formatDuration(context, data.averageSession),
                    stringResource(R.string.usage_stat_longest) to
                        formatDuration(context, data.longestSession),
                    stringResource(R.string.usage_stat_first) to
                        (data.firstUse?.let { formatDateTime(context, it) } ?: dash),
                    stringResource(R.string.usage_stat_last) to
                        (data.lastUse?.let { formatDateTime(context, it) } ?: dash),
                    stringResource(R.string.pg5_usage_launches) to data.launches.toString(),
                    stringResource(R.string.pg5_usage_notifications) to
                        data.notifications.toString(),
                    stringResource(R.string.pg5_usage_wakeups) to data.wakeups.toString(),
                    stringResource(R.string.pg5_usage_frozen) to
                        formatDuration(context, data.frozen),
                )
            )
        }
    }
}

/** 打开来源：桌面 / 通知 / 最近任务 / 其他应用 / 返回 / 系统 / 系统界面 / 未知，各占多少次。 */
@Composable
private fun EntriesCard(data: AppUsageData) {
    val total = data.entries.sumOf { it.second }.coerceAtLeast(1)
    GroupCard(title = stringResource(R.string.usage_entries_title)) {
        CardBody {
            StatGrid(
                data.entries.map { (entry, count) ->
                    stringResource(entryRes(entry)) to
                        stringResource(
                            R.string.usage_entry_value,
                            count,
                            count * 100 / total,
                        )
                }
            )
        }
    }
}

@Composable
private fun SessionCard(session: UsageSession, modifier: Modifier) {
    val context = LocalContext.current
    val range =
        remember(session, context) {
            formatTime(context, session.start) to formatTime(context, session.end)
        }
    AStopCard(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            IconTile(AStopIcons.clock.outline, AStopTheme.colors.primary)
            Text(
                text = stringResource(R.string.pg5_session_range, range.first, range.second),
                style = AStopTheme.typography.body,
                color = AStopTheme.colors.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatDuration(context, session.duration),
                style = AStopTheme.typography.label,
                color = AStopTheme.colors.onSurfaceVariant,
            )
        }
    }
}

@Immutable
internal sealed interface SessionRow {
    val key: String

    data class Day(val date: LocalDate) : SessionRow {
        override val key: String = "day-$date"
    }

    data class Item(val index: Int, val session: UsageSession) : SessionRow {
        override val key: String = "s-$index-${session.start.toEpochMilli()}"
    }
}

/** 按开始时间所在日期分组；[sessions] 须已按时间倒序。 */
internal fun sessionRows(sessions: List<UsageSession>, zone: ZoneId): List<SessionRow> {
    val out = ArrayList<SessionRow>(sessions.size + 8)
    var day: LocalDate? = null
    sessions.forEachIndexed { i, s ->
        val d = s.start.atZone(zone).toLocalDate()
        if (d != day) {
            day = d
            out += SessionRow.Day(d)
        }
        out += SessionRow.Item(i, s)
    }
    return out
}
