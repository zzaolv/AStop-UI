package com.zeaolv.astop.ui.extensions

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.CatalogEntry
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.ExtensionInfo
import com.zeaolv.astop.sdk.InstallProgress
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class ExtensionsUiState(
    val installed: List<ExtensionInfo> = emptyList(),
    val catalog: List<CatalogEntry> = emptyList(),
    val catalogLoading: Boolean = true,
    val catalogStale: Boolean = false,
    /** 安装进行中的扩展及其进度。 */
    val progress: Map<String, InstallProgress> = emptyMap(),
    /** 正在执行启停 / 卸载 / 重试的扩展 id。 */
    val busyIds: Set<String> = emptySet(),
    val message: UiMessage? = null,
) {
    /** 目录版本与已安装版本不同的扩展 id → 目录中的新版本。 */
    val updates: Map<String, String>
        get() {
            val versions = installed.associate { it.id to it.version }
            return catalog
                .filter { it.installed && versions[it.id]?.let { v -> v != it.version } == true }
                .associate { it.id to it.version }
        }

    val hasUpdate: Boolean
        get() = updates.isNotEmpty()
}

/** 扩展页 ViewModel：已安装扩展与扩展中心。 */
class ExtensionsViewModel(private val client: CoreClient, bus: AppEventBus) : CoreViewModel(bus) {
    private val local = MutableStateFlow(ExtensionsUiState())

    val uiState: StateFlow<ExtensionsUiState> =
        combine(client.extensions.installed, local) { installed, l ->
                l.copy(installed = installed)
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, ExtensionsUiState())

    private var refreshing = false
    private var refreshedAt: Long? = null

    init {
        refreshCatalog()
    }

    fun refreshIfStale() {
        if (refreshedAt?.let { System.currentTimeMillis() - it in 0 until 15 * 60_000L } != true)
            refreshCatalog()
    }

    fun refreshCatalog() {
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            try {
                local.update { it.copy(catalogLoading = true) }
                coreCatching { client.extensions.refreshInstalled() }
                coreCatching { client.extensions.catalog() }
                    .onSuccess { list ->
                        refreshedAt = System.currentTimeMillis()
                        local.update {
                            it.copy(catalog = list, catalogLoading = false, catalogStale = false)
                        }
                    }
                    .onFailure { e ->
                        val msg = messageOf(e)
                        local.update {
                            it.copy(
                                catalogLoading = false,
                                catalogStale = it.catalog.isNotEmpty(),
                                message = msg,
                            )
                        }
                    }
            } finally {
                refreshing = false
            }
        }
    }

    fun install(id: String) {
        if (id in local.value.progress) return
        viewModelScope.launch {
            local.update {
                it.copy(
                    progress =
                        it.progress +
                            (id to
                                InstallProgress(
                                    com.zeaolv.astop.sdk.ExtensionState.DOWNLOADING,
                                    null,
                                ))
                )
            }
            client.extensions
                .install(id)
                .catch { e ->
                    val msg = messageOf(e)
                    local.update { it.copy(message = msg) }
                }
                .collect { p -> local.update { it.copy(progress = it.progress + (id to p)) } }
            local.update { it.copy(progress = it.progress - id) }
            refreshCatalog()
        }
    }

    fun enable(id: String) = act(id) { client.extensions.enable(id) }

    fun disable(id: String) = act(id) { client.extensions.disable(id) }

    fun retry(id: String) = act(id) { client.extensions.retry(id) }

    /** 卸载（界面已二次确认）；[deleteData] 为真时同时删除扩展数据。 */
    /** 卸载并保留扩展数据，重新安装后可继续使用。 */
    fun uninstall(id: String) =
        act(id) {
            client.extensions.uninstall(id, deleteData = false)
            refreshCatalog()
        }

    private fun act(id: String, call: suspend () -> Unit) {
        viewModelScope.launch {
            local.update { it.copy(busyIds = it.busyIds + id) }
            coreCatching { call() }
                .onFailure { e ->
                    val msg = messageOf(e)
                    local.update { it.copy(message = msg) }
                }
            local.update { it.copy(busyIds = it.busyIds - id) }
        }
    }

    fun messageShown() {
        local.update { it.copy(message = null) }
    }
}
