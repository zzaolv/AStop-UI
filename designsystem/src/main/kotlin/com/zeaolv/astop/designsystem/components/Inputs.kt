package com.zeaolv.astop.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.designsystem.glass.GlassSurface
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.LensSpec
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing

/** 输入框底色不透明度（`onSurface`）。 */
private const val FIELD_FILL_ALPHA = 0.05f

/** 未选中 / 选中筹码底色不透明度。 */
private const val CHIP_FILL_ALPHA = 0.06f
private const val CHIP_SELECTED_ALPHA = 0.16f

/**
 * `BasicTextField` 自绘的文本输入框：聚焦时 `primary` 描边，错误时 `danger` 描边与提示，最小高度 48 dp。 [label]
 * 画在输入框**上方**，同时作为读屏内容描述；错误时 [supportingText] 以 `error` 语义朗读。
 */
@Composable
fun AStopTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailing: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val motion = AStopTheme.motion
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val borderColor by
        animateColorAsState(
            targetValue =
                when {
                    isError -> colors.danger
                    focused -> colors.primary
                    else -> Color.Transparent
                },
            animationSpec = motion.fast(),
            label = "fieldBorder",
        )
    val textStyle = typography.body.copy(color = colors.onSurface)

    Column(modifier = modifier.alpha(if (enabled) 1f else 0.5f)) {
        if (label != null) {
            Text(
                text = label,
                style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = if (isError) colors.danger else colors.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.Xs, bottom = 6.dp),
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier =
                Modifier.fillMaxWidth().semantics {
                    if (label != null) contentDescription = label
                    if (isError && supportingText != null) error(supportingText)
                },
            enabled = enabled,
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            visualTransformation = visualTransformation,
            interactionSource = interactionSource,
            cursorBrush = SolidColor(colors.primary),
            decorationBox = { innerTextField ->
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .defaultMinSize(minHeight = Sizes.MinTouch)
                            .clip(Radii.medium)
                            .background(colors.onSurface.copy(alpha = FIELD_FILL_ALPHA))
                            .border(BorderStroke(1.5.dp, borderColor), Radii.medium)
                            .padding(horizontal = Spacing.Lg, vertical = Spacing.Sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(
                                text = placeholder,
                                style = textStyle,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        innerTextField()
                    }
                    if (trailing != null) trailing()
                }
            },
        )
        if (supportingText != null) {
            Text(
                text = supportingText,
                style = typography.bodySmall,
                color = if (isError) colors.danger else colors.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.Xs, top = 4.dp),
            )
        }
    }
}

/**
 * 搜索框：玻璃胶囊 + 搜索图标 + 单行输入，有内容且提供 [onClear] 时显示清除按钮。 无取样源时 [GlassSurface] 退化为普通表面；不要放进 `LazyColumn`
 * 的每一行。
 *
 * @param placeholder 占位文字，同时作为读屏内容描述。
 */
@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
    clearContentDescription: String? = null,
) {
    val colors = AStopTheme.colors
    val textStyle = AStopTheme.typography.body.copy(color = colors.onSurface)
    GlassSurface(
        modifier = modifier.fillMaxWidth().height(48.dp),
        shape = Radii.full,
        lens = LensSpec(height = 12.dp, amount = 20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(start = Spacing.Lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            Icon(
                imageVector = AStopIcons.search.outline,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconMedium),
            )
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f).semantics { contentDescription = placeholder },
                textStyle = textStyle,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                cursorBrush = SolidColor(colors.primary),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = textStyle,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (query.isNotEmpty() && onClear != null) {
                Box(
                    modifier =
                        Modifier.size(Sizes.MinTouch).pressable(onClick = onClear).semantics {
                            if (clearContentDescription != null) {
                                contentDescription = clearContentDescription
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AStopIcons.close.outline,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(Sizes.IconMedium),
                    )
                }
            } else {
                Box(modifier = Modifier.size(Spacing.Sm))
            }
        }
    }
}

/** 筛选筹码：胶囊 34 dp（触控区 48 dp），选中态颜色弹簧过渡，语义为勾选（`Role.Checkbox`）。 */
@Composable
fun FilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colors = AStopTheme.colors
    val motion = AStopTheme.motion
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val colorSpec = if (motion.reduced) snap<Color>() else spring<Color>(stiffness = 500f)
    val background by
        animateColorAsState(
            targetValue =
                if (selected) colors.primary.copy(alpha = CHIP_SELECTED_ALPHA)
                else colors.onSurface.copy(alpha = CHIP_FILL_ALPHA),
            animationSpec = colorSpec,
            label = "chipBackground",
        )
    val content by
        animateColorAsState(
            targetValue = if (selected) colors.primary else colors.onSurface,
            animationSpec = colorSpec,
            label = "chipContent",
        )
    val scale by
        animateFloatAsState(
            targetValue = if (pressed && enabled && !motion.reduced) 0.95f else 1f,
            animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
            label = "chipScale",
        )

    Box(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .alpha(if (enabled) 1f else 0.5f)
                .height(34.dp)
                .clip(Radii.full)
                .background(background)
                .toggleable(
                    value = selected,
                    enabled = enabled,
                    role = Role.Checkbox,
                    interactionSource = interactionSource,
                    indication = null,
                    onValueChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onClick()
                    },
                )
                .padding(horizontal = Spacing.Lg),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(Sizes.IconSmall),
                )
            }
            Text(
                text = text,
                style =
                    AStopTheme.typography.bodySmall.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                color = content,
                maxLines = 1,
            )
        }
    }
}

/**
 * 筹码组：横向滚动。
 *
 * @param contentPadding 通常用页面左右边距，让筹码滚到屏幕边缘。
 */
@Composable
fun ChipGroup(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier =
            modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        content = content,
    )
}
