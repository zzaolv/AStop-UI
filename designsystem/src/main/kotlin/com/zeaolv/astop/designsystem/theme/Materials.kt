package com.zeaolv.astop.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 透镜参数（`lens(refractionHeight, refractionAmount)`）。仅 Android 13+（API 33）可用。
 *
 * @param height 折射高度：从边缘向内产生折射的距离。
 * @param amount 折射量：边缘处的最大位移。
 * @param depthEffect 是否启用深度效果（边缘处内容被"压"进去）。
 * @param chromaticAberration 是否启用色散。
 */
@Immutable
data class LensSpec(
    val height: Dp,
    val amount: Dp,
    val depthEffect: Boolean = true,
    val chromaticAberration: Boolean = true,
)

/**
 * 一种卡片风格的材质参数。
 *
 * @param blur 模糊半径；0 表示不模糊。
 * @param lens 透镜参数；`null` 表示不用透镜。
 * @param vibrancy 是否先做提高饱和度的颜色滤镜。
 * @param tintAlpha 背景为流光 / 纯色（颜色可控）时，表面色着色的不透明度。
 * @param mediaTintAlpha 背景为图片 / 视频（内容不可控）时的着色不透明度，按纯黑 / 纯白最坏情况保证 AA。
 * @param highlightAlpha 边缘高光不透明度。
 * @param shadowAlpha 外阴影不透明度。
 * @param borderAlpha 发丝描边不透明度（液态玻璃靠高光，不画描边）。
 */
@Immutable
data class MaterialSpec(
    val blur: Dp,
    val lens: LensSpec?,
    val vibrancy: Boolean,
    val tintAlpha: Float,
    val mediaTintAlpha: Float,
    val highlightAlpha: Float,
    val shadowAlpha: Float,
    val borderAlpha: Float,
)

/** 着色不透明度常量（纯数值，便于单元测试校验最坏对比度）。`*_MEDIA` 用于图片 / 视频背景。 */
object GlassTint {
    const val LIGHT_LIQUID = 0.45f
    const val LIGHT_LIQUID_MEDIA = 0.66f
    const val DARK_LIQUID = 0.41f
    const val DARK_LIQUID_MEDIA = 0.73f

    const val LIGHT_GLASS = 0.60f
    const val LIGHT_GLASS_MEDIA = 0.74f
    const val DARK_GLASS = 0.55f
    const val DARK_GLASS_MEDIA = 0.80f
}

/** 材质令牌：每种卡片风格一组取值，随深浅色变化，`remember` 缓存。 */
@Immutable
class Materials
internal constructor(
    /** 液态玻璃：vibrancy + 模糊 + 透镜 + 高光 + 阴影。 */
    val liquidGlass: MaterialSpec,
    /** 玻璃：vibrancy + 模糊 + 弱高光 + 描边。 */
    val glass: MaterialSpec,
    /** Material：不取样，只有不透明表面 + 描边 + 轻阴影。 */
    val material: MaterialSpec,
) {
    fun of(style: CardStyle): MaterialSpec =
        when (style) {
            CardStyle.LiquidGlass -> liquidGlass
            CardStyle.Glass -> glass
            CardStyle.Material -> material
        }

    companion object {
        /**
         * @param liquidStrength 液态效果强度 0..2（1 为默认），只缩放液态玻璃的模糊半径、透镜高度与折射量、 边缘高光；着色（可读性）与阴影不变。0
         *   时接近普通半透明表面。
         */
        fun forTheme(dark: Boolean, liquidStrength: Float = 1f): Materials {
            val k =
                liquidStrength.coerceIn(AppearanceLimits.LIQUID_MIN, AppearanceLimits.LIQUID_MAX)
            val liquidLens =
                if (k <= 0.01f) {
                    null
                } else {
                    LensSpec(
                        height = (16f * k).coerceAtMost(LENS_MAX_HEIGHT_DP).dp,
                        amount = (28f * k).coerceAtMost(LENS_MAX_AMOUNT_DP).dp,
                    )
                }
            val baseHighlight = if (dark) 0.38f else 0.70f
            return Materials(
                liquidGlass =
                    MaterialSpec(
                        blur = (6f * k).dp,
                        lens = liquidLens,
                        vibrancy = true,
                        tintAlpha = if (dark) GlassTint.DARK_LIQUID else GlassTint.LIGHT_LIQUID,
                        mediaTintAlpha =
                            if (dark) GlassTint.DARK_LIQUID_MEDIA else GlassTint.LIGHT_LIQUID_MEDIA,
                        highlightAlpha = (baseHighlight * k).coerceAtMost(MAX_HIGHLIGHT_ALPHA),
                        shadowAlpha = if (dark) 0.32f else 0.10f,
                        borderAlpha = 0f,
                    ),
                glass =
                    MaterialSpec(
                        blur = 18.dp,
                        lens = null,
                        vibrancy = true,
                        tintAlpha = if (dark) GlassTint.DARK_GLASS else GlassTint.LIGHT_GLASS,
                        mediaTintAlpha =
                            if (dark) GlassTint.DARK_GLASS_MEDIA else GlassTint.LIGHT_GLASS_MEDIA,
                        highlightAlpha = if (dark) 0.25f else 0.45f,
                        shadowAlpha = if (dark) 0.28f else 0.08f,
                        borderAlpha = if (dark) 0.10f else 0.55f,
                    ),
                material =
                    MaterialSpec(
                        blur = 0.dp,
                        lens = null,
                        vibrancy = false,
                        tintAlpha = 1f,
                        mediaTintAlpha = 1f,
                        highlightAlpha = 0f,
                        shadowAlpha = if (dark) 0.24f else 0.06f,
                        borderAlpha = if (dark) 0.08f else 0.35f,
                    ),
            )
        }

        private const val LENS_MAX_HEIGHT_DP = 26f
        private const val LENS_MAX_AMOUNT_DP = 48f
        private const val MAX_HIGHLIGHT_ALPHA = 0.95f
    }
}
