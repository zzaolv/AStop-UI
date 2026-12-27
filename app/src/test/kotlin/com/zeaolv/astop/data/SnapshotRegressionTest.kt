package com.zeaolv.astop.data

import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppsApi
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.ExtensionsApi
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.MemoryExtApi
import com.zeaolv.astop.sdk.MemorySettingsInfo
import com.zeaolv.astop.sdk.Page
import com.zeaolv.astop.sdk.ProcessExtApi
import com.zeaolv.astop.sdk.TimeRange
import com.zeaolv.astop.sdk.TimelineEntry
import com.zeaolv.astop.sdk.TimelineKind
import com.zeaolv.astop.sdk.UsageApi
import com.zeaolv.astop.sdk.UsageQuery
import com.zeaolv.astop.sdk.UsageSummary
import com.zeaolv.astop.sdk.WakeMode
import com.zeaolv.astop.ui.MainDispatcherRule
import com.zeaolv.astop.ui.common.AppDispatchers
import com.zeaolv.astop.ui.events.EventFilter
import com.zeaolv.astop.ui.events.EventsViewModel
import com.zeaolv.astop.ui.ext.memory.MemorySettingsViewModel
import com.zeaolv.astop.ui.ext.process.ProcessDetailViewModel
import com.zeaolv.astop.ui.ext.wakechain.WakeChainAppViewModel
import com.zeaolv.astop.ui.ext.wakechain.WakeChainHomeViewModel
import com.zeaolv.astop.ui.settings.UsageSettingsViewModel
import com.zeaolv.astop.ui.usage.UsageViewModel
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SnapshotRegressionTest {
    @get:Rule val main = MainDispatcherRule()
    private val fake = FakeCoreClient(FakeScenario.Ready)
    private val bus = AppEventBus()
    private val key = AppKey(0, "com.tencent.mm")
    private var now = 0L
    private val cache = PageSnapshotCache { now }

    @Test
    fun staleSettingsCannotOverwriteZram() = runTest {
        fake.extensions.install("memory").collect {}
        fake.extensions.enable("memory")
        val api = fake.extensions.memory
        val old = api.settings(false).settings
        cache.putMemorySettings(api.settings(false))
        now += 9000
        api.updateSettings(old.copy(zram = old.zram.copy(swappinessNormal = 85)))
        val gate = CompletableDeferred<Unit>()
        val delayed =
            object : MemoryExtApi by api {
                override suspend fun settings(reload: Boolean): MemorySettingsInfo {
                    gate.await()
                    return api.settings(false)
                }
            }
        val client =
            object : CoreClient by fake {
                override val extensions =
                    object : ExtensionsApi by fake.extensions {
                        override val memory = delayed
                    }
            }
        val vm = MemorySettingsViewModel(client, bus, cache)
        vm.editButler { it.copy(runtimeThresholdSec = 120) }
        assertFalse(vm.uiState.value.canSave)
        gate.complete(Unit)
        testScheduler.runCurrent()
        vm.editButler { it.copy(runtimeThresholdSec = 120) }
        vm.save()
        testScheduler.runCurrent()
        assertEquals(85, api.settings(false).settings.zram.swappinessNormal)
    }

    @Test
    fun missingProcessDoesNotReappearOnReentry() {
        val first = ProcessDetailViewModel(fake, bus, 600, cache)
        first.refresh()
        assertNotNull(first.uiState.value.detail)
        val api = fake.extensions.process
        val client =
            object : CoreClient by fake {
                override val extensions =
                    object : ExtensionsApi by fake.extensions {
                        override val process =
                            object : ProcessExtApi by api {
                                override suspend fun detail(pid: Int) = api.detail(987654)
                            }
                    }
            }
        val gone = ProcessDetailViewModel(client, bus, 600, cache)
        gone.refresh()
        assertTrue(gone.uiState.value.gone)
        assertNull(ProcessDetailViewModel(client, bus, 600, cache).uiState.value.detail)
    }

    private val old = TimelineEntry(Instant.EPOCH, key, TimelineKind.FREEZE, null)
    private val fresh = old.copy(kind = TimelineKind.UNFREEZE)

    private fun timelineClient(page: suspend (String?) -> Page<TimelineEntry>) =
        object : CoreClient by fake {
            override val apps =
                object : AppsApi by fake.apps {
                    override suspend fun timeline(key: AppKey?, cursor: String?, limit: Int) =
                        page(cursor)
                }
        }

    @Test
    fun paginationCannotCancelFirstPageRefresh() = runTest {
        cache.putEvents(null, EventsSnapshot(listOf(old), "old"))
        now += 8000
        val gate = CompletableDeferred<Unit>()
        val client = timelineClient { cursor ->
            if (cursor == null) gate.await()
            Page(listOf(if (cursor == null) fresh else old), null)
        }
        val vm = EventsViewModel(client, bus, cache = cache)
        vm.loadMore()
        gate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(listOf(fresh), vm.uiState.value.items)
    }

    @Test
    fun filterChangedDuringAggregationWins() = runTest {
        AppDispatchers.compute = StandardTestDispatcher(testScheduler)
        val vm = EventsViewModel(timelineClient { Page(listOf(old, fresh), null) }, bus)
        vm.setFilter(EventFilter.FREEZE)
        testScheduler.runCurrent()
        assertEquals(listOf(old), vm.uiState.value.items)
        assertFalse(vm.uiState.value.loading)
    }

    @Test
    fun modeChangeRefreshesHomeWithinFreshWindow() {
        val home = WakeChainHomeViewModel(fake, bus, cache = cache)
        home.reload()
        val detail = WakeChainAppViewModel(fake, bus, key, onChanged = cache::invalidateWakeChain)
        detail.setMode(WakeMode.STRICT)
        home.reload()
        assertEquals(WakeMode.STRICT, home.uiState.value.apps.single { it.key == key }.mode)
    }

    @Test
    fun deletionUpdatesExistingAndReopenedUsage() {
        var total = Duration.ofMinutes(10)
        val client =
            object : CoreClient by fake {
                override val usage =
                    object : UsageApi by fake.usage {
                        override suspend fun summary(query: UsageQuery) =
                            UsageSummary.EMPTY.copy(total = total)

                        override suspend fun delete(range: TimeRange?) {
                            total = Duration.ZERO
                        }
                    }
            }
        fun open() = UsageViewModel(client, bus, cache = cache)
        val initial = open()
        assertEquals(total, initial.uiState.value.data?.total)
        val settings = UsageSettingsViewModel(client, bus, cache = cache)
        settings.deleteRecent(1)
        assertEquals(Duration.ZERO, initial.uiState.value.data?.total)
        total = Duration.ofMinutes(5)
        initial.refresh()
        assertEquals(total, initial.uiState.value.data?.total)
        settings.deleteAll()
        assertEquals(Duration.ZERO, open().uiState.value.data?.total)
        assertEquals(Duration.ZERO, initial.uiState.value.data?.total)
    }
}
