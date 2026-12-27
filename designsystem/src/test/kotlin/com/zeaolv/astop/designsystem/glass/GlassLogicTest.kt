package com.zeaolv.astop.designsystem.glass

import com.zeaolv.astop.designsystem.theme.CardStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 设备分级判定。 */
class GlassPerformanceEvaluatorTest {
    private fun frames(value: Double, count: Int = 120) = List(count) { value }

    @Test
    fun budgetFollowsRefreshRate() {
        assertEquals(8.333, GlassPerformanceEvaluator.budgetMs(120f), 0.01)
        assertEquals(11.111, GlassPerformanceEvaluator.budgetMs(90f), 0.01)
        assertEquals(16.667, GlassPerformanceEvaluator.budgetMs(60f), 0.01)
    }

    @Test
    fun invalidRefreshRateFallsBackTo60() {
        assertEquals(16.667, GlassPerformanceEvaluator.budgetMs(0f), 0.01)
        assertEquals(16.667, GlassPerformanceEvaluator.budgetMs(Float.NaN), 0.01)
    }

    @Test
    fun fastDeviceKeepsLiquidGlass() {
        val v = GlassPerformanceEvaluator.evaluate(frames(6.0), 120f)
        assertEquals(CardStyle.LiquidGlass, v.recommended)
        assertTrue(v.conclusive)
    }

    @Test
    fun exactlyOnBudgetKeepsLiquidGlass() {
        val budget = GlassPerformanceEvaluator.budgetMs(120f)
        val v = GlassPerformanceEvaluator.evaluate(frames(budget), 120f)
        assertEquals(CardStyle.LiquidGlass, v.recommended)
    }

    @Test
    fun slightlyOverBudgetSuggestsGlass() {
        val v = GlassPerformanceEvaluator.evaluate(frames(10.0), 120f)
        assertEquals(CardStyle.Glass, v.recommended)
        assertEquals(10.0, v.p90Ms, 1e-9)
    }

    @Test
    fun farOverBudgetSuggestsMaterial() {
        val v = GlassPerformanceEvaluator.evaluate(frames(25.0), 120f)
        assertEquals(CardStyle.Material, v.recommended)
    }

    @Test
    fun sameFramesAreJudgedAgainstActualRefreshRate() {
        val times = frames(10.0)
        assertEquals(CardStyle.Glass, GlassPerformanceEvaluator.evaluate(times, 120f).recommended)
        val at60 = GlassPerformanceEvaluator.evaluate(times, 60f)
        assertEquals(CardStyle.LiquidGlass, at60.recommended)
    }

    @Test
    fun p90IgnoresTheSlowestTenPercent() {
        // 90 帧 5 ms + 10 帧 40 ms：P90（最近秩）取第 90 个值，仍为 5 ms。
        val times = frames(5.0, 90) + frames(40.0, 10)
        assertEquals(5.0, GlassPerformanceEvaluator.percentile(times, 90.0), 1e-9)
        // 再多一帧慢帧，P90 就落到慢帧上。
        val worse = frames(5.0, 89) + frames(40.0, 11)
        assertEquals(40.0, GlassPerformanceEvaluator.percentile(worse, 90.0), 1e-9)
    }

    @Test
    fun warmUpFramesAreDropped() {
        // 前 10 帧很慢（着色器编译），之后正常：不应被降级。
        val times = frames(80.0, 10) + frames(6.0, 100)
        val v = GlassPerformanceEvaluator.evaluate(times, 120f)
        assertEquals(CardStyle.LiquidGlass, v.recommended)
        assertEquals(100, v.sampleCount)
    }

    @Test
    fun tooFewSamplesIsInconclusiveAndDoesNotDowngrade() {
        val v = GlassPerformanceEvaluator.evaluate(frames(50.0, 20), 120f)
        assertFalse(v.conclusive)
        assertEquals(CardStyle.LiquidGlass, v.recommended)
    }

    @Test
    fun emptyInputIsInconclusive() {
        val v = GlassPerformanceEvaluator.evaluate(emptyList(), 120f)
        assertFalse(v.conclusive)
        assertEquals(0.0, GlassPerformanceEvaluator.percentile(emptyList(), 90.0), 0.0)
    }
}

/** 滚动降级的时序逻辑：滚动期间降级，静止 150 ms 后恢复。 */
class ScrollDegradationMachineTest {
    private val delay = ScrollDegradationPolicy.RESTORE_DELAY_MS

    @Test
    fun defaultDelayIs150ms() {
        assertEquals(150L, delay)
    }

    @Test
    fun initiallyNotDegraded() {
        val m = ScrollDegradationMachine()
        assertFalse(m.isDegraded(0))
        assertNull(m.millisUntilRestore(0))
    }

    @Test
    fun degradedWhileScrolling() {
        val m = ScrollDegradationMachine()
        m.onScrollInProgress(true, 1_000)
        assertTrue(m.isDegraded(1_000))
        assertTrue(m.isDegraded(60_000)) // 滚动不结束就一直降级
        assertNull(m.millisUntilRestore(1_000))
    }

    @Test
    fun stillDegradedUntil150msAfterStop() {
        val m = ScrollDegradationMachine()
        m.onScrollInProgress(true, 1_000)
        m.onScrollInProgress(false, 2_000)
        assertTrue(m.isDegraded(2_000))
        assertTrue(m.isDegraded(2_149))
        assertEquals(150L, m.millisUntilRestore(2_000))
        assertEquals(1L, m.millisUntilRestore(2_149))
    }

    @Test
    fun restoredAt150msAfterStop() {
        val m = ScrollDegradationMachine()
        m.onScrollInProgress(true, 1_000)
        m.onScrollInProgress(false, 2_000)
        assertFalse(m.isDegraded(2_150))
        assertFalse(m.isDegraded(5_000))
        assertNull(m.millisUntilRestore(2_150))
    }

    @Test
    fun scrollingAgainDuringRestoreWindowCancelsRestore() {
        val m = ScrollDegradationMachine()
        m.onScrollInProgress(true, 1_000)
        m.onScrollInProgress(false, 2_000)
        m.onScrollInProgress(true, 2_100) // 惯性刚停又被拖动
        assertTrue(m.isDegraded(2_300))
        assertNull(m.millisUntilRestore(2_300))
        m.onScrollInProgress(false, 2_400)
        assertTrue(m.isDegraded(2_549))
        assertFalse(m.isDegraded(2_550))
    }

    @Test
    fun repeatedStopReportsDoNotExtendTheWindow() {
        val m = ScrollDegradationMachine()
        m.onScrollInProgress(true, 0)
        m.onScrollInProgress(false, 100)
        m.onScrollInProgress(false, 200) // 重复的"未滚动"不应重置计时
        assertFalse(m.isDegraded(250))
    }

    @Test
    fun customDelayIsHonoured() {
        val m = ScrollDegradationMachine(restoreDelayMs = 300)
        m.onScrollInProgress(true, 0)
        m.onScrollInProgress(false, 0)
        assertTrue(m.isDegraded(299))
        assertFalse(m.isDegraded(300))
    }

    @Test
    fun blurIsHalvedWhileDegraded() {
        assertEquals(0.5f, ScrollDegradationPolicy.BLUR_FACTOR, 0f)
    }
}

/** 风格回退与设备能力。 */
class GlassCapabilitiesTest {
    @Test
    fun lensNeedsApi33() {
        assertFalse(GlassCapabilities.lensSupported(31))
        assertFalse(GlassCapabilities.lensSupported(32))
        assertTrue(GlassCapabilities.lensSupported(33))
        assertTrue(GlassCapabilities.lensSupported(36))
    }

    @Test
    fun liquidGlassUsesLensOnlyOnApi33Plus() {
        assertEquals(
            GlassPlan(CardStyle.LiquidGlass, lens = false),
            GlassCapabilities.plan(CardStyle.LiquidGlass, 31, hasBackdrop = true),
        )
        assertEquals(
            GlassPlan(CardStyle.LiquidGlass, lens = true),
            GlassCapabilities.plan(CardStyle.LiquidGlass, 34, hasBackdrop = true),
        )
    }

    @Test
    fun glassNeverUsesLens() {
        assertEquals(
            GlassPlan(CardStyle.Glass, lens = false),
            GlassCapabilities.plan(CardStyle.Glass, 36, hasBackdrop = true),
        )
    }

    @Test
    fun oversizedSurfaceDoesNotFitLayer() {
        assertTrue(GlassCapabilities.fitsLayer(1080, 2400))
        assertFalse(GlassCapabilities.fitsLayer(1080, 8192))
        assertFalse(GlassCapabilities.fitsLayer(1080, 40_000))
    }

    @Test
    fun materialAndMissingBackdropFallBackToMaterial() {
        val material = GlassPlan(CardStyle.Material, lens = false)
        assertEquals(material, GlassCapabilities.plan(CardStyle.Material, 36, hasBackdrop = true))
        val liquid = GlassCapabilities.plan(CardStyle.LiquidGlass, 36, hasBackdrop = false)
        assertEquals(material, liquid)
        assertEquals(material, GlassCapabilities.plan(CardStyle.Glass, 36, hasBackdrop = false))
    }
}
