"""Renders the showcase: the app's screenshots as store panels, into docs/showcase/.

The panels are one picture, drawn as a whole and then cut: each has a headline over a phone that
shows one screenshot from docs/showcase/shots/, on a white ground with rings in the app's violet. The
rings lie on the cuts, and the first and the third phone are tilted so that their lower corners
lie over the second one's, across the cuts: the panels run into one another when they stand side
by side, and the top of every screen stays free. The first one carries the icon and the
name. `showcase.png` puts the panels side by side for the README; the single panels (`1.png` ...)
have the shape a store listing wants (1080 x 1920), for F-Droid later.

The phone is drawn here (a dark rounded body, no maker's device), the type is Noto Sans from the
toolbox container. Run it there, after the screenshots changed:

    toolbox run -c tiggidy python3 scripts/showcase.py
"""

from __future__ import annotations

import math
import sys
from pathlib import Path
from typing import Callable, NamedTuple

ROOT = Path(__file__).resolve().parents[1]
SHOTS = ROOT / "docs" / "showcase" / "shots"
OUT = ROOT / "docs" / "showcase"
FONT = Path("/usr/share/fonts/google-noto-vf/NotoSans[wght].ttf")

PANEL = (1080, 1920)
VIOLET = "#5B4AB8"
RING_SHADE = "#D9D4EE"
GROUND = "#FFFFFF"
BODY = "#17161C"
BACKDROP = "#B9B5D6"
MARGIN = 72
BEZEL = 0.028


class Panel(NamedTuple):
    """One panel: which screenshot, what stands over it, and how the phone sits."""

    shot: str
    headline: str
    line: str
    hero: bool = False
    tilt: float = 0.0
    shift: int = 0


# The words are a proposal for the owner (2026-12-04); every text of the project is theirs.
PANELS = [
    Panel(
        "song.png",
        "Tiggidy Taggidy",
        "Synced lyrics for every new song, unasked",
        hero=True,
        tilt=11,
        shift=250,
    ),
    Panel(
        "list.png",
        "New songs on top",
        "One strip per song: what it has, what it still lacks",
        shift=70,
    ),
    Panel(
        "lyrics.png",
        "Every line in its place",
        "Lyrics timed on your phone by open models",
        tilt=-8,
        shift=-286,
    ),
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


def phone_size(width: int, shot: tuple[int, int]) -> tuple[int, int]:
    """The drawn phone's size, `width` wide, around a screenshot of the shape `shot`."""
    bezel = round(width * BEZEL)
    return width, fit((width - 2 * bezel, 10**6), shot)[1] + 2 * bezel


def tilted_span(size: tuple[int, int], degrees: float, y: float) -> tuple[float, float]:
    """Where a phone of `size`, turned by `degrees` (counter-clockwise), begins and ends at the
    height `y`, both measured in the box that holds the turned phone."""
    width, height = size
    turn = math.radians(abs(degrees))
    across, down = width * math.cos(turn), width * math.sin(turn)
    lean, tall = height * math.sin(turn), height * math.cos(turn)
    if degrees >= 0:
        corners = [(0, down), (across, 0), (across + lean, tall), (lean, tall + down)]
    else:
        corners = [(lean, 0), (lean + across, down), (across, tall + down), (0, tall)]
    cuts = []
    for (x1, y1), (x2, y2) in zip(corners, corners[1:] + corners[:1]):
        if min(y1, y2) <= y <= max(y1, y2) and y1 != y2:
            cuts.append(x1 + (x2 - x1) * (y - y1) / (y2 - y1))
    return min(cuts), max(cuts)


def span(panel: Panel, shot: tuple[int, int], y: int, frame: tuple[int, int] = PANEL):
    """Where the panel's phone begins and ends at the height `y` of the picture, measured from
    the panel's left edge; a text of the usual height is assumed."""
    left, top, right, _ = phone_box(0, frame)
    begin, end = tilted_span(phone_size(right - left, shot), panel.tilt, y - top)
    return left + panel.shift + begin, left + panel.shift + end


def _font(size: int, weight: int):
    from PIL import ImageFont

    font = ImageFont.truetype(str(FONT), size)
    font.set_variation_by_axes([weight])
    return font


def ring_plan(count: int, panel: tuple[int, int] = PANEL) -> list[tuple[int, int, int, int]]:
    """The rings of a picture of `count` panels, as (centre x, centre y, radius, stroke): one on
    every cut between two panels, low and high in turn, and one off each end."""
    width, height = panel
    low, high = height - 640, 1080
    rings = [(-470, 640, 420, 80)]
    for cut in range(1, count):
        rings.append((cut * width, low if cut % 2 else high, 540, 90))
    rings.append((count * width + 300, high if count % 2 else low, 520, 80))
    return rings


def _rings(draw, count: int) -> None:
    """The rings of `ring_plan`, each with a soft second ring behind it."""
    for x, y, radius, stroke in ring_plan(count):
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

    bezel = round(width * BEZEL)
    screen = fit((width - 2 * bezel, 10**6), shot.size)
    size = phone_size(width, shot.size)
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


def _text(draw, image, panel: Panel, left: int) -> int:
    """The panel's icon, headline and line, centred in the panel that starts at `left`; returns
    where the text ends."""
    width = PANEL[0]
    y = 150
    if panel.hero:
        icon = _icon(190)
        image.alpha_composite(icon, (left + (width - icon.width) // 2, y))
        y += icon.height + 44
    head = _font(92 if panel.hero else 84, 800)
    for line in wrap(panel.headline, width - 2 * MARGIN, lambda t: draw.textlength(t, font=head)):
        draw.text((left + width / 2, y), line, font=head, fill=VIOLET, anchor="ma")
        y += round(head.size * 1.16)
    y += 18
    sub = _font(46, 500)
    for line in wrap(panel.line, width - 2 * MARGIN, lambda t: draw.textlength(t, font=sub)):
        draw.text((left + width / 2, y), line, font=sub, fill=VIOLET, anchor="ma")
        y += round(sub.size * 1.3)
    return y


def render(panels: list[Panel]):
    """The whole picture, every panel beside the next, `len(panels)` panels wide."""
    from PIL import Image, ImageDraw

    width, height = PANEL
    image = Image.new("RGBA", (width * len(panels), height), GROUND)
    draw = ImageDraw.Draw(image)
    _rings(draw, len(panels))
    tops = [phone_box(_text(draw, image, panel, i * width)) for i, panel in enumerate(panels)]
    # The upright phones first: the tilted ones lie over their neighbours' corners.
    for index in sorted(range(len(panels)), key=lambda i: panels[i].tilt != 0):
        panel = panels[index]
        left, top, right, _ = tops[index]
        phone = _phone(Image.open(SHOTS / panel.shot), right - left)
        if panel.tilt:
            phone = phone.rotate(panel.tilt, resample=Image.BICUBIC, expand=True)
        layer, pad = _shadowed(phone)
        image.alpha_composite(layer, (index * width + left + panel.shift - pad, top - pad))
    return image.convert("RGB")


def cut(picture, count: int) -> list:
    """The picture's `count` panels, from the left."""
    width, height = PANEL
    return [picture.crop((i * width, 0, (i + 1) * width, height)) for i in range(count)]


def overview(panels: list):
    """The panels side by side with round corners on a tinted ground, for the README."""
    from PIL import Image, ImageDraw

    gap = 40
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
    panels = cut(render(PANELS), len(PANELS))
    for index, image in enumerate(panels, start=1):
        image.save(OUT / f"{index}.png", optimize=True)
    overview(panels).save(OUT / "showcase.png", optimize=True)
    print(f"showcase.py: {len(panels)} panels and showcase.png in {OUT.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
