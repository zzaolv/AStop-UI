package com.zeaolv.astop.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii

/** 禁用时复选 / 单选的不透明度。 */
private const val DISABLED_ALPHA = 0.38f

private const val ITEM_DISABLED_ALPHA = 0.45f

private val CheckboxShape = Radii.rounded(7.dp)

/** 按下时缩放到 [pressedScale]，动画值在绘制阶段读取；"移除动画"时不缩放。 */
@Composable
private fun Modifier.pressScale(source: InteractionSource, pressedScale: Float): Modifier {
    val pressed by source.collectIsPressedAsState()
    val reduced = AStopTheme.motion.reduced
    val scale =
        animateFloatAsState(
            targetValue = if (pressed && !reduced) pressedScale else 1f,
            animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
            label = "selectionPressScale",
        )
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * 复选框：选中时 primary 填充 + 对勾路径描边动画，未选中为描边框。
 *
 * @param onCheckedChange 为 `null` 时控件不可点、不带语义，由外层行的 `toggleable` 处理（如 `CheckRow`）。
 */
@Composable
fun AStopCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = AStopTheme.colors
    val reduced = AStopTheme.motion.reduced
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val progress =
        animateFloatAsState(
            targetValue = if (checked) 1f else 0f,
            animationSpec = if (reduced) snap() else spring(dampingRatio = 0.75f, stiffness = 500f),
            label = "checkboxProgress",
        )
    val primary = colors.primary
    val onPrimary = colors.onPrimary
    val borderColor = colors.onSurfaceVariant.copy(alpha = 0.7f)

    val visual =
        Modifier.requiredSize(22.dp).drawWithCache {
            val outline = CheckboxShape.createOutline(size, layoutDirection, this)
            val checkPath =
                Path().apply {
                    moveTo(size.width * 0.27f, size.height * 0.53f)
                    lineTo(size.width * 0.43f, size.height * 0.69f)
                    lineTo(size.width * 0.74f, size.height * 0.34f)
                }
            val measure = PathMeasure().apply { setPath(checkPath, false) }
            val length = measure.length
            val segment = Path()
            val borderStroke = Stroke(width = 1.5.dp.toPx())
            val markStroke =
                Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            onDrawBehind {
                val p = progress.value.coerceIn(0f, 1f)
                if (p < 1f) {
                    drawOutline(
                        outline,
                        borderColor.copy(alpha = borderColor.alpha * (1f - p)),
                        style = borderStroke,
                    )
                }
                if (p > 0f) {
                    drawOutline(outline, primary.copy(alpha = p))
                    // 对勾在填充铺开约 20% 之后开始描画
                    val trim = ((p - 0.2f) / 0.8f).coerceIn(0f, 1f)
                    if (trim > 0f) {
                        segment.rewind()
                        measure.getSegment(0f, length * trim, segment, true)
                        drawPath(segment, onPrimary, style = markStroke)
                    }
                }
            }
        }

    val base =
        if (onCheckedChange != null) {
            modifier
                .minimumInteractiveComponentSize()
                .pressScale(interactionSource, 0.9f)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Checkbox,
                    interactionSource = interactionSource,
                    indication = null,
                    onValueChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onCheckedChange(it)
                    },
                )
                .wrapContentSize(Alignment.Center)
        } else {
            modifier
        }
    Spacer(base.graphicsLayer { alpha = if (enabled) 1f else DISABLED_ALPHA }.then(visual))
}

/**
 * 选项卡片（单选列表项）：选中时 primary 淡底 + 描边 + 对勾，颜色弹簧过渡（绘制阶段读取）， 整行 `selectable(role = RadioButton)`。
 *
 * @param trailing 为 `null` 且 [selected] 时显示对勾。
 */
@Composable
fun SelectionItem(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val reduced = AStopTheme.motion.reduced
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val dark = colors.isDark

    val container =
        animateColorAsState(
            targetValue =
                if (selected) colors.primary.copy(alpha = if (dark) 0.18f else 0.12f)
                else if (dark) Color.White.copy(alpha = 0.06f)
                else colors.onSurface.copy(alpha = 0.05f),
            animationSpec = if (reduced) snap() else spring(stiffness = 400f),
            label = "selectionContainer",
        )
    val border =
        animateColorAsState(
            targetValue =
                if (selected) colors.primary.copy(alpha = 0.65f)
                else colors.outlineVariant.copy(alpha = 0.15f),
            animationSpec = if (reduced) snap() else spring(stiffness = 400f),
            label = "selectionBorder",
        )

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = if (enabled) 1f else ITEM_DISABLED_ALPHA }
                .pressScale(interactionSource, 0.985f)
                .drawWithCache {
                    val outline = Radii.medium.createOutline(size, layoutDirection, this)
                    val borderStroke = Stroke(width = 1.dp.toPx())
                    onDrawBehind {
                        drawOutline(outline, container.value)
                        drawOutline(outline, border.value, style = borderStroke)
                    }
                }
                .selectable(
                    selected = selected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onClick()
                    },
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style =
                        typography.titleSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                    color = colors.onSurface,
                )
                if (!subtitle.isNullOrEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        } else if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = AStopIcons.check.outline,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
