package com.zeaolv.astop.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeaolv.astop.designsystem.glass.BackgroundKind
import com.zeaolv.astop.designsystem.glass.LocalBackgroundKind
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.PressIndication
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardDensity
import com.zeaolv.astop.designsystem.theme.LocalCardDensity
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing

/**
 * 列表行：单行 56 dp / 有副标题 72 dp，最小触控 48 dp。点击用 `pressable` 的高亮反馈，不用 Material 涟漪。
 *
 * @param leadingIcon 装饰性前置图标，含义由 [title] 表达；[iconTint] 为空时画成 24 dp 次要色图标。
 * @param leading 自定义前置内容（如应用图标），优先于 [leadingIcon]。
 * @param iconTint 非空时 [leadingIcon] 画在实心彩色方块里（设置项图标样式）。
 * @param help 非空时在标题右上角显示次方样式 "?" 角标，点击弹出这段说明（见 [HelpBadge]）。
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    iconTint: Color? = null,
    help: String? = null,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val compact = LocalCardDensity.current == CardDensity.Compact
    val titleStyle =
        remember(typography, compact) {
            typography.titleSmall.copy(
                fontSize = if (compact) 13.5.sp else 15.5.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    val subtitleStyle =
        remember(typography, compact) {
            typography.bodySmall.copy(fontSize = if (compact) 12.sp else 13.sp)
        }
    val minHeight =
        if (compact) {
            if (subtitle == null) Sizes.RowCompact else 52.dp
        } else {
            if (subtitle == null) Sizes.RowSingle else Sizes.RowDouble
        }
    val hPad = if (compact) Spacing.CardPaddingCompactHorizontal else Spacing.CardPaddingHorizontal
    val vPad = if (compact) 5.dp else Spacing.Sm
    val clickable =
        if (onClick != null) {
            Modifier.pressable(
                onClick = onClick,
                enabled = enabled,
                indication = PressIndication.Highlight,
                shape = Radii.medium,
            )
        } else {
            Modifier
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .then(clickable)
                .alpha(if (enabled) 1f else 0.38f)
                .heightIn(
                    min = if (onClick == null) minHeight else maxOf(minHeight, Sizes.MinTouch)
                )
                .padding(horizontal = hPad, vertical = vPad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(Spacing.Lg))
        } else if (leadingIcon != null) {
            if (iconTint != null) {
                RowIconTile(leadingIcon, iconTint)
            } else {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(Sizes.IconLarge),
                )
            }
            Spacer(Modifier.width(Spacing.Lg))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = title,
                    style = titleStyle,
                    color = colors.onSurface,
                    maxLines = if (compact) 1 else 2,
                    softWrap = !compact,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (help != null) HelpBadge(title, help)
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = subtitleStyle,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(Spacing.Md))
            trailing()
        }
        if (showChevron) {
            Spacer(Modifier.width(Spacing.Sm))
            Icon(
                imageVector = AStopIcons.chevronRight.outline,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconMedium),
            )
        }
    }
}

/** [tint] 竖向渐变底（上亮下深）+ 白色图标。 */
@Composable
private fun RowIconTile(icon: ImageVector, tint: Color) {
    val brush =
        remember(tint) {
            Brush.verticalGradient(listOf(tint.lighten(0.14f), tint.darken(0.10f)))
        }
    Box(
        modifier = Modifier.size(36.dp).background(brush, Radii.rounded(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun Color.lighten(fraction: Float): Color =
    Color(
        red = red + (1f - red) * fraction,
        green = green + (1f - green) * fraction,
        blue = blue + (1f - blue) * fraction,
        alpha = alpha,
    )

private fun Color.darken(fraction: Float): Color =
    Color(
        red = red * (1f - fraction),
        green = green * (1f - fraction),
        blue = blue * (1f - fraction),
        alpha = alpha,
    )

/** 开关行：整行可点切换，读屏按"开关"朗读标题与状态。 */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    iconTint: Color? = null,
    help: String? = null,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        leadingIcon = leadingIcon,
        iconTint = iconTint,
        enabled = enabled,
        help = help,
        modifier =
            modifier.toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
        trailing = { AStopSwitch(checked = checked, onCheckedChange = null, enabled = enabled) },
    )
}

/** 分区标题，带标题语义，读屏可按标题跳转。[action] 为右侧可选操作。 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.MinTouch)
                .padding(horizontal = Spacing.Lg, vertical = Spacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = AStopTheme.typography.titleSmall,
            color = AStopTheme.colors.onSurface,
            modifier = Modifier.weight(1f).mediaLabel().semantics { heading() },
        )
        if (action != null) action()
    }
}

@Composable
private fun Modifier.mediaLabel(): Modifier {
    if (LocalBackgroundKind.current != BackgroundKind.Media) return this
    return wrapContentWidth(Alignment.Start)
        .background(AStopTheme.colors.surface.copy(alpha = 0.80f), Radii.small)
        .padding(horizontal = 8.dp, vertical = 2.dp)
}

/** 卡片**外**的分组小标题，带标题语义。[help] 非空时标题后显示"?"角标；[action] 为右侧可选操作。 */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    help: String? = null,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    val typography = AStopTheme.typography
    val labelStyle =
        remember(typography) {
            typography.bodySmall.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    val compact = LocalCardDensity.current == CardDensity.Compact
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = if (compact) 16.dp else 18.dp,
                    end = Spacing.Lg,
                    top = if (compact) 4.dp else 6.dp,
                    bottom = if (compact) 4.dp else 5.dp,
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.mediaLabel(), verticalAlignment = Alignment.Top) {
            Text(
                text = text,
                style = labelStyle,
                color = AStopTheme.colors.onSurfaceVariant,
                modifier = Modifier.semantics { heading() },
            )
            if (help != null) HelpBadge(text, help)
        }
        Spacer(Modifier.weight(1f))
        if (action != null) action()
    }
}
