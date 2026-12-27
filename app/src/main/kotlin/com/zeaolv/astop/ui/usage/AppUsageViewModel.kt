package com.zeaolv.astop.ui.usage

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.UsageEntry
import com.zeaolv.astop.sdk.UsageQuery
import com.zeaolv.astop.sdk.UsageSession
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class AppUsageData(
    val foreground: Duration,
    /** 上一个同样长度的周期的前台时长（对比用）。 */
    val previousForeground: Duration,
    val launches: Int,
    val notifications: Int,
    val wakeups: Int,
    val frozen: Duration,
    val sessionCount: Int,
    val longestSession: Duration,
    val firstUse: Instant?,
    val lastUse: Instant?,
    /** 按日前台时长，仅 7 / 30 天范围，无记录的日期补 0；今天范围为空。 */
    val days: List<DayBar>,
    /** 0～23 点每小时的前台时长（秒）。 */
    val hourly: List<Long>,
    /** 会话的打开来源及次数，次数降序。 */
    val entries: List<Pair<UsageEntry, Int>>,
    val sessions: List<UsageSession>,
    /** 会话超过上限时为 true，此时 [sessions] 不完整。 */
    val sessionsCapped: Boolean,
) {
    /** 平均每次使用时长。 */
    val averageSession: Duration
        get() = if (sessionCount > 0) foreground.dividedBy(sessionCount.toLong()) else Duration.ZERO

    val isEmpty: Boolean
        get() =
            foreground.isZero &&
                launches == 0 &&
                notifications == 0 &&
                wakeups == 0 &&
                frozen.isZero &&
                sessions.isEmpty()
}

@Immutable
data class AppUsageUiState(
    val range: UsageRange = UsageRange.TODAY,
    val enabled: Boolean = true,
    val data: AppUsageData? = null,
    val pending: Boolean = false,
    val loading: Boolean = true,
    val failed: Boolean = false,
    val message: UiMessage? = null,
)

class AppUsageViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    val key: AppKey,
    initialRange: UsageRange = UsageRange.TODAY,
    private val clock: Clock = Clock.systemDefaultZone(),
) : CoreViewModel(bus) {
    private val _state =
        MutableStateFlow(
            AppUsageUiState(range = initialRange, enabled = client.usage.settings.value.enabled)
        )
    val uiState: StateFlow<AppUsageUiState> = _state

    private var job: Job? = null

    init {
        viewModelScope.launch {
            client.usage.settings
                .map { it.enabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    _state.update { it.copy(enabled = enabled) }
                    if (enabled) load()
                    else _state.update { it.copy(loading = false, pending = false) }
                }
        }
    }

    fun setRange(range: UsageRange) {
        if (_state.value.range == range) return
        _state.update { it.copy(range = range) }
        load()
    }

    fun refresh() = load()

    fun messageShown() = _state.update { it.copy(message = null) }

    private fun load() {
        job?.cancel()
        val range = _state.value.range
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, failed = false) }
            coreCatching { query(range) }
                .onSuccess { (data, pending) ->
                    _state.update {
                        it.copy(data = data, pending = pending, loading = false, failed = false)
                    }
                    // 统计尚未就绪（守护进程还没打开 usage.db）：隔一会儿自动重查
                    if (pending) {
                        delay(PENDING_RETRY_MS)
                        load()
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(loading = false, failed = true, message = messageOf(e))
                    }
                }
        }
    }

    private suspend fun query(range: UsageRange): Pair<AppUsageData, Boolean> {
        val (startDate, window) = usageWindow(clock, range)
        val daily = client.usage.daily(window).filter { it.key == key }
        // 会话、时长与分布来自汇总（含进行中的会话），只查这个应用
        val summary = client.usage.summary(UsageQuery(window, app = key))
        val previous = client.usage.summary(UsageQuery(previousWindow(window), app = key))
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
        return AppUsageData(
            foreground = summary.total,
            previousForeground = previous.total,
            launches = daily.sumOf { it.launches },
            notifications = daily.sumOf { it.notifications },
            wakeups = daily.sumOf { it.wakeups },
            frozen = daily.fold(Duration.ZERO) { acc, d -> acc + d.frozen },
            sessionCount = summary.sessionCount,
            longestSession = summary.longestSession,
            firstUse = summary.firstUse,
            lastUse = summary.lastUse,
            days = days,
            hourly = summary.hourly.map { it.seconds },
            entries =
                summary.entries.toList().filter { it.second > 0 }.sortedByDescending { it.second },
            sessions = summary.sessions,
            sessionsCapped = summary.sessionsCapped,
        ) to summary.pending
    }
}

/** 统计尚未就绪时自动重查的间隔（毫秒）。 */
private const val PENDING_RETRY_MS = 30_000L
