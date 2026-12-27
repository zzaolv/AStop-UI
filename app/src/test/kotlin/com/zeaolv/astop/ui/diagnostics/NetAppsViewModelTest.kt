package com.zeaolv.astop.ui.diagnostics

import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.ui.MainDispatcherRule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class NetAppsViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun rowsFollowReportOrder() {
        val client = FakeCoreClient(FakeScenario.Ready)
        val vm = NetAppsViewModel(client, AppEventBus()) { 0L }
        val s = vm.uiState.value
        val report = runBlocking { client.diagnostics.netApps() }
        assertFalse(s.loading)
        assertTrue(s.rows.isNotEmpty())
        assertEquals(report.apps.map { it.uid }, s.rows.map { it.uid })
        assertEquals(report.source, s.source)
    }

    @Test
    fun silentRefreshKeepsRows() {
        val vm = NetAppsViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus()) { 0L }
        val before = vm.uiState.value.rows
        vm.refresh(silent = true)
        assertEquals(before, vm.uiState.value.rows)
    }
}
