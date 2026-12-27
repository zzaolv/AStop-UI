package com.zeaolv.astop.ui.diagnostics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.LogEntry
import com.zeaolv.astop.sdk.LogFilter
import com.zeaolv.astop.sdk.LogLevel
import com.zeaolv.astop.sdk.LogSubject
import com.zeaolv.astop.sdk.LogSubjectKind
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LogSubjectTab {
    ALL,
    APP,
    SYSTEM,
}

/** 一级页状态：只有各主体的聚合，不含正文。 */
@Immutable
data class LogSubjectsUiState(
    val subjects: List<LogSubject> = emptyList(),
    val tab: LogSubjectTab = LogSubjectTab.ALL,
    val loading: Boolean = true,
    val message: UiMessage? = null,
) {
    val visible: List<LogSubject>
        get() =
            when (tab) {
                LogSubjectTab.ALL -> subjects
                LogSubjectTab.APP -> subjects.filter { it.kind == LogSubjectKind.APP }
                LogSubjectTab.SYSTEM -> subjects.filter { it.kind == LogSubjectKind.SYSTEM }
            }
}

/** 日志主体的稳定标识，用作列表 key 与导航参数。 */
fun LogSubject.stableKey(): String =
    key?.let { "app-${it.userId}-${it.packageName}" } ?: "sys-$category"

class LogSubjectsViewModel(private val client: CoreClient, bus: AppEventBus) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(LogSubjectsUiState())
    val uiState: StateFlow<LogSubjectsUiState> = _state

    private var loadJob: Job? = null

    fun setTab(tab: LogSubjectTab) = _state.update { it.copy(tab = tab) }

    /** 上一次未完成时取消它。 */
    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { reload() }
    }

    /** 页面可见期间调用：先刷新，再订阅 `logTail`，有新日志就重新聚合（节流 [THROTTLE_MS]）；协程取消时订阅结束。 */
    suspend fun watch() {
        reload()
        coroutineScope {
            var pending: Job? = null
            client.diagnostics.logTail
                .catch { e -> _state.update { it.copy(message = messageOf(e)) } }
                .collect {
                    if (pending?.isActive != true) {
                        pending = launch {
                            delay(THROTTLE_MS)
                            reload()
                        }
                    }
                }
        }
    }

    private suspend fun reload() {
        coreCatching { client.diagnostics.logSubjects() }
            .onSuccess { list -> _state.update { it.copy(subjects = list, loading = false) } }
            .onFailure { e -> _state.update { it.copy(loading = false, message = messageOf(e)) } }
    }

    fun clear() {
        viewModelScope.launch {
            coreCatching { client.diagnostics.clearLogs() }
                .onSuccess { reload() }
                .onFailure { e -> _state.update { it.copy(message = messageOf(e)) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    private companion object {
        const val THROTTLE_MS = 1_000L
    }
}

/** 日志文案已由 core-sdk 按语言渲染，只含结果。 */
@Immutable
data class LogDetailUiState(
    val items: List<LogEntry> = emptyList(),
    val minLevel: LogLevel = LogLevel.INFO,
    val query: String = "",
    val tailing: Boolean = false,
    val loading: Boolean = true,
    val endReached: Boolean = false,
    val message: UiMessage? = null,
)

/** [key] 非空看该应用；否则按 [category] 看无关联应用的系统日志。 */
class LogDetailViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val key: AppKey?,
    private val category: String?,
) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(LogDetailUiState())
    val uiState: StateFlow<LogDetailUiState> = _state

    private var cursor: String? = null
    private var loadJob: Job? = null
    private var tailJob: Job? = null

    init {
        reload()
    }

    fun setLevel(level: LogLevel) {
        _state.update { it.copy(minLevel = level) }
        reload()
    }

    fun setQuery(q: String) {
        _state.update { it.copy(query = q) }
        reload()
    }

    private fun filter(): LogFilter =
        LogFilter(
            minLevel = _state.value.minLevel,
            query = _state.value.query.trim().ifEmpty { null },
            category = if (key == null) category else null,
            key = key,
            noApp = key == null,
        )

    fun reload() {
        loadJob?.cancel()
        cursor = null
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            coreCatching { client.diagnostics.logs(filter(), null, PAGE) }
                .onSuccess { p ->
                    cursor = p.nextCursor
                    _state.update {
                        it.copy(
                            items = p.items,
                            loading = false,
                            endReached = p.nextCursor == null,
                        )
                    }
                }
                .onFailure { e -> fail(e) }
        }
    }

    fun loadMore() {
        val c = cursor ?: return
        if (_state.value.loading) return
        loadJob = viewModelScope.launch {
            coreCatching { client.diagnostics.logs(filter(), c, PAGE) }
                .onSuccess { p ->
                    cursor = p.nextCursor
                    _state.update {
                        val known = it.items.mapTo(HashSet()) { e -> e.id }
                        it.copy(
                            items = it.items + p.items.filter { e -> e.id !in known },
                            endReached = p.nextCursor == null,
                        )
                    }
                }
                .onFailure { e -> fail(e) }
        }
    }

    /** 实时尾随：新日志插到最前（时间倒序），只收属于本主体且满足筛选的条目。 */
    fun setTailing(on: Boolean) {
        tailJob?.cancel()
        _state.update { it.copy(tailing = on) }
        if (!on) return
        tailJob = viewModelScope.launch {
            client.diagnostics.logTail
                .catch { e -> fail(e) }
                .collect { e ->
                    val s = _state.value
                    val mine =
                        if (key != null) e.key == key else e.key == null && e.category == category
                    val ok =
                        mine &&
                            e.level.ordinal >= s.minLevel.ordinal &&
                            (s.query.isBlank() ||
                                e.text.contains(s.query.trim(), ignoreCase = true))
                    if (ok && s.items.none { it.id == e.id }) {
                        _state.update { it.copy(items = listOf(e) + it.items) }
                    }
                }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    private fun fail(e: Throwable) {
        val msg = messageOf(e)
        _state.update { it.copy(loading = false, message = msg) }
    }

    private companion object {
        const val PAGE = 50
    }
}
