package com.zeaolv.astop.ui.ext.memory

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.tnum
import com.zeaolv.astop.sdk.ButlerCycle
import com.zeaolv.astop.sdk.ButlerResult
import com.zeaolv.astop.sdk.ButlerTrigger
import com.zeaolv.astop.sdk.MemoryCompactionMode
import com.zeaolv.astop.sdk.MemoryGcMode
import com.zeaolv.astop.sdk.MemoryHealth
import com.zeaolv.astop.sdk.MemoryPolicyMode
import com.zeaolv.astop.sdk.MemoryTrimMode
import com.zeaolv.astop.sdk.ZramControllerState
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.rememberBytes

@Composable
internal fun policyLabel(mode: MemoryPolicyMode): String =
    stringResource(
        when (mode) {
            MemoryPolicyMode.INHERIT -> R.string.ext_memory_mode_inherit
            MemoryPolicyMode.OFF -> R.string.ext_memory_mode_off
            MemoryPolicyMode.AUTO -> R.string.ext_memory_mode_auto
            MemoryPolicyMode.CUSTOM -> R.string.ext_memory_mode_custom
        }
    )

@Composable
internal fun trimLabel(mode: MemoryTrimMode): String =
    stringResource(
        when (mode) {
            MemoryTrimMode.OFF -> R.string.ext_memory_trim_off
            MemoryTrimMode.AUTO -> R.string.ext_memory_trim_auto
            MemoryTrimMode.UI_HIDDEN -> R.string.ext_memory_trim_ui_hidden
        }
    )

@Composable
internal fun gcLabel(mode: MemoryGcMode): String =
    stringResource(
        when (mode) {
            MemoryGcMode.OFF -> R.string.ext_memory_gc_off
            MemoryGcMode.AUTO -> R.string.ext_memory_gc_auto
            MemoryGcMode.PROCESS_IN_BACKGROUND -> R.string.ext_memory_gc_process
            MemoryGcMode.SIGUSR1 -> R.string.ext_memory_gc_signal
        }
    )

@Composable
internal fun compactionLabel(mode: MemoryCompactionMode): String =
    stringResource(
        when (mode) {
            MemoryCompactionMode.OFF -> R.string.ext_memory_compaction_off
            MemoryCompactionMode.AUTO -> R.string.ext_memory_compaction_auto
            MemoryCompactionMode.FILE -> R.string.ext_memory_compaction_file
            MemoryCompactionMode.ANON -> R.string.ext_memory_compaction_anon
            MemoryCompactionMode.FULL -> R.string.ext_memory_compaction_full
        }
    )

@Composable
internal fun healthLabel(health: MemoryHealth): String =
    stringResource(
        when (health) {
            MemoryHealth.HEALTHY -> R.string.ext_memory_health_healthy
            MemoryHealth.CONCERN -> R.string.ext_memory_health_concern
            MemoryHealth.CRITICAL -> R.string.ext_memory_health_critical
        }
    )

@Composable
internal fun healthColor(health: MemoryHealth): Color =
    when (health) {
        MemoryHealth.HEALTHY -> AStopTheme.colors.success
        MemoryHealth.CONCERN -> AStopTheme.colors.warning
        MemoryHealth.CRITICAL -> AStopTheme.colors.danger
    }

@Composable
internal fun resultLabel(result: ButlerResult): String =
    stringResource(
        when (result) {
            ButlerResult.APPLIED -> R.string.ext_memory_result_applied
            ButlerResult.NO_RANGE -> R.string.ext_memory_result_no_range
            ButlerResult.THROTTLED -> R.string.ext_memory_result_throttled
            ButlerResult.TRANSIENT_FAILURE -> R.string.ext_memory_result_failure
            ButlerResult.CANCELLED -> R.string.ext_memory_result_cancelled
            ButlerResult.UNSUPPORTED -> R.string.ext_memory_result_unsupported
        }
    )

@Composable
internal fun triggerLabel(trigger: ButlerTrigger): String =
    stringResource(
        when (trigger) {
            ButlerTrigger.SCHEDULED -> R.string.ext_memory_trigger_scheduled
            ButlerTrigger.BACKGROUND -> R.string.ext_memory_trigger_background
            ButlerTrigger.MANUAL -> R.string.ext_memory_trigger_manual
        }
    )

@Composable
internal fun controllerStateLabel(state: ZramControllerState): String =
    stringResource(
        when (state) {
            ZramControllerState.OBSERVING -> R.string.ext_memory_zram_state_observing
            ZramControllerState.PENDING -> R.string.ext_memory_zram_state_pending
            ZramControllerState.TAKEN_OVER -> R.string.ext_memory_zram_state_taken_over
        }
    )

/** 一轮管家的结果摘要：释放量、无需整理或跳过原因。 */
@Composable
internal fun cycleSummary(cycle: ButlerCycle): String {
    val skipped = cycle.skippedReason
    return when {
        skipped != null ->
            stringResource(
                R.string.ext_memory_cycle_skipped,
                stringResource(
                    when (skipped) {
                        "cpu_busy" -> R.string.ext_memory_skip_cpu_busy
                        "no_candidate" -> R.string.ext_memory_skip_no_candidate
                        "not_background" -> R.string.ext_memory_skip_not_background
                        "busy" -> R.string.ext_memory_skip_busy
                        else -> R.string.ext_memory_skip_other
                    }
                ),
            )
        cycle.applied > 0 ->
            stringResource(
                R.string.ext_memory_cycle_freed,
                cycle.applied,
                rememberBytes(cycle.freedBytes),
            )
        else -> stringResource(R.string.ext_memory_cycle_nothing)
    }
}

// 占比条与折线图，不引入图表依赖
@Composable
internal fun UsageBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = AStopTheme.colors.primary,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(Radii.full)
            .background(AStopTheme.colors.surfaceContainerHigh)
    ) {
        Box(
            Modifier.fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(Radii.full)
                .background(color)
        )
    }
}

@Immutable
internal data class TrendSeries(
    val label: String,
    val latest: String,
    val color: Color,
    val values: List<Float>,
)

/** 折线图：曲线共用纵轴（0 到最大值），横轴等距采样；至少两个点才画线。 */
@Composable
internal fun LineChart(
    series: List<TrendSeries>,
    modifier: Modifier = Modifier,
    height: Dp = 96.dp,
) {
    val grid = AStopTheme.colors.outlineVariant
    Spacer(
        modifier.fillMaxWidth().height(height).drawWithCache {
            val top = series.maxOfOrNull { s -> s.values.maxOrNull() ?: 0f } ?: 0f
            val maxValue = if (top > 0f) top else 1f
            val line = 1.dp.toPx()
            val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val paths = series.mapNotNull { s ->
                if (s.values.size < 2) return@mapNotNull null
                val path = Path()
                val denom = (s.values.size - 1).toFloat()
                s.values.forEachIndexed { i, v ->
                    val x = size.width * i / denom
                    val y = size.height * (1f - v / maxValue)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                s.color to path
            }
            onDrawBehind {
                for (i in 0..2) {
                    val y = size.height * i / 2f
                    drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = line)
                }
                for ((color, path) in paths) {
                    drawPath(path, color, style = stroke)
                }
            }
        }
    )
}

/** 折线图加图例（颜色点 + 名称 + 最新值，不只靠颜色表意）；不足两个点显示"采集中"。 */
@Composable
internal fun TrendBlock(series: List<TrendSeries>, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(
                horizontal = Spacing.CardPaddingCompactHorizontal,
                vertical = Spacing.Xs + 2.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (series.none { it.values.size >= 2 }) {
            EmptyHint(stringResource(R.string.ext_memory_trend_collecting))
        } else {
            LineChart(series, height = 84.dp)
        }
        series.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(s.color))
                Text(
                    s.label,
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(start = Spacing.Sm).weight(1f),
                )
                Text(
                    s.latest,
                    style = AStopTheme.typography.bodySmall.tnum(),
                    color = AStopTheme.colors.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
