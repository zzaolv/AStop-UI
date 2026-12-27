package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.MAX_PAGE_LIMIT
import com.zeaolv.astop.sdk.WakeMode
import com.zeaolv.astop.sdk.WakeRule
import com.zeaolv.astop.sdk.WakeRuleQuery
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import java.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val MAX_PAGES = 50

@Immutable
data class WakeAppPageState(
    val loading: Boolean = true,
    val mode: WakeMode = WakeMode.ALLOW,
    val rules: List<WakeRule> = emptyList(),
    val unavailable: Boolean = false,
    val undo: WakeUndoInfo? = null,
    val busy: Boolean = false,
    val message: UiMessage? = null,
)

class WakeChainAppViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val key: AppKey,
    private val clock: Clock = Clock.systemUTC(),
    private val onChanged: () -> Unit = {},
) : CoreViewModel(bus) {
    private val _state = MutableStateFlow(WakeAppPageState())
    val uiState: StateFlow<WakeAppPageState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            coreCatching { client.extensions.wakechain.appMode(key) to fetchRules() }
                .onSuccess { (mode, rules) ->
                    _state.update {
                        it.copy(loading = false, mode = mode, rules = rules, unavailable = false)
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(loading = false, unavailable = true, message = messageOf(e))
                    }
                }
        }
    }

    /** 失败时恢复显示并提示。 */
    fun setMode(mode: WakeMode) {
        val before = _state.value.mode
        if (mode == before) return
        _state.update { it.copy(mode = mode) }
        viewModelScope.launch {
            coreCatching { client.extensions.wakechain.setAppMode(key, mode) }
                .onSuccess { onChanged() }
                .onFailure { e -> _state.update { it.copy(mode = before, message = messageOf(e)) } }
        }
    }

    fun save(draft: WakeRuleDraft) {
        if (!draft.valid || !draft.priorityInRange || !draft.usersValid) {
            _state.update { it.copy(message = UiMessage(R.string.err_invalid_argument)) }
            return
        }
        mutate {
            val change = client.extensions.wakechain.setRule(draft.toRule())
            change.undo.forRule(change.rule.id)
        }
    }

    fun delete(rule: WakeRule) {
        mutate { client.extensions.wakechain.deleteRule(rule.id).forRule(rule.id) }
    }

    /** 撤销最近一次修改；凭据过期时提示。 */
    fun undo() {
        val u = _state.value.undo ?: return
        if (!clock.instant().isBefore(u.expires)) {
            _state.update {
                it.copy(undo = null, message = UiMessage(R.string.ext_wakechain_undo_expired))
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            coreCatching { client.extensions.wakechain.undoRule(u.ruleId, u.token) }
                .onSuccess {
                    onChanged()
                    _state.update {
                        it.copy(undo = null, message = UiMessage(R.string.ext_wakechain_undone))
                    }
                    load()
                }
                .onFailure { e -> _state.update { it.copy(undo = null, message = messageOf(e)) } }
            _state.update { it.copy(busy = false) }
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    /** 写入后记下撤销凭据并刷新规则。 */
    private fun mutate(call: suspend () -> WakeUndoInfo) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            coreCatching { call() }
                .onSuccess { undo ->
                    onChanged()
                    _state.update { it.copy(undo = undo) }
                    load()
                }
                .onFailure { e -> _state.update { it.copy(message = messageOf(e)) } }
            _state.update { it.copy(busy = false) }
        }
    }

    /** 规则查询只按包名子串过滤，这里取全部页后再精确到本应用实例（含分身用户匹配）。 */
    private suspend fun fetchRules(): List<WakeRule> {
        val pkg = key.packageName
        val out = ArrayList<WakeRule>()
        var cursor: String? = null
        var pages = 0
        do {
            val page =
                client.extensions.wakechain.rules(
                    WakeRuleQuery(cursor = cursor, limit = MAX_PAGE_LIMIT, query = pkg)
                )
            out += page.items.filter { it.appliesTo(key) }
            cursor = page.nextCursor
            pages++
        } while (cursor != null && pages < MAX_PAGES)
        return out
    }
}

/** 规则是否适用于指定应用实例（调用方或目标匹配该包名且用户匹配或通配）。 */
internal fun WakeRule.appliesTo(key: AppKey): Boolean {
    val matchesTarget =
        target == key.packageName && (targetUser == null || targetUser == key.userId)
    val matchesCaller =
        caller == key.packageName && (callerUser == null || callerUser == key.userId)
    return matchesTarget || matchesCaller
}
