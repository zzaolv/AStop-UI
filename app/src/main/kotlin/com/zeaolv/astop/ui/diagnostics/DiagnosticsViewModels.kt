package com.zeaolv.astop.ui.diagnostics

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.CoreStatus
import com.zeaolv.astop.sdk.Health
import com.zeaolv.astop.sdk.LicenseState
import com.zeaolv.astop.sdk.RestartReport
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class DiagnosticsUiState(
    val core: CoreStatus? = null,
    val license: LicenseState? = null,
    val health: Health? = null,
    val restarts: List<RestartReport> = emptyList(),
    val loading: Boolean = true,
    val daemonUnreachable: Boolean = false,
    val busy: Boolean = false,
    val lastChecked: Instant? = null,
    val message: UiMessage? = null,
)

class DiagnosticsViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val clock: Clock = Clock.systemUTC(),
) : CoreViewModel(bus) {
    private val local = MutableStateFlow(DiagnosticsUiState())
    private var refreshJob: Job? = null

    val uiState: StateFlow<DiagnosticsUiState> =
        combine(client.status.core, client.license.state, local) { core, lic, l ->
                l.copy(core = core, license = lic)
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                DiagnosticsUiState(
                    core = client.status.core.value,
                    license = client.license.state.value,
                ),
            )

    init {
        refresh()
    }

    /** [silent] 为定时复查：不闪加载态，失败不提示；已有检查在进行时忽略。 */
    fun refresh(silent: Boolean = false) {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            if (!silent) local.update { it.copy(loading = true) }
            coreCatching { client.diagnostics.health() to client.diagnostics.restartReports() }
                .onSuccess { (h, r) ->
                    local.update {
                        it.copy(
                            health = h.copy(checks = groupHealthChecks(h.checks)),
                            restarts = r,
                            loading = false,
                            daemonUnreachable = false,
                            lastChecked = Instant.now(clock),
                        )
                    }
                }
                .onFailure { e ->
                    val msg = if (silent) null else messageOf(e)
                    local.update {
                        it.copy(
                            loading = false,
                            daemonUnreachable =
                                e is com.zeaolv.astop.sdk.CoreException.DaemonUnreachable,
                            lastChecked = Instant.now(clock),
                            message = msg ?: it.message,
                        )
                    }
                }
        }
    }

    /** 导出失败时调用 [discard] 清理 SAF 已创建的空文件；守护进程未实现导出时提示暂不支持。 */
    fun exportBundle(uri: Uri, discard: (Uri) -> Unit = {}) {
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            coreCatching { client.diagnostics.exportBundle(uri) }
                .onSuccess {
                    local.update {
                        it.copy(message = UiMessage(com.zeaolv.astop.R.string.diag_done))
                    }
                }
                .onFailure { e ->
                    withContext(Dispatchers.IO) { discard(uri) }
                    val msg =
                        if (e is CoreException.UpdateRequired) {
                            UiMessage(com.zeaolv.astop.R.string.diag_export_unsupported)
                        } else {
                            messageOf(e)
                        }
                    local.update { it.copy(message = msg) }
                }
            local.update { it.copy(busy = false) }
        }
    }

    fun applyDaemonUpdate() = act { client.updates.applyDaemonUpdateNow() }

    fun messageShown() = local.update { it.copy(message = null) }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            coreCatching { block() }
                .onSuccess {
                    local.update {
                        it.copy(message = UiMessage(com.zeaolv.astop.R.string.diag_done))
                    }
                }
                .onFailure { e ->
                    val msg = messageOf(e)
                    local.update { it.copy(message = msg) }
                }
            local.update { it.copy(busy = false) }
        }
    }
}
