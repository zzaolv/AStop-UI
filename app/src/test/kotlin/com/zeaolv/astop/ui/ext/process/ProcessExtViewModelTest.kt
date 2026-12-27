package com.zeaolv.astop.ui.ext.process

import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.AppInfoSource
import com.zeaolv.astop.data.NoAppInfo
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.ExtensionsApi
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.ProcessActionResult
import com.zeaolv.astop.sdk.ProcessExtApi
import com.zeaolv.astop.sdk.ProcessList
import com.zeaolv.astop.sdk.ProcessOutcome
import com.zeaolv.astop.sdk.ProcessQuery
import com.zeaolv.astop.sdk.ProcessRefusal
import com.zeaolv.astop.sdk.ProcessSort
import com.zeaolv.astop.ui.MainDispatcherRule
import com.zeaolv.astop.ui.common.UiMessage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private val TAOBAO = AppKey(0, "com.taobao.taobao")
private val PHONE = AppKey(0, "com.android.phone") // 关键应用

/** 进程管理主页：筛选、搜索、扩展不可用时的持续提示。 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProcessHomeViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private fun vm(scenario: FakeScenario = FakeScenario.Ready) =
        ProcessHomeViewModel(FakeCoreClient(scenario), AppEventBus())

    @Test
    fun refreshLoadsAppsAndNatives() {
        val vm = vm()
        vm.refresh()
        val state = vm.uiState.value
        val list = state.list
        assertNotNull(list)
        assertFalse(state.loading)
        assertTrue(list!!.apps.isNotEmpty())
        assertTrue(list.natives.isNotEmpty())
        assertNull(state.notice)
    }

    @Test
    fun appsFilterDropsNativesAndKeepsProcessTrees() {
        val vm = vm()
        vm.setFilter(ProcessFilter.APPS)
        val list = vm.uiState.value.list!!
        assertTrue(list.natives.isEmpty())
        assertTrue(list.apps.isNotEmpty())
        assertTrue(list.apps.any { it.procs.isNotEmpty() })
    }

    @Test
    fun toggleExpandedAddsAndRemovesGroupAndRowsFollow() {
        val vm = vm()
        vm.refresh()
        val apps = vm.uiState.value.list!!.apps
        val app = apps.first { it.procs.isNotEmpty() }
        assertEquals(apps.size, processRows(apps, vm.uiState.value.expanded).size)
        vm.toggleExpanded(app.key)
        assertTrue(app.key in vm.uiState.value.expanded)
        val rows = processRows(apps, vm.uiState.value.expanded)
        assertEquals(apps.size + app.procs.size, rows.size)
        assertEquals(app.procs.size, rows.count { it is ProcessRow.Child })
        vm.toggleExpanded(app.key)
        assertTrue(vm.uiState.value.expanded.isEmpty())
    }

    @Test
    fun childNameDropsOwnPackagePrefix() {
        assertEquals(":push", childProcessName("com.a", "com.a:push"))
        assertEquals("com.a", childProcessName("com.a", "com.a"))
        assertEquals("other.proc", childProcessName("com.a", "other.proc"))
    }

    @Test
    fun sortByNameOrdersPackages() {
        val vm = vm()
        vm.setSort(ProcessSort.NAME)
        val names = vm.uiState.value.list!!.apps.map { it.key.packageName }
        assertEquals(names.sorted(), names)
    }

    @Test
    fun queryFiltersByPackageName() = runTest {
        val vm = vm()
        vm.setQuery("taobao")
        testScheduler.advanceUntilIdle()
        assertEquals(
            listOf("com.taobao.taobao"),
            vm.uiState.value.list!!.apps.map { it.key.packageName },
        )
    }

    @Test
    fun queryMatchesAppLabelOnceLoaded() {
        val labels = ConcurrentHashMap<String, String>()
        val info =
            object : AppInfoSource by NoAppInfo {
                override fun cachedLabel(packageName: String) = labels[packageName]

                override suspend fun label(packageName: String): String =
                    labels.getOrPut(packageName) {
                        if (packageName == TAOBAO.packageName) "淘宝" else packageName
                    }
            }
        val vm =
            ProcessHomeViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus(), appInfo = info)
        vm.refresh()
        vm.setQuery(" 淘宝 ")
        val list = vm.uiState.value.list!!
        assertEquals(listOf(TAOBAO), list.apps.map { it.key })
        assertTrue(list.natives.isEmpty())
        vm.setQuery("")
        assertTrue(vm.uiState.value.list!!.apps.size > 1)
    }

    @Test
    fun conditionsApplyToLoadedListWithoutReloading() = runTest {
        val gate = CompletableDeferred<Unit>()
        val calls = AtomicInteger(0)
        val base = FakeCoreClient(FakeScenario.Ready)
        val gated =
            object : ProcessExtApi by base.extensions.process {
                override suspend fun list(query: ProcessQuery): ProcessList {
                    // 第一次立即返回，之后一直等待：结果只能来自已有数据
                    if (calls.incrementAndGet() > 1) gate.await()
                    return base.extensions.process.list(query)
                }
            }
        val client =
            object : CoreClient by base {
                override val extensions =
                    object : ExtensionsApi by base.extensions {
                        override val process: ProcessExtApi = gated
                    }
            }
        val vm = ProcessHomeViewModel(client, AppEventBus())
        vm.refresh()
        val all = vm.uiState.value.list!!

        vm.setFilter(ProcessFilter.APPS)
        assertTrue(vm.uiState.value.list!!.natives.isEmpty())
        vm.setFilter(ProcessFilter.NATIVE)
        val natives = vm.uiState.value.list!!
        assertTrue(natives.apps.isEmpty())
        assertEquals(all.natives.size, natives.natives.size)
        vm.setFilter(ProcessFilter.ALL)
        vm.setSort(ProcessSort.PSS)
        val byMemory = vm.uiState.value.list!!
        val appKb = byMemory.apps.map { it.residentKb() }
        val nativeKb = byMemory.natives.map { it.residentKb() }
        assertEquals(appKb.sortedDescending(), appKb)
        assertEquals(nativeKb.sortedDescending(), nativeKb)
        assertEquals(1, calls.get())
    }

    @Test
    // 假客户端里 process 只在未授权场景处于"已安装未启用"（ExtensionDisabled）
    fun unavailableExtensionShowsPersistentNotice() {
        val vm = vm(FakeScenario.Unlicensed)
        vm.refresh()
        val state = vm.uiState.value
        assertNull(state.list)
        assertEquals(R.string.err_extension_unavailable, state.notice?.res)
        assertFalse(state.loading)
    }

    @Test
    fun observeWhileVisibleUsesLiveShmWithoutThreeSecondRpcPolling() = runTest {
        val base = FakeCoreClient(FakeScenario.Ready)
        val initialList =
            base.extensions.process.list(ProcessQuery(includeNative = true, includeProcs = true))
        val rpcCalls = AtomicInteger(0)
        val liveTrigger = MutableStateFlow(1)

        val countingProc =
            object : ProcessExtApi by base.extensions.process {
                override suspend fun list(query: ProcessQuery): ProcessList {
                    rpcCalls.incrementAndGet()
                    return base.extensions.process.list(query)
                }

                override fun observeLive(queries: Flow<ProcessQuery>): Flow<ProcessList?> =
                    combine(liveTrigger, queries) { _, q ->
                        base.extensions.process.list(q)
                    }
            }
        val wrappedExt =
            object : ExtensionsApi by base.extensions {
                override val process: ProcessExtApi = countingProc
            }
        val wrappedClient =
            object : CoreClient by base {
                override val extensions: ExtensionsApi = wrappedExt
            }

        val vm = ProcessHomeViewModel(wrappedClient, AppEventBus())
        val observeJob = launch { vm.observeWhileVisible() }
        runCurrent()

        assertTrue("SHM 应已激活", vm.liveShmActive.value)
        assertEquals(0, rpcCalls.get())
        assertEquals(initialList.apps.size, vm.uiState.value.list!!.apps.size)

        // 模拟停留 12 秒：SHM 模式下必须保持 0 次 RPC
        advanceTimeBy(12_000L)
        runCurrent()
        assertEquals("SHM 激活时不得执行 3 秒盲轮询 RPC", 0, rpcCalls.get())

        // 切换筛选与搜索：在 SHM 模式下直接本地响应，同样 0 次 RPC
        vm.setFilter(ProcessFilter.APPS)
        vm.setSort(ProcessSort.NAME)
        vm.setQuery("taobao")
        runCurrent()
        assertEquals(0, rpcCalls.get())
        assertTrue(vm.uiState.value.list!!.natives.isEmpty())
        assertEquals(
            listOf("com.taobao.taobao"),
            vm.uiState.value.list!!.apps.map { it.key.packageName },
        )

        observeJob.cancel()
        runCurrent()
        assertFalse("取消可见监听后应重置 SHM 活跃状态", vm.liveShmActive.value)
    }

    @Test
    fun observeWhileVisibleFallsBackToLifecycleGatedRpcWhenShmUnavailable() = runTest {
        val base = FakeCoreClient(FakeScenario.Ready)
        val rpcCalls = AtomicInteger(0)
        val countingProc =
            object : ProcessExtApi by base.extensions.process {
                override suspend fun list(query: ProcessQuery): ProcessList {
                    rpcCalls.incrementAndGet()
                    return base.extensions.process.list(query)
                }
            }
        val wrappedExt =
            object : ExtensionsApi by base.extensions {
                override val process: ProcessExtApi = countingProc
            }
        val wrappedClient =
            object : CoreClient by base {
                override val extensions: ExtensionsApi = wrappedExt
            }

        val vm = ProcessHomeViewModel(wrappedClient, AppEventBus())
        val observeJob = launch { vm.observeWhileVisible() }
        runCurrent()

        assertFalse(vm.liveShmActive.value)
        assertEquals(1, rpcCalls.get())
        assertNotNull(vm.uiState.value.list)

        advanceTimeBy(PROCESS_REFRESH_MS + 100L)
        runCurrent()
        assertEquals("回退模式应按生命周期门控刷新", 2, rpcCalls.get())

        observeJob.cancel()
        runCurrent()
        advanceTimeBy(PROCESS_REFRESH_MS * 3)
        runCurrent()
        assertEquals("离开页面取消后必须停止轮询", 2, rpcCalls.get())
    }
}

/** 应用进程拓扑页：进程树、服务抽屉、结束进程与强制停止的结果。 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProcessAppViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private fun vm(key: AppKey = TAOBAO) =
        ProcessAppViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus(), key)

    @Test
    fun refreshLoadsProcessTree() {
        val vm = vm()
        vm.refresh()
        val state = vm.uiState.value
        assertFalse(state.loading)
        assertFalse(state.gone)
        assertTrue(state.snapshot!!.app.procs.isNotEmpty())
    }

    @Test
    fun unknownAppIsGone() {
        val vm = vm(AppKey(0, "no.such.app"))
        vm.refresh()
        val state = vm.uiState.value
        assertTrue(state.gone)
        assertNull(state.snapshot)
    }

    @Test
    fun serviceDrawerLoadsOnExpandAndClosesOnSecondTap() {
        val vm = vm()
        vm.refresh()
        val pid = vm.uiState.value.snapshot!!.app.procs.first().proc.pid
        vm.toggleServices(pid)
        assertEquals(pid, vm.uiState.value.expandedPid)
        assertNotNull(vm.uiState.value.services)
        assertFalse(vm.uiState.value.servicesLoading)
        vm.toggleServices(pid)
        assertNull(vm.uiState.value.expandedPid)
        assertNull(vm.uiState.value.services)
    }

    @Test
    fun killNeedsConfirmationThenRemovesProcess() {
        val vm = vm()
        vm.refresh()
        val proc = vm.uiState.value.snapshot!!.app.procs.first().proc
        vm.ask(ProcessConfirm.Kill(proc.pid, proc.startTimeMs, proc.displayName))
        // 未确认前不执行
        assertNotNull(vm.action.value.confirm)
        assertNull(vm.action.value.message)
        vm.confirm()
        assertNull(vm.action.value.confirm)
        assertEquals(R.string.ext_process_result_killed, vm.action.value.message?.res)
        val state = vm.uiState.value
        assertTrue(state.gone || state.snapshot!!.app.procs.none { it.proc.pid == proc.pid })
    }

    @Test
    fun cancelledConfirmationDoesNothing() {
        val vm = vm()
        vm.refresh()
        val proc = vm.uiState.value.snapshot!!.app.procs.first().proc
        vm.ask(ProcessConfirm.Kill(proc.pid, proc.startTimeMs, proc.displayName))
        vm.cancelConfirm()
        vm.confirm()
        assertNull(vm.action.value.message)
        assertTrue(vm.uiState.value.snapshot!!.app.procs.any { it.proc.pid == proc.pid })
    }

    @Test
    fun forceStopCriticalAppIsRefusedWithResultText() {
        val vm = vm(PHONE)
        vm.refresh()
        vm.ask(ProcessConfirm.ForceStop(PHONE, system = true))
        vm.confirm()
        assertEquals(R.string.ext_process_refused_critical, vm.action.value.message?.res)
        // 被拒绝后进程仍在
        assertFalse(vm.uiState.value.gone)
    }

    @Test
    fun forceStopThirdPartyAppEndsAllProcesses() {
        val vm = vm()
        vm.refresh()
        vm.ask(ProcessConfirm.ForceStop(TAOBAO, system = false))
        vm.confirm()
        assertEquals(R.string.ext_process_result_force_stopped, vm.action.value.message?.res)
        assertTrue(vm.uiState.value.gone)
    }

    @Test
    fun reusedPidCannotEndAnotherGroup() {
        val vm = vm()
        vm.refresh()
        val proc = vm.uiState.value.snapshot!!.app.procs.first().proc
        vm.ask(ProcessConfirm.KillGroup(proc.pid, proc.startTimeMs + 1, proc.displayName))
        vm.confirm()
        assertEquals(R.string.ext_process_result_gone, vm.action.value.message?.res)
        assertTrue(vm.uiState.value.snapshot!!.app.procs.any { it.proc.pid == proc.pid })
    }

    @Test
    fun killGroupReportsEndedCount() {
        val vm = vm()
        vm.refresh()
        val proc = vm.uiState.value.snapshot!!.app.procs.first().proc
        vm.ask(ProcessConfirm.KillGroup(proc.pid, proc.startTimeMs, proc.displayName))
        vm.confirm()
        assertEquals(R.string.ext_process_result_group_done, vm.action.value.message?.res)
    }
}

/** 进程详情页：详情、原生进程被拒绝、进程已退出。 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProcessDetailViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun detailLoadsForNativeProcess() {
        val vm = ProcessDetailViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus(), 600)
        vm.refresh()
        val detail = vm.uiState.value.detail
        assertNotNull(detail)
        assertNull(detail!!.key)
        assertFalse(vm.uiState.value.gone)
    }

    @Test
    fun killingNativeProcessIsRefusedWithoutInternalReason() {
        val vm = ProcessDetailViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus(), 600)
        vm.refresh()
        vm.ask(ProcessConfirm.Kill(600, 0L, "surfaceflinger"))
        vm.confirm()
        assertEquals(R.string.ext_process_refused_core, vm.action.value.message?.res)
        assertTrue(vm.action.value.message!!.args.isEmpty())
    }

    @Test
    fun historyAccumulatesOnEachSuccessfulRefresh() {
        val vm = ProcessDetailViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus(), 600)
        vm.refresh()
        vm.refresh(silent = true)
        vm.refresh()
        assertEquals(3, vm.uiState.value.cpuHistory.size)
        assertEquals(3, vm.uiState.value.memHistory.size)
    }

    @Test
    fun missingProcessIsGone() {
        val vm = ProcessDetailViewModel(FakeCoreClient(FakeScenario.Ready), AppEventBus(), 987_654)
        vm.refresh()
        val state = vm.uiState.value
        assertTrue(state.gone)
        assertNull(state.detail)
        assertFalse(state.loading)
    }
}

/** 动作结果到用户提示的映射：不暴露内部原因串。 */
class ProcessActionMessageTest {
    private val done = UiMessage(R.string.ext_process_result_killed)

    private fun result(outcome: ProcessOutcome, refusal: ProcessRefusal? = null) =
        ProcessActionResult(outcome, refusal, "internal_reason")

    @Test
    fun okUsesDoneMessage() {
        assertEquals(done, processActionMessage(result(ProcessOutcome.OK), done))
    }

    @Test
    fun notFoundAndFailedHaveOwnTexts() {
        assertEquals(
            R.string.ext_process_result_gone,
            processActionMessage(result(ProcessOutcome.NOT_FOUND), done).res,
        )
        assertEquals(
            R.string.ext_process_result_failed,
            processActionMessage(result(ProcessOutcome.FAILED), done).res,
        )
    }

    @Test
    fun refusalsMapToResultTexts() {
        val expected =
            mapOf(
                ProcessRefusal.INVALID_PID to R.string.ext_process_refused_core,
                ProcessRefusal.KERNEL_THREAD to R.string.ext_process_refused_core,
                ProcessRefusal.SYSTEM_CORE to R.string.ext_process_refused_core,
                ProcessRefusal.EXTENSION_SELF to R.string.ext_process_refused_self,
                ProcessRefusal.DAEMON_SELF to R.string.ext_process_refused_self,
                ProcessRefusal.CRITICAL_APP to R.string.ext_process_refused_critical,
                ProcessRefusal.OTHER to R.string.ext_process_refused_other,
            )
        ProcessRefusal.entries.forEach { refusal ->
            val msg = processActionMessage(result(ProcessOutcome.REFUSED, refusal), done)
            assertEquals(refusal.name, expected[refusal], msg.res)
            assertTrue(msg.args.isEmpty())
        }
        // 没给原因时也不抛、不展示内部串
        assertEquals(
            R.string.ext_process_refused_other,
            processActionMessage(result(ProcessOutcome.REFUSED, null), done).res,
        )
    }
}
