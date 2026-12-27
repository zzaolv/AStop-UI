package com.zeaolv.astop.ui.extensions

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.ui.nav.Routes
import com.zeaolv.astop.ui.nav.page

/** 扩展分支的页面：扩展中心与未知扩展的 `ext/{id}` 占位。 须在官方扩展的专用图之后调用（具体路由先于 `ext/{id}`）。 */
fun NavGraphBuilder.extensionsGraph(nav: NavHostController, c: AppContainer) {
    val back: () -> Unit = { nav.popBackStack() }
    page(Routes.EXT_CENTER) { entry ->
        val owner = remember(entry) { nav.getBackStackEntry(Routes.MAIN) }
        val vm =
            androidx.lifecycle.viewmodel.compose.viewModel<ExtensionsViewModel>(
                viewModelStoreOwner = owner
            ) {
                ExtensionsViewModel(c.client, c.bus)
            }
        LaunchedEffect(vm) { vm.refreshIfStale() }
        ExtensionCenterRoute(vm, back)
    }
    page(Routes.EXT_HOME, listOf(navArgument("id") { type = NavType.StringType })) { entry ->
        ExtensionHomeScreen(entry.arguments?.getString("id").orEmpty(), back)
    }
}
