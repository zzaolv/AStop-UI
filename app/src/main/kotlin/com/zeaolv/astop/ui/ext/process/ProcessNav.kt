package com.zeaolv.astop.ui.ext.process

import android.net.Uri
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.nav.page

/** 扩展 `process` 的路由常量（统一以 `ext/process` 开头）。 */
object ProcessRoutes {
    const val HOME = "ext/process"
    const val APP = "ext/process/app/{userId}/{pkg}"
    const val DETAIL = "ext/process/detail/{pid}"

    fun app(key: AppKey) = "ext/process/app/${key.userId}/${Uri.encode(key.packageName)}"

    fun detail(pid: Int) = "ext/process/detail/$pid"
}

/** 注册 `process` 的页面；须先于通用的 `Routes.EXT_HOME` 注册（字面量路由优先于 `ext/{id}` 通配）。 */
fun NavGraphBuilder.processExtGraph(nav: NavHostController) {
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }

    page(ProcessRoutes.HOME) {
        val vm = appViewModel { ProcessHomeViewModel(it.client, it.bus, it.cache, it.appInfo) }
        ProcessHomeRoute(vm, back, go)
    }
    page(
        ProcessRoutes.APP,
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
        val vm =
            appViewModel("process-app-${key.userId}-${key.packageName}") {
                ProcessAppViewModel(it.client, it.bus, key, it.cache)
            }
        ProcessAppRoute(vm, back, go)
    }
    page(ProcessRoutes.DETAIL, listOf(navArgument("pid") { type = NavType.IntType })) { entry ->
        val pid = entry.arguments?.getInt("pid") ?: 0
        val vm =
            appViewModel("process-detail-$pid") {
                ProcessDetailViewModel(it.client, it.bus, pid, it.cache)
            }
        ProcessDetailRoute(vm, back, go)
    }
}
