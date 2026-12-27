package com.zeaolv.astop.ui.core

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.Overview
import com.zeaolv.astop.sdk.RankingKind
import com.zeaolv.astop.sdk.TimeRange
import com.zeaolv.astop.sdk.TimelineKind
import com.zeaolv.astop.sdk.TimelineReason
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.coreCatching
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

/** 最近事件的一行（结果级）。 */
@Immutable
data class RecentEvent(
    val key: AppKey,
    val kind: TimelineKind,
    val reason: TimelineReason?,
    val time: Instant,
)

/** 使用摘要：今日使用时长与最常用应用。 */
@Immutable data class UsageSummary(val todayForeground: Duration, val topApp: AppKey?)

/** 「核心」页状态：最近事件、使用摘要。 */
@Immutable
data class CoreUiState(
    val recent: List<RecentEvent> = emptyList(),
    val usageEnabled: Boolean = true,
    val usage: UsageSummary? = null,
)

/** 「核心」页 ViewModel：概览计数变化（冻结 / 解冻发生）时刷新最近事件与使用摘要。 类名带 Hub 以免与 `ui.common.CoreViewModel` 基类重名。 */
@OptIn(ExperimentalCoroutinesApi::class)
class CoreHubViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: ZoneId = ZoneId.systemDefault(),
) : CoreViewModel(bus) {

    private val overviewSource: Flow<Overview?> =
        client.status.core
            .map { it.daemon.level }
            .distinctUntilChanged()
            .flatMapLatest {
                client.status.overview.map<Overview, Overview?> { it }.catch { emit(null) }
            }

    val uiState: StateFlow<CoreUiState> =
        combine(
                overviewSource
                    .map { o ->
                        o?.let {
                            listOf(
                                it.totalApps,
                                it.foregroundCount,
                                it.backgroundCount,
                                it.frozenCount,
                                it.freezeCountSinceBoot,
                            )
                        }
                    }
                    .distinctUntilChanged()
                    .mapLatest { loadRecent() to loadUsage() },
                client.usage.settings,
            ) { (recent, usage), usageSettings ->
                CoreUiState(recent = recent, usageEnabled = usageSettings.enabled, usage = usage)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CoreUiState())

    private suspend fun loadRecent(): List<RecentEvent> = coreCatching {
        client.apps.timeline(null, null, RECENT_LIMIT)
    }
        .getOrNull()
        ?.items
        ?.map { RecentEvent(it.key, it.kind, it.reason, it.time) }
        .orEmpty()

    private suspend fun loadUsage(): UsageSummary? = coreCatching {
        val today = clock.instant().atZone(zone).toLocalDate()
        val from = today.atStartOfDay(zone).toInstant()
        val range = TimeRange(from, from.plus(Duration.ofDays(1)))
        val ranking = client.usage.ranking(range, RankingKind.FOREGROUND_TIME)
        UsageSummary(
            todayForeground = Duration.ofSeconds(ranking.sumOf { it.value }),
            topApp = ranking.maxByOrNull { it.value }?.key,
        )
    }
        .getOrNull()

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val RECENT_LIMIT = 3
    }
}
