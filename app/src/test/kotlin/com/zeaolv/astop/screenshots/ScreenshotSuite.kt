package com.zeaolv.astop.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.takahirom.roborazzi.captureRoboImage
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.InMemoryAppearanceStore
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Appearance
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.StatusTextStyle
import com.zeaolv.astop.designsystem.theme.ThemeMode
import com.zeaolv.astop.sdk.AppFilter
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.FakeClock
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.SetupState
import com.zeaolv.astop.ui.account.AccountCenterScreen
import com.zeaolv.astop.ui.account.AccountCenterViewModel
import com.zeaolv.astop.ui.apps.AppConfigListScreen
import com.zeaolv.astop.ui.apps.AppConfigListUiState
import com.zeaolv.astop.ui.apps.AppDetailUiState
import com.zeaolv.astop.ui.apps.AppDetailViewModel
import com.zeaolv.astop.ui.apps.AppRuntimeScreen
import com.zeaolv.astop.ui.apps.ConfigApp
import com.zeaolv.astop.ui.common.AppPage
import com.zeaolv.astop.ui.common.BrandBackdrop
import com.zeaolv.astop.ui.common.LocalClock
import com.zeaolv.astop.ui.core.CoreHubViewModel
import com.zeaolv.astop.ui.core.CoreScreen
import com.zeaolv.astop.ui.diagnostics.DiagnosticsScreen
import com.zeaolv.astop.ui.diagnostics.DiagnosticsViewModel
import com.zeaolv.astop.ui.events.EventsRoute
import com.zeaolv.astop.ui.events.EventsViewModel
import com.zeaolv.astop.ui.extensions.ExtensionCenterScreen
import com.zeaolv.astop.ui.extensions.ExtensionsScreen
import com.zeaolv.astop.ui.extensions.ExtensionsUiState
import com.zeaolv.astop.ui.extensions.ExtensionsViewModel
import com.zeaolv.astop.ui.license.LicenseScreen
import com.zeaolv.astop.ui.license.LicenseUiState
import com.zeaolv.astop.ui.license.LicenseViewModel
import com.zeaolv.astop.ui.nav.AStopBrandSplash
import com.zeaolv.astop.ui.nav.SetupStatusBanner
import com.zeaolv.astop.ui.onboarding.EnvironmentPage
import com.zeaolv.astop.ui.onboarding.FinishPage
import com.zeaolv.astop.ui.onboarding.WelcomePage
import com.zeaolv.astop.ui.overview.OverviewScreen
import com.zeaolv.astop.ui.overview.OverviewUiState
import com.zeaolv.astop.ui.overview.SystemVersions
import com.zeaolv.astop.ui.settings.SettingsHomeScreen
import com.zeaolv.astop.ui.setup.SetupPages
import com.zeaolv.astop.ui.setup.SetupUiState
import com.zeaolv.astop.ui.setup.SetupViewModel
import com.zeaolv.astop.ui.setup.rememberSetupActionHandler
import com.zeaolv.astop.ui.usage.UsageRoute
import com.zeaolv.astop.ui.usage.UsageViewModel
import java.time.Clock
import java.time.ZoneOffset
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * 关键页面的 Roborazzi 截图测试：用 `FakeCoreClient` 与假时钟，数据可确定复现。
 *
 * 基准图由 `./gradlew :app:recordRoborazziDebug` 录制，`verifyRoborazziDebug` 校验。 为让 Robolectric
 * 的渲染稳定，卡片风格固定为 Material、主题固定为浅色（取样 / 着色器效果在 JVM 渲染器里不保证一致）。子类分别固定语言为 zh-CN 与 en。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class ScreenshotSuite(private val tag: String) {
    @get:Rule val compose = createComposeRule()

    private val now = FakeClock.DEFAULT_START

    private val savedZone: TimeZone = TimeZone.getDefault()

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        // 部分页面按系统时区格式化时间：固定为 UTC，本机录制与 CI 校验一致
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        TimeZone.setDefault(savedZone)
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            AStopTheme(
                Appearance(
                    themeMode = ThemeMode.Light,
                    cardStyle = CardStyle.Material,
                    statusTextStyle = StatusTextStyle.Standard,
                )
            ) {
                CompositionLocalProvider(LocalClock provides Clock.fixed(now, ZoneOffset.UTC)) {
                    AppPage { content() }
                }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/${tag}_$name.png")
    }

    private fun overviewState(client: FakeCoreClient): OverviewUiState = runBlocking {
        val ov = client.status.overview.first()
        OverviewUiState(
            loading = false,
            core = client.status.core.value,
            overview = ov,
            license = client.license.state.value,
            runningCounts =
                com.zeaolv.astop.sdk.RunningScopeCounts(
                    ov.foregroundCount,
                    ov.backgroundCount,
                    ov.frozenCount,
                ),
        )
    }

    private fun overview(name: String, scenario: FakeScenario) {
        val state = overviewState(FakeCoreClient(scenario))
        shoot(name) {
            OverviewScreen(
                state,
                metrics = { null },
                bottomInset = 80.dp,
                onAction = {},
                onOpenRunning = {},
                onOpenAccount = {},
                onMessageDismiss = {},
                versions = SystemVersions("16", 36, "6.6.30-android15-8"),
            )
        }
    }

    @Test fun overviewReady() = overview("overview_ready", FakeScenario.Ready)

    @Test fun overviewDegraded() = overview("overview_degraded", FakeScenario.Degraded)

    @Test fun overviewUnlicensed() = overview("overview_unlicensed", FakeScenario.Unlicensed)

    @Test
    fun appsManyApps() {
        val client = FakeCoreClient(FakeScenario.ManyApps(50))
        val items = runBlocking { client.apps.list(AppFilter(), null, 50).items }
        shoot("apps_many") {
            AppConfigListScreen(
                state =
                    AppConfigListUiState(
                        apps = items.map { ConfigApp(it, it.key.packageName) },
                        loading = false,
                    ),
                onBack = {},
                onSheetClosed = {},
                onOpenRuntime = {},
                onMessageDismiss = {},
            )
        }
    }

    @Test
    fun appRuntime() {
        val client = FakeCoreClient(FakeScenario.Ready)
        val key = AppKey(0, "com.taobao.taobao")
        val vm = AppDetailViewModel(client, AppEventBus(), key)
        val detail = runBlocking { client.apps.observe(key).first() }
        val timeline = runBlocking { client.apps.timeline(key, null, 20).items }
        shoot("app_runtime") {
            AppRuntimeScreen(
                state =
                    AppDetailUiState(
                        key,
                        detail = detail,
                        loading = false,
                        timeline = timeline,
                        timelineEnd = true,
                    ),
                statusStyle = StatusTextStyle.Standard,
                now = { now },
                vm = vm,
                onBack = {},
                onNavigate = {},
            )
        }
    }

    @Test
    fun settingsHome() {
        shoot("settings") { SettingsHomeScreen(80.dp, versionName = "26.12.24+a1b2c3d.7") {} }
    }

    private fun setup(name: String, state: SetupState) {
        val client: CoreClient = FakeCoreClient(FakeScenario.NoRoot)
        val vm = SetupViewModel(client, InMemoryAppearanceStore(), AppEventBus())
        // 引导流程的"环境就绪"页（第 5 页）
        shoot(name) {
            EnvironmentPage(
                SetupUiState(setup = state, page = SetupPages.of(state)),
                rememberSetupActionHandler(vm),
            )
        }
    }

    @Test fun setupNoRoot() = setup("setup_no_root", SetupState.NO_ROOT)

    @Test fun setupModuleMissing() = setup("setup_module_missing", SetupState.MODULE_MISSING)

    @Test fun setupScopeMissing() = setup("setup_scope_missing", SetupState.SCOPE_MISSING)

    @Test fun setupControllerOther() = setup("setup_controller_other", SetupState.CONTROLLER_OTHER)

    @Test
    fun setupProbePendingReboot() = setup("setup_probe_pending", SetupState.PROBE_PENDING_REBOOT)

    @Test
    fun coreHub() {
        val vm =
            CoreHubViewModel(
                FakeCoreClient(FakeScenario.Ready),
                AppEventBus(),
                Clock.fixed(now, ZoneOffset.UTC),
                ZoneOffset.UTC,
            )
        shoot("core_hub") {
            CoreScreen(vm.uiState.collectAsStateWithLifecycle().value, 80.dp, {}, {})
        }
    }

    @Test
    fun accountCenter() {
        val vm = AccountCenterViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        shoot("account_center") { AccountCenterScreen(vm, {}, {}, {}, {}) }
    }

    @Test
    fun license() {
        val client = FakeCoreClient(FakeScenario.Unlicensed)
        val vm = LicenseViewModel(client, AppEventBus())
        val state =
            LicenseUiState(
                license = client.license.state.value,
                purchase = runBlocking { client.license.purchaseInfo() },
            )
        shoot("license") { LicenseScreen(state, vm, {}) }
    }

    @Test
    fun events() {
        val vm = EventsViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        shoot("events") { EventsRoute(vm, {}, {}) }
    }

    @Test
    fun usage() {
        val vm =
            UsageViewModel(
                FakeCoreClient(FakeScenario.Ready),
                AppEventBus(),
                Clock.fixed(now, ZoneOffset.UTC),
            )
        shoot("usage") { UsageRoute(vm, {}, {}, { _, _ -> }) }
    }

    private fun extensionsState(client: FakeCoreClient) =
        ExtensionsUiState(
            installed = client.extensions.installed.value,
            catalog = runBlocking { client.extensions.catalog() },
            catalogLoading = false,
        )

    @Test
    fun extensions() {
        val client = FakeCoreClient(FakeScenario.Ready)
        val vm = ExtensionsViewModel(client, AppEventBus())
        val state = extensionsState(client)
        shoot("extensions") { ExtensionsScreen(state, vm, 80.dp, {}, {}) }
    }

    @Test
    fun extensionCenter() {
        val client = FakeCoreClient(FakeScenario.Ready)
        val vm = ExtensionsViewModel(client, AppEventBus())
        val state = extensionsState(client)
        shoot("extension_center") { ExtensionCenterScreen(state, vm, {}) }
    }

    @Test
    fun diagnostics() {
        val vm =
            DiagnosticsViewModel(
                FakeCoreClient(FakeScenario.Ready),
                AppEventBus(),
                Clock.fixed(now, ZoneOffset.UTC),
            )
        shoot("diagnostics") { DiagnosticsScreen(vm, {}, {}, {}, {}, {}) }
    }

    @Test
    fun onboardingWelcome() =
        shoot("onboarding_welcome") {
            BrandBackdrop()
            WelcomePage()
        }

    @Test fun brandSplash() = shoot("brand_splash") { AStopBrandSplash() }

    @Test
    fun onboardingFinish() =
        shoot("onboarding_finish") {
            FinishPage(setup = SetupState.READY, recordUsage = true, licensed = true)
        }

    @Test
    fun statusBanner() =
        shoot("status_banner") {
            Column(Modifier.padding(16.dp)) {
                SetupStatusBanner(SetupState.DAEMON_STOPPED, onClick = {})
            }
        }
}
