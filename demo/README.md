# AStop Demo

一个独立的 Kotlin + Android View 示例，包名为 `dev.example.astopdemo`。只需这个目录就能构建，无需 AStop 主工程、私有核心源码或 Git 历史。

## 直接运行

准备 JDK 21、Android SDK Platform 37.2 和 Android 12（API 31）及以上的设备或模拟器。首次构建需要联网下载 Gradle 和依赖。

用 Android Studio 打开包含本说明的 `demo/` 目录，等待 Gradle 同步，选择 `app` 运行。启动 Debug 包后，首页会显示「模拟数据」、`READY` 和已冻结的应用数量。无需 root、LSPosed 或登录。

在命令行中，先进入 `demo/` 目录。确保 `ANDROID_HOME` 指向 Android SDK，或在本目录的 `local.properties` 中设置 `sdk.dir`。

```bash
./gradlew :app:assembleDebug
# 已连接设备或启动模拟器时，可直接安装
./gradlew :app:installDebug
```

Windows PowerShell 使用 `.\gradlew.bat :app:assembleDebug` 和 `.\gradlew.bat :app:installDebug`。安装后打开 **AStop Demo**。APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 读懂示例

| 文件 | 可以看到什么 |
|---|---|
| [Demo.kt](app/src/main/kotlin/dev/example/astopdemo/Demo.kt) | `DemoApp` 初始化 `AStopCore`。`MainActivity` 在页面可见时订阅 `setup.state` 和 `status.overview`。 |
| [CoreExamples.kt](app/src/main/kotlin/dev/example/astopdemo/CoreExamples.kt) | `runSetupStep` 处理引导，`activate` 处理激活结果，`loadPage` 分页读取应用，`saveMode` 修改一项冻结策略。 |
| [测试](app/src/test/kotlin/dev/example/astopdemo/) | 运行 `./gradlew :app:testDebugUnitTest`，检查首页启动、分页、配置写入和不同模拟状态。 |

Debug 使用 `FakeCoreClient(FakeScenario.Ready)`。在 [Demo.kt](app/src/main/kotlin/dev/example/astopdemo/Demo.kt) 中把 `FakeScenario.Ready` 换成 `FakeScenario.NoRoot` 或 `FakeScenario.Degraded`，重新运行即可观察状态变化。

Release 使用真实客户端，需要自行签名。首页只读，申请权限、部署和配置写入等示例函数不会自动执行。接入真实设备时，请先阅读[真机引导](https://github.com/zzaolv/astop-core-dist#真机引导)，再将操作绑定到用户确认后的按钮事件。

## 选择 SDK 来源

默认由 [app/build.gradle.kts](app/build.gradle.kts) 从公开 Maven 仓库获取 `core-sdk`，无需手工下载。要验证本地 AAR，可从 [SDK 接入指南](https://github.com/zzaolv/astop-core-dist#使用本地-aar) 下载并校验，创建 `app/libs/`，放入以下文件。

```text
app/libs/core-sdk-26.12.26+2aac4ac.4.aar
```

重新同步后，构建脚本会优先使用与 `coreVersion` 同名的本地包，并补齐它的依赖。移走该文件即可恢复 Maven。两种接入方式都保留相同的 Debug 模拟行为。升级本地 AAR 时，按对应版本的 POM 更新依赖清单。

示例源码使用 [Apache-2.0](https://github.com/zzaolv/AStop-UI/blob/main/LICENSE)。[core-sdk 二进制许可](https://github.com/zzaolv/astop-core-dist/blob/main/LICENSE) 单独适用，请勿提交或单独分发 AAR。
