package com.zeaolv.astop.ui.nav

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.data.AppEvent
import com.zeaolv.astop.designsystem.components.BottomBarItem
import com.zeaolv.astop.designsystem.components.GlassBottomBar
import com.zeaolv.astop.designsystem.components.GlassBottomBarDefaults
import com.zeaolv.astop.designsystem.glass.GlassChromeLayer
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.ui.account.accountGraph
import com.zeaolv.astop.ui.common.AppPage
import com.zeaolv.astop.ui.common.LocalNavAnimatedScope
import com.zeaolv.astop.ui.common.LocalSharedTransitionScope
import com.zeaolv.astop.ui.common.LocalTabActive
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.common.pageSideInsets
import com.zeaolv.astop.ui.core.CoreHubViewModel
import com.zeaolv.astop.ui.core.CoreRoute
import com.zeaolv.astop.ui.core.coreGraph
import com.zeaolv.astop.ui.core.eventsGraph
import com.zeaolv.astop.ui.diagnostics.diagnosticsGraph
import com.zeaolv.astop.ui.ext.memory.memoryExtGraph
import com.zeaolv.astop.ui.ext.power.powerExtGraph
import com.zeaolv.astop.ui.ext.process.processExtGraph
import com.zeaolv.astop.ui.ext.wakechain.wakechainExtGraph
import com.zeaolv.astop.ui.extensions.ExtensionsRoute
import com.zeaolv.astop.ui.extensions.ExtensionsViewModel
import com.zeaolv.astop.ui.extensions.extensionsGraph
import com.zeaolv.astop.ui.overview.OverviewRoute
import com.zeaolv.astop.ui.overview.OverviewViewModel
import com.zeaolv.astop.ui.settings.AboutScreen
import com.zeaolv.astop.ui.settings.AppearanceScreen
import com.zeaolv.astop.ui.settings.AppearanceViewModel
import com.zeaolv.astop.ui.settings.LanguageScreen
import com.zeaolv.astop.ui.settings.LanguageViewModel
import com.zeaolv.astop.ui.settings.LicensesScreen
import com.zeaolv.astop.ui.settings.SettingsHomeScreen
import com.zeaolv.astop.ui.settings.UpdatesScreen
import com.zeaolv.astop.ui.settings.UpdatesViewModel
import com.zeaolv.astop.ui.settings.UsageSettingsScreen
import com.zeaolv.astop.ui.settings.UsageSettingsViewModel
import com.zeaolv.astop.ui.setup.RepairSheet
import com.zeaolv.astop.ui.setup.SetupViewModel
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * 主导航：Tab 切换淡入淡出，层级前进 / 后退用水平共享轴，列表 → 应用详情用共享元素（图标与名称）； 预测性返回由 `NavHost` 与
 * `enableOnBackInvokedCallback` 提供。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MainNav(container: AppContainer, onRecreate: () -> Unit) {
    val nav = rememberNavController()
    val motion = AStopTheme.motion

    // 任何页面遇到 LicenseRequired 都跳转授权页，新版本提醒跳转更新页（已在该页则忽略）
    LaunchedEffect(nav, container.bus) {
        container.bus.events.collect { event ->
            val route =
                when (event) {
                    AppEvent.OpenLicense -> Routes.LICENSE
                    AppEvent.OpenUpdates -> Routes.UPDATES
                }
            if (nav.currentDestination?.route != route) {
                nav.navigate(route) { launchSingleTop = true }
            }
        }
    }

    val enter: () -> EnterTransition = {
        slideInHorizontally(motion.slow<IntOffset>()) { it / 8 } + fadeIn(motion.slow())
    }
    val exit: () -> ExitTransition = {
        slideOutHorizontally(motion.slow<IntOffset>()) { -it / 8 } + fadeOut(motion.slow())
    }
    val popEnter: () -> EnterTransition = {
        slideInHorizontally(motion.slow<IntOffset>()) { -it / 8 } + fadeIn(motion.slow())
    }
    val popExit: () -> ExitTransition = {
        slideOutHorizontally(motion.slow<IntOffset>()) { it / 8 } + fadeOut(motion.slow())
    }

    // 横幅悬浮在 NavHost 之上，所有页面的顶栏下方都能看到
    val setupVm = appViewModel { SetupViewModel(it.client, it.appearance, it.bus) }
    val setupState by setupVm.uiState.collectAsStateWithLifecycle()
    var showRepair by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        SharedTransitionLayout {
            CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                NavHost(
                    navController = nav,
                    startDestination = Routes.MAIN,
                    enterTransition = { enter() },
                    exitTransition = { exit() },
                    popEnterTransition = { popEnter() },
                    popExitTransition = { popExit() },
                ) {
                    navGraph(nav, container, onRecreate)
                }
            }
        }
        SetupStatusBanner(
            state = setupState.setup,
            onClick = { showRepair = true },
            modifier =
                Modifier.align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(pageSideInsets())
                    .padding(top = Sizes.TopBarHeight + BANNER_TOP_GAP),
        )
    }
    if (showRepair) {
        RepairSheet(setupVm, onDismiss = { showRepair = false })
    }
}

/** 横幅与页面顶栏之间的间隙。 */
private val BANNER_TOP_GAP = 4.dp

/** 给目的地提供 `AnimatedVisibilityScope`，共享元素用它做转场。 */
internal fun NavGraphBuilder.page(
    route: String,
    arguments: List<androidx.navigation.NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable(route, arguments = arguments) { entry ->
        CompositionLocalProvider(LocalNavAnimatedScope provides this) { content(entry) }
    }
}

private fun NavGraphBuilder.navGraph(
    nav: NavHostController,
    c: AppContainer,
    onRecreate: () -> Unit,
) {
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }

    page(Routes.MAIN) { MainTabs(nav) }

    coreGraph(nav, c)
    eventsGraph(nav)
    accountGraph(nav, c)
    // 官方扩展的页面：先注册具体路由，通用的 ext/{id} 占位放在 extensionsGraph 里最后注册
    processExtGraph(nav)
    wakechainExtGraph(nav)
    powerExtGraph(nav)
    memoryExtGraph(nav)
    extensionsGraph(nav, c)
    diagnosticsGraph(nav, c)

    page(Routes.APPEARANCE) {
        val context = LocalContext.current
        AppearanceScreen(
            appViewModel { AppearanceViewModel(it.appearance) },
            appViewModel { LanguageViewModel(it.language) },
            back,
            onRecreate = { (context as? Activity)?.recreate() ?: onRecreate() },
        )
    }
    page(Routes.LANGUAGE) {
        val context = LocalContext.current
        LanguageScreen(
            appViewModel { LanguageViewModel(it.language) },
            back,
            onRecreate = { (context as? Activity)?.recreate() ?: onRecreate() },
        )
    }
    page(Routes.UPDATES) {
        UpdatesScreen(
            appViewModel { UpdatesViewModel(it.client, it.bus, checks = it.updateChecks) },
            back,
            onOpenExtensions = { nav.popBackStack(Routes.MAIN, false) },
        )
    }
    page(Routes.USAGE) {
        UsageSettingsScreen(
            appViewModel { UsageSettingsViewModel(it.client, it.bus, it.clock, it.cache) },
            back,
        )
    }
    page(Routes.ABOUT) {
        AboutScreen(
            back,
            onOpenUpdates = { go(Routes.UPDATES) },
            onOpenLicenses = { go(Routes.LICENSES) },
        )
    }
    page(Routes.LICENSES) { LicensesScreen(back) }
}

/** 4 个 Tab 的容器：`HorizontalPager` 可左右滑动切换，页面按距离轻微缩放； 共用一个页面级取样层与悬浮底栏（取样滚到它下面的内容）。 */
@Composable
private fun MainTabs(nav: NavHostController) {
    val tabCount = MainTab.entries.size
    var tab by rememberSaveable { mutableIntStateOf(MainTab.OVERVIEW.ordinal) }
    val pagerState = rememberPagerState(initialPage = tab, pageCount = { tabCount })
    val scope = rememberCoroutineScope()
    val reduced = AStopTheme.motion.reduced

    // Pager -> tab：滑动或动画结束后保存当前页（旋转 / 进程重建后用它恢复）。
    LaunchedEffect(pagerState) { snapshotFlow { pagerState.currentPage }.collect { tab = it } }
    BackHandler(enabled = pagerState.currentPage != MainTab.OVERVIEW.ordinal) {
        scope.launch { pagerState.animateScrollToPage(MainTab.OVERVIEW.ordinal) }
    }

    val items =
        listOf(
            BottomBarItem(AStopIcons.overview, stringResource(R.string.tab_overview)),
            BottomBarItem(AStopIcons.cpu, stringResource(R.string.tab_core)),
            BottomBarItem(AStopIcons.extensions, stringResource(R.string.tab_extensions)),
            BottomBarItem(AStopIcons.settings, stringResource(R.string.tab_settings)),
        )
    val bottomInset = GlassBottomBarDefaults.ContentInset
    val goTo: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    val go: (String) -> () -> Unit = { route -> { goTo(route) } }
    // 核心页最近事件里点应用：进入该应用的事件页
    val openApp: (AppKey) -> Unit = { goTo(Routes.appEvents(it)) }
    AppPage {
        GlassChromeLayer(
            modifier = Modifier.fillMaxSize(),
            content = {
                Box(Modifier.fillMaxSize()) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        key = { it },
                    ) { page ->
                        Box(
                            Modifier.fillMaxSize().graphicsLayer {
                                if (reduced) return@graphicsLayer
                                val pageOffset =
                                    (pagerState.currentPage - page) +
                                        pagerState.currentPageOffsetFraction
                                val absOffset = abs(pageOffset).coerceIn(0f, 1f)
                                val scale = lerp(1f, PAGE_MIN_SCALE, absOffset)
                                scaleX = scale
                                scaleY = scale
                            }
                        ) {
                            CompositionLocalProvider(
                                LocalTabActive provides (pagerState.settledPage == page)
                            ) {
                                when (MainTab.entries[page]) {
                                    MainTab.OVERVIEW -> {
                                        val vm = appViewModel {
                                            OverviewViewModel(it.client, it.bus, it.viewPrefs)
                                        }
                                        OverviewRoute(
                                            vm,
                                            bottomInset,
                                            onOpenRunning = go(Routes.CORE_RUNNING),
                                            onOpenUpdates = go(Routes.UPDATES),
                                            onOpenExtensions = go(Routes.EXT_CENTER),
                                            onOpenLicense = go(Routes.LICENSE),
                                            onOpenDiagnostics = go(Routes.DIAGNOSTICS),
                                            onOpenAccount = go(Routes.ACCOUNT_CENTER),
                                            onOpenHealth = { goTo(Routes.diagDetail(it)) },
                                        )
                                    }
                                    MainTab.CORE -> {
                                        val vm = appViewModel {
                                            CoreHubViewModel(it.client, it.bus, it.clock)
                                        }
                                        CoreRoute(
                                            vm,
                                            bottomInset,
                                            onNavigate = goTo,
                                            onOpenApp = openApp,
                                        )
                                    }
                                    MainTab.EXTENSIONS -> {
                                        val vm = appViewModel {
                                            ExtensionsViewModel(it.client, it.bus)
                                        }
                                        ExtensionsRoute(
                                            vm,
                                            bottomInset,
                                            onOpenHome = { id ->
                                                nav.navigate(Routes.extHome(id)) {
                                                    launchSingleTop = true
                                                }
                                            },
                                            onOpenCenter = go(Routes.EXT_CENTER),
                                        )
                                    }
                                    MainTab.SETTINGS -> {
                                        SettingsHomeScreen(bottomInset, onNavigate = goTo)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            chrome = {
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                        )
                        .navigationBarsPadding()
                        .padding(bottom = GlassBottomBarDefaults.BottomGap)
                ) {
                    GlassBottomBar(
                        items = items,
                        selectedIndex = pagerState.targetPage,
                        onSelect = { index ->
                            scope.launch { pagerState.animateScrollToPage(index) }
                        },
                        position = {
                            pagerState.currentPage + pagerState.currentPageOffsetFraction
                        },
                    )
                }
            },
        )
    }
}

private const val PAGE_MIN_SCALE = 0.96f
