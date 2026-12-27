package com.zeaolv.astop.designsystem.theme

import kotlin.math.abs

/** 颜色换算（纯 `Int` / `Float` 运算，便于 JVM 单元测试），用于自定义主题色取色器与强调色推导。 */
object ColorMath {
    /** HSV 颜色：[h] 0..360，[s] 与 [v] 0..1。 */
    data class Hsv(val h: Float, val s: Float, val v: Float)

    /** HSV 转不透明 0xFFRRGGBB，超出范围的输入夹取（色相取模）。 */
    fun hsvToArgb(h: Float, s: Float, v: Float): Int {
        val hue = ((h % 360f) + 360f) % 360f
        val sat = s.coerceIn(0f, 1f)
        val value = v.coerceIn(0f, 1f)
        val c = value * sat
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = value - c
        val (r, g, b) =
            when {
                hue < 60f -> Triple(c, x, 0f)
                hue < 120f -> Triple(x, c, 0f)
                hue < 180f -> Triple(0f, c, x)
                hue < 240f -> Triple(0f, x, c)
                hue < 300f -> Triple(x, 0f, c)
                else -> Triple(c, 0f, x)
            }
        fun ch(f: Float): Int = ((f + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }

    /** ARGB（忽略 alpha）转 HSV，灰色的色相为 0。 */
    fun argbToHsv(argb: Int): Hsv {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        var hue =
            when {
                delta == 0f -> 0f
                max == r -> 60f * (((g - b) / delta) % 6f)
                max == g -> 60f * ((b - r) / delta + 2f)
                else -> 60f * ((r - g) / delta + 4f)
            }
        if (hue < 0f) hue += 360f
        return Hsv(hue, if (max == 0f) 0f else delta / max, max)
    }

    /** 解析 `RRGGBB` / `AARRGGBB`（可带 `#`，大小写不限，忽略两端空白），返回丢弃 alpha 的 0xFFRRGGBB；不合法返回 `null`。 */
    fun parseHex(text: String): Int? {
        val t = text.trim().removePrefix("#")
        if (t.length != 6 && t.length != 8) return null
        if (!t.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val rgb = t.takeLast(6).toInt(16)
        return (0xFF shl 24) or rgb
    }

    /** 格式化为 6 位大写十六进制（无 `#`，忽略 alpha）。 */
    fun formatHex(argb: Int): String = "%06X".format(argb and 0xFFFFFF)

    /**
     * 自定义种子色推导强调色主色（对比度约定同预设色板），返回不透明 ARGB。
     * - 浅色：保持色相与饱和度，压低明度直到与白字对比度 ≥ [Contrast.AA_TEXT]；
     * - 深色：饱和度不超过 0.55、明度不低于 0.85（与预设深色变体同样柔和），再提亮直到与 [Contrast.bestOnColor] 的对比度 ≥
     *   [Contrast.AA_TEXT]。
     */
    fun customAccentPrimary(seed: Int, dark: Boolean): Int {
        val hsv = argbToHsv(seed)
        if (dark) {
            val s = minOf(hsv.s, DARK_MAX_SATURATION)
            var v = maxOf(hsv.v, DARK_MIN_VALUE)
            var color = hsvToArgb(hsv.h, s, v)
            var guard = 0
            while (guard++ < MAX_STEPS && !onColorOk(color) && v < 1f) {
                v = minOf(1f, v + STEP)
                color = hsvToArgb(hsv.h, s, v)
            }
            return color
        }
        val white = 0xFFFFFFFF.toInt()
        var v = hsv.v
        var color = hsvToArgb(hsv.h, hsv.s, v)
        var guard = 0
        while (guard++ < MAX_STEPS && Contrast.ratio(white, color) < Contrast.AA_TEXT && v > 0f) {
            v = maxOf(0f, v - STEP)
            color = hsvToArgb(hsv.h, hsv.s, v)
        }
        return color
    }

    private fun onColorOk(color: Int): Boolean =
        Contrast.ratio(Contrast.bestOnColor(color), color) >= Contrast.AA_TEXT

    private const val DARK_MAX_SATURATION = 0.55f
    private const val DARK_MIN_VALUE = 0.85f
    private const val STEP = 0.02f
    private const val MAX_STEPS = 64
}
