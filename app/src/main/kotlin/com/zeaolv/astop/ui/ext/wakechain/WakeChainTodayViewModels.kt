package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.AppInfoSource
import com.zeaolv.astop.data.NoAppInfo
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.WakeEffect
import com.zeaolv.astop.sdk.WakeEvent
import com.zeaolv.astop.sdk.WakeEventQuery
import com.zeaolv.astop.sdk.WakeFromEventScope
import com.zeaolv.astop.sdk.WakePackageStat
import com.zeaolv.astop.sdk.WakeStats
import com.zeaolv.astop.ui.apps.AppScope
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import java.time.Clock
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val PAGE = 50

/** `stats` 的 `topN` 上限：扩展一次最多返回的目标应用数。 */
private const val TOP_TARGETS = 50

/** 放行数 = 总数减拦截数。 */
internal val WakePackageStat.allowed: Long
    get() = total - blocked

/** 单应用今日记录的本地筛选档位。 */
enum class WakeTodayRecordFilter {
    ALL,
    BLOCKED,
    ALLOWED,
}

/** 附带名称与系统应用标记的今日目标统计行，用于本地搜索与范围筛选。 */
@Immutable
data class WakeTodayTargetItem(
    val stat: WakePackageStat,
    val label: String,
    val isSystem: Boolean,
)

@Immutable
data class WakeTodayState(
    val loading: Boolean = true,
    val stats: WakeStats? = null,
    val query: String = "",
    val scope: AppScope = AppScope.ALL,
    val targets: List<WakeTodayTargetItem> = emptyList(),
    val unavailable: Boolean = false,
    val message: UiMessage? = null,
)

class WakeTodayViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val appInfo: AppInfoSource = NoAppInfo,
) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(WakeTodayState())
    val uiState: StateFlow<WakeTodayState> = _state.asStateFlow()

    private var allTargets: List<WakeTodayTargetItem> = emptyList()

    init {
        load(flush = false)
    }

    /** 让探针先上送缓冲的记录，再重新读取。 */
    fun refresh() = load(flush = true)

    fun setQuery(query: String) {
        if (query == _state.value.query) return
        _state.update { s ->
            s.copy(query = query, targets = filterTargets(allTargets, query, s.scope))
        }
    }

    fun setScope(scope: AppScope) {
        if (scope == _state.value.scope) return
        _state.update { s ->
            s.copy(scope = scope, targets = filterTargets(allTargets, s.query, scope))
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private fun load(flush: Boolean) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val api = client.extensions.wakechain
            if (flush) coreCatching { api.flushEvents() }
            coreCatching { api.stats(todayRange(clock), TOP_TARGETS) }
                .onSuccess { stats ->
                    val resolved =
                        stats.topTargets.map { stat ->
                            val label =
                                appInfo.cachedLabel(stat.packageName)
                                    ?: appInfo.label(stat.packageName)
                            val sys = appInfo.isSystem(stat.packageName) == true
                            WakeTodayTargetItem(stat = stat, label = label, isSystem = sys)
                        }
                    allTargets = resolved
                    _state.update { s ->
                        s.copy(
                            loading = false,
                            stats = stats,
                            targets = filterTargets(resolved, s.query, s.scope),
                            unavailable = false,
                        )
                    }
                }
                .onFailure { e ->
                    allTargets = emptyList()
                    _state.update {
                        it.copy(
                            loading = false,
                            unavailable = true,
                            stats = null,
                            targets = emptyList(),
                            message = messageOf(e),
                        )
                    }
                }
        }
    }

    private fun filterTargets(
        source: List<WakeTodayTargetItem>,
        query: String,
        scope: AppScope,
    ): List<WakeTodayTargetItem> {
        val needle = query.trim()
        return source.filter { item ->
            val matchScope =
                when (scope) {
                    AppScope.ALL -> true
                    AppScope.THIRD_PARTY -> !item.isSystem
                    AppScope.SYSTEM -> item.isSystem
                }
            val matchQuery =
                needle.isEmpty() ||
                    item.stat.packageName.contains(needle, ignoreCase = true) ||
                    item.label.contains(needle, ignoreCase = true) ||
                    matchesUserId(needle, item.stat.userId)
            matchScope && matchQuery
        }
    }
}

@Immutable
data class WakeAppRecordsState(
    val items: List<WakeEvent> = emptyList(),
    val daily: WakePackageStat? = null,
    val loadedCount: Int = 0,
    val loadedBlocked: Int = 0,
    val query: String = "",
    val filter: WakeTodayRecordFilter = WakeTodayRecordFilter.ALL,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val nextCursor: String? = null,
    val busy: Boolean = false,
    val appliedRules: Map<String, WakeEffect> = emptyMap(),
    val undo: WakeUndoInfo? = null,
    val unavailable: Boolean = false,
    val message: UiMessage? = null,
) {
    val endReached: Boolean
        get() = nextCursor == null

    val totalCount: Long
        get() = daily?.total ?: loadedCount.toLong()

    val blockedCount: Long
        get() = daily?.blocked ?: loadedBlocked.toLong()

    val allowedCount: Long
        get() = totalCount - blockedCount
}

/** 单应用今日记录（该应用实例作为目标，区分分身用户），分页加载，支持本地搜索、结果筛选与直接一键精确放行 / 拦截 + 撤销。 */
class WakeAppRecordsViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val key: AppKey,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val appInfo: AppInfoSource = NoAppInfo,
    private val onChanged: () -> Unit = {},
) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(WakeAppRecordsState())
    val uiState: StateFlow<WakeAppRecordsState> = _state.asStateFlow()

    private var allItems: List<WakeEvent> = emptyList()
    private val callerLabels = mutableMapOf<String, String>()
    private var pageJob: Job? = null
    private var range = todayRange(clock)
    private var undoEventId: String? = null

    init {
        load(flush = true)
    }

    /** 让探针先上送缓冲的记录，再重新读取。 */
    fun refresh() = load(flush = true)

    fun setQuery(query: String) {
        if (query == _state.value.query) return
        _state.update { s ->
            s.copy(query = query, items = filterEvents(allItems, query, s.filter))
        }
    }

    fun setFilter(filter: WakeTodayRecordFilter) {
        if (filter == _state.value.filter) return
        _state.update { s ->
            s.copy(filter = filter, items = filterEvents(allItems, s.query, filter))
        }
    }

    /** 直接按单条记录创建精确放行 / 拦截规则，成功后支持顶部一键撤销。 */
    fun applyDirectRule(event: WakeEvent, effect: WakeEffect) {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            coreCatching {
                client.extensions.wakechain.ruleFromEvent(
                    event.id,
                    effect,
                    WakeFromEventScope.PRECISE,
                )
            }
                .onSuccess { change ->
                    onChanged()
                    undoEventId = event.id
                    val msgRes =
                        if (effect == WakeEffect.ALLOW) R.string.ext_wakechain_direct_allowed
                        else R.string.ext_wakechain_direct_blocked
                    _state.update { s ->
                        s.copy(
                            appliedRules = s.appliedRules + (event.id to effect),
                            undo = change.undo.forRule(change.rule.id),
                            message = UiMessage(msgRes),
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(message = messageOf(e)) } }
            _state.update { it.copy(busy = false) }
        }
    }

    /** 撤销刚刚创建的放行 / 拦截规则。 */
    fun undo() {
        val u = _state.value.undo ?: return
        if (!clock.instant().isBefore(u.expires)) {
            undoEventId = null
            _state.update {
                it.copy(undo = null, message = UiMessage(R.string.ext_wakechain_undo_expired))
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            coreCatching { client.extensions.wakechain.undoRule(u.ruleId, u.token) }
                .onSuccess { restored ->
                    onChanged()
                    val clearedEvent = undoEventId
                    undoEventId = null
                    _state.update { s ->
                        val nextApplied =
                            if (clearedEvent == null) s.appliedRules
                            else if (restored == null) s.appliedRules - clearedEvent
                            else
                                s.appliedRules +
                                    (clearedEvent to
                                        if (restored.block) WakeEffect.DENY else WakeEffect.ALLOW)
                        s.copy(
                            undo = null,
                            appliedRules = nextApplied,
                            message = UiMessage(R.string.ext_wakechain_undone),
                        )
                    }
                }
                .onFailure { e ->
                    undoEventId = null
                    _state.update { it.copy(undo = null, message = messageOf(e)) }
                }
            _state.update { it.copy(busy = false) }
        }
    }

    fun loadMore() {
        val s = _state.value
        val next = s.nextCursor ?: return
        if (s.loading || s.loadingMore) return
        pageJob = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            coreCatching { fetchPage(next) }
                .onSuccess { (items, nextCursor) ->
                    allItems = allItems + items
                    val blocked = items.count { it.blocked }
                    _state.update { cur ->
                        cur.copy(
                            items = filterEvents(allItems, cur.query, cur.filter),
                            loadedCount = allItems.size,
                            loadedBlocked = cur.loadedBlocked + blocked,
                            loadingMore = false,
                            nextCursor = nextCursor,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update { it.copy(loadingMore = false, message = messageOf(e)) }
                }
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private fun load(flush: Boolean) {
        pageJob?.cancel()
        pageJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, loadingMore = false) }
            if (flush) coreCatching { client.extensions.wakechain.flushEvents() }
            range = todayRange(clock)
            callerLabels.clear()
            coreCatching { fetchPage(null) }
                .onSuccess { (items, nextCursor) ->
                    val daily =
                        if (nextCursor == null) null
                        else
                            coreCatching {
                                client.extensions.wakechain
                                    .stats(range, TOP_TARGETS)
                                    .topTargets
                                    .firstOrNull {
                                        it.packageName == key.packageName && it.userId == key.userId
                                    }
                            }
                                .getOrNull()
                    allItems = items
                    val blocked = items.count { it.blocked }
                    _state.update { cur ->
                        cur.copy(
                            items = filterEvents(items, cur.query, cur.filter),
                            daily = daily,
                            loadedCount = items.size,
                            loadedBlocked = blocked,
                            loading = false,
                            nextCursor = nextCursor,
                            unavailable = false,
                        )
                    }
                }
                .onFailure { e ->
                    allItems = emptyList()
                    _state.update {
                        it.copy(
                            loading = false,
                            unavailable = true,
                            items = emptyList(),
                            daily = null,
                            loadedCount = 0,
                            loadedBlocked = 0,
                            nextCursor = null,
                            message = messageOf(e),
                        )
                    }
                }
        }
    }

    private fun filterEvents(
        source: List<WakeEvent>,
        query: String,
        filter: WakeTodayRecordFilter,
    ): List<WakeEvent> {
        val needle = query.trim()
        return source.filter { ev ->
            val matchFilter =
                when (filter) {
                    WakeTodayRecordFilter.ALL -> true
                    WakeTodayRecordFilter.BLOCKED -> ev.blocked
                    WakeTodayRecordFilter.ALLOWED -> !ev.blocked
                }
            val callerLabel = callerLabels[ev.caller].orEmpty()
            val matchQuery =
                needle.isEmpty() ||
                    ev.caller.contains(needle, ignoreCase = true) ||
                    callerLabel.contains(needle, ignoreCase = true) ||
                    matchesUserId(needle, ev.callerUser) ||
                    ev.componentName.contains(needle, ignoreCase = true) ||
                    (ev.trigger?.name?.contains(needle, ignoreCase = true) == true) ||
                    ev.triggerValue.contains(needle, ignoreCase = true)
            matchFilter && matchQuery
        }
    }

    /** 从 [from] 起取页并只留目标是本应用的记录，凑满 [PAGE] 条或没有更多为止；返回记录与下一页游标。 */
    private suspend fun fetchPage(from: String?): Pair<List<WakeEvent>, String?> {
        val out = ArrayList<WakeEvent>()
        var next = from
        var requests = 0
        do {
            val page =
                client.extensions.wakechain.events(
                    WakeEventQuery(
                        cursor = next,
                        limit = PAGE,
                        range = range,
                        query = key.packageName,
                        targetPackage = key.packageName,
                        targetUser = key.userId,
                    )
                )
            out += page.items.filter { it.target == key.packageName && it.targetUser == key.userId }
            next = page.nextCursor
            requests++
        } while (next != null && out.size < PAGE && requests < MAX_REQUESTS)
        for (event in out) {
            val caller = event.caller
            if (caller.isNotBlank() && caller !in callerLabels) {
                callerLabels[caller] = appInfo.cachedLabel(caller) ?: appInfo.label(caller)
            }
        }
        return out to next
    }

    private companion object {
        const val MAX_REQUESTS = 10
    }
}
