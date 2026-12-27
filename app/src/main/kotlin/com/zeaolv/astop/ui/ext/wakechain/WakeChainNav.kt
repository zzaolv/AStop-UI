package com.zeaolv.astop.ui.ext.wakechain

import android.net.Uri
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.nav.page
import java.time.Clock
import java.time.ZoneId

/** 扩展 `wakechain` 的路由常量（统一以 `ext/wakechain` 开头）。 */
object WakeChainRoutes {
    const val HOME = "ext/wakechain"
    const val MODES = "ext/wakechain/modes"
    const val RULES = "ext/wakechain/rules"
    const val SETTINGS = "ext/wakechain/settings"

    const val TODAY = "ext/wakechain/today"

    const val EVENTS = "ext/wakechain/events"

    internal const val EVENTS_PATTERN =
        "$EVENTS?query={query}&targetPkg={targetPkg}&targetUser={targetUser}"
    internal const val DIAGNOSE_PATTERN = "ext/wakechain/diagnose/{eventId}"
    internal const val APP_PATTERN = "ext/wakechain/app/{userId}/{pkg}"
    internal const val TODAY_APP_PATTERN = "$TODAY/{userId}/{pkg}"

    fun app(key: AppKey) = "ext/wakechain/app/${key.userId}/${Uri.encode(key.packageName)}"

    fun todayApp(key: AppKey) = "$TODAY/${key.userId}/${Uri.encode(key.packageName)}"

    /** 拦截日志，按关键字（调用方或目标）筛选；[query] 为空不筛选。 */
    fun events(query: String = ""): String =
        if (query.isEmpty()) EVENTS else "$EVENTS?query=${Uri.encode(query)}"

    /** 拦截日志，定向查看某个应用实例（区分分身用户）。 */
    fun events(key: AppKey): String =
        "$EVENTS?targetPkg=${Uri.encode(key.packageName)}&targetUser=${key.userId}"

    fun diagnose(eventId: String): String = "ext/wakechain/diagnose/${Uri.encode(eventId)}"
}

/** 注册 `wakechain` 的页面；须先于通用的 `Routes.EXT_HOME` 注册（字面量路由优先于 `ext/{id}` 通配）。 */
fun NavGraphBuilder.wakechainExtGraph(nav: NavHostController) {
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }

    page(WakeChainRoutes.HOME) { _ ->
        val vm = appViewModel {
            WakeChainHomeViewModel(it.client, it.bus, it.appInfo, it.localClock(), it.cache)
        }
        WakeChainHomeRoute(vm, back, go)
    }
    page(
        WakeChainRoutes.APP_PATTERN,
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
            appViewModel(key = "wakechain-app-${key.userId}-${key.packageName}") {
                WakeChainAppViewModel(
                    it.client,
                    it.bus,
                    key,
                    it.clock,
                    it.cache::invalidateWakeChain,
                )
            }
        WakeChainAppRoute(vm, key, back, go)
    }
    page(WakeChainRoutes.TODAY) { _ ->
        val vm = appViewModel {
            WakeTodayViewModel(it.client, it.bus, it.localClock(), it.appInfo)
        }
        WakeChainTodayRoute(vm, back) { go(WakeChainRoutes.todayApp(it)) }
    }
    page(
        WakeChainRoutes.TODAY_APP_PATTERN,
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
            appViewModel(key = "wakechain-today-${key.userId}-${key.packageName}") {
                WakeAppRecordsViewModel(
                    it.client,
                    it.bus,
                    key,
                    it.localClock(),
                    it.appInfo,
                    it.cache::invalidateWakeChain,
                )
            }
        WakeChainAppRecordsRoute(vm, key, back) { go(WakeChainRoutes.diagnose(it)) }
    }
    page(WakeChainRoutes.MODES) { _ ->
        val vm = appViewModel {
            WakeModesViewModel(it.client, it.bus, it.appInfo, it.cache::invalidateWakeChain)
        }
        WakeChainModesRoute(vm, back)
    }
    page(WakeChainRoutes.RULES) { _ ->
        val vm = appViewModel {
            WakeRulesViewModel(it.client, it.bus, it.clock, it.cache::invalidateWakeChain)
        }
        WakeChainRulesRoute(vm, back)
    }
    page(
        WakeChainRoutes.EVENTS_PATTERN,
        listOf(
            navArgument("query") {
                type = NavType.StringType
                defaultValue = ""
            },
            navArgument("targetPkg") {
                type = NavType.StringType
                defaultValue = ""
            },
            navArgument("targetUser") {
                type = NavType.IntType
                defaultValue = -1
            },
        ),
    ) { entry ->
        val query = entry.arguments?.getString("query").orEmpty()
        val targetPkg = entry.arguments?.getString("targetPkg").orEmpty()
        val targetUser = entry.arguments?.getInt("targetUser") ?: -1
        val targetKey =
            if (targetPkg.isNotEmpty() && targetUser >= 0) AppKey(targetUser, targetPkg) else null
        val vm =
            appViewModel(key = "wakechain-events-$query-$targetPkg-$targetUser") {
                WakeEventsViewModel(
                    it.client,
                    it.bus,
                    query,
                    targetKey,
                    it.clock,
                    it.cache::invalidateWakeChain,
                )
            }
        WakeChainEventsRoute(vm, back) { go(WakeChainRoutes.diagnose(it)) }
    }
    page(
        WakeChainRoutes.DIAGNOSE_PATTERN,
        listOf(navArgument("eventId") { type = NavType.StringType }),
    ) { entry ->
        val eventId = entry.arguments?.getString("eventId").orEmpty()
        val vm =
            appViewModel(key = "wakechain-diagnose-$eventId") {
                WakeDiagnoseViewModel(it.client, it.bus, eventId)
            }
        WakeChainDiagnoseRoute(vm, back)
    }
    page(WakeChainRoutes.SETTINGS) { _ ->
        val vm = appViewModel {
            WakeSettingsViewModel(it.client, it.bus, it.cache::invalidateWakeChain)
        }
        WakeChainSettingsRoute(vm, back)
    }
}

/** "今天"按设备时区算：容器时钟是 UTC，只借其时刻。 */
private fun AppContainer.localClock(): Clock = clock.withZone(ZoneId.systemDefault())
