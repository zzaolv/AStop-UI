package com.zeaolv.astop.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.designsystem.glass.BackgroundKind
import com.zeaolv.astop.designsystem.glass.LocalBackgroundKind
import com.zeaolv.astop.designsystem.theme.AStopColors
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii

/** 应用状态与后台阶段；后台的三个阶段由 `freeze_at` 推算，不是独立状态。 文案由调用方按 `StatusTextStyle` 从 App 资源取得，设计系统不硬编码。 */
enum class AppStatusKind {
    NotRunning,
    Foreground,

    /** 后台 · 宽限 2 秒。 */
    Grace,

    /** 后台 · 观察 3 秒。 */
    Observing,

    /** 后台 · 倒计时 5 秒。 */
    Countdown,

    /** 后台 · 有豁免原因。 */
    BackgroundRunning,

    /** 已冻结（冰蓝）。 */
    Frozen,
}

/** 状态对应的语义色。 */
@ReadOnlyComposable @Composable fun AppStatusKind.color(): Color = color(AStopTheme.colors)

fun AppStatusKind.color(colors: AStopColors): Color =
    when (this) {
        AppStatusKind.NotRunning -> colors.onSurfaceVariant
        AppStatusKind.Foreground -> colors.success
        AppStatusKind.Grace,
        AppStatusKind.Observing,
        AppStatusKind.BackgroundRunning -> colors.info
        AppStatusKind.Countdown -> colors.warning
        AppStatusKind.Frozen -> colors.frozen
    }

enum class BadgeSize {
    Small,
    Medium,
}

/** 背景为图片 / 视频时，徽章先垫在其下的表面色不透明度。 */
private const val MEDIA_BADGE_BASE_ALPHA = 0.88f

/**
 * 语义徽章：文字 + 语义色 14% 浅底，不只靠颜色区分，文字必须传入。 背景为图片 / 视频（[LocalBackgroundKind] = `Media`）时，浅底先合成到 `surface
 * α0.88` 上， 彩色文字不受壁纸影响，卡片本身仍保持通透。
 *
 * @param color 语义色，文字用此色，与它的 14% 浅底对比度 ≥ 4.5:1。
 * @param icon 可选前置图标，不替代文字。
 * @param maxLines 长状态说明可放宽到 2，标识符 / 计数保持 1。
 */
@Composable
fun StatusBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    size: BadgeSize = BadgeSize.Medium,
    maxLines: Int = 1,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val labelStyle =
        remember(typography) { typography.label.copy(fontWeight = FontWeight.SemiBold) }
    val media = LocalBackgroundKind.current == BackgroundKind.Media
    val container =
        remember(color, colors, media) {
            val tint = colors.tintOf(color)
            if (media) tint.compositeOver(colors.surface.copy(alpha = MEDIA_BADGE_BASE_ALPHA))
            else tint
        }
    val small = size == BadgeSize.Small
    Row(
        modifier =
            modifier
                .clip(Radii.full)
                .background(container)
                .padding(
                    horizontal = if (small) 6.dp else 9.dp,
                    vertical = if (small) 1.dp else 3.dp,
                ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(if (small) 12.dp else 14.dp),
            )
        }
        Text(
            text = text,
            style = labelStyle,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun StatusBadge(
    text: String,
    kind: AppStatusKind,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    size: BadgeSize = BadgeSize.Medium,
    maxLines: Int = 1,
) {
    StatusBadge(
        text = text,
        color = kind.color(),
        modifier = modifier,
        icon = icon,
        size = size,
        maxLines = maxLines,
    )
}

/** 状态点：纯装饰的小圆点（含义必须由旁边的文字表达）。 */
@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    Box(modifier = modifier.size(size).clip(Radii.full).background(color))
}
