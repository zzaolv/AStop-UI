"""gen_icons.py 的单元测试。

运行：``python -m unittest discover -s tools/icons``（在 astop/ 目录下）。
测试全部离线，不依赖 reicon 的 tarball，用内存里造的小包验证。
"""

from __future__ import annotations

import base64
import hashlib
import io
import sys
import tarfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import gen_icons as g  # noqa: E402


def make_package(files: dict[str, str]) -> g.Package:
    """用内存数据造一个 tgz 并包装成 Package。"""
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w:gz") as tf:
        for name, text in sorted(files.items()):
            raw = text.encode("utf-8")
            info = tarfile.TarInfo(name)
            info.size = len(raw)
            info.mtime = 0
            tf.addfile(info, io.BytesIO(raw))
    return g.Package(buf.getvalue())


def js_module(name: str, f: str | None, o: str | None) -> str:
    parts = []
    if f is not None:
        parts.append(f"  F: `{f}`")
    if o is not None:
        parts.append(f"  O: `{o}`")
    return f"const {name} = createIcon('{name}', {{\n" + ",\n".join(parts) + "\n});\n"


class ShapeConversionTest(unittest.TestCase):
    def test_line(self) -> None:
        d = g.geometry_to_path_data("line", {"x1": "1", "y1": "2.5", "x2": "3", "y2": "4"})
        self.assertEqual(d, "M1 2.5L3 4")

    def test_polyline_and_polygon(self) -> None:
        self.assertEqual(
            g.geometry_to_path_data("polyline", {"points": "1,2 3 4 5,6"}), "M1 2L3 4L5 6"
        )
        self.assertEqual(
            g.geometry_to_path_data("polygon", {"points": "0 0 4 0 4 4"}), "M0 0L4 0L4 4Z"
        )

    def test_circle(self) -> None:
        d = g.geometry_to_path_data("circle", {"cx": "12", "cy": "12", "r": "3"})
        self.assertEqual(d, "M9 12A3 3 0 1 0 15 12A3 3 0 1 0 9 12Z")

    def test_ellipse(self) -> None:
        d = g.geometry_to_path_data("ellipse", {"cx": "10", "cy": "5", "rx": "4", "ry": "2"})
        self.assertEqual(d, "M6 5A4 2 0 1 0 14 5A4 2 0 1 0 6 5Z")

    def test_rect_plain(self) -> None:
        d = g.geometry_to_path_data("rect", {"x": "1", "y": "2", "width": "10", "height": "6"})
        self.assertEqual(d, "M1 2H11V8H1Z")

    def test_rect_rounded_single_radius_applies_to_both(self) -> None:
        d = g.geometry_to_path_data(
            "rect", {"x": "0", "y": "0", "width": "10", "height": "10", "rx": "2"}
        )
        self.assertEqual(
            d,
            "M2 0H8A2 2 0 0 1 10 2V8A2 2 0 0 1 8 10H2A2 2 0 0 1 0 8V2A2 2 0 0 1 2 0Z",
        )

    def test_rect_radius_clamped_to_half_size(self) -> None:
        d = g.geometry_to_path_data(
            "rect", {"x": "0", "y": "0", "width": "4", "height": "4", "rx": "99"}
        )
        self.assertTrue(d.startswith("M2 0H2A2 2 0 0 1 4 2"))

    def test_path_whitespace_normalised(self) -> None:
        d = g.geometry_to_path_data("path", {"d": " M 1\n2   L 3 4 "})
        self.assertEqual(d, "M 1 2 L 3 4")

    def test_path_rejects_garbage_characters(self) -> None:
        with self.assertRaises(g.GenError):
            g.geometry_to_path_data("path", {"d": "M 1 2 <script>"})

    def test_fmt(self) -> None:
        self.assertEqual(g.fmt(1.0), "1")
        self.assertEqual(g.fmt(0.30000000004), "0.3")
        self.assertEqual(g.fmt(-0.00001), "0")
        self.assertEqual(g.fmt(2.12346), "2.1235")


class AttributeParsingTest(unittest.TestCase):
    def test_filled_path_defaults(self) -> None:
        (s,) = g.parse_svg_fragment('<path d="M0 0L1 1Z" fill="currentColor"></path>')
        self.assertTrue(s.fill)
        self.assertFalse(s.stroke)
        self.assertEqual(s.fill_rule, "nonzero")
        self.assertEqual(s.opacity, 1.0)

    def test_stroke_attributes_and_self_closing(self) -> None:
        (s,) = g.parse_svg_fragment(
            '<path d="M0 0L1 1" stroke="currentColor" stroke-width="1.5" '
            'stroke-linecap="round" stroke-linejoin="bevel" stroke-miterlimit="10"/>'
        )
        self.assertFalse(s.fill)  # 根节点 fill="none"，缺省即无填充
        self.assertTrue(s.stroke)
        self.assertEqual(
            (s.stroke_width, s.stroke_cap, s.stroke_join, s.stroke_miter),
            (1.5, "round", "bevel", 10.0),
        )

    def test_stroke_width_defaults_to_one(self) -> None:
        (s,) = g.parse_svg_fragment('<line x1="0" y1="0" x2="1" y2="1" stroke="currentColor"/>')
        self.assertEqual(s.stroke_width, 1.0)

    def test_evenodd_and_opacity(self) -> None:
        (s,) = g.parse_svg_fragment(
            '<path d="M0 0L1 1Z" fill="currentColor" fill-rule="evenodd" '
            'clip-rule="evenodd" opacity="0.4"></path>'
        )
        self.assertEqual(s.fill_rule, "evenodd")
        self.assertAlmostEqual(s.opacity, 0.4)

    def test_multiple_shapes_keep_order(self) -> None:
        shapes = g.parse_svg_fragment(
            '<circle cx="5" cy="5" r="1" fill="currentColor"></circle>'
            '<rect x="0" y="0" width="2" height="2" stroke="currentColor"></rect>'
        )
        self.assertEqual(len(shapes), 2)
        self.assertTrue(shapes[0].fill and not shapes[0].stroke)
        self.assertTrue(shapes[1].stroke and not shapes[1].fill)

    def test_unsupported_element_fails(self) -> None:
        for markup in (
            '<g><path d="M0 0L1 1" stroke="currentColor"/></g>',
            "<defs></defs>",
            '<text x="0" y="0">a</text>',
        ):
            with self.subTest(markup=markup), self.assertRaises(g.GenError):
                g.parse_svg_fragment(markup)

    def test_unsupported_attribute_fails(self) -> None:
        with self.assertRaisesRegex(g.GenError, "transform"):
            g.parse_svg_fragment(
                '<path d="M0 0L1 1" fill="currentColor" transform="rotate(5)"></path>'
            )

    def test_unsupported_paint_value_fails(self) -> None:
        with self.assertRaises(g.GenError):
            g.parse_svg_fragment('<path d="M0 0L1 1" fill="#ff0000"></path>')
        with self.assertRaises(g.GenError):
            g.parse_svg_fragment('<path d="M0 0L1 1" stroke="red"></path>')

    def test_invisible_shape_fails(self) -> None:
        with self.assertRaises(g.GenError):
            g.parse_svg_fragment('<path d="M0 0L1 1"></path>')

    def test_stray_text_fails(self) -> None:
        with self.assertRaises(g.GenError):
            g.parse_svg_fragment('hello<path d="M0 0L1 1" fill="currentColor"></path>')

    def test_empty_fragment_fails(self) -> None:
        with self.assertRaises(g.GenError):
            g.parse_svg_fragment("   ")


class JsModuleParsingTest(unittest.TestCase):
    def test_extracts_both_variants_as_text(self) -> None:
        js = js_module("Demo", '<path d="M0 0" fill="currentColor"></path>', '<line x1="0"/>')
        v = g.parse_icon_module(js, "Demo")
        self.assertEqual(set(v), {"F", "O"})
        self.assertIn("path", v["F"])

    def test_single_variant(self) -> None:
        v = g.parse_icon_module(js_module("Demo", None, "<line/>"), "Demo")
        self.assertEqual(set(v), {"O"})

    def test_name_mismatch_fails(self) -> None:
        with self.assertRaises(g.GenError):
            g.parse_icon_module(js_module("Other", "<a/>", "<b/>"), "Demo")

    def test_dynamic_template_fails(self) -> None:
        js = "const Demo = createIcon('Demo', {\n  F: `<path d=\"${x}\"/>`\n});"
        with self.assertRaises(g.GenError):
            g.parse_icon_module(js, "Demo")


class IntegrityTest(unittest.TestCase):
    def test_matching_hash_passes(self) -> None:
        data = b"hello"
        integrity = "sha512-" + base64.b64encode(hashlib.sha512(data).digest()).decode()
        g.verify_integrity(data, integrity)

    def test_mismatch_fails(self) -> None:
        with self.assertRaises(g.GenError):
            g.verify_integrity(b"hello", g.REICON_INTEGRITY)

    def test_unsupported_algorithm_fails(self) -> None:
        with self.assertRaises(g.GenError):
            g.verify_integrity(b"hello", "sha1-abc")


class GenerationTest(unittest.TestCase):
    def setUp(self) -> None:
        pkg_json = '{"name":"reicon","license":"MIT","author":{"name":"Someone"}}'
        self.files = {
            "package/package.json": pkg_json,
            "package/icons/Alpha.js": js_module(
                "Alpha",
                '<path d="M0 0L4 4Z" fill="currentColor" fill-rule="evenodd"></path>',
                '<path d="M1 1L3 3" stroke="currentColor" stroke-width="1.5" '
                'stroke-linecap="round" stroke-linejoin="round"/>',
            ),
            "package/icons/Beta.js": js_module(
                "Beta", None, '<circle cx="12" cy="12" r="5" stroke="currentColor"/>'
            ),
        }
        self.mapping = {"zeta": "Beta", "alpha": "Alpha"}

    def test_output_is_reproducible_and_sorted(self) -> None:
        a = g.generate_all(make_package(self.files), self.mapping)
        b = g.generate_all(make_package(self.files), dict(reversed(list(self.mapping.items()))))
        self.assertEqual(a, b)
        text = a[g.OUT_KOTLIN_DIR / "AStopIcons.kt"]
        self.assertLess(text.index("val alpha"), text.index("val zeta"))

    def test_generated_content(self) -> None:
        out = g.generate_all(make_package(self.files), self.mapping)
        alpha = out[g.OUT_KOTLIN_DIR / "IconAlpha.kt"]
        self.assertIn("自动生成，勿手改", alpha)
        self.assertIn(g.REICON_VERSION, alpha)
        self.assertIn(g.REICON_INTEGRITY, alpha)
        self.assertIn("internal fun buildAlphaOutline()", alpha)
        self.assertIn("internal fun buildAlphaFilled()", alpha)
        self.assertIn("PathFillType.EvenOdd", alpha)
        self.assertIn("StrokeCap.Round", alpha)
        # 缺 F 变体时回退到 O，Filled 也要生成
        zeta = out[g.OUT_KOTLIN_DIR / "IconZeta.kt"]
        self.assertIn("buildZetaFilled", zeta)
        self.assertNotIn("\r", alpha)

    def test_no_timestamp_in_output(self) -> None:
        out = g.generate_all(make_package(self.files), self.mapping)
        for text in out.values():
            self.assertNotRegex(text, r"20\d\d-\d\d-\d\d")

    def test_missing_icon_fails(self) -> None:
        with self.assertRaisesRegex(g.GenError, "Nope"):
            g.generate_all(make_package(self.files), {"x": "Nope"})

    def test_unsupported_element_error_names_the_icon(self) -> None:
        files = dict(self.files)
        files["package/icons/Bad.js"] = js_module("Bad", "<g></g>", "<g></g>")
        with self.assertRaisesRegex(g.GenError, "bad"):
            g.generate_all(make_package(files), {"bad": "Bad"})

    def test_license_falls_back_to_standard_mit(self) -> None:
        text = g.build_license_text(make_package(self.files))
        self.assertIn("MIT License", text)
        self.assertIn("Someone", text)
        self.assertIn("package.json", text)

    def test_license_prefers_package_file(self) -> None:
        files = dict(self.files)
        files["package/LICENSE"] = "Custom license text\n"
        self.assertIn("Custom license text", g.build_license_text(make_package(files)))

    def test_non_mit_license_fails(self) -> None:
        files = dict(self.files)
        files["package/package.json"] = '{"license":"GPL-3.0","author":{"name":"x"}}'
        with self.assertRaises(g.GenError):
            g.build_license_text(make_package(files))


class MappingTest(unittest.TestCase):
    def test_real_mapping_is_valid(self) -> None:
        mapping = g.load_mapping(g.ICONS_TOML)
        self.assertGreaterEqual(len(mapping), 60)
        self.assertLessEqual(len(mapping), 120)
        self.assertEqual(len(set(mapping.values())), len(mapping), "Reicon 名不应重复")

    def test_keyword_semantic_name_rejected(self) -> None:
        tmp = Path(__file__).with_name("_tmp_bad.toml")
        tmp.write_text('[icons]\nobject = "Home"\n', encoding="utf-8")
        try:
            with self.assertRaises(g.GenError):
                g.load_mapping(tmp)
        finally:
            tmp.unlink()


if __name__ == "__main__":
    unittest.main()
