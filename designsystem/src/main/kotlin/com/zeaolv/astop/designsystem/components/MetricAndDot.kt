package com.zeaolv.astop.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.tnum

/**
 * 实时数字：启用等宽数字（`tnum`），刷新时宽度不变、不抖动，单行不换行。
 *
 * @param value 已格式化的数值文字，如 "37.5"。
 * @param unit 可选单位，与数值基线对齐，用次要文字色与较小字号。
 */
@Composable
fun MetricText(
    value: String,
    modifier: Modifier = Modifier,
    style: TextStyle = AStopTheme.typography.headline,
    color: Color = AStopTheme.colors.onSurface,
    unit: String? = null,
) {
    val numberStyle = remember(style) { style.tnum() }
    Row(modifier = modifier) {
        Text(
            text = value,
            style = numberStyle,
            color = color,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.alignByBaseline(),
        )
        if (unit != null) {
            Text(
                text = unit,
                style = AStopTheme.typography.bodySmall,
                color = AStopTheme.colors.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.alignByBaseline().padding(start = 2.dp),
            )
        }
    }
}

/** 标准化数字指标块：黄金比例内边距 + 等宽数字 + 柔和语义底色，适合 2~3 列并排统计卡片。 */
@Composable
fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = AStopTheme.colors.primary,
    compact: Boolean = false,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val fillAlpha = if (colors.isDark) 0.14f else 0.08f
    val valueStyle =
        remember(typography, compact) {
            (if (compact) typography.title.copy(fontSize = 18.sp)
                else typography.headline.copy(fontSize = 22.sp))
                .copy(fontWeight = FontWeight.SemiBold)
                .tnum()
        }
    Column(
        modifier =
            modifier
                .clip(Radii.small)
                .background(accent.copy(alpha = fillAlpha))
                .padding(
                    horizontal = if (compact) Spacing.Sm else Spacing.Md,
                    vertical = if (compact) Spacing.Sm else Spacing.CardPaddingVertical,
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // 数值过长（如六位数的次数）时逐级缩小字号以完整显示，最小 11 sp 仍放不下才省略
        Text(
            text = value,
            style = valueStyle,
            color = accent,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            autoSize =
                TextAutoSize.StepBased(
                    minFontSize = 11.sp,
                    maxFontSize = valueStyle.fontSize,
                    stepSize = 0.5.sp,
                ),
        )
        Text(
            text = label,
            style = typography.label.copy(fontSize = 11.5.sp),
            color = colors.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
