package com.zeaolv.astop.ui

import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.InMemoryAppearanceStore
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.SetupState
import com.zeaolv.astop.ui.setup.SetupAction
import com.zeaolv.astop.ui.setup.SetupPages
import com.zeaolv.astop.ui.setup.SetupViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 引导状态 → 页面映射。 */
@OptIn(ExperimentalCoroutinesApi::class)
class SetupPagesTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun everyStateExceptMainHasAPage() {
        SetupState.entries.forEach { s ->
            if (s == SetupState.READY || s == SetupState.DEGRADED) {
                assertNull(s.name, SetupPages.of(s))
                assertTrue(s.name, SetupPages.isMain(s))
            } else {
                assertNotNull(s.name, SetupPages.of(s))
                assertFalse(s.name, SetupPages.isMain(s))
            }
        }
    }

    @Test
    fun connectingIsAWaitingPageWithRefresh() {
        val page = SetupPages.of(SetupState.CONNECTING)!!
        assertTrue(page.waiting)
        assertEquals(SetupAction.REFRESH, page.primary)
        assertFalse(SetupPages.isMain(SetupState.CONNECTING))
    }

    @Test
    fun informationalStatesHaveNoAction() {
        assertNull(SetupPages.of(SetupState.SECONDARY_USER)!!.primary)
        assertNull(SetupPages.of(SetupState.UNSUPPORTED)!!.primary)
    }

    @Test
    fun nextStepPerState() {
        assertEquals(SetupAction.REQUEST_ROOT, SetupPages.of(SetupState.NO_ROOT)!!.primary)
        assertEquals(SetupAction.OPEN_ROOT_MANAGER, SetupPages.of(SetupState.ROOT_DENIED)!!.primary)
        assertEquals(SetupAction.TAKE_OVER, SetupPages.of(SetupState.CONTROLLER_OTHER)!!.primary)
        assertEquals(SetupAction.INSTALL_MODULE, SetupPages.of(SetupState.MODULE_MISSING)!!.primary)
        assertEquals(SetupAction.DEPLOY_DAEMON, SetupPages.of(SetupState.DAEMON_STOPPED)!!.primary)
        assertEquals(SetupAction.REQUEST_SCOPE, SetupPages.of(SetupState.SCOPE_MISSING)!!.primary)
        assertTrue(SetupPages.of(SetupState.PROBE_PENDING_REBOOT)!!.waiting)
    }

    @Test
    fun viewModelFollowsClientState() = runTest {
        val vm =
            SetupViewModel(
                FakeCoreClient(FakeScenario.NoRoot),
                InMemoryAppearanceStore(),
                AppEventBus(),
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertEquals(SetupState.NO_ROOT, vm.uiState.value.setup)
        assertEquals(SetupAction.REQUEST_ROOT, vm.uiState.value.page?.primary)
    }

    @Test
    fun rebootScenarioMapsToProbePendingPage() = runTest {
        val vm =
            SetupViewModel(
                FakeCoreClient(FakeScenario.NeedsReboot),
                InMemoryAppearanceStore(),
                AppEventBus(),
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertEquals(SetupState.PROBE_PENDING_REBOOT, vm.uiState.value.setup)
        assertTrue(vm.uiState.value.page!!.waiting)
    }
}
