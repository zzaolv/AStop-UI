package com.zeaolv.astop.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 对比度辅助函数与配色的 WCAG AA 校验。 */
class ContrastTest {
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()

    private data class Scheme(
        val name: String,
        val surface: Int,
        val containerLow: Int,
        val onSurface: Int,
        val onSurfaceVariant: Int,
        val background: Int,
        val dark: Boolean,
        val semantic: List<Int>,
        /** 颜色可控背景（流光 / 纯色）上的着色不透明度。 */
        val tintAlphas: List<Float>,
        /** 图片 / 视频背景上的着色不透明度。 */
        val mediaAlphas: List<Float>,
    )

    private val schemes =
        listOf(
            Scheme(
                "light",
                Palette.LIGHT_SURFACE,
                Palette.LIGHT_CONTAINER_LOW,
                Palette.LIGHT_ON_SURFACE,
                Palette.LIGHT_ON_SURFACE_VARIANT,
                Palette.LIGHT_BACKGROUND,
                false,
                listOf(
                    Palette.LIGHT_SUCCESS,
                    Palette.LIGHT_WARNING,
                    Palette.LIGHT_DANGER,
                    Palette.LIGHT_INFO,
                    Palette.LIGHT_FROZEN,
                ),
                listOf(GlassTint.LIGHT_LIQUID, GlassTint.LIGHT_GLASS),
                listOf(GlassTint.LIGHT_LIQUID_MEDIA, GlassTint.LIGHT_GLASS_MEDIA),
            ),
            Scheme(
                "dark",
                Palette.DARK_SURFACE,
                Palette.DARK_CONTAINER_LOW,
                Palette.DARK_ON_SURFACE,
                Palette.DARK_ON_SURFACE_VARIANT,
                Palette.DARK_BACKGROUND,
                true,
                listOf(
                    Palette.DARK_SUCCESS,
                    Palette.DARK_WARNING,
                    Palette.DARK_DANGER,
                    Palette.DARK_INFO,
                    Palette.DARK_FROZEN,
                ),
                listOf(GlassTint.DARK_LIQUID, GlassTint.DARK_GLASS),
                listOf(GlassTint.DARK_LIQUID_MEDIA, GlassTint.DARK_GLASS_MEDIA),
            ),
            Scheme(
                "pureBlack",
                Palette.BLACK_SURFACE,
                Palette.BLACK_CONTAINER_LOW,
                Palette.DARK_ON_SURFACE,
                Palette.DARK_ON_SURFACE_VARIANT,
                Palette.BLACK_BACKGROUND,
                true,
                listOf(
                    Palette.DARK_SUCCESS,
                    Palette.DARK_WARNING,
                    Palette.DARK_DANGER,
                    Palette.DARK_INFO,
                    Palette.DARK_FROZEN,
                ),
                listOf(GlassTint.DARK_LIQUID, GlassTint.DARK_GLASS),
                listOf(GlassTint.DARK_LIQUID_MEDIA, GlassTint.DARK_GLASS_MEDIA),
            ),
        )

    @Test
    fun blackOnWhiteIs21() {
        assertEquals(21.0, Contrast.ratio(black, white), 0.001)
        assertEquals(21.0, Contrast.ratio(white, black), 0.001)
    }

    @Test
    fun sameColorIs1() {
        assertEquals(1.0, Contrast.ratio(0xFF336699.toInt(), 0xFF336699.toInt()), 1e-9)
    }

    @Test
    fun luminanceOfPrimaries() {
        assertEquals(0.0, Contrast.luminance(black), 1e-9)
        assertEquals(1.0, Contrast.luminance(white), 1e-9)
        assertEquals(0.2126, Contrast.luminance(0xFFFF0000.toInt()), 1e-4)
    }

    @Test
    fun compositeBlendsByAlpha() {
        assertEquals(0x7F7F7F, Contrast.composite(white, 0.5f, black) and 0xFFFFFF)
        assertEquals(white, Contrast.composite(white, 1f, black))
        assertEquals(black, Contrast.composite(white, 0f, black))
    }

    @Test
    fun bestOnColorPicksReadableForeground() {
        assertEquals(white, Contrast.bestOnColor(0xFF1B3A8C.toInt()))
        val yellow = 0xFFFFE08A.toInt()
        assertTrue(Contrast.ratio(Contrast.bestOnColor(yellow), yellow) > 4.5)
    }

    @Test
    fun bodyTextMeetsAaOnSurfaces() {
        for (s in schemes) {
            for (bg in listOf(s.surface, s.containerLow)) {
                val ratio = Contrast.ratio(s.onSurface, bg)
                assertTrue("${s.name} onSurface", ratio >= Contrast.AA_TEXT)
                assertTrue(
                    "${s.name} onSurfaceVariant",
                    Contrast.ratio(s.onSurfaceVariant, bg) >= Contrast.AA_TEXT,
                )
            }
        }
    }

    @Test
    fun semanticBadgeTextMeetsAaOnItsTint() {
        val alpha = AStopColors.SEMANTIC_TINT_ALPHA
        for (s in schemes) {
            for (bg in listOf(s.surface, s.containerLow)) {
                for (color in s.semantic) {
                    val tinted = Contrast.composite(color, alpha, bg)
                    val ratio = Contrast.ratio(color, tinted)
                    assertTrue("${s.name} #${color.toUInt().toString(16)} = $ratio", ratio >= 4.5)
                }
            }
        }
    }

    /** 图片 / 视频背景：表面色按 media alpha 叠在纯黑 / 纯白上的最坏对比度。 */
    @Test
    fun mediaTintKeepsTextReadableOnAnyBackdrop() {
        for (s in schemes) {
            for (alpha in s.mediaAlphas) {
                val text = Contrast.worstCaseOnGlass(s.onSurface, s.surface, alpha)
                val variant =
                    Contrast.worstCaseOnGlass(Palette.mediaVariant(s.dark), s.surface, alpha)
                assertTrue("${s.name} media text @$alpha = $text", text >= Contrast.AA_TEXT)
                assertTrue(
                    "${s.name} media variant @$alpha = $variant",
                    variant >= Contrast.AA_TEXT,
                )
            }
        }
    }

    /** 流光背景：按 `buildAStopColors` 的方法算出各预设强调色的 3 个光斑，叠到背景色上（三斑重叠的最坏点）再叠表面色，校验文字对比度。 */
    @Test
    fun ambientTintKeepsTextReadableOnWorstOverlap() {
        for (s in schemes) {
            val spotAlphas =
                if (s.dark) {
                    listOf(
                        Palette.AMBIENT_A_ALPHA_DARK,
                        Palette.AMBIENT_B_ALPHA_DARK,
                        Palette.AMBIENT_C_ALPHA_DARK,
                    )
                } else {
                    listOf(
                        Palette.AMBIENT_A_ALPHA_LIGHT,
                        Palette.AMBIENT_B_ALPHA_LIGHT,
                        Palette.AMBIENT_C_ALPHA_LIGHT,
                    )
                }
            for (preset in AccentPresets.all) {
                val primary = if (s.dark) preset.darkPrimary else preset.lightPrimary
                val spots =
                    listOf(
                        primary,
                        shiftHueArgb(primary, Palette.AMBIENT_B_HUE),
                        shiftHueArgb(primary, Palette.AMBIENT_C_HUE),
                    )
                var base = s.background
                for (i in spots.indices) base = Contrast.composite(spots[i], spotAlphas[i], base)
                for (alpha in s.tintAlphas) {
                    val glass = Contrast.composite(s.surface, alpha, base)
                    val text = Contrast.ratio(s.onSurface, glass)
                    val variant = Contrast.ratio(s.onSurfaceVariant, glass)
                    val tag = "${s.name} ${preset.id} @$alpha"
                    assertTrue("$tag onSurface = $text", text >= Contrast.AA_TEXT)
                    assertTrue("$tag onSurfaceVariant = $variant", variant >= Contrast.AA_TEXT)
                }
            }
        }
    }

    @Test
    fun shiftHueRotatesAndKeepsAlpha() {
        // 纯红 +120° = 纯绿，−120° = 纯蓝
        assertEquals(0xFF00FF00.toInt(), shiftHueArgb(0xFFFF0000.toInt(), 120f))
        assertEquals(0xFF0000FF.toInt(), shiftHueArgb(0xFFFF0000.toInt(), -120f))
        assertEquals(0x80FF0000.toInt(), shiftHueArgb(0x80FF0000.toInt(), 360f))
        // 灰色不受影响
        assertEquals(0xFF808080.toInt(), shiftHueArgb(0xFF808080.toInt(), 55f))
    }

    @Test
    fun accentPresetsMeetAa() {
        for (p in AccentPresets.all) {
            assertTrue("${p.id} light", Contrast.ratio(white, p.lightPrimary) >= 4.5)
            val onDark = Contrast.bestOnColor(p.darkPrimary)
            assertTrue("${p.id} dark", Contrast.ratio(onDark, p.darkPrimary) >= 4.5)
        }
    }

    @Test
    fun dangerButtonTextMeetsAa() {
        for (danger in listOf(Palette.LIGHT_DANGER, Palette.DARK_DANGER)) {
            assertTrue(Contrast.ratio(Contrast.bestOnColor(danger), danger) >= 4.5)
        }
    }

    @Test
    fun presetLookupFallsBackToDefault() {
        assertEquals(AccentPresets.DEFAULT_ID, AccentPresets.find("no-such-id").id)
        assertTrue(AccentPresets.all.size in 4..6)
    }
}
