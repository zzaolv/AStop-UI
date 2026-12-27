package com.zeaolv.astop.ui.apps

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.AppInfoSource
import com.zeaolv.astop.data.ConfigListSnapshotStore
import com.zeaolv.astop.data.NoAppInfo
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.sdk.AppFilter
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppState
import com.zeaolv.astop.sdk.AppSummary
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.FreezeMode
import com.zeaolv.astop.ui.common.AppDispatchers
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 关键应用一律豁免且不可改，单独成类。 */
enum class ConfigFilter {
    ALL,
    FREEZE,
    EXEMPT,
    CRITICAL,
}

/** 摘要 + 已解析的显示名（排序与搜索用）；[known] 为 false 表示守护进程不认识该应用（没运行过也没配置过），摘要是按默认值造的。 */
@Immutable
data class ConfigApp(val summary: AppSummary, val label: String, val known: Boolean = true)

/** 守护进程不认识的应用的本地摘要：系统应用默认豁免，其余默认冻结，非关键。 */
internal fun defaultSummary(key: AppKey, system: Boolean): AppSummary =
    AppSummary(
        key = key,
        uid = 0,
        state = AppState.NOT_RUNNING,
        freezeAt = null,
        hold = null,
        partial = false,
        frozenSince = null,
        mode = if (system) FreezeMode.EXEMPT else FreezeMode.FREEZE,
        critical = false,
        system = system,
    )

/** [apps] 是守护进程列表与已安装应用的并集（按名称排序）；搜索与筛选条件由应用配置页自己保存。 */
@Immutable
data class AppConfigListUiState(
    val apps: List<ConfigApp> = emptyList(),
    val loading: Boolean = true,
    val daemonUnreachable: Boolean = false,
    val message: UiMessage? = null,
)

/** 只关心配置（模式 / 关键）；无定时刷新，只在进入页面与配置抽屉关闭后刷新。 */
class AppConfigListViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val appInfo: AppInfoSource = NoAppInfo,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
    private val disk: ConfigListSnapshotStore? = null,
) : CoreViewModel(bus) {

    private val _state =
        MutableStateFlow(
            cache.appConfigList?.value?.let { AppConfigListUiState(apps = it, loading = false) }
                ?: AppConfigListUiState()
        )
    val uiState: StateFlow<AppConfigListUiState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        // 内存缓存为空：并发读磁盘快照，刷新没先返回且列表仍空时直接显示
        if (cache.appConfigList == null && disk != null) {
            viewModelScope.launch {
                val snapshot = disk.load() ?: return@launch
                _state.update { cur ->
                    if (cur.apps.isEmpty() && cur.loading && snapshot.isNotEmpty()) {
                        cur.copy(apps = snapshot, loading = false)
                    } else cur
                }
            }
        }
        if (!cache.isFresh(cache.appConfigList, PageSnapshotCache.CONFIG_FRESH_MS)) {
            refresh(force = false)
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    /** 保留已有列表直到新数据到达，避免闪烁；[force] 为假且在短新鲜窗口内或已在加载时跳过重复拉取。 */
    fun refresh(force: Boolean = true) {
        if (!force) {
            if (job?.isActive == true) return
            if (cache.isFresh(cache.appConfigList, PageSnapshotCache.CONFIG_FRESH_MS)) return
        }
        job?.cancel()
        job = viewModelScope.launch {
            coreCatching { fetchAll() }
                .onSuccess { list ->
                    cache.putAppConfigList(list)
                    disk?.let { store -> launch { store.save(list) } }
                    _state.update { cur ->
                        if (cur.apps == list && !cur.loading && !cur.daemonUnreachable) cur
                        else cur.copy(apps = list, loading = false, daemonUnreachable = false)
                    }
                }
                .onFailure { e ->
                    val unreachable = e is CoreException.DaemonUnreachable
                    val msg = if (unreachable) null else messageOf(e)
                    _state.update {
                        it.copy(
                            loading = false,
                            daemonUnreachable = unreachable,
                            message = msg,
                            apps = if (unreachable) emptyList() else it.apps,
                        )
                    }
                }
        }
    }

    private suspend fun fetchAll(): List<ConfigApp> = coroutineScope {
        // 并发拉取守护进程列表与 PackageManager 已安装清单（后者会批量预热标签缓存，避免逐包查 PM）
        val installedDeferred = async { appInfo.installedApps() }
        val daemonDeferred = async {
            val all = ArrayList<AppSummary>()
            var cursor: String? = null
            var pages = 0
            do {
                val page = client.apps.list(AppFilter(), cursor, MAX_LIMIT)
                all += page.items
                cursor = page.nextCursor
                pages++
            } while (cursor != null && pages < MAX_PAGES)
            all
        }
        val installed = installedDeferred.await()
        val all = daemonDeferred.await()
        withContext(AppDispatchers.compute) {
            val merged = LinkedHashMap<AppKey, ConfigApp>(all.size + installed.size)
            val labels = HashMap<String, String>(installed.size * 2 + 16)
            suspend fun labelOf(pkg: String): String =
                labels.getOrPut(pkg) { appInfo.cachedLabel(pkg) ?: appInfo.label(pkg) }
            for (item in all) merged[item.key] = ConfigApp(item, labelOf(item.key.packageName))
            for (app in installed) {
                val key = AppKey(app.userId, app.packageName)
                if (key in merged) continue
                merged[key] =
                    ConfigApp(
                        defaultSummary(key, app.system),
                        labelOf(app.packageName),
                        known = false,
                    )
            }
            merged.values.sortedWith(
                compareBy<ConfigApp, String>(String.CASE_INSENSITIVE_ORDER) { it.label }
                    .thenBy { it.summary.key.userId }
            )
        }
    }

    private companion object {
        const val MAX_LIMIT = 200
        const val MAX_PAGES = 50
    }
}

fun AppSummary.matches(filter: ConfigFilter): Boolean =
    when (filter) {
        ConfigFilter.ALL -> true
        ConfigFilter.FREEZE -> !critical && mode == FreezeMode.FREEZE
        ConfigFilter.EXEMPT -> !critical && mode == FreezeMode.EXEMPT
        ConfigFilter.CRITICAL -> critical
    }

/** 入口和列表按相同规则统计，关键应用不重复计入冻结或豁免。 */
internal fun configCounts(apps: List<ConfigApp>): IntArray {
    val counts = IntArray(ConfigFilter.entries.size)
    for (app in apps) {
        val summary = app.summary
        val category =
            when {
                summary.critical -> ConfigFilter.CRITICAL
                summary.mode == FreezeMode.FREEZE -> ConfigFilter.FREEZE
                else -> ConfigFilter.EXEMPT
            }
        counts[category.ordinal]++
    }
    counts[ConfigFilter.ALL.ordinal] = apps.size
    return counts
}
