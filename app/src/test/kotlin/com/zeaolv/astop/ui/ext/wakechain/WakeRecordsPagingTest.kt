package com.zeaolv.astop.ui.ext.wakechain

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.WakeEffect
import com.zeaolv.astop.sdk.WakeEvent
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WakeRecordsPagingTest {
    @get:Rule val compose = createComposeRule()

    private fun res(id: Int, vararg args: Any): String =
        ApplicationProvider.getApplicationContext<Context>().getString(id, *args)

    @Test
    fun emptyFilterResultsAdvanceUntilLastPage() {
        var cursor by mutableStateOf<String?>("50")
        val requests = mutableListOf<String?>()
        compose.setContent {
            AStopTheme {
                WakeChainAppRecordsScreen(
                    key = AppKey(0, "pkg.target"),
                    state =
                        WakeAppRecordsState(loading = false, query = "absent", nextCursor = cursor),
                    onBack = {},
                    onQueryChange = {},
                    onFilterChange = {},
                    onApplyRule = { _, _ -> },
                    onUndo = {},
                    onLoadMore = {
                        requests += cursor
                        cursor = if (cursor == "50") "100" else null
                    },
                    onRefresh = {},
                    onDiagnose = {},
                    onMessageDismiss = {},
                )
            }
        }
        compose.runOnIdle { assertEquals(listOf("50", "100"), requests) }
    }

    @Test
    fun todayRecordShowsOnlyOppositeActionAndFlipsAfterApply() {
        val allowText = res(R.string.ext_wakechain_allow_chain)
        val blockText = res(R.string.ext_wakechain_block_chain)
        val cloneEvent =
            WakeEvent(
                id = "e-allow",
                time = Instant.parse("2026-12-21T01:00:00Z"),
                caller = "pkg.caller",
                target = "pkg.target",
                blocked = false,
                callerUser = 0,
                targetUser = 999,
            )
        var applied by mutableStateOf<Map<String, WakeEffect>>(emptyMap())

        compose.setContent {
            AStopTheme {
                WakeChainAppRecordsScreen(
                    key = AppKey(999, "pkg.target"),
                    state =
                        WakeAppRecordsState(
                            items = listOf(cloneEvent),
                            loadedCount = 1,
                            loadedBlocked = 0,
                            loading = false,
                            nextCursor = null,
                            appliedRules = applied,
                        ),
                    onBack = {},
                    onQueryChange = {},
                    onFilterChange = {},
                    onApplyRule = { ev, effect -> applied = applied + (ev.id to effect) },
                    onUndo = {},
                    onLoadMore = {},
                    onRefresh = {},
                    onDiagnose = {},
                    onMessageDismiss = {},
                )
            }
        }

        // 已放行记录：仅显示「拦截此链路」，不显示「放行此链路」，并显示分身徽标
        compose.onNodeWithText(res(R.string.apps_user_badge, 999)).assertIsDisplayed()
        compose.onNodeWithText(blockText).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(allowText).assertDoesNotExist()

        // 点击「拦截此链路」生效后（方案 A）：翻转为仅显示「放行此链路」
        compose.onNodeWithText(blockText).performClick()
        compose.onNodeWithText(allowText).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(blockText).assertDoesNotExist()
    }

    @Test
    fun eventsScreenDisplaysCloneTagAndSingleOppositeDialogAction() {
        val allowText = res(R.string.ext_wakechain_allow_chain)
        val blockText = res(R.string.ext_wakechain_block_chain)
        val blockedClone =
            WakeEvent(
                id = "ev-1",
                time = Instant.parse("2026-12-21T01:00:00Z"),
                caller = "pkg.caller",
                target = "pkg.target",
                blocked = true,
                callerUser = 10,
                targetUser = 999,
            )

        compose.setContent {
            AStopTheme {
                WakeChainEventsScreen(
                    state =
                        WakeEventsState(
                            items = listOf(blockedClone),
                            loading = false,
                            endReached = true,
                        ),
                    onBack = {},
                    onQueryChange = {},
                    onFilterChange = {},
                    onComponentChange = {},
                    onLoadMore = {},
                    onRefresh = {},
                    onClear = {},
                    onCreateRule = { _, _, _ -> },
                    onDiagnose = {},
                    onUndo = {},
                    onMessageDismiss = {},
                )
            }
        }

        val expectedTitle =
            res(
                R.string.ext_wakechain_rule_title,
                "pkg.caller (${res(R.string.apps_user_badge, 10)})",
                "pkg.target (${res(R.string.apps_user_badge, 999)})",
            )
        compose.onNodeWithText(expectedTitle).assertIsDisplayed().performClick()

        // 已拦截记录弹窗：仅显示「放行此链路」，不显示「拦截此链路」
        compose.onNodeWithText(allowText).assertIsDisplayed()
        compose.onNodeWithText(blockText).assertDoesNotExist()
    }
}
