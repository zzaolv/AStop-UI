package com.zeaolv.astop.ui.common

import androidx.compose.runtime.FloatState
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.zeaolv.astop.designsystem.theme.AStopTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AmbientClockTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun keepsRunningWhileVisible() {
        compose.mainClock.autoAdvance = false
        lateinit var first: FloatState
        lateinit var second: FloatState
        compose.setContent {
            AStopTheme {
                first = rememberAmbientSeconds()
                second = rememberAmbientSeconds(initial = 5f)
            }
        }
        compose.mainClock.advanceTimeBy(10_000)
        compose.runOnIdle {
            assertEquals(10f, first.floatValue, 0.2f)
            assertEquals(first.floatValue + 5f, second.floatValue, 0.001f)
        }
        compose.mainClock.advanceTimeBy(10_000)
        compose.runOnIdle { assertEquals(20f, first.floatValue, 0.2f) }
    }

    @Test
    fun stepsAreEvenOnCommonRefreshRates() {
        for ((hz, framesPerStep) in listOf(60 to 1, 90 to 1, 120 to 2, 144 to 2)) {
            var last = 0L
            val steps = ArrayList<Int>()
            for (i in 1..hz) {
                val frame = i * 1_000_000_000L / hz
                if (ambientStepDue(frame, last)) {
                    last = frame
                    steps += i
                }
            }
            assertTrue("$hz Hz", steps.zipWithNext().all { (a, b) -> b - a == framesPerStep })
        }
    }
}
