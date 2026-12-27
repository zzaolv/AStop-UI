package com.zeaolv.astop.data

import com.zeaolv.astop.sdk.AppFilter
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppSummary
import com.zeaolv.astop.sdk.AppsApi
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreStatus
import com.zeaolv.astop.sdk.ExtensionInfo
import com.zeaolv.astop.sdk.ExtensionState
import com.zeaolv.astop.sdk.ExtensionsApi
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.FreezeMode
import com.zeaolv.astop.sdk.HealthLevel
import com.zeaolv.astop.sdk.Page
import com.zeaolv.astop.sdk.ProcessExtApi
import com.zeaolv.astop.sdk.ProcessList
import com.zeaolv.astop.sdk.ProcessQuery
import com.zeaolv.astop.sdk.StatusApi
import com.zeaolv.astop.ui.MainDispatcherRule
import com.zeaolv.astop.ui.apps.AppConfigListViewModel
import com.zeaolv.astop.ui.apps.AppDetailViewModel
import com.zeaolv.astop.ui.ext.memory.MemoryHomeViewModel
import com.zeaolv.astop.ui.ext.memory.MemorySettingsViewModel
import com.zeaolv.astop.ui.ext.process.ProcessHomeViewModel
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 页面快照缓存单元测试：验证 SWR 秒显、短新鲜窗口、写操作失效与守护进程 / 扩展状态变更失效。 */
@OptIn(ExperimentalCoroutinesApi::class)
class PageSnapshotCacheTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun configListSkipsFetchWithinFreshWindowAndRefreshesAfterTtl() {
        var now = 10_000L
        val cache = PageSnapshotCache(nowMs = { now })
        val base = FakeCoreClient(FakeScenario.Ready)
        val listCalls = AtomicInteger(0)
        val wrappedApps =
            object : AppsApi by base.apps {
                override suspend fun list(
                    filter: AppFilter,
                    cursor: String?,
                    limit: Int,
                ): Page<AppSummary> {
                    listCalls.incrementAndGet()
                    return base.apps.list(filter, cursor, limit)
                }
            }
        val client =
            object : CoreClient by base {
                override val apps: AppsApi = wrappedApps
            }

        val first = AppConfigListViewModel(client, AppEventBus(), cache = cache)
        val initialCalls = listCalls.get()
        assertTrue(initialCalls > 0)
        assertTrue(first.uiState.value.apps.isNotEmpty())
        assertFalse(first.uiState.value.loading)

        // 新鲜窗口内重进：0ms 秒显缓存，不重复全量拉取
        now += PageSnapshotCache.CONFIG_FRESH_MS - 100L
        val second = AppConfigListViewModel(client, AppEventBus(), cache = cache)
        assertEquals(initialCalls, listCalls.get())
        assertEquals(first.uiState.value.apps.size, second.uiState.value.apps.size)
        assertFalse(second.uiState.value.loading)

        // 超过新鲜窗口：仍立即有缓存数据，同时触发静默刷新
        now += 500L
        val third = AppConfigListViewModel(client, AppEventBus(), cache = cache)
        assertTrue(listCalls.get() > initialCalls)
        assertEquals(first.uiState.value.apps.size, third.uiState.value.apps.size)
    }

    @Test
    fun appDetailWriteInvalidatesAppConfigListCache() {
        val now = 20_000L
        val cache = PageSnapshotCache(nowMs = { now })
        val fake = FakeCoreClient(FakeScenario.Ready)
        AppConfigListViewModel(fake, AppEventBus(), cache = cache)
        assertNotNull(cache.appConfigList)

        val detailVm =
            AppDetailViewModel(fake, AppEventBus(), AppKey(0, "com.taobao.taobao"), cache = cache)
        detailVm.setMode(FreezeMode.EXEMPT)
        assertNull(cache.appConfigList)
    }

    @Test
    fun realtimeProcessHomeSeedsFromCacheImmediately() {
        val cache = PageSnapshotCache()
        val base = FakeCoreClient(FakeScenario.Ready)
        val rpcCalls = AtomicInteger(0)
        val wrappedProcess =
            object : ProcessExtApi by base.extensions.process {
                override suspend fun list(query: ProcessQuery): ProcessList {
                    rpcCalls.incrementAndGet()
                    return base.extensions.process.list(query)
                }
            }
        val wrappedExt =
            object : ExtensionsApi by base.extensions {
                override val process: ProcessExtApi = wrappedProcess
            }
        val client =
            object : CoreClient by base {
                override val extensions: ExtensionsApi = wrappedExt
            }

        val first = ProcessHomeViewModel(client, AppEventBus(), cache)
        first.refresh()
        assertEquals(1, rpcCalls.get())
        assertNotNull(cache.processHome)

        // 重新进入实时页：无需等待新一次 RPC 即可直接展示上次快照
        val second = ProcessHomeViewModel(client, AppEventBus(), cache)
        assertNotNull(second.uiState.value.list)
        assertFalse(second.uiState.value.loading)
        assertEquals(1, rpcCalls.get())
    }

    @Test
    fun memorySettingsFreshWindowAndSaveUpdate() = runTest {
        var now = 50_000L
        val cache = PageSnapshotCache(nowMs = { now })
        val fake = FakeCoreClient(FakeScenario.Ready)
        fake.extensions.install("memory").collect {}
        fake.extensions.enable("memory")

        val home = MemoryHomeViewModel(fake, AppEventBus(), cache)
        assertNotNull(home.uiState.value.status)
        assertNotNull(cache.memoryStatus)

        val settings = MemorySettingsViewModel(fake, AppEventBus(), cache)
        assertNotNull(settings.uiState.value.saved)
        assertNotNull(cache.memorySettings)

        // 保存后刷新内存设置缓存并使首页状态缓存失效
        settings.editButler { it.copy(runtimeThresholdSec = 120) }
        settings.save()
        assertEquals(120, cache.memorySettings?.value?.settings?.butler?.runtimeThresholdSec)
        assertNull(cache.memoryStatus)

        // 新鲜窗口内重开设置页立即复用最新缓存
        now += 1_000L
        val reopened = MemorySettingsViewModel(fake, AppEventBus(), cache)
        assertEquals(120, reopened.uiState.value.draft.butler.runtimeThresholdSec)
        assertFalse(reopened.uiState.value.loading)
    }

    @Test
    fun lifecycleInvalidationClearsOnDaemonDownAndExtensionStateChange() = runTest {
        val base = FakeCoreClient(FakeScenario.Ready)
        val initialCore = base.status.core.value
        val coreFlow = MutableStateFlow(initialCore)
        val extFlow =
            MutableStateFlow(
                listOf(
                    ExtensionInfo(
                        id = "x.memory",
                        version = "1.0",
                        state = ExtensionState.RUNNING,
                        entitled = true,
                        protocolVersion = 1,
                    ),
                    ExtensionInfo(
                        id = "x.process",
                        version = "1.0",
                        state = ExtensionState.RUNNING,
                        entitled = true,
                        protocolVersion = 1,
                    ),
                )
            )
        val wrappedStatus =
            object : StatusApi by base.status {
                override val core: StateFlow<CoreStatus> = coreFlow
            }
        val wrappedExt =
            object : ExtensionsApi by base.extensions {
                override val installed: StateFlow<List<ExtensionInfo>> = extFlow
            }
        val client =
            object : CoreClient by base {
                override val status: StatusApi = wrappedStatus
                override val extensions: ExtensionsApi = wrappedExt
            }

        val cache = PageSnapshotCache()
        val watcherScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())
        cache.attachLifecycleInvalidation(client, watcherScope)
        // 先让监听协程记录初始基线状态，之后的变化才会被视为切换
        testScheduler.advanceUntilIdle()

        // 填充内存与进程缓存
        base.extensions.install("memory").collect {}
        base.extensions.enable("memory")
        cache.putMemoryStatus(base.extensions.memory.status())
        cache.putProcessHome(base.extensions.process.list(ProcessQuery()))
        assertNotNull(cache.memoryStatus)
        assertNotNull(cache.processHome)

        // 仅停用 memory 扩展：精准失效 memory，保留 process
        extFlow.value =
            extFlow.value.map {
                if (it.id == "x.memory") it.copy(state = ExtensionState.INSTALLED) else it
            }
        testScheduler.advanceUntilIdle()
        assertNull(cache.memoryStatus)
        assertNotNull(cache.processHome)

        // 守护进程断开：清空全部缓存
        cache.putMemoryStatus(base.extensions.memory.status())
        coreFlow.value =
            initialCore.copy(daemon = initialCore.daemon.copy(level = HealthLevel.DOWN))
        testScheduler.advanceUntilIdle()
        assertNull(cache.memoryStatus)
        assertNull(cache.processHome)
        watcherScope.cancel()
    }
}
