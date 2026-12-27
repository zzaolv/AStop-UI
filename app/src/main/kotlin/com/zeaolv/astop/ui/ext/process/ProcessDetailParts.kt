package com.zeaolv.astop.ui.ext.process

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.ProcessSample
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.ext.memory.TrendBlock
import com.zeaolv.astop.ui.ext.memory.TrendSeries

/** 趋势卡：CPU 与内存两条折线分开画，下方是内存构成条与说明。 */
@Composable
internal fun TrendCard(
    proc: ProcessSample,
    cpuHistory: List<Float>,
    memHistory: List<Float>,
) {
    val colors = AStopTheme.colors
    val cpuLabel = stringResource(R.string.process_detail_trend_cpu)
    val memLabel = stringResource(R.string.process_detail_trend_mem)
    val cpuLatest = formatCpu(proc.cpuPercent)
    val memLatest = rememberKb(proc.memoryKb())
    val cpuSeries =
        remember(cpuLabel, cpuLatest, colors.primary, cpuHistory) {
            listOf(TrendSeries(cpuLabel, cpuLatest, colors.primary, cpuHistory))
        }
    val memSeries =
        remember(memLabel, memLatest, colors.info, memHistory) {
            listOf(TrendSeries(memLabel, memLatest, colors.info, memHistory))
        }
    GroupCard(title = stringResource(R.string.process_detail_section_trend)) {
        TrendBlock(cpuSeries)
        TrendBlock(memSeries)
        MemoryBreakdown(proc)
        Text(
            stringResource(R.string.process_detail_trend_note),
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurfaceVariant,
            modifier =
                Modifier.padding(
                    horizontal = Spacing.CardPaddingCompactHorizontal,
                    vertical = Spacing.Xs + 2.dp,
                ),
        )
    }
}

private class BreakdownPart(val label: String, val kb: Long, val color: Color)

/** 内存构成：PSS、RSS 中的共享部分、Swap 三段，宽度按 KB 占比。 */
@Composable
private fun MemoryBreakdown(proc: ProcessSample) {
    val colors = AStopTheme.colors
    val pss = proc.pssKb
    val pssLabel = stringResource(R.string.process_detail_mem_pss)
    val sharedLabel = stringResource(R.string.process_detail_mem_shared)
    val swapLabel = stringResource(R.string.process_detail_mem_swap)
    val parts = buildList {
        if (pss != null && pss > 0L) add(BreakdownPart(pssLabel, pss, colors.primary))
        if (pss != null && proc.rssKb > pss) {
            add(BreakdownPart(sharedLabel, proc.rssKb - pss, colors.info))
        }
        if (proc.swapKb > 0L) add(BreakdownPart(swapLabel, proc.swapKb, colors.warning))
    }
    val total = parts.sumOf { it.kb }
    if (total <= 0L) return
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .padding(
                    horizontal = Spacing.CardPaddingCompactHorizontal,
                    vertical = Spacing.Xs + 2.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(R.string.process_detail_mem_breakdown),
            style = AStopTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape)) {
            parts.forEach { p ->
                Box(Modifier.weight(p.kb.toFloat()).height(10.dp).background(p.color))
            }
        }
        parts.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(p.color))
                Text(
                    p.label,
                    style = AStopTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(start = Spacing.Sm).weight(1f),
                )
                Text(
                    rememberKb(p.kb),
                    style = AStopTheme.typography.bodySmall,
                    color = colors.onSurface,
                    maxLines = 1,
                )
            }
        }
    }
}
