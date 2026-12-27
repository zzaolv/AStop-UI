package com.zeaolv.astop.ui.common

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.zeaolv.astop.designsystem.components.AStopDialog
import com.zeaolv.astop.designsystem.morph.LiquidMorphHost
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Appearance
import com.zeaolv.astop.designsystem.theme.CardStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 页面装有形变宿主时，对话框里的下拉菜单仍要显示在对话框之上。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
class DialogMenuTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun menuOpensAboveDialog() {
        var selected = "A"
        compose.setContent {
            AStopTheme(Appearance(cardStyle = CardStyle.LiquidGlass)) {
                LiquidMorphHost {
                    var value by remember { mutableStateOf("A") }
                    AStopDialog(
                        onDismissRequest = {},
                        title = "标题",
                        confirmButton = { Text("确定") },
                        text = {
                            ChoiceRow(
                                title = "范围",
                                value = value,
                                options = listOf("A" to "选项一", "B" to "选项二", "C" to "选项三"),
                                onSelect = {
                                    value = it
                                    selected = it
                                },
                            )
                        },
                    )
                }
            }
        }
        compose.onNodeWithText("范围").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("选项二") and hasAnyAncestor(isPopup())).performClick()
        compose.waitForIdle()
        assertEquals("B", selected)
    }
}
