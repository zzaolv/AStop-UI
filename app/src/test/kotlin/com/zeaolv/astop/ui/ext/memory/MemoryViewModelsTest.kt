package com.zeaolv.astop.ui.ext.memory

import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.MemoryPolicyMode
import com.zeaolv.astop.sdk.ZramDisksizeMode
import com.zeaolv.astop.ui.MainDispatcherRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 内存管理扩展 ViewModel：用 `FakeCoreClient`，Main 调度器不受限，状态同步可读。 */
class MemoryViewModelsTest {
    @get:Rule val main = MainDispatcherRule()

    private val app = AppKey(0, "com.example.chat")

    /** 假客户端里扩展默认没有安装：先安装并启用 memory。 */
    private suspend fun client(): FakeCoreClient {
        val c = FakeCoreClient(FakeScenario.Ready)
        c.extensions.install("memory").collect {}
        c.extensions.enable("memory")
        return c
    }

    @Test
    fun homeLoadsStatusAndRunsOnce() = runTest {
        val vm = MemoryHomeViewModel(client(), AppEventBus())
        assertNotNull(vm.uiState.value.status)
        assertFalse(vm.uiState.value.loading)
        vm.runOnce()
        val s = vm.uiState.value
        assertNotNull(s.lastRun)
        assertFalse(s.running)
        assertEquals(1L, s.status?.butler?.totalCycles)
    }

    @Test
    fun homeFailsWhenExtensionNotInstalled() = runTest {
        val vm = MemoryHomeViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        assertNull(vm.uiState.value.status)
        assertTrue(vm.uiState.value.failed)
    }

    @Test
    fun settingsSaveEchoesNormalizedValues() = runTest {
        val vm = MemorySettingsViewModel(client(), AppEventBus())
        assertFalse(vm.uiState.value.dirty)
        vm.editButler { it.copy(runtimeThresholdSec = 10) }
        assertTrue(vm.uiState.value.dirty)
        vm.save()
        val s = vm.uiState.value
        // 扩展把 10 夹到 60：回显规整后的值，并提示被调整
        assertEquals(60, s.draft.butler.runtimeThresholdSec)
        assertTrue(s.adjusted)
        assertFalse(s.dirty)
        assertEquals(R.string.ext_memory_saved, s.message?.res)
    }

    @Test
    fun invalidDraftCannotBeSaved() = runTest {
        val vm = MemorySettingsViewModel(client(), AppEventBus())
        vm.editZram { it.copy(bgAppThreshold = 5, bgAppThresholdExit = 9) }
        assertFalse(vm.uiState.value.valid)
        assertFalse(vm.uiState.value.canSave)
    }

    @Test
    fun enablingTakeoverNeedsRebuildConfirmation() = runTest {
        val vm = MemorySettingsViewModel(client(), AppEventBus())
        vm.editZram { it.copy(swappinessNormal = 120) }
        assertFalse(vm.uiState.value.rebuildOnSave)
        vm.editZram { it.copy(enabled = true, disksizeMode = ZramDisksizeMode.AUTO) }
        assertTrue(vm.uiState.value.rebuildOnSave)
        vm.save()
        assertTrue(vm.uiState.value.saved?.zram?.enabled == true)
    }

    @Test
    fun refreshZramKeepsDraftAndSaved() = runTest {
        val vm = MemorySettingsViewModel(client(), AppEventBus())
        val saved = vm.uiState.value.saved
        vm.editZram { it.withAlgorithm("zstd") }
        val draft = vm.uiState.value.draft
        vm.refreshZram()
        val s = vm.uiState.value
        assertEquals(draft, s.draft)
        assertEquals(saved, s.saved)
        assertTrue(s.dirty)
        assertFalse(s.zramPending)
        assertNull(s.message)
    }

    @Test
    fun historyPagesAndAppFilter() = runTest {
        val c = client()
        c.extensions.memory.runButlerOnce(app)
        c.extensions.memory.runButlerOnce(AppKey(0, "com.example.video"))
        val all = ButlerHistoryViewModel(c, AppEventBus(), null)
        assertEquals(2, all.uiState.value.items.size)
        val one = ButlerHistoryViewModel(c, AppEventBus(), app)
        assertEquals(1, one.uiState.value.items.size)
        assertTrue(one.uiState.value.end)
    }

    @Test
    fun zramRefreshLoadsStatusAndPoints() = runTest {
        val vm = ZramViewModel(client(), AppEventBus())
        vm.refresh()
        val s = vm.uiState.value
        assertNotNull(s.status)
        assertTrue(s.points.isNotEmpty())
        assertFalse(s.stale)
    }

    @Test
    fun appPolicyUpdateReloadsEffective() = runTest {
        val vm = MemoryAppViewModel(client(), AppEventBus(), app)
        assertEquals(MemoryPolicyMode.INHERIT, vm.uiState.value.data?.policy?.mode)
        vm.updatePolicy { it.copy(mode = MemoryPolicyMode.OFF) }
        assertEquals(MemoryPolicyMode.OFF, vm.uiState.value.data?.policy?.mode)
        assertEquals(MemoryPolicyMode.OFF, vm.uiState.value.data?.effective?.mode)
        vm.runOnce()
        assertNotNull(vm.uiState.value.lastRun)
        assertEquals(1, vm.uiState.value.data?.recent?.size)
    }
}
