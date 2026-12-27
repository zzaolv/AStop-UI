package com.zeaolv.astop.ui.ext.memory

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.nav.page

/** 扩展 `memory` 的路由常量，统一以 `ext/memory` 开头。 */
object MemoryRoutes {
    const val HOME = "ext/memory"
    const val SETTINGS = "ext/memory/settings"
    const val HISTORY = "ext/memory/history"
    const val APP_HISTORY = "ext/memory/app-history/{userId}/{pkg}"
    const val ZRAM = "ext/memory/zram"
    const val ZRAM_SETTINGS = "ext/memory/zram-settings"

    fun appHistory(key: AppKey): String = "ext/memory/app-history/${key.userId}/${key.packageName}"
}

/** 注册 `memory` 的页面；须先于通用的 `Routes.EXT_HOME` 注册（字面量路由优先于 `ext/{id}` 通配）。 */
fun NavGraphBuilder.memoryExtGraph(nav: NavHostController) {
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }

    page(MemoryRoutes.HOME) {
        MemoryHomeRoute(appViewModel { MemoryHomeViewModel(it.client, it.bus, it.cache) }, back, go)
    }
    page(MemoryRoutes.SETTINGS) {
        MemorySettingsRoute(
            appViewModel("memory-settings") {
                MemorySettingsViewModel(it.client, it.bus, it.cache)
            },
            back,
        )
    }
    page(MemoryRoutes.HISTORY) {
        ButlerHistoryRoute(
            appViewModel("memory-history") {
                ButlerHistoryViewModel(it.client, it.bus, null, it.cache)
            },
            back,
        )
    }
    page(
        MemoryRoutes.APP_HISTORY,
        listOf(
            navArgument("userId") { type = NavType.IntType },
            navArgument("pkg") { type = NavType.StringType },
        ),
    ) { entry ->
        val key =
            AppKey(
                entry.arguments?.getInt("userId") ?: 0,
                entry.arguments?.getString("pkg").orEmpty(),
            )
        ButlerHistoryRoute(
            appViewModel("memory-history-${key.userId}-${key.packageName}") {
                ButlerHistoryViewModel(it.client, it.bus, key, it.cache)
            },
            back,
        )
    }
    page(MemoryRoutes.ZRAM) {
        ZramRoute(appViewModel { ZramViewModel(it.client, it.bus, it.cache) }, back, go)
    }
    page(MemoryRoutes.ZRAM_SETTINGS) {
        ZramSettingsRoute(
            appViewModel("memory-zram-settings") {
                MemorySettingsViewModel(it.client, it.bus, it.cache)
            },
            back,
        )
    }
}
