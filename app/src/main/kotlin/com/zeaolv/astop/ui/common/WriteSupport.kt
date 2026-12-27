package com.zeaolv.astop.ui.common

import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.sdk.ApplyResult
import com.zeaolv.astop.sdk.Clamped
import com.zeaolv.astop.sdk.CoreException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * "写配置"的 ViewModel 基类：`ApplyResult.clamped` 逐项提示；`Conflict` 提示"配置已变化，请重做"（[onConflict]
 * 由子类刷新数据）；其余错误按类型映射。
 */
abstract class WriteViewModel(bus: AppEventBus) : CoreViewModel(bus) {
    protected val messageFlow = MutableStateFlow<UiMessage?>(null)
    protected val clampedFlow = MutableStateFlow<List<Clamped>>(emptyList())
    protected val busyFlow = MutableStateFlow(false)

    /** 默认不做事（订阅型数据本身会更新）。 */
    protected open fun onConflict() {}

    protected fun write(call: suspend () -> ApplyResult) {
        viewModelScope.launch {
            busyFlow.value = true
            coreCatching { call() }
                .onSuccess { r -> if (r.clamped.isNotEmpty()) clampedFlow.value = r.clamped }
                .onFailure { e -> messageFlow.value = errorMessage(e) }
            busyFlow.value = false
        }
    }

    protected fun act(call: suspend () -> Unit) {
        viewModelScope.launch {
            busyFlow.value = true
            coreCatching { call() }.onFailure { e -> messageFlow.value = errorMessage(e) }
            busyFlow.value = false
        }
    }

    protected fun errorMessage(e: Throwable): UiMessage =
        if (e is CoreException.Conflict) {
            onConflict()
            UiMessage(R.string.err_conflict_redo)
        } else {
            messageOf(e)
        }

    fun messageShown() {
        messageFlow.value = null
    }

    fun dismissClamped() {
        clampedFlow.value = emptyList()
    }
}
