package com.zeaolv.astop.designsystem.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.kyant.shapes.UnevenRoundedRectangle

/** 间距令牌：基准 4 dp 网格，结合黄金比例（16 : 10）控制卡片内外留白。 */
object Spacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 24.dp
    val Xxl = 32.dp

    /** 页面左右边距。 */
    val PageHorizontal = 16.dp

    /** 卡片内边距（兼容旧调用的等距值）。 */
    val CardPadding = 16.dp

    /** 标准卡片水平 / 竖直内边距（16 / 1.618 ≈ 10）。 */
    val CardPaddingHorizontal = 16.dp
    val CardPaddingVertical = 10.dp

    /** 紧凑卡片水平 / 竖直内边距（内存管理 / ZRAM / 应用详情）。 */
    val CardPaddingCompactHorizontal = 14.dp
    val CardPaddingCompactVertical = 8.dp

    /** 卡片之间的标准间距。 */
    val CardGap = 10.dp

    /** 高密度页面的卡片间距。 */
    val CardGapCompact = 8.dp
}

/**
 * 圆角令牌：普通圆弧圆角的分层形状，来自 `com.kyant.shapes`。
 *
 * 不用该库默认的连续曲率（squircle）：它的轮廓是任意路径，GPU 无法直接裁剪，每帧都要在 CPU 上画遮罩再上传。
 *
 * | 令牌           | 值           | 用途                     |
 * |--------------|-------------|------------------------|
 * | [extraSmall] | 6 dp        | 徽章内元素、迷你标签             |
 * | [small]      | 10 dp       | 图标底块、内嵌面板、复选框          |
 * | [medium]     | 12 dp       | 选择弹框、输入框、小卡片、按钮内角      |
 * | [header]     | 14 dp       | 分组折叠条（如「运行中」「缓存中」）、条形卡 |
 * | [card]       | 16 dp       | 标准内容卡片                 |
 * | [hero]       | 20 dp       | 视觉 Hero 大卡（检查更新 / 关于等） |
 * | [sheetTop]   | 24 dp（仅上两角） | 底部弹层                   |
 * | [dialog]     | 24 dp（四角）   | 对话框                    |
 * | [full]       | 胶囊          | 胶囊按钮、徽章、底栏、分段、搜索框      |
 *
 * 液态玻璃透镜要求圆角形状（`RoundedRectangularShape`），所以卡片与浮层只用这里的形状；其他半径用 [rounded]。
 */
object Radii {
    /** 分段卡片组内侧圆角。 */
    val Xxs = 4.dp
    val Xs = 6.dp
    val Sm = 10.dp
    val Md = 12.dp

    /** 分组折叠头 / 紧凑条形卡片圆角。 */
    val Header = 14.dp

    /** 标准内容卡片圆角。 */
    val Lg = 16.dp

    /** 品牌 / 更新 Hero 大卡圆角。 */
    val Hero = 20.dp

    /** 底部弹层顶部 / 对话框圆角。 */
    val Sheet = 24.dp

    val extraSmall = rounded(Xs)
    val small = rounded(Sm)
    val medium = rounded(Md)
    val header = rounded(Header)
    val card = rounded(Lg)
    val hero = rounded(Hero)
    val sheetTop =
        UnevenRoundedRectangle(
            topStart = Sheet,
            topEnd = Sheet,
            bottomEnd = 0.dp,
            bottomStart = 0.dp,
            style = RoundedCornerStyle.Circular,
        )
    val dialog = rounded(Sheet)

    /** 分段卡片组的首张：上两角大圆角、下两角小圆角。 */
    val segmentTop =
        UnevenRoundedRectangle(
            topStart = Hero,
            topEnd = Hero,
            bottomEnd = Xxs,
            bottomStart = Xxs,
            style = RoundedCornerStyle.Circular,
        )

    /** 分段卡片组的末张：上两角小圆角、下两角大圆角。 */
    val segmentBottom =
        UnevenRoundedRectangle(
            topStart = Xxs,
            topEnd = Xxs,
            bottomEnd = Hero,
            bottomStart = Hero,
            style = RoundedCornerStyle.Circular,
        )

    /** 全圆（胶囊、徽章）。 */
    val full = Capsule(RoundedCornerStyle.Circular)

    /** 任意半径的圆角矩形。 */
    fun rounded(radius: Dp): RoundedRectangle =
        RoundedRectangle(radius, RoundedCornerStyle.Circular)

    /** 按尺寸等比缩放的图标圆角（用于应用图标等，默认 22% 边长）。 */
    fun icon(size: Dp): RoundedRectangle = rounded(size * 0.22f)
}

object Sizes {
    /** 最小触控尺寸。 */
    val MinTouch: Dp = 48.dp

    /** 紧凑键值行高度（高密度卡片内）。 */
    val RowCompact: Dp = 38.dp

    /** 单行列表行高度。 */
    val RowSingle: Dp = 52.dp

    /** 双行列表行高度。 */
    val RowDouble: Dp = 68.dp

    /** 常规 / 紧凑按钮的可见高度；占位仍为 [MinTouch]。 */
    val ButtonRegular: Dp = 40.dp
    val ButtonCompact: Dp = 32.dp

    /** 按钮可点区域比可见图形四周各多出的量。 */
    val ButtonTouchOutset: Dp = 8.dp

    val IconSmall: Dp = 16.dp
    val IconMedium: Dp = 20.dp
    val IconLarge: Dp = 24.dp

    val TopBarHeight: Dp = 56.dp
    val BottomBarHeight: Dp = 64.dp

    /** 内容列最大宽度（含页面左右边距）。 */
    val ContentMaxWidth: Dp = 640.dp

    /** 悬浮底栏最大宽度。 */
    val BottomBarMaxWidth: Dp = 420.dp
}
