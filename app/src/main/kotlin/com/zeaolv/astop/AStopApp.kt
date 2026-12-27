package com.zeaolv.astop

import android.app.Application
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.data.LanguageController
import com.zeaolv.astop.sdk.AStopCore
import com.zeaolv.astop.sdk.CoreOptions
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.ui.common.AppLogTextRenderer

/**
 * 应用入口：`onCreate` 最先初始化 core-sdk。`FAKE_CORE` 仅 debug 构建且 `astop.fakeCore=true` 时为真（使用假客户端）。
 *
 * 直接启动时只创建依赖容器，凭据加密区的界面偏好在解锁后才读取。
 */
class AStopApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // 日志文案渲染：每次取带应用内语言的资源（Android 12 上应用内语言只覆盖在 Context 上）
        val logRenderer = AppLogTextRenderer { LanguageController.wrap(this).resources }
        val options =
            if (BuildConfig.FAKE_CORE) {
                CoreOptions(
                    client = FakeCoreClient(FakeScenario.Ready),
                    logRenderer = logRenderer,
                )
            } else {
                CoreOptions(logRenderer = logRenderer)
            }
        AStopCore.init(this, options)
        container = AppContainer(this)
    }
}
