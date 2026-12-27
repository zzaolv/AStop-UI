package com.zeaolv.astop.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.StateFlow

/** 当前页是否是主导航里停稳的那一页；相邻的标签页虽然还在组合中，但不在前台，实时数据应暂停。 */
val LocalTabActive = compositionLocalOf { true }

/**
 * 只在 [active] 且界面至少 STARTED 时收集；不收集时保留最后一个值（`WhileSubscribed` 的上游随之停止）。 用于标签页里的实时数据：滑到别的标签页后不再刷新。
 */
@Composable
fun <T> StateFlow<T>.collectWhileActive(active: Boolean = LocalTabActive.current): State<T> {
    val owner = LocalLifecycleOwner.current
    val state = remember(this) { mutableStateOf(value) }
    LaunchedEffect(this, active, owner) {
        if (!active) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            collect { state.value = it }
        }
    }
    return state
}
