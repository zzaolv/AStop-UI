package com.zeaolv.astop.ui.settings

import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.UpdateChecks
import com.zeaolv.astop.sdk.AStopCore
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.DownloadProgress
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.ProbeStatus
import com.zeaolv.astop.sdk.StatusApi
import com.zeaolv.astop.sdk.UpdatesApi
import com.zeaolv.astop.ui.MainDispatcherRule
import java.time.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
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

class UpdatesViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun checksSharePendingRequestAndKeepLastSuccessOnFailure() = runTest {
        val base = FakeCoreClient(FakeScenario.Ready)
        val start = CompletableDeferred<Unit>()
        var attempts = 0
        val api =
            object : UpdatesApi by base.updates {
                override suspend fun check(): com.zeaolv.astop.sdk.UpdateInfo {
                    attempts++
                    start.await()
                    if (attempts > 1) error("offline")
                    return base.updates.check()
                }
            }
        val checks = UpdateChecks(api, Clock.systemUTC())
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val auto = async(dispatcher) { checks.check(false) }
        val manual = async(dispatcher) { checks.check(true) }
        start.complete(Unit)
        assertEquals(auto.await(), manual.await())
        assertEquals(1, attempts)
        val success = checks.success
        assertFalse(runCatching { checks.check(true) }.isSuccess)
        assertFalse(runCatching { checks.check(false) }.isSuccess)
        assertEquals(2, attempts)
        assertEquals(success, checks.success)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun openingPageRetriesAfterFailedAutoCheckAndReusesSuccess() = runTest {
        val base = FakeCoreClient(FakeScenario.Ready)
        var attempts = 0
        val api =
            object : UpdatesApi by base.updates {
                override suspend fun check(): com.zeaolv.astop.sdk.UpdateInfo {
                    if (++attempts == 1) error("offline")
                    return base.updates.check()
                }
            }
        val checks = UpdateChecks(api, Clock.systemUTC())
        assertFalse(runCatching { checks.check(false) }.isSuccess)
        val vm = UpdatesViewModel(base, AppEventBus(), checks = checks)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.check(manual = false)
        assertEquals(2, attempts)
        assertFalse(vm.uiState.value.checkFailed)
        assertNotNull(vm.uiState.value.info)
        vm.check(manual = false)
        assertEquals(2, attempts)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun daemonPendingFollowsLiveStatusInsteadOfCachedResult() = runTest {
        val base = FakeCoreClient(FakeScenario.Ready)
        val core = MutableStateFlow(base.status.core.value.copy(daemonUpdatePending = true))
        val client =
            object : CoreClient by base {
                override val status =
                    object : StatusApi by base.status {
                        override val core = core
                    }
            }
        val checks = UpdateChecks(base.updates, Clock.systemUTC())
        assertTrue(checks.check(false).daemonUpdatePending)
        val vm = UpdatesViewModel(client, AppEventBus(), checks = checks)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertEquals(true, vm.uiState.value.info?.daemonUpdatePending)
        core.value = core.value.copy(daemonUpdatePending = false)
        assertEquals(false, vm.uiState.value.info?.daemonUpdatePending)
        val reopened = UpdatesViewModel(client, AppEventBus(), checks = checks)
        assertEquals(false, reopened.uiState.value.info?.daemonUpdatePending)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun failedDownloadCanRetryAndIgnoresDuplicateClicks() = runTest {
        val base = FakeCoreClient(FakeScenario.Ready)
        val start = CompletableDeferred<Unit>()
        var attempts = 0
        val api =
            object : UpdatesApi by base.updates {
                override val isOfficialBuild = true

                override fun downloadApk() = flow {
                    attempts++
                    start.await()
                    emit(DownloadProgress(30, 100, false))
                    if (attempts == 1) error("interrupted")
                    emit(DownloadProgress(100, 100, true))
                }
            }
        val client =
            object : CoreClient by base {
                override val updates = api
            }
        val vm = UpdatesViewModel(client, AppEventBus())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.download()
        vm.download()
        assertEquals(1, attempts)
        start.complete(Unit)
        assertNull(vm.uiState.value.download)
        assertNotNull(vm.uiState.value.message)
        vm.download()
        assertTrue(vm.uiState.value.downloaded)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun showsWhetherProbesNeedReboot() = runTest {
        fun stateOf(vararg probes: ProbeStatus): Boolean? {
            val base = FakeCoreClient(FakeScenario.Ready)
            val core = MutableStateFlow(base.status.core.value.copy(probes = probes.toList()))
            val client =
                object : CoreClient by base {
                    override val status =
                        object : StatusApi by base.status {
                            override val core = core
                        }
                }
            val vm = UpdatesViewModel(client, AppEventBus())
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect {}
            }
            return vm.uiState.value.probeOutdated
        }
        val current = ProbeStatus("com.android.systemui", true, AStopCore.VERSION)
        assertEquals(false, stateOf(current))
        assertEquals(true, stateOf(current, ProbeStatus("system_server", true, "0.0.1")))
        val offline = ProbeStatus("system_server", false, null)
        assertNull(stateOf(offline))
        assertNull(stateOf(offline, current))
        assertEquals(true, stateOf(offline, current.copy(version = "0.0.1")))
    }
}
