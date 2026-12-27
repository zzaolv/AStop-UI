package com.zeaolv.astop.designsystem.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.zeaolv.astop.designsystem.glass.GlassCapabilities
import com.zeaolv.astop.designsystem.glass.LocalLayerBackdrop
import com.zeaolv.astop.designsystem.glass.interactive.DampedDragAnimation
import com.zeaolv.astop.designsystem.glass.interactive.inspectDragGestures
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import kotlin.math.abs
import kotlin.math.roundToInt

/** 可视轨道高度；触控高度仍是 [Sizes.MinTouch]。 */
private val TrackHeight = 40.dp

/** 液态指示器的静态阴影。 */
private val IndicatorShadow = Shadow(radius = 4.dp, color = Color.Black.copy(alpha = 0.06f))

/**
 * 分段控件（2～4 个互斥选项）：胶囊轨道 + 随选中项弹簧移动的滑动指示器（偏移在绘制阶段读取，移动不重组）。
 * 可点按切换，也可拖动指示器、松手吸附到最近一段；按下时指示器形变，液态玻璃风格还会出现透镜。 每段带 `Role.Tab` 与选中语义，整体 `selectableGroup`；触控高度 48
 * dp（可视轨道 40 dp）。
 *
 * @param disabledIndices 不可点、不可吸附到的段，文字用禁用色并标 disabled 语义。
 */
@Composable
fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disabledIndices: Set<Int> = emptySet(),
) {
    if (options.isEmpty()) return
    val colors = AStopTheme.colors
    val motion = AStopTheme.motion
    val typography = AStopTheme.typography
    val reduced = motion.reduced
    val dark = colors.isDark
    val haptic = LocalHapticFeedback.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val count = options.size
    val selected = selectedIndex.coerceIn(0, count - 1)

    val backdrop = LocalLayerBackdrop.current
    val style = AStopTheme.cardStyle
    val liquid =
        remember(style, backdrop != null) {
            GlassCapabilities.plan(style, Build.VERSION.SDK_INT, backdrop != null).style ==
                CardStyle.LiquidGlass
        }
    val lensOk = remember { GlassCapabilities.lensSupported(Build.VERSION.SDK_INT) }
    val tabsBackdrop = rememberLayerBackdrop()
    val animationScope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentDisabled by rememberUpdatedState(disabledIndices)

    val trackColor = if (dark) Color.White.copy(alpha = 0.08f) else colors.onSurface.copy(0.06f)
    val indicatorColor = if (dark) Color.White.copy(alpha = 0.14f) else colors.surface

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.MinTouch)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .selectableGroup(),
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        val tabWidthPx = constraints.maxWidth.toFloat() / count
        val tabWidthDp = with(density) { tabWidthPx.toDp() }

        val dampedDragAnimation =
            remember(count, liquid, reduced) {
                DampedDragAnimation(
                    animationScope = animationScope,
                    initialValue = selected.toFloat(),
                    valueRange = 0f..(count - 1).toFloat(),
                    visibilityThreshold = 0.001f,
                    initialScale = 1f,
                    pressedScale = if (reduced) 1f else if (liquid) 1.2f else 1.04f,
                    onDragStarted = {},
                    onDragStopped = {},
                    onDrag = { _, _ -> },
                )
            }

        fun moveTo(index: Int) {
            if (reduced) dampedDragAnimation.snapTo(index.toFloat())
            else dampedDragAnimation.animateToValue(index.toFloat())
        }

        // 外部选中项变化时平滑同步指示器
        LaunchedEffect(selected, dampedDragAnimation) {
            if (!dragging && abs(dampedDragAnimation.targetValue - selected) > 0.001f) {
                moveTo(selected)
            }
        }

        // 1. 轨道
        Box(Modifier.fillMaxWidth().height(TrackHeight).clip(Radii.full).background(trackColor))

        // 2. 滑动指示器（偏移、形变在绘制阶段读取）
        val indicatorBase =
            Modifier.align(Alignment.CenterStart)
                .height(TrackHeight)
                .width(tabWidthDp)
                .graphicsLayer {
                    val offset = dampedDragAnimation.value * tabWidthPx
                    translationX = if (isLtr) offset else -offset
                }
                .padding(3.dp)
        val indicator =
            if (liquid) {
                indicatorBase.drawBackdrop(
                    backdrop = tabsBackdrop,
                    shape = { Radii.full },
                    effects = {
                        val p = dampedDragAnimation.pressProgress
                        if (p > 0.02f && lensOk) {
                            lens(
                                refractionHeight = 10.dp.toPx() * p,
                                refractionAmount = 10.dp.toPx() * p,
                                chromaticAberration = true,
                            )
                        }
                    },
                    highlight = {
                        val p = dampedDragAnimation.pressProgress
                        if (p > 0.02f) Highlight.Default.copy(alpha = 0.45f * p) else null
                    },
                    shadow = { if (dark) null else IndicatorShadow },
                    layerBlock = {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 10f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.25f, 0.25f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.25f, 0.25f)
                    },
                    // 静止时指示器是实色，不取样；只在按压 / 拖动时折射文字层
                    onDrawBackdrop = { draw ->
                        if (dampedDragAnimation.pressProgress > 0.02f) draw()
                    },
                    onDrawSurface = {
                        val p = dampedDragAnimation.pressProgress
                        drawRect(
                            indicatorColor.copy(alpha = indicatorColor.alpha * lerp(1f, 0.45f, p))
                        )
                    },
                )
            } else {
                indicatorBase
                    .graphicsLayer {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 10f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.25f, 0.25f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.25f, 0.25f)
                        shadowElevation = if (dark) 0f else 2.dp.toPx()
                        shape = Radii.full
                        clip = false
                    }
                    .background(indicatorColor, Radii.full)
            }
        Box(indicator)

        // 3. 标签行（液态玻璃风格下同时是指示器透镜的取样源）
        Row(
            Modifier.fillMaxWidth()
                .height(TrackHeight)
                .then(if (liquid) Modifier.layerBackdrop(tabsBackdrop) else Modifier)
        ) {
            options.forEachIndexed { index, label ->
                val isSelected = index == selected
                val segmentEnabled = enabled && index !in disabledIndices
                val textColor by
                    animateColorAsState(
                        targetValue =
                            when {
                                index in disabledIndices -> colors.onSurfaceVariant.copy(0.38f)
                                isSelected -> colors.onSurface
                                else -> colors.onSurfaceVariant
                            },
                        animationSpec = motion.fast(),
                        label = "segmentText",
                    )
                Box(
                    modifier =
                        Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) {
                            role = Role.Tab
                            this.selected = isSelected
                            if (!segmentEnabled) {
                                disabled()
                            } else {
                                onClick {
                                    currentOnSelect(index)
                                    true
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style =
                            typography.bodySmall.copy(
                                fontWeight =
                                    if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                        color = textColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }

        // 4. 手势层（覆盖整个 48 dp）
        Box(
            Modifier.matchParentSize().pointerInput(
                enabled,
                tabWidthPx,
                count,
                isLtr,
                dampedDragAnimation,
            ) {
                if (!enabled) return@pointerInput
                val slop = viewConfiguration.touchSlop
                var hasMoved = false
                var downX = 0f
                var total = 0f
                var current = 0f

                fun indexAt(x: Float): Int {
                    val raw = (x / tabWidthPx).toInt().coerceIn(0, count - 1)
                    return if (isLtr) raw else count - 1 - raw
                }

                fun commit(requested: Int) {
                    // 不可用的段不吸附：回到当前选中项
                    val target = if (requested in currentDisabled) currentSelected else requested
                    if (target != currentSelected) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnSelect(target)
                    }
                    moveTo(target)
                }

                inspectDragGestures(
                    onDragStart = { down ->
                        dragging = true
                        hasMoved = false
                        downX = down.position.x
                        total = 0f
                        current = dampedDragAnimation.value
                        dampedDragAnimation.press()
                    },
                    onDragEnd = {
                        dragging = false
                        dampedDragAnimation.release()
                        commit(
                            if (hasMoved) current.roundToInt().coerceIn(0, count - 1)
                            else indexAt(downX)
                        )
                    },
                    onDragCancel = {
                        dragging = false
                        dampedDragAnimation.release()
                        moveTo(currentSelected)
                    },
                ) { _, dragAmount ->
                    if (dragAmount.x != 0f) {
                        total += abs(dragAmount.x)
                        if (total > slop) hasMoved = true
                        if (hasMoved) {
                            val delta = dragAmount.x / tabWidthPx
                            current =
                                (current + if (isLtr) delta else -delta).coerceIn(
                                    0f,
                                    (count - 1).toFloat(),
                                )
                            dampedDragAnimation.updateValue(current)
                        }
                    }
                }
            }
        )
    }
}
