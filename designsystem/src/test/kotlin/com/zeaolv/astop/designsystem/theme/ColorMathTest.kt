package com.zeaolv.astop.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 颜色换算（取色器与自定义强调色推导）。 */
class ColorMathTest {
    @Test
    fun hsvRoundTripsPrimaryColors() {
        listOf(0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFF2563D8, 0xFF808080, 0xFF000000).forEach {
            val argb = it.toInt()
            val hsv = ColorMath.argbToHsv(argb)
            assertEquals(argb, ColorMath.hsvToArgb(hsv.h, hsv.s, hsv.v))
        }
    }

    @Test
    fun hsvKnownValues() {
        assertEquals(0xFFFF0000.toInt(), ColorMath.hsvToArgb(0f, 1f, 1f))
        assertEquals(0xFF00FF00.toInt(), ColorMath.hsvToArgb(120f, 1f, 1f))
        assertEquals(0xFF0000FF.toInt(), ColorMath.hsvToArgb(240f, 1f, 1f))
        assertEquals(0xFFFFFFFF.toInt(), ColorMath.hsvToArgb(200f, 0f, 1f))
        assertEquals(120f, ColorMath.argbToHsv(0xFF00FF00.toInt()).h, 0.01f)
    }

    @Test
    fun hsvWrapsAndClamps() {
        assertEquals(ColorMath.hsvToArgb(0f, 1f, 1f), ColorMath.hsvToArgb(360f, 1f, 1f))
        assertEquals(ColorMath.hsvToArgb(350f, 1f, 1f), ColorMath.hsvToArgb(-10f, 1f, 1f))
        assertEquals(ColorMath.hsvToArgb(10f, 1f, 1f), ColorMath.hsvToArgb(10f, 5f, 2f))
    }

    @Test
    fun parseHexAcceptsCommonForms() {
        assertEquals(0xFF2563D8.toInt(), ColorMath.parseHex("2563D8"))
        assertEquals(0xFF2563D8.toInt(), ColorMath.parseHex("#2563d8"))
        assertEquals(0xFF2563D8.toInt(), ColorMath.parseHex("  #2563D8 "))
        // 8 位 AARRGGBB：丢弃 alpha
        assertEquals(0xFF2563D8.toInt(), ColorMath.parseHex("802563D8"))
    }

    @Test
    fun parseHexRejectsInvalid() {
        assertNull(ColorMath.parseHex(""))
        assertNull(ColorMath.parseHex("#"))
        assertNull(ColorMath.parseHex("FFF"))
        assertNull(ColorMath.parseHex("2563D"))
        assertNull(ColorMath.parseHex("GGGGGG"))
        assertNull(ColorMath.parseHex("2563D8F"))
    }

    @Test
    fun formatHexIsUpperSixDigits() {
        assertEquals("2563D8", ColorMath.formatHex(0xFF2563D8.toInt()))
        assertEquals("00000F", ColorMath.formatHex(0xFF00000F.toInt()))
        assertEquals(
            "2563D8",
            ColorMath.parseHex(ColorMath.formatHex(0xFF2563D8.toInt()))?.let {
                ColorMath.formatHex(it)
            },
        )
    }

    @Test
    fun customAccentMeetsContrastForAnySeed() {
        val seeds =
            listOf(
                0xFFFFFF00,
                0xFFFFFFFF,
                0xFF000000,
                0xFF00FFFF,
                0xFFFF0000,
                0xFF39FF14,
                0xFF808080,
                0xFF2563D8,
                0xFFFFE0F0,
            )
        seeds.forEach {
            val seed = it.toInt()
            val light = ColorMath.customAccentPrimary(seed, dark = false)
            assertTrue(
                "light ${ColorMath.formatHex(seed)}",
                Contrast.ratio(0xFFFFFFFF.toInt(), light) >= Contrast.AA_TEXT,
            )
            val dark = ColorMath.customAccentPrimary(seed, dark = true)
            assertTrue(
                "dark ${ColorMath.formatHex(seed)}",
                Contrast.ratio(Contrast.bestOnColor(dark), dark) >= Contrast.AA_TEXT,
            )
        }
    }

    @Test
    fun customAccentKeepsHueAndAlreadyAccessibleLightSeed() {
        val seed = 0xFF2563D8.toInt()
        assertEquals(seed, ColorMath.customAccentPrimary(seed, dark = false))
        val dark = ColorMath.customAccentPrimary(seed, dark = true)
        assertEquals(ColorMath.argbToHsv(seed).h, ColorMath.argbToHsv(dark).h, 2f)
    }
}
