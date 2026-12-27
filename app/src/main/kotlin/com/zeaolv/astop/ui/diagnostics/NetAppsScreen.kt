package com.zeaolv.astop.ui.diagnostics

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.AppFilter
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.NetSpeedSource
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import com.zeaolv.astop.ui.common.formatBytes
import com.zeaolv.astop.ui.common.formatRate
import com.zeaolv.astop.ui.common.rememberAppLabel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 网速采样间隔，页面按此节奏刷新。 */
private const val NET_APPS_REFRESH_MS = 5_000L

private const val APP_PAGE_LIMIT = 200
private const val APP_MAX_PAGES = 50

/** 因未知应用 uid 重取映射的最短间隔。 */
private const val UNKNOWN_REFETCH_MS = 30_000L

/** 每张卡片的应用数；几百个应用放进一张卡会超出 GPU 纹理上限，也会一次组合全部行。 */
private const val ROWS_PER_CARD = 10

private fun isAppUid(uid: Int) = uid >= 0 && uid % 100_000 >= 10_000

@Immutable
data class NetAppRow(
    val uid: Int,
    /** 该 UID 下的应用；找不到时为空。 */
    val keys: List<AppKey>,
    val rxBytes: Long,
    val txBytes: Long,
    val rxBps: Long,
    val txBps: Long,
)

@Immutable
data class NetAppsUiState(
    val loading: Boolean = true,
    val rows: List<NetAppRow> = emptyList(),
    val source: NetSpeedSource = NetSpeedSource.NONE,
    val message: UiMessage? = null,
)

/** 网速覆盖应用：取各 UID 的累计流量与当前速率，并对应到应用。 */
class NetAppsViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val elapsedMs: () -> Long = SystemClock::elapsedRealtime,
) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(NetAppsUiState())
    val uiState: StateFlow<NetAppsUiState> = _state.asStateFlow()
    private var job: Job? = null

    /** uid 到应用；手动刷新、刷新失败、出现未知的应用 uid 时重取。 */
    private var uidKeys: Map<Int, List<AppKey>>? = null

    /** 上次因未知 uid 重取映射的时刻（elapsedRealtime），用于限频。 */
    private var lastUnknownRefetchMs = Long.MIN_VALUE / 2

    init {
        refresh()
    }

    /** [silent] 为定时刷新：不闪加载态，失败不提示；上一次未完成时忽略。 */
    fun refresh(silent: Boolean = false) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            if (!silent) _state.update { it.copy(loading = true) }
            coreCatching {
                val report = client.diagnostics.netApps()
                var map = uidKeys?.takeIf { silent } ?: fetchUidKeys().also { uidKeys = it }
                val now = elapsedMs()
                if (
                    report.apps.any { isAppUid(it.uid) && it.uid !in map } &&
                        now - lastUnknownRefetchMs >= UNKNOWN_REFETCH_MS
                ) {
                    // 页面打开期间新装的应用：限频重取一次
                    lastUnknownRefetchMs = now
                    map = fetchUidKeys().also { uidKeys = it }
                }
                report to map
            }
                .onSuccess { (report, map) ->
                    val rows =
                        report.apps.map {
                            NetAppRow(
                                it.uid,
                                map[it.uid].orEmpty(),
                                it.rxBytes,
                                it.txBytes,
                                it.rxBps,
                                it.txBps,
                            )
                        }
                    _state.update {
                        it.copy(loading = false, rows = rows, source = report.source)
                    }
                }
                .onFailure { e ->
                    uidKeys = null
                    val msg = if (silent) null else messageOf(e)
                    _state.update { it.copy(loading = false, message = msg ?: it.message) }
                }
        }
    }

    private suspend fun fetchUidKeys(): Map<Int, List<AppKey>> {
        val map = HashMap<Int, MutableList<AppKey>>()
        var cursor: String? = null
        var pages = 0
        do {
            val page = client.apps.list(AppFilter(), cursor, APP_PAGE_LIMIT)
            for (a in page.items) map.getOrPut(a.uid) { ArrayList() }.add(a.key)
            cursor = page.nextCursor
            pages++
        } while (cursor != null && pages < APP_MAX_PAGES)
        return map
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

/** STARTED 期间每 [NET_APPS_REFRESH_MS] 静默刷新；切后台即停。 */
@Composable
private fun NetAppsRefreshEffect(vm: NetAppsViewModel) {
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(vm)
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(NET_APPS_REFRESH_MS)
                current.refresh(silent = true)
            }
        }
    }
}

@Composable
fun NetAppsScreen(vm: NetAppsViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    NetAppsRefreshEffect(vm)
    PageScaffold(
        stringResource(R.string.net_apps_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            GlassIconButton(
                AStopIcons.refresh.outline,
                stringResource(R.string.action_refresh),
                { vm.refresh() },
            )
        },
    ) { padding ->
        NetAppsList(state, padding)
    }
}

@Composable
internal fun NetAppsList(state: NetAppsUiState, padding: PaddingValues) {
    val chunks = remember(state.rows) { state.rows.chunked(ROWS_PER_CARD) }
    PageList(padding) {
        when {
            state.loading && state.rows.isEmpty() ->
                item(key = "loading", contentType = "loading") { LoadingBox() }
            state.rows.isEmpty() ->
                item(key = "empty", contentType = "card") {
                    EmptyHint(stringResource(R.string.net_apps_empty))
                }
            else -> {
                item(key = "note", contentType = "card") {
                    GroupCard {
                        CardBody {
                            BodyText(
                                stringResource(
                                    R.string.net_apps_note,
                                    stringResource(netSpeedSourceRes(state.source)),
                                )
                            )
                        }
                    }
                }
                itemsIndexed(
                    chunks,
                    key = { i, _ -> "rows-$i" },
                    contentType = { _, _ -> "rows" },
                ) { _, chunk ->
                    GroupCard { chunk.forEach { NetAppListRow(it) } }
                }
            }
        }
    }
}

@Composable
private fun NetAppListRow(row: NetAppRow) {
    val context = LocalContext.current
    val first = row.keys.firstOrNull()
    val label = first?.let { rememberAppLabel(it.packageName) }
    val title =
        when {
            label == null -> stringResource(R.string.net_apps_unknown_uid, row.uid)
            row.keys.size > 1 -> stringResource(R.string.net_apps_more, label, row.keys.size)
            else -> label
        }
    ListRow(
        title,
        subtitle =
            stringResource(
                R.string.net_apps_total,
                formatBytes(context, row.rxBytes),
                formatBytes(context, row.txBytes),
            ),
        leading = if (first != null) ({ AppIcon(first, 40.dp) }) else null,
        leadingIcon = if (first == null) AStopIcons.apps.outline else null,
        trailing = if (row.rxBps > 0 || row.txBps > 0) ({ SpeedColumn(row) }) else null,
    )
}

@Composable
private fun RowScope.SpeedColumn(row: NetAppRow) {
    val context = LocalContext.current
    Column(horizontalAlignment = Alignment.End) {
        Text(
            "↓ ${formatRate(context, row.rxBps)}",
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurfaceVariant,
        )
        Text(
            "↑ ${formatRate(context, row.txBps)}",
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurfaceVariant,
        )
    }
}
