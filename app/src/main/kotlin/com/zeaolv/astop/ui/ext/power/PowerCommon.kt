package com.zeaolv.astop.ui.ext.power

import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.StringRes
import com.zeaolv.astop.R
import com.zeaolv.astop.sdk.PowerAppUsage
import com.zeaolv.astop.sdk.PowerPoint
import com.zeaolv.astop.sdk.PowerSeriesPoint
import com.zeaolv.astop.sdk.TimeRange
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// 耗电统计页面共用的纯函数：时间范围、数值格式化、图表数据整理。不依赖界面，便于单元测试。

enum class PowerRange(val days: Int) {
    TODAY(1),
    WEEK(7),
    MONTH(30),
}

/** 档位对应的时间范围：从 [days] 天前（含今天）的本地零点到现在。 */
internal fun PowerRange.toTimeRange(
    clock: Clock,
    zone: ZoneId = ZoneId.systemDefault(),
): TimeRange {
    val now = clock.instant()
    val today = now.atZone(zone).toLocalDate()
    val from = today.minusDays((days - 1).toLong()).atStartOfDay(zone).toInstant()
    return TimeRange(from, if (now.isBefore(from)) from else now)
}

// 数值格式化（单位用国际通用符号，不随语言变化）

internal fun formatMah(value: Double): String =
    String.format(Locale.getDefault(), "%.0f mAh", value.finiteOrZero())

internal fun formatMw(value: Double): String =
    String.format(Locale.getDefault(), "%.0f mW", value.finiteOrZero())

internal fun formatCelsius(value: Double): String =
    String.format(Locale.getDefault(), "%.1f ℃", value.finiteOrZero())

internal fun formatMultiplier(value: Double): String =
    String.format(Locale.getDefault(), "%.3f", value.finiteOrZero())

private fun Double.finiteOrZero(): Double = if (isFinite()) this else 0.0

/** 耗电统计卡片用的紧凑时长："1h 05m"、"12m"、"<1m"；单位不随语言变化。 */
internal fun formatCompactDuration(duration: Duration): String {
    val minutes = duration.toMinutes().coerceAtLeast(0L)
    return when {
        minutes >= 60L -> String.format(Locale.US, "%dh %02dm", minutes / 60, minutes % 60)
        minutes >= 1L -> "${minutes}m"
        else -> "<1m"
    }
}

/** 日期时间（短格式，不带年份），用于图表两端与会话行。 */
internal fun formatShortDateTime(context: Context, instant: Instant): String =
    DateUtils.formatDateTime(
        context,
        instant.toEpochMilli(),
        DateUtils.FORMAT_SHOW_DATE or
            DateUtils.FORMAT_SHOW_TIME or
            DateUtils.FORMAT_ABBREV_MONTH or
            DateUtils.FORMAT_NO_YEAR,
    )

// 图表数据

/** 把应用耗电时间序列合并成不超过 [maxBars] 根柱子（按时间顺序，相邻格求和）。 */
internal fun bucketSeries(series: List<PowerSeriesPoint>, maxBars: Int): List<Double> {
    if (series.isEmpty() || maxBars <= 0) return emptyList()
    val sorted = series.sortedBy { it.time }
    val per = (sorted.size + maxBars - 1) / maxBars
    return sorted.chunked(per).map { chunk -> chunk.sumOf { it.consumedMah } }
}

// 使用过程曲线：按状态分段、预测线、息屏指标

/** 电量曲线上一段的状态，决定线型与颜色。 */
internal enum class LevelSegmentKind {
    SCREEN_ON,
    SCREEN_OFF,
    CHARGING,

    /** 数据中断（深度休眠等）：只连接中断前后两点，画虚线。 */
    GAP,
}

/** 电量曲线上的一个点；[level] 为 0~100。 */
internal data class LevelPoint(val timeMs: Long, val level: Double)

/** 同一状态的连续线段。相邻两段共用交界点，所以画出来是连起来的。 */
internal data class LevelSegment(val kind: LevelSegmentKind, val points: List<LevelPoint>)

/**
 * 按"亮屏 / 息屏 / 充电 / 中断"分段；跳过电量未知（< 0）的点，[PowerPoint.gapBefore] 为真时前一点到本点单独成 [LevelSegmentKind.GAP]。
 */
internal fun levelSegments(points: List<PowerPoint>): List<LevelSegment> {
    val out = ArrayList<LevelSegment>()
    var current: MutableList<LevelPoint>? = null
    var currentKind = LevelSegmentKind.SCREEN_ON
    var prev: LevelPoint? = null
    for (p in points) {
        if (p.level < 0) continue
        val lp = LevelPoint(p.time.toEpochMilli(), p.level.toDouble().coerceIn(0.0, 100.0))
        val kind =
            when {
                p.charging -> LevelSegmentKind.CHARGING
                p.screenOn -> LevelSegmentKind.SCREEN_ON
                else -> LevelSegmentKind.SCREEN_OFF
            }
        if (prev != null && p.gapBefore) {
            out += LevelSegment(LevelSegmentKind.GAP, listOf(prev, lp))
            current = null
        }
        var target = current
        if (target == null || kind != currentKind) {
            val fresh = ArrayList<LevelPoint>()
            // 状态切换时从上一段的末点接起；中断之后（current 为空）从本点重新开始
            if (current != null && prev != null) fresh.add(prev)
            out += LevelSegment(kind, fresh)
            current = fresh
            currentKind = kind
            target = fresh
        }
        target.add(lp)
        prev = lp
    }
    return out
}

/** 预测线终点：从 [last] 按 [estRemaining] 线性降到 0 的斜率延伸，水平范围最多 [maxHorizonMs]（避免挤扁已有数据）；无法预测返回 null。 */
internal fun forecastEnd(
    last: LevelPoint,
    estRemaining: Duration?,
    maxHorizonMs: Long,
): LevelPoint? {
    val est = estRemaining?.toMillis() ?: return null
    if (est <= 0 || last.level <= 0.0 || maxHorizonMs <= 0) return null
    val horizon = minOf(est, maxHorizonMs)
    val level = last.level * (1.0 - horizon.toDouble() / est)
    return LevelPoint(last.timeMs + horizon, level.coerceAtLeast(0.0))
}

// 前台应用图标带与里程碑预测线

/** 图标带里的一个前台应用（用户 + 包名）。 */
internal data class ForegroundApp(val userId: Int, val packageName: String)

/** 该点的前台应用；无前台应用或占位 `"none"` 为 null。 */
internal fun PowerPoint.foregroundApp(): ForegroundApp? =
    foregroundPackage
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals("none", ignoreCase = true) }
        ?.let { ForegroundApp(foregroundUserId, it) }

/** 图标带每段的最小宽度（dp）、最大段数、最大叠放层数。 */
internal const val ICON_SEGMENT_MIN_DP = 20f
internal const val ICON_SEGMENT_MAX = 16
internal const val ICON_MAX_LAYERS = 3

/** 按可用宽度（dp）把时间轴分成 1~16 段，每段至少 [ICON_SEGMENT_MIN_DP]。 */
internal fun iconSegmentCount(widthDp: Float): Int =
    if (widthDp.isFinite()) (widthDp / ICON_SEGMENT_MIN_DP).toInt().coerceIn(1, ICON_SEGMENT_MAX)
    else 1

/**
 * 把 [x0]~[x1] 均分成 [segmentCount] 段，每段收集前台应用（按用户 + 包名去重，保持首次出现顺序，最多 [maxLayers] 个）。
 *
 * 亮屏未充电且无中断的连续区间 `[a.time, b.time)` 会自动延续 `a` 的前台应用填满所跨桶，避免抽样稀疏或状态边界点 导致连续使用期间出现莫名空列。
 */
internal fun iconLaneCells(
    samples: List<PowerPoint>,
    x0: Long,
    x1: Long,
    segmentCount: Int,
    maxLayers: Int = ICON_MAX_LAYERS,
): List<List<ForegroundApp>> {
    if (segmentCount <= 0 || samples.isEmpty())
        return List(segmentCount.coerceAtLeast(0)) { emptyList() }
    val span = (x1 - x0).coerceAtLeast(1L).toDouble()
    fun bucketOf(tMs: Long): Int =
        (((tMs - x0) / span) * segmentCount).toInt().coerceIn(0, segmentCount - 1)

    val sorted = samples.sortedBy { it.time }
    val cells = List(segmentCount) { LinkedHashSet<ForegroundApp>() }

    for (p in sorted) {
        val app = p.foregroundApp() ?: continue
        cells[bucketOf(p.time.toEpochMilli())] += app
    }

    for (idx in 0 until sorted.lastIndex) {
        val a = sorted[idx]
        val b = sorted[idx + 1]
        if (!a.screenOn || a.charging || b.gapBefore) continue
        val appA = a.foregroundApp() ?: continue
        val startBucket = bucketOf(a.time.toEpochMilli())
        val endBucket = bucketOf(b.time.toEpochMilli())
        if (endBucket <= startBucket) continue
        val appB = b.foregroundApp()
        val lastFill =
            if (b.screenOn && !b.charging && (appB == null || appB == appA)) endBucket
            else (endBucket - 1).coerceAtLeast(startBucket)
        for (bucket in startBucket..lastFill) {
            cells[bucket] += appA
        }
    }

    return cells.map { it.take(maxLayers) }
}

/** 里程碑预测档位（电量百分比）。 */
internal val MILESTONE_LEVELS = listOf(70, 50, 30)

/** 一条里程碑预测线：从最后样本画到 [end]（到达该档的时刻，或被图表范围截断处）。 */
internal data class MilestoneLine(val level: Int, val end: LevelPoint)

/** 里程碑预测：斜率同 [forecastEnd]；充电中、无法预测、当前电量不高于该档时不出线；到达时刻超过 [maxTimeMs] 则截断。 */
internal fun milestoneLines(
    last: LevelPoint,
    charging: Boolean,
    estRemaining: Duration?,
    maxTimeMs: Long,
    levels: List<Int> = MILESTONE_LEVELS,
): List<MilestoneLine> {
    val est = estRemaining?.toMillis() ?: return emptyList()
    if (charging || est <= 0 || last.level <= 0.0 || maxTimeMs <= last.timeMs) {
        return emptyList()
    }
    return levels.mapNotNull { level ->
        if (last.level <= level) return@mapNotNull null
        val reachMs = last.timeMs + (est * (last.level - level) / last.level).toLong()
        if (reachMs <= maxTimeMs) {
            MilestoneLine(level, LevelPoint(reachMs, level.toDouble()))
        } else {
            val cut = last.level * (1.0 - (maxTimeMs - last.timeMs).toDouble() / est)
            MilestoneLine(level, LevelPoint(maxTimeMs, cut.coerceAtLeast(0.0)))
        }
    }
}

/** 息屏期间深睡比例换算成整数百分比（0~100）。 */
internal fun dozePercent(ratio: Double): Int =
    if (ratio.isFinite()) (ratio * 100).roundToInt().coerceIn(0, 100) else 0

/** 息屏平均功耗（W）：息屏耗电能量 / 息屏时长；没有息屏时长返回 0。 */
internal fun offPowerW(offMwh: Double, screenOff: Duration): Double {
    val hours = screenOff.seconds / 3600.0
    if (hours <= 0.0 || !offMwh.isFinite()) return 0.0
    return offMwh / hours / 1000.0
}

/** 应用耗电列表（"使用场景"）的排序方式。 */
enum class PowerAppSort(@StringRes val label: Int) {
    /** 平均功耗，高到低。 */
    POWER(R.string.ext_power_sort_by_power),

    /** 前台使用时间，长到短（默认）。 */
    TIME(R.string.ext_power_sort_by_time),

    /** 最高温度，高到低。 */
    TEMP(R.string.ext_power_sort_by_temp),
}

/** 按 [sort] 降序排列；同值时按耗电量从高到低，保证顺序稳定。 */
internal fun List<PowerAppUsage>.sortedFor(sort: PowerAppSort): List<PowerAppUsage> {
    val primary: Comparator<PowerAppUsage> =
        when (sort) {
            PowerAppSort.POWER -> compareByDescending { it.avgPowerMw }
            PowerAppSort.TIME -> compareByDescending { it.foreground.seconds }
            PowerAppSort.TEMP -> compareByDescending { it.maxTempC }
        }
    return sortedWith(primary.thenByDescending { it.consumedMah })
}

/** 平均功耗的短文本：不足 1 W 用 mW，否则用 W。 */
internal fun formatPowerShort(mw: Double): String {
    val v = if (mw.isFinite()) mw else 0.0
    return if (v < 1000.0) String.format(Locale.getDefault(), "%.0f mW", v)
    else String.format(Locale.getDefault(), "%.2f W", v / 1000.0)
}

// 耗电曲线与应用详情图表

/** 阶梯目标电量（预测终点）：避免高电量时预测线过长。 */
internal fun steppedTargetBatteryLevel(level: Int): Float =
    when {
        level >= 90 -> 80f
        level >= 85 -> 70f
        level >= 80 -> 60f
        level >= 70 -> 40f
        level >= 60 -> 20f
        else -> 0f
    }

/** 历史里程碑预测线：首次跌破 [tier]% 时按当时平均斜率预测的虚线（起点 -> 终点）。 */
internal data class HistoricalMilestone(
    val tier: Int,
    val start: LevelPoint,
    val end: LevelPoint,
)

/** 历史 70 / 50 / 30% 里程碑预测线：在 [samples]（时间升序，电量 >= 0）中找首次电量 <= 档位的点，按起点到该点的掉电斜率推算到阶梯目标电量。 */
internal fun historicalMilestoneLines(
    samples: List<PowerPoint>,
    tiers: List<Int> = MILESTONE_LEVELS,
): List<HistoricalMilestone> {
    if (samples.size < 2) return emptyList()
    val first = samples.first()
    val minTime = first.time.toEpochMilli()
    return tiers.mapNotNull { tier ->
        val hit = samples.firstOrNull { it.level <= tier } ?: return@mapNotNull null
        val hitTime = hit.time.toEpochMilli()
        if (hitTime <= minTime) return@mapNotNull null
        val dropToHit = first.level - hit.level
        val dt = hitTime - minTime
        if (dropToHit <= 0 || dt <= 0L) return@mapNotNull null
        val target = steppedTargetBatteryLevel(hit.level)
        val remainingDrop = hit.level - target
        if (remainingDrop <= 0f) return@mapNotNull null
        val slope = dropToHit.toDouble() / dt.toDouble()
        val endTime = hitTime + (remainingDrop / slope).roundToLong()
        HistoricalMilestone(
            tier = tier,
            start = LevelPoint(hitTime, hit.level.toDouble()),
            end = LevelPoint(endTime, target.toDouble()),
        )
    }
}

/** 精简的经过时长标签（用于 X 轴刻度与徽章，如 `0`、`15m`、`2h30m`）。 */
internal fun formatElapsedShort(totalSeconds: Long): String {
    if (totalSeconds <= 0L) return "0"
    val h = totalSeconds / 3600L
    val m = (totalSeconds % 3600L) / 60L
    val s = totalSeconds % 60L
    return buildString {
        if (h > 0L) append("${h}h")
        if (m > 0L) append("${m}m")
        if (h == 0L && m == 0L) append("${s}s")
    }
}

/** 从会话的 10 秒曲线点构造单个应用的“压缩使用时间”功耗柱与累计 mAh 曲线。 */
internal data class AppDetailSeries(
    val powerBars: List<Pair<Long, Int>>,
    val cumulativeMah: List<Pair<Long, Double>>,
    val durationMs: Long,
)

internal fun buildAppDetailSeries(
    app: PowerAppUsage,
    sessionPoints: List<PowerPoint>,
): AppDetailSeries {
    val sorted = sessionPoints.sortedBy { it.time }
    val rawPower = ArrayList<Pair<Long, Int>>()
    val rawCum = ArrayList<Pair<Long, Double>>()
    var elapsedMs = 0L
    var cumMah = 0.0
    var prevTimeMs: Long? = null

    for (p in sorted) {
        val tMs = p.time.toEpochMilli()
        val dtMs = if (prevTimeMs != null) (tMs - prevTimeMs).coerceIn(1_000L, 15_000L) else 10_000L
        prevTimeMs = tMs
        if (
            !p.charging &&
                p.screenOn &&
                p.foregroundPackage == app.key.packageName &&
                p.foregroundUserId == app.key.userId
        ) {
            if (rawCum.isEmpty()) {
                rawCum += 0L to 0.0
            }
            val powerMw = p.powerMw.coerceAtLeast(0.0)
            val voltMv = if (p.voltageMv > 100.0) p.voltageMv else 3850.0
            elapsedMs += dtMs
            cumMah += (powerMw / voltMv) * (dtMs / 3_600.0)
            rawPower += elapsedMs to powerMw.roundToInt()
            rawCum += elapsedMs to cumMah
        }
    }

    val fgMs = app.foreground.toMillis().coerceAtLeast(0L)
    val targetDuration = if (fgMs > 0L) fgMs else elapsedMs
    if (rawPower.size < 2 || elapsedMs <= 0L) {
        val dur = targetDuration.coerceAtLeast(1_000L)
        val avgMw = app.avgPowerMw.coerceAtLeast(0.0).roundToInt()
        val totalMah = app.consumedMah.coerceAtLeast(0.0)
        return AppDetailSeries(
            powerBars = listOf(dur / 2L to avgMw),
            cumulativeMah = listOf(0L to 0.0, dur to totalMah),
            durationMs = dur,
        )
    }

    val timeScale = if (fgMs > 0L) fgMs.toDouble() / elapsedMs.toDouble() else 1.0
    val mahScale = if (cumMah > 0.0 && app.consumedMah > 0.0) app.consumedMah / cumMah else 1.0
    val scaledPower = rawPower.map { (t, mw) -> (t * timeScale).toLong() to mw }
    val scaledCum = rawCum.map { (t, mah) -> (t * timeScale).toLong() to (mah * mahScale) }
    val binnedPower = aggregatePowerIntoDynamicBins(scaledPower)
    val finalDur = targetDuration.coerceAtLeast(scaledPower.last().first).coerceAtLeast(1_000L)
    return AppDetailSeries(
        powerBars = binnedPower,
        cumulativeMah = scaledCum,
        durationMs = finalDur,
    )
}

/** 将应用功耗点动态分桶为 12~32 根平滑柱状图。 */
internal fun aggregatePowerIntoDynamicBins(
    records: List<Pair<Long, Int>>,
    maxBins: Int = 28,
): List<Pair<Long, Int>> {
    if (records.size <= maxBins) return records
    val step = records.size.toDouble() / maxBins
    val out = ArrayList<Pair<Long, Int>>(maxBins)
    for (i in 0 until maxBins) {
        val start = floor(i * step).toInt().coerceIn(0, records.lastIndex)
        val end = floor((i + 1) * step).toInt().coerceIn(start + 1, records.size)
        var sum = 0L
        for (k in start until end) sum += records[k].second
        out += records[end - 1].first to (sum / (end - start)).toInt()
    }
    return out
}

/** 取整后的坐标轴刻度区间。 */
internal data class NiceYAxis(val min: Float, val max: Float, val ticks: List<Float>)

internal fun calculateNiceYAxis(dataMin: Float, dataMax: Float, maxTicks: Int = 5): NiceYAxis {
    if (!dataMax.isFinite() || dataMax <= dataMin) {
        val safeMax = if (!dataMax.isFinite() || dataMax <= 0f) 1f else dataMax * 1.2f
        val ticks = (0 until maxTicks).map { i -> i * safeMax / (maxTicks - 1).coerceAtLeast(1) }
        return NiceYAxis(0f, safeMax, ticks)
    }
    val range = (dataMax - dataMin).coerceAtLeast(0.001f)
    val rough = range / (maxTicks - 1).coerceAtLeast(1)
    val exp = floor(log10(rough.toDouble())).toFloat()
    val pow10 = 10f.pow(exp)
    val frac = rough / pow10
    val niceStep =
        when {
            frac <= 1f -> 1f * pow10
            frac <= 2f -> 2f * pow10
            frac <= 5f -> 5f * pow10
            else -> 10f * pow10
        }
    val axisMin = floor(dataMin / niceStep) * niceStep
    val axisMax = ceil(dataMax / niceStep) * niceStep
    val ticks = ArrayList<Float>()
    var cur = axisMin
    var guard = 0
    while (cur <= axisMax + niceStep * 0.5f && guard++ < 20) {
        ticks += cur
        cur += niceStep
    }
    if (ticks.size < 2) return NiceYAxis(0f, 1f, listOf(0f, 1f))
    return NiceYAxis(ticks.first(), ticks.last(), ticks)
}

internal fun formatThreeSigDigits(value: Float): String =
    when {
        !value.isFinite() || value == 0f -> "0.00"
        value >= 100f -> String.format(Locale.US, "%.0f", value)
        value >= 10f -> String.format(Locale.US, "%.1f", value)
        else -> String.format(Locale.US, "%.2f", value)
    }
