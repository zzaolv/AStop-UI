package com.zeaolv.astop.ui.ext.process

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.StatusDot
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors

/** 回收优先级所处区间（值越大越容易被回收）。 */
internal enum class AdjBand(@StringRes val label: Int, val start: Int, val end: Int) {
    SYSTEM(R.string.process_card_adj_band_system, -1000, 0),
    FOREGROUND(R.string.process_card_adj_band_foreground, 0, 1),
    VISIBLE(R.string.process_card_adj_band_visible, 1, 300),
    SERVICE(R.string.process_card_adj_band_service, 300, 900),
    CACHED(R.string.process_card_adj_band_cached, 900, 1000),
}

/** adj 到区间：<0 系统，0 前台，1..299 可见 / 可感知，300..899 后台服务，>=900 缓存。 */
internal fun adjBand(adj: Int): AdjBand =
    when {
        adj < 0 -> AdjBand.SYSTEM
        adj == 0 -> AdjBand.FOREGROUND
        adj < 300 -> AdjBand.VISIBLE
        adj < 900 -> AdjBand.SERVICE
        else -> AdjBand.CACHED
    }

/** 回收优先级：[original] 是系统给的原值，[modified] 是改动后实际生效的值，没有改动时为空。 */
internal data class AdjValues(val original: Int, val modified: Int?)

/** 由系统记录值与内核实际值得到要显示的数值；只有一个可读时按没有改动显示，都读不到为空。 */
internal fun adjValues(systemAdj: Int?, kernelAdj: Int?): AdjValues? {
    val kernel = validAdj(kernelAdj)
    val original = validAdj(systemAdj) ?: return kernel?.let { AdjValues(it, null) }
    return AdjValues(original, kernel?.takeIf { it != original })
}

/** 回收优先级刻度条：五段等宽，标记点按区间内的相对位置落点；原值为深色点，改动后的值为紫色点。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdjScale(values: AdjValues, modifier: Modifier = Modifier) {
    val colors = AStopTheme.colors
    val original = values.original
    val modified = values.modified
    val band = adjBand(modified ?: original)
    val originalBand = stringResource(adjBand(original).label)
    val originalText = stringResource(R.string.process_card_adj_original, original, originalBand)
    val modifiedText = modified?.let {
        stringResource(R.string.process_card_adj_modified, it, stringResource(band.label))
    }
    val description =
        stringResource(
            R.string.process_card_adj_description,
            if (modifiedText == null) "$originalBand $original" else "$originalText, $modifiedText",
        )
    val bands = AdjBand.entries
    val bandColors: List<Color> =
        listOf(colors.info, colors.success, colors.primary, colors.warning, colors.outline)
    val track = colors.surfaceContainerHigh
    val marker = colors.onSurface
    val modifiedMarker = TileColors.Purple
    Column(
        modifier =
            modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            val gap = 2.dp.toPx()
            val barH = 6.dp.toPx()
            val top = (size.height - barH) / 2f
            val segW = (size.width - gap * (bands.size - 1)) / bands.size
            val radius = CornerRadius(barH / 2f)
            drawRoundRect(track, Offset(0f, top), Size(size.width, barH), radius)
            bands.forEachIndexed { i, b ->
                val active = b == band
                drawRoundRect(
                    color = bandColors[i].copy(alpha = if (active) 1f else 0.35f),
                    topLeft = Offset(i * (segW + gap), top),
                    size = Size(segW, barH),
                    cornerRadius = radius,
                )
            }
            fun drawMarker(adj: Int, color: Color) {
                val center =
                    Offset(
                        adjBand(adj).ordinal * (segW + gap) + segW * adjFraction(adj),
                        size.height / 2f,
                    )
                drawCircle(track, radius = 5.dp.toPx(), center = center)
                drawCircle(color, radius = 3.5f.dp.toPx(), center = center)
            }
            drawMarker(original, marker)
            if (modified != null) drawMarker(modified, modifiedMarker)
        }
        if (modifiedText == null) {
            AdjText(stringResource(R.string.process_card_adj_label, originalBand, original))
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                AdjText(stringResource(R.string.ext_process_field_adj))
                AdjLegend(marker, originalText)
                AdjLegend(modifiedMarker, modifiedText)
            }
        }
    }
}

/** [adj] 在所处区间内的相对位置（0..1）。 */
private fun adjFraction(adj: Int): Float {
    val band = adjBand(adj)
    if (band == AdjBand.FOREGROUND) return 0.5f
    return ((adj - band.start).toFloat() / (band.end - band.start).toFloat()).coerceIn(0f, 1f)
}

@Composable
private fun AdjLegend(color: Color, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StatusDot(color, size = 7.dp)
        AdjText(text)
    }
}

@Composable
private fun AdjText(text: String) {
    Text(
        text = text,
        style = AStopTheme.typography.bodySmall,
        color = AStopTheme.colors.onSurfaceVariant,
    )
}
