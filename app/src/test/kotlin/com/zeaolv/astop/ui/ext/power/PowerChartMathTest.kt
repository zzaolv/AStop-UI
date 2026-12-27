package com.zeaolv.astop.ui.ext.power

import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.PowerAppUsage
import com.zeaolv.astop.sdk.PowerPoint
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 里程碑预测线与前台应用图标带的纯函数。 */
class PowerChartMathTest {
    private val last = LevelPoint(1_000_000L, 80.0)

    @Test
    fun milestoneTimesFollowForecastSlope() {
        // 剩余 8 小时从 80% 降到 0%：每 1% 约 6 分钟
        val est = Duration.ofHours(8)
        val lines = milestoneLines(last, false, est, Long.MAX_VALUE)
        assertEquals(listOf(70, 50, 30), lines.map { it.level })
        val perPercentMs = est.toMillis() / 80.0
        for (m in lines) {
            assertEquals(last.timeMs + (80 - m.level) * perPercentMs, m.end.timeMs.toDouble(), 2.0)
            assertEquals(m.level.toDouble(), m.end.level, 1e-9)
        }
    }

    @Test
    fun milestoneNotDrawnWhileCharging() {
        assertTrue(milestoneLines(last, true, Duration.ofHours(8), Long.MAX_VALUE).isEmpty())
    }

    @Test
    fun milestoneNotDrawnWithoutEstimate() {
        assertTrue(milestoneLines(last, false, null, Long.MAX_VALUE).isEmpty())
        assertTrue(milestoneLines(last, false, Duration.ZERO, Long.MAX_VALUE).isEmpty())
    }

    @Test
    fun milestoneSkippedWhenLevelAtOrBelowTier() {
        val low = LevelPoint(0L, 50.0)
        val lines = milestoneLines(low, false, Duration.ofHours(5), Long.MAX_VALUE)
        assertEquals(listOf(30), lines.map { it.level })
        val atTier = LevelPoint(0L, 30.0)
        assertTrue(milestoneLines(atTier, false, Duration.ofHours(5), 9_999_999L).isEmpty())
    }

    @Test
    fun milestoneTruncatedAtChartEdge() {
        val est = Duration.ofHours(8)
        val maxTime = last.timeMs + Duration.ofHours(1).toMillis()
        val lines = milestoneLines(last, false, est, maxTime)
        val m70 = lines.first { it.level == 70 }
        val m30 = lines.first { it.level == 30 }
        // 70% 在约 1 小时 + 之内到达（80->70 需 1 小时），刚好落在边界上
        assertEquals(70.0, m70.end.level, 0.01)
        // 30% 超出范围：截断在边界，电量是边界处预测值
        assertEquals(maxTime, m30.end.timeMs)
        assertEquals(70.0, m30.end.level, 0.01)
    }

    @Test
    fun iconSegmentCountClamps() {
        assertEquals(1, iconSegmentCount(10f))
        assertEquals(7, iconSegmentCount(150f))
        assertEquals(16, iconSegmentCount(1000f))
    }

    private fun point(
        sec: Long,
        pkg: String?,
        user: Int = 0,
        screenOn: Boolean = true,
        charging: Boolean = false,
        gapBefore: Boolean = false,
    ) =
        PowerPoint(
            time = Instant.ofEpochSecond(sec),
            level = 50,
            powerMw = 0.0,
            tempC = 30.0,
            remainMah = 0.0,
            voltageMv = 0.0,
            screenOn = screenOn,
            charging = charging,
            gapBefore = gapBefore,
            foregroundPackage = pkg,
            foregroundUserId = user,
        )

    @Test
    fun iconLaneDedupesPerSegmentAndLimitsLayers() {
        val samples =
            listOf(
                point(0, "a"),
                point(1, "a"),
                point(2, "a", user = 10),
                point(3, null),
                point(50, "b"),
                point(99, "c"),
            ) + (0 until 8).map { point(4L + it, "p$it") }
        val cells = iconLaneCells(samples, 0L, 100_000L, 2)
        assertEquals(2, cells.size)
        // 前半段：a、a(用户 10)、p0..p7 去重后超过 3 个，只留前 3 个（ICON_MAX_LAYERS = 3）
        assertEquals(3, cells[0].size)
        assertEquals(ForegroundApp(0, "a"), cells[0][0])
        assertEquals(ForegroundApp(10, "a"), cells[0][1])
        assertEquals(listOf("b", "c"), cells[1].map { it.packageName })
    }

    @Test
    fun iconLaneFillsContinuousScreenOnIntervalsWithoutEmptyColumns() {
        // 0s 到 90s 持续亮屏使用应用 a，中间无采样点，应覆盖全部跨越的桶而不产生空列
        val samples = listOf(point(0, "com.app.a"), point(90, "com.app.a"))
        val cells = iconLaneCells(samples, 0L, 100_000L, 5)
        assertEquals(5, cells.size)
        assertTrue(cells.all { it == listOf(ForegroundApp(0, "com.app.a")) })
    }

    @Test
    fun iconLaneDoesNotBridgeAcrossScreenOffChargingOrGap() {
        val screenOffGap =
            listOf(
                point(0, "com.a", screenOn = false),
                point(80, "com.b", screenOn = true),
            )
        val cellsOff = iconLaneCells(screenOffGap, 0L, 100_000L, 5)
        assertTrue(cellsOff[1].isEmpty())
        assertTrue(cellsOff[2].isEmpty())

        val chargingGap =
            listOf(
                point(0, "com.a", charging = true),
                point(80, "com.b", charging = false),
            )
        val cellsChg = iconLaneCells(chargingGap, 0L, 100_000L, 5)
        assertTrue(cellsChg[1].isEmpty())
        assertTrue(cellsChg[2].isEmpty())

        val brokenGap =
            listOf(
                point(0, "com.a"),
                point(80, "com.b", gapBefore = true),
            )
        val cellsGap = iconLaneCells(brokenGap, 0L, 100_000L, 5)
        assertTrue(cellsGap[1].isEmpty())
        assertTrue(cellsGap[2].isEmpty())
    }

    @Test
    fun iconLaneIgnoresNonePlaceholderPackage() {
        val cells = iconLaneCells(listOf(point(0, "none"), point(50, "NONE")), 0L, 100_000L, 3)
        assertTrue(cells.all { it.isEmpty() })
    }

    @Test
    fun iconLaneEmptyWithoutForeground() {
        val cells = iconLaneCells(listOf(point(0, null), point(10, null)), 0L, 10_000L, 3)
        assertTrue(cells.all { it.isEmpty() })
    }

    @Test
    fun historicalMilestonesStartAtFirstDropBelowTier() {
        fun lv(sec: Long, level: Int) =
            PowerPoint(
                time = Instant.ofEpochSecond(sec),
                level = level,
                powerMw = 1500.0,
                tempC = 32.0,
                remainMah = 3000.0,
                voltageMv = 3900.0,
                screenOn = true,
                charging = false,
                gapBefore = false,
                foregroundPackage = "com.a",
            )
        // 从 100% 在 3000s 降到 70%（每 1% = 100s），再在 5000s 降到 50%
        val samples = listOf(lv(0, 100), lv(1500, 85), lv(3000, 70), lv(5000, 50))
        val lines = historicalMilestoneLines(samples)
        assertEquals(listOf(70, 50), lines.map { it.tier })
        val m70 = lines.first { it.tier == 70 }
        assertEquals(3_000_000L, m70.start.timeMs)
        assertEquals(70.0, m70.start.level, 1e-6)
        // 70% 的阶梯目标为 40%（再降 30% * 100s = 3000s -> 6000s）
        assertEquals(40.0, m70.end.level, 1e-6)
        assertEquals(6_000_000L, m70.end.timeMs)
    }

    @Test
    fun appDetailSeriesBuildsNormalizedPowerAndCumulativeMah() {
        val key = AppKey(0, "com.demo")
        val usage =
            PowerAppUsage(
                key = key,
                foreground = Duration.ofSeconds(30),
                runtime = Duration.ofSeconds(60),
                frozen = Duration.ofSeconds(10),
                background = Duration.ofSeconds(20),
                consumedMah = 12.0,
                energyMwh = 46.2,
                avgPowerMw = 2000.0,
                minPowerMw = 1000.0,
                maxPowerMw = 3000.0,
                offMah = 0.5,
                offCpu = Duration.ZERO,
                minTempC = 30.0,
                maxTempC = 36.0,
                avgTempC = 33.0,
            )
        val pts =
            listOf(
                PowerPoint(
                    Instant.ofEpochSecond(10),
                    80,
                    1000.0,
                    31.0,
                    3000.0,
                    4000.0,
                    true,
                    false,
                    false,
                    "com.demo",
                    0,
                ),
                PowerPoint(
                    Instant.ofEpochSecond(20),
                    80,
                    2000.0,
                    33.0,
                    2995.0,
                    4000.0,
                    true,
                    false,
                    false,
                    "com.demo",
                    0,
                ),
                PowerPoint(
                    Instant.ofEpochSecond(30),
                    79,
                    3000.0,
                    35.0,
                    2990.0,
                    4000.0,
                    true,
                    false,
                    false,
                    "com.demo",
                    0,
                ),
            )
        val series = buildAppDetailSeries(usage, pts)
        assertEquals(3, series.powerBars.size)
        assertEquals(30_000L, series.durationMs)
        assertEquals(12.0, series.cumulativeMah.last().second, 1e-6)
    }

    @Test
    fun niceYAxisProducesMonotonicTicksCoveringMax() {
        val axis = calculateNiceYAxis(0f, 3.7f, maxTicks = 5)
        assertTrue(axis.max >= 3.7f)
        assertTrue(axis.ticks.size >= 2)
        assertEquals(0f, axis.min, 1e-6f)
    }
}
