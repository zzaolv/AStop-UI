package com.zeaolv.astop.designsystem.theme

import androidx.compose.runtime.Immutable

enum class ThemeMode {
    /** 跟随系统深浅色。 */
    System,
    Light,
    Dark,
}

enum class CardStyle {
    /** 液态玻璃（默认）：vibrancy + 模糊 + 透镜。 */
    LiquidGlass,

    /** 玻璃：vibrancy + 模糊，无透镜。 */
    Glass,

    /** Material：普通 Surface，不取样背景层。 */
    Material,
}

/** 状态文案风格；文案由 App 资源提供，设计系统只传递选择。 */
enum class StatusTextStyle {
    Standard,
    Playful,
}

/** 强调色来源。 */
@Immutable
sealed interface AccentSource {
    /** 动态取色（Android 12+）。 */
    data object Dynamic : AccentSource

    /** 预设色板，`id` 见 [AccentPresets]。未知 id 回退到默认预设。 */
    @Immutable data class Preset(val id: String = AccentPresets.DEFAULT_ID) : AccentSource

    /** 用户自选的种子色（不透明 ARGB）；浅 / 深色主色由 [ColorMath.customAccentPrimary] 推导。 */
    @Immutable data class Custom(val argb: Int) : AccentSource
}

/** 页面背景类型。图片 / 视频的 URI 用字符串保存，解码与播放由 App 负责。 */
@Immutable
sealed interface BackgroundType {
    /** 流光（默认）：底色上叠 3 个强调色静态径向光斑（`AStopColors.ambientA / B / C`），让取样层有内容可折射。 */
    data object Ambient : BackgroundType

    /** 纯色：绘制主题背景色。 */
    data object Solid : BackgroundType

    /**
     * 图片壁纸。
     *
     * @param uri 图片地址（content:// 等），由 App 解码。
     * @param opacity 不透明度 0..1。
     * @param blurDp 模糊半径（dp），0 为不模糊。
     */
    @Immutable
    data class Image(val uri: String, val opacity: Float = 1f, val blurDp: Float = 0f) :
        BackgroundType

    /** 视频背景，由 App 在 `AStopPage` 的背景插槽中接入播放器。 */
    @Immutable
    data class Video(val uri: String, val opacity: Float = 1f, val blurDp: Float = 0f) :
        BackgroundType
}

/** 液态效果强度的取值范围。 */
object AppearanceLimits {
    const val LIQUID_MIN = 0f
    const val LIQUID_MAX = 2f
    const val CARD_OPACITY_MIN = 0.1f
    const val CARD_OPACITY_MAX = 1f
}

/** 外观设置的不可变快照，颜色方案与材质参数只随它变化；持久化由 App 负责。 */
@Immutable
data class Appearance(
    val themeMode: ThemeMode = ThemeMode.System,
    /** 深色模式下使用纯黑背景（OLED）。 */
    val pureBlack: Boolean = false,
    val accent: AccentSource = AccentSource.Preset(),
    val cardStyle: CardStyle = CardStyle.LiquidGlass,
    val background: BackgroundType = BackgroundType.Ambient,
    val statusTextStyle: StatusTextStyle = StatusTextStyle.Standard,
    /** 液态效果强度 0..2（1 为默认）；只作用于液态玻璃的模糊、透镜与高光。 */
    val liquidStrength: Float = 1f,
    /** 卡片不透明度 0.1..1；只作用于 Material 卡片风格的表面。 */
    val cardOpacity: Float = 1f,
)
