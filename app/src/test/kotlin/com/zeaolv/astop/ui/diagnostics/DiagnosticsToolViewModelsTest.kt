package com.zeaolv.astop.ui.diagnostics

import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.DatabaseMaintainResult
import com.zeaolv.astop.sdk.DatabaseSizeChange
import com.zeaolv.astop.sdk.EbpfTrack
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.KernelEventInfo
import com.zeaolv.astop.sdk.KernelSource
import com.zeaolv.astop.sdk.NetSpeedSource
import com.zeaolv.astop.ui.MainDispatcherRule
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 诊断工具页（Hook 探测器、内核辅助、数据库）的 ViewModel 与纯函数：用 `FakeCoreClient`。 */
class DiagnosticsToolViewModelsTest {
    @get:Rule val main = MainDispatcherRule()

    private val now = Instant.parse("2026-12-03T08:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)

    private fun ready() = FakeCoreClient(FakeScenario.Ready)

    // ---- 监控页 ----

    @Test
    fun monitorLoadsHealthWithPerfAndProbeChannels() {
        val vm = HealthMonitorViewModel(ready(), AppEventBus(), clock)
        val s = vm.uiState.value
        assertFalse(s.loading)
        assertFalse(s.daemonUnreachable)
        assertEquals(now, s.now)
        assertNotNull(s.core)
        assertNotNull(s.health?.perf)
        assertTrue(s.health!!.probeChannels.isNotEmpty())
        assertNotNull(s.health!!.kernelEvents)
    }

    @Test
    fun monitorMarksDaemonUnreachableAndSilentRefreshStaysQuiet() {
        val vm = HealthMonitorViewModel(FakeCoreClient(FakeScenario.NoRoot), AppEventBus(), clock)
        val s = vm.uiState.value
        assertTrue(s.daemonUnreachable)
        assertNull(s.health)
        assertEquals(R.string.err_daemon_unreachable, s.message?.res)
        vm.messageShown()
        vm.refresh(silent = true)
        assertNull(vm.uiState.value.message)
        assertTrue(vm.uiState.value.daemonUnreachable)
    }

    // ---- 数据库页 ----

    @Test
    fun databaseLoadsStatsAndDefaultsToLossless() {
        val vm = DatabaseViewModel(ready(), AppEventBus())
        val s = vm.uiState.value
        assertFalse(s.loading)
        assertTrue(s.stats!!.files.isNotEmpty())
        assertEquals(CleanMode.LOSSLESS, s.mode)
        assertTrue(s.purgeIds.isEmpty())
        assertEquals(0L, s.purgeRows)
    }

    @Test
    fun losslessStartsWithoutConfirmAndPurgesNothing() {
        val vm = DatabaseViewModel(ready(), AppEventBus())
        vm.openSheet()
        assertTrue(vm.uiState.value.sheetOpen)
        vm.requestStart()
        val s = vm.uiState.value
        assertFalse(s.confirming)
        assertFalse(s.maintaining)
        assertFalse(s.sheetOpen)
        assertEquals(0L, s.result!!.purgedRows)
        // 整理后统计已刷新
        assertFalse(s.loading)
        vm.dismissResult()
        assertNull(vm.uiState.value.result)
    }

    @Test
    fun deepCleanAsksForConfirmationBeforeDeletingHistory() {
        val vm = DatabaseViewModel(ready(), AppEventBus())
        val before = vm.uiState.value.stats!!
        vm.setMode(CleanMode.DEEP)
        assertEquals(before.purgeTargets.map { it.id }.toSet(), vm.uiState.value.purgeIds)
        val rows = vm.uiState.value.purgeRows
        assertTrue(rows > 0)
        vm.requestStart()
        // 二次确认前什么都没发生
        var s = vm.uiState.value
        assertTrue(s.confirming)
        assertNull(s.result)
        assertEquals(before.purgeTargets, s.stats!!.purgeTargets)
        vm.confirmStart()
        s = vm.uiState.value
        assertFalse(s.confirming)
        assertFalse(s.maintaining)
        assertEquals(rows, s.result!!.purgedRows)
        // 清理后统计刷新：除守护进程自己追加的日志外，历史表已清空
        val after = s.stats!!.purgeTargets.associate { it.id to it.rows }
        assertEquals(0L, after["timeline"])
        assertEquals(0L, after["daily_stats"])
        assertEquals(0L, after["reports"])
    }

    @Test
    fun dismissingConfirmKeepsHistoryUntouched() {
        val vm = DatabaseViewModel(ready(), AppEventBus())
        val before = vm.uiState.value.stats!!.purgeTargets
        vm.setMode(CleanMode.DEEP)
        vm.requestStart()
        vm.dismissConfirm()
        val s = vm.uiState.value
        assertFalse(s.confirming)
        assertNull(s.result)
        assertEquals(before, s.stats!!.purgeTargets)
    }

    @Test
    fun customModePurgesOnlySelectedAndIgnoresUnknownIds() {
        val vm = DatabaseViewModel(ready(), AppEventBus())
        vm.setMode(CleanMode.CUSTOM)
        // 没勾选：只做无损整理，不需要确认
        assertTrue(vm.uiState.value.purgeIds.isEmpty())
        vm.toggleTarget("timeline")
        vm.toggleTarget("nope")
        assertEquals(setOf("timeline"), vm.uiState.value.purgeIds)
        vm.toggleTarget("timeline")
        assertTrue(vm.uiState.value.purgeIds.isEmpty())
        vm.requestStart()
        assertFalse(vm.uiState.value.confirming)
        assertEquals(0L, vm.uiState.value.result!!.purgedRows)
    }

    @Test
    fun customSelectionNeedsConfirmAndClearsOnlyThatItem() {
        val vm = DatabaseViewModel(ready(), AppEventBus())
        vm.setMode(CleanMode.CUSTOM)
        vm.toggleTarget("timeline")
        val timelineRows = vm.uiState.value.purgeRows
        assertTrue(timelineRows > 0)
        vm.requestStart()
        assertTrue(vm.uiState.value.confirming)
        vm.confirmStart()
        val s = vm.uiState.value
        assertEquals(timelineRows, s.result!!.purgedRows)
        val after = s.stats!!.purgeTargets.associate { it.id to it.rows }
        assertEquals(0L, after["timeline"])
        assertTrue(after.getValue("daily_stats") > 0)
    }

    @Test
    fun unknownSelectedIdsAreNotSentToDaemon() {
        val vm = DatabaseViewModel(ready(), AppEventBus())
        vm.setMode(CleanMode.CUSTOM)
        // 守护进程不认识的 id 不会传下去（被 purgeIds 过滤），所以整理仍然成功
        vm.toggleTarget("nope")
        vm.requestStart()
        assertNull(vm.uiState.value.message)
        assertNotNull(vm.uiState.value.result)
    }

    @Test
    fun baseReclaimCountsWalAndFreePages() {
        val vm = DatabaseViewModel(ready(), AppEventBus())
        val files = vm.uiState.value.stats!!.files
        val expected = files.sumOf { it.walBytes + it.reclaimableBytes }
        assertEquals(expected, vm.uiState.value.baseReclaimBytes)
    }

    @Test
    fun mergeTakesBeforeFromFirstAndAfterFromSecond() {
        val first =
            DatabaseMaintainResult(
                listOf(
                    DatabaseSizeChange("core", 1_000, 800),
                    DatabaseSizeChange("usage", 500, 400),
                ),
                purgedRows = 7,
            )
        val second = DatabaseMaintainResult(listOf(DatabaseSizeChange("core", 800, 600)), 0)
        val merged = mergeMaintain(first, second)
        assertEquals(7L, merged.purgedRows)
        assertEquals(DatabaseSizeChange("core", 1_000, 600), merged.sizes[0])
        // 第二步没有的库保持第一步的整理后大小
        assertEquals(DatabaseSizeChange("usage", 500, 400), merged.sizes[1])
        assertEquals(1_500L, merged.totalBeforeBytes)
        assertEquals(1_000L, merged.totalAfterBytes)
    }

    // ---- 纯函数 ----

    @Test
    fun formatMicrosPicksUnitAndDashesMissing() {
        assertEquals("—", formatMicros(null))
        assertEquals("950 μs", formatMicros(950))
        assertEquals("1.5 ms", formatMicros(1_500))
        assertEquals("2.50 s", formatMicros(2_500_000))
    }

    @Test
    fun binderSuccessPercentIsNullWithoutAttempts() {
        assertNull(binderSuccessPercent(0, 0))
        assertEquals(98, binderSuccessPercent(126, 2))
        assertEquals(100, binderSuccessPercent(10, 0))
    }

    @Test
    fun percentTexts() {
        assertEquals("12.5%", permilleText(125))
        assertEquals("0.0%", percentText(5, 0))
        assertEquals("25.0%", percentText(1, 4))
    }

    @Test
    fun kernelLossTotalAddsAllDropCounters() {
        fun info(dropped: Long, ring: Long, overflow: Long) =
            KernelEventInfo(
                running = true,
                mode = KernelSource.AUTO,
                eventsForwarded = 10,
                eventsDropped = dropped,
                ebpfRingDrops = ring,
                rekernelOverflow = overflow,
                ebpfTrack = EbpfTrack.CORE,
                attaches = emptyList(),
                pidTableLen = 0,
                pidTablePermille = 0,
                netSpeedSource = NetSpeedSource.BPF,
                netSpeedUidCount = 0,
            )
        assertEquals(0L, info(0, 0, 0).lossTotal())
        assertEquals(6L, info(1, 2, 3).lossTotal())
    }

    @Test
    fun knownNamesMapAndUnknownFallBackToNull() {
        assertEquals(R.string.diagv4_dbname_core, dbNameRes("core"))
        assertNull(dbNameRes("other"))
        assertEquals(R.string.diagv4_purge_logs, purgeNameRes("logs"))
        assertNull(purgeNameRes("whatever"))
        assertEquals(R.string.diagv4_attach_binder, attachNameRes("binder"))
        assertNull(attachNameRes("x"))
    }
}
