package com.zeaolv.astop.designsystem.interaction

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import com.zeaolv.astop.designsystem.theme.AStopTheme

/** 让后面的节点比占位向四周各大 [outset]。用法：`touchOutset(o).pressable(…).padding(o)`，可点区域就比可见图形大一圈，不影响排版。 */
fun Modifier.touchOutset(outset: Dp): Modifier = layout { measurable, constraints ->
    val px = outset.roundToPx()
    val placeable = measurable.measure(constraints.offset(px * 2, px * 2))
    layout(
        constraints.constrainWidth(placeable.width - px * 2),
        constraints.constrainHeight(placeable.height - px * 2),
    ) {
        placeable.place(-px, -px)
    }
}

/** [pressable] 的按下反馈方式。 */
enum class PressIndication {
    /** 按下缩小（弹簧回弹）。卡片、按钮。 */
    Scale,

    /** 不缩放，按下时在形状内画一层淡淡的高亮。列表行。 */
    Highlight,

    /** 没有视觉反馈（仍有触感与点击语义）。 */
    None,
}

/** 按下高亮层的不透明度（`onSurface` 色）。 */
private const val HIGHLIGHT_ALPHA = 0.06f

/**
 * 可按压的点击修饰符：自建 [MutableInteractionSource]，不用 Material 涟漪。 点击触发 `ContextClick` 触感（[haptic] 为 `false`
 * 时不触发）；系统"移除动画" （`AStopTheme.motion.reduced`）时不缩放、高亮立即切换；动画值在绘制阶段读取，按下不触发重组。
 *
 * @param role 无障碍角色；开关 / 勾选类请自行用 `toggleable`，不要用本修饰符。
 * @param shape 高亮层的形状（仅 [PressIndication.Highlight] 使用）。
 */
@Composable
fun Modifier.pressable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    pressedScale: Float = 0.97f,
    haptic: Boolean = true,
    indication: PressIndication = PressIndication.Scale,
    shape: Shape = RectangleShape,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hapticFeedback = LocalHapticFeedback.current
    val reduced = AStopTheme.motion.reduced
    val onSurface = AStopTheme.colors.onSurface
    val active = pressed && enabled

    val scale =
        animateFloatAsState(
            targetValue =
                if (active && indication == PressIndication.Scale && !reduced) pressedScale else 1f,
            animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
            label = "pressScale",
        )
    val highlight =
        animateFloatAsState(
            targetValue = if (active && indication == PressIndication.Highlight) 1f else 0f,
            animationSpec = if (reduced) snap() else spring(stiffness = 800f),
            label = "pressHighlight",
        )

    var result = this
    if (indication == PressIndication.Scale) {
        result = result.graphicsLayer {
            val s = scale.value
            scaleX = s
            scaleY = s
        }
    }
    if (indication == PressIndication.Highlight) {
        result = result.drawBehind {
            val a = highlight.value
            if (a > 0f) {
                drawOutline(
                    outline = shape.createOutline(size, layoutDirection, this),
                    color = onSurface.copy(alpha = HIGHLIGHT_ALPHA * a),
                )
            }
        }
    }
    return result.clickable(
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        role = role,
        onClick = {
            if (haptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
    )
}
