#!/usr/bin/env python3
"""Reicon -> Compose ImageVector 转换器。

做什么：
  1. 取得固定版本的 npm 包 ``reicon`` 的 tarball（命令行给路径，或按固定 URL 下载），
     并校验 npm 记录的 sha512 完整性哈希，不一致直接失败。
  2. 读取 ``icons.toml``（语义名 -> Reicon 名）。
  3. 把包内 ``package/icons/<Name>.js`` 当作**文本**解析（不执行），取出 ``F``（实心）与
     ``O``（描边）两个 SVG 模板字符串，换算成 path 数据。
  4. 生成 Kotlin 源码（每个图标一个文件 + 汇总对象 ``AStopIcons``）与许可证文本。

约束：只用 Python 标准库；输出可复现（排序稳定、无时间戳）；遇到不支持的 SVG 元素或属性
一律报错退出，不静默丢弃。

用法::

    python tools/icons/gen_icons.py [--tarball reicon-1.2.5.tgz] [--check]
"""

from __future__ import annotations

import argparse
import base64
import dataclasses
import hashlib
import hmac
import io
import re
import sys
import tarfile
import tomllib
import urllib.request
from pathlib import Path

# 固定版本信息（升级时只改这三处，见 README.md）
REICON_VERSION = "1.2.5"
REICON_TARBALL_URL = "https://registry.npmjs.org/reicon/-/reicon-1.2.5.tgz"
REICON_INTEGRITY = (
    "sha512-2I7zqhdNftyIO4FFv8Txy168gFIvy5qOO56zHlLNl1cyBmt6fy41LM8k+566epgcJN2pJd1Wk9TA+"
    "CXUZszUNA=="
)

KOTLIN_PACKAGE = "com.zeaolv.astop.designsystem.icon.generated"
ICON_CLASS_PACKAGE = "com.zeaolv.astop.designsystem.icon"

SCRIPT_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPT_DIR.parent.parent  # astop/
ICONS_TOML = SCRIPT_DIR / "icons.toml"
OUT_KOTLIN_DIR = (
    REPO_ROOT
    / "designsystem/src/main/kotlin/com/zeaolv/astop/designsystem/icon/generated"
)
OUT_LICENSE = REPO_ROOT / "designsystem/src/main/assets/licenses/reicon-LICENSE.txt"

GENERATE_COMMAND = "python tools/icons/gen_icons.py"

KOTLIN_HARD_KEYWORDS = frozenset(
    "as break class continue do else false for fun if in interface is null object package "
    "return super this throw true try typealias typeof val var when while".split()
)
# 单个 Kotlin 字符串常量在 class 文件里最多 65535 字节，留足余量。
MAX_PATH_DATA_LEN = 60000


class GenError(Exception):
    """生成过程中的可预期错误（输入不合法、校验失败、元素不支持）。"""


# 完整性校验与 tarball 读取
def verify_integrity(data: bytes, integrity: str = REICON_INTEGRITY) -> None:
    """校验 npm 风格的 ``sha512-<base64>`` 完整性哈希，不一致抛 GenError。"""
    algo, sep, expected_b64 = integrity.partition("-")
    if algo != "sha512" or not sep:
        raise GenError(f"仅支持 sha512 完整性哈希，收到：{integrity!r}")
    actual = base64.b64encode(hashlib.sha512(data).digest()).decode("ascii")
    if not hmac.compare_digest(actual, expected_b64):
        raise GenError(
            "tarball 完整性校验失败：\n"
            f"  期望 {integrity}\n"
            f"  实际 sha512-{actual}"
        )


def load_tarball(path: Path | None) -> bytes:
    """读取本地 tarball 或按固定 URL 下载，并校验完整性。"""
    if path is not None:
        data = path.read_bytes()
    else:
        print(f"下载 {REICON_TARBALL_URL}", file=sys.stderr)
        with urllib.request.urlopen(REICON_TARBALL_URL, timeout=60) as resp:  # noqa: S310
            data = resp.read()
    verify_integrity(data)
    return data


class Package:
    """只读访问 tarball 内的文件，绝不解压到磁盘，也不执行其中任何代码。"""

    def __init__(self, tar_bytes: bytes) -> None:
        self._tar = tarfile.open(fileobj=io.BytesIO(tar_bytes), mode="r:gz")
        self._names = {m.name for m in self._tar.getmembers() if m.isfile()}

    def has(self, name: str) -> bool:
        return name in self._names

    def read_text(self, name: str) -> str:
        if name not in self._names:
            raise GenError(f"包内缺少文件：{name}")
        f = self._tar.extractfile(name)
        assert f is not None
        return f.read().decode("utf-8")

    def license_files(self) -> list[str]:
        return sorted(
            n
            for n in self._names
            if re.fullmatch(r"package/(LICEN[SC]E|COPYING)[^/]*", n, re.IGNORECASE)
        )


# JS 模块（文本）解析
_TEMPLATE_RE = re.compile(r"^[ \t]*([FO])[ \t]*:[ \t]*`([^`]*)`", re.MULTILINE)
_CREATE_ICON_RE = re.compile(r"createIcon\(\s*'([A-Za-z0-9]+)'")


def parse_icon_module(js_text: str, expected_name: str) -> dict[str, str]:
    """从 JS 模块文本中取出 ``F`` / ``O`` 模板字符串。

    只做文本匹配；模板里出现 ``${`` 或反斜杠视为动态内容，报错。
    """
    m = _CREATE_ICON_RE.search(js_text)
    if not m or m.group(1) != expected_name:
        raise GenError(f"{expected_name}：未找到 createIcon('{expected_name}', ...)")
    result: dict[str, str] = {}
    for variant, body in _TEMPLATE_RE.findall(js_text):
        if variant in result:
            raise GenError(f"{expected_name}：重复的 {variant} 模板")
        if "${" in body or "\\" in body:
            raise GenError(f"{expected_name}：{variant} 模板含动态内容或转义，不支持")
        result[variant] = body
    if not result:
        raise GenError(f"{expected_name}：没有解析到 F / O 模板")
    return result


# SVG 片段解析与换算
@dataclasses.dataclass(frozen=True)
class Shape:
    """一个可直接 addPath 的形状。颜色一律是占位，由 Icon(tint) 着色。"""

    d: str
    fill: bool
    stroke: bool
    fill_rule: str = "nonzero"  # nonzero | evenodd
    stroke_width: float = 1.0
    stroke_cap: str = "butt"  # butt | round | square
    stroke_join: str = "miter"  # miter | round | bevel
    stroke_miter: float = 4.0
    opacity: float = 1.0


_TAG_RE = re.compile(r"<[^<>]*>")
_OPEN_TAG_RE = re.compile(
    r'<\s*([A-Za-z][A-Za-z0-9]*)((?:\s+[A-Za-z][\w:-]*\s*=\s*"[^"]*")*)\s*(/?)\s*>'
)
_CLOSE_TAG_RE = re.compile(r"<\s*/\s*([A-Za-z][A-Za-z0-9]*)\s*>")
_ATTR_RE = re.compile(r'([A-Za-z][\w:-]*)\s*=\s*"([^"]*)"')

_PAINT_ATTRS = frozenset(
    {
        "fill",
        "fill-rule",
        "stroke",
        "stroke-width",
        "stroke-linecap",
        "stroke-linejoin",
        "stroke-miterlimit",
        "opacity",
    }
)
# clip-rule 只在 <clipPath> 内生效；本转换器不支持 clipPath，单独出现时无视觉效果，忽略。
_IGNORED_ATTRS = frozenset({"clip-rule"})
_GEOMETRY_ATTRS: dict[str, frozenset[str]] = {
    "path": frozenset({"d"}),
    "line": frozenset({"x1", "y1", "x2", "y2"}),
    "circle": frozenset({"cx", "cy", "r"}),
    "ellipse": frozenset({"cx", "cy", "rx", "ry"}),
    "rect": frozenset({"x", "y", "width", "height", "rx", "ry"}),
    "polyline": frozenset({"points"}),
    "polygon": frozenset({"points"}),
}
_PATH_DATA_RE = re.compile(r"[MmLlHhVvCcSsQqTtAaZz0-9eE.,\s+\-]+")


def fmt(v: float) -> str:
    """数字格式化：最多 4 位小数，去掉尾随 0 与负零。"""
    s = f"{v:.4f}".rstrip("0").rstrip(".")
    return "0" if s in ("", "-0") else s


def _num(name: str, attrs: dict[str, str], key: str, default: float | None = None) -> float:
    raw = attrs.get(key)
    if raw is None:
        if default is None:
            raise GenError(f"<{name}> 缺少属性 {key}")
        return default
    try:
        return float(raw)
    except ValueError:
        raise GenError(f"<{name}> 属性 {key} 不是数字：{raw!r}") from None


def _points(name: str, raw: str) -> list[tuple[float, float]]:
    try:
        nums = [float(t) for t in re.split(r"[\s,]+", raw.strip()) if t]
    except ValueError:
        raise GenError(f"<{name}> 的 points 含非数字：{raw!r}") from None
    if len(nums) < 4 or len(nums) % 2:
        raise GenError(f"<{name}> 的 points 数量不合法：{raw!r}")
    return list(zip(nums[0::2], nums[1::2]))


def geometry_to_path_data(name: str, attrs: dict[str, str]) -> str:
    """把基本形状换算成 path 的 ``d`` 字符串（path 原样规范化空白）。"""
    if name == "path":
        d = attrs.get("d")
        if d is None or not d.strip():
            raise GenError("<path> 缺少 d")
        if not _PATH_DATA_RE.fullmatch(d):
            raise GenError(f"<path> 的 d 含不支持的字符：{d[:60]!r}")
        return re.sub(r"\s+", " ", d.strip())

    if name == "line":
        x1, y1 = _num(name, attrs, "x1", 0.0), _num(name, attrs, "y1", 0.0)
        x2, y2 = _num(name, attrs, "x2", 0.0), _num(name, attrs, "y2", 0.0)
        return f"M{fmt(x1)} {fmt(y1)}L{fmt(x2)} {fmt(y2)}"

    if name in ("polyline", "polygon"):
        pts = _points(name, attrs.get("points", ""))
        d = "M" + "L".join(f"{fmt(x)} {fmt(y)}" for x, y in pts)
        return d + ("Z" if name == "polygon" else "")

    if name in ("circle", "ellipse"):
        cx, cy = _num(name, attrs, "cx", 0.0), _num(name, attrs, "cy", 0.0)
        if name == "circle":
            rx = ry = _num(name, attrs, "r")
        else:
            rx, ry = _num(name, attrs, "rx"), _num(name, attrs, "ry")
        if rx <= 0 or ry <= 0:
            raise GenError(f"<{name}> 半径必须为正")
        # 两段半圆弧拼成整圆 / 整椭圆。
        return (
            f"M{fmt(cx - rx)} {fmt(cy)}"
            f"A{fmt(rx)} {fmt(ry)} 0 1 0 {fmt(cx + rx)} {fmt(cy)}"
            f"A{fmt(rx)} {fmt(ry)} 0 1 0 {fmt(cx - rx)} {fmt(cy)}Z"
        )

    if name == "rect":
        x, y = _num(name, attrs, "x", 0.0), _num(name, attrs, "y", 0.0)
        w, h = _num(name, attrs, "width"), _num(name, attrs, "height")
        if w <= 0 or h <= 0:
            raise GenError("<rect> 宽高必须为正")
        has_rx, has_ry = "rx" in attrs, "ry" in attrs
        rx = _num(name, attrs, "rx", 0.0)
        ry = _num(name, attrs, "ry", 0.0)
        if has_rx and not has_ry:
            ry = rx
        elif has_ry and not has_rx:
            rx = ry
        rx, ry = min(rx, w / 2), min(ry, h / 2)
        if rx <= 0 or ry <= 0:
            return f"M{fmt(x)} {fmt(y)}H{fmt(x + w)}V{fmt(y + h)}H{fmt(x)}Z"
        a = f"A{fmt(rx)} {fmt(ry)} 0 0 1 "
        return (
            f"M{fmt(x + rx)} {fmt(y)}"
            f"H{fmt(x + w - rx)}{a}{fmt(x + w)} {fmt(y + ry)}"
            f"V{fmt(y + h - ry)}{a}{fmt(x + w - rx)} {fmt(y + h)}"
            f"H{fmt(x + rx)}{a}{fmt(x)} {fmt(y + h - ry)}"
            f"V{fmt(y + ry)}{a}{fmt(x + rx)} {fmt(y)}Z"
        )

    raise GenError(f"不支持的元素：<{name}>")


def _paint(name: str, attrs: dict[str, str]) -> dict[str, object]:
    """解析画笔属性。SVG 根节点 fill="none"，所以缺省 fill 为无填充（与 Reicon 渲染一致）。"""
    fill_raw = attrs.get("fill", "none")
    if fill_raw not in ("none", "currentColor"):
        raise GenError(f"<{name}> 不支持的 fill：{fill_raw!r}（只支持 none / currentColor）")
    stroke_raw = attrs.get("stroke", "none")
    if stroke_raw not in ("none", "currentColor"):
        raise GenError(f"<{name}> 不支持的 stroke：{stroke_raw!r}（只支持 none / currentColor）")
    fill, stroke = fill_raw == "currentColor", stroke_raw == "currentColor"
    if not fill and not stroke:
        raise GenError(f"<{name}> 既无填充也无描边，会是不可见元素")

    fill_rule = attrs.get("fill-rule", "nonzero")
    if fill_rule not in ("nonzero", "evenodd"):
        raise GenError(f"<{name}> 不支持的 fill-rule：{fill_rule!r}")
    cap = attrs.get("stroke-linecap", "butt")
    if cap not in ("butt", "round", "square"):
        raise GenError(f"<{name}> 不支持的 stroke-linecap：{cap!r}")
    join = attrs.get("stroke-linejoin", "miter")
    if join not in ("miter", "round", "bevel"):
        raise GenError(f"<{name}> 不支持的 stroke-linejoin：{join!r}")

    stroke_width = _num(name, attrs, "stroke-width", 1.0)
    miter = _num(name, attrs, "stroke-miterlimit", 4.0)
    opacity = _num(name, attrs, "opacity", 1.0)
    if stroke_width < 0 or miter < 1 or not 0.0 <= opacity <= 1.0:
        raise GenError(f"<{name}> 的 stroke-width / stroke-miterlimit / opacity 超出范围")
    return {
        "fill": fill,
        "stroke": stroke,
        "fill_rule": fill_rule,
        "stroke_width": stroke_width,
        "stroke_cap": cap,
        "stroke_join": join,
        "stroke_miter": miter,
        "opacity": opacity,
    }


def parse_svg_fragment(markup: str) -> list[Shape]:
    """把 SVG 内部片段（无 ``<svg>`` 根）解析为 Shape 列表。遇到不支持内容直接报错。"""
    shapes: list[Shape] = []
    pos = 0
    for tm in _TAG_RE.finditer(markup):
        if markup[pos : tm.start()].strip():
            raise GenError(f"标签之间出现文本：{markup[pos : tm.start()].strip()[:40]!r}")
        pos = tm.end()
        tag = tm.group(0)

        close = _CLOSE_TAG_RE.fullmatch(tag)
        if close:
            if close.group(1) not in _GEOMETRY_ATTRS:
                raise GenError(f"不支持的元素：</{close.group(1)}>")
            continue

        op = _OPEN_TAG_RE.fullmatch(tag)
        if not op:
            raise GenError(f"无法解析的标签：{tag[:80]!r}")
        name = op.group(1)
        if name not in _GEOMETRY_ATTRS:
            raise GenError(f"不支持的元素：<{name}>")

        attrs: dict[str, str] = {}
        for key, value in _ATTR_RE.findall(op.group(2)):
            if key in attrs:
                raise GenError(f"<{name}> 重复属性：{key}")
            attrs[key] = value
        allowed = _GEOMETRY_ATTRS[name] | _PAINT_ATTRS | _IGNORED_ATTRS
        unknown = sorted(set(attrs) - allowed)
        if unknown:
            raise GenError(f"<{name}> 含不支持的属性：{', '.join(unknown)}")

        d = geometry_to_path_data(name, attrs)
        shapes.append(Shape(d=d, **_paint(name, attrs)))  # type: ignore[arg-type]
    if markup[pos:].strip():
        raise GenError(f"末尾出现文本：{markup[pos:].strip()[:40]!r}")
    if not shapes:
        raise GenError("SVG 片段里没有任何形状")
    for s in shapes:
        if len(s.d) > MAX_PATH_DATA_LEN:
            raise GenError("path 数据过长，超出 Kotlin 字符串常量上限")
    return shapes


# Kotlin 代码生成
_CAP = {"butt": "Butt", "round": "Round", "square": "Square"}
_JOIN = {"miter": "Miter", "round": "Round", "bevel": "Bevel"}


def kotlin_ident_suffix(semantic: str) -> str:
    return semantic[0].upper() + semantic[1:]


def _float(v: float) -> str:
    s = fmt(v)
    return (s if "." in s else s + ".0") + "f"


def _chunk_string(s: str, width: int = 64) -> list[str]:
    """把长字符串在空白或命令字母处切成多段，便于在 100 列内用 + 拼接。"""
    chunks: list[str] = []
    cur = ""
    for token in re.findall(r"[MmLlHhVvCcSsQqTtAaZz][^MmLlHhVvCcSsQqTtAaZz]*", s) or [s]:
        if cur and len(cur) + len(token) > width:
            chunks.append(cur)
            cur = ""
        cur += token
    if cur:
        chunks.append(cur)
    return chunks


def kotlin_add_path(shape: Shape, indent: str) -> str:
    chunks = _chunk_string(shape.d)
    if len(chunks) == 1:
        data = f'"{chunks[0]}"'
    else:
        joined = (' +\n' + indent + "            ").join(f'"{c}"' for c in chunks)
        data = joined
    lines = [
        f"{indent}.addPath(",
        f"{indent}    pathData = PathParser().parsePathString({data}).toNodes(),",
    ]
    if shape.fill_rule == "evenodd":
        lines.append(f"{indent}    pathFillType = PathFillType.EvenOdd,")
    if shape.fill:
        lines.append(f"{indent}    fill = SolidColor(Color.Black),")
        if shape.opacity != 1.0:
            lines.append(f"{indent}    fillAlpha = {_float(shape.opacity)},")
    if shape.stroke:
        lines.append(f"{indent}    stroke = SolidColor(Color.Black),")
        if shape.opacity != 1.0:
            lines.append(f"{indent}    strokeAlpha = {_float(shape.opacity)},")
        lines.append(f"{indent}    strokeLineWidth = {_float(shape.stroke_width)},")
        lines.append(f"{indent}    strokeLineCap = StrokeCap.{_CAP[shape.stroke_cap]},")
        lines.append(f"{indent}    strokeLineJoin = StrokeJoin.{_JOIN[shape.stroke_join]},")
        if shape.stroke_miter != 4.0:
            lines.append(f"{indent}    strokeLineMiter = {_float(shape.stroke_miter)},")
    lines.append(f"{indent})")
    return "\n".join(lines)


def file_header(reicon_name: str | None = None) -> str:
    lines = [
        "// 自动生成，勿手改。",
        f"// 来源：reicon {REICON_VERSION}（MIT），完整性 {REICON_INTEGRITY}",
        f"// 生成命令：{GENERATE_COMMAND}",
    ]
    if reicon_name:
        lines.append(f"// Reicon 图标：{reicon_name}")
    return "\n".join(lines) + "\n"


def generate_icon_file(semantic: str, reicon_name: str, variants: dict[str, str]) -> str:
    """生成单个语义图标的 Kotlin 文件（Outline 与 Filled 两个构建函数）。"""
    suffix = kotlin_ident_suffix(semantic)
    # 与 reicon 的 createIcon 行为一致：缺某个变体时回退到另一个。
    outline_markup = variants.get("O") or variants["F"]
    filled_markup = variants.get("F") or variants["O"]

    def builder(kind: str, markup: str) -> str:
        shapes = parse_svg_fragment(markup)
        body = "\n".join(kotlin_add_path(s, "        ") for s in shapes)
        return (
            f"internal fun build{suffix}{kind}(): ImageVector =\n"
            f"    ImageVector.Builder(\n"
            f'        name = "{semantic}.{kind.lower()}",\n'
            f"        defaultWidth = 24.dp,\n"
            f"        defaultHeight = 24.dp,\n"
            f"        viewportWidth = 24f,\n"
            f"        viewportHeight = 24f,\n"
            f"    )\n"
            f"{body}\n"
            f"        .build()\n"
        )

    imports = [
        "androidx.compose.ui.graphics.Color",
        "androidx.compose.ui.graphics.PathFillType",
        "androidx.compose.ui.graphics.SolidColor",
        "androidx.compose.ui.graphics.StrokeCap",
        "androidx.compose.ui.graphics.StrokeJoin",
        "androidx.compose.ui.graphics.vector.ImageVector",
        "androidx.compose.ui.graphics.vector.PathParser",
        "androidx.compose.ui.unit.dp",
    ]
    out = file_header(reicon_name)
    out += f"\npackage {KOTLIN_PACKAGE}\n\n"
    out += "\n".join(f"import {i}" for i in imports) + "\n\n"
    out += builder("Outline", outline_markup) + "\n" + builder("Filled", filled_markup)
    return out


def generate_icons_object(entries: list[tuple[str, str]]) -> str:
    """生成汇总对象 AStopIcons（entries 已按语义名排序）。"""
    out = file_header()
    out += f"\npackage {KOTLIN_PACKAGE}\n\n"
    out += f"import {ICON_CLASS_PACKAGE}.AStopIcon\n\n"
    out += "/** 语义图标汇总：`AStopIcons.<语义名>.outline / .filled`。语义名见 tools/icons/icons.toml。 */\n"
    out += "object AStopIcons {\n"
    blocks = []
    for semantic, reicon_name in entries:
        s = kotlin_ident_suffix(semantic)
        blocks.append(
            f"    /** Reicon：{reicon_name} */\n"
            f"    val {semantic}: AStopIcon =\n"
            f'        AStopIcon("{semantic}", ::build{s}Outline, ::build{s}Filled)\n'
        )
    out += "\n".join(blocks)
    out += "}\n"
    return out


MIT_TEMPLATE = """MIT License

Copyright (c) {holder}

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
"""


def build_license_text(pkg: Package) -> str:
    """优先使用包内 LICENSE 文件；没有则按 package.json 的 author 与 license 字段写标准 MIT。"""
    import json

    meta = json.loads(pkg.read_text("package/package.json"))
    if meta.get("license") != "MIT":
        raise GenError(f"reicon 的 license 字段不是 MIT：{meta.get('license')!r}，请人工复核")
    header = (
        f"Reicon {REICON_VERSION}（npm 包 reicon）\n"
        "https://reicon.dev  /  https://www.npmjs.com/package/reicon\n"
        "本文件随 AStop 分发，涵盖由 Reicon 图标转换得到的 ImageVector 源码。\n\n"
    )
    files = pkg.license_files()
    if files:
        return header + pkg.read_text(files[0]).rstrip() + "\n"
    author = meta.get("author")
    if isinstance(author, dict):
        holder = author.get("name", "").strip()
    else:
        holder = str(author or "").split("<")[0].strip()
    if not holder:
        raise GenError("包内既无 LICENSE 文件，package.json 也没有 author，无法确定版权方")
    note = (
        "说明：reicon 的 npm 包内没有 LICENSE 文件，package.json 声明 license 为 MIT；\n"
        f"下列标准 MIT 文本的版权方取自 package.json 的 author 字段（{holder}）。\n\n"
    )
    return header + note + MIT_TEMPLATE.format(holder=holder)


# 对照表与主流程
_SEMANTIC_RE = re.compile(r"[a-z][A-Za-z0-9]*")
_REICON_RE = re.compile(r"[A-Za-z0-9]+")


def load_mapping(path: Path) -> dict[str, str]:
    with path.open("rb") as f:
        data = tomllib.load(f)
    icons = data.get("icons")
    if not isinstance(icons, dict) or not icons:
        raise GenError(f"{path.name}：缺少非空的 [icons] 表")
    mapping: dict[str, str] = {}
    for semantic, reicon_name in icons.items():
        if not _SEMANTIC_RE.fullmatch(semantic) or semantic in KOTLIN_HARD_KEYWORDS:
            raise GenError(f"语义名不合法（需 lowerCamelCase 且不是 Kotlin 关键字）：{semantic!r}")
        if not isinstance(reicon_name, str) or not _REICON_RE.fullmatch(reicon_name):
            raise GenError(f"{semantic} 的 Reicon 名不合法：{reicon_name!r}")
        mapping[semantic] = reicon_name
    return mapping


def generate_all(pkg: Package, mapping: dict[str, str]) -> dict[Path, str]:
    """返回 {输出路径: 内容}。"""
    outputs: dict[Path, str] = {}
    entries: list[tuple[str, str]] = []
    for semantic in sorted(mapping):
        reicon_name = mapping[semantic]
        member = f"package/icons/{reicon_name}.js"
        if not pkg.has(member):
            raise GenError(f"{semantic}：Reicon 包里没有图标 {reicon_name}")
        try:
            variants = parse_icon_module(pkg.read_text(member), reicon_name)
            text = generate_icon_file(semantic, reicon_name, variants)
        except GenError as e:
            raise GenError(f"{semantic}（Reicon {reicon_name}）：{e}") from None
        outputs[OUT_KOTLIN_DIR / f"Icon{kotlin_ident_suffix(semantic)}.kt"] = text
        entries.append((semantic, reicon_name))
    outputs[OUT_KOTLIN_DIR / "AStopIcons.kt"] = generate_icons_object(entries)
    outputs[OUT_LICENSE] = build_license_text(pkg)
    return outputs


def write_outputs(outputs: dict[Path, str], check_only: bool) -> bool:
    """写入（或仅比对）输出；返回是否与磁盘一致。目录内多余的旧 .kt 一并删除。"""
    in_sync = True
    for path, text in sorted(outputs.items()):
        # 统一 LF，保证跨平台可复现。
        current = path.read_bytes().decode("utf-8") if path.exists() else None
        if current != text:
            in_sync = False
            if not check_only:
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(text.encode("utf-8"))
    if OUT_KOTLIN_DIR.exists():
        for stale in sorted(OUT_KOTLIN_DIR.glob("*.kt")):
            if stale not in outputs:
                in_sync = False
                if not check_only:
                    stale.unlink()
    return in_sync


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Reicon -> Compose ImageVector 转换器")
    parser.add_argument("tarball", nargs="?", type=Path, help="本地 reicon tgz；省略则下载固定版本")
    parser.add_argument("--tarball", dest="tarball_opt", type=Path, help="同位置参数")
    parser.add_argument("--check", action="store_true", help="只比对，不写文件；有差异时退出码 1")
    args = parser.parse_args(argv)
    try:
        pkg = Package(load_tarball(args.tarball_opt or args.tarball))
        outputs = generate_all(pkg, load_mapping(ICONS_TOML))
        in_sync = write_outputs(outputs, check_only=args.check)
    except GenError as e:
        print(f"错误：{e}", file=sys.stderr)
        return 1
    if args.check:
        print("生成物与磁盘一致" if in_sync else "生成物与磁盘不一致，请重新生成", file=sys.stderr)
        return 0 if in_sync else 1
    print(f"已生成 {len(outputs) - 2} 个图标 + AStopIcons + 许可证", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
