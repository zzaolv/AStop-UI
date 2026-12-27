package com.zeaolv.astop.ui.ext.power

import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.ExtensionsApi
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.PowerExtApi
import com.zeaolv.astop.sdk.PowerPoint
import com.zeaolv.astop.sdk.PowerSamplingState
import com.zeaolv.astop.sdk.PowerSeriesPoint
import com.zeaolv.astop.ui.MainDispatcherRule
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 耗电统计 ViewModel：用 `FakeCoreClient`，Main 调度器不受限，状态同步可读。 */
class PowerViewModelsTest {
    @get:Rule val main = MainDispatcherRule()

    /** 假客户端里扩展默认没有安装：先安装并启用 power。 */
    private suspend fun client(): FakeCoreClient {
        val c = FakeCoreClient(FakeScenario.Ready)
        c.extensions.install("power").collect {}
        c.extensions.enable("power")
        return c
    }

    @Test
    fun homeLoadsStatusSessionAndApps() = runTest {
        val vm = PowerHomeViewModel(client(), AppEventBus())
        val s = vm.uiState.value
        assertFalse(s.loading)
        assertEquals(PowerSamplingState.ACTIVE, s.status?.state)
        assertNotNull(s.session)
        assertTrue(s.points.isNotEmpty())
        // 默认按使用时间排序
        assertEquals(PowerAppSort.TIME, s.sort)
        assertEquals(s.apps.sortedByDescending { it.foreground }, s.apps)
    }

    @Test
    fun homeSortReordersWithoutReload() = runTest {
        val vm = PowerHomeViewModel(client(), AppEventBus())
        vm.setSort(PowerAppSort.POWER)
        val s = vm.uiState.value
        assertEquals(PowerAppSort.POWER, s.sort)
        assertEquals(s.apps.sortedByDescending { it.avgPowerMw }, s.apps)
        assertNotNull(s.session)
    }

    @Test
    fun homeHistorySelectAndDelete() = runTest {
        val vm = PowerHomeViewModel(client(), AppEventBus())
        vm.loadHistory()
        assertEquals(6, vm.uiState.value.history.size)

        vm.selectSession(3)
        assertEquals(3L, vm.uiState.value.selectedId)
        assertEquals(3L, vm.uiState.value.session?.session?.id)

        // 选当前会话回到实时视图
        vm.selectSession(1)
        assertEquals(0L, vm.uiState.value.selectedId)
        assertEquals(1L, vm.uiState.value.session?.session?.id)

        vm.selectSession(3)
        vm.deleteSelected()
        val s = vm.uiState.value
        assertEquals(0L, s.selectedId)
        assertEquals(R.string.ext_power_session_deleted, s.message?.res)
        assertTrue(s.history.none { it.id == 3L })
        vm.messageShown()
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun homeDeleteSessionFromHistoryKeepsViewUnlessShown() = runTest {
        val vm = PowerHomeViewModel(client(), AppEventBus())
        vm.loadHistory()
        vm.selectSession(3)
        // 删的不是正在查看的会话：仍停在原会话
        vm.deleteSession(4)
        assertEquals(3L, vm.uiState.value.selectedId)
        assertTrue(vm.uiState.value.history.none { it.id == 4L })
        // 删正在查看的会话：回到当前会话
        vm.deleteSession(3)
        assertEquals(0L, vm.uiState.value.selectedId)
        assertTrue(vm.uiState.value.history.none { it.id == 3L })
    }

    @Test
    fun failedDeletionRestoresHistoryRow() = runTest {
        val base = client()
        val result = CompletableDeferred<Boolean>()
        val api =
            object : PowerExtApi by base.extensions.power {
                override suspend fun deleteSession(id: Long) = result.await()
            }
        val client =
            object : CoreClient by base {
                override val extensions =
                    object : ExtensionsApi by base.extensions {
                        override val power = api
                    }
            }
        val vm = PowerHomeViewModel(client, AppEventBus())
        vm.loadHistory()
        vm.deleteSession(3)
        assertTrue(3L in vm.uiState.value.deletingIds)
        result.complete(false)
        assertTrue(vm.uiState.value.deletingIds.isEmpty())
        assertTrue(vm.uiState.value.history.any { it.id == 3L })
        assertNotNull(vm.uiState.value.message)
    }

    @Test
    fun compactDurationFormats() {
        assertEquals("<1m", formatCompactDuration(Duration.ofSeconds(59)))
        assertEquals("12m", formatCompactDuration(Duration.ofMinutes(12)))
        assertEquals("1h 05m", formatCompactDuration(Duration.ofMinutes(65)))
        assertEquals("10h 00m", formatCompactDuration(Duration.ofHours(10)))
    }

    @Test
    fun homeDeleteWithoutSessionDoesNothing() = runTest {
        val vm = PowerHomeViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        vm.deleteSelected()
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun homeReportsErrorWhenExtensionNotInstalled() = runTest {
        val vm = PowerHomeViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        val s = vm.uiState.value
        assertFalse(s.loading)
        assertNull(s.status)
        assertNotNull(s.error)
    }

    @Test
    fun settingsWriteConfigAndCalibration() = runTest {
        val vm = PowerSettingsViewModel(client(), AppEventBus())
        assertFalse(vm.uiState.value.loading)
        vm.setRetentionDays(60)
        assertEquals(60, vm.uiState.value.config.retentionDays)
        vm.setCalibration(true, 1.5, 0.0)
        val cal = vm.uiState.value.calibration
        assertEquals(true, cal?.dualCell)
        assertEquals(1.5, cal?.voltageMultiplier ?: 0.0, 0.0)
    }

    @Test
    fun configParseUsesDefaultsForMissingOrInvalid() {
        val c = PowerConfig.parse(mapOf("sample_interval" to "2000", "retention_days" to "abc"))
        assertEquals(PowerConfig.DEFAULT_RETENTION_DAYS, c.retentionDays)
        assertEquals(PowerConfig.DEFAULT_DAILY_RETENTION_DAYS, c.dailyRetentionDays)
    }

    @Test
    fun bucketSeriesSumsAdjacentBars() {
        val t0 = Instant.parse("2026-03-10T00:00:00Z")
        val series =
            (0 until 10).map {
                PowerSeriesPoint(t0.plus(Duration.ofMinutes(15L * it)), Duration.ZERO, 1.0, 0.0)
            }
        assertEquals(listOf(5.0, 5.0), bucketSeries(series, 2))
        assertEquals(10, bucketSeries(series, 48).size)
        assertTrue(bucketSeries(emptyList(), 4).isEmpty())
    }

    private fun statePoint(
        sec: Long,
        level: Int,
        screenOn: Boolean = true,
        charging: Boolean = false,
        gap: Boolean = false,
    ) =
        PowerPoint(
            Instant.ofEpochSecond(sec),
            level,
            800.0,
            30.0,
            1000.0,
            3900.0,
            screenOn,
            charging,
            gap,
        )

    @Test
    fun levelSegmentsSplitByStateAndShareBoundary() {
        val pts =
            listOf(
                statePoint(0, 90),
                statePoint(10, 89),
                statePoint(20, 88, screenOn = false),
                statePoint(30, 88, screenOn = false),
                statePoint(40, 87),
                statePoint(50, -1),
            )
        val segs = levelSegments(pts)
        assertEquals(
            listOf(
                LevelSegmentKind.SCREEN_ON,
                LevelSegmentKind.SCREEN_OFF,
                LevelSegmentKind.SCREEN_ON,
            ),
            segs.map { it.kind },
        )
        // 相邻两段共用交界点；未知电量的点被跳过
        assertEquals(listOf(0L, 10_000L), segs[0].points.map { it.timeMs })
        assertEquals(listOf(10_000L, 20_000L, 30_000L), segs[1].points.map { it.timeMs })
        assertEquals(listOf(30_000L, 40_000L), segs[2].points.map { it.timeMs })
    }

    @Test
    fun levelSegmentsMakeGapSegmentAndChargingSegment() {
        val pts =
            listOf(
                statePoint(0, 80),
                statePoint(600, 79, gap = true),
                statePoint(610, 80, charging = true),
            )
        val segs = levelSegments(pts)
        assertEquals(
            listOf(
                LevelSegmentKind.SCREEN_ON,
                LevelSegmentKind.GAP,
                LevelSegmentKind.SCREEN_ON,
                LevelSegmentKind.CHARGING,
            ),
            segs.map { it.kind },
        )
        // 中断前的点只有一个，中断后重新开始，不与中断前连接
        assertEquals(1, segs[0].points.size)
        assertEquals(listOf(0L, 600_000L), segs[1].points.map { it.timeMs })
        assertEquals(listOf(600_000L), segs[2].points.map { it.timeMs })
        assertEquals(listOf(600_000L, 610_000L), segs[3].points.map { it.timeMs })
        assertTrue(levelSegments(emptyList()).isEmpty())
    }

    @Test
    fun forecastEndIsCappedAndInterpolated() {
        val last = LevelPoint(1_000_000L, 50.0)
        // 预计 10 小时耗尽，水平范围最多 1 小时：1 小时后还剩 45%
        val capped = forecastEnd(last, Duration.ofHours(10), Duration.ofHours(1).toMillis())
        assertEquals(1_000_000L + 3_600_000L, capped?.timeMs)
        assertEquals(45.0, capped?.level ?: -1.0, 1e-9)
        // 范围足够时降到 0
        val full = forecastEnd(last, Duration.ofHours(2), Duration.ofHours(5).toMillis())
        assertEquals(0.0, full?.level ?: -1.0, 1e-9)
        assertNull(forecastEnd(last, null, 1_000))
        assertNull(forecastEnd(last, Duration.ZERO, 1_000))
        assertNull(forecastEnd(LevelPoint(0, 0.0), Duration.ofHours(1), 1_000))
    }

    @Test
    fun nearestIndexPicksClosestSample() {
        val times = longArrayOf(0, 10, 20, 100)
        assertEquals(0, nearestIndex(times, -5))
        assertEquals(1, nearestIndex(times, 12))
        assertEquals(2, nearestIndex(times, 16))
        assertEquals(3, nearestIndex(times, 70))
        assertEquals(-1, nearestIndex(longArrayOf(), 5))
    }

    @Test
    fun screenOffMetrics() {
        assertEquals(90, dozePercent(0.9))
        assertEquals(100, dozePercent(1.5))
        assertEquals(0, dozePercent(Double.NaN))
        // 346 mWh 在 10 小时内：0.0346 W
        assertEquals(0.0346, offPowerW(346.0, Duration.ofHours(10)), 1e-9)
        assertEquals(0.0, offPowerW(10.0, Duration.ZERO), 0.0)
        assertEquals("500 mW", formatPowerShort(500.0))
    }
}
