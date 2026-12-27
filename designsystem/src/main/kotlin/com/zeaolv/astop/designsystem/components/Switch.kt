package com.zeaolv.astop.designsystem.components

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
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
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.Radii
import kotlinx.coroutines.flow.collectLatest

private const val DISABLED_ALPHA = 0.45f

/** 液态玻璃拇指的静态外阴影，按压时由高光 / 内阴影接管质感。 */
private val ThumbShadow = Shadow(radius = 4.dp, color = Color.Black.copy(alpha = 0.05f))

/**
 * 开关。液态玻璃风格且有页面取样层时为轨道 + 玻璃拇指（按下变大并出现透镜 / 高光，可拖动）， 静止时拇指是不取样的白色胶囊，列表里大量出现也很轻；改编自
 * Kyant0/AndroidLiquidGlass catalog （Apache-2.0）的 `LiquidToggle`。其他风格 / 无取样源为自绘胶囊开关。
 *
 * @param onCheckedChange 为 `null` 时控件不可点、不带语义，由外层行的 `toggleable` 处理（如 `SwitchRow`）， 只随 [checked]
 *   播放动画。
 */
@Composable
fun AStopSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val backdrop = LocalLayerBackdrop.current
    val style = AStopTheme.cardStyle
    val liquid =
        remember(style, backdrop != null) {
            GlassCapabilities.plan(style, Build.VERSION.SDK_INT, backdrop != null).style ==
                CardStyle.LiquidGlass
        }
    if (liquid && backdrop != null) {
        LiquidSwitch(checked, onCheckedChange, modifier, enabled, backdrop)
    } else {
        PlainSwitch(checked, onCheckedChange, modifier, enabled)
    }
}

/** 关闭状态的轨道色：中性灰，随明暗调整。 */
@Composable
internal fun controlTrackOffColor(): Color {
    val colors = AStopTheme.colors
    return colors.onSurfaceVariant.copy(alpha = if (colors.isDark) 0.40f else 0.32f)
}

@Composable
private fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier,
    enabled: Boolean,
    backdrop: Backdrop,
) {
    val accentColor = AStopTheme.colors.primary
    val trackColor = controlTrackOffColor()
    val reduced = AStopTheme.motion.reduced
    val haptic = LocalHapticFeedback.current

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dragWidth = with(density) { 20.dp.toPx() }
    val animationScope = rememberCoroutineScope()
    val interactive = enabled && onCheckedChange != null
    val currentChecked by rememberUpdatedState(checked)
    val currentOnChange by rememberUpdatedState(onCheckedChange)
    var didDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }
    val lensOk = remember { GlassCapabilities.lensSupported(Build.VERSION.SDK_INT) }

    val dampedDragAnimation =
        remember(animationScope, interactive, reduced) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = fraction,
                valueRange = 0f..1f,
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = if (interactive && !reduced) 1.5f else 1f,
                onDragStarted = {},
                onDragStopped = {
                    if (interactive) {
                        if (didDrag) {
                            fraction = if (targetValue >= 0.5f) 1f else 0f
                            didDrag = false
                        } else {
                            fraction = if (currentChecked) 0f else 1f
                        }
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        currentOnChange?.invoke(fraction == 1f)
                    }
                },
                onDrag = { _, dragAmount ->
                    if (interactive) {
                        if (!didDrag) didDrag = dragAmount.x != 0f
                        val delta = dragAmount.x / dragWidth
                        fraction =
                            if (isLtr) (fraction + delta).fastCoerceIn(0f, 1f)
                            else (fraction - delta).fastCoerceIn(0f, 1f)
                    }
                },
            )
        }
    LaunchedEffect(dampedDragAnimation) {
        snapshotFlow { fraction }
            .collectLatest { value ->
                if (reduced) dampedDragAnimation.snapTo(value)
                else dampedDragAnimation.updateValue(value)
            }
    }
    LaunchedEffect(checked) {
        val target = if (checked) 1f else 0f
        if (target != fraction) {
            fraction = target
            if (reduced) dampedDragAnimation.snapTo(target)
            else dampedDragAnimation.animateToValue(target)
        }
    }

    val trackBackdrop = rememberLayerBackdrop()
    val thumbBackdrop =
        rememberCombinedBackdrop(
            backdrop,
            rememberBackdrop(trackBackdrop) { drawBackdrop ->
                val progress = dampedDragAnimation.pressProgress
                val scaleX = lerp(2f / 3f, 0.75f, progress)
                val scaleY = lerp(0f, 0.75f, progress)
                scale(scaleX, scaleY) { drawBackdrop() }
            },
        )

    val semanticsModifier =
        if (onCheckedChange == null) {
            Modifier
        } else {
            Modifier.semantics(mergeDescendants = true) {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
                if (!enabled) disabled()
                else
                    onClick {
                        onCheckedChange(!checked)
                        true
                    }
            }
        }

    Box(
        modifier.then(semanticsModifier).graphicsLayer {
            alpha = if (enabled) 1f else DISABLED_ALPHA
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.layerBackdrop(trackBackdrop).size(64.dp, 28.dp).drawBehind {
                val currentFraction = dampedDragAnimation.value
                drawRoundRect(
                    color = lerpColor(trackColor, accentColor, currentFraction),
                    cornerRadius = CornerRadius(size.height / 2f),
                )
            }
        )

        Box(
            Modifier.graphicsLayer {
                    val currentFraction = dampedDragAnimation.value
                    val padding = 2.dp.toPx()
                    translationX =
                        if (isLtr) lerp(padding, padding + dragWidth, currentFraction)
                        else lerp(-padding, -(padding + dragWidth), currentFraction)
                }
                .then(if (interactive) dampedDragAnimation.modifier else Modifier)
                .drawBackdrop(
                    backdrop = thumbBackdrop,
                    shape = { Radii.full },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        if (progress > 0.001f) {
                            if (lensOk) {
                                lens(
                                    5.dp.toPx() * progress,
                                    10.dp.toPx() * progress,
                                    chromaticAberration = true,
                                )
                            }
                            val blurRadius = 8.dp.toPx() * (1f - progress)
                            if (blurRadius > 0.1f) blur(blurRadius)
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
                        val velocity = dampedDragAnimation.velocity / 50f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    // 静止时拇指被不透明白色盖住，不按压就不取样，保持便宜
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

@Composable
private fun PlainSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier,
    enabled: Boolean,
) {
    val colors = AStopTheme.colors
    val motion = AStopTheme.motion
    val haptic = LocalHapticFeedback.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val fraction =
        animateFloatAsState(
            targetValue = if (checked) 1f else 0f,
            animationSpec = motion.springExpressive(),
            label = "switchFraction",
        )
    val stretch =
        animateFloatAsState(
            targetValue = if (pressed && enabled && !motion.reduced) 1f else 0f,
            animationSpec = motion.springDefault(),
            label = "switchStretch",
        )
    val trackOff = controlTrackOffColor()
    val trackOn = colors.primary

    val base =
        if (onCheckedChange != null) {
            modifier
                .minimumInteractiveComponentSize()
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    interactionSource = interactionSource,
                    indication = null,
                    onValueChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onCheckedChange(it)
                    },
                )
                .wrapContentSize(Alignment.Center)
                .requiredSize(52.dp, 32.dp)
        } else {
            modifier.size(52.dp, 32.dp)
        }

    Box(
        modifier =
            base
                .graphicsLayer { alpha = if (enabled) 1f else DISABLED_ALPHA }
                .drawBehind {
                    drawRoundRect(
                        color = lerpColor(trackOff, trackOn, fraction.value),
                        cornerRadius = CornerRadius(size.height / 2f),
                    )
                },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.size(26.dp)
                .graphicsLayer {
                    val travel = 52.dp.toPx() - 26.dp.toPx() - 6.dp.toPx()
                    val offset = 3.dp.toPx() + travel * fraction.value
                    translationX = if (isLtr) offset else -offset
                    scaleX = 1f + 0.12f * stretch.value
                    shadowElevation = 2.dp.toPx()
                    shape = CircleShape
                    clip = false
                }
                .background(Color.White, CircleShape)
        )
    }
}
