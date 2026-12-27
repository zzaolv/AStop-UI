package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.ui.graphics.ImageBitmap
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.AppInfoSource
import com.zeaolv.astop.data.NoAppInfo
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.ExtensionsApi
import com.zeaolv.astop.sdk.FakeClock
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.Page
import com.zeaolv.astop.sdk.TimeRange
import com.zeaolv.astop.sdk.WakeChainExtApi
import com.zeaolv.astop.sdk.WakeEffect
import com.zeaolv.astop.sdk.WakeEvent
import com.zeaolv.astop.sdk.WakeEventQuery
import com.zeaolv.astop.sdk.WakeFromEventScope
import com.zeaolv.astop.sdk.WakeMode
import com.zeaolv.astop.sdk.WakePackageStat
import com.zeaolv.astop.sdk.WakeRule
import com.zeaolv.astop.ui.MainDispatcherRule
import com.zeaolv.astop.ui.apps.AppScope
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private val WECHAT = AppKey(0, "com.tencent.mm")
private val WECHAT_CLONE = AppKey(999, "com.tencent.mm")

/** 唤醒链路扩展页面的 ViewModel 与纯函数测试（用 `FakeCoreClient`）。 */
@OptIn(ExperimentalCoroutinesApi::class)
class WakeChainViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private fun client() = FakeCoreClient(FakeScenario.Ready)

    // 假核心的撤销凭据按假时钟计时；VM 的过期判断要用同一个时钟
    private fun fakeClock(): Clock = Clock.fixed(FakeClock.DEFAULT_START, ZoneOffset.UTC)

    @Test
    fun homeLoadsStatusTodayStatsAndApps() {
        val vm = WakeChainHomeViewModel(client(), AppEventBus(), clock = fakeClock())
        vm.reload()
        val s = vm.uiState.value
        assertFalse(s.loading)
        assertNotNull(s.status)
        assertEquals(WakeRunState.RUNNING, s.status!!.runState())
        assertEquals(30L, s.today!!.total)
        assertEquals(20L, s.today!!.blocked)
        val wechat = s.apps.single { it.key == WECHAT }
        assertEquals(WakeMode.ALLOW, wechat.mode)
        assertEquals(1, wechat.ruleCount)
    }

    @Test
    fun homeFilterAndSearchNarrowTheAppList() {
        val vm = WakeChainHomeViewModel(client(), AppEventBus(), clock = fakeClock())
        vm.reload()
        val total = vm.uiState.value.apps.size
        vm.setFilter(WakeAppFilter.CUSTOM)
        assertEquals(listOf(WECHAT), vm.uiState.value.apps.map { it.key })
        vm.setFilter(WakeAppFilter.STRICT)
        assertTrue(vm.uiState.value.apps.isEmpty())
        vm.setFilter(WakeAppFilter.ALL)
        assertEquals(total, vm.uiState.value.apps.size)
        vm.setQuery("tencent.mm")
        assertEquals(listOf(WECHAT), vm.uiState.value.apps.map { it.key })
        vm.setQuery("no.such.app")
        assertTrue(vm.uiState.value.apps.isEmpty())
    }

    @Test
    fun homeShowsModeAfterReload() = runTest {
        val c = client()
        c.extensions.wakechain.setAppMode(WECHAT, WakeMode.RESTRICT)
        val vm = WakeChainHomeViewModel(c, AppEventBus(), clock = fakeClock())
        vm.reload()
        vm.setFilter(WakeAppFilter.RESTRICT)
        assertEquals(WakeMode.RESTRICT, vm.uiState.value.apps.single().mode)
    }

    @Test
    fun homeSetEnabledWritesTheExtensionSetting() = runTest {
        val c = client()
        val vm = WakeChainHomeViewModel(c, AppEventBus(), clock = fakeClock())
        vm.setEnabled(false)
        assertEquals("false", c.extensions.genericSettings("wakechain")[WakeSettings.ENABLED])
        assertFalse(vm.uiState.value.busy)
    }

    @Test
    fun ruleCountsForAppsRespectUserScoping() {
        val main = AppKey(0, "com.t")
        val clone = AppKey(999, "com.t")
        val rules =
            listOf(
                WakeRule("1", "", "com.t", true, targetUser = 999),
                WakeRule("2", "", "com.t", false, targetUser = null),
                WakeRule("3", "com.t", "com.other", true, callerUser = 0),
            )
        val counts = ruleCountsForApps(rules, listOf(main, clone))
        assertEquals(2, counts[main])
        assertEquals(2, counts[clone])
        val cloneOnly = listOf(WakeRule("4", "", "com.t", true, targetUser = 999))
        assertEquals(mapOf(clone to 1), ruleCountsForApps(cloneOnly, listOf(main, clone)))
    }

    @Test
    fun matchesUserIdIsExactAndIgnoresMainUser() {
        assertTrue(matchesUserId("999", 999))
        assertTrue(matchesUserId(" u999 ", 999))
        assertTrue(matchesUserId("U10", 10))
        assertFalse(matchesUserId("9", 999))
        assertFalse(matchesUserId("u9", 999))
        assertFalse(matchesUserId("0", 0))
        assertFalse(matchesUserId("u0", 0))
        assertFalse(matchesUserId("", 10))
    }

    @Test
    fun ruleDraftValidatesAndRoundTripsUserIds() {
        val valid = WakeRuleDraft(caller = "c", callerUser = "0", target = "t", targetUser = "999")
        assertTrue(valid.usersValid)
        val rule = valid.toRule()
        assertEquals(0, rule.callerUser)
        assertEquals(999, rule.targetUser)

        val wildcard = WakeRuleDraft(target = "t", targetUser = "  ")
        assertTrue(wildcard.usersValid)
        assertNull(wildcard.toRule().targetUser)

        assertFalse(WakeRuleDraft(target = "t", targetUser = "-1").usersValid)
        assertFalse(WakeRuleDraft(target = "t", callerUser = "abc").usersValid)
    }

    @Test
    fun todayRangeIsTheLocalDay() {
        val clock = Clock.fixed(Instant.parse("2026-11-28T08:00:00Z"), ZoneOffset.UTC)
        val range = todayRange(clock)
        assertEquals(Instant.parse("2026-11-28T00:00:00Z"), range.from)
        assertEquals(Instant.parse("2026-11-29T00:00:00Z"), range.to)
    }

    @Test
    fun appPageEditsModeAndRulesWithUndo() {
        val vm = WakeChainAppViewModel(client(), AppEventBus(), WECHAT, fakeClock())
        assertFalse(vm.uiState.value.unavailable)
        assertEquals(1, vm.uiState.value.rules.size)
        vm.setMode(WakeMode.STRICT)
        assertEquals(WakeMode.STRICT, vm.uiState.value.mode)
        vm.save(WakeRuleDraft(target = WECHAT.packageName))
        assertEquals(2, vm.uiState.value.rules.size)
        vm.undo()
        assertEquals(1, vm.uiState.value.rules.size)
        vm.delete(vm.uiState.value.rules.single())
        assertTrue(vm.uiState.value.rules.isEmpty())
        assertNotNull(vm.uiState.value.undo)
        vm.undo()
        assertEquals(1, vm.uiState.value.rules.size)
    }

    @Test
    fun appPageRejectsEmptyRuleLocally() {
        val vm = WakeChainAppViewModel(client(), AppEventBus(), WECHAT, fakeClock())
        vm.save(WakeRuleDraft())
        assertEquals(R.string.err_invalid_argument, vm.uiState.value.message?.res)
    }

    @Test
    fun todayShowsTotalsAndPerAppStats() {
        val vm = WakeTodayViewModel(client(), AppEventBus(), fakeClock())
        val stats = vm.uiState.value.stats!!
        assertEquals(30L, stats.total)
        assertEquals(20L, stats.blocked)
        assertEquals(10L, stats.allowed)
        val mm = stats.topTargets.single { it.packageName == "com.tencent.mm" }
        assertEquals(10L, mm.allowed)
    }

    @Test
    fun appRecordsListOnlyTodaysEventsOfThatTarget() {
        val vm = WakeAppRecordsViewModel(client(), AppEventBus(), WECHAT, fakeClock())
        val s = vm.uiState.value
        assertEquals(30, s.items.size)
        assertTrue(s.items.all { it.target == "com.tencent.mm" && it.targetUser == 0 })
        assertTrue(s.endReached)
        val none =
            WakeAppRecordsViewModel(client(), AppEventBus(), AppKey(0, "com.no.such"), fakeClock())
        assertTrue(none.uiState.value.items.isEmpty())
        assertFalse(none.uiState.value.unavailable)
        val cloneEmpty = WakeAppRecordsViewModel(client(), AppEventBus(), WECHAT_CLONE, fakeClock())
        assertTrue(cloneEmpty.uiState.value.items.isEmpty())
    }

    @Test
    fun todaySearchAndScopeFilterTargetApps() {
        val fakeAppInfo =
            object : AppInfoSource {
                override fun cachedLabel(packageName: String): String =
                    if (packageName == "com.tencent.mm") "微信" else packageName

                override suspend fun label(packageName: String): String = cachedLabel(packageName)

                override fun cachedIcon(packageName: String): ImageBitmap? = null

                override suspend fun icon(packageName: String, sizePx: Int): ImageBitmap? = null

                override suspend fun isSystem(packageName: String): Boolean =
                    packageName != "com.tencent.mm"
            }
        val vm = WakeTodayViewModel(client(), AppEventBus(), fakeClock(), fakeAppInfo)
        assertTrue(vm.uiState.value.targets.any { it.stat.packageName == "com.tencent.mm" })

        vm.setScope(AppScope.THIRD_PARTY)
        assertEquals(listOf("com.tencent.mm"), vm.uiState.value.targets.map { it.stat.packageName })

        vm.setScope(AppScope.SYSTEM)
        assertTrue(vm.uiState.value.targets.none { it.stat.packageName == "com.tencent.mm" })

        vm.setScope(AppScope.ALL)
        vm.setQuery("微信")
        assertEquals(listOf("com.tencent.mm"), vm.uiState.value.targets.map { it.stat.packageName })

        vm.setQuery("no.match.pkg")
        assertTrue(vm.uiState.value.targets.isEmpty())
    }

    @Test
    fun appRecordsSearchUncachedCallersAcrossEmptyMatchesAndKeepDailyTotals() {
        val base = client()
        val target = WECHAT.packageName
        val api =
            object : WakeChainExtApi by base.extensions.wakechain {
                override suspend fun events(query: WakeEventQuery): Page<WakeEvent> {
                    val offset = query.cursor?.toInt() ?: 0
                    val events =
                        (offset until offset + 50).map { i ->
                            val caller = if (i == 149) "pkg.match" else "pkg.other"
                            WakeEvent(i.toString(), fakeClock().instant(), caller, target, i < 100)
                        }
                    return Page(events, if (offset < 100) (offset + 50).toString() else null)
                }

                override suspend fun stats(range: TimeRange?, topN: Int) =
                    base.extensions.wakechain
                        .stats(range, topN)
                        .copy(topTargets = listOf(WakePackageStat(target, 150, 100)))
            }
        val client =
            object : CoreClient by base {
                override val extensions =
                    object : ExtensionsApi by base.extensions {
                        override val wakechain = api
                    }
            }
        val info =
            object : AppInfoSource by NoAppInfo {
                override fun cachedLabel(packageName: String): String? = null

                override suspend fun label(packageName: String) =
                    if (packageName == "pkg.match") "测试调用方" else "其他"
            }
        val vm = WakeAppRecordsViewModel(client, AppEventBus(), WECHAT, fakeClock(), info)
        vm.setQuery("测试调用方")
        assertEquals(150L, vm.uiState.value.totalCount)
        assertEquals(100L, vm.uiState.value.blockedCount)
        assertEquals(50L, vm.uiState.value.allowedCount)
        assertTrue(vm.uiState.value.items.isEmpty())
        val firstCursor = vm.uiState.value.nextCursor
        vm.loadMore()
        assertTrue(vm.uiState.value.items.isEmpty())
        assertTrue(firstCursor != vm.uiState.value.nextCursor)
        vm.loadMore()
        assertEquals("149", vm.uiState.value.items.single().id)
        assertTrue(vm.uiState.value.endReached)
        assertEquals(150L, vm.uiState.value.totalCount)
    }

    @Test
    fun appRecordsFilterDirectAllowBlockAndUndo() {
        val vm = WakeAppRecordsViewModel(client(), AppEventBus(), WECHAT, fakeClock())
        val initial = vm.uiState.value
        assertEquals(30, initial.totalCount)
        assertEquals(20, initial.blockedCount)
        assertEquals(10, initial.allowedCount)

        vm.setFilter(WakeTodayRecordFilter.BLOCKED)
        assertEquals(20, vm.uiState.value.items.size)
        assertTrue(vm.uiState.value.items.all { it.blocked })

        vm.setFilter(WakeTodayRecordFilter.ALLOWED)
        assertEquals(10, vm.uiState.value.items.size)
        assertTrue(vm.uiState.value.items.none { it.blocked })

        vm.setFilter(WakeTodayRecordFilter.ALL)
        val first = vm.uiState.value.items.first()
        vm.applyDirectRule(first, WakeEffect.ALLOW)
        assertEquals(WakeEffect.ALLOW, vm.uiState.value.appliedRules[first.id])
        assertNotNull(vm.uiState.value.undo)

        vm.undo()
        assertNull(vm.uiState.value.undo)
        assertFalse(vm.uiState.value.appliedRules.containsKey(first.id))

        vm.applyDirectRule(first, WakeEffect.DENY)
        assertEquals(WakeEffect.DENY, vm.uiState.value.appliedRules[first.id])
        assertNotNull(vm.uiState.value.undo)
    }

    @Test
    fun modeCanBeSetAndListedAsConfigured() {
        val c = client()
        val vm = WakeModesViewModel(c, AppEventBus())
        vm.setMode(WECHAT, WakeMode.STRICT)
        vm.refresh()
        val row = vm.uiState.value.rows.single { it.key == WECHAT }
        assertEquals(WakeMode.STRICT, row.mode)
        vm.setMode(WECHAT, WakeMode.ALLOW)
        assertTrue(vm.uiState.value.rows.none { it.key == WECHAT })
    }

    @Test
    fun ruleSaveDeleteAndUndo() {
        val vm = WakeRulesViewModel(client(), AppEventBus(), fakeClock())
        val before = vm.uiState.value.items.size
        vm.save(WakeRuleDraft(caller = "a.b", target = "c.d"))
        assertEquals(before + 1, vm.uiState.value.items.size)
        assertNotNull(vm.uiState.value.undo)
        vm.undo()
        assertEquals(before, vm.uiState.value.items.size)
        assertNull(vm.uiState.value.undo)
    }

    @Test
    fun emptySelectorIsRejectedLocally() {
        val vm = WakeRulesViewModel(client(), AppEventBus())
        vm.save(WakeRuleDraft())
        assertEquals(R.string.err_invalid_argument, vm.uiState.value.message?.res)
    }

    @Test
    fun eventsFilterAndCreateRuleFromEvent() {
        val vm = WakeEventsViewModel(client(), AppEventBus())
        assertTrue(vm.uiState.value.items.isNotEmpty())
        vm.setFilter(WakeEventFilter.BLOCKED)
        assertTrue(vm.uiState.value.items.all { it.blocked })
        vm.createRule(vm.uiState.value.items.first(), WakeEffect.ALLOW, WakeFromEventScope.TARGET)
        assertNotNull(vm.uiState.value.undo)
    }

    @Test
    fun diagnoseUnknownEventIsNotFound() {
        val vm = WakeDiagnoseViewModel(client(), AppEventBus(), "nope")
        assertTrue(vm.uiState.value.notFound)
    }

    @Test
    fun settingsParseClampsAndRoundTrips() {
        assertEquals(WakeSettings(), WakeSettings.parse(emptyMap()))
        val p =
            WakeSettings.parse(mapOf("startup_grace" to "9999999", "event_retention_days" to "99"))
        assertEquals(WakeLimits.GRACE_MAX_SECONDS, p.startupGraceSeconds)
        assertEquals(WakeLimits.RETENTION_MAX_DAYS, p.retentionDays)
        val s = WakeSettings(enabled = false, defaultDeny = true, logMode = WakeLogMode.ALL)
        assertEquals(s, WakeSettings.parse(s.toMap()))
    }

    @Test
    fun reasonCodesMapToResults() {
        assertEquals(R.string.ext_wakechain_result_rule_deny, wakeResultRes(0x2004, true))
        assertEquals(R.string.ext_wakechain_result_blocked, wakeResultRes(0x9999, true))
        assertEquals(R.string.ext_wakechain_result_allowed, wakeResultRes(0x9999, false))
    }

    @Test
    fun appSectionShowsModeAndRecentBlocks() {
        val vm = WakeAppSectionViewModel(client(), AppEventBus(), WECHAT)
        assertFalse(vm.uiState.value.unavailable)
        assertTrue(vm.uiState.value.recent.size <= 3)
        vm.setMode(WakeMode.RESTRICT)
        assertEquals(WakeMode.RESTRICT, vm.uiState.value.mode)
    }

    @Test
    fun cloneAppsStayIsolatedAcrossTodayRecordsEventsAndSection() {
        val base = client()
        val now = fakeClock().instant()
        val mixedEvents =
            listOf(
                WakeEvent(
                    "e1",
                    now,
                    "com.caller.a",
                    WECHAT.packageName,
                    blocked = true,
                    callerUser = 0,
                    targetUser = 0,
                ),
                WakeEvent(
                    "e2",
                    now,
                    "com.caller.b",
                    WECHAT.packageName,
                    blocked = false,
                    callerUser = 999,
                    targetUser = 999,
                ),
                WakeEvent(
                    "e3",
                    now,
                    "com.caller.c",
                    WECHAT.packageName,
                    blocked = true,
                    callerUser = 0,
                    targetUser = 999,
                ),
            )
        val api =
            object : WakeChainExtApi by base.extensions.wakechain {
                override suspend fun events(query: WakeEventQuery): Page<WakeEvent> {
                    val matched = mixedEvents.filter { e ->
                        (!query.blockedOnly || e.blocked) &&
                            (query.targetPackage == null || e.target == query.targetPackage) &&
                            (query.targetUser == null || e.targetUser == query.targetUser)
                    }
                    return Page(matched, null)
                }

                override suspend fun stats(range: TimeRange?, topN: Int) =
                    base.extensions.wakechain
                        .stats(range, topN)
                        .copy(
                            total = 3,
                            blocked = 2,
                            allowed = 1,
                            topTargets =
                                listOf(
                                    WakePackageStat(WECHAT.packageName, 1, 1, userId = 0),
                                    WakePackageStat(WECHAT.packageName, 2, 1, userId = 999),
                                ),
                        )
            }
        val customClient =
            object : CoreClient by base {
                override val extensions =
                    object : ExtensionsApi by base.extensions {
                        override val wakechain = api
                    }
            }

        val todayVm = WakeTodayViewModel(customClient, AppEventBus(), fakeClock())
        assertEquals(
            listOf(WECHAT, WECHAT_CLONE),
            todayVm.uiState.value.targets.map { it.stat.key },
        )
        todayVm.setQuery("u999")
        assertEquals(listOf(WECHAT_CLONE), todayVm.uiState.value.targets.map { it.stat.key })

        val cloneRecordsVm =
            WakeAppRecordsViewModel(customClient, AppEventBus(), WECHAT_CLONE, fakeClock())
        assertEquals(listOf("e2", "e3"), cloneRecordsVm.uiState.value.items.map { it.id })

        val eventsVm =
            WakeEventsViewModel(
                customClient,
                AppEventBus(),
                initialTarget = WECHAT_CLONE,
                clock = fakeClock(),
            )
        assertEquals(listOf("e2", "e3"), eventsVm.uiState.value.items.map { it.id })
        eventsVm.clearTarget()
        assertEquals(listOf("e1", "e2", "e3"), eventsVm.uiState.value.items.map { it.id })

        val cloneSectionVm = WakeAppSectionViewModel(customClient, AppEventBus(), WECHAT_CLONE)
        assertEquals(listOf("e3"), cloneSectionVm.uiState.value.recent.map { it.id })
    }
}
