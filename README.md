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

release 构建需要提供 `ASTOP_KEYSTORE_PATH`、`ASTOP_KEYSTORE_PASSWORD`、`ASTOP_KEY_ALIAS`、`ASTOP_KEY_PASSWORD`（Gradle 属性或环境变量），缺失时构建失败。

## 版本号

采用 CalVer：`YY.MM.DD+提交短哈希.变更数`，如 `26.12.24+a1b2c3d.7`。日期取提交日期，月和日不补零；末尾数字是与上次正式发布之间的提交数。版本由 `tools/version.sh` 按当前提交计算，不在源码里填写。发布时先提交，再打标签：

```bash
git tag "v$(sh tools/version.sh | cut -d' ' -f1)"
```

## 许可

Apache License 2.0，见 `LICENSE` 与 `NOTICE`。
