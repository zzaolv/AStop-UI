package com.zeaolv.astop.ui.ext.process

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.ProcessAggregate
import com.zeaolv.astop.sdk.ProcessList
import com.zeaolv.astop.sdk.ProcessRunState
import com.zeaolv.astop.sdk.ProcessSample
import com.zeaolv.astop.sdk.ProcessSort
import java.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 进程管理主页的列表位置与底部控制坞。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp")
class ProcessHomeScreenTest {
    @get:Rule val compose = createComposeRule()

    private var state by mutableStateOf(ProcessHomeState(loading = false))

    private fun res(id: Int): String =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun sample(pid: Int) =
        ProcessSample(
            pid = pid,
            ppid = 1,
            pgid = pid,
            uid = 1000,
            name = "proc$pid",
            cmdline = "/system/bin/proc$pid",
            state = ProcessRunState.SLEEPING,
            startTimeMs = 0L,
            threads = 1,
            pssKb = null,
            rssKb = 1024L,
            swapKb = 0L,
            cpuPercent = 0f,
            cpuAvgPercent = 0f,
            oomScoreAdj = null,
            frozen = false,
            kernelThread = false,
        )

    private fun list(pids: Iterable<Int>) =
        ProcessList(
            apps = emptyList(),
            natives = pids.map(::sample),
            total = ProcessAggregate(0, 0, 0L, 0L, 0f, null, null),
            sampledAt = Instant.EPOCH,
            cpuValid = true,
            appTotal = 0,
            nativeTotal = pids.count(),
            amsAvailable = true,
            amsPartial = false,
        )

    private fun show() = compose.setContent {
        AStopTheme {
            ProcessHomeScreen(
                state = state,
                onBack = {},
                onQueryChange = { state = state.copy(query = it) },
                onFilterChange = {},
                onSortChange = {},
                onToggleApp = {},
                onRefresh = {},
                onOpenApp = {},
                onOpenProcess = {},
                onMessageDismiss = {},
            )
        }
    }

    private fun scrollTo(index: Int) =
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index)

    @Test
    fun changedConditionsReturnToTop() {
        state = state.copy(list = list(100..199))
        show()
        scrollTo(60)
        // 条件与重排后的列表同时到达
        state = state.copy(sort = ProcessSort.PID, list = list((100..199).reversed()))
        compose.onNodeWithText("proc199").assertIsDisplayed()

        scrollTo(60)
        state = state.copy(filter = ProcessFilter.NATIVE, list = list(100..199))
        compose.onNodeWithText("proc100").assertIsDisplayed()
    }

    @Test
    fun refreshKeepsTopButNotScrolledPosition() {
        state = state.copy(list = list(100..199))
        show()
        // 停在顶部：首项换了位置也仍显示新的首项
        state = state.copy(list = list((100..199).reversed()))
        compose.onNodeWithText("proc199").assertIsDisplayed()

        // 已向下滚动：刷新不动位置
        scrollTo(60)
        compose.onNodeWithText("proc139").assertIsDisplayed()
        state = state.copy(list = list((100..199).reversed()))
        compose.onNodeWithText("proc139").assertIsDisplayed()
    }

    @Test
    fun dockControlsFillDockHeight() {
        state = state.copy(list = list(100..110))
        show()
        for (id in listOf(R.string.ext_process_sort_cpu, R.string.ext_process_filter_all)) {
            compose.onNode(hasText(res(id)) and hasClickAction()).assertHeightIsAtLeast(48.dp)
        }
        compose.onNode(hasSetTextAction()).assertHeightIsAtLeast(48.dp)
    }
}
