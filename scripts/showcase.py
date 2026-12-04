"""Renders the showcase: the app's screenshots as store panels, into docs/showcase/.

Each panel is a headline over a phone that shows one screenshot from docs/screenshots/, on a white
ground with rings in the app's violet; the first one carries the icon and the name, its phone
tilted. `showcase.png` puts the panels side by side for the README; the single panels
(`1.png` ...) have the shape a store listing wants (1080 x 1920), for F-Droid later.

The phone is drawn here (a dark rounded body, no maker's device), the type is Noto Sans from the
toolbox container. Run it there, after the screenshots changed:

    toolbox run -c tiggidy python3 scripts/showcase.py
"""

from __future__ import annotations

import sys
from pathlib import Path
from typing import Callable, NamedTuple

ROOT = Path(__file__).resolve().parents[1]
SHOTS = ROOT / "docs" / "screenshots"
OUT = ROOT / "docs" / "showcase"
FONT = Path("/usr/share/fonts/google-noto-vf/NotoSans[wght].ttf")

PANEL = (1080, 1920)
VIOLET = "#5B4AB8"
RING_SHADE = "#D9D4EE"
GROUND = "#FFFFFF"
BODY = "#17161C"
BACKDROP = "#B9B5D6"
MARGIN = 72


class Panel(NamedTuple):
    """One panel: which screenshot, what stands over it, and how the phone sits."""

    shot: str
    headline: str
    line: str
    hero: bool = False


# The words are a proposal for the owner (2026-12-04); every text of the project is theirs.
PANELS = [
    Panel("list.png", "Tiggidy Taggidy", "Synced lyrics for every new song, unasked", hero=True),
    Panel("list.png", "New songs on top", "One strip per song: what it has, what it still lacks"),
    Panel("song.png", "Every line in its place", "Lyrics timed on your phone by open models"),
    Panel("settings.png", "You set the bar", "Pick what a finished song must carry"),
]


def wrap(text: str, width: float, measure: Callable[[str], float]) -> list[str]:
    """Breaks `text` into lines no wider than `width`; a word that is wider gets its own line."""
    lines: list[str] = []
    for word in text.split():
        if lines and measure(f"{lines[-1]} {word}") <= width:
            lines[-1] = f"{lines[-1]} {word}"
        else:
            lines.append(word)
    return lines


def fit(box: tuple[int, int], shape: tuple[int, int]) -> tuple[int, int]:
    """The largest size with the proportions of `shape` that fits into `box`."""
    scale = min(box[0] / shape[0], box[1] / shape[1])
    return round(shape[0] * scale), round(shape[1] * scale)


PHONE_TOP = 560


def phone_box(text_bottom: int, panel: tuple[int, int] = PANEL) -> tuple[int, int, int, int]:
    """Where the phone may stand: inside the margins, cut off by the bottom, and at the same
    height on every panel unless the text needs more room."""
    top = max(PHONE_TOP, text_bottom + MARGIN)
    return MARGIN * 2, top, panel[0] - MARGIN * 2, panel[1] + MARGIN * 3


def _font(size: int, weight: int):
    from PIL import ImageFont

    font = ImageFont.truetype(str(FONT), size)
    font.set_variation_by_axes([weight])
    return font


def _rings(draw, hero: bool) -> None:
    """Two large rings, cut off by the panel's edges, each with a soft second ring behind it."""
    width, height = PANEL
    rings = (
        [(-520, 620, 420, 80), (width - 260, height - 520, 520, 90)]
        if hero
        else [(width - 200, 1180, 560, 90), (-240, height - 360, 520, 80)]
    )
    for x, y, radius, stroke in rings:
        box = (x - radius, y - radius, x + radius, y + radius)
        shade = tuple(v + 14 for v in box)
        draw.ellipse(shade, outline=RING_SHADE, width=stroke)
        draw.ellipse(box, outline=VIOLET, width=stroke)


def _icon(size: int):
    """The launcher icon as docs/images/icon.svg draws it: the tag on violet."""
    from PIL import Image, ImageDraw

    scale = 4
    unit = size * scale / 108
    icon = Image.new("RGBA", (size * scale, size * scale), (0, 0, 0, 0))
    draw = ImageDraw.Draw(icon)
    draw.rounded_rectangle((0, 0, size * scale - 1, size * scale - 1), 24 * unit, fill=VIOLET)
    tag = [(36, 38), (58, 38), (76, 56), (58, 74), (36, 74)]
    draw.polygon([(x * unit, y * unit) for x, y in tag], fill="#FFFFFF")
    draw.ellipse((42 * unit, 50 * unit, 50 * unit, 58 * unit), fill=VIOLET)
    return icon.resize((size, size), Image.LANCZOS)


def _phone(shot, width: int):
    """`shot` in a drawn phone `width` wide: a dark body, the screen with round corners."""
    from PIL import Image, ImageDraw

    bezel = round(width * 0.028)
    screen = fit((width - 2 * bezel, 10**6), shot.size)
    size = (width, screen[1] + 2 * bezel)
    radius = round(width * 0.13)
    phone = Image.new("RGBA", size, (0, 0, 0, 0))
    ImageDraw.Draw(phone).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), radius, fill=BODY)
    mask = Image.new("L", screen, 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        (0, 0, screen[0] - 1, screen[1] - 1), radius - bezel, fill=255
    )
    phone.paste(shot.convert("RGB").resize(screen, Image.LANCZOS), (bezel, bezel), mask)
    return phone


def _shadowed(layer, blur: int = 36, offset: int = 28):
    """`layer` over its own soft shadow, on a canvas with room for it."""
    from PIL import Image, ImageFilter

    pad = blur * 3
    canvas = Image.new("RGBA", (layer.width + 2 * pad, layer.height + 2 * pad), (0, 0, 0, 0))
    shadow = Image.new("RGBA", layer.size, (20, 16, 50, 90))
    canvas.paste(shadow, (pad, pad + offset), layer.getchannel("A"))
    canvas = canvas.filter(ImageFilter.GaussianBlur(blur))
    canvas.alpha_composite(layer, (pad, pad))
    return canvas, pad


def render(panel: Panel):
    """One panel as an image of `PANEL` size."""
    from PIL import Image, ImageDraw

    width, height = PANEL
    image = Image.new("RGBA", PANEL, GROUND)
    draw = ImageDraw.Draw(image)
    _rings(draw, panel.hero)

    y = 150
    if panel.hero:
        icon = _icon(190)
        image.alpha_composite(icon, ((width - icon.width) // 2, y))
        y += icon.height + 44
    head = _font(92 if panel.hero else 84, 800)
    for line in wrap(panel.headline, width - 2 * MARGIN, lambda t: draw.textlength(t, font=head)):
        draw.text((width / 2, y), line, font=head, fill=VIOLET, anchor="ma")
        y += round(head.size * 1.16)
    y += 18
    sub = _font(46, 500)
    for line in wrap(panel.line, width - 2 * MARGIN, lambda t: draw.textlength(t, font=sub)):
        draw.text((width / 2, y), line, font=sub, fill=VIOLET, anchor="ma")
        y += round(sub.size * 1.3)

    left, top, right, _ = phone_box(y)
    phone = _phone(Image.open(SHOTS / panel.shot), right - left)
    if panel.hero:
        phone = phone.rotate(-11, resample=Image.BICUBIC, expand=True)
        left += 150
    layer, pad = _shadowed(phone)
    image.alpha_composite(layer, (left - pad, top - pad))
    return image.convert("RGB")


def overview(panels: list):
    """The panels side by side with round corners on a tinted ground, for the README."""
    from PIL import Image, ImageDraw

    gap = 96
    width = len(panels) * PANEL[0] + (len(panels) + 1) * gap
    sheet = Image.new("RGB", (width, PANEL[1] + 2 * gap), BACKDROP)
    mask = Image.new("L", PANEL, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, PANEL[0] - 1, PANEL[1] - 1), 84, fill=255)
    for index, panel in enumerate(panels):
        sheet.paste(panel, (gap + index * (PANEL[0] + gap), gap), mask)
    return sheet.resize((width // 2, sheet.height // 2))


def main() -> int:
    if not FONT.exists():
        print(f"showcase.py: {FONT} is missing; run it in the toolbox container", file=sys.stderr)
        return 2
    OUT.mkdir(parents=True, exist_ok=True)
    panels = [render(panel) for panel in PANELS]
    for index, image in enumerate(panels, start=1):
        image.save(OUT / f"{index}.png", optimize=True)
    overview(panels).save(OUT / "showcase.png", optimize=True)
    print(f"showcase.py: {len(panels)} panels and showcase.png in {OUT.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
