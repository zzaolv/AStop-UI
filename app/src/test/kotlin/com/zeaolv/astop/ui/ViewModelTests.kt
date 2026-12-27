package com.zeaolv.astop.ui

import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEvent
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.InMemoryAppearanceStore
import com.zeaolv.astop.data.UiPrefs
import com.zeaolv.astop.designsystem.components.AppStatusKind
import com.zeaolv.astop.designsystem.theme.StatusTextStyle
import com.zeaolv.astop.sdk.AppConfig
import com.zeaolv.astop.sdk.AppConfigPatch
import com.zeaolv.astop.sdk.AppCounters
import com.zeaolv.astop.sdk.AppDetail
import com.zeaolv.astop.sdk.AppFilter
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppState
import com.zeaolv.astop.sdk.AppSummary
import com.zeaolv.astop.sdk.ApplyResult
import com.zeaolv.astop.sdk.AppsApi
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.FreezeMode
import com.zeaolv.astop.sdk.HoldReason
import com.zeaolv.astop.sdk.OomCurve
import com.zeaolv.astop.sdk.OomRule
import com.zeaolv.astop.sdk.OomSetting
import com.zeaolv.astop.sdk.Page
import com.zeaolv.astop.sdk.StatusApi
import com.zeaolv.astop.sdk.UpdateInfo
import com.zeaolv.astop.sdk.UpdatesApi
import com.zeaolv.astop.ui.apps.AppConfigListViewModel
import com.zeaolv.astop.ui.apps.AppDetailViewModel
import com.zeaolv.astop.ui.apps.AppScope
import com.zeaolv.astop.ui.apps.AppStatusLogic
import com.zeaolv.astop.ui.apps.ConfigFilter
import com.zeaolv.astop.ui.apps.RunningViewModel
import com.zeaolv.astop.ui.apps.matches
import com.zeaolv.astop.ui.common.toUiMessage
import com.zeaolv.astop.ui.nav.MainViewModel
import com.zeaolv.astop.ui.overview.OverviewAction
import com.zeaolv.astop.ui.overview.OverviewViewModel
import com.zeaolv.astop.ui.settings.OomRuleError
import com.zeaolv.astop.ui.settings.OomRuleValidation
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private val TAOBAO = AppKey(0, "com.taobao.taobao")
private val PHONE = AppKey(0, "com.android.phone") // 关键应用

/** 应用详情：夹取提示、冲突处理、关键应用拒绝、授权跳转。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppDetailViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun killOnTaskRemovedPersistsAndCanBeDisabled() {
        val fake = FakeCoreClient(FakeScenario.Ready)
        val vm = AppDetailViewModel(fake, AppEventBus(), TAOBAO)
        assertEquals(true, vm.uiState.value.detail?.config?.killOnTaskRemoved)
        vm.setKillOnTaskRemoved(false)
        val reopened = AppDetailViewModel(fake, AppEventBus(), TAOBAO)
        assertEquals(false, reopened.uiState.value.detail?.config?.killOnTaskRemoved)
        reopened.setKillOnTaskRemoved(true)
        assertEquals(true, reopened.uiState.value.detail?.config?.killOnTaskRemoved)
    }

    @Test
    fun clampedOomIsReportedNotSilentlyApplied() {
        val vm = AppDetailViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus(), TAOBAO)
        vm.setOom(OomSetting.Custom(1500))
        val clamped = vm.uiState.value.clamped
        assertEquals(1, clamped.size)
        assertEquals("oom.custom_score", clamped[0].field)
        assertEquals("1500", clamped[0].requested)
        assertEquals("1000", clamped[0].applied)
        vm.dismissClamped()
        assertTrue(vm.uiState.value.clamped.isEmpty())
    }

    @Test
    fun conflictRefreshesAndAsksUserToRedo() {
        val fake = FakeCoreClient(FakeScenario.Ready)
        val vm = AppDetailViewModel(fake, AppEventBus(), TAOBAO)
        fake.simulateExternalChange()
        vm.setPushWake(false)
        assertEquals(R.string.err_conflict_redo, vm.uiState.value.message?.res)
        // 刷新之后再次操作可以成功
        vm.messageShown()
        vm.setPushWake(false)
        assertNull(vm.uiState.value.message)
        assertEquals(false, vm.uiState.value.detail?.config?.pushWake)
    }

    @Test
    fun criticalAppIsReadOnlyWithExplanation() {
        val vm = AppDetailViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus(), PHONE)
        assertEquals(false, vm.uiState.value.editable)
        vm.setMode(FreezeMode.FREEZE)
        assertEquals(R.string.detail_read_only_critical, vm.uiState.value.message?.res)
        assertEquals(FreezeMode.EXEMPT, vm.uiState.value.detail?.config?.mode)
    }

    @Test
    fun criticalAppRejectionFromCoreMapsToMessage() = runTest {
        val fake = FakeCoreClient(FakeScenario.Ready)
        fake.apps.observe(PHONE).first()
        val e = runCatching {
            fake.apps.setConfig(PHONE, AppConfigPatch(mode = FreezeMode.FREEZE))
        }
            .exceptionOrNull()
        assertTrue(e is CoreException.FailedPrecondition)
        assertEquals(R.string.err_critical_app, e!!.toUiMessage(null).res)
    }

    @Test
    fun licenseRequiredEmitsNavigationEvent() = runTest {
        val bus = AppEventBus()
        var event: AppEvent? = null
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            bus.events.collect { event = it }
        }
        val vm = AppDetailViewModel(FakeCoreClient(FakeScenario.Unlicensed), bus, TAOBAO)
        vm.setPushWake(false)
        assertEquals(AppEvent.OpenLicense, event)
    }

    @Test
    fun syntheticAppRestartsLiveObserveAfterFirstSave() = runTest {
        val newKey = AppKey(0, "com.example.synthetic.new")
        val base = FakeCoreClient(FakeScenario.Ready)
        var persisted: AppDetail? = null
        var observeCalls = 0
        val liveStream = MutableSharedFlow<AppDetail>(extraBufferCapacity = 8)

        fun detailOf(state: AppState, mode: FreezeMode): AppDetail =
            AppDetail(
                summary =
                    AppSummary(
                        key = newKey,
                        uid = 10_888,
                        state = state,
                        freezeAt = null,
                        hold = null,
                        partial = false,
                        frozenSince = null,
                        mode = mode,
                        system = false,
                        critical = false,
                    ),
                config = AppConfig(mode = mode),
                processes = emptyList(),
                counters = AppCounters(),
            )

        val wrappedApps =
            object : AppsApi by base.apps {
                override suspend fun get(key: AppKey): AppDetail =
                    persisted ?: throw CoreException.NotFound("unknown")

                override fun observe(key: AppKey): Flow<AppDetail> = flow {
                    observeCalls++
                    val initial = persisted ?: throw CoreException.NotFound("unknown")
                    emit(initial)
                    liveStream.collect { emit(it) }
                }

                override suspend fun setConfig(
                    key: AppKey,
                    patch: AppConfigPatch,
                ): ApplyResult {
                    val mode = patch.mode ?: FreezeMode.FREEZE
                    persisted = detailOf(AppState.NOT_RUNNING, mode)
                    return ApplyResult(revision = 2L)
                }
            }
        val client =
            object : CoreClient by base {
                override val apps: AppsApi = wrappedApps
            }

        val vm = AppDetailViewModel(client, AppEventBus(), newKey)
        // 首次查询 NotFound 后进入合成态且原订阅已结束
        assertTrue(vm.uiState.value.synthetic)
        assertEquals(1, observeCalls)

        // 首次保存成功后，应清除合成态并重新启动 apps.observe() 实时订阅
        vm.setMode(FreezeMode.EXEMPT)
        assertFalse(vm.uiState.value.synthetic)
        assertEquals(FreezeMode.EXEMPT, vm.uiState.value.detail?.config?.mode)
        assertEquals(2, observeCalls)

        // 验证恢复后的实时监听能持续反映应用启动、冻结与退出
        liveStream.tryEmit(detailOf(AppState.FOREGROUND, FreezeMode.EXEMPT))
        assertEquals(AppState.FOREGROUND, vm.uiState.value.detail?.summary?.state)

        liveStream.tryEmit(detailOf(AppState.FROZEN, FreezeMode.EXEMPT))
        assertEquals(AppState.FROZEN, vm.uiState.value.detail?.summary?.state)

        liveStream.tryEmit(detailOf(AppState.NOT_RUNNING, FreezeMode.EXEMPT))
        assertEquals(AppState.NOT_RUNNING, vm.uiState.value.detail?.summary?.state)
    }
}

/** 错误类型到提示的映射（不解析 message）。 */
class ErrorMappingTest {
    @Test
    fun mapsByType() {
        assertEquals(
            R.string.err_daemon_unreachable,
            CoreException.DaemonUnreachable("x").toUiMessage(null).res,
        )
        assertEquals(R.string.err_conflict, CoreException.Conflict(3).toUiMessage(null).res)
        assertEquals(
            R.string.err_precondition,
            CoreException.FailedPrecondition("other").toUiMessage(null).res,
        )
        assertEquals(R.string.err_internal, IllegalStateException("boom").toUiMessage(null).res)
    }
}

/** 根状态：首次引导标记决定是否显示主导航，就绪时自动完成引导。 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private fun fresh() = InMemoryAppearanceStore(UiPrefs(loaded = true, probeDone = true))

    @Test
    fun showMainFollowsOnboardingFlagNotSetupState() = runTest {
        val vm = MainViewModel(FakeCoreClient(FakeScenario.NoRoot), InMemoryAppearanceStore())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        // 已完成引导：即使 setup 不是就绪也留在主导航
        assertTrue(vm.uiState.value.showMain)
    }

    @Test
    fun readyDoesNotCompleteOnboardingAutomatically() = runTest {
        // 引导只由引导页的最后一页完成，就绪状态本身不会自动跳过引导
        val store = fresh()
        val vm = MainViewModel(FakeCoreClient(FakeScenario.Ready), store)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertEquals(false, store.prefs.value.onboardingDone)
        assertEquals(false, vm.uiState.value.showMain)
    }

    @Test
    fun notReadyKeepsOnboarding() = runTest {
        val store = fresh()
        val vm = MainViewModel(FakeCoreClient(FakeScenario.NoRoot), store)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertEquals(false, store.prefs.value.onboardingDone)
        assertEquals(false, vm.uiState.value.showMain)
    }

    @Test
    fun pendingRebootDoesNotAutoComplete() = runTest {
        val store = fresh()
        val vm = MainViewModel(FakeCoreClient(FakeScenario.NeedsReboot), store)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertEquals(false, store.prefs.value.onboardingDone)
    }

    @Test
    fun updatePromptCanBeClosedOnceOrIgnoredPerVersion() = runTest {
        val base = FakeCoreClient(FakeScenario.Ready)
        val found = base.updates.check()
        var latest: UpdateInfo? = null
        val client =
            object : CoreClient by base {
                override val updates =
                    object : UpdatesApi by base.updates {
                        override suspend fun check() = latest ?: throw CoreException.Timeout("离线")
                    }
            }
        val store =
            InMemoryAppearanceStore(
                UiPrefs(
                    loaded = true,
                    probeDone = true,
                    onboardingDone = true,
                    usagePromptShown = true,
                )
            )
        var now = Instant.EPOCH
        val clock =
            object : Clock() {
                override fun instant() = now

                override fun getZone() = ZoneOffset.UTC

                override fun withZone(zone: ZoneId) = this
            }
        val vm = MainViewModel(client, store, clock)
        fun shown(): String? {
            vm.checkUpdate()
            return vm.uiState.value.update?.latestVersion
        }

        // 检查失败不提示，一分钟内回前台不重复请求
        assertNull(shown())
        latest = found.copy(latestVersion = "9.0.0")
        assertNull(shown())
        now += Duration.ofMinutes(1)
        assertEquals("9.0.0", shown())
        // 点弹窗外：这次不再出现，隔一段时间后再提醒
        vm.dismissUpdate()
        assertNull(shown())
        now += Duration.ofHours(12)
        assertEquals("9.0.0", shown())
        // 不再提醒：只对这个版本有效
        vm.ignoreUpdate()
        now += Duration.ofHours(12)
        assertNull(shown())
        latest = found.copy(latestVersion = "9.0.1")
        now += Duration.ofHours(12)
        assertEquals("9.0.1", shown())
        // 已是最新版本
        latest = found.copy(available = false)
        now += Duration.ofHours(12)
        assertNull(shown())
    }
}

/** 概览：主操作与健康提示。 */
@OptIn(ExperimentalCoroutinesApi::class)
class OverviewViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private fun kotlinx.coroutines.test.TestScope.stateOf(
        s: FakeScenario
    ): com.zeaolv.astop.ui.overview.OverviewUiState {
        val vm = OverviewViewModel(FakeCoreClient(s), AppEventBus())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        return vm.uiState.value
    }

    @Test
    fun readyShowsOpenApps() = runTest {
        val s = stateOf(FakeScenario.Ready)
        assertEquals(OverviewAction.OPEN_APPS, s.primaryAction)
        assertEquals(false, s.hasHealthIssues)
    }

    @Test
    fun degradedListsMissingCapabilities() = runTest {
        val s = stateOf(FakeScenario.Degraded)
        assertTrue(s.hasHealthIssues)
        assertTrue(s.core!!.missingCapabilities.isNotEmpty())
    }

    @Test
    fun unlicensedPointsToLicensePage() = runTest {
        assertEquals(
            OverviewAction.ACTIVATE_LICENSE,
            stateOf(FakeScenario.Unlicensed).primaryAction,
        )
    }
}

/** 应用配置页：全部应用、搜索与模式筛选。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppConfigListViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun loadsAllPagesUpFront() {
        val vm = AppConfigListViewModel(FakeCoreClient(FakeScenario.ManyApps(450)), AppEventBus())
        assertEquals(450, vm.uiState.value.apps.size)
    }

    @Test
    fun filterMatchesMode() {
        val vm = AppConfigListViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        val all = vm.uiState.value.apps
        assertTrue(all.isNotEmpty())
        assertTrue(
            all.filter { it.summary.matches(ConfigFilter.CRITICAL) }.all { it.summary.critical }
        )
    }
}

/** 正在运行页：只含运行中的应用，且 SHM 订阅严格受生命周期门控。 */
@OptIn(ExperimentalCoroutinesApi::class)
class RunningViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun listsOnlyRunningApps() {
        val vm = RunningViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus())
        assertTrue(vm.uiState.value.apps.all { it.summary.state != AppState.NOT_RUNNING })
    }

    @Test
    fun shmSubscriptionIsLifecycleGatedAndSetScopeFiltersLocallyWithZeroRpc() = runTest {
        val base = FakeCoreClient(FakeScenario.Ready)
        var activeShmCollectors = 0
        var appsListCalls = 0
        val liveFlow = MutableSharedFlow<List<AppSummary>>(replay = 1)
        val shmActiveFlow = MutableStateFlow(true)
        val wrappedStatus =
            object : StatusApi by base.status {
                override val liveShmActive: StateFlow<Boolean> = shmActiveFlow
                override val liveRunningApps: Flow<List<AppSummary>> =
                    liveFlow
                        .onStart { activeShmCollectors++ }
                        .onCompletion { activeShmCollectors-- }
            }
        val wrappedApps =
            object : AppsApi by base.apps {
                override suspend fun list(
                    filter: AppFilter,
                    cursor: String?,
                    limit: Int,
                ): Page<AppSummary> {
                    appsListCalls++
                    return base.apps.list(filter, cursor, limit)
                }
            }
        val client =
            object : CoreClient by base {
                override val status: StatusApi = wrappedStatus
                override val apps: AppsApi = wrappedApps
            }

        val vm = RunningViewModel(client, AppEventBus())
        // 构造阶段不得泄露 liveRunningApps（TOPIC_SHM_DIRTY）订阅，也不得在 SHM 激活时发起 apps.list RPC
        assertEquals(0, activeShmCollectors)
        assertEquals(0, appsListCalls)

        val userApp =
            AppSummary(
                key = TAOBAO,
                uid = 10_100,
                state = AppState.BACKGROUND,
                freezeAt = null,
                hold = null,
                partial = false,
                frozenSince = null,
                mode = FreezeMode.FREEZE,
                system = false,
                critical = false,
                netRxBps = 256_000L,
            )
        val sysApp =
            AppSummary(
                key = AppKey(0, "com.android.systemui"),
                uid = 10_001,
                state = AppState.FOREGROUND,
                freezeAt = null,
                hold = HoldReason.CRITICAL,
                partial = false,
                frozenSince = null,
                mode = FreezeMode.EXEMPT,
                system = true,
                critical = true,
                netRxBps = 0L,
            )
        liveFlow.tryEmit(listOf(userApp, sysApp))

        val obsJob =
            launch(UnconfinedTestDispatcher(testScheduler)) { vm.observeLiveWhileStarted() }
        assertEquals(1, activeShmCollectors)
        assertEquals(listOf(TAOBAO), vm.uiState.value.apps.map { it.key })
        assertEquals(256_000L, vm.uiState.value.apps.single().netRxBps)

        // 切换范围在本地零 RPC 完成
        vm.setScope(AppScope.SYSTEM)
        assertEquals(
            listOf(AppKey(0, "com.android.systemui")),
            vm.uiState.value.apps.map { it.key },
        )
        vm.setScope(AppScope.ALL)
        assertEquals(2, vm.uiState.value.apps.size)
        assertEquals(0, appsListCalls)

        // 模拟页面切后台 / 息屏取消协程：必须立刻退订 liveRunningApps（TOPIC_SHM_DIRTY）
        obsJob.cancel()
        assertEquals(0, activeShmCollectors)
    }
}

/** 状态徽章的阶段推算。 */
class AppStatusLogicTest {
    private val now = Instant.parse("2026-11-28T08:00:00Z")

    private fun bg(freezeAt: Instant?, hold: HoldReason? = null) =
        AppSummary(
            TAOBAO,
            10_000,
            AppState.BACKGROUND,
            freezeAt,
            hold,
            false,
            null,
            FreezeMode.FREEZE,
            false,
            false,
        )

    @Test
    fun backgroundStagesFollowFreezeAt() {
        assertEquals(AppStatusKind.Grace, AppStatusLogic.kindOf(bg(now.plusSeconds(9)), now))
        assertEquals(AppStatusKind.Observing, AppStatusLogic.kindOf(bg(now.plusSeconds(6)), now))
        assertEquals(AppStatusKind.Countdown, AppStatusLogic.kindOf(bg(now.plusSeconds(3)), now))
        assertEquals(AppStatusKind.BackgroundRunning, AppStatusLogic.kindOf(bg(null), now))
        assertEquals(
            AppStatusKind.BackgroundRunning,
            AppStatusLogic.kindOf(bg(now.plusSeconds(3), HoldReason.EXEMPT), now),
        )
    }

    @Test
    fun activityResCoversAllActivities() {
        val ids = com.zeaolv.astop.sdk.AppActivity.entries.map { AppStatusLogic.activityRes(it) }
        assertTrue(ids.all { it != 0 })
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun playfulAndStandardWordingDiffer() {
        assertEquals(
            R.string.status_grace,
            AppStatusLogic.labelRes(AppStatusKind.Grace, StatusTextStyle.Standard),
        )
        assertEquals(
            R.string.status_grace_fun,
            AppStatusLogic.labelRes(AppStatusKind.Grace, StatusTextStyle.Playful),
        )
        assertEquals(
            R.string.status_frozen,
            AppStatusLogic.labelRes(AppStatusKind.Frozen, StatusTextStyle.Playful),
        )
    }
}

/** OOM 自定义规则校验（最多 32 条、区间不重叠）。 */
class OomRuleValidationTest {
    private fun rule(lo: Int, hi: Int, t1: Int = 601, t2: Int = 700) =
        OomRule(0, lo, hi, true, OomCurve.Linear(t1, t2))

    @Test
    fun validAndInvalidRules() {
        assertNull(OomRuleValidation.validate(listOf(rule(0, 99, -1000, -1))))
        assertEquals(
            OomRuleError.TARGET_RANGE,
            OomRuleValidation.validate(listOf(rule(0, 99, -1001, 0))),
        )
        assertNull(OomRuleValidation.validate(listOf(rule(0, 99), rule(100, 199))))
        assertEquals(
            OomRuleError.OVERLAP,
            OomRuleValidation.validate(listOf(rule(0, 100), rule(100, 199))),
        )
        assertEquals(OomRuleError.SOURCE_RANGE, OomRuleValidation.validate(listOf(rule(50, 10))))
        assertEquals(
            OomRuleError.TARGET_RANGE,
            OomRuleValidation.validate(listOf(rule(0, 10, 0, 1500))),
        )
        assertEquals(
            OomRuleError.TOO_MANY,
            OomRuleValidation.validate(List(33) { rule(it * 10, it * 10 + 5) }),
        )
    }

    @Test
    fun nextRuleDoesNotOverlap() {
        val rules = listOf(rule(-1000, -1), rule(0, 99))
        assertNull(OomRuleValidation.validate(rules + OomRuleValidation.nextRule(rules)))
    }
}
