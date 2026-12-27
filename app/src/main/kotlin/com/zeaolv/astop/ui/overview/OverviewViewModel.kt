package com.zeaolv.astop.ui.overview

import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.ViewPrefs
import com.zeaolv.astop.sdk.AccountSession
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreStatus
import com.zeaolv.astop.sdk.DeviceMetrics
import com.zeaolv.astop.sdk.EngineState
import com.zeaolv.astop.sdk.HealthLevel
import com.zeaolv.astop.sdk.LicenseState
import com.zeaolv.astop.sdk.Overview
import com.zeaolv.astop.sdk.RunningScopeCounts
import com.zeaolv.astop.ui.apps.AppScope
import com.zeaolv.astop.ui.apps.AppsDigest
import com.zeaolv.astop.ui.apps.loadAppsDigest
import com.zeaolv.astop.ui.apps.scopeCounts
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 概览页的主操作（异常提示卡上的唯一按钮；正常为 [OPEN_APPS]，不显示提示）。 */
enum class OverviewAction {
    OPEN_APPS,
    ACTIVATE_LICENSE,
    RETRY_CONNECTION,
    OPEN_DIAGNOSTICS,
}

@Immutable
data class OverviewUiState(
    val loading: Boolean = true,
    val core: CoreStatus? = null,
    val overview: Overview? = null,
    /** 「正在运行」卡上的应用小图标（前台优先），已按 [scope] 过滤。 */
    val runningIcons: List<AppKey> = emptyList(),
    /** 「正在运行」卡的范围，与运行页筛选共用。 */
    val scope: AppScope = AppScope.THIRD_PARTY,
    /** 当前范围的运行计数；尚未取到时为 null。 */
    val runningCounts: RunningScopeCounts? = null,
    val license: LicenseState? = null,
    /** 概览流因守护进程不可达而失败。 */
    val daemonUnreachable: Boolean = false,
    val session: AccountSession? = null,
    val message: UiMessage? = null,
) {
    /** 主操作：按"未授权 > 不可达 > 安全模式 > 默认"的优先级给出一个。 */
    val primaryAction: OverviewAction
        get() =
            when {
                overview?.engine == EngineState.STOPPED_UNLICENSED ||
                    license?.authorized == false -> OverviewAction.ACTIVATE_LICENSE
                daemonUnreachable || core?.daemon?.level == HealthLevel.DOWN ->
                    OverviewAction.RETRY_CONNECTION
                overview?.engine == EngineState.SAFE_MODE || core?.safeMode == true ->
                    OverviewAction.OPEN_DIAGNOSTICS
                else -> OverviewAction.OPEN_APPS
            }

    /** 健康卡片是否需要显示（有缺失项、探针未连接或待重启更新、不可达）。 */
    val hasHealthIssues: Boolean
        get() =
            daemonUnreachable ||
                core?.missingCapabilities?.isNotEmpty() == true ||
                core?.probes?.any { !it.connected || it.outdated } == true ||
                core?.safeMode == true
}

/**
 * 概览页 ViewModel：`status.overview` 的首个值是快照，之后随事件更新；数据只在页面可见时收集（`WhileSubscribed` +
 * `collectAsStateWithLifecycle`），实时指标 1 Hz。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OverviewViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val viewPrefs: ViewPrefs = ViewPrefs(),
    private val random: Random = Random.Default,
) : CoreViewModel(bus) {

    private val message = MutableStateFlow<UiMessage?>(null)

    /** 守护进程健康变化时重新订阅（不可达后恢复）。 */
    private val daemonLevel: Flow<HealthLevel> =
        client.status.core.map { it.daemon.level }.distinctUntilChanged()

    private val overviewSource: Flow<Result<Overview>> = daemonLevel.flatMapLatest {
        client.status.overview.map { Result.success(it) }.catch { emit(Result.failure(it)) }
    }

    /** 运行摘要：优先用守护进程内嵌的 `appsDigest`（带分范围计数）；旧版守护进程缺分范围计数时回退分页拉取， 只在总计数变化时重拉。 */
    private val runningDigest: Flow<AppsDigest?> =
        overviewSource
            .map { r ->
                val ov = r.getOrNull()
                val d = ov?.appsDigest
                if (d != null && d.thirdParty != null && d.system != null) {
                    Pair<AppsDigest?, List<Int>?>(
                        AppsDigest(
                            configTotal = d.configTotal,
                            configFreeze = d.configFreeze,
                            configExempt = d.configExempt,
                            runningIcons = d.runningIcons,
                            thirdParty = d.thirdParty,
                            system = d.system,
                            systemIcons = d.systemIcons,
                        ),
                        null,
                    )
                } else {
                    val counts = ov?.let {
                        listOf(it.foregroundCount, it.backgroundCount, it.frozenCount, it.totalApps)
                    }
                    Pair<AppsDigest?, List<Int>?>(null, counts)
                }
            }
            .distinctUntilChanged()
            .mapLatest { (embedded, counts) ->
                embedded
                    ?: if (counts == null) null
                    else coreCatching { loadAppsDigest(client) }.getOrNull()
            }
            .onStart { emit(null) }

    val uiState: StateFlow<OverviewUiState> =
        combine(
                client.status.core,
                client.license.state,
                overviewSource,
                client.account.session,
            ) { core, license, overview, session ->
                OverviewUiState(
                    loading = false,
                    core = core,
                    overview = overview.getOrNull(),
                    license = license,
                    daemonUnreachable = overview.isFailure,
                    session = session,
                )
            }
            .let { base ->
                combine(base, runningDigest, viewPrefs.runningScope, message) { s, d, scope, m ->
                    s.copy(
                        runningIcons =
                            d?.runningIcons
                                ?.filter { key ->
                                    when (scope) {
                                        AppScope.ALL -> true
                                        AppScope.SYSTEM -> key in d.systemIcons
                                        AppScope.THIRD_PARTY -> key !in d.systemIcons
                                    }
                                }
                                .orEmpty(),
                        scope = scope,
                        runningCounts = d?.let { scopeCounts(scope, it.thirdParty, it.system) },
                        message = m,
                    )
                }
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                OverviewUiState(
                    core = client.status.core.value,
                    license = client.license.state.value,
                    session = client.account.session.value,
                    scope = viewPrefs.runningScope.value,
                ),
            )

    /**
     * 实时指标，1 Hz；不可达时为 null。只在被收集（页面可见）时订阅。
     *
     * 出错（例如订阅时连接尚未就绪）后按 [METRICS_RETRY_MS] 起的退避重新订阅：只靠守护进程健康级别变化来重订时， 级别没变就会一直停在旧值。
     */
    val metrics: StateFlow<DeviceMetrics?> =
        daemonLevel
            .flatMapLatest {
                client.status.metrics
                    .map<DeviceMetrics, DeviceMetrics?> { it }
                    .retryWhen { _, attempt ->
                        emit(null)
                        // 退避：2、4、8、16、32 秒；重订会触发连接重试，不能太频繁
                        delay(METRICS_RETRY_MS shl attempt.coerceAtMost(4L).toInt())
                        true
                    }
            }
            .let { sampleMetrics(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** 把 1 Hz 的原始指标按 2～5 秒的随机间隔取样：间隔内 CPU 与网速取平均，内存取最新一次。首个值立即发出； 不可达（null）也立即发出。 */
    private fun sampleMetrics(source: Flow<DeviceMetrics?>): Flow<DeviceMetrics?> = channelFlow {
        val window = ArrayList<DeviceMetrics>()
        var deadline = 0L
        var first = true
        source.collect { m ->
            if (m == null) {
                window.clear()
                first = true
                send(null)
                return@collect
            }
            window += m
            val now = SystemClock.elapsedRealtime()
            if (first || now >= deadline) {
                send(averageMetrics(window))
                window.clear()
                first = false
                deadline = now + random.nextLong(SAMPLE_MIN_MS, SAMPLE_MAX_MS + 1)
            }
        }
    }

    /** 主操作为"重新检查"时调用。 */
    fun retryConnection() {
        viewModelScope.launch {
            coreCatching { client.setup.refresh() }.onFailure { message.value = messageOf(it) }
        }
    }

    fun messageShown() {
        message.value = null
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val METRICS_RETRY_MS = 2_000L
        const val SAMPLE_MIN_MS = 2_000L
        const val SAMPLE_MAX_MS = 5_000L
    }
}

/** 一段时间内的指标：CPU 与网速取平均，内存与电量取最新。 */
internal fun averageMetrics(window: List<DeviceMetrics>): DeviceMetrics {
    val last = window.last()
    if (window.size == 1) return last
    return last.copy(
        cpuPercent = window.sumOf { it.cpuPercent } / window.size,
        netRxBytesPerSec = window.sumOf { it.netRxBytesPerSec } / window.size,
        netTxBytesPerSec = window.sumOf { it.netTxBytesPerSec } / window.size,
    )
}
