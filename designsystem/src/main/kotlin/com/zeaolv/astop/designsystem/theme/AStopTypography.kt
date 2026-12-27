package com.zeaolv.astop.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 字体令牌（系统字体，字号用 `sp` 随系统放大）。字号 / 行高：Display 32/40、Headline 24/32、Title 18/26、 Title Small
 * 16/22、Body 15/22、Body Small 13/18、Label 12/16。
 *
 * 视觉层级：L1 = display / headline（600）；L2 = title / titleSmall（500～600）； L3 = body / bodySmall /
 * label，配次要文字色。
 */
@Immutable
data class AStopTypography(
    val display: TextStyle = style(32, 40, FontWeight.SemiBold),
    val headline: TextStyle = style(24, 32, FontWeight.SemiBold),
    val title: TextStyle = style(18, 26, FontWeight.SemiBold),
    val titleSmall: TextStyle = style(16, 22, FontWeight.Medium),
    val body: TextStyle = style(15, 22, FontWeight.Normal),
    val bodySmall: TextStyle = style(13, 18, FontWeight.Normal),
    val label: TextStyle = style(12, 16, FontWeight.Medium),
    /** 页面大标题（32/38，W700，字距 −0.4）。 */
    val largeTitle: TextStyle = style(32, 38, FontWeight.Bold).copy(letterSpacing = (-0.4).sp),
    /** 顶栏居中小标题（17/22，W600）。 */
    val barTitle: TextStyle = style(17, 22, FontWeight.SemiBold),
) {
    /** 映射到 Material 3 排版，让系统组件的文字也走同一套字号。 */
    fun toMaterialTypography(): Typography =
        Typography(
            displayLarge = display,
            displayMedium = display,
            displaySmall = display,
            headlineLarge = headline,
            headlineMedium = headline,
            headlineSmall = headline,
            titleLarge = title,
            titleMedium = titleSmall,
            titleSmall = titleSmall,
            bodyLarge = body,
            bodyMedium = body,
            bodySmall = bodySmall,
            labelLarge = titleSmall,
            labelMedium = label,
            labelSmall = label,
        )

    companion object {
        private fun style(size: Int, lineHeight: Int, weight: FontWeight): TextStyle =
            TextStyle(
                fontFamily = FontFamily.Default,
                fontSize = size.sp,
                lineHeight = lineHeight.sp,
                fontWeight = weight,
            )
    }
}

/** 等宽数字特性：实时数字刷新时宽度不变，不抖动。 */
const val TNUM_FEATURE = "tnum"

/** 返回启用等宽数字（`tnum`）的样式。 */
fun TextStyle.tnum(): TextStyle = copy(fontFeatureSettings = TNUM_FEATURE)
