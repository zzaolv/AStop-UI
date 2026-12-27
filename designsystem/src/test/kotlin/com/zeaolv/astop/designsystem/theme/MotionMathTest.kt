package com.zeaolv.astop.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 动效时长换算：`ANIMATOR_DURATION_SCALE = 0` 时所有动效立即完成。 */
class MotionMathTest {
    @Test
    fun zeroScaleMakesEveryDurationZero() {
        for (base in listOf(Motion.FAST_MS, Motion.NORMAL_MS, Motion.SLOW_MS, 1_200)) {
            assertEquals(0, MotionMath.scaledDuration(base, 0f))
        }
    }

    @Test
    fun negativeScaleIsTreatedAsZero() {
        assertEquals(0, MotionMath.scaledDuration(200, -1f))
    }

    @Test
    fun nonZeroScaleKeepsBaseDurationBecauseComposeScalesItself() {
        assertEquals(100, MotionMath.scaledDuration(100, 1f))
        assertEquals(100, MotionMath.scaledDuration(100, 0.5f))
        assertEquals(100, MotionMath.scaledDuration(100, 10f))
    }

    @Test
    fun reducedMotionOnlyWhenScaleIsZero() {
        assertTrue(MotionMath.isReducedMotion(0f))
        assertFalse(MotionMath.isReducedMotion(0.5f))
        assertFalse(MotionMath.isReducedMotion(1f))
    }

    @Test
    fun motionTokensMatchSpec() {
        val m = Motion(1f)
        assertEquals(160, m.fastMillis)
        assertEquals(260, m.normalMillis)
        assertEquals(420, m.slowMillis)
        assertFalse(m.reduced)
    }

    @Test
    fun motionTokensCollapseWhenAnimationsAreOff() {
        val m = Motion(0f)
        assertEquals(0, m.fastMillis)
        assertEquals(0, m.normalMillis)
        assertEquals(0, m.slowMillis)
        assertTrue(m.reduced)
    }
}
