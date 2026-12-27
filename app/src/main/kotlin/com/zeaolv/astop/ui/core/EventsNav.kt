package com.zeaolv.astop.ui.core

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.events.AppEventsRoute
import com.zeaolv.astop.ui.events.EventsRoute
import com.zeaolv.astop.ui.events.EventsViewModel
import com.zeaolv.astop.ui.nav.Routes
import com.zeaolv.astop.ui.nav.page
import com.zeaolv.astop.ui.usage.AppUsageRoute
import com.zeaolv.astop.ui.usage.AppUsageViewModel
import com.zeaolv.astop.ui.usage.UsageRange
import com.zeaolv.astop.ui.usage.UsageRoute
import com.zeaolv.astop.ui.usage.UsageViewModel
import java.time.Clock

/** 「核心」下的最近事件页、使用摘要页，以及各自的单应用页：从最近事件点应用进入该应用的事件页，从使用排行点应用进入该应用的使用页； 单应用页再进入运行详情。 */
fun NavGraphBuilder.eventsGraph(nav: NavHostController) {
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    val appArgs =
        listOf(
            navArgument("userId") { type = NavType.IntType },
            navArgument("pkg") { type = NavType.StringType },
        )
    page(Routes.CORE_EVENTS) {
        EventsRoute(
            appViewModel { EventsViewModel(it.client, it.bus, cache = it.cache) },
            onBack = back,
            onOpenApp = { go(Routes.appEvents(it)) },
        )
    }
    page(Routes.CORE_USAGE) {
        UsageRoute(
            appViewModel {
                UsageViewModel(
                    it.client,
                    it.bus,
                    Clock.systemDefaultZone(),
                    it.appInfo,
                    it.viewPrefs,
                    it.cache,
                )
            },
            onBack = back,
            onOpenSettings = { go(Routes.USAGE) },
            onOpenApp = { key, range -> go(Routes.appUsage(key, range.name)) },
        )
    }
    page(Routes.APP_EVENTS, appArgs) { entry ->
        val key =
            AppKey(
                entry.arguments?.getInt("userId") ?: 0,
                entry.arguments?.getString("pkg").orEmpty(),
            )
        AppEventsRoute(
            appViewModel("app-events-${key.userId}-${key.packageName}") {
                EventsViewModel(it.client, it.bus, key, it.cache)
            },
            key = key,
            onBack = back,
            onOpenRuntime = { go(Routes.appRuntime(key)) },
        )
    }
    page(
        Routes.APP_USAGE,
        appArgs +
            navArgument("range") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
    ) { entry ->
        val key =
            AppKey(
                entry.arguments?.getInt("userId") ?: 0,
                entry.arguments?.getString("pkg").orEmpty(),
            )
        val range = entry.arguments?.getString("range")
        AppUsageRoute(
            appViewModel("app-usage-${key.userId}-${key.packageName}") {
                AppUsageViewModel(
                    it.client,
                    it.bus,
                    key,
                    UsageRange.entries.firstOrNull { r -> r.name == range } ?: UsageRange.TODAY,
                )
            },
            onBack = back,
            onOpenRuntime = { go(Routes.appRuntime(key)) },
            onOpenSettings = { go(Routes.USAGE) },
        )
    }
}
