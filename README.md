# AStop-UI

AStop 2 的 Android 客户端。用 Kotlin 和 Jetpack Compose 实现应用管理、冻结策略、运行概览、授权与扩展等页面。`app/` 负责页面和导航，`designsystem/` 提供主题、组件和设计令牌。

| 你想做什么 | 从哪里开始 |
|---|---|
| 在没有 root 的设备上改界面 | [用模拟数据运行](#用模拟数据运行) |
| 独立编译一个接入 SDK 的第三方 APK | [打开 demo 工程](demo/) |
| 找到某个页面实际调用的接口 | [从界面找到接口](#从界面找到接口) |
| 用自己的包名和签名开发 APK | [第三方 APK 接入](#第三方-apk-接入) |
| 查看 SDK 的方法、状态和错误处理 | [core-sdk 接口速查](https://github.com/zzaolv/astop-core-dist#接口速查) |

## 用模拟数据运行

准备 Git、JDK 21 和 Android SDK Platform 37.2。用 Git 克隆项目，[版本脚本](tools/version.sh) 会读取提交记录。最低运行版本为 Android 12（API 31）。

```bash
git clone https://github.com/zzaolv/AStop-UI.git
cd AStop-UI
./gradlew -Pastop.useLocalCore=false -Pastop.fakeCore=true :app:assembleDebug
```

[初始化代码](app/src/main/kotlin/com/zeaolv/astop/AStopApp.kt) 在这个 Debug 包中使用 `FakeCoreClient(FakeScenario.Ready)`。可以用预置数据查看界面，无需配置 root、LSPosed 或真实账号。首次构建仍需下载 SDK。APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

在 Windows PowerShell 中给带点的 Gradle 参数加引号。

```powershell
.\gradlew.bat "-Pastop.useLocalCore=false" "-Pastop.fakeCore=true" :app:assembleDebug
```

| 构建方式 | 使用的核心 |
|---|---|
| `./gradlew :app:assembleDebug` | 若同级有 `../astop-core` 源码工程，自动联调其中的 `:sdk`。否则从 Maven 解析固定版本。 |
| `./gradlew -Pastop.useLocalCore=false :app:assembleDebug` | 固定用 Maven，连接真实核心。CI 使用这一路径。 |
| 额外传 `-Pastop.fakeCore=true` | 仅在 Debug 中切换为模拟客户端。这个开关不改变依赖来源。 |

SDK 版本由 [`coreSdk`](gradle/libs.versions.toml) 指定，仓库地址见 [settings.gradle.kts](settings.gradle.kts)。可用 `-Pastop.coreMavenUrl=...` 覆盖地址。

## 从界面找到接口

[`AStopApp`](app/src/main/kotlin/com/zeaolv/astop/AStopApp.kt) 在 `Application.onCreate()` 中初始化 SDK。[`AppContainer`](app/src/main/kotlin/com/zeaolv/astop/data/AppContainer.kt) 把 `AStopCore.client` 传给 ViewModel。改页面时沿着对应的 `CoreClient` 属性就能找到数据来源，测试时可以直接传入模拟客户端。

| 页面或操作 | 关键调用 | 参考实现 |
|---|---|---|
| 部署引导 | `setup.state` 决定下一步，用户点击后再请求相应权限 | [SetupViewModel](app/src/main/kotlin/com/zeaolv/astop/ui/setup/SetupViewModel.kt) |
| 首页概览 | `status.overview` 提供应用计数和引擎状态 | [OverviewViewModel](app/src/main/kotlin/com/zeaolv/astop/ui/overview/OverviewViewModel.kt) |
| 应用列表 | `apps.list()` 按游标读取下一页 | [AppConfigListViewModel](app/src/main/kotlin/com/zeaolv/astop/ui/apps/AppConfigListViewModel.kt) |
| 单应用策略 | 用 `AppKey` 定位应用，`apps.setConfig()` 只写改动字段 | [AppDetailViewModel](app/src/main/kotlin/com/zeaolv/astop/ui/apps/AppDetailViewModel.kt) |
| 全局策略 | `freezer.settings` 读取配置，`freezer.update()` 提交补丁 | [SettingsViewModels](app/src/main/kotlin/com/zeaolv/astop/ui/settings/SettingsViewModels.kt) |
| 授权与备份 | `license.activate()` 激活，`backup.export()` 导出本地配置 | [LicenseViewModels](app/src/main/kotlin/com/zeaolv/astop/ui/license/LicenseViewModels.kt) |
| 扩展管理 | `extensions.installed` 观察已安装扩展 | [ExtensionsViewModel](app/src/main/kotlin/com/zeaolv/astop/ui/extensions/ExtensionsViewModel.kt) |

## 第三方 APK 接入

想先跑通一个最小工程，可以直接用 Android Studio 打开 [`demo/`](demo/)，选择 `app` 运行。也可以在仓库根目录执行 `./gradlew -p demo :app:assembleDebug`。Demo 自带 Gradle Wrapper，可单独复制，默认用模拟数据展示部署状态和冻结数量。

自己写界面时，在 Android 应用的基础模块引入 `com.zeaolv.astop:core-sdk` 即可。无需依赖本仓库的 `app` 或 `designsystem` 模块。SDK 在你的应用内提供 Kotlin 接口，第三方 APK 使用自己的 `applicationId`、应用名和签名。

1. [通过 Maven 接入](https://github.com/zzaolv/astop-core-dist#快速接入)，或[直接使用本地 AAR](https://github.com/zzaolv/astop-core-dist#使用本地-aar) 并补齐依赖。两种方式选一种。
2. [运行最小示例](https://github.com/zzaolv/astop-core-dist#运行示例)，先用模拟数据确认能收到状态，再接入[真机引导](https://github.com/zzaolv/astop-core-dist#真机引导)和授权流程。
3. [检查发布包](https://github.com/zzaolv/astop-core-dist#发布检查)。同一设备只能有一个控制方。`client.updates.isOfficialBuild` 为 `false` 时，由开发者提供自己的 APK 更新渠道。

## 参与开发

```bash
./gradlew -Pastop.useLocalCore=false spotlessCheck :designsystem:lint :app:lint
./gradlew -Pastop.useLocalCore=false :designsystem:testDebugUnitTest :app:testDebugUnitTest :app:verifyRoborazziDebug :app:assembleDebug
```

向 `main` 提交 PR，检查通过后以 squash 合并。[CI](https://github.com/zzaolv/AStop-UI/actions/workflows/ci.yml) 在成功打包后提供 `astop-debug-apk` 构建产物，保留 14 天。

## 签名与版本

- `./gradlew :app:assembleRelease` 从 Gradle 属性或环境变量读取 `ASTOP_KEYSTORE_PATH`、`ASTOP_KEYSTORE_PASSWORD`、`ASTOP_KEY_ALIAS`、`ASTOP_KEY_PASSWORD`。签名配置不完整时构建失败。
- 未配置签名时，可用 `./gradlew -Pastop.unsignedRelease=true :app:assembleRelease` 生成 `app-release-unsigned.apk`，签名后才能安装。
- 版本由 [tools/version.sh](tools/version.sh) 按当前提交计算。例如 `26.12.24+a1b2c3d.7` 由 UTC 日期、提交短哈希和上次发布后的提交数构成。月、日不补零。正式包由维护者签名后发布在 [Releases](https://github.com/zzaolv/AStop-UI/releases)，标签由发布流程创建。

## 许可

UI 源码采用 Apache-2.0，见 [LICENSE](LICENSE) 与 [NOTICE](NOTICE)。守护进程、探针和授权等能力由闭源的 core-sdk 提供。将 SDK 集成到自己的 APK 前，请阅读 [core-sdk 二进制许可](https://github.com/zzaolv/astop-core-dist/blob/main/LICENSE)。
