package com.zeaolv.astop.ui.ext.power

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.nav.page
import kotlinx.coroutines.delay

/** 扩展 `power` 的路由常量，统一以 `ext/power` 开头。 */
object PowerRoutes {
    const val HOME = "ext/power"
    const val SETTINGS = "ext/power/settings"
}

private const val HOME_REFRESH_MS = 5_000L

/** 注册 `power` 的页面；须先于通用的 `Routes.EXT_HOME` 注册（字面量路由优先于 `ext/{id}` 通配）。 */
fun NavGraphBuilder.powerExtGraph(nav: NavHostController) {
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }

    page(PowerRoutes.HOME) {
        val vm = appViewModel("power-home") { PowerHomeViewModel(it.client, it.bus, it.cache) }
        val state by vm.uiState.collectAsStateWithLifecycle()
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(owner, vm) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(HOME_REFRESH_MS)
                    vm.refresh()
                }
            }
        }
        PowerHomeScreen(
            state = state,
            onBack = back,
            onOpen = go,
            onSort = vm::setSort,
            onLoadHistory = vm::loadHistory,
            onSelectSession = vm::selectSession,
            onDelete = vm::deleteSelected,
            onDeleteSession = vm::deleteSession,
            onMessageDismiss = vm::messageShown,
        )
    }
    page(PowerRoutes.SETTINGS) {
        val vm = appViewModel("power-settings") { PowerSettingsViewModel(it.client, it.bus) }
        val state by vm.uiState.collectAsStateWithLifecycle()
        PowerSettingsScreen(
            state = state,
            onBack = back,
            onRetention = vm::setRetentionDays,
            onDailyRetention = vm::setDailyRetentionDays,
            onApplyCalibration = vm::setCalibration,
            onRelearn = vm::relearn,
            onMessageDismiss = vm::messageShown,
            onClampedDismiss = vm::dismissClamped,
        )
    }
}
