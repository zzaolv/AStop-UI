package com.zeaolv.astop.screenshots

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Appearance
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.StatusTextStyle
import com.zeaolv.astop.designsystem.theme.ThemeMode
import com.zeaolv.astop.sdk.AppFilter
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.DeviceMetrics
import com.zeaolv.astop.sdk.DiagnosticsApi
import com.zeaolv.astop.sdk.FakeClock
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.HookStatusInfo
import com.zeaolv.astop.sdk.HookStatusState
import com.zeaolv.astop.sdk.ProbeChannel
import com.zeaolv.astop.sdk.ProbeProcessKind
import com.zeaolv.astop.sdk.ProbeStatus
import com.zeaolv.astop.sdk.RunningScopeCounts
import com.zeaolv.astop.sdk.StatusApi
import com.zeaolv.astop.sdk.UpdateInfo
import com.zeaolv.astop.ui.apps.AppConfigListScreen
import com.zeaolv.astop.ui.apps.AppConfigListUiState
import com.zeaolv.astop.ui.apps.ConfigApp
import com.zeaolv.astop.ui.common.AppPage
import com.zeaolv.astop.ui.common.LocalClock
import com.zeaolv.astop.ui.diagnostics.DiagnosticsDetailScreen
import com.zeaolv.astop.ui.diagnostics.DiagnosticsScreen
import com.zeaolv.astop.ui.diagnostics.DiagnosticsViewModel
import com.zeaolv.astop.ui.diagnostics.HealthMonitorViewModel
import com.zeaolv.astop.ui.diagnostics.NetAppRow
import com.zeaolv.astop.ui.diagnostics.NetAppsList
import com.zeaolv.astop.ui.diagnostics.NetAppsUiState
import com.zeaolv.astop.ui.diagnostics.SECTION_PROBES
import com.zeaolv.astop.ui.nav.UpdateDialog
import com.zeaolv.astop.ui.overview.OverviewScreen
import com.zeaolv.astop.ui.overview.OverviewUiState
import com.zeaolv.astop.ui.overview.SystemVersions
import com.zeaolv.astop.ui.settings.AboutContent
import com.zeaolv.astop.ui.settings.AboutVersions
import com.zeaolv.astop.ui.settings.SettingsHomeScreen
import java.time.Clock
import java.time.ZoneOffset
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 横屏与宽窗口的布局，以及概览圆环在不同占用下的颜色。只录简体中文。 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = LANDSCAPE)
class LayoutScreenshots {
    @get:Rule val compose = createComposeRule()

    private val now = FakeClock.DEFAULT_START
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val savedZone: TimeZone = TimeZone.getDefault()

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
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
                CompositionLocalProvider(LocalClock provides clock) { AppPage { content() } }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/layout_$name.png")
    }

    private fun metrics(cpu: Int, memory: Int) =
        DeviceMetrics(
            cpuPercent = cpu,
            memoryUsedPercent = memory,
            netRxBytesPerSec = 3_200_000,
            netTxBytesPerSec = 180_000,
            batteryPercent = 76,
            charging = false,
            memTotalKb = 12_000_000,
            memAvailableKb = 120_000L * (100 - memory),
            swapTotalKb = 8_000_000,
            swapFreeKb = 5_500_000,
        )

    private fun overview(
        name: String,
        metrics: DeviceMetrics,
        scenario: FakeScenario = FakeScenario.Ready,
    ) {
        val client = FakeCoreClient(scenario)
        val ov = runBlocking { client.status.overview.first() }
        val state =
            OverviewUiState(
                loading = false,
                core = client.status.core.value,
                overview = ov,
                license = client.license.state.value,
                runningCounts =
                    RunningScopeCounts(ov.foregroundCount, ov.backgroundCount, ov.frozenCount),
            )
        shoot(name) {
            OverviewScreen(
                state,
                metrics = { metrics },
                bottomInset = 80.dp,
                onAction = {},
                onOpenRunning = {},
                onOpenAccount = {},
                onMessageDismiss = {},
                versions = SystemVersions("16", 36, "6.6.30-android15-8"),
            )
        }
    }

    /** 对话框在独立窗口里，只截对话框。 */
    private fun updateDialog(name: String) {
        compose.setContent {
            AStopTheme(Appearance(themeMode = ThemeMode.Light, cardStyle = CardStyle.Material)) {
                UpdateDialog(
                    UpdateInfo(
                        "26.12.24+a1b2c3d.7",
                        "27.1.5+b2c3d4e.12",
                        true,
                        RELEASE_NOTES,
                        17_181_739,
                        false,
                    ),
                    onUpdate = {},
                    onIgnore = {},
                    onDismiss = {},
                    onOpenHistory = {},
                )
            }
        }
        compose.onNode(isDialog()).captureRoboImage("src/test/screenshots/layout_$name.png")
    }

    private fun apps(name: String) {
        val client = FakeCoreClient(FakeScenario.ManyApps(50))
        val items = runBlocking { client.apps.list(AppFilter(), null, 50).items }
        shoot(name) {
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
    @Config(qualifiers = PORTRAIT)
    fun metricsNormal() = overview("metrics_normal", metrics(cpu = 32, memory = 61))

    @Test
    @Config(qualifiers = PORTRAIT)
    fun metricsHigh() = overview("metrics_high", metrics(cpu = 84, memory = 93))

    @Test fun overviewLandscape() = overview("overview_landscape", metrics(32, 61))

    @Test @Config(qualifiers = WIDE) fun overviewWide() = overview("overview_wide", metrics(32, 61))

    @Test fun appsLandscape() = apps("apps_landscape")

    @Test @Config(qualifiers = WIDE) fun appsWide() = apps("apps_wide")

    @Test
    fun settingsLandscape() =
        shoot("settings_landscape") {
            SettingsHomeScreen(80.dp, versionName = "26.12.24+a1b2c3d.7") {}
        }

    @Test
    @Config(qualifiers = WIDE)
    fun settingsWide() =
        shoot("settings_wide") { SettingsHomeScreen(80.dp, versionName = "26.12.24+a1b2c3d.7") {} }

    @Test
    @Config(qualifiers = PORTRAIT)
    fun about() =
        shoot("about") {
            AboutContent(
                AboutVersions(
                    "26.12.24+a1b2c3d.7",
                    26122401,
                    "26.12.24+a1b2c3d.7",
                    "Android 16 (API 36)",
                ),
                onBack = {},
                onOpenUpdates = {},
                onOpenLicenses = {},
            )
        }

    @Test
    @Config(qualifiers = PORTRAIT)
    fun diagnosticsDegraded() {
        val vm = DiagnosticsViewModel(FakeCoreClient(FakeScenario.Degraded), AppEventBus(), clock)
        shoot("diagnostics_degraded") { DiagnosticsScreen(vm, {}, {}, {}, {}, {}) }
    }

    /** 三个探针已连接、系统界面未生效，规则有一条没定位到。 */
    @Test
    @Config(qualifiers = PORTRAIT)
    fun probes() {
        val fake = FakeCoreClient(FakeScenario.Ready)
        val probes =
            listOf(
                ProbeProcessKind.SYSTEM_SERVER to "system_server",
                ProbeProcessKind.GMS to "com.google.android.gms.persistent",
                ProbeProcessKind.VENDOR to "com.oplus.battery",
            )
        val health = runBlocking {
            fake.diagnostics.health()
        }
            .copy(
                probeChannels =
                    probes.map { (kind, process) ->
                        ProbeChannel(kind, process, 1, "", 4, listOf("coloros"), "", now, 1, 1, 0)
                    },
                hooks =
                    listOf(
                        HookStatusInfo("ams.kill", HookStatusState.OK, 1, "sig", ""),
                        HookStatusInfo("oplus.gms", HookStatusState.FAILED, 0, "", "未找到方法"),
                    ),
            )
        val core =
            fake.status.core.value.copy(probes = probes.map { ProbeStatus(it.second, true, null) })
        val client =
            object : CoreClient by fake {
                override val diagnostics =
                    object : DiagnosticsApi by fake.diagnostics {
                        override suspend fun health() = health
                    }
                override val status =
                    object : StatusApi by fake.status {
                        override val core = MutableStateFlow(core)
                    }
            }
        val vm = DiagnosticsViewModel(client, AppEventBus(), clock)
        val monitor = HealthMonitorViewModel(client, AppEventBus(), clock)
        shoot("probes") { DiagnosticsDetailScreen(SECTION_PROBES, vm, monitor, {}, {}, {}) }
    }

    @Test @Config(qualifiers = PORTRAIT) fun updateDialog() = updateDialog("update_dialog")

    @Test fun updateDialogLandscape() = updateDialog("update_dialog_landscape")

    @Test
    @Config(qualifiers = PORTRAIT)
    fun netApps() {
        val rows =
            List(40) { i ->
                val traffic = 90_000_000L / (i + 1)
                NetAppRow(
                    10_100 + i,
                    listOf(AppKey(0, "com.example.app$i")),
                    traffic,
                    traffic / 8,
                    0,
                    0,
                )
            }
        shoot("net_apps") {
            NetAppsList(NetAppsUiState(loading = false, rows = rows), PaddingValues())
        }
    }
}

private const val PORTRAIT = "zh-rCN-w411dp-h891dp-xxhdpi"
private const val LANDSCAPE = "zh-rCN-w891dp-h411dp-land-xxhdpi"
private const val WIDE = "zh-rCN-w1000dp-h800dp-land-xhdpi"
private val RELEASE_NOTES =
    """
    > 服务接口已更新，后续将停止兼容旧版本，建议尽快升级。

    ## 冻结与唤醒
    - 改进 FCM 推送：有应用开启**推送唤醒**时，ColorOS 不再限制谷歌服务的联网和唤醒
    - 应用被推送唤醒后一直没有打开时，只结束进程，不再强行停止
    - 前台应用偶尔被误结束的问题已修复

    ## 界面
    - 进程与服务中的 OOM 刻度同时显示原值（黑点）和修改后的值（紫点）
    - 授权页面的动画更流畅，滑动时卡片外观不再跳变
    - 更新日志和新版本提醒重新排版

    ## 其他
    1. 更新完成后重启手机
    2. 在首页确认探针已生效
    """
        .trimIndent()
