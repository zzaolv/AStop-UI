package com.zeaolv.astop.ui.diagnostics

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.nav.Routes
import com.zeaolv.astop.ui.nav.page

/** 诊断分支自己的路由（总路由表在 ui/nav）。 */
object DiagRoutes {
    const val DATABASE = "settings/diagnostics/database"
    const val NET_APPS = "settings/diagnostics/net_apps"
}

fun NavGraphBuilder.diagnosticsGraph(nav: NavHostController, c: AppContainer) {
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    page(Routes.DIAGNOSTICS) {
        DiagnosticsScreen(
            appViewModel { DiagnosticsViewModel(it.client, it.bus, it.clock) },
            back,
            onOpenDetail = { go(Routes.diagDetail(it)) },
            onOpenLogs = { go(Routes.LOGS) },
            onOpenExtensions = { go(Routes.EXT_CENTER) },
            onOpenAccount = { go(Routes.ACCOUNT_CENTER) },
            onOpenDatabase = { go(DiagRoutes.DATABASE) },
        )
    }
    page(DiagRoutes.DATABASE) {
        DatabaseScreen(appViewModel { DatabaseViewModel(it.client, it.bus) }, back)
    }
    page(DiagRoutes.NET_APPS) {
        NetAppsScreen(appViewModel { NetAppsViewModel(it.client, it.bus) }, back)
    }
    page(Routes.LOGS) {
        LogSubjectsScreen(
            appViewModel { LogSubjectsViewModel(it.client, it.bus) },
            back,
            onOpenSubject = {
                go(Routes.logSubject(it.key?.packageName, it.key?.userId ?: 0, it.category))
            },
        )
    }
    page(
        Routes.LOG_SUBJECT,
        listOf(
            navArgument("pkg") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("user") {
                type = NavType.IntType
                defaultValue = 0
            },
            navArgument("cat") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
        ),
    ) { entry ->
        val pkg = entry.arguments?.getString("pkg")
        val user = entry.arguments?.getInt("user") ?: 0
        val cat = entry.arguments?.getString("cat")
        val key = pkg?.let { AppKey(user, it) }
        LogDetailScreen(
            vm =
                appViewModel("log-subject-${pkg ?: ""}-$user-${cat ?: ""}") {
                    LogDetailViewModel(it.client, it.bus, key, cat)
                },
            key = key,
            category = cat,
            onBack = back,
        )
    }
    page(Routes.DIAG_DETAIL, listOf(navArgument("section") { type = NavType.StringType })) { entry
        ->
        val section = entry.arguments?.getString("section").orEmpty()
        DiagnosticsDetailScreen(
            section = section,
            vm = appViewModel { DiagnosticsViewModel(it.client, it.bus, it.clock) },
            monitor =
                appViewModel("health-monitor-$section") {
                    HealthMonitorViewModel(it.client, it.bus, it.clock)
                },
            onBack = back,
            onOpenLogs = { go(Routes.LOGS) },
            onOpenNetApps = { go(DiagRoutes.NET_APPS) },
        )
    }
}
