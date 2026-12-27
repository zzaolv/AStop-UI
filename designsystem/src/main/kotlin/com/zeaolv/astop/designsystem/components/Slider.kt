package com.zeaolv.astop.designsystem.components

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.zeaolv.astop.designsystem.glass.GlassCapabilities
import com.zeaolv.astop.designsystem.glass.LocalLayerBackdrop
import com.zeaolv.astop.designsystem.glass.interactive.DampedDragAnimation
import com.zeaolv.astop.designsystem.glass.interactive.inspectDragGestures
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.Radii
import kotlin.math.abs
import kotlin.math.roundToInt

private const val DISABLED_ALPHA = 0.45f

private val ThumbShadow = Shadow(radius = 4.dp, color = Color.Black.copy(alpha = 0.05f))

/** 吸附到刻度（`steps` 为中间刻度数，共 `steps + 1` 段）；`steps <= 0` 时原样返回。 */
private fun snapToSteps(raw: Float, range: ClosedFloatingPointRange<Float>, steps: Int): Float {
    val span = range.endInclusive - range.start
    if (steps <= 0 || span <= 0f) return raw.coerceIn(range.start, range.endInclusive)
    val stepSize = span / (steps + 1)
    val snapped = range.start + ((raw - range.start) / stepSize).roundToInt() * stepSize
    return snapped.coerceIn(range.start, range.endInclusive)
}

/**
 * 滑块。液态玻璃风格且有页面取样层时为轨道 + 玻璃拇指（按下变大并出现透镜 / 高光，可点按跳转、拖动）， 改编自 Kyant0/AndroidLiquidGlass
 * catalog（Apache-2.0）的 `LiquidSlider`；其他风格 / 无取样源为自绘。 [steps] 大于 0 时值吸附到刻度；读屏可通过 `setProgress` 调节。
 *
 * @param onValueChangeFinished 手指抬起（或读屏调节完成）时回调。
 */
@Composable
fun AStopSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val backdrop = LocalLayerBackdrop.current
    val style = AStopTheme.cardStyle
    val liquid =
        remember(style, backdrop != null) {
            GlassCapabilities.plan(style, Build.VERSION.SDK_INT, backdrop != null).style ==
                CardStyle.LiquidGlass
        }
    // 读屏：进度条语义 + setProgress，步进由系统按 steps 处理
    val semanticsModifier = Modifier.semantics {
        progressBarRangeInfo =
            ProgressBarRangeInfo(
                current = value.coerceIn(valueRange.start, valueRange.endInclusive),
                range = valueRange,
                steps = steps.coerceAtLeast(0),
            )
        if (!enabled) {
            disabled()
        } else {
            setProgress { target ->
                onValueChange(snapToSteps(target, valueRange, steps))
                onValueChangeFinished?.invoke()
                true
            }
        }
    }
    val combined = modifier.then(semanticsModifier)
    if (liquid && backdrop != null) {
        LiquidSlider(
            value,
            onValueChange,
            combined,
            valueRange,
            steps,
            enabled,
            onValueChangeFinished,
            backdrop,
        )
    } else {
        PlainSlider(
            value,
            onValueChange,
            combined,
            valueRange,
            steps,
            enabled,
            onValueChangeFinished,
        )
    }
}

/** 液态玻璃滑块：高 40 dp，轨道 6 dp，静止拇指 40×24。 */
@Composable
private fun LiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean,
    onValueChangeFinished: (() -> Unit)?,
    backdrop: Backdrop,
) {
    val accentColor = AStopTheme.colors.primary
    val trackColor = controlTrackOffColor()
    val reduced = AStopTheme.motion.reduced
    val haptic = LocalHapticFeedback.current
    val lensOk = remember { GlassCapabilities.lensSupported(Build.VERSION.SDK_INT) }
    val span = valueRange.endInclusive - valueRange.start
    val threshold = if (span > 0f) span / 1000f else 0.001f
    val trackBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier.fillMaxWidth().height(40.dp).graphicsLayer {
            alpha = if (enabled) 1f else DISABLED_ALPHA
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackWidth = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        val currentValue by rememberUpdatedState(value)
        val currentOnValueChange by rememberUpdatedState(onValueChange)
        val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
        var currentDragValue by remember(valueRange) { mutableStateOf(value) }
        var isDragging by remember { mutableStateOf(false) }

        val dampedDragAnimation =
            remember(animationScope, enabled, valueRange, reduced) {
                DampedDragAnimation(
                    animationScope = animationScope,
                    initialValue = value.coerceIn(valueRange.start, valueRange.endInclusive),
                    valueRange = valueRange,
                    visibilityThreshold = threshold,
                    initialScale = 1f,
                    pressedScale = if (enabled && !reduced) 1.5f else 1f,
                    onDragStarted = {},
                    onDragStopped = {},
                    onDrag = { _, _ -> },
                )
            }

        // 非拖动中的外部值变化直接同步拇指
        LaunchedEffect(value, isDragging, dampedDragAnimation) {
            if (!isDragging) {
                currentDragValue = value
                if (dampedDragAnimation.targetValue != value) dampedDragAnimation.snapTo(value)
            }
        }

        fun progressOf(): Float =
            if (span <= 0f) 0f else dampedDragAnimation.progress.fastCoerceIn(0f, 1f)

        // 统一手势层覆盖整个 40 dp：点按跳转与拖动用同一套手势，无竞态
        Box(
            Modifier.layerBackdrop(trackBackdrop).fillMaxWidth().height(40.dp).pointerInput(
                animationScope,
                enabled,
                valueRange,
                steps,
                trackWidth,
                isLtr,
            ) {
                if (!enabled || span <= 0f) return@pointerInput
                var hasMoved = false
                var touchValue = currentValue
                var lastEmitted = Float.NaN
                inspectDragGestures(
                    onDragStart = { down ->
                        isDragging = true
                        hasMoved = false
                        val f = (down.position.x / trackWidth).coerceIn(0f, 1f)
                        touchValue =
                            snapToSteps(
                                if (isLtr) valueRange.start + f * span
                                else valueRange.endInclusive - f * span,
                                valueRange,
                                steps,
                            )
                        // 按在拇指附近保持当前值平滑拖动，较远处记为点按目标
                        val thumbX = trackWidth * progressOf()
                        currentDragValue =
                            if (abs(down.position.x - thumbX) < 48.dp.toPx()) currentValue
                            else touchValue
                        lastEmitted = Float.NaN
                        dampedDragAnimation.press()
                    },
                    onDragEnd = {
                        isDragging = false
                        dampedDragAnimation.release()
                        if (!hasMoved) {
                            currentDragValue = touchValue
                            if (reduced) dampedDragAnimation.snapTo(touchValue)
                            else dampedDragAnimation.animateToValue(touchValue)
                            currentOnValueChange(touchValue)
                        } else {
                            currentOnValueChange(snapToSteps(currentDragValue, valueRange, steps))
                        }
                        currentOnFinished?.invoke()
                    },
                    onDragCancel = {
                        isDragging = false
                        dampedDragAnimation.release()
                    },
                ) { _, dragAmount ->
                    if (dragAmount.x != 0f) {
                        hasMoved = true
                        val delta = span * (dragAmount.x / trackWidth)
                        currentDragValue =
                            (if (isLtr) currentDragValue + delta else currentDragValue - delta)
                                .coerceIn(valueRange.start, valueRange.endInclusive)
                        val shown = snapToSteps(currentDragValue, valueRange, steps)
                        if (shown != lastEmitted) {
                            if (steps > 0 && !lastEmitted.isNaN()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            lastEmitted = shown
                            currentOnValueChange(shown)
                        }
                        dampedDragAnimation.updateValue(shown)
                    }
                }
            },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.clip(Radii.full).background(trackColor).height(6.dp).fillMaxWidth())

            Box(
                Modifier.clip(Radii.full).background(accentColor).height(6.dp).layout {
                    measurable,
                    constraintsInner ->
                    val placeable = measurable.measure(constraintsInner)
                    val width = (constraintsInner.maxWidth * progressOf()).fastRoundToInt()
                    layout(width, placeable.height) { placeable.place(0, 0) }
                }
            )
        }

        Box(
            Modifier.graphicsLayer {
                    val progressCoerced = progressOf()
                    translationX =
                        (-size.width / 2f + trackWidth * progressCoerced).fastCoerceIn(
                            -size.width / 4f,
                            trackWidth - size.width * 3f / 4f,
                        ) * if (isLtr) 1f else -1f
                }
                .drawBackdrop(
                    backdrop =
                        rememberCombinedBackdrop(
                            backdrop,
                            rememberBackdrop(trackBackdrop) { drawBackdrop ->
                                val progress = dampedDragAnimation.pressProgress
                                val scaleX = lerp(2f / 3f, 1f, progress)
                                val scaleY = lerp(0f, 1f, progress)
                                scale(scaleX, scaleY) { drawBackdrop() }
                            },
                        ),
                    shape = { Radii.full },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        if (progress > 0.001f) {
                            val blurRadius = 8.dp.toPx() * (1f - progress)
                            if (blurRadius > 0.1f) blur(blurRadius)
                            if (lensOk) {
                                lens(
                                    10.dp.toPx() * progress,
                                    14.dp.toPx() * progress,
                                    chromaticAberration = true,
                                )
                            }
                        }
                    },
                    highlight = {
                        val progress = dampedDragAnimation.pressProgress
                        if (progress > 0.001f) {
                            Highlight.Ambient.copy(
                                width = Highlight.Ambient.width / 1.5f,
                                blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                                alpha = progress,
                            )
                        } else {
                            null
                        }
                    },
                    shadow = { ThumbShadow },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        if (progress > 0.001f) {
                            InnerShadow(radius = 4.dp * progress, alpha = progress)
                        } else {
                            null
                        }
                    },
                    layerBlock = {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 10f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    // 静止时拇指被不透明白色盖住，不按压就不取样
                    onDrawBackdrop = { draw ->
                        if (dampedDragAnimation.pressProgress > 0.001f) draw()
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(Color.White.copy(alpha = 1f - progress))
                    },
                )
                .size(40.dp, 24.dp)
        )
    }
}

/** 自绘滑块：6 dp 胶囊轨道，24 dp 白色圆拇指，按下轻微放大。 */
@Composable
private fun PlainSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean,
    onValueChangeFinished: (() -> Unit)?,
) {
    val colors = AStopTheme.colors
    val reduced = AStopTheme.motion.reduced
    val haptic = LocalHapticFeedback.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val trackColor = controlTrackOffColor()
    val primary = colors.primary
    val span = valueRange.endInclusive - valueRange.start
    val progress = if (span <= 0f) 0f else ((value - valueRange.start) / span).coerceIn(0f, 1f)
    var pressed by remember { mutableStateOf(false) }
    val thumbScale =
        animateFloatAsState(
            targetValue = if (pressed && !reduced) 1.15f else 1f,
            animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
            label = "sliderThumbScale",
        )
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .graphicsLayer { alpha = if (enabled) 1f else DISABLED_ALPHA }
            .pointerInput(enabled, valueRange, steps, isLtr) {
                if (!enabled || span <= 0f) return@pointerInput
                val thumbRadius = 12.dp.toPx()
                var lastEmitted = Float.NaN
                fun valueAt(x: Float): Float {
                    val usable = (size.width - 2f * thumbRadius).coerceAtLeast(1f)
                    var f = ((x - thumbRadius) / usable).coerceIn(0f, 1f)
                    if (!isLtr) f = 1f - f
                    return snapToSteps(valueRange.start + f * span, valueRange, steps)
                }
                fun emit(v: Float) {
                    if (v == lastEmitted) return
                    if (steps > 0 && !lastEmitted.isNaN()) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    lastEmitted = v
                    currentOnValueChange(v)
                }
                inspectDragGestures(
                    onDragStart = { down ->
                        pressed = true
                        lastEmitted = Float.NaN
                        emit(valueAt(down.position.x))
                    },
                    onDragEnd = {
                        pressed = false
                        currentOnFinished?.invoke()
                    },
                    onDragCancel = { pressed = false },
                ) { change, _ ->
                    emit(valueAt(change.position.x))
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val widthPx = constraints.maxWidth.toFloat()

        Box(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(6.dp).drawBehind {
                val corner = CornerRadius(size.height / 2f)
                drawRoundRect(trackColor, cornerRadius = corner)
                val filled = size.width * progress
                if (filled > 0f) {
                    drawRoundRect(
                        color = primary,
                        topLeft = Offset(if (isLtr) 0f else size.width - filled, 0f),
                        size = Size(filled, size.height),
                        cornerRadius = corner,
                    )
                }
            }
        )

        Box(
            Modifier.size(24.dp)
                .graphicsLayer {
                    val usable = (widthPx - 24.dp.toPx()).coerceAtLeast(0f)
                    translationX = (if (isLtr) progress else 1f - progress) * usable
                    scaleX = thumbScale.value
                    scaleY = thumbScale.value
                    shadowElevation = 3.dp.toPx()
                    shape = CircleShape
                    clip = false
                }
                .background(Color.White, CircleShape)
        )
    }
}
