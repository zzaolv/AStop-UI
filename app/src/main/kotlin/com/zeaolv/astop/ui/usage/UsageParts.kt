package com.zeaolv.astop.ui.usage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.RankingKind
import com.zeaolv.astop.sdk.UsageEntry
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.formatDuration
import java.time.Duration

/** 与上一周期的对比：多 / 少多少，或持平。 */
@Composable
internal fun CompareText(current: Duration, previous: Duration) {
    val context = LocalContext.current
    val diff = current.minus(previous)
    val text =
        when {
            diff.seconds >= 60 ->
                stringResource(R.string.usage_compare_up, formatDuration(context, diff))
            diff.seconds <= -60 ->
                stringResource(R.string.usage_compare_down, formatDuration(context, diff.negated()))
            else -> stringResource(R.string.usage_compare_same)
        }
    Text(
        text = text,
        style = AStopTheme.typography.bodySmall,
        color = AStopTheme.colors.onSurfaceVariant,
    )
}

/** 两列的统计格。 */
@Composable
internal fun StatGrid(cells: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
        cells.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.Md)) {
                row.forEach { (label, value) -> StatCell(label, value, Modifier.weight(1f)) }
                if (row.size == 1) Column(Modifier.weight(1f)) {}
            }
        }
    }
}

@Composable
internal fun StatCell(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(
            text = label,
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = AStopTheme.typography.titleSmall,
            color = AStopTheme.colors.onSurface,
            maxLines = 1,
        )
    }
}

/** 24 小时分布：每小时一根柱，标出 0 / 6 / 12 / 18 / 24 点。 */
@Composable
internal fun HourlyCard(hourly: List<Long>) {
    val context = LocalContext.current
    val max = hourly.maxOrNull() ?: 0L
    val peak = hourly.indexOf(max)
    val description = stringResource(R.string.usage_hourly_cd, peak)
    GroupCard(title = stringResource(R.string.usage_hourly_title)) {
        CardBody {
            Text(
                text = formatDuration(context, Duration.ofSeconds(max)),
                style = AStopTheme.typography.label,
                color = AStopTheme.colors.onSurfaceVariant,
            )
            UsageBars(
                values = hourly,
                modifier =
                    Modifier.fillMaxWidth().height(HOURLY_HEIGHT).semantics {
                        contentDescription = description
                    },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(0, 6, 12, 18, 24).forEach {
                    Text(
                        text = it.toString(),
                        style = AStopTheme.typography.label,
                        color = AStopTheme.colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private val HOURLY_HEIGHT = 96.dp

/** 柱状图：没有数据的柱画成细轨道。 */
@Composable
internal fun UsageBars(values: List<Long>, modifier: Modifier = Modifier) {
    val bar = AStopTheme.colors.primary
    val track = AStopTheme.colors.outlineVariant
    Canvas(modifier) {
        val n = values.size
        if (n == 0) return@Canvas
        val gap = (if (n > 10) 3.dp else 8.dp).toPx()
        val barWidth = ((size.width - gap * (n - 1)) / n).coerceAtLeast(1f)
        val max = values.max().coerceAtLeast(1L)
        val minHeight = 2.dp.toPx()
        val radius = CornerRadius(minOf(barWidth / 2f, 4.dp.toPx()))
        values.forEachIndexed { i, v ->
            val h = if (v <= 0) minHeight else (size.height * v / max).coerceAtLeast(minHeight)
            drawRoundRect(
                color = if (v <= 0) track else bar,
                topLeft = Offset(i * (barWidth + gap), size.height - h),
                size = Size(barWidth, h),
                cornerRadius = radius,
            )
        }
    }
}

internal fun rankingKindRes(kind: RankingKind): Int =
    when (kind) {
        RankingKind.FOREGROUND_TIME -> R.string.usage_rank_foreground
        RankingKind.LAUNCHES -> R.string.pg5_usage_launches
        RankingKind.NOTIFICATIONS -> R.string.pg5_usage_notifications
        RankingKind.WAKEUPS -> R.string.pg5_usage_wakeups
        RankingKind.NIGHT_USE -> R.string.usage_rank_night
    }

/** 时长类排行的数值是秒，其余是次数。 */
internal fun RankingKind.isDuration(): Boolean =
    this == RankingKind.FOREGROUND_TIME || this == RankingKind.NIGHT_USE

internal fun entryRes(entry: UsageEntry): Int =
    when (entry) {
        UsageEntry.LAUNCHER -> R.string.usage_entry_launcher
        UsageEntry.NOTIFICATION -> R.string.usage_entry_notification
        UsageEntry.RECENTS -> R.string.usage_entry_recents
        UsageEntry.OTHER_APP -> R.string.usage_entry_other_app
        UsageEntry.BACK -> R.string.usage_entry_back
        UsageEntry.SYSTEM -> R.string.usage_entry_system
        UsageEntry.SYSTEM_UI -> R.string.usage_entry_system_ui
        UsageEntry.UNKNOWN -> R.string.usage_entry_unknown
    }
