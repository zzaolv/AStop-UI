package com.zeaolv.astop.ui.core

import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.ui.apps.AppConfigListRoute
import com.zeaolv.astop.ui.apps.AppConfigListViewModel
import com.zeaolv.astop.ui.apps.AppDetailViewModel
import com.zeaolv.astop.ui.apps.AppRuntimeRoute
import com.zeaolv.astop.ui.apps.RunningRoute
import com.zeaolv.astop.ui.apps.RunningViewModel
import com.zeaolv.astop.ui.apps.rememberTicker
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.nav.Routes
import com.zeaolv.astop.ui.nav.page
import com.zeaolv.astop.ui.settings.FreezeSettingsRoute
import com.zeaolv.astop.ui.settings.FreezeSettingsViewModel
import com.zeaolv.astop.ui.settings.OomRulesRoute
import com.zeaolv.astop.ui.settings.OomRulesViewModel

/** 「核心」分支的页面：应用配置、正在运行、应用详情 / 运行时、冻结设置、内存优先级规则。 */
fun NavGraphBuilder.coreGraph(nav: NavHostController, c: AppContainer) {
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }

    page(Routes.CORE_APPS) { entry ->
        val owner = remember(entry) { nav.getBackStackEntry(Routes.MAIN) }
        val vm =
            viewModel<AppConfigListViewModel>(viewModelStoreOwner = owner) {
                AppConfigListViewModel(c.client, c.bus, c.appInfo, c.cache, c.appListDisk)
            }
        AppConfigListRoute(
            vm,
            onBack = back,
            onOpenRuntime = { nav.navigate(Routes.appRuntime(it)) { launchSingleTop = true } },
        )
    }
    page(Routes.CORE_RUNNING) {
        val vm = appViewModel { RunningViewModel(it.client, it.bus, it.viewPrefs, it.cache) }
        RunningRoute(
            vm,
            AStopTheme.appearance.statusTextStyle,
            c.clock,
            onBack = back,
            onOpenRuntime = { nav.navigate(Routes.appRuntime(it)) { launchSingleTop = true } },
        )
    }
    page(
        Routes.APP_RUNTIME,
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
            appViewModel("runtime-${key.userId}-${key.packageName}") {
                AppDetailViewModel(it.client, it.bus, key, it.appInfo, it.cache)
            }
        val ticker = rememberTicker(c.clock, active = true)
        AppRuntimeRoute(vm, AStopTheme.appearance.statusTextStyle, { ticker.value }, back, go)
    }
    page(Routes.FREEZE) {
        FreezeSettingsRoute(
            appViewModel { FreezeSettingsViewModel(it.client, it.bus) },
            back,
            onOpenOomRules = { go(Routes.OOM_RULES) },
        )
    }
    page(Routes.OOM_RULES) {
        OomRulesRoute(appViewModel { OomRulesViewModel(it.client, it.bus) }, back)
    }
}
