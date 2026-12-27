# AStop

AStop 2 的开源 UI App，Apache-2.0。冻结、授权等核心能力由二进制依赖 core-sdk 提供（源码不在本仓库）。

## 模块

| 模块 | 内容 |
|---|---|
| `app/` | 页面与导航 |
| `designsystem/` | 设计令牌、组件、主题 |

## 构建

- 本地联调：`../astop-core` 存在时，自动以复合构建引用其 `:sdk`。可用 `-Pastop.useLocalCore=false` 关闭。
- 否则从 Maven 目录按固定版本获取 core-sdk，地址默认 `https://zzaolv.github.io/astop-core-dist/maven/`，可用 `-Pastop.coreMavenUrl=...` 覆盖。

```bash
./gradlew spotlessCheck :app:lint :app:assembleDebug
```

release 构建需要提供 `ASTOP_KEYSTORE_PATH`、`ASTOP_KEYSTORE_PASSWORD`、`ASTOP_KEY_ALIAS`、`ASTOP_KEY_PASSWORD`（Gradle 属性或环境变量），缺失时构建失败；只要未签名包时加 `-Pastop.unsignedRelease=true`。

## 参与开发

- 不需要 core-sdk 源码。debug 构建加 `-Pastop.fakeCore=true` 时使用假数据，可以直接查看界面。
- 向 `main` 提 PR，提交前先运行上面的命令和 `./gradlew :app:testDebugUnitTest`。CI 通过后以 squash 合并，每次 CI 都附带 debug APK。

## 版本号

采用 CalVer：`YY.MM.DD+提交短哈希.变更数`，如 `26.12.24+a1b2c3d.7`。日期取提交时间的 UTC 日期，月和日不补零；末尾数字是与上次正式发布之间的提交数。版本由 `tools/version.sh` 按当前提交计算，不在源码里填写。正式包由维护者签名后发布在 Releases，标签由发布流程创建。

## 许可

Apache License 2.0，见 `LICENSE` 与 `NOTICE`。
