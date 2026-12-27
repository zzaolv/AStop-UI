package com.zeaolv.astop.ui.ext.power

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.data.PowerHomeSnapshot
import com.zeaolv.astop.sdk.Clamped
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.PowerAppUsage
import com.zeaolv.astop.sdk.PowerCalibration
import com.zeaolv.astop.sdk.PowerPoint
import com.zeaolv.astop.sdk.PowerSession
import com.zeaolv.astop.sdk.PowerSessionDetail
import com.zeaolv.astop.sdk.PowerStatus
import com.zeaolv.astop.ui.common.AppDispatchers
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.WriteViewModel
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 耗电统计各页面的 ViewModel：计算都在扩展进程，这里只取数、整理、转发写操作；靠 `refresh()` 主动刷新，无常驻轮询。

internal const val POWER_EXT_ID = "power"

/** 曲线最多取多少个点（扩展端会抽样，与扩展默认上限对齐）。 */
private const val CURVE_POINTS = 1000

// 主页

@Immutable
data class PowerHomeState(
    val loading: Boolean = true,
    val status: PowerStatus? = null,
    val session: PowerSessionDetail? = null,
    val points: List<PowerPoint> = emptyList(),
    val apps: List<PowerAppUsage> = emptyList(),
    val sort: PowerAppSort = PowerAppSort.TIME,
    /** 正在查看的会话 id；0 表示当前会话。 */
    val selectedId: Long = 0,
    /** 历史会话（"历史会话"对话框用，打开时加载）。 */
    val history: List<PowerSession> = emptyList(),
    val deletingIds: Set<Long> = emptySet(),
    val error: UiMessage? = null,
    val message: UiMessage? = null,
)

class PowerHomeViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : CoreViewModel(bus) {
    private val cachedInitial = cache.getPowerHome(0L)
    private val _state =
        MutableStateFlow(
            cachedInitial?.value?.let { snap ->
                PowerHomeState(
                    loading = false,
                    status = snap.status,
                    session = snap.session,
                    points = snap.points,
                    apps = snap.session?.apps.orEmpty().sortedFor(PowerAppSort.TIME),
                )
            } ?: PowerHomeState()
        )
    val uiState: StateFlow<PowerHomeState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        if (!cache.isFresh(cachedInitial, PageSnapshotCache.CONFIG_FRESH_MS)) {
            refresh()
        }
    }

    /** 重新取数；上一次未结束时忽略（[force] 为真则取消重来）。 */
    fun refresh(force: Boolean = false) {
        if (!force && job?.isActive == true) return
        job?.cancel()
        job = viewModelScope.launch {
            val api = client.extensions.power
            val selected = _state.value.selectedId
            coreCatching {
                val status = api.status()
                val id = if (selected != 0L) selected else status.sessionId
                if (id == 0L) {
                    Loaded(status, null, emptyList())
                } else {
                    try {
                        coroutineScope {
                            val detailDeferred = async { api.session(id) }
                            val pointsDeferred = async {
                                api.samples(sessionId = id, maxPoints = CURVE_POINTS)
                            }
                            Loaded(status, detailDeferred.await(), pointsDeferred.await())
                        }
                    } catch (e: CoreException.NotFound) {
                        // 会话刚被删掉：按"暂无会话"显示
                        Loaded(status, null, emptyList())
                    }
                }
            }
                .onSuccess { l ->
                    cache.putPowerHome(selected, PowerHomeSnapshot(l.status, l.detail, l.points))
                    val sort = _state.value.sort
                    val sortedApps =
                        withContext(AppDispatchers.compute) {
                            l.detail?.apps.orEmpty().sortedFor(sort)
                        }
                    _state.update { cur ->
                        val apps =
                            if (cur.sort == sort) sortedApps
                            else l.detail?.apps.orEmpty().sortedFor(cur.sort)
                        if (
                            !cur.loading &&
                                cur.status == l.status &&
                                cur.session == l.detail &&
                                cur.points == l.points &&
                                cur.apps == apps &&
                                cur.error == null
                        ) {
                            cur
                        } else {
                            cur.copy(
                                loading = false,
                                status = l.status,
                                session = l.detail,
                                points = l.points,
                                apps = apps,
                                error = null,
                            )
                        }
                    }
                }
                .onFailure { e ->
                    val msg = messageOf(e)
                    _state.update { it.copy(loading = false, error = msg) }
                }
        }
    }

    /** 只在本地重排，不重新取数。 */
    fun setSort(sort: PowerAppSort) {
        _state.update { it.copy(sort = sort, apps = it.apps.sortedFor(sort)) }
    }

    fun loadHistory() {
        viewModelScope.launch {
            coreCatching { client.extensions.power.sessions(null, HISTORY_SIZE) }
                .onSuccess { page -> _state.update { it.copy(history = page.items) } }
                .onFailure { e ->
                    val msg = messageOf(e)
                    _state.update { it.copy(message = msg) }
                }
        }
    }

    /** 查看历史会话 [id]；选当前会话（或 0）回到实时视图。 */
    fun selectSession(id: Long) {
        val current = _state.value.history.firstOrNull { it.id == id }?.current == true
        val targetId = if (current) 0L else id
        val cached = cache.getPowerHome(targetId)?.value
        _state.update { cur ->
            if (cached != null) {
                cur.copy(
                    selectedId = targetId,
                    loading = false,
                    status = cached.status,
                    session = cached.session,
                    points = cached.points,
                    apps = cached.session?.apps.orEmpty().sortedFor(cur.sort),
                )
            } else {
                cur.copy(selectedId = targetId)
            }
        }
        refresh(force = true)
    }

    /** 删除正在查看的会话。 */
    fun deleteSelected() {
        val id = _state.value.session?.session?.id ?: return
        deleteSession(id)
    }

    /** 删除会话 [id]；删的是正在查看的会话则回到当前（最新）会话。 */
    fun deleteSession(id: Long) {
        if (id in _state.value.deletingIds) return
        _state.update { it.copy(deletingIds = it.deletingIds + id) }
        viewModelScope.launch {
            coreCatching { check(client.extensions.power.deleteSession(id)) }
                .onSuccess {
                    cache.invalidatePower()
                    _state.update {
                        val shown = id == it.selectedId || id == it.session?.session?.id
                        it.copy(
                            selectedId = if (shown) 0L else it.selectedId,
                            history = it.history.filter { s -> s.id != id },
                            deletingIds = it.deletingIds - id,
                            message = UiMessage(R.string.ext_power_session_deleted),
                        )
                    }
                    refresh(force = true)
                }
                .onFailure { e ->
                    val msg = messageOf(e)
                    _state.update { it.copy(message = msg, deletingIds = it.deletingIds - id) }
                }
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    private class Loaded(
        val status: PowerStatus,
        val detail: PowerSessionDetail?,
        val points: List<PowerPoint>,
    )

    private companion object {
        const val HISTORY_SIZE = 30
    }
}

// 采样与校准设置

/** 扩展配置键（`ext.power.<key>`）的当前值，已按默认值补齐。 */
@Immutable
data class PowerConfig(
    val retentionDays: Int = DEFAULT_RETENTION_DAYS,
    val dailyRetentionDays: Int = DEFAULT_DAILY_RETENTION_DAYS,
) {
    companion object {
        const val DEFAULT_RETENTION_DAYS = 30
        const val DEFAULT_DAILY_RETENTION_DAYS = 90

        /** 从通用设置的键值解析；缺失或不是数字时用默认值。 */
        fun parse(values: Map<String, String>): PowerConfig =
            PowerConfig(
                retentionDays =
                    values["retention_days"]?.trim()?.toIntOrNull() ?: DEFAULT_RETENTION_DAYS,
                dailyRetentionDays =
                    values["daily_retention_days"]?.trim()?.toIntOrNull()
                        ?: DEFAULT_DAILY_RETENTION_DAYS,
            )
    }
}

@Immutable
data class PowerSettingsState(
    val loading: Boolean = true,
    val config: PowerConfig = PowerConfig(),
    val calibration: PowerCalibration? = null,
    val busy: Boolean = false,
    val clamped: List<Clamped> = emptyList(),
    val message: UiMessage? = null,
)

class PowerSettingsViewModel(private val client: CoreClient, bus: AppEventBus) :
    WriteViewModel(bus) {
    private data class Data(val config: PowerConfig?, val calibration: PowerCalibration?)

    private val data = MutableStateFlow(Data(null, null))

    val uiState: StateFlow<PowerSettingsState> =
        combine(data, clampedFlow, busyFlow, messageFlow) { d, c, b, m ->
                PowerSettingsState(
                    loading = d.config == null,
                    config = d.config ?: PowerConfig(),
                    calibration = d.calibration,
                    busy = b,
                    clamped = c,
                    message = m,
                )
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, PowerSettingsState())

    init {
        load()
    }

    override fun onConflict() = load()

    private fun load() {
        viewModelScope.launch {
            coreCatching {
                coroutineScope {
                    val valuesDeferred = async { client.extensions.genericSettings(POWER_EXT_ID) }
                    val calDeferred = async { client.extensions.power.calibration() }
                    PowerConfig.parse(valuesDeferred.await()) to calDeferred.await()
                }
            }
                .onSuccess { (config, cal) -> data.value = Data(config, cal) }
                .onFailure { e -> messageFlow.value = errorMessage(e) }
        }
    }

    fun setRetentionDays(days: Int) = setKey("retention_days", days.toString())

    fun setDailyRetentionDays(days: Int) = setKey("daily_retention_days", days.toString())

    private fun setKey(key: String, value: String) = write {
        val current = client.extensions.genericSettings(POWER_EXT_ID)
        val result = client.extensions.setGenericSettings(POWER_EXT_ID, current + (key to value))
        val fresh = client.extensions.genericSettings(POWER_EXT_ID)
        data.update { it.copy(config = PowerConfig.parse(fresh)) }
        result
    }

    /** 乘数 0 表示自动。 */
    fun setCalibration(dualCell: Boolean, voltage: Double, current: Double) = act {
        val cal = client.extensions.power.setCalibration(dualCell, voltage, current)
        data.update { it.copy(calibration = cal) }
    }

    /** 清除已学习的乘数并重新学习，保留当前手动设置。 */
    fun relearn() = act {
        val old = client.extensions.power.calibration()
        val cal =
            client.extensions.power.setCalibration(
                old.dualCell,
                old.voltageMultiplier,
                old.currentMultiplier,
                relearn = true,
            )
        data.update { it.copy(calibration = cal) }
    }
}
