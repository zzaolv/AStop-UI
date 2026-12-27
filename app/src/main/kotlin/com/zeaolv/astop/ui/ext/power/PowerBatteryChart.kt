package com.zeaolv.astop.ui.ext.power

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeaolv.astop.R
import com.zeaolv.astop.data.LocalAppInfo
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.sdk.PowerPoint
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// 使用过程电量曲线：按状态分段着色，末端接预测线，叠加 70 / 50 / 30% 历史里程碑预测线；
// 前台应用图标带对齐实际采样跨度（不进入预测区），轻点切换显隐；横向拖动看详情，不抢占父列表纵向滚动。

private val CHART_HEIGHT = 216.dp
private val INSET_START = 32.dp
private val INSET_END = 10.dp
private val INSET_TOP = 10.dp
private val INSET_BOTTOM = 22.dp

// 图标区高 48dp、车道间隔 3dp，3 层车道紧凑排布；单图标约 13dp，清晰且列间无过大留白
private val LANE_HEIGHT = 48.dp
private val LANE_SPACING = 3.dp
private val LANE_ICON_MAX = 16.dp
private val CONTAINER_SHAPE = Radii.medium

/** 里程碑预测线颜色：蓝 / 紫 / 青，深浅色各一套。 */
internal fun milestoneColor(level: Int, dark: Boolean): Color =
    when (level) {
        70 -> if (dark) Color(0xFF64B5F6) else Color(0xFF1976D2)
        50 -> if (dark) Color(0xFFCE93D8) else Color(0xFF7B1FA2)
        else -> if (dark) Color(0xFF4DD0E1) else Color(0xFF00838F)
    }

private val TIP_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

/** 在按时间排序的 [times] 中找离 [target] 最近的下标；空列表返回 -1。 */
internal fun nearestIndex(times: LongArray, target: Long): Int {
    if (times.isEmpty()) return -1
    var lo = 0
    var hi = times.size - 1
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (times[mid] < target) lo = mid + 1 else hi = mid
    }
    if (lo > 0 && abs(times[lo - 1] - target) <= abs(times[lo] - target)) return lo - 1
    return lo
}

/**
 * 电量曲线。
 *
 * @param points 曲线点（任意顺序，内部按时间排序）。
 * @param estRemaining 预计剩余续航；null 或充电中不画预测线。
 * @param estTotal 预计总续航（阶梯目标预测时长；为空时由 [estRemaining] 折算）。
 */
@Composable
internal fun BatteryChart(
    points: List<PowerPoint>,
    estRemaining: Duration?,
    modifier: Modifier = Modifier,
    estTotal: Duration? = null,
    showAppIcons: Boolean = true,
    onToggleIcons: () -> Unit = {},
) {
    val colors = AStopTheme.colors
    val samples = remember(points) { points.filter { it.level >= 0 }.sortedBy { it.time } }
    val segments = remember(samples) { levelSegments(samples) }
    val times = remember(samples) { LongArray(samples.size) { samples[it].time.toEpochMilli() } }

    val x0 = times.firstOrNull() ?: 0L
    val actualEnd = times.lastOrNull() ?: 0L
    val lastSample = samples.lastOrNull()

    val estRemMs = estRemaining?.toMillis() ?: 0L
    val estTotalMs =
        estTotal?.toMillis()?.takeIf { it > 0L }
            ?: if (estRemMs > 0L && lastSample != null && lastSample.level > 0) {
                (estRemMs * 100.0 / lastSample.level).toLong()
            } else {
                0L
            }

    val predictionSpec =
        remember(samples, estRemMs, estTotalMs) {
            if (lastSample == null || lastSample.charging || samples.size < 2 || estRemMs <= 0L) {
                null
            } else {
                val targetLevel = steppedTargetBatteryLevel(lastSample.level)
                val dropNeeded = (lastSample.level - targetLevel).coerceAtLeast(0f)
                val predMs =
                    if (estTotalMs > 0L) {
                        (dropNeeded / 100.0 * estTotalMs).toLong().coerceAtLeast(0L)
                    } else {
                        (estRemMs * (dropNeeded / lastSample.level.coerceAtLeast(1)))
                            .toLong()
                            .coerceAtLeast(0L)
                    }
                if (predMs <= 0L) null
                else {
                    val endTime = actualEnd + predMs
                    val expectedEndLevel =
                        (lastSample.level * (1f - predMs.toFloat() / estRemMs.toFloat())).coerceIn(
                            0f,
                            lastSample.level.toFloat(),
                        )
                    PredictionSpec(
                        endTimeMs = endTime,
                        endLevel = expectedEndLevel,
                        durationMs = predMs,
                    )
                }
            }
        }

    val historicalMilestones =
        remember(samples) {
            if (lastSample?.charging == true) emptyList() else historicalMilestoneLines(samples)
        }

    val x1 =
        remember(actualEnd, predictionSpec, historicalMilestones) {
            var end = max(actualEnd, predictionSpec?.endTimeMs ?: actualEnd)
            // 防止超长里程碑压缩主曲线：坐标轴最多扩展到预测终点（或数据跨度的 1.6 倍）
            val maxAllowed =
                max(
                    end,
                    x0 + ((actualEnd - x0).coerceAtLeast(60_000L) * 1.6).toLong(),
                )
            for (m in historicalMilestones) {
                end = max(end, min(m.end.timeMs, maxAllowed))
            }
            end.coerceAtLeast(x0 + 1L)
        }

    val hasApps =
        remember(samples) { samples.size >= 2 && samples.any { it.foregroundApp() != null } }
    val info = LocalAppInfo.current
    var appLabels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(samples, hasApps) {
        if (hasApps) {
            val packages = samples.mapNotNull { it.foregroundPackage }.distinct()
            appLabels = packages.associateWith { info.cachedLabel(it) ?: info.label(it) }
        }
    }
    val measurer = rememberTextMeasurer()
    val zone = remember { ZoneId.systemDefault() }
    val baseLabelStyle = AStopTheme.typography.label
    val axisStyle =
        remember(baseLabelStyle, colors.onSurfaceVariant) {
            baseLabelStyle.copy(
                fontSize = 10.sp,
                color = colors.onSurfaceVariant,
                fontFeatureSettings = "tnum",
            )
        }
    val tipStyle =
        remember(baseLabelStyle, colors.onSurface) {
            baseLabelStyle.copy(
                fontSize = 11.sp,
                color = colors.onSurface,
                fontFeatureSettings = "tnum",
            )
        }
    val labelLevel = stringResource(R.string.ext_power_tip_level)
    val labelPower = stringResource(R.string.ext_power_tip_power)
    val labelTime = stringResource(R.string.ext_power_tip_time)
    val labelCharging = stringResource(R.string.ext_power_tip_charging)
    val labelApp = stringResource(R.string.ext_power_tip_app)
    val description = stringResource(R.string.ext_power_chart_description, samples.size)
    var touchX by remember { mutableStateOf<Float?>(null) }

    val onSurface = colors.onSurface
    val gridColor = colors.outlineVariant
    val screenOn = colors.primary
    val screenOff = colors.onSurfaceVariant
    val charging = colors.success
    val gap = colors.danger
    val forecastColor = colors.warning
    val tipBackground = colors.surfaceContainerHigh
    val isDark = colors.isDark
    val density = LocalDensity.current
    val touchSlopPx = with(density) { 10.dp.toPx() }
    val laneHeightDp = (LANE_HEIGHT - LANE_SPACING) / ICON_MAX_LAYERS
    val iconDp = minOf(laneHeightDp, LANE_ICON_MAX) * 0.9f
    val iconPx = with(density) { iconDp.roundToPx() }.coerceAtLeast(1)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT)
            .clip(CONTAINER_SHAPE)
            .background(colors.surfaceContainerLow.copy(alpha = 0.55f), CONTAINER_SHAPE)
            .border(0.8.dp, colors.outlineVariant.copy(alpha = 0.4f), CONTAINER_SHAPE)
            .clipToBounds()
            .semantics { contentDescription = description }
    ) {
        val plotWidth = (maxWidth - INSET_START - INSET_END).coerceAtLeast(1.dp)
        val totalSpan = (x1 - x0).coerceAtLeast(1L).toDouble()
        val actualSpan = (actualEnd - x0).coerceAtLeast(1L).toDouble()
        val actualFraction = (actualSpan / totalSpan).toFloat().coerceIn(0.05f, 1f)
        val actualPlotWidth = plotWidth * actualFraction

        // 前台应用图标带：限制在实际采样区宽度内；位图优先读同步缓存，缺失项批量加载
        val cells =
            remember(samples, x0, actualEnd, actualPlotWidth, hasApps, showAppIcons) {
                if (hasApps && showAppIcons) {
                    iconLaneCells(
                        samples,
                        x0,
                        actualEnd,
                        iconSegmentCount(actualPlotWidth.value),
                    )
                } else {
                    emptyList()
                }
            }
        val uniqueApps = remember(cells) { cells.flatten().distinct() }
        var loadedIcons by
            remember(iconPx) { mutableStateOf<Map<ForegroundApp, ImageBitmap>>(emptyMap()) }
        val icons =
            remember(uniqueApps, iconPx, loadedIcons) {
                buildMap(uniqueApps.size) {
                    for (app in uniqueApps) {
                        val cached =
                            loadedIcons[app]
                                ?: info.cachedIconExact(app.packageName, app.userId, iconPx)
                        if (cached != null) put(app, cached)
                    }
                }
            }
        LaunchedEffect(uniqueApps, iconPx) {
            val missing = uniqueApps.filter { it !in icons }
            if (missing.isEmpty()) return@LaunchedEffect
            val next = loadedIcons.toMutableMap()
            var changed = false
            for (app in missing) {
                val bitmap = info.icon(app.packageName, app.userId, iconPx) ?: continue
                next[app] = bitmap
                changed = true
            }
            if (changed) loadedIcons = next.toMap()
        }

        // 静态曲线与图标层：在 drawWithCache 中缓存路径与笔刷，避免横向拖拽查看浮窗时重算曲线
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                val left = INSET_START.toPx()
                val right = size.width - INSET_END.toPx()
                val top = INSET_TOP.toPx()
                val bottom = size.height - INSET_BOTTOM.toPx()
                val plotW = right - left
                val plotH = bottom - top
                if (samples.size < 2 || plotW <= 0f || plotH <= 0f) {
                    return@drawWithCache onDrawBehind {}
                }
                val spanX = (x1 - x0).coerceAtLeast(1L).toDouble()
                fun px(t: Long) = left + ((t - x0) / spanX * plotW).toFloat()
                fun py(level: Double) =
                    bottom - (level.coerceIn(0.0, 100.0) / 100.0 * plotH).toFloat()

                val strokeWidthPx = 2.dp.toPx()
                val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
                val gridDash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                val solidStroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                val dashedStroke =
                    Stroke(width = strokeWidthPx, cap = StrokeCap.Round, pathEffect = dash)
                val milestoneDash =
                    if (historicalMilestones.isNotEmpty()) {
                        PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
                    } else {
                        null
                    }
                val milestoneStrokeWidth = 1.5.dp.toPx()

                val fullOffsets = samples.map {
                    Offset(px(it.time.toEpochMilli()), py(it.level.toDouble()))
                }
                val gradPath =
                    Path().apply {
                        smooth(fullOffsets)
                        lineTo(fullOffsets.last().x, bottom)
                        lineTo(fullOffsets.first().x, bottom)
                        close()
                    }
                val gradBrush =
                    Brush.verticalGradient(
                        listOf(screenOn.copy(alpha = 0.2f), Color.Transparent),
                        startY = top,
                        endY = bottom,
                    )

                val segmentDraws = segments.mapNotNull { seg ->
                    if (seg.points.size < 2) return@mapNotNull null
                    val offsets = seg.points.map { Offset(px(it.timeMs), py(it.level)) }
                    val path = Path().apply { smooth(offsets) }
                    val color =
                        when (seg.kind) {
                            LevelSegmentKind.SCREEN_ON -> screenOn
                            LevelSegmentKind.SCREEN_OFF -> screenOff
                            LevelSegmentKind.CHARGING -> charging
                            LevelSegmentKind.GAP -> gap
                        }
                    val dashed =
                        seg.kind == LevelSegmentKind.SCREEN_OFF || seg.kind == LevelSegmentKind.GAP
                    CachedSegmentDraw(path, color, if (dashed) dashedStroke else solidStroke)
                }

                val milestoneDraws = historicalMilestones.map { m ->
                    val startOffset = Offset(px(m.start.timeMs), py(m.start.level))
                    val endX: Float
                    val endY: Float
                    if (m.end.timeMs <= x1) {
                        endX = px(m.end.timeMs)
                        endY = py(m.end.level)
                    } else {
                        val ratio =
                            (x1 - m.start.timeMs).toDouble() /
                                (m.end.timeMs - m.start.timeMs).coerceAtLeast(1L).toDouble()
                        val cutLevel = m.start.level + (m.end.level - m.start.level) * ratio
                        endX = right
                        endY = py(cutLevel)
                    }
                    CachedMilestoneDraw(
                        color = milestoneColor(m.tier, isDark).copy(alpha = 0.65f),
                        start = startOffset,
                        end = Offset(endX, endY),
                    )
                }

                val forecastPath =
                    if (predictionSpec != null && lastSample != null) {
                        val startX = px(actualEnd)
                        val startY = py(lastSample.level.toDouble())
                        val endX = px(predictionSpec.endTimeMs)
                        val endY = py(predictionSpec.endLevel.toDouble())

                        val recentCount = (samples.size * 0.2f).toInt().coerceAtLeast(2)
                        val recent = samples.takeLast(recentCount)
                        val recentDt =
                            (recent.last().time.toEpochMilli() - recent.first().time.toEpochMilli())
                                .toFloat()
                        val recentDl = (recent.last().level - recent.first().level).toFloat()
                        val instantSlope =
                            if (recentDt > 0f) recentDl / recentDt
                            else
                                (predictionSpec.endLevel - lastSample.level) /
                                    predictionSpec.durationMs
                        val fullDt = (actualEnd - x0).toFloat()
                        val fullDl = (lastSample.level - samples.first().level).toFloat()
                        val globalSlope = if (fullDt > 0f) fullDl / fullDt else instantSlope
                        val weightedSlope =
                            (instantSlope * 0.4f + globalSlope * 0.6f).coerceAtMost(0f)

                        val predDur = (predictionSpec.endTimeMs - actualEnd).toFloat()
                        val totalDrop =
                            (lastSample.level - predictionSpec.endLevel).coerceAtLeast(1f)
                        val cp1Dur = predDur * 0.3f
                        val cp1Level =
                            (lastSample.level + weightedSlope * cp1Dur).coerceIn(
                                lastSample.level - totalDrop * 0.4f,
                                lastSample.level.toFloat(),
                            )
                        val cp2Dur = predDur * 0.7f
                        val cp2Level =
                            (lastSample.level + weightedSlope * cp2Dur * 0.8f).coerceIn(
                                predictionSpec.endLevel,
                                lastSample.level.toFloat(),
                            )

                        Path().apply {
                            moveTo(startX, startY)
                            cubicTo(
                                px(actualEnd + cp1Dur.toLong()),
                                py(cp1Level.toDouble()),
                                px(actualEnd + cp2Dur.toLong()),
                                py(cp2Level.toDouble()),
                                endX,
                                endY,
                            )
                        }
                    } else {
                        null
                    }

                val segWidth = if (cells.isNotEmpty()) actualPlotWidth.toPx() / cells.size else 0f
                val laneH = (LANE_HEIGHT - LANE_SPACING).toPx() / ICON_MAX_LAYERS
                val laneBottom = size.height - (INSET_BOTTOM + 2.dp).toPx()

                onDrawBehind {
                    drawGrid(measurer, axisStyle, gridColor, gridDash, left, right, ::py)
                    drawMultiTickXAxis(measurer, axisStyle, left, plotW, bottom, x0, x1)
                    drawPath(gradPath, gradBrush)
                    for (seg in segmentDraws) {
                        drawPath(seg.path, seg.color, style = seg.stroke)
                    }
                    if (milestoneDash != null) {
                        for (m in milestoneDraws) {
                            drawLine(
                                color = m.color,
                                start = m.start,
                                end = m.end,
                                strokeWidth = milestoneStrokeWidth,
                                cap = StrokeCap.Round,
                                pathEffect = milestoneDash,
                            )
                        }
                    }
                    if (forecastPath != null) {
                        drawPath(path = forecastPath, color = forecastColor, style = dashedStroke)
                    }
                    if (cells.isNotEmpty()) {
                        cells.forEachIndexed { i, apps ->
                            val drawableApps = apps.mapNotNull { app ->
                                icons[app]?.let { app to it }
                            }
                            drawableApps.forEachIndexed { layer, (_, bitmap) ->
                                val x = left + segWidth * i + (segWidth - iconPx) / 2f
                                val y = laneBottom - laneH * (layer + 1) + (laneH - iconPx) / 2f
                                drawImage(
                                    bitmap,
                                    dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
                                    dstSize = IntSize(iconPx, iconPx),
                                    filterQuality = FilterQuality.High,
                                )
                            }
                        }
                    }
                }
            }
        )

        // 交互层：仅响应手势并绘制拖拽准星与浮窗，不触发底层静态曲线重绘
        Spacer(
            Modifier.fillMaxSize()
                .pointerInput(samples, onToggleIcons) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        var draggingHorizontally = false
                        var cancelledByVertical = false
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            val dx = change.position.x - startPos.x
                            val dy = change.position.y - startPos.y
                            if (!draggingHorizontally && !cancelledByVertical) {
                                if (abs(dx) > touchSlopPx && abs(dx) >= abs(dy)) {
                                    draggingHorizontally = true
                                } else if (abs(dy) > touchSlopPx && abs(dy) > abs(dx)) {
                                    cancelledByVertical = true
                                }
                            }
                            if (draggingHorizontally) {
                                change.consume()
                                touchX = change.position.x
                            }
                        } while (event.changes.any { it.pressed })

                        if (!draggingHorizontally && !cancelledByVertical) {
                            onToggleIcons()
                        }
                        touchX = null
                    }
                }
                .drawWithCache {
                    val left = INSET_START.toPx()
                    val right = size.width - INSET_END.toPx()
                    val top = INSET_TOP.toPx()
                    val bottom = size.height - INSET_BOTTOM.toPx()
                    val plotW = right - left
                    val plotH = bottom - top
                    val spanX = (x1 - x0).coerceAtLeast(1L).toDouble()
                    val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
                    val lineStroke = 1.5.dp.toPx()
                    val outerDotR = 5.dp.toPx()
                    val innerDotR = 2.5.dp.toPx()
                    val lineColor = onSurface.copy(alpha = 0.4f)
                    onDrawBehind {
                        val tx = touchX ?: return@onDrawBehind
                        if (samples.size < 2 || plotW <= 0f || plotH <= 0f) return@onDrawBehind
                        val t = x0 + ((tx.coerceIn(left, right) - left) / plotW * spanX).toLong()
                        val i = nearestIndex(times, t)
                        if (i >= 0) {
                            val s = samples[i]
                            val cx = left + ((times[i] - x0) / spanX * plotW).toFloat()
                            val cy =
                                bottom -
                                    (s.level.toDouble().coerceIn(0.0, 100.0) / 100.0 * plotH)
                                        .toFloat()
                            drawLine(
                                lineColor,
                                Offset(cx, top),
                                Offset(cx, bottom),
                                lineStroke,
                                pathEffect = dash,
                            )
                            drawCircle(screenOn, outerDotR, Offset(cx, cy))
                            drawCircle(Color.White, innerDotR, Offset(cx, cy))
                            val lines = buildList {
                                add("$labelTime ${TIP_TIME.format(s.time.atZone(zone))}")
                                val lv = "$labelLevel ${s.level}%"
                                add(if (s.charging) "$lv · $labelCharging" else lv)
                                if (!s.charging) add("$labelPower ${formatMw(s.powerMw)}")
                                s.foregroundPackage?.let { pkg ->
                                    add(
                                        "$labelApp ${appLabels[pkg] ?: info.cachedLabel(pkg) ?: pkg}"
                                    )
                                }
                            }
                            drawTip(
                                measurer,
                                tipStyle,
                                lines,
                                cx,
                                cy,
                                left,
                                right,
                                top,
                                tipBackground,
                            )
                        }
                    }
                }
        )
    }
}

private class CachedSegmentDraw(val path: Path, val color: Color, val stroke: Stroke)

private class CachedMilestoneDraw(val color: Color, val start: Offset, val end: Offset)

private data class PredictionSpec(
    val endTimeMs: Long,
    val endLevel: Float,
    val durationMs: Long,
)

/** 横向参考线与左侧刻度。 */
private fun DrawScope.drawGrid(
    measurer: TextMeasurer,
    style: TextStyle,
    color: Color,
    dash: PathEffect,
    left: Float,
    right: Float,
    py: (Double) -> Float,
) {
    val lineColor = color.copy(alpha = 0.45f)
    val strokePx = 1.dp.toPx()
    val labelGap = 6.dp.toPx()
    for (v in 0..100 step 20) {
        val y = py(v.toDouble())
        drawLine(lineColor, Offset(left, y), Offset(right, y), strokePx, pathEffect = dash)
        if (v > 0) {
            val label = v.toString()
            val size = measurer.measure(label, style).size
            val at = Offset(left - labelGap - size.width, (y - size.height / 2f).coerceAtLeast(0f))
            drawText(measurer, label, at, style)
        }
    }
}

/** 经过时长 X 轴，步长自适应。 */
private fun DrawScope.drawMultiTickXAxis(
    measurer: TextMeasurer,
    style: TextStyle,
    left: Float,
    plotW: Float,
    bottom: Float,
    minTimeMs: Long,
    maxTimeMs: Long,
) {
    val totalSec = (maxTimeMs - minTimeMs) / 1000L
    if (totalSec <= 1L) return
    val stepSec =
        when {
            totalSec <= 60L * 5 -> 60L
            totalSec <= 60L * 20 -> 60L * 5
            totalSec <= 3600L -> 60L * 10
            totalSec <= 3600L * 3 -> 60L * 30
            totalSec <= 3600L * 8 -> 3600L
            totalSec <= 3600L * 24 -> 3600L * 4
            totalSec <= 3600L * 48 -> 3600L * 8
            totalSec <= 3600L * 96 -> 3600L * 16
            else -> 3600L * 24
        }
    val numLabels = (totalSec / stepSec).toInt()
    if (numLabels <= 0) return
    val labelY = bottom + 4.dp.toPx()
    var lastRightPx = Float.NEGATIVE_INFINITY
    val minGapPx = 6.dp.toPx()
    for (i in 0..numLabels) {
        val elapsed = i * stepSec
        if (elapsed > totalSec) break
        val frac = elapsed.toFloat() / totalSec.toFloat()
        val label = formatElapsedShort(elapsed)
        val w = measurer.measure(label, style).size.width.toFloat()
        val x =
            (left + frac * plotW - w / 2f).coerceIn(
                left,
                (left + plotW - w).coerceAtLeast(left),
            )
        if (x >= lastRightPx + minGapPx) {
            drawText(measurer, label, Offset(x, labelY), style)
            lastRightPx = x + w
        }
    }
}

/** 浮窗：触点上方居中，限制在绘图区内。 */
private fun DrawScope.drawTip(
    measurer: TextMeasurer,
    style: TextStyle,
    lines: List<String>,
    cx: Float,
    cy: Float,
    left: Float,
    right: Float,
    top: Float,
    background: Color,
) {
    val layouts = lines.map { measurer.measure(it, style).size }
    val pad = 8.dp.toPx()
    val lineH = layouts.maxOf { it.height }.toFloat()
    val w = layouts.maxOf { it.width } + pad * 2
    val h = lineH * lines.size + pad * 2
    val x = (cx - w / 2f).coerceIn(left, (right - w).coerceAtLeast(left))
    val y = (cy - 16.dp.toPx() - h).coerceAtLeast(top)
    drawRoundRect(
        background.copy(alpha = 0.95f),
        Offset(x, y),
        Size(w, h),
        CornerRadius(8.dp.toPx()),
    )
    lines.forEachIndexed { i, line ->
        drawText(measurer, line, Offset(x + pad, y + pad + lineH * i), style)
    }
}

/** 相邻点之间用水平中点作控制点的三次曲线连接。 */
private fun Path.smooth(points: List<Offset>) {
    if (points.isEmpty()) return
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        val mx = (a.x + b.x) / 2f
        cubicTo(mx, a.y, mx, b.y, b.x, b.y)
    }
}
