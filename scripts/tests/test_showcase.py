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


SQUARE = "M0,0 L10,0 L10,10 L0,10 Z"


class IconPathTest(unittest.TestCase):
    def test_a_path_of_lines_is_its_corners(self) -> None:
        self.assertEqual(
            [[(0, 0), (10, 0), (10, 10), (0, 10)]], showcase.parse_path(SQUARE)
        )

    def test_every_subpath_of_a_path_stands_alone(self) -> None:
        self.assertEqual(2, len(showcase.parse_path(SQUARE + " M20,20 L30,20 L30,30 Z")))

    def test_a_curve_is_cut_into_pieces_that_end_where_it_ends(self) -> None:
        (path,) = showcase.parse_path("M0,0 C0,10 10,10 10,0 Z")
        self.assertGreater(len(path), 8)
        self.assertEqual((10, 0), path[-1])
        self.assertTrue(all(y >= 0 for _, y in path))

    def test_a_command_the_script_does_not_know_is_an_error(self) -> None:
        for d in ("M0,0 Q5,5 10,0 Z", "M0,0 l10,0 l0,10 Z", "M0,0 A5,5 0 0 1 10,0 Z"):
            with self.assertRaises(ValueError, msg=d):
                showcase.parse_path(d)

    def test_numbers_that_do_not_fit_a_command_are_an_error(self) -> None:
        with self.assertRaises(ValueError):
            showcase.parse_path("M0,0 L10 Z")


class IconFileTest(unittest.TestCase):
    def test_the_icon_file_is_read_as_it_is_drawn(self) -> None:
        art = showcase.read_icon(showcase.ICON_SVG.read_text(encoding="utf-8"))
        self.assertEqual((18, 18, 72, 72), art.view)
        self.assertEqual(16, art.radius)
        self.assertEqual(2, len(art.layers))
        ground, sign = art.layers
        self.assertEqual(1, len(ground.paths))
        self.assertEqual(6, len(sign.paths))
        self.assertEqual("#5B4AB8", sign.stops[0][1].upper())
        self.assertEqual("#FF7A66", sign.stops[-1][1].upper())

    def test_a_file_with_another_fill_rule_is_an_error(self) -> None:
        svg = showcase.ICON_SVG.read_text(encoding="utf-8").replace("nonzero", "evenodd")
        with self.assertRaises(ValueError):
            showcase.read_icon(svg)

    def test_a_fill_that_is_no_known_gradient_is_an_error(self) -> None:
        svg = showcase.ICON_SVG.read_text(encoding="utf-8").replace("url(#sign)", "red")
        with self.assertRaises(ValueError):
            showcase.read_icon(svg)

    def test_a_file_without_the_mask_is_an_error(self) -> None:
        with self.assertRaises(ValueError):
            showcase.read_icon('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1 1"/>')


def inside(polygon, x: float, y: float) -> bool:
    """Whether (x, y) lies in the polygon (ray to the right, crossing count)."""
    crossings = 0
    for (x0, y0), (x1, y1) in zip(polygon, polygon[1:] + polygon[:1]):
        if (y0 > y) != (y1 > y) and x < x0 + (y - y0) * (x1 - x0) / (y1 - y0):
            crossings += 1
    return crossings % 2 == 1


class IconColourTest(unittest.TestCase):
    """What the drawing paints, asked without a drawing library (the icon's own file)."""

    art = showcase.read_icon(showcase.ICON_SVG.read_text(encoding="utf-8"))

    def colour(self, layer: int, x: float, y: float) -> tuple[int, int, int]:
        return showcase._gradient_colour(self.art.layers[layer], x, y)

    def test_the_ground_is_pale_at_both_ends_and_in_the_middle(self) -> None:
        for point in ((18, 18), (54, 54), (90, 90)):
            self.assertTrue(all(v >= 225 for v in self.colour(0, *point)), point)

    def test_the_sign_is_violet_at_the_upper_left_and_coral_at_the_lower_right(self) -> None:
        red, green, blue = self.colour(1, 37, 45)
        self.assertTrue(red < 150 and blue > red, (red, green, blue))
        red, green, blue = self.colour(1, 68, 62.5)
        self.assertTrue(red > 190 and red > blue + 50, (red, green, blue))

    def test_a_gradient_is_held_at_its_ends(self) -> None:
        self.assertEqual((0x5B, 0x4A, 0xB8), self.colour(1, 0, 0))
        self.assertEqual((0xFF, 0x7A, 0x66), self.colour(1, 108, 108))
        self.assertEqual((0xFF, 0xF6, 0xEF), self.colour(0, 0, 0))
        self.assertEqual((0xEC, 0xE6, 0xFF), self.colour(0, 108, 108))

    def test_the_sign_covers_its_bars_and_not_the_gap_between_them(self) -> None:
        paths = self.art.layers[1].paths
        covered = lambda x, y: any(inside(p, x, y) for p in paths)
        self.assertTrue(covered(37, 45))
        self.assertTrue(covered(68, 62.5))
        self.assertFalse(covered(58, 34))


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


def overlap(one, other) -> bool:
    """Whether two boxes (left, top, right, bottom) share any area."""
    return one[0] < other[2] and other[0] < one[2] and one[1] < other[3] and other[1] < one[3]


def box_of(phone) -> tuple[int, int, int, int]:
    return phone.x, phone.y, phone.x + phone.width, phone.y + phone.height


def seen(phone) -> float:
    """The share of the phone's area that lies inside the banner."""
    width, height = showcase.BANNER
    across = min(phone.x + phone.width, width) - max(phone.x, 0)
    down = min(phone.y + phone.height, height) - max(phone.y, 0)
    return max(across, 0) * max(down, 0) / (phone.width * phone.height)


class BannerTest(unittest.TestCase):
    phones = showcase.banner_layout()

    def test_no_phone_overlaps_another(self) -> None:
        for index, one in enumerate(self.phones):
            for other in self.phones[index + 1 :]:
                self.assertFalse(overlap(box_of(one), box_of(other)), (one.shot, other.shot))

    def test_no_phone_overlaps_the_text(self) -> None:
        for phone in self.phones:
            self.assertFalse(overlap(box_of(phone), showcase.BANNER_TEXT_BOX), phone.shot)

    def test_the_text_box_lies_inside_the_banner(self) -> None:
        width, height = showcase.BANNER
        left, top, right, bottom = showcase.BANNER_TEXT_BOX
        self.assertTrue(0 <= left < right <= width and 0 <= top < bottom <= height)

    def test_one_phone_is_almost_whole(self) -> None:
        self.assertTrue(any(seen(p) >= 0.85 for p in self.phones))

    def test_the_whole_one_is_a_cover_screen_in_the_middle_column(self) -> None:
        whole = max(self.phones, key=seen)
        columns = sorted({p.x for p in self.phones})
        self.assertEqual(columns[1], whole.x)
        self.assertIn(whole.shot, ("stickybee.png", "song.png"))

    def test_the_columns_are_staggered(self) -> None:
        columns = sorted({p.x for p in self.phones})
        self.assertEqual(3, len(columns))
        tops = [min(p.y for p in self.phones if p.x == x) for x in columns]
        self.assertEqual(3, len(set(tops)))
        for one, next_one in zip(tops, tops[1:]):
            self.assertGreaterEqual(abs(one - next_one), 100)

    def test_the_phones_of_a_column_are_evenly_spaced_and_upright(self) -> None:
        for x in {p.x for p in self.phones}:
            column = sorted((p for p in self.phones if p.x == x), key=lambda p: p.y)
            gaps = {b.y - (a.y + a.height) for a, b in zip(column, column[1:])}
            self.assertEqual({showcase.BANNER_GAP}, gaps)

    def test_phones_are_cut_by_the_top_the_bottom_and_the_right_edge(self) -> None:
        width, height = showcase.BANNER
        self.assertTrue(any(p.y < 0 for p in self.phones))
        self.assertTrue(any(p.y + p.height > height for p in self.phones))
        self.assertTrue(any(p.x + p.width > width for p in self.phones))

    def test_no_phone_is_cut_by_the_left_edge_or_lies_outside_the_picture(self) -> None:
        for phone in self.phones:
            self.assertGreaterEqual(phone.x, 0, phone.shot)
            self.assertGreater(seen(phone), 0.1, phone.shot)

    def test_every_phone_shows_a_screenshot_that_exists_and_none_twice(self) -> None:
        shots = [p.shot for p in self.phones]
        self.assertEqual(len(shots), len(set(shots)))
        for shot in shots:
            self.assertTrue((showcase.SHOTS / shot).is_file(), shot)

    def test_the_two_screens_of_one_song_stand_in_different_columns(self) -> None:
        column = {p.shot: p.x for p in self.phones}
        self.assertNotEqual(column["lyrics.png"], column["everything.png"])

    def test_the_line_is_the_owners_words_one_sentence_to_a_line(self) -> None:
        for line in showcase.BANNER_LINES:
            self.assertTrue(line.endswith("."), line)
        self.assertEqual(
            "Lyrics synced. Tags done. You did nothing.", " ".join(showcase.BANNER_LINES)
        )

    def test_the_banner_is_between_sixteen_to_nine_and_two_to_one(self) -> None:
        width, height = showcase.BANNER
        self.assertTrue(16 / 9 <= width / height <= 2)


if __name__ == "__main__":
    unittest.main()
