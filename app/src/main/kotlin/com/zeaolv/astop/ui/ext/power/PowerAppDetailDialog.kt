@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.zeaolv.astop.ui.ext.power

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.InsetPanel
import com.zeaolv.astop.designsystem.components.LocalElasticButtons
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.PowerAppUsage
import com.zeaolv.astop.sdk.PowerPoint
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.rememberAppLabel
import kotlin.math.ceil
import kotlin.math.roundToInt

/** 单个应用的耗电详情弹窗。 */
@Composable
internal fun PowerAppDetailDialog(
    app: PowerAppUsage,
    sessionPoints: List<PowerPoint>,
    onDismiss: () -> Unit,
) {
    val colors = AStopTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    val label = rememberAppLabel(app.key.packageName)
    val series = remember(app, sessionPoints) { buildAppDetailSeries(app, sessionPoints) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier =
                Modifier.padding(horizontal = Spacing.Lg)
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
                    .heightIn(max = 660.dp)
                    .shadow(16.dp, Radii.dialog)
                    .clip(Radii.dialog)
                    .background(colors.surfaceContainerHigh, Radii.dialog)
                    .border(0.8.dp, colors.outlineVariant.copy(alpha = 0.45f), Radii.dialog)
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing.Lg)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.Md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(app.key, 42.dp, shape = CircleShape)
                Spacer(Modifier.width(Spacing.Md))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                    ) {
                        Text(
                            text = label,
                            style = AStopTheme.typography.title,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (app.key.userId != 0) {
                            StatusBadge(
                                text = "U${app.key.userId}",
                                color = colors.info,
                                size = BadgeSize.Small,
                            )
                        }
                    }
                    Text(
                        text = app.key.packageName,
                        style =
                            AStopTheme.typography.label.copy(
                                fontFamily = FontFamily.Monospace,
                                color = colors.onSurfaceVariant,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = AStopIcons.close.outline,
                        contentDescription = stringResource(R.string.action_dismiss),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            AppUsageDualChart(series = series)

            Spacer(Modifier.height(Spacing.Md))

            Text(
                text = stringResource(R.string.ext_power_detail_runtime_dist),
                style = AStopTheme.typography.titleSmall,
                color = colors.onSurface,
                modifier = Modifier.padding(bottom = Spacing.Xs),
            )
            val fgSec = app.foreground.seconds.coerceAtLeast(0L)
            val bgSec = app.background.seconds.coerceAtLeast(0L)
            val fzSec = app.frozen.seconds.coerceAtLeast(0L)
            val totalSec = (fgSec + bgSec + fzSec).coerceAtLeast(1L)
            val fgW = fgSec.toFloat() / totalSec
            val bgW = bgSec.toFloat() / totalSec
            val fzW = fzSec.toFloat() / totalSec
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(10.dp)
                        .clip(Radii.full)
                        .background(colors.onSurface.copy(alpha = 0.1f))
            ) {
                if (fgW > 0f) Box(Modifier.fillMaxHeight().weight(fgW).background(colors.success))
                if (bgW > 0f) Box(Modifier.fillMaxHeight().weight(bgW).background(colors.info))
                if (fzW > 0f) {
                    Box(
                        Modifier.fillMaxHeight()
                            .weight(fzW)
                            .background(colors.onSurfaceVariant.copy(alpha = 0.55f))
                    )
                }
            }
            Spacer(Modifier.height(Spacing.Xs))
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.Md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
            ) {
                StatusBadge(
                    text =
                        "${stringResource(R.string.filter_foreground)}: ${formatElapsedShort(fgSec)}",
                    color = colors.success,
                    size = BadgeSize.Small,
                )
                StatusBadge(
                    text =
                        "${stringResource(R.string.filter_background)}: ${formatElapsedShort(bgSec)}",
                    color = colors.info,
                    size = BadgeSize.Small,
                )
                StatusBadge(
                    text =
                        "${stringResource(R.string.filter_frozen)}: ${formatElapsedShort(fzSec)}",
                    color = colors.onSurfaceVariant,
                    size = BadgeSize.Small,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    val avgW = app.avgPowerMw / 1000.0
                    val minW = app.minPowerMw / 1000.0
                    val maxW = app.maxPowerMw / 1000.0
                    DetailMetricCard(
                        title = stringResource(R.string.ext_power_avg_consumption),
                        value = String.format(locale, "%.2f W", avgW),
                        badgeText = String.format(locale, "%.2f W ~ %.2f W", minW, maxW),
                        badgeColor = colors.info,
                        modifier = Modifier.weight(1f),
                    )
                    val avgT = app.avgTempC.roundToInt()
                    val minT = app.minTempC.roundToInt()
                    val maxT = app.maxTempC.roundToInt()
                    val hasTemp = app.maxTempC > 0.0
                    DetailMetricCard(
                        title = stringResource(R.string.ext_power_detail_temp),
                        value = if (hasTemp) "$avgT ℃" else "-- ℃",
                        badgeText = if (hasTemp) "${minT}℃ ~ ${maxT}℃" else "--",
                        badgeColor = colors.warning,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    val runtimeSec = app.runtime.seconds.coerceAtLeast(fgSec + bgSec + fzSec)
                    val fgRatio =
                        if (runtimeSec > 0L)
                            (fgSec.toDouble() / runtimeSec * 100.0).coerceIn(0.0, 100.0)
                        else 100.0
                    DetailMetricCard(
                        title = stringResource(R.string.ext_power_detail_fg_power),
                        value = String.format(locale, "%.2f mAh", app.consumedMah),
                        badgeText = stringResource(R.string.ext_power_detail_fg_ratio, fgRatio),
                        badgeColor = colors.primary,
                        modifier = Modifier.weight(1f),
                    )
                    DetailMetricCard(
                        title = stringResource(R.string.ext_power_detail_off_power),
                        value = String.format(locale, "%.2f mAh", app.offMah),
                        badgeText = stringResource(R.string.ext_power_detail_off_cpu_hint),
                        badgeColor = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(Spacing.Md))

            CompositionLocalProvider(LocalElasticButtons provides true) {
                TextButton(
                    text = stringResource(R.string.action_dismiss),
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}

@Composable
private fun DetailMetricCard(
    title: String,
    value: String,
    badgeText: String,
    badgeColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = AStopTheme.colors
    InsetPanel(modifier) {
        Text(
            text = title,
            style = AStopTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = AStopTheme.typography.title.copy(fontFeatureSettings = "tnum"),
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        StatusBadge(text = badgeText, color = badgeColor, size = BadgeSize.Small)
    }
}

/** 双 Y 轴图表：左为功耗柱 (W)，右为累计耗电曲线 (mAh)。 */
@Composable
private fun AppUsageDualChart(series: AppDetailSeries) {
    val colors = AStopTheme.colors
    val measurer = rememberTextMeasurer()
    val consumptionColor = colors.primary
    val axisStyle =
        AStopTheme.typography.label.copy(
            fontSize = 9.sp,
            color = colors.onSurfaceVariant,
            fontFeatureSettings = "tnum",
        )
    val gridColor = colors.outlineVariant

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.Xs),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.height(12.dp),
            ) {
                Box(Modifier.size(4.dp, 6.dp).background(Color(0xFFFCA5A5), MICRO_LEGEND_BAR_SHAPE))
                Box(
                    Modifier.size(4.dp, 12.dp).background(Color(0xFFEF4444), MICRO_LEGEND_BAR_SHAPE)
                )
                Box(Modifier.size(4.dp, 8.dp).background(Color(0xFFA7F3D0), MICRO_LEGEND_BAR_SHAPE))
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.ext_power_detail_realtime),
                style = AStopTheme.typography.label.copy(fontWeight = FontWeight.Medium),
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.width(20.dp))
            Box(Modifier.size(12.dp, 3.dp).background(consumptionColor, Radii.full))
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.ext_power_detail_cumulative),
                style = AStopTheme.typography.label.copy(fontWeight = FontWeight.Medium),
                color = colors.onSurfaceVariant,
            )
        }

        val boxShape = Radii.medium
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .background(colors.surfaceContainerLow.copy(alpha = 0.55f), boxShape)
                    .border(0.8.dp, colors.outlineVariant.copy(alpha = 0.4f), boxShape)
                    .padding(top = 10.dp, bottom = 6.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(172.dp)) {
                val leftPad = 42.dp.toPx()
                val rightPad = 48.dp.toPx()
                val topPad = 4.dp.toPx()
                val bottomPad = 20.dp.toPx()
                val plotW = size.width - leftPad - rightPad
                val plotH = size.height - topPad - bottomPad
                if (plotW <= 0f || plotH <= 0f) return@Canvas

                val timeRange = series.durationMs.coerceAtLeast(1L).toFloat()
                val maxPowerMw = series.powerBars.maxOfOrNull { it.second }?.toFloat() ?: 0f
                val maxMah = series.cumulativeMah.lastOrNull()?.second?.toFloat() ?: 0f

                val powerAxis = calculateNiceYAxis(0f, maxPowerMw, maxTicks = 5)
                val mahAxis = calculateNiceYAxis(0f, maxMah, maxTicks = 5)
                val powerSpan = (powerAxis.max - powerAxis.min).coerceAtLeast(1f)
                val mahSpan = (mahAxis.max - mahAxis.min).coerceAtLeast(0.001f)

                fun xPx(tMs: Long) = leftPad + (tMs.toFloat() / timeRange).coerceIn(0f, 1f) * plotW
                fun yPower(mw: Float) =
                    topPad + plotH - ((mw - powerAxis.min) / powerSpan).coerceIn(0f, 1f) * plotH
                fun yMah(mah: Float) =
                    topPad + plotH - ((mah - mahAxis.min) / mahSpan).coerceIn(0f, 1f) * plotH

                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                for (tick in powerAxis.ticks) {
                    val y = yPower(tick)
                    drawLine(
                        color = gridColor.copy(alpha = 0.4f),
                        start = Offset(leftPad, y),
                        end = Offset(leftPad + plotW, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dash,
                    )
                    if (tick > 0.001f) {
                        val txt = formatThreeSigDigits(tick / 1000f) + "W"
                        val sz = measurer.measure(txt, axisStyle).size
                        drawText(
                            measurer,
                            txt,
                            Offset(
                                (leftPad - 4.dp.toPx() - sz.width).coerceAtLeast(0f),
                                (y - sz.height / 2f).coerceAtLeast(0f),
                            ),
                            axisStyle,
                        )
                    }
                }
                for (tick in mahAxis.ticks) {
                    if (tick > 0.001f) {
                        val y = yPower(powerAxis.min + ((tick - mahAxis.min) / mahSpan) * powerSpan)
                        val txt = formatThreeSigDigits(tick) + "mAh"
                        val sz = measurer.measure(txt, axisStyle).size
                        drawText(
                            measurer,
                            txt,
                            Offset(
                                leftPad + plotW + 4.dp.toPx(),
                                (y - sz.height / 2f).coerceAtLeast(0f),
                            ),
                            axisStyle,
                        )
                    }
                }

                val totalSec = timeRange / 1000f
                val stepSec =
                    when {
                        totalSec <= 30f -> 5L
                        totalSec <= 60f -> 10L
                        totalSec <= 300f -> 60L
                        else -> (ceil(totalSec / 300.0) * 60.0).toLong().coerceAtLeast(60L)
                    }
                val numTicks = (totalSec / stepSec).toInt().coerceAtLeast(1)
                var lastRight = Float.NEGATIVE_INFINITY
                val minGap = 6.dp.toPx()
                for (i in 0..numTicks) {
                    val sec = i * stepSec
                    if (sec > totalSec + 0.5f) break
                    val lbl = formatElapsedShort(sec)
                    val w = measurer.measure(lbl, axisStyle).size.width.toFloat()
                    val x =
                        (leftPad + (sec / totalSec).coerceIn(0f, 1f) * plotW - w / 2f).coerceIn(
                            leftPad,
                            (leftPad + plotW - w).coerceAtLeast(leftPad),
                        )
                    if (x >= lastRight + minGap) {
                        drawText(measurer, lbl, Offset(x, topPad + plotH + 4.dp.toPx()), axisStyle)
                        lastRight = x + w
                    }
                }

                // 功耗柱：低于均值绿，高于均值红
                val bars = series.powerBars
                if (bars.isNotEmpty()) {
                    val avg = bars.map { it.second }.average().toFloat()
                    val maxV = bars.maxOf { it.second }.toFloat()
                    val minV = bars.minOf { it.second }.toFloat()
                    val count = bars.size
                    val barW = ((plotW / count) * 0.82f).coerceAtMost(18.dp.toPx())
                    val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    for (idx in bars.indices) {
                        val v = bars[idx].second
                        val cx = leftPad + (idx + 0.5f) * (plotW / count)
                        val y = yPower(v.toFloat())
                        val diff = v - avg
                        val barColor =
                            if (diff >= 0f) {
                                val r = (diff / (maxV - avg).coerceAtLeast(1f)).coerceIn(0f, 1f)
                                lerp(Color(0xFFFCA5A5), Color(0xFFEF4444), r)
                            } else {
                                val r = (-diff / (avg - minV).coerceAtLeast(1f)).coerceIn(0f, 1f)
                                lerp(Color(0xFFA7F3D0), Color(0xFF10B981), r)
                            }
                        drawRoundRect(
                            color = barColor.copy(alpha = 0.38f),
                            topLeft = Offset(cx - barW / 2f, y),
                            size = Size(barW, (topPad + plotH - y).coerceAtLeast(0f)),
                            cornerRadius = corner,
                        )
                    }
                }

                val cum = series.cumulativeMah
                if (cum.size >= 2) {
                    val path =
                        Path().apply {
                            moveTo(xPx(cum[0].first), yMah(cum[0].second.toFloat()))
                            for (i in 1 until cum.size) {
                                val px0 = xPx(cum[i - 1].first)
                                val py0 = yMah(cum[i - 1].second.toFloat())
                                val px1 = xPx(cum[i].first)
                                val py1 = yMah(cum[i].second.toFloat())
                                val mx = (px0 + px1) / 2f
                                cubicTo(mx, py0, mx, py1, px1, py1)
                            }
                        }
                    drawPath(
                        path = path,
                        color = consumptionColor,
                        style =
                            Stroke(
                                width = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                    )
                }
            }
        }
    }
}

/** 微型柱状图例条（4 dp 宽）保留 1 dp 普通圆角，保证极小尺寸边缘锐利。 */
private val MICRO_LEGEND_BAR_SHAPE = RoundedCornerShape(1.dp)
