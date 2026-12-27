package com.zeaolv.astop.ui.events

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.EventsSnapshot
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.TimelineEntry
import com.zeaolv.astop.sdk.TimelineKind
import com.zeaolv.astop.ui.common.AppDispatchers
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 事件类型筛选；"暂停冻结"同时覆盖暂停与恢复。 */
enum class EventFilter(val kinds: Set<TimelineKind>?) {
    ALL(null),
    FREEZE(setOf(TimelineKind.FREEZE)),
    UNFREEZE(setOf(TimelineKind.UNFREEZE)),
    PROCESS_ENDED(setOf(TimelineKind.PROCESS_ENDED)),
    PAUSED(setOf(TimelineKind.FREEZE_PAUSED, TimelineKind.FREEZE_RESUMED));

    fun matches(entry: TimelineEntry): Boolean = kinds == null || entry.kind in kinds
}

/** 展示方式：按应用聚合 / 按日期时间线。 */
enum class EventView {
    BY_APP,
    TIMELINE,
}

/** "按应用"视图的一张卡片：该应用已加载记录的数量与最新一条。 */
@Immutable data class AppEventGroup(val key: AppKey, val count: Int, val latest: TimelineEntry)

@Immutable
data class EventsUiState(
    val filter: EventFilter = EventFilter.ALL,
    val view: EventView = EventView.BY_APP,
    /** 通过筛选的记录，时间倒序。 */
    val items: List<TimelineEntry> = emptyList(),
    /** [items] 按应用聚合，按最新记录时间倒序。 */
    val groups: List<AppEventGroup> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val message: UiMessage? = null,
)

/** 时间线视图的列表项：日期分隔 + 记录行。 */
sealed interface TimelineListItem {
    val key: String

    data class Day(val date: LocalDate) : TimelineListItem {
        override val key: String = "day-$date"
    }

    /** [first] / [last] 为该日的首 / 末行（竖线从首行圆点起、到末行止）。 */
    data class Row(
        val index: Int,
        val entry: TimelineEntry,
        val first: Boolean,
        val last: Boolean,
    ) : TimelineListItem {
        override val key: String =
            "ev-$index-${entry.time.toEpochMilli()}-${entry.key.userId}-" +
                "${entry.key.packageName}-${entry.kind.ordinal}"
    }
}

/** 按应用聚合；输入为时间倒序，输出按各应用最新记录倒序。 */
internal fun groupByApp(items: List<TimelineEntry>): List<AppEventGroup> {
    val latest = LinkedHashMap<AppKey, TimelineEntry>()
    val counts = HashMap<AppKey, Int>()
    for (e in items) {
        if (e.key !in latest) latest[e.key] = e
        counts[e.key] = (counts[e.key] ?: 0) + 1
    }
    return latest.map { (k, e) -> AppEventGroup(k, counts.getValue(k), e) }
}

/** 按本地日期分组，插入日期分隔项。 */
internal fun groupByDay(items: List<TimelineEntry>, zone: ZoneId): List<TimelineListItem> {
    val out = ArrayList<TimelineListItem>(items.size + 8)
    var day: LocalDate? = null
    items.forEachIndexed { i, e ->
        val d = e.time.atZone(zone).toLocalDate()
        if (d != day) {
            day = d
            out += TimelineListItem.Day(d)
        }
        val nextDay = items.getOrNull(i + 1)?.time?.atZone(zone)?.toLocalDate()
        out +=
            TimelineListItem.Row(
                i,
                e,
                first = out.last() is TimelineListItem.Day,
                last = nextDay != d,
            )
    }
    return out
}

/**
 * 最近事件：游标分页读取时间线，筛选在已加载数据上做，不够时继续翻页（有上限）。
 *
 * [app] 非空时只读这个应用的记录（应用事件页），视图固定为时间线。
 */
class EventsViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val app: AppKey? = null,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : CoreViewModel(bus) {
    private val raw = ArrayList<TimelineEntry>()
    private var cursor: String? = null
    private var job: Job? = null

    private val initialEntry = cache.getEvents(app)

    private val _state =
        MutableStateFlow(
            initialEntry?.value?.let { snap ->
                raw.addAll(snap.raw)
                cursor = snap.nextCursor
                EventsUiState(
                    view = if (app != null) EventView.TIMELINE else EventView.BY_APP,
                    items = snap.raw,
                    groups = groupByApp(snap.raw),
                    loading = false,
                    endReached = snap.nextCursor == null,
                )
            } ?: EventsUiState(view = if (app != null) EventView.TIMELINE else EventView.BY_APP)
        )
    val uiState: StateFlow<EventsUiState> = _state

    init {
        when {
            initialEntry == null -> load(reset = true, clearExisting = true)
            !cache.isFresh(initialEntry, PageSnapshotCache.EVENTS_FRESH_MS) ->
                load(reset = true, clearExisting = false)
        }
    }

    fun setFilter(filter: EventFilter) {
        if (_state.value.filter == filter) return
        _state.update { it.copy(filter = filter) }
        publishSync()
        // 已加载的匹配项不够时继续翻页。
        if (_state.value.items.size < TARGET_MATCHES) loadMore()
    }

    fun setView(view: EventView) = _state.update { it.copy(view = view) }

    fun refresh() = load(reset = true, clearExisting = _state.value.items.isEmpty())

    fun loadMore() {
        if (cursor == null) return
        val s = _state.value
        if (s.loading || s.loadingMore) return
        load(reset = false)
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    private fun load(reset: Boolean, clearExisting: Boolean = reset) {
        job?.cancel()
        job = viewModelScope.launch {
            val working: ArrayList<TimelineEntry>
            var nextCursor: String?
            var filter = _state.value.filter
            var matchedCount: Int
            var goal: Int
            if (reset) {
                working = ArrayList(PAGE)
                nextCursor = null
                matchedCount = 0
                goal = TARGET_MATCHES
                _state.update { it.copy(loading = true, loadingMore = false) }
                if (clearExisting) {
                    cursor = null
                    raw.clear()
                    _state.update {
                        it.copy(
                            items = emptyList(),
                            groups = emptyList(),
                            endReached = false,
                        )
                    }
                }
            } else {
                working = raw
                nextCursor = cursor
                matchedCount = working.count(filter::matches)
                goal = matchedCount + TARGET_MATCHES
                _state.update { it.copy(loadingMore = true) }
            }
            var pages = 0
            do {
                val page = coreCatching {
                    client.apps.timeline(app, nextCursor, PAGE)
                }
                    .getOrElse { e ->
                        _state.update {
                            it.copy(loading = false, loadingMore = false, message = messageOf(e))
                        }
                        return@launch
                    }
                nextCursor = page.nextCursor
                working.addAll(page.items)
                if (filter != _state.value.filter) {
                    filter = _state.value.filter
                    matchedCount = working.count(filter::matches)
                    goal = TARGET_MATCHES
                } else {
                    matchedCount += page.items.count(filter::matches)
                }
                pages++
                if (reset && pages == 1) {
                    cache.putEvents(app, EventsSnapshot(page.items, page.nextCursor))
                }
                if (reset) {
                    raw.clear()
                    raw.addAll(working)
                }
                cursor = nextCursor
                if (pages == 1) {
                    publishOffMain()
                }
            } while (nextCursor != null && pages < MAX_PAGES && matchedCount < goal)
            if (pages > 1) {
                publishOffMain()
            }
            _state.update {
                it.copy(loading = false, loadingMore = false, endReached = cursor == null)
            }
        }
    }

    private fun publishSync(loading: Boolean = _state.value.loading) {
        val filter = _state.value.filter
        val items = raw.filter(filter::matches)
        _state.update {
            it.copy(
                items = items,
                groups = groupByApp(items),
                loading = loading,
                endReached = cursor == null && !loading,
            )
        }
    }

    private suspend fun publishOffMain() {
        val filter = _state.value.filter
        val snapshot = raw.toList()
        val (items, groups) =
            withContext(AppDispatchers.compute) {
                val filtered = snapshot.filter(filter::matches)
                filtered to groupByApp(filtered)
            }
        // 计算期间筛选可能已切换，setFilter 已按当前 raw 发布了新结果。
        if (_state.value.filter != filter) return
        _state.update {
            it.copy(
                items = items,
                groups = groups,
                endReached = cursor == null,
            )
        }
    }

    private companion object {
        const val PAGE = 50
        const val TARGET_MATCHES = 30
        const val MAX_PAGES = 10
    }
}
