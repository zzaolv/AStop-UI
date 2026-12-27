package com.zeaolv.astop.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 液态效果强度对材质参数的缩放。 */
class MaterialsStrengthTest {
    @Test
    fun defaultStrengthKeepsOriginalValues() {
        val m = Materials.forTheme(dark = false)
        val g = m.liquidGlass
        assertEquals(6f, g.blur.value, 0.001f)
        assertEquals(16f, g.lens!!.height.value, 0.001f)
        assertEquals(28f, g.lens!!.amount.value, 0.001f)
        assertEquals(0.70f, g.highlightAlpha, 0.001f)
    }

    @Test
    fun zeroStrengthIsPlainTranslucentSurface() {
        val g = Materials.forTheme(dark = true, liquidStrength = 0f).liquidGlass
        assertEquals(0f, g.blur.value, 0.001f)
        assertNull(g.lens)
        assertEquals(0f, g.highlightAlpha, 0.001f)
        // 可读性着色不随强度变化
        assertEquals(GlassTint.DARK_LIQUID, g.tintAlpha, 0f)
    }

    @Test
    fun strengthScalesMonotonicallyAndStaysBounded() {
        val low = Materials.forTheme(dark = false, liquidStrength = 0.5f).liquidGlass
        val high = Materials.forTheme(dark = false, liquidStrength = 2f).liquidGlass
        assertNotNull(low.lens)
        assertTrue(high.blur.value > low.blur.value)
        assertTrue(high.lens!!.amount.value > low.lens!!.amount.value)
        assertTrue(high.highlightAlpha > low.highlightAlpha)
        assertTrue(high.highlightAlpha <= 0.95f)
        assertTrue(high.lens!!.height.value <= 26f)
        assertTrue(high.lens!!.amount.value <= 48f)
    }

    @Test
    fun outOfRangeStrengthIsClamped() {
        val over = Materials.forTheme(dark = false, liquidStrength = 9f).liquidGlass
        val max = Materials.forTheme(dark = false, liquidStrength = 2f).liquidGlass
        assertEquals(max, over)
        assertEquals(
            Materials.forTheme(dark = false, liquidStrength = 0f).liquidGlass,
            Materials.forTheme(dark = false, liquidStrength = -3f).liquidGlass,
        )
    }

    @Test
    fun otherStylesIgnoreStrength() {
        val a = Materials.forTheme(dark = false, liquidStrength = 0f)
        val b = Materials.forTheme(dark = false, liquidStrength = 2f)
        assertEquals(a.glass, b.glass)
        assertEquals(a.material, b.material)
    }
}
