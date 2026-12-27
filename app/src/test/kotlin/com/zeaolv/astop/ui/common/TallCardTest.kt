package com.zeaolv.astop.ui.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Appearance
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.ui.diagnostics.NetAppRow
import com.zeaolv.astop.ui.diagnostics.NetAppsList
import com.zeaolv.astop.ui.diagnostics.NetAppsUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 很高的玻璃卡片会超出 GPU 纹理上限：长列表要分卡，单张卡过高时换画法且不重建内容。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
class TallCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun netAppsComposesOnlyVisibleCards() {
        val rows = List(300) { NetAppRow(10_000 + it, emptyList(), 1_000, 1_000, 0, 0) }
        compose.setContent {
            AStopTheme(Appearance(cardStyle = CardStyle.LiquidGlass)) {
                AppPage {
                    NetAppsList(NetAppsUiState(loading = false, rows = rows), PaddingValues())
                }
            }
        }
        compose.onNode(hasText("10000", substring = true)).assertExists()
        val last = hasText("10299", substring = true)
        compose.onNode(last).assertDoesNotExist()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(last)
        compose.onNode(last).assertExists()
    }

    @Test
    fun oversizedCardKeepsContent() {
        var height by mutableStateOf(200.dp)
        var created = 0
        compose.setContent {
            AStopTheme(Appearance(cardStyle = CardStyle.LiquidGlass)) {
                AppPage {
                    AStopCard(Modifier.wrapContentHeight(unbounded = true).height(height)) {
                        DisposableEffect(Unit) {
                            created++
                            onDispose {}
                        }
                        Text("内容")
                    }
                }
            }
        }
        compose.onNodeWithText("内容").assertExists()
        height = 4_000.dp
        compose.waitForIdle()
        compose.onNodeWithText("内容").assertExists()
        assertEquals(1, created)
    }
}
