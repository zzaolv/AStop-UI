package com.zeaolv.astop.ui.nav

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Appearance
import com.zeaolv.astop.sdk.UpdateInfo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
class UpdateDialogTest {
    @get:Rule val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun show(info: UpdateInfo) = compose.setContent {
        AStopTheme(Appearance()) {
            UpdateDialog(
                info,
                onUpdate = { events += "update" },
                onIgnore = { events += "ignore" },
                onDismiss = { events += "dismiss" },
                onOpenHistory = { events += "history" },
            )
        }
    }

    @Test
    fun eachActionReportsItsOwnChoice() {
        show(
            UpdateInfo(
                "26.12.24+a1b2c3d.7",
                "27.1.5+b2c3d4e.12",
                true,
                "- 修复若干问题",
                17_181_739,
                false,
            )
        )
        // 点弹窗本身不关闭
        compose.onNodeWithText("发现新版本").performClick()
        compose.onNodeWithText("27.1.5+b2c3d4e.12 - ", substring = true).assertIsDisplayed()
        compose.onNodeWithText("修复若干问题").performClick()
        assertEquals(emptyList<String>(), events)
        compose.onNodeWithContentDescription("查看版本历史与变更说明").performClick()
        compose.onNodeWithText("去更新").performClick()
        compose.onNodeWithText("不再提醒").performClick()
        compose.onNodeWithText("稍后").performClick()
        // 面板四周的留白也算弹窗外
        compose.onNode(isDialog()).performTouchInput { click(Offset(8f, centerY)) }
        assertEquals(listOf("history", "update", "ignore", "dismiss", "dismiss"), events)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w891dp-h411dp-land-xxhdpi")
    fun longNotesScrollWhileActionsStayVisible() {
        show(
            UpdateInfo(
                "26.12.24+a1b2c3d.7",
                "27.1.5+b2c3d4e.12",
                true,
                (1..40).joinToString("\n") { "- 改动 $it" },
                null,
                false,
            )
        )
        compose.onNodeWithText("改动 40").assertIsNotDisplayed()
        compose.onNodeWithText("去更新").assertIsDisplayed()
        compose.onNodeWithText("改动 40").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("稍后").assertIsDisplayed()
    }
}
