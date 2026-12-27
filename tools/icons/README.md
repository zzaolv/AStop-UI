# Reicon 图标转换工具

把 npm 包 [`reicon`](https://www.npmjs.com/package/reicon)（MIT）中用到的图标转换为 Compose
`ImageVector` 源码，提交到 `:designsystem`。官方没有 Android / Compose 制品，
所以在构建之外用脚本生成，生成物进版本库。

## 文件

| 文件 | 作用 |
|---|---|
| `gen_icons.py` | 转换脚本（Python 3.11+，只用标准库） |
| `icons.toml` | 语义名 → Reicon 名对照表（页面只用语义名） |
| `test_gen_icons.py` | 单元测试（离线） |

生成物：

- `designsystem/src/main/kotlin/com/zeaolv/astop/designsystem/icon/generated/`：每个语义图标一个
  `Icon<Name>.kt`（`build<Name>Outline()` / `build<Name>Filled()`），加汇总对象 `AStopIcons.kt`。
- `designsystem/src/main/assets/licenses/reicon-LICENSE.txt`：Reicon 的 MIT 声明，供开源许可页展示。

使用：`AStopIcons.overview.outline`、`AStopIcons.overview.filled`（默认 Outline，选中与激活用
Filled）。颜色是黑色占位，由 `Icon(tint = …)` 着色。

## 用法

在 `astop/` 目录下：

```bash
# 使用本地已下载的 tarball
python tools/icons/gen_icons.py path/to/reicon-1.2.5.tgz

# 或不带参数：从 npm 下载固定版本
python tools/icons/gen_icons.py

# 只比对生成物与磁盘是否一致（CI 可用），有差异退出码为 1
python tools/icons/gen_icons.py --check path/to/reicon-1.2.5.tgz

# 单元测试
python -m unittest discover -s tools/icons
```

脚本会：

1. 校验 tarball 的 sha512 完整性哈希（与脚本里的 `REICON_INTEGRITY` 比对，不一致直接失败）；
2. 把包里的 `icons/<Name>.js` **当文本**读取，用正则取出 `F`（Filled）与 `O`（Outline）两个
   SVG 模板，不执行任何包内代码；
3. 解析 SVG：支持 `path`、`line`、`circle`、`ellipse`、`rect`（含圆角）、`polyline`、`polygon`，
   属性支持 `fill`（`none` / `currentColor`）、`stroke`、`stroke-width`、`stroke-linecap`、
   `stroke-linejoin`、`stroke-miterlimit`、`fill-rule`、`opacity`；`clip-rule` 在 `clipPath`
   之外无作用，忽略。**遇到其他元素（`g`、`defs`、`clipPath` 等）或属性（`transform` 等）直接报错**，
   不会静默丢弃——换一个 Reicon 图标，或扩展脚本；
4. 输出可复现：按语义名排序，无时间戳，统一 LF；目录里不再需要的旧文件会被删除。

> 约定：Reicon 的 SVG 根节点是 `fill="none"`，所以没有 `fill` 属性的元素按"无填充"处理，与官方渲染一致。
> 元素级 `opacity` 近似为填充与描边的同一透明度。

## 增删图标

编辑 `icons.toml` 的 `[icons]` 表：`语义名 = "Reicon 名"`。语义名需为 lowerCamelCase 且不能是 Kotlin
关键字；Reicon 名取自包内 `index.d.ts` 的导出名（可到 <https://reicon.dev/icons> 查看外观）。
重新运行脚本，整体提交生成物。写错名字会让生成失败。

## 升级 Reicon 流程

1. 查询新版本：`npm view reicon version dist.integrity dist.tarball`（或访问 registry.npmjs.org）。
2. 修改 `gen_icons.py` 顶部的 `REICON_VERSION`、`REICON_TARBALL_URL`、`REICON_INTEGRITY`。
3. 下载 tarball，运行脚本重新生成；若有图标因新增不支持的元素而报错，按提示处理。
4. 运行单元测试，编译 `:designsystem`，目视检查图标库。
5. 整体提交（脚本、对照表、生成物、许可证文本一起）。

## 许可

Reicon 为 MIT 许可。包内没有 LICENSE 文件时，脚本按 `package.json` 的 `author` 字段写入标准 MIT 文本并注明来源；
App 的开源许可页需列出 Reicon。
