"""Tests for scripts/showcase.py: the layout arithmetic; the drawing itself is looked at.

Standard library only: the script imports its drawing library where it draws.
"""

import importlib.util
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
_spec = importlib.util.spec_from_file_location("showcase", ROOT / "scripts" / "showcase.py")
assert _spec and _spec.loader
showcase = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(showcase)


class WrapTest(unittest.TestCase):
    def measure(self, text: str) -> float:
        return len(text) * 10.0

    def test_words_fill_a_line_up_to_the_width(self) -> None:
        self.assertEqual(
            ["one two", "three"], showcase.wrap("one two three", 80, self.measure)
        )

    def test_a_word_wider_than_the_line_stands_alone(self) -> None:
        self.assertEqual(
            ["a", "extraordinarily", "b"], showcase.wrap("a extraordinarily b", 40, self.measure)
        )

    def test_no_text_is_no_line(self) -> None:
        self.assertEqual([], showcase.wrap("", 80, self.measure))


class LayoutTest(unittest.TestCase):
    def test_a_screenshot_keeps_its_proportions(self) -> None:
        self.assertEqual((540, 1200), showcase.fit((540, 10**6), (1080, 2400)))
        self.assertEqual((450, 1000), showcase.fit((540, 1000), (1080, 2400)))

    def test_the_phone_stands_at_the_same_height_under_a_short_text(self) -> None:
        left, top, right, bottom = showcase.phone_box(300)
        self.assertEqual(showcase.PHONE_TOP, top)
        self.assertEqual(showcase.PANEL[0], left + right)
        self.assertGreater(bottom, showcase.PANEL[1])

    def test_a_long_text_pushes_the_phone_down(self) -> None:
        self.assertEqual(700 + showcase.MARGIN, showcase.phone_box(700)[1])

    def test_every_panel_names_a_screenshot_that_exists(self) -> None:
        for panel in showcase.PANELS:
            self.assertTrue((showcase.SHOTS / panel.shot).is_file(), panel.shot)


if __name__ == "__main__":
    unittest.main()
