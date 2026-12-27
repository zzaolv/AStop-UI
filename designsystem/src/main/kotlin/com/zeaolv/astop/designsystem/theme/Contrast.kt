package com.zeaolv.astop.designsystem.theme

import kotlin.math.pow

/** WCAG 对比度计算，用 0xAARRGGBB 的 `Int` 做纯 Kotlin 运算，便于 JVM 单元测试。 */
object Contrast {
    /** WCAG AA 正文对比度下限。 */
    const val AA_TEXT = 4.5

    /** WCAG AA 大字 / 图形对比度下限。 */
    const val AA_LARGE = 3.0

    /** sRGB 相对亮度（WCAG 2.x 定义），忽略 alpha。 */
    fun luminance(argb: Int): Double {
        fun channel(v: Int): Double {
            val c = v / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    /** 两个不透明颜色的对比度，范围 1..21。 */
    fun ratio(foreground: Int, background: Int): Double {
        val a = luminance(foreground)
        val b = luminance(background)
        val lighter = maxOf(a, b)
        val darker = minOf(a, b)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /** 把 [overlay]（带 [alpha]，0..1）叠加到不透明的 [base] 上，返回不透明结果。 */
    fun composite(overlay: Int, alpha: Float, base: Int): Int {
        fun mix(shift: Int): Int {
            val o = (overlay shr shift) and 0xFF
            val b = (base shr shift) and 0xFF
            return (o * alpha + b * (1f - alpha)).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    /**
     * 玻璃表面上文字的最坏对比度：[surface] 以 [tintAlpha] 分别叠在纯黑与纯白上，取 [text] 与两者对比度的较小值。 着色满足下限，则无论壁纸多亮多暗文字都可读。
     */
    fun worstCaseOnGlass(text: Int, surface: Int, tintAlpha: Float): Double {
        val overBlack = composite(surface, tintAlpha, 0xFF000000.toInt())
        val overWhite = composite(surface, tintAlpha, 0xFFFFFFFF.toInt())
        return minOf(ratio(text, overBlack), ratio(text, overWhite))
    }

    /** 在白色与近黑之间选对比度更高的前景色，用于强调色上的文字。 */
    fun bestOnColor(background: Int): Int {
        val white = 0xFFFFFFFF.toInt()
        val dark = 0xFF101214.toInt()
        return if (ratio(white, background) >= ratio(dark, background)) white else dark
    }
}
