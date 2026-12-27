package com.zeaolv.astop.ui.diagnostics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.CoreStatus
import com.zeaolv.astop.sdk.DatabaseMaintainResult
import com.zeaolv.astop.sdk.DatabaseOp
import com.zeaolv.astop.sdk.DatabaseSizeChange
import com.zeaolv.astop.sdk.DatabaseStats
import com.zeaolv.astop.sdk.Health
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Hook 探测器 / 内核辅助两页共用的 [Health] 快照；页面可见时每 2 秒刷新。 */
@Immutable
data class HealthMonitorUiState(
    val health: Health? = null,
    /** 取数时的核心状态（有效内核事件源等）。 */
    val core: CoreStatus? = null,
    /** 取数时刻，用于换算探针连接时长。 */
    val now: Instant? = null,
    val loading: Boolean = true,
    val daemonUnreachable: Boolean = false,
    val message: UiMessage? = null,
)

class HealthMonitorViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val clock: Clock = Clock.systemUTC(),
) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(HealthMonitorUiState())
    val uiState: StateFlow<HealthMonitorUiState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        refresh()
    }

    /** [silent] 为定时刷新：不闪加载态，失败不提示；上一次未完成时忽略。 */
    fun refresh(silent: Boolean = false) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            if (!silent) _state.update { it.copy(loading = true) }
            coreCatching { client.diagnostics.health() }
                .onSuccess { h ->
                    _state.update {
                        it.copy(
                            health = h,
                            core = client.status.core.value,
                            now = Instant.now(clock),
                            loading = false,
                            daemonUnreachable = false,
                        )
                    }
                }
                .onFailure { e ->
                    val msg = if (silent) null else messageOf(e)
                    _state.update {
                        it.copy(
                            loading = false,
                            daemonUnreachable = e is CoreException.DaemonUnreachable,
                            message = msg ?: it.message,
                        )
                    }
                }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

enum class CleanMode {
    /** 只做检查点与 VACUUM，不删数据。 */
    LOSSLESS,
    /** 清空全部可清理项再整理。 */
    DEEP,
    /** 只清空勾选的可清理项再整理。 */
    CUSTOM,
}

/** [maintaining] 期间显示整理动画；[result] 非空时弹结果窗。 */
@Immutable
data class DatabaseUiState(
    val stats: DatabaseStats? = null,
    val loading: Boolean = true,
    val daemonUnreachable: Boolean = false,
    val sheetOpen: Boolean = false,
    val mode: CleanMode = CleanMode.LOSSLESS,
    val selected: Set<String> = emptySet(),
    val confirming: Boolean = false,
    val maintaining: Boolean = false,
    /** 本次要清理的行数，供整理动画选步骤。 */
    val maintainPurgeRows: Long = 0,
    val result: DatabaseMaintainResult? = null,
    val message: UiMessage? = null,
) {
    /** 当前档位会清空的项 id：无损档为空，深度档为全部，自定义档取勾选（忽略已不存在的 id）。 */
    val purgeIds: Set<String>
        get() {
            val all = stats?.purgeTargets?.map { it.id }.orEmpty().toSet()
            return when (mode) {
                CleanMode.LOSSLESS -> emptySet()
                CleanMode.DEEP -> all
                CleanMode.CUSTOM -> selected.intersect(all)
            }
        }

    val purgeRows: Long
        get() = stats?.purgeTargets.orEmpty().filter { it.id in purgeIds }.sumOf { it.rows }

    /** 所有库的 WAL + 空闲页字节数，即无损整理预计释放的空间。 */
    val baseReclaimBytes: Long
        get() = stats?.files.orEmpty().sumOf { it.walBytes + it.reclaimableBytes }
}

/**
 * 数据库统计与三档整理（先 CHECK 再 VACUUM，清理项随第一步传）；会删历史数据的整理（深度 / 自定义且有勾选）先进入
 * [DatabaseUiState.confirming]，确认后才执行。
 */
class DatabaseViewModel(private val client: CoreClient, bus: AppEventBus) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(DatabaseUiState())
    val uiState: StateFlow<DatabaseUiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    init {
        refresh()
    }

    /** 整理进行中忽略。 */
    fun refresh() {
        if (loadJob?.isActive == true || _state.value.maintaining) return
        loadJob = viewModelScope.launch { load() }
    }

    private suspend fun load() {
        _state.update { it.copy(loading = true) }
        coreCatching { client.diagnostics.databaseStats() }
            .onSuccess { s ->
                _state.update {
                    it.copy(stats = s, loading = false, daemonUnreachable = false)
                }
            }
            .onFailure { e ->
                val msg = messageOf(e)
                _state.update {
                    it.copy(
                        loading = false,
                        daemonUnreachable = e is CoreException.DaemonUnreachable,
                        message = msg,
                    )
                }
            }
    }

    fun openSheet() = _state.update { if (it.maintaining) it else it.copy(sheetOpen = true) }

    fun closeSheet() = _state.update { it.copy(sheetOpen = false) }

    fun setMode(mode: CleanMode) = _state.update { it.copy(mode = mode) }

    fun toggleTarget(id: String) = _state.update {
        it.copy(selected = if (id in it.selected) it.selected - id else it.selected + id)
    }

    /** 会删数据则先二次确认，否则直接执行。 */
    fun requestStart() {
        val s = _state.value
        if (s.maintaining) return
        if (s.purgeIds.isEmpty()) start() else _state.update { it.copy(confirming = true) }
    }

    fun dismissConfirm() = _state.update { it.copy(confirming = false) }

    fun confirmStart() {
        _state.update { it.copy(confirming = false) }
        start()
    }

    private fun start() {
        val s = _state.value
        if (s.maintaining) return
        val purge = s.purgeIds
        _state.update {
            it.copy(
                sheetOpen = false,
                confirming = false,
                maintaining = true,
                maintainPurgeRows = s.purgeRows,
            )
        }
        viewModelScope.launch {
            coreCatching {
                val first = client.diagnostics.maintainDatabase(DatabaseOp.CHECK, purge)
                val second = client.diagnostics.maintainDatabase(DatabaseOp.VACUUM)
                mergeMaintain(first, second)
            }
                .onSuccess { r -> _state.update { it.copy(result = r) } }
                .onFailure { e ->
                    val msg = messageOf(e)
                    _state.update { it.copy(message = msg) }
                }
            _state.update { it.copy(maintaining = false) }
            // 无论成败都刷新统计（清理可能已部分生效）
            load()
        }
    }

    fun dismissResult() = _state.update { it.copy(result = null) }

    fun messageShown() = _state.update { it.copy(message = null) }
}

/** 合并"检查点（含清理）"与"VACUUM"两步结果：每库取第一步的整理前、第二步的整理后，清理行数取第一步；第二步没有的库沿用第一步的整理后大小。 */
internal fun mergeMaintain(
    first: DatabaseMaintainResult,
    second: DatabaseMaintainResult,
): DatabaseMaintainResult {
    val after = second.sizes.associate { it.db to it.afterBytes }
    val sizes =
        first.sizes.map { DatabaseSizeChange(it.db, it.beforeBytes, after[it.db] ?: it.afterBytes) }
    val extra = second.sizes.filter { s -> first.sizes.none { it.db == s.db } }
    return DatabaseMaintainResult(sizes + extra, first.purgedRows + second.purgedRows)
}
