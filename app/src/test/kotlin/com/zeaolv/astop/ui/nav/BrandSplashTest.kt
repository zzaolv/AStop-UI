package com.zeaolv.astop.ui.nav

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.zeaolv.astop.designsystem.theme.AStopTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrandSplashTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun recreationDuringHoldDoesNotRestartSplash() {
        val restoration = StateRestorationTester(compose)
        compose.mainClock.autoAdvance = false
        var clicked = false
        restoration.setContent {
            AStopTheme {
                Box {
                    Box(Modifier.fillMaxSize().clickable { clicked = true })
                    BrandSplashOverlay(showMain = true)
                }
            }
        }
        compose.mainClock.advanceTimeBy(64)
        compose.onRoot().performTouchInput { click() }
        compose.runOnIdle { assertFalse(clicked) }
        // 恢复工具需要推进帧才能卸载并重新组合内容。
        compose.mainClock.autoAdvance = true
        restoration.emulateSavedInstanceStateRestore()
        assertTrue(compose.mainClock.currentTime < 650)
        compose.onRoot().performTouchInput { click() }
        compose.runOnIdle { assertTrue(clicked) }
    }
}
