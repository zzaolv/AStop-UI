package com.zeaolv.astop.ui.license

import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.ActivationResult
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.SecondarySlot
import com.zeaolv.astop.ui.MainDispatcherRule
import java.time.Duration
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

/** 授权页 ViewModel：副设备列表刷新 / 解绑、复制提示。 */
@OptIn(ExperimentalCoroutinesApi::class)
class LicenseViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun refreshSecondariesReloadsAndClearsLoading() = runTest {
        val vm = LicenseViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.refreshSecondaries()
        val s = vm.uiState.value
        assertFalse(s.secondariesLoading)
        assertTrue(s.secondaries.isEmpty())
        assertNull(s.message)
    }

    @Test
    fun secondaryAppearsAfterActivationAndCanBeUnbound() = runTest {
        val vm = LicenseViewModel(FakeCoreClient(FakeScenario.Unlicensed), AppEventBus())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.activateAsSecondary()
        assertEquals(ActivationResult.Success, vm.uiState.value.outcome)
        assertEquals(1, vm.uiState.value.secondaries.size)

        val id = vm.uiState.value.secondaries.first().id
        vm.unbindSecondary(id)
        vm.refreshSecondaries()
        assertTrue(vm.uiState.value.secondaries.isEmpty())
    }

    @Test
    fun unbindUnknownDeviceReportsMessage() = runTest {
        val vm = LicenseViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.unbindSecondary("nope")
        assertNotNull(vm.uiState.value.message)
    }

    @Test
    fun copiedPostsMessageWithLabel() = runTest {
        val vm = LicenseViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.copied("ORD-1")
        val msg = vm.uiState.value.message
        assertEquals(R.string.license_copied, msg?.res)
        assertEquals(listOf("ORD-1"), msg?.args)
        vm.messageShown()
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun credentialsLoadedWithToken() = runTest {
        val vm = LicenseViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        val c = vm.uiState.value.credentials
        assertNotNull(c)
        assertTrue(c!!.deviceFingerprint.isNotEmpty())
        assertNotNull(c.token)
    }

    @Test
    fun credentialsHaveNoTokenWhenUnlicensed() = runTest {
        val vm = LicenseViewModel(FakeCoreClient(FakeScenario.Unlicensed), AppEventBus())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertNull(vm.uiState.value.credentials?.token)
        assertNull(vm.uiState.value.slot)
    }

    @Test
    fun slotLoadedAndConvertedToDays() = runTest {
        val vm = LicenseViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        val slot = vm.uiState.value.slot
        assertNotNull(slot)
        val q = slotQuota(slot!!)
        assertEquals(371L, q.totalDays)
        assertEquals(331L, q.remainingDays)
        assertEquals(40L, q.usedDays)
        assertEquals(331f / 371f, q.fraction, 0.0001f)
    }

    @Test
    fun slotQuotaFallsBackWhenTotalIsZero() {
        val slot =
            SecondarySlot(
                bound = false,
                currentDeviceId = null,
                totalAllowed = Duration.ZERO,
                allocated = Duration.ZERO,
                remaining = Duration.ofDays(100),
                activeDeviceCount = 0,
                maxActiveDevices = 3,
                currentGrantEnd = null,
                nextSlotAvailableAt = null,
                devices = emptyList(),
            )
        val q = slotQuota(slot)
        assertEquals(371L, q.totalDays)
        assertEquals(100L, q.remainingDays)
        assertEquals(271L, q.usedDays)
    }

    @Test
    fun maskCredentialKeepsHeadAndTail() {
        assertEquals("MAN-FA…4M1T", maskCredential("MAN-FAKE-2K7Q-9XPD-4M1T"))
        assertEquals("short", maskCredential("short"))
    }

    @Test
    fun resetMakesLicenseUnauthorizedAndClearsToken() = runTest {
        val client = FakeCoreClient(FakeScenario.Ready)
        val vm = LicenseViewModel(client, AppEventBus())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertTrue(vm.uiState.value.license.authorized)
        vm.resetLicense()
        val s = vm.uiState.value
        assertFalse(s.license.authorized)
        assertFalse(s.resetting)
        assertNull(s.credentials?.token)
        assertNull(s.slot)
        assertEquals(R.string.license_reset_done, s.message?.res)
    }
}
