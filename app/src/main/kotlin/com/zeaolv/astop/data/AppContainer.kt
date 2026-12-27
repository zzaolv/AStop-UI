package com.zeaolv.astop.data

import android.app.Application
import androidx.compose.runtime.staticCompositionLocalOf
import com.zeaolv.astop.sdk.AStopCore
import com.zeaolv.astop.sdk.CoreClient
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** 跨页面的一次性事件（例如任何页面遇到 `LicenseRequired` 都跳转授权页）。 */
sealed interface AppEvent {
    data object OpenLicense : AppEvent

    /** 从新版本提醒进入更新页。 */
    data object OpenUpdates : AppEvent
}

/** 事件总线：ViewModel 只发事件，导航由根层处理。 */
class AppEventBus {
    private val flow =
        MutableSharedFlow<AppEvent>(
            extraBufferCapacity = 8,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    val events: SharedFlow<AppEvent> = flow.asSharedFlow()

    fun emit(event: AppEvent) {
        flow.tryEmit(event)
    }
}

/** 手写的依赖容器（不用 DI 框架）；ViewModel 构造函数接收 [CoreClient] 等依赖，测试可直接传 `FakeCoreClient`。 */
class AppContainer(
    app: Application,
    val client: CoreClient = AStopCore.client,
    val clock: Clock = Clock.systemUTC(),
) {
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val bus = AppEventBus()
    val announcements = Announcements(app)
    val updateChecks = UpdateChecks(client.updates, clock)
    val appearance: AppearanceStore = DataStoreAppearanceStore(app, scope)
    val appListDisk = AppListDiskStore(app)
    val appInfo: AppInfoSource = PackageAppInfo(app, appListDisk)
    val language = LanguageController(app)
    val viewPrefs: ViewPrefs = ViewPrefs.create(app)
    val cache: PageSnapshotCache =
        PageSnapshotCache().also { it.attachLifecycleInvalidation(client, scope) }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("LocalAppContainer 未提供") }
