"""Tests for scripts/badges.py: the figures are read right and the badge addresses are built right.

Standard library only: `python3 -m unittest discover -s scripts/tests`. Nothing here goes online.
"""

import importlib.util
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
_spec = importlib.util.spec_from_file_location("badges", ROOT / "scripts" / "badges.py")
assert _spec and _spec.loader
badges = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(badges)

LLVM_COV = """\
Filename        Regions  Missed Regions  Cover  Functions  Missed Functions  Executed  Lines  Missed Lines  Cover
src/tags/write.rs   231   39   83.12%   38   10   73.68%   182   18   90.11%   0   0   -
TOTAL              4459  177   96.03%  526   37   92.97%  3365  108   96.79%   0   0   -
"""


class Figures(unittest.TestCase):
    def test_the_version_is_the_release_number_of_gradle_properties(self):
        self.assertEqual("12.34", badges.version("# a comment\ntiggidy.version=12.34\norg.gradle.x=1\n"))

    def test_a_version_that_is_not_two_numbers_is_not_read(self):
        self.assertIsNone(badges.version("tiggidy.version=10\n"))
        self.assertIsNone(badges.version("tiggidy.version=1.2.3\n"))

    def test_rust_coverage_is_the_total_rows_line_share_rounded_down(self):
        self.assertEqual("96", badges.rust_lines(LLVM_COV))

    def test_rust_coverage_without_a_total_row_is_not_read(self):
        self.assertIsNone(badges.rust_lines("error: could not compile\n"))

    def test_kotlin_coverage_is_kovers_line_share_rounded_down(self):
        self.assertEqual("98", badges.kotlin_lines("application line coverage: 98.9559%\n"))

    def test_kotlin_coverage_from_a_failed_build_is_not_read(self):
        self.assertIsNone(badges.kotlin_lines("BUILD FAILED in 2s\n"))


class Badges(unittest.TestCase):
    FACTS = {"version": "1", "rust": "96", "kotlin": "98"}

    def test_the_rows_carry_the_measured_figures(self):
        rows = badges.rows(self.FACTS)
        self.assertIn(("coverage", "coverage", "Rust 96% · Kotlin 98%"), rows["facts"])
        self.assertIn(("version", "release", "1"), rows["facts"])

    def test_neither_the_cost_nor_the_tokens_are_a_badge(self):
        # owner, 2026-12-29: the README shows nothing of what the AI cost
        self.assertEqual(
            ["built-with", "code", "decisions"],
            [file for file, _, _ in badges.rows(self.FACTS)["origin"]],
        )
        # and the script does not read the usage records for a badge any more
        self.assertFalse(hasattr(badges, "ai_figures"))

    def test_no_two_badges_share_a_file_name(self):
        names = [f"{row}-{file}" for row, items in badges.rows(self.FACTS).items() for file, _, _ in items]
        self.assertEqual(len(names), len(set(names)))

    def test_a_row_is_one_rainbow_each_badge_starting_where_the_last_ended(self):
        spans = badges.spans(5)
        self.assertEqual(badges.HUE_START, spans[0][0])
        self.assertAlmostEqual(badges.HUE_END, spans[-1][1])
        for (_, end), (start, _) in zip(spans, spans[1:]):
            self.assertAlmostEqual(end, start)

    def test_the_address_escapes_dashes_and_encodes_the_rest(self):
        link = badges.url("license", "GPL-3.0", 30.0, -10.0)
        self.assertTrue(link.startswith("https://shieldcn.dev/badge/license-GPL--3.0-"))
        self.assertIn("font=jetbrains-mono", link)
        self.assertIn(f"gradient={badges.hex_at(30.0)}%2C{badges.hex_at(-10.0)}%2C90", link)
        self.assertIn("Rust%2096%25", badges.url("coverage", "Rust 96%", 0.0, 1.0))

    def test_the_value_path_gets_an_outline(self):
        svg = b'<svg><path fill="#fff" fill-opacity=".8" d="M0"/><path fill="#fff" d="M1"/></svg>'
        bold = badges.bold_value(svg, "x").decode()
        self.assertIn('<path fill="#fff" stroke="#fff" stroke-width="0.8"', bold)
        self.assertIn('d="M1"', bold)

    def test_an_svg_without_exactly_one_value_path_stops_the_script(self):
        with self.assertRaises(SystemExit):
            badges.bold_value(b"<svg></svg>", "x")


if __name__ == "__main__":
    unittest.main()
