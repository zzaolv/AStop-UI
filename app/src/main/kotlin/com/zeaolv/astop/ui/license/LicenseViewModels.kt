package com.zeaolv.astop.ui.license

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.AccountSession
import com.zeaolv.astop.sdk.ActivationResult
import com.zeaolv.astop.sdk.CloudBackup
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.ImportReport
import com.zeaolv.astop.sdk.LicenseCredentials
import com.zeaolv.astop.sdk.LicenseState
import com.zeaolv.astop.sdk.PendingOrder
import com.zeaolv.astop.sdk.PurchaseInfo
import com.zeaolv.astop.sdk.SecondaryDevice
import com.zeaolv.astop.sdk.SecondarySlot
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class LicenseUiState(
    val license: LicenseState,
    val input: String = "",
    val busy: Boolean = false,
    /** 最近一次激活 / 恢复 / 试用的结果；界面按分支展示。 */
    val outcome: ActivationResult? = null,
    val purchase: PurchaseInfo? = null,
    val secondaries: List<SecondaryDevice> = emptyList(),
    /** 副设备列表正在刷新。 */
    val secondariesLoading: Boolean = false,
    val pending: List<PendingOrder> = emptyList(),
    /** 本机设备指纹与认证凭证；尚未取得时为 null。 */
    val credentials: LicenseCredentials? = null,
    /** 副设备额度；不是主设备或尚未取得时为 null。 */
    val slot: SecondarySlot? = null,
    /** 正在重置授权。 */
    val resetting: Boolean = false,
    val message: UiMessage? = null,
)

/** 副设备额度的按天换算，供环形进度与文字显示。 */
@Immutable
data class SlotQuota(
    val totalDays: Long,
    val remainingDays: Long,
    val usedDays: Long,
    /** 剩余 / 总计，0~1。 */
    val fraction: Float,
)

/** 总额度为 0（服务端没给）时的兜底天数。 */
internal const val DEFAULT_SLOT_TOTAL_DAYS = 371L

/** 把额度换算成天；总计为 0 时按 [DEFAULT_SLOT_TOTAL_DAYS] 兜底，已用 = 总计 - 剩余。 */
internal fun slotQuota(slot: SecondarySlot): SlotQuota {
    val total = slot.totalAllowed.toDays().takeIf { it > 0 } ?: DEFAULT_SLOT_TOTAL_DAYS
    val remaining = slot.remaining.toDays().coerceIn(0, total)
    return SlotQuota(
        totalDays = total,
        remainingDays = remaining,
        usedDays = total - remaining,
        fraction = (remaining.toFloat() / total).coerceIn(0f, 1f),
    )
}

/** 掩码：保留前 6 后 4，中间省略号；不超过 10 个字符原样返回。 */
internal fun maskCredential(value: String): String =
    if (value.length <= 10) value else value.take(6) + "…" + value.takeLast(4)

/**
 * 授权页 ViewModel。输入识别（去空白、`MAN-` / `ORD-` / `TMP-` 前缀）与错误码到 [ActivationResult] 的映射都在 core-sdk 内完成，
 * 界面只传原文、按结果分支展示。
 */
class LicenseViewModel(private val client: CoreClient, bus: AppEventBus) : CoreViewModel(bus) {
    private val local = MutableStateFlow(LicenseUiState(client.license.state.value))

    val uiState: StateFlow<LicenseUiState> =
        combine(client.license.state, client.license.pendingOrders, local) { license, pending, l ->
                l.copy(license = license, pending = pending)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), local.value)

    init {
        loadPurchase()
        loadSecondaries()
        loadAuthDetails()
    }

    fun setInput(text: String) = local.update { it.copy(input = text) }

    fun activate() = run { client.license.activate(local.value.input) }

    fun startTrial() = run { client.license.activateTrial() }

    /** 用户手动恢复授权：允许弹出身份确认。 */
    fun recover() = run { client.license.recover(force = true) }

    fun activateAsSecondary() = run { client.license.activateAsSecondary() }

    /** 转移主设备到本机：传入订单号时一并提交以完成身份核验；留空时由 SDK 尝试复用最近输入的订单号。 */
    fun transferPrimary(orderId: String = "") = run {
        val trimmed = orderId.trim()
        if (trimmed.isNotEmpty()) client.license.transferPrimary(trimmed)
        else client.license.transferPrimary()
    }

    /** 清除本机授权信息；成功后授权状态变为未授权并提示，失败显示错误。 */
    fun resetLicense() {
        if (local.value.resetting) return
        viewModelScope.launch {
            local.update { it.copy(resetting = true) }
            coreCatching { client.license.reset() }
                .onSuccess {
                    local.update {
                        it.copy(
                            resetting = false,
                            outcome = null,
                            credentials = null,
                            slot = null,
                            secondaries = emptyList(),
                            message = UiMessage(R.string.license_reset_done),
                        )
                    }
                    loadAuthDetails()
                }
                .onFailure { e ->
                    local.update { it.copy(resetting = false) }
                    report(e)
                }
        }
    }

    fun dismissOutcome() = local.update { it.copy(outcome = null) }

    fun messageShown() = local.update { it.copy(message = null) }

    /** 手动刷新副设备列表；失败时给出提示。 */
    fun refreshSecondaries() = loadSecondaries(report = true)

    /** 复制成功后的提示："[label] 已复制"。 */
    fun copied(label: String) = local.update {
        it.copy(message = UiMessage(R.string.license_copied, listOf(label)))
    }

    fun unbindSecondary(id: String) {
        viewModelScope.launch {
            coreCatching { client.license.unbindSecondary(id) }
                .onSuccess { loadSecondaries() }
                .onFailure { e -> report(e) }
        }
    }

    private fun run(call: suspend () -> ActivationResult) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.update { it.copy(busy = true, outcome = null) }
            coreCatching { call() }
                .onSuccess { r ->
                    local.update {
                        it.copy(
                            busy = false,
                            outcome = r,
                            input = if (r is ActivationResult.Success) "" else it.input,
                        )
                    }
                    if (r is ActivationResult.Success) {
                        loadSecondaries()
                        loadAuthDetails()
                    }
                }
                .onFailure { e ->
                    local.update { it.copy(busy = false) }
                    report(e)
                }
        }
    }

    private fun report(e: Throwable) {
        val msg = messageOf(e)
        local.update { it.copy(message = msg) }
    }

    private fun loadPurchase() {
        viewModelScope.launch {
            coreCatching { client.license.purchaseInfo() }
                .onSuccess { p -> local.update { it.copy(purchase = p) } }
        }
    }

    private fun loadAuthDetails() {
        viewModelScope.launch {
            coreCatching { client.license.credentials() }
                .onSuccess { c -> local.update { it.copy(credentials = c) } }
        }
        loadSlot()
    }

    private fun loadSlot() {
        viewModelScope.launch {
            coreCatching { client.license.secondarySlot() }
                .onSuccess { s -> local.update { it.copy(slot = s) } }
        }
    }

    private fun loadSecondaries(report: Boolean = false) {
        viewModelScope.launch {
            local.update { it.copy(secondariesLoading = true) }
            coreCatching { client.license.secondaries() }
                .onSuccess { s ->
                    local.update { it.copy(secondaries = s, secondariesLoading = false) }
                    loadSlot()
                }
                .onFailure { e ->
                    local.update { it.copy(secondariesLoading = false) }
                    if (report) report(e)
                }
        }
    }
}

@Immutable
data class AccountUiState(
    val session: AccountSession? = null,
    val busy: Boolean = false,
    val message: UiMessage? = null,
)

class AccountViewModel(private val client: CoreClient, bus: AppEventBus) : CoreViewModel(bus) {
    private val local = MutableStateFlow(AccountUiState())

    val uiState: StateFlow<AccountUiState> =
        combine(client.account.session, local) { s, l -> l.copy(session = s) }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                AccountUiState(client.account.session.value),
            )

    fun login(account: String, password: String) = call {
        client.account.login(account.trim(), password)
    }

    fun register(account: String, password: String) = call {
        client.account.register(account.trim(), password)
    }

    fun logout() = call { client.account.logout() }

    fun messageShown() = local.update { it.copy(message = null) }

    private fun call(block: suspend () -> Unit) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            coreCatching { block() }
                .onFailure { e ->
                    val msg = messageOf(e)
                    local.update { it.copy(message = msg) }
                }
            local.update { it.copy(busy = false) }
        }
    }
}

/** 备份页状态：云备份列表 + 本地导出 / 导入。 */
@Immutable
data class BackupUiState(
    val session: AccountSession? = null,
    val backups: List<CloudBackup> = emptyList(),
    val loading: Boolean = false,
    val busy: Boolean = false,
    /** 最近一次恢复 / 导入的报告：导入的条目数与被跳过 / 夹取的明细。 */
    val report: ImportReport? = null,
    val message: UiMessage? = null,
)

class BackupViewModel(private val client: CoreClient, bus: AppEventBus) : CoreViewModel(bus) {
    private val local = MutableStateFlow(BackupUiState())

    val uiState: StateFlow<BackupUiState> =
        combine(client.account.session, local) { s, l -> l.copy(session = s) }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                BackupUiState(session = client.account.session.value),
            )

    init {
        refresh()
    }

    fun refresh() {
        if (client.account.session.value == null) return
        viewModelScope.launch {
            local.update { it.copy(loading = true) }
            coreCatching { client.account.cloudBackups() }
                .onSuccess { list -> local.update { it.copy(backups = list, loading = false) } }
                .onFailure { e -> fail(e) }
        }
    }

    fun upload() = run {
        client.account.uploadBackup()
        refresh()
    }

    fun restore(version: Int) = run {
        val r = client.account.restoreBackup(version)
        local.update { it.copy(report = r) }
    }

    fun exportLocal(uri: Uri) = run { client.backup.export(uri) }

    fun importLocal(uri: Uri) = run {
        val r = client.backup.import(uri)
        local.update { it.copy(report = r) }
    }

    fun restoreSnapshot() = run { client.backup.restoreLastSnapshot() }

    fun dismissReport() = local.update { it.copy(report = null) }

    fun messageShown() = local.update { it.copy(message = null) }

    private fun run(block: suspend () -> Unit) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            coreCatching { block() }.onFailure { e -> fail(e) }
            local.update { it.copy(busy = false) }
        }
    }

    private fun fail(e: Throwable) {
        val msg = messageOf(e)
        local.update { it.copy(loading = false, message = msg) }
    }
}
