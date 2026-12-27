package com.zeaolv.astop.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.glass.GlassChromeLayer
import com.zeaolv.astop.designsystem.glass.ScrollDegradationTracker
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Appearance
import com.zeaolv.astop.designsystem.theme.BackgroundType
import com.zeaolv.astop.designsystem.theme.CardStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 滑动与停止时玻璃的外观要一致，不能在停下后跳变。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
class ScrollGlassTest {
    @get:Rule val compose = createComposeRule()

    /** 同一画面在静止时与滑动中相差的像素数。 */
    private fun changedPixels(content: @Composable () -> Unit): Int {
        var scrolling by mutableStateOf(false)
        compose.setContent {
            AStopTheme(
                Appearance(cardStyle = CardStyle.LiquidGlass, background = BackgroundType.Solid)
            ) {
                AppPage {
                    ScrollDegradationTracker { scrolling }
                    Box(Modifier.size(120.dp).testTag("glass")) { content() }
                }
            }
        }
        compose.waitForIdle()
        val still = compose.onNodeWithTag("glass").captureToImage().toPixelMap()
        scrolling = true
        compose.waitForIdle()
        val moving = compose.onNodeWithTag("glass").captureToImage().toPixelMap()
        return (0 until still.height).sumOf { y ->
            (0 until still.width).count { x -> moving[x, y] != still[x, y] }
        }
    }

    @Test
    fun topBarButtonLooksTheSame() {
        val changed = changedPixels {
            GlassChromeLayer(
                chrome = { GlassIconButton(AStopIcons.search.outline, null, {}) },
                content = {
                    Canvas(Modifier.fillMaxSize()) {
                        val step = 12.dp.toPx()
                        for (i in 0..10) {
                            val x = i * 2 * step
                            drawRect(Color.Red, Offset(x, 0f), Size(step, size.height))
                        }
                    }
                },
            )
        }
        assertEquals(0, changed)
    }

    @Test
    fun cardEdgeLooksTheSame() {
        val changed = changedPixels {
            AStopCard(Modifier.padding(20.dp)) { Box(Modifier.size(40.dp)) }
        }
        assertEquals(0, changed)
    }
}
