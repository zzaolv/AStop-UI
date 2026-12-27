package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.AppInfoSource
import com.zeaolv.astop.data.NoAppInfo
import com.zeaolv.astop.sdk.AppFilter
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.WakeComponent
import com.zeaolv.astop.sdk.WakeDiagnosis
import com.zeaolv.astop.sdk.WakeEffect
import com.zeaolv.astop.sdk.WakeEvent
import com.zeaolv.astop.sdk.WakeEventQuery
import com.zeaolv.astop.sdk.WakeFromEventScope
import com.zeaolv.astop.sdk.WakeMode
import com.zeaolv.astop.sdk.WakeRule
import com.zeaolv.astop.sdk.WakeRuleQuery
import com.zeaolv.astop.sdk.WakeUndo
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val PAGE = 50
private const val DEBOUNCE_MS = 250L

/** 可撤销的最近一次规则修改（撤销凭据 10 分钟内有效）。 */
@Immutable data class WakeUndoInfo(val ruleId: String, val token: String, val expires: Instant)

internal fun WakeUndo.forRule(ruleId: String) = WakeUndoInfo(ruleId, token, expires)

enum class WakeModesView {
    CONFIGURED,
    THIRD_PARTY,
    ALL,
}

@Immutable data class WakeAppRow(val key: AppKey, val mode: WakeMode)

@Immutable
data class WakeModesState(
    val view: WakeModesView = WakeModesView.CONFIGURED,
    val query: String = "",
    val rows: List<WakeAppRow> = emptyList(),
    val loading: Boolean = true,
    val unavailable: Boolean = false,
    val message: UiMessage? = null,
)

/** 单应用模式：已设置的应用来自 `modes.list`，其余来自应用列表。有搜索词时取全部页后本地过滤（名称只有 `PackageManager` 知道）。 */
class WakeModesViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val appInfo: AppInfoSource = NoAppInfo,
    private val onChanged: () -> Unit = {},
) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(WakeModesState())
    val uiState: StateFlow<WakeModesState> = _state.asStateFlow()

    private var modes: Map<AppKey, WakeMode> = emptyMap()
    private var job: Job? = null

    init {
        reload(debounce = false)
    }

    fun setView(view: WakeModesView) {
        if (view == _state.value.view) return
        _state.update { it.copy(view = view) }
        reload(debounce = false)
    }

    fun setQuery(query: String) {
        if (query == _state.value.query) return
        _state.update { it.copy(query = query) }
        reload(debounce = true)
    }

    fun refresh() = reload(debounce = false)

    /** 失败时恢复显示并提示。 */
    fun setMode(key: AppKey, mode: WakeMode) {
        val before = modes[key] ?: WakeMode.ALLOW
        if (before == mode) return
        applyLocal(key, mode)
        viewModelScope.launch {
            coreCatching { client.extensions.wakechain.setAppMode(key, mode) }
                .onSuccess { onChanged() }
                .onFailure { e ->
                    applyLocal(key, before)
                    _state.update { it.copy(message = messageOf(e)) }
                }
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private fun applyLocal(key: AppKey, mode: WakeMode) {
        modes = if (mode == WakeMode.ALLOW) modes - key else modes + (key to mode)
        _state.update { s ->
            val rows =
                if (s.view == WakeModesView.CONFIGURED && mode == WakeMode.ALLOW) {
                    s.rows.filterNot { it.key == key }
                } else {
                    s.rows.map { if (it.key == key) it.copy(mode = mode) else it }
                }
            s.copy(rows = rows)
        }
    }

    private fun reload(debounce: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            if (debounce) delay(DEBOUNCE_MS)
            _state.update { it.copy(loading = true) }
            val snapshot = _state.value
            coreCatching { fetch(snapshot) }
                .onSuccess { rows ->
                    _state.update { it.copy(rows = rows, loading = false, unavailable = false) }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            loading = false,
                            unavailable = true,
                            rows = emptyList(),
                            message = messageOf(e),
                        )
                    }
                }
        }
    }

    private suspend fun fetch(s: WakeModesState): List<WakeAppRow> {
        modes = client.extensions.wakechain.appModes().associate { it.key to it.mode }
        val needle = s.query.trim()
        val keys: List<AppKey> =
            if (s.view == WakeModesView.CONFIGURED) {
                modes.keys.sortedBy { it.packageName }
            } else {
                val filter = AppFilter(includeSystem = s.view == WakeModesView.ALL)
                val out = ArrayList<AppKey>()
                var cursor: String? = null
                var pages = 0
                do {
                    val page = client.apps.list(filter, cursor, MAX_LIMIT)
                    out += page.items.map { it.key }
                    cursor = page.nextCursor
                    pages++
                } while (cursor != null && pages < MAX_PAGES)
                out
            }
        val shown =
            if (needle.isEmpty()) keys
            else
                keys.filter {
                    it.packageName.contains(needle, ignoreCase = true) ||
                        appInfo.label(it.packageName).contains(needle, ignoreCase = true)
                }
        return shown.map { WakeAppRow(it, modes[it] ?: WakeMode.ALLOW) }
    }

    private companion object {
        const val MAX_LIMIT = 200
        const val MAX_PAGES = 50
    }
}

/** 规则编辑草稿；[base] 为被编辑的规则（保留编辑器未暴露的字段）。 */
@Immutable
data class WakeRuleDraft(
    val base: WakeRule? = null,
    val caller: String = base?.caller.orEmpty(),
    val callerUser: String = base?.callerUser?.toString().orEmpty(),
    val target: String = base?.target.orEmpty(),
    val targetUser: String = base?.targetUser?.toString().orEmpty(),
    val block: Boolean = base?.block ?: true,
    val component: WakeComponent? = base?.component,
    val priority: Int = base?.priority ?: 0,
    val note: String = base?.note.orEmpty(),
) {
    /** 调用方、目标、组件类型至少要限定一项。 */
    val valid: Boolean
        get() = caller.isNotBlank() || target.isNotBlank() || component != null

    val priorityInRange: Boolean
        get() = priority in WakeLimits.PRIORITY_MIN..WakeLimits.PRIORITY_MAX

    private fun parseUser(raw: String): Pair<Boolean, Int?> {
        val s = raw.trim()
        if (s.isEmpty()) return true to null
        val n = s.toIntOrNull()
        return (n != null && n >= 0) to n
    }

    /** 用户 ID 留空表示任意用户，填写时须为非负整数。 */
    val usersValid: Boolean
        get() = parseUser(callerUser).first && parseUser(targetUser).first

    fun toRule(): WakeRule =
        (base ?: WakeRule(id = "", caller = "", target = "", block = block)).copy(
            caller = caller.trim(),
            callerUser = parseUser(callerUser).second,
            target = target.trim(),
            targetUser = parseUser(targetUser).second,
            block = block,
            component = component,
            priority = priority.coerceIn(WakeLimits.PRIORITY_MIN, WakeLimits.PRIORITY_MAX),
            note = note.trim(),
        )
}

@Immutable
data class WakeRulesState(
    val query: String = "",
    val items: List<WakeRule> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val unavailable: Boolean = false,
    val undo: WakeUndoInfo? = null,
    val busy: Boolean = false,
    val message: UiMessage? = null,
)

/** 自定义规则：分页列表、增删改、撤销最近一次修改。 */
class WakeRulesViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val clock: Clock = Clock.systemUTC(),
    private val onChanged: () -> Unit = {},
) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(WakeRulesState())
    val uiState: StateFlow<WakeRulesState> = _state.asStateFlow()

    private var cursor: String? = null
    private var job: Job? = null

    init {
        reload(debounce = false)
    }

    fun setQuery(query: String) {
        if (query == _state.value.query) return
        _state.update { it.copy(query = query) }
        reload(debounce = true)
    }

    fun refresh() = reload(debounce = false)

    fun loadMore() {
        val s = _state.value
        val next = cursor ?: return
        if (s.loading || s.loadingMore || s.endReached) return
        viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            coreCatching { client.extensions.wakechain.rules(query(s, next)) }
                .onSuccess { page ->
                    cursor = page.nextCursor
                    _state.update {
                        it.copy(
                            items = it.items + page.items,
                            loadingMore = false,
                            endReached = page.nextCursor == null,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update { it.copy(loadingMore = false, message = messageOf(e)) }
                }
        }
    }

    fun save(draft: WakeRuleDraft) {
        if (!draft.valid || !draft.priorityInRange || !draft.usersValid) {
            _state.update { it.copy(message = UiMessage(R.string.err_invalid_argument)) }
            return
        }
        mutate {
            val change = client.extensions.wakechain.setRule(draft.toRule())
            change.undo.forRule(change.rule.id)
        }
    }

    fun delete(rule: WakeRule) {
        mutate { client.extensions.wakechain.deleteRule(rule.id).forRule(rule.id) }
    }

    /** 撤销最近一次修改；凭据过期时提示。 */
    fun undo() {
        val u = _state.value.undo ?: return
        if (!clock.instant().isBefore(u.expires)) {
            _state.update {
                it.copy(undo = null, message = UiMessage(R.string.ext_wakechain_undo_expired))
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            coreCatching { client.extensions.wakechain.undoRule(u.ruleId, u.token) }
                .onSuccess {
                    onChanged()
                    _state.update {
                        it.copy(undo = null, message = UiMessage(R.string.ext_wakechain_undone))
                    }
                    reload(debounce = false)
                }
                .onFailure { e -> _state.update { it.copy(undo = null, message = messageOf(e)) } }
            _state.update { it.copy(busy = false) }
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    /** 写入后记下撤销凭据并刷新列表。 */
    private fun mutate(call: suspend () -> WakeUndoInfo) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            coreCatching { call() }
                .onSuccess { undo ->
                    onChanged()
                    _state.update { it.copy(undo = undo) }
                    reload(debounce = false)
                }
                .onFailure { e -> _state.update { it.copy(message = messageOf(e)) } }
            _state.update { it.copy(busy = false) }
        }
    }

    private fun query(s: WakeRulesState, cursor: String?) =
        WakeRuleQuery(cursor = cursor, limit = PAGE, query = s.query.trim())

    private fun reload(debounce: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            if (debounce) delay(DEBOUNCE_MS)
            _state.update { it.copy(loading = true, loadingMore = false) }
            val snapshot = _state.value
            coreCatching { client.extensions.wakechain.rules(query(snapshot, null)) }
                .onSuccess { page ->
                    cursor = page.nextCursor
                    _state.update {
                        it.copy(
                            items = page.items,
                            loading = false,
                            endReached = page.nextCursor == null,
                            unavailable = false,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            loading = false,
                            unavailable = true,
                            items = emptyList(),
                            message = messageOf(e),
                        )
                    }
                }
        }
    }
}

enum class WakeEventFilter {
    ALL,
    BLOCKED,
    /** 已被拦截但系统没有真正执行。 */
    BYPASSED,
}

@Immutable
data class WakeEventsState(
    val query: String = "",
    val target: AppKey? = null,
    val filter: WakeEventFilter = WakeEventFilter.ALL,
    val component: WakeComponent? = null,
    val items: List<WakeEvent> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val unavailable: Boolean = false,
    val undo: WakeUndoInfo? = null,
    val busy: Boolean = false,
    val message: UiMessage? = null,
)

/** 拦截日志：分页、筛选、从记录建规则、清空。 */
class WakeEventsViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    initialQuery: String = "",
    initialTarget: AppKey? = null,
    private val clock: Clock = Clock.systemUTC(),
    private val onChanged: () -> Unit = {},
) : CoreViewModel(bus) {
    private val _state =
        MutableStateFlow(WakeEventsState(query = initialQuery, target = initialTarget))
    val uiState: StateFlow<WakeEventsState> = _state.asStateFlow()

    private var cursor: String? = null
    private var job: Job? = null

    init {
        // 首次进入先让探针上送缓冲的记录，否则刚发生的拦截要等下一次批量上送才看得到
        reload(debounce = false, flush = true)
    }

    fun setQuery(query: String) {
        if (query == _state.value.query) return
        _state.update { it.copy(query = query) }
        reload(debounce = true, flush = false)
    }

    fun clearTarget() {
        if (_state.value.target == null) return
        _state.update { it.copy(target = null) }
        reload(debounce = false, flush = false)
    }

    fun setFilter(filter: WakeEventFilter) {
        if (filter == _state.value.filter) return
        _state.update { it.copy(filter = filter) }
        reload(debounce = false, flush = false)
    }

    fun setComponent(component: WakeComponent?) {
        if (component == _state.value.component) return
        _state.update { it.copy(component = component) }
        reload(debounce = false, flush = false)
    }

    /** 让探针先上送缓冲的记录，再重新加载。 */
    fun refresh() = reload(debounce = false, flush = true)

    fun loadMore() {
        val s = _state.value
        val next = cursor ?: return
        if (s.loading || s.loadingMore || s.endReached) return
        viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            coreCatching { client.extensions.wakechain.events(query(s, next)) }
                .onSuccess { page ->
                    cursor = page.nextCursor
                    val filtered = page.items.matchingTarget(s.target)
                    _state.update {
                        it.copy(
                            items = it.items + filtered,
                            loadingMore = false,
                            endReached = page.nextCursor == null,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update { it.copy(loadingMore = false, message = messageOf(e)) }
                }
        }
    }

    fun clear() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            coreCatching { client.extensions.wakechain.clearEvents() }
                .onSuccess {
                    onChanged()
                    _state.update {
                        it.copy(message = UiMessage(R.string.ext_wakechain_events_cleared))
                    }
                    reload(debounce = false, flush = false)
                }
                .onFailure { e -> _state.update { it.copy(message = messageOf(e)) } }
            _state.update { it.copy(busy = false) }
        }
    }

    /** 由一条记录建规则；成功后可撤销。 */
    fun createRule(event: WakeEvent, effect: WakeEffect, scope: WakeFromEventScope) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            coreCatching { client.extensions.wakechain.ruleFromEvent(event.id, effect, scope) }
                .onSuccess { change ->
                    onChanged()
                    _state.update {
                        it.copy(
                            undo = change.undo.forRule(change.rule.id),
                            message = UiMessage(R.string.ext_wakechain_rule_created),
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(message = messageOf(e)) } }
            _state.update { it.copy(busy = false) }
        }
    }

    fun undo() {
        val u = _state.value.undo ?: return
        if (!clock.instant().isBefore(u.expires)) {
            _state.update {
                it.copy(undo = null, message = UiMessage(R.string.ext_wakechain_undo_expired))
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            coreCatching { client.extensions.wakechain.undoRule(u.ruleId, u.token) }
                .onSuccess {
                    onChanged()
                    _state.update {
                        it.copy(undo = null, message = UiMessage(R.string.ext_wakechain_undone))
                    }
                }
                .onFailure { e -> _state.update { it.copy(undo = null, message = messageOf(e)) } }
            _state.update { it.copy(busy = false) }
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private fun query(s: WakeEventsState, cursor: String?) =
        WakeEventQuery(
            cursor = cursor,
            limit = PAGE,
            query = s.query.trim(),
            blockedOnly = s.filter == WakeEventFilter.BLOCKED,
            bypassedOnly = s.filter == WakeEventFilter.BYPASSED,
            component = s.component,
            targetPackage = s.target?.packageName,
            targetUser = s.target?.userId,
        )

    private fun List<WakeEvent>.matchingTarget(target: AppKey?): List<WakeEvent> =
        if (target == null) this
        else filter { it.target == target.packageName && it.targetUser == target.userId }

    private fun reload(debounce: Boolean, flush: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            if (debounce) delay(DEBOUNCE_MS)
            _state.update { it.copy(loading = true, loadingMore = false) }
            if (flush) coreCatching { client.extensions.wakechain.flushEvents() }
            val snapshot = _state.value
            coreCatching { client.extensions.wakechain.events(query(snapshot, null)) }
                .onSuccess { page ->
                    cursor = page.nextCursor
                    val filtered = page.items.matchingTarget(snapshot.target)
                    _state.update {
                        it.copy(
                            items = filtered,
                            loading = false,
                            endReached = page.nextCursor == null,
                            unavailable = false,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            loading = false,
                            unavailable = true,
                            items = emptyList(),
                            message = messageOf(e),
                        )
                    }
                }
        }
    }
}

@Immutable
data class WakeDiagnoseState(
    val loading: Boolean = true,
    val diagnosis: WakeDiagnosis? = null,
    /** 记录已被清理或不存在。 */
    val notFound: Boolean = false,
    val unavailable: Boolean = false,
    val message: UiMessage? = null,
)

/** 诊断页：复盘一条记录的判定过程。 */
class WakeDiagnoseViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val eventId: String,
) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(WakeDiagnoseState())
    val uiState: StateFlow<WakeDiagnoseState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            coreCatching { client.extensions.wakechain.diagnose(eventId) }
                .onSuccess { d ->
                    _state.update {
                        it.copy(
                            loading = false,
                            diagnosis = d,
                            notFound = false,
                            unavailable = false,
                        )
                    }
                }
                .onFailure { e ->
                    val notFound = e is CoreException.NotFound
                    _state.update {
                        it.copy(
                            loading = false,
                            notFound = notFound,
                            unavailable = !notFound,
                            message = if (notFound) null else messageOf(e),
                        )
                    }
                }
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }
}

/** 记录范围：只记拦截 / 记唤醒（含拦截与放行）/ 全部。 */
enum class WakeLogMode(val raw: String) {
    DENY_ONLY("deny_only"),
    WAKE("wake"),
    ALL("all"),
}

/** 扩展配置 `ext.wakechain.*`；时长界面用秒，存储用毫秒。 */
@Immutable
data class WakeSettings(
    val enabled: Boolean = true,
    /** 默认效果：没有规则命中时对服务与广播的处置。 */
    val defaultDeny: Boolean = false,
    val logMode: WakeLogMode = WakeLogMode.WAKE,
    val startupGraceSeconds: Int = 60,
    val recentWindowSeconds: Int = 60,
    val retentionDays: Int = 9,
) {
    companion object {
        const val ENABLED = "enabled"
        const val DEFAULT_EFFECT = "default_effect"
        const val LOG_MODE = "log_mode"
        const val STARTUP_GRACE = "startup_grace"
        const val RECENT_WINDOW = "recent_interaction_window"
        const val RETENTION = "event_retention_days"

        /** 缺失或无法解析的值回退默认，数值夹到合法范围。 */
        fun parse(raw: Map<String, String>): WakeSettings {
            val d = WakeSettings()
            fun seconds(key: String, def: Int, max: Int): Int =
                raw[key]?.toLongOrNull()?.let { (it / 1000).toInt().coerceIn(0, max) } ?: def
            return WakeSettings(
                enabled = raw[ENABLED]?.let { it != "false" } ?: d.enabled,
                defaultDeny = raw[DEFAULT_EFFECT] == "deny",
                logMode = WakeLogMode.entries.firstOrNull { it.raw == raw[LOG_MODE] } ?: d.logMode,
                startupGraceSeconds =
                    seconds(STARTUP_GRACE, d.startupGraceSeconds, WakeLimits.GRACE_MAX_SECONDS),
                recentWindowSeconds =
                    seconds(RECENT_WINDOW, d.recentWindowSeconds, WakeLimits.RECENT_MAX_SECONDS),
                retentionDays =
                    raw[RETENTION]
                        ?.toIntOrNull()
                        ?.coerceIn(WakeLimits.RETENTION_MIN_DAYS, WakeLimits.RETENTION_MAX_DAYS)
                        ?: d.retentionDays,
            )
        }
    }

    fun toMap(): Map<String, String> =
        mapOf(
            ENABLED to enabled.toString(),
            DEFAULT_EFFECT to if (defaultDeny) "deny" else "allow",
            LOG_MODE to logMode.raw,
            STARTUP_GRACE to (startupGraceSeconds * 1000L).toString(),
            RECENT_WINDOW to (recentWindowSeconds * 1000L).toString(),
            RETENTION to retentionDays.toString(),
        )
}

@Immutable
data class WakeSettingsState(
    val settings: WakeSettings = WakeSettings(),
    val loading: Boolean = true,
    val unavailable: Boolean = false,
    val message: UiMessage? = null,
)

/** 设置页：读写 `ext.wakechain.*`；写入时带上其余未知键，避免整份替换丢数据。 */
class WakeSettingsViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val onChanged: () -> Unit = {},
) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(WakeSettingsState())
    val uiState: StateFlow<WakeSettingsState> = _state.asStateFlow()

    private var raw: Map<String, String> = emptyMap()
    private var writeJob: Job? = null

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            coreCatching { client.extensions.genericSettings(ID) }
                .onSuccess { map ->
                    raw = map
                    _state.update {
                        it.copy(
                            settings = WakeSettings.parse(map),
                            loading = false,
                            unavailable = false,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(loading = false, unavailable = true, message = messageOf(e))
                    }
                }
        }
    }

    fun setEnabled(v: Boolean) = update { it.copy(enabled = v) }

    fun setDefaultDeny(v: Boolean) = update { it.copy(defaultDeny = v) }

    fun setLogMode(v: WakeLogMode) = update { it.copy(logMode = v) }

    /** 超出范围的值不写入并提示。 */
    fun setStartupGraceSeconds(v: Int) =
        updateChecked(v in 0..WakeLimits.GRACE_MAX_SECONDS) { it.copy(startupGraceSeconds = v) }

    fun setRecentWindowSeconds(v: Int) =
        updateChecked(v in 0..WakeLimits.RECENT_MAX_SECONDS) { it.copy(recentWindowSeconds = v) }

    fun setRetentionDays(v: Int) =
        updateChecked(v in WakeLimits.RETENTION_MIN_DAYS..WakeLimits.RETENTION_MAX_DAYS) {
            it.copy(retentionDays = v)
        }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private fun updateChecked(ok: Boolean, change: (WakeSettings) -> WakeSettings) {
        if (!ok) {
            _state.update {
                it.copy(message = UiMessage(R.string.ext_wakechain_settings_out_of_range))
            }
            return
        }
        update(change)
    }

    private fun update(change: (WakeSettings) -> WakeSettings) {
        val next = change(_state.value.settings)
        if (next == _state.value.settings) return
        _state.update { it.copy(settings = next) }
        // 连续输入时只写最后一次
        writeJob?.cancel()
        writeJob = viewModelScope.launch {
            delay(WRITE_DEBOUNCE_MS)
            val merged = raw + next.toMap()
            coreCatching { client.extensions.setGenericSettings(ID, merged) }
                .onSuccess {
                    raw = merged
                    onChanged()
                }
                .onFailure { e ->
                    _state.update { it.copy(message = messageOf(e)) }
                    load()
                }
        }
    }

    private companion object {
        const val ID = "wakechain"
        const val WRITE_DEBOUNCE_MS = 300L
    }
}

@Immutable
data class WakeAppSectionState(
    val loading: Boolean = true,
    val mode: WakeMode = WakeMode.ALLOW,
    /** 最近的拦截（该应用作为目标）。 */
    val recent: List<WakeEvent> = emptyList(),
    val unavailable: Boolean = false,
    val message: UiMessage? = null,
)

class WakeAppSectionViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val key: AppKey,
    private val onChanged: () -> Unit = {},
) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(WakeAppSectionState())
    val uiState: StateFlow<WakeAppSectionState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            val api = client.extensions.wakechain
            coreCatching {
                val mode = api.appMode(key)
                val events =
                    api.events(
                            WakeEventQuery(
                                limit = RECENT_FETCH,
                                query = key.packageName,
                                blockedOnly = true,
                                targetPackage = key.packageName,
                                targetUser = key.userId,
                            )
                        )
                        .items
                        .filter { it.target == key.packageName && it.targetUser == key.userId }
                        .take(RECENT_SHOWN)
                mode to events
            }
                .onSuccess { (mode, events) ->
                    _state.update {
                        it.copy(
                            loading = false,
                            mode = mode,
                            recent = events,
                            unavailable = false,
                        )
                    }
                }
                .onFailure {
                    _state.update { it.copy(loading = false, unavailable = true) }
                }
        }
    }

    fun setMode(mode: WakeMode) {
        val before = _state.value.mode
        if (mode == before) return
        _state.update { it.copy(mode = mode) }
        viewModelScope.launch {
            coreCatching { client.extensions.wakechain.setAppMode(key, mode) }
                .onSuccess { onChanged() }
                .onFailure { e ->
                    _state.update { it.copy(mode = before, message = messageOf(e)) }
                }
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private companion object {
        const val RECENT_FETCH = 30
        const val RECENT_SHOWN = 3
    }
}
