package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.AppInfoSource
import com.zeaolv.astop.data.NoAppInfo
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.data.WakeChainHomeSnapshot
import com.zeaolv.astop.sdk.AppFilter
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.MAX_PAGE_LIMIT
import com.zeaolv.astop.sdk.WakeMode
import com.zeaolv.astop.sdk.WakeRule
import com.zeaolv.astop.sdk.WakeRuleQuery
import com.zeaolv.astop.sdk.WakeStats
import com.zeaolv.astop.sdk.WakeStatus
import com.zeaolv.astop.ui.common.AppDispatchers
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import java.time.Clock
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_PAGES = 50

enum class WakeAppFilter {
    ALL,
    ALLOW,
    RESTRICT,
    STRICT,
    CUSTOM,
}

@Immutable
data class WakeHomeApp(
    val key: AppKey,
    val label: String,
    val mode: WakeMode,
    val ruleCount: Int,
)

@Immutable
data class WakeChainHomeState(
    val loading: Boolean = true,
    val status: WakeStatus? = null,
    val today: WakeStats? = null,
    val query: String = "",
    val filter: WakeAppFilter = WakeAppFilter.ALL,
    val apps: List<WakeHomeApp> = emptyList(),
    val busy: Boolean = false,
    /** 扩展读不到（未运行、守护进程不可达等）。 */
    val unavailable: Boolean = false,
    val message: UiMessage? = null,
)

/** 主页：总开关、今日拦截数、应用列表；搜索与筛选在本地做（名称只有 `PackageManager` 知道），开关或模式改动后重新读取。 */
class WakeChainHomeViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val appInfo: AppInfoSource = NoAppInfo,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : CoreViewModel(bus) {
    private val cachedInitial = cache.wakeChainHome
    private var all: List<WakeHomeApp> = cachedInitial?.value?.apps.orEmpty()
    private val _state =
        MutableStateFlow(
            cachedInitial?.value?.let { snap ->
                WakeChainHomeState(
                    loading = false,
                    status = snap.status,
                    today = snap.today,
                    apps = snap.apps,
                )
            } ?: WakeChainHomeState()
        )
    val uiState: StateFlow<WakeChainHomeState> = _state.asStateFlow()
    private var loadJob: Job? = null

    fun reload() {
        if (loadJob?.isActive == true) return
        if (cache.isFresh(cache.wakeChainHome, PageSnapshotCache.WAKECHAIN_FRESH_MS)) return
        load(flush = false)
    }

    /** 让探针先上送缓冲的记录，再重新读取。 */
    fun refresh() = load(flush = true)

    fun setQuery(query: String) {
        if (query == _state.value.query) return
        _state.update { it.copy(query = query) }
        applyFilter()
    }

    fun setFilter(filter: WakeAppFilter) {
        if (filter == _state.value.filter) return
        _state.update { it.copy(filter = filter) }
        applyFilter()
    }

    /** 写 `ext.wakechain.enabled`，保留其余未知键。 */
    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            coreCatching {
                val raw = client.extensions.genericSettings(ID)
                client.extensions.setGenericSettings(
                    ID,
                    raw + (WakeSettings.ENABLED to enabled.toString()),
                )
            }
                .onSuccess {
                    cache.invalidateWakeChain()
                    load(flush = false)
                }
                .onFailure { e -> _state.update { it.copy(message = messageOf(e)) } }
            _state.update { it.copy(busy = false) }
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private fun load(flush: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (_state.value.status == null) {
                _state.update { it.copy(loading = true) }
            }
            val api = client.extensions.wakechain
            if (flush) coreCatching { api.flushEvents() }
            coreCatching { api.status() }
                .onSuccess { status ->
                    val (today, apps) =
                        coroutineScope {
                            val todayDeferred = async {
                                coreCatching { api.stats(todayRange(clock), topN = 1) }.getOrNull()
                            }
                            val appsDeferred = async {
                                coreCatching { fetchApps() }.getOrDefault(emptyList())
                            }
                            todayDeferred.await() to appsDeferred.await()
                        }
                    all = apps
                    cache.putWakeChainHome(WakeChainHomeSnapshot(status, today, apps))
                    val cur = _state.value
                    val visible =
                        withContext(AppDispatchers.compute) { filtered(cur.query, cur.filter) }
                    _state.update {
                        it.copy(
                            loading = false,
                            status = status,
                            today = today,
                            unavailable = false,
                            apps =
                                if (it.query == cur.query && it.filter == cur.filter) visible
                                else filtered(it.query, it.filter),
                        )
                    }
                }
                .onFailure { e ->
                    cache.invalidateWakeChain()
                    all = emptyList()
                    _state.update {
                        it.copy(
                            loading = false,
                            unavailable = true,
                            apps = emptyList(),
                            message = messageOf(e),
                        )
                    }
                }
        }
    }

    private fun applyFilter() {
        _state.update { it.copy(apps = filtered(it.query, it.filter)) }
    }

    private fun filtered(query: String, filter: WakeAppFilter): List<WakeHomeApp> {
        val needle = query.trim()
        return all.filter { app ->
            val byFilter =
                when (filter) {
                    WakeAppFilter.ALL -> true
                    WakeAppFilter.ALLOW -> app.mode == WakeMode.ALLOW
                    WakeAppFilter.RESTRICT -> app.mode == WakeMode.RESTRICT
                    WakeAppFilter.STRICT -> app.mode == WakeMode.STRICT
                    WakeAppFilter.CUSTOM -> app.ruleCount > 0
                }
            byFilter &&
                (needle.isEmpty() ||
                    app.label.contains(needle, ignoreCase = true) ||
                    app.key.packageName.contains(needle, ignoreCase = true))
        }
    }

    /** 已安装的三方应用 + 设置过模式的应用，按名称排序。 */
    private suspend fun fetchApps(): List<WakeHomeApp> = coroutineScope {
        val api = client.extensions.wakechain
        // 并发拉取模式、规则、三方应用列表并批量热身标签缓存，消除 4 步串行瀑布与逐包 PM 查询
        val modesDeferred = async { api.appModes().associate { it.key to it.mode } }
        val rulesDeferred = async { fetchRules() }
        val keysDeferred = async {
            val keys = LinkedHashSet<AppKey>()
            var cursor: String? = null
            var pages = 0
            do {
                val page =
                    client.apps.list(AppFilter(includeSystem = false), cursor, MAX_PAGE_LIMIT)
                page.items.mapTo(keys) { it.key }
                cursor = page.nextCursor
                pages++
            } while (cursor != null && pages < MAX_PAGES)
            keys
        }
        val warmLabelsDeferred = async { appInfo.installedApps() }

        val modes = modesDeferred.await()
        val rules = rulesDeferred.await()
        val keys = keysDeferred.await()
        warmLabelsDeferred.await()

        withContext(AppDispatchers.compute) {
            keys += modes.keys
            val counts = ruleCountsForApps(rules, keys)
            keys
                .map {
                    WakeHomeApp(
                        key = it,
                        label =
                            appInfo.cachedLabel(it.packageName) ?: appInfo.label(it.packageName),
                        mode = modes[it] ?: WakeMode.ALLOW,
                        ruleCount = counts[it] ?: 0,
                    )
                }
                .sortedWith(
                    compareBy<WakeHomeApp> { it.label.lowercase() }.thenBy { it.key.userId }
                )
        }
    }

    private suspend fun fetchRules(): List<WakeRule> {
        val out = ArrayList<WakeRule>()
        var cursor: String? = null
        var pages = 0
        do {
            val page =
                client.extensions.wakechain.rules(
                    WakeRuleQuery(cursor = cursor, limit = MAX_PAGE_LIMIT)
                )
            out += page.items
            cursor = page.nextCursor
            pages++
        } while (cursor != null && pages < MAX_PAGES)
        return out
    }

    private companion object {
        const val ID = "wakechain"
    }
}

/** 每个应用实例（区分分身用户）适用的规则数（调用方或目标匹配且用户匹配或通配；同条规则只算一次）。 */
internal fun ruleCountsForApps(
    rules: List<WakeRule>,
    apps: Iterable<AppKey>,
): Map<AppKey, Int> {
    val byPkg = HashMap<String, MutableList<WakeRule>>()
    for (r in rules) {
        if (r.target.isNotEmpty()) byPkg.getOrPut(r.target) { ArrayList() }.add(r)
        if (r.caller.isNotEmpty() && r.caller != r.target) {
            byPkg.getOrPut(r.caller) { ArrayList() }.add(r)
        }
    }
    val counts = HashMap<AppKey, Int>()
    for (key in apps) {
        val candidates = byPkg[key.packageName] ?: continue
        val n = candidates.count { it.appliesTo(key) }
        if (n > 0) counts[key] = n
    }
    return counts
}
