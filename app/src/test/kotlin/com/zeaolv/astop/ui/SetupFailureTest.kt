package com.zeaolv.astop.ui

import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.InMemoryAppearanceStore
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.SetupApi
import com.zeaolv.astop.ui.setup.SetupAction
import com.zeaolv.astop.ui.setup.SetupFailures
import com.zeaolv.astop.ui.setup.SetupViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 引导页失败原因 → 具体文案与详情（只用 SetupViewModel，不触碰通用的 toUiMessage）。 */
@OptIn(ExperimentalCoroutinesApi::class)
class SetupFailureTest {
    @get:Rule val main = MainDispatcherRule()

    /** 在假客户端上，让 `deployDaemon` / `requestScope` 抛出指定异常。 */
    private fun clientThrowing(error: Throwable): CoreClient {
        val fake = FakeCoreClient(FakeScenario.NoRoot)
        val setup =
            object : SetupApi by fake.setup {
                override suspend fun deployDaemon() = throw error

                override suspend fun requestScope() = throw error
            }
        return object : CoreClient by fake {
            override val setup: SetupApi = setup
        }
    }

    private fun TestScope.viewModel(error: Throwable): SetupViewModel {
        val vm = SetupViewModel(clientThrowing(error), InMemoryAppearanceStore(), AppEventBus())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        return vm
    }

    @Test
    fun knownReasonMapsToSpecificMessage() = runTest {
        val vm = viewModel(CoreException.FailedPrecondition("daemon_signature_invalid", "x"))
        vm.perform(SetupAction.DEPLOY_DAEMON)
        testScheduler.advanceUntilIdle()
        val s = vm.uiState.value
        assertEquals(R.string.setup_err_daemon_signature_invalid, s.failure!!.message.res)
        assertEquals("daemon_signature_invalid", s.failure!!.reason)
        assertNull(s.failure!!.detail)
        assertNull(s.message)
        assertTrue(!s.busy)
    }

    @Test
    fun detailReasonKeepsMessageAsDetail() = runTest {
        val vm = viewModel(CoreException.FailedPrecondition("daemon_not_ready", "log tail"))
        vm.perform(SetupAction.DEPLOY_DAEMON)
        testScheduler.advanceUntilIdle()
        val f = vm.uiState.value.failure!!
        assertEquals(R.string.setup_err_daemon_not_ready, f.message.res)
        assertEquals("log tail", f.detail)
        assertEquals("daemon_not_ready\nlog tail", f.copyText())
    }

    @Test
    fun unknownReasonKeepsReasonString() = runTest {
        val vm = viewModel(CoreException.FailedPrecondition("brand_new_reason", "boom"))
        vm.perform(SetupAction.REQUEST_SCOPE)
        testScheduler.advanceUntilIdle()
        val f = vm.uiState.value.failure!!
        assertEquals(R.string.setup_err_unknown, f.message.res)
        assertEquals(listOf("brand_new_reason"), f.message.args)
        assertEquals("brand_new_reason", f.reason)
        assertEquals("boom", f.detail)
    }

    @Test
    fun longDetailIsTruncatedKeepingTail() {
        val long = "a".repeat(5000) + "END"
        val f = SetupFailures.of(CoreException.FailedPrecondition("scope_failed", long))
        val d = f.detail!!
        assertEquals(SetupFailures.MAX_DETAIL_CHARS + 1, d.length)
        assertTrue(d.startsWith("…"))
        assertTrue(d.endsWith("END"))
    }

    @Test
    fun otherExceptionsStillUseGenericMessage() = runTest {
        val vm = viewModel(CoreException.Timeout())
        vm.perform(SetupAction.DEPLOY_DAEMON)
        testScheduler.advanceUntilIdle()
        val s = vm.uiState.value
        assertNull(s.failure)
        assertEquals(R.string.err_timeout, s.message!!.res)
    }

    @Test
    fun failureStaysUntilNextAction() = runTest {
        val vm = viewModel(CoreException.FailedPrecondition("take_over_failed", "m"))
        vm.perform(SetupAction.DEPLOY_DAEMON)
        testScheduler.advanceUntilIdle()
        assertNotNull(vm.uiState.value.failure)
        vm.messageShown()
        assertNotNull(vm.uiState.value.failure)
        vm.perform(SetupAction.REFRESH)
        testScheduler.advanceUntilIdle()
        assertNull(vm.uiState.value.failure)
    }
}
