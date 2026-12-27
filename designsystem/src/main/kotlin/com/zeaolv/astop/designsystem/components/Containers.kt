package com.zeaolv.astop.designsystem.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.PressIndication
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing

/** 软色底块的不透明度（浅色 / 深色）。 */
private const val TILE_SOFT_ALPHA_LIGHT = 0.14f
private const val TILE_SOFT_ALPHA_DARK = 0.22f

/** 内嵌面板底色的不透明度（浅色 `onSurface` / 深色白色）。 */
private const val INSET_ALPHA_LIGHT = 0.04f
private const val INSET_ALPHA_DARK = 0.06f

/** 展开 / 收起过渡中内容的最大模糊半径。 */
private val SectionBlur = 6.dp

/**
 * 卡片标题、设置行的前置图标底块，纯装饰（图标无无障碍描述），圆角随尺寸缩放。 软色（[solid] 为 `false`）为 [tint] 淡底 + [tint] 图标；实色为 [tint]
 * 竖向渐变底 + 白色图标。
 */
@Composable
fun IconTile(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    solid: Boolean = false,
) {
    val dark = AStopTheme.colors.isDark
    val shape = remember(size) { Radii.rounded(size * 0.28f) }
    val background =
        if (solid) {
            Modifier.background(
                Brush.verticalGradient(listOf(lerp(tint, Color.White, 0.18f), tint)),
                shape,
            )
        } else {
            Modifier.background(
                tint.copy(alpha = if (dark) TILE_SOFT_ALPHA_DARK else TILE_SOFT_ALPHA_LIGHT),
                shape,
            )
        }
    Box(
        modifier = modifier.size(size).clip(shape).then(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (solid) Color.White else tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 内嵌面板：卡片内的次级区块。 */
@Composable
fun InsetPanel(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(Spacing.Md),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AStopTheme.colors
    val fill =
        if (colors.isDark) Color.White.copy(alpha = INSET_ALPHA_DARK)
        else colors.onSurface.copy(alpha = INSET_ALPHA_LIGHT)
    Column(
        modifier =
            modifier.fillMaxWidth().clip(Radii.small).background(fill).padding(contentPadding),
        content = content,
    )
}

/**
 * 卡片标题行：可选图标底块 + 标题 / 副标题 + 末端操作，标题带 `heading()` 语义。
 *
 * @param icon 非空时在左侧画软色 [IconTile]（颜色 [iconTint]，默认 `primary`）。
 * @param help 非空时在标题右侧显示"?"角标（见 [HelpBadge]）。
 */
@Composable
fun CardHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    help: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        if (icon != null) IconTile(icon = icon, tint = iconTint ?: colors.primary)
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = title,
                    style = typography.title,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f, fill = false).semantics { heading() },
                )
                if (help != null) HelpBadge(title, help)
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) trailing()
    }
}

/**
 * 可折叠分组，放在卡片里使用：点击头部展开 / 收起，箭头旋转，内容高度 + 透明度过渡， 过渡期间内容从微模糊变清晰（稳态不加模糊，零开销）。头部整行是按钮并暴露 `expand` /
 * `collapse` 语义动作。
 *
 * @param expanded 是否展开（状态由调用方持有）。
 */
@Composable
fun CollapsibleSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val motion = AStopTheme.motion
    val progress by
        animateFloatAsState(
            targetValue = if (expanded) 1f else 0f,
            animationSpec = motion.springDefault(),
            label = "collapsibleProgress",
        )

    Column(modifier = modifier) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = Sizes.MinTouch)
                    .clip(Radii.small)
                    .pressable(
                        onClick = onToggle,
                        indication = PressIndication.Highlight,
                        shape = Radii.small,
                    )
                    .semantics(mergeDescendants = true) {
                        if (expanded) {
                            collapse {
                                onToggle()
                                true
                            }
                        } else {
                            expand {
                                onToggle()
                                true
                            }
                        }
                    }
                    .padding(vertical = Spacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = typography.titleSmall, color = colors.onSurface)
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            Icon(
                imageVector = AStopIcons.chevronDown.outline,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier =
                    Modifier.size(Sizes.IconLarge).graphicsLayer { rotationZ = progress * 180f },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(motion.springDefault()) + fadeIn(motion.springDefault()),
            exit = shrinkVertically(motion.springDefault()) + fadeOut(motion.springDefault()),
        ) {
            Column(
                modifier =
                    Modifier.fillMaxWidth().padding(top = Spacing.Xs).graphicsLayer {
                        // 绘制阶段读取进度，稳态不设置效果
                        val blurPx = (1f - progress).coerceIn(0f, 1f) * SectionBlur.toPx()
                        renderEffect =
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.6f) {
                                BlurEffect(blurPx, blurPx, TileMode.Clamp)
                            } else {
                                null
                            }
                    },
                content = content,
            )
        }
    }
}
