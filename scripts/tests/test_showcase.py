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

    def test_a_ring_lies_on_every_cut_between_two_panels(self) -> None:
        width = showcase.PANEL[0]
        rings = showcase.ring_plan(4)
        for border in (width, 2 * width, 3 * width):
            crossing = [r for r in rings if r[0] - r[2] < border < r[0] + r[2]]
            self.assertTrue(crossing, border)

    def test_rings_on_neighbouring_cuts_stand_at_different_heights(self) -> None:
        heights = [y for _, y, _, _ in showcase.ring_plan(4)[1:-1]]
        for one, next_one in zip(heights, heights[1:]):
            self.assertNotEqual(one, next_one)

    SHOT = (1080, 2400)

    def test_an_upright_phone_is_as_wide_at_every_height(self) -> None:
        self.assertEqual((0, 100), showcase.tilted_span((100, 300), 0, 150))

    def test_a_phone_turned_one_way_leans_right_at_the_bottom_and_the_other_way_left(self) -> None:
        up = showcase.tilted_span((100, 300), 10, 30)
        down = showcase.tilted_span((100, 300), 10, 290)
        self.assertGreater(down[1], up[1])
        up = showcase.tilted_span((100, 300), -10, 30)
        down = showcase.tilted_span((100, 300), -10, 290)
        self.assertLess(down[0], up[0])

    def test_the_tilted_phones_lie_over_the_second_ones_lower_corners(self) -> None:
        width, height = showcase.PANEL
        first, second, third = showcase.PANELS[:3]
        left, right = showcase.span(second, self.SHOT, height)
        self.assertGreater(showcase.span(first, self.SHOT, height)[1] - width, left + 100)
        # The third one only with its corner: its lyrics begin near its left edge.
        self.assertLess(showcase.span(third, self.SHOT, height)[0] + width, right - 10)

    def test_the_top_of_the_second_screen_stays_free(self) -> None:
        # Down to the end of the list's progress card, some 800 px below the phone's top.
        width = showcase.PANEL[0]
        first, second, third = showcase.PANELS[:3]
        for y in (showcase.PHONE_TOP + 40, showcase.PHONE_TOP + 800):
            left, right = showcase.span(second, self.SHOT, y)
            self.assertLess(showcase.span(first, self.SHOT, y)[1] - width, left + 60, y)
            self.assertGreater(showcase.span(third, self.SHOT, y)[0] + width, right - 60, y)

    def test_the_third_screens_lyrics_stay_in_their_panel(self) -> None:
        # The cut may take the phone's edge and the card's padding (some 80 px), not the lines,
        # which end some 1100 px below the phone's top.
        third = showcase.PANELS[2]
        self.assertGreater(showcase.span(third, self.SHOT, showcase.PHONE_TOP + 1100)[0], -65)

    def test_every_panel_names_a_screenshot_that_exists(self) -> None:
        for panel in showcase.PANELS:
            self.assertTrue((showcase.SHOTS / panel.shot).is_file(), panel.shot)


if __name__ == "__main__":
    unittest.main()
