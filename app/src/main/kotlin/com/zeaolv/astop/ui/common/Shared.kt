package com.zeaolv.astop.ui.common

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.data.LocalAppContainer

/** 由根导航提供，页面外为 null（此时不做共享元素）。 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalNavAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

object SharedKeys {
    fun icon(packageName: String) = "icon-$packageName"

    fun name(packageName: String) = "name-$packageName"
}

/** 整体平移缩放（图标等）；作用域缺失时原样返回。 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.appSharedElement(key: String): Modifier {
    val transition = LocalSharedTransitionScope.current
    val visibility = LocalNavAnimatedScope.current
    if (transition == null || visibility == null) return this
    return with(transition) {
        this@appSharedElement.sharedElement(rememberSharedContentState(key), visibility)
    }
}

/** 随边界裁切缩放（文字）；作用域缺失时原样返回。 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.appSharedBounds(key: String): Modifier {
    val transition = LocalSharedTransitionScope.current
    val visibility = LocalNavAnimatedScope.current
    if (transition == null || visibility == null) return this
    return with(transition) {
        this@appSharedBounds.sharedBounds(rememberSharedContentState(key), visibility)
    }
}

/** 用依赖容器创建 ViewModel，作用域为当前导航目的地。 */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    key: String? = null,
    crossinline create: (AppContainer) -> VM,
): VM {
    val container = LocalAppContainer.current
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container) } })
}
