package com.zeaolv.astop.ui.usage

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.AppInfoSource
import com.zeaolv.astop.data.NoAppInfo
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.data.UsageCacheKey
import com.zeaolv.astop.data.UsageSnapshot
import com.zeaolv.astop.data.ViewPrefs
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.RankingKind
import com.zeaolv.astop.sdk.TimeRange
import com.zeaolv.astop.sdk.UsageQuery
import com.zeaolv.astop.ui.common.AppDispatchers
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class UsageRange(val days: Int) {
    TODAY(1),
    WEEK(7),
    MONTH(30),
}

@Immutable data class DayBar(val date: LocalDate, val seconds: Long)

/** 排行条目；[value] 的单位随 [UsageUiState.rankingKind]：时长类为秒，其余为次数。 */
@Immutable data class RankItem(val key: AppKey, val value: Long)

/** 一个分类的前台时长；[category] 为 null 表示未声明分类。 */
@Immutable data class CategoryItem(val category: Int?, val seconds: Long)

@Immutable
data class UsageData(
    val total: Duration,
    /** 上一个同样长度的周期的总时长（对比用）。 */
    val previousTotal: Duration,
    val sessions: Int,
    /** 按日汇总（合并重叠），仅 7 / 30 天范围，无记录的日期补 0；今天范围为空。 */
    val days: List<DayBar>,
    /** 0～23 点每小时的前台时长（秒）。 */
    val hourly: List<Long>,
    val screenOns: Int,
    val unlocks: Int,
    val firstUnlock: Instant?,
    val ranking: List<RankItem>,
    val categories: List<CategoryItem>,
) {
    val isEmpty: Boolean
        get() = total.isZero && ranking.isEmpty() && screenOns == 0 && unlocks == 0
}

@Immutable
data class UsageUiState(
    val range: UsageRange = UsageRange.TODAY,
    val enabled: Boolean = true,
    val excludeLauncher: Boolean = true,
    val rankingKind: RankingKind = RankingKind.FOREGROUND_TIME,
    val data: UsageData? = null,
    val pending: Boolean = false,
    val loading: Boolean = true,
    val failed: Boolean = false,
    val message: UiMessage? = null,
)

/** [range] 的查询窗口：本地时区起始日 0 点到明天 0 点；返回起始日与窗口。 */
internal fun usageWindow(clock: Clock, range: UsageRange): Pair<LocalDate, TimeRange> {
    val zone = clock.zone
    val today = clock.instant().atZone(zone).toLocalDate()
    val startDate = today.minusDays(range.days - 1L)
    val window =
        TimeRange(
            startDate.atStartOfDay(zone).toInstant(),
            today.plusDays(1).atStartOfDay(zone).toInstant(),
        )
    return startDate to window
}

/** 从 [start] 起连续 [days] 天的柱，没有记录的日期补 0。 */
internal fun fillDays(start: LocalDate, days: Int, perDay: Map<LocalDate, Long>): List<DayBar> =
    (0 until days).map {
        val d = start.plusDays(it.toLong())
        DayBar(d, perDay[d] ?: 0L)
    }

/** 上一个周期：紧挨在 [window] 之前、长度相同。 */
internal fun previousWindow(window: TimeRange): TimeRange {
    val len = Duration.between(window.from, window.to)
    return TimeRange(window.from.minus(len), window.from)
}

class UsageViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val clock: Clock = Clock.systemUTC(),
    private val appInfo: AppInfoSource = NoAppInfo,
    private val viewPrefs: ViewPrefs = ViewPrefs(),
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : CoreViewModel(bus) {
    private val initialEnabled = client.usage.settings.value.enabled
    private val initialExcludeLauncher = viewPrefs.usageExcludeLauncher.value
    private val initialCached =
        if (initialEnabled) {
            cache.getUsage(
                UsageCacheKey(
                    UsageRange.TODAY,
                    initialExcludeLauncher,
                    RankingKind.FOREGROUND_TIME,
                )
            )
        } else {
            null
        }

    private val _state =
        MutableStateFlow(
            UsageUiState(
                enabled = initialEnabled,
                excludeLauncher = initialExcludeLauncher,
                data = initialCached?.value?.data,
                pending = initialCached?.value?.pending ?: false,
                loading = initialEnabled && initialCached == null,
            )
        )
    val uiState: StateFlow<UsageUiState> = _state

    private var job: Job? = null

    init {
        viewModelScope.launch {
            cache.usageDeleted.collect {
                job?.cancel()
                _state.update { it.copy(data = null, pending = false) }
                if (_state.value.enabled) load(force = true)
            }
        }
        // 记录开关变化时同步状态；开启（含首次）时加载数据
        viewModelScope.launch {
            client.usage.settings
                .map { it.enabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    _state.update { it.copy(enabled = enabled) }
                    if (enabled) load(force = false)
                    else _state.update { it.copy(loading = false, pending = false) }
                }
        }
    }

    fun setRange(range: UsageRange) {
        if (_state.value.range == range) return
        _state.update { it.copy(range = range) }
        load(force = false)
    }

    fun setExcludeLauncher(value: Boolean) {
        if (_state.value.excludeLauncher == value) return
        viewPrefs.setUsageExcludeLauncher(value)
        _state.update { it.copy(excludeLauncher = value) }
        load(force = false)
    }

    fun setRankingKind(kind: RankingKind) {
        if (_state.value.rankingKind == kind) return
        _state.update { it.copy(rankingKind = kind) }
        load(force = false)
    }

    fun refresh() = load(force = true)

    fun messageShown() = _state.update { it.copy(message = null) }

    private fun load(force: Boolean = false) {
        job?.cancel()
        val s = _state.value
        val key = UsageCacheKey(s.range, s.excludeLauncher, s.rankingKind)
        val cached = cache.getUsage(key)
        if (cached != null) {
            _state.update {
                it.copy(
                    data = cached.value.data,
                    pending = cached.value.pending,
                    loading = false,
                    failed = false,
                )
            }
            if (
                !force &&
                    !cached.value.pending &&
                    cache.isFresh(cached, PageSnapshotCache.CONFIG_FRESH_MS)
            ) {
                return
            }
        }
        job = viewModelScope.launch {
            if (cached == null) {
                _state.update { it.copy(loading = true, failed = false) }
            }
            coreCatching { query(s.range, s.excludeLauncher, s.rankingKind) }
                .onSuccess { (data, pending) ->
                    cache.putUsage(key, UsageSnapshot(data, pending))
                    _state.update {
                        it.copy(data = data, pending = pending, loading = false, failed = false)
                    }
                    // 统计尚未就绪（守护进程还没打开 usage.db）：隔一会儿自动重查
                    if (pending) {
                        delay(PENDING_RETRY_MS)
                        load(force = true)
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(loading = false, failed = true, message = messageOf(e))
                    }
                }
        }
    }

    private suspend fun query(
        range: UsageRange,
        excludeLauncher: Boolean,
        kind: RankingKind,
    ): Pair<UsageData, Boolean> = coroutineScope {
        val (startDate, window) = usageWindow(clock, range)
        // 并行预热已安装应用分类缓存与桌面包集合，避免分类汇总时逐应用串行 Binder IPC
        val installedDeferred = async { appInfo.installedApps() }
        val exclude = if (excludeLauncher) appInfo.launcherPackages() else emptySet()
        val summaryDeferred = async {
            client.usage.summary(UsageQuery(window, excludePackages = exclude))
        }
        val previousDeferred = async {
            client.usage.summary(UsageQuery(previousWindow(window), excludePackages = exclude))
        }
        val rankingDeferred =
            if (kind == RankingKind.FOREGROUND_TIME) {
                null
            } else {
                async { client.usage.ranking(window, kind) }
            }
        val summary = summaryDeferred.await()
        val previous = previousDeferred.await()
        val rawRanking = rankingDeferred?.await()
        installedDeferred.await()
        withContext(AppDispatchers.compute) {
            val ranking =
                if (rawRanking == null) {
                    summary.apps.map { RankItem(it.key, it.foreground.seconds) }
                } else {
                    rawRanking
                        .filter { it.key.packageName !in exclude }
                        .map { RankItem(it.key, it.value) }
                }
            val categories =
                summary.apps
                    .groupBy { appInfo.category(it.key.packageName) }
                    .map { (cat, apps) -> CategoryItem(cat, apps.sumOf { it.foreground.seconds }) }
                    .filter { it.seconds > 0 }
                    .sortedByDescending { it.seconds }
            val days =
                if (range.days > 1) {
                    fillDays(
                        startDate,
                        range.days,
                        summary.daily.associate { it.date to it.foreground.seconds },
                    )
                } else {
                    emptyList()
                }
            UsageData(
                total = summary.total,
                previousTotal = previous.total,
                sessions = summary.sessionCount,
                days = days,
                hourly = summary.hourly.map { it.seconds },
                screenOns = summary.screenOns,
                unlocks = summary.unlocks,
                firstUnlock = summary.firstUnlock,
                ranking =
                    ranking
                        .filter { it.value > 0 }
                        .sortedByDescending { it.value }
                        .take(RANK_LIMIT),
                categories = categories,
            ) to summary.pending
        }
    }

    private companion object {
        const val PENDING_RETRY_MS = 30_000L
        const val RANK_LIMIT = 10
    }
}
