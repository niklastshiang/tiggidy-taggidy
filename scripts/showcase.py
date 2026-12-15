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
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Callable, NamedTuple

ROOT = Path(__file__).resolve().parents[1]
SHOTS = ROOT / "docs" / "showcase" / "shots"
OUT = ROOT / "docs" / "showcase"
ICON_SVG = ROOT / "docs" / "images" / "icon.svg"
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


# The words were proposed to the owner and approved on 2026-12-04.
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


class Layer(NamedTuple):
    """One filled shape of the icon: a linear gradient (its two ends and its colour stops) and the
    subpaths it fills, as lists of points in the file's units."""

    line: tuple[float, float, float, float]
    stops: list[tuple[float, str]]
    paths: list[list[tuple[float, float]]]


class IconArt(NamedTuple):
    """docs/images/icon.svg as read: its view box (x, y, width, height), the corner radius of its
    mask and its layers from the bottom up."""

    view: tuple[float, float, float, float]
    radius: float
    layers: list[Layer]


_TOKEN = re.compile(r"[A-Za-z]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")
_ARITY = {"M": 2, "L": 2, "C": 6, "Z": 0}
_CURVE_STEPS = 16
_SVG = "{http://www.w3.org/2000/svg}"


def parse_path(d: str) -> list[list[tuple[float, float]]]:
    """The subpaths of an SVG path `d` as polylines. Only M, L, C and Z with absolute coordinates
    are known (what docs/images/icon.svg uses); anything else raises ValueError, so that a new
    icon file cannot be drawn wrongly without a word. A curve is cut into straight pieces."""
    paths: list[list[tuple[float, float]]] = []
    tokens = _TOKEN.findall(d)
    if "".join(tokens) != re.sub(r"[\s,]", "", d):
        raise ValueError(f"path has text that is no command or number: {d[:40]!r}")
    index = 0
    command = ""
    while index < len(tokens):
        if tokens[index].isalpha():
            command = tokens[index]
            index += 1
            if command not in _ARITY:
                raise ValueError(f"path command {command!r} is not supported (M, L, C, Z only)")
        elif command in ("", "Z"):
            raise ValueError("path has numbers where no command takes them")
        count = _ARITY[command]
        numbers = tokens[index : index + count]
        if len(numbers) != count or any(n.isalpha() for n in numbers):
            raise ValueError(f"path command {command} needs {count} numbers")
        index += count
        if command == "Z":
            continue
        values = [float(n) for n in numbers]
        points = list(zip(values[0::2], values[1::2]))
        if command == "M":
            paths.append([points[0]])
            command = "L"  # further pairs after an M are lines
        elif not paths:
            raise ValueError("path draws before it has moved to a start")
        elif command == "L":
            paths[-1].append(points[0])
        else:
            x0, y0 = paths[-1][-1]
            (x1, y1), (x2, y2), (x3, y3) = points
            for step in range(1, _CURVE_STEPS + 1):
                t = step / _CURVE_STEPS
                u = 1 - t
                paths[-1].append(
                    (
                        u**3 * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t**3 * x3,
                        u**3 * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t**3 * y3,
                    )
                )
    return paths


def read_icon(svg: str) -> IconArt:
    """The icon in `svg`: a rounded clip rectangle over paths filled with userSpaceOnUse linear
    gradients (the nonzero rule). Whatever else the file holds raises ValueError."""
    try:
        root = ET.fromstring(svg)
        view = tuple(float(v) for v in root.attrib["viewBox"].replace(",", " ").split())
        if len(view) != 4:
            raise ValueError("viewBox does not have four numbers")
        gradients = {}
        for grad in root.iter(_SVG + "linearGradient"):
            if grad.get("gradientUnits") != "userSpaceOnUse":
                raise ValueError(f"gradient {grad.get('id')} is not in userSpaceOnUse")
            line = tuple(float(grad.attrib[k]) for k in ("x1", "y1", "x2", "y2"))
            stops = [
                (float(s.attrib["offset"]), s.attrib["stop-color"])
                for s in grad.iter(_SVG + "stop")
            ]
            if len(stops) < 2:
                raise ValueError(f"gradient {grad.get('id')} has fewer than two stops")
            gradients[grad.attrib["id"]] = (line, stops)
        rect = root.find(f".//{_SVG}clipPath/{_SVG}rect")
        group = root.find(f"{_SVG}g")
        if rect is None or group is None:
            raise ValueError("the icon has no clip rectangle or no group")
        if (float(rect.attrib["x"]), float(rect.attrib["y"])) != view[:2] or (
            float(rect.attrib["width"]),
            float(rect.attrib["height"]),
        ) != view[2:]:
            raise ValueError("the clip rectangle is not the view box")
        layers = []
        for path in group.findall(_SVG + "path"):
            fill = path.attrib["fill"]
            if not (fill.startswith("url(#") and fill[5:-1] in gradients):
                raise ValueError(f"fill {fill!r} is no known gradient")
            if path.get("fill-rule", "nonzero") != "nonzero":
                raise ValueError("only the nonzero fill rule is known")
            layers.append(Layer(*gradients[fill[5:-1]], parse_path(path.attrib["d"])))
    except (ET.ParseError, KeyError) as error:
        raise ValueError(f"icon file not understood: {error!r}") from error
    if not layers:
        raise ValueError("the icon has no paths")
    return IconArt(view, float(rect.attrib["rx"]), layers)


def _gradient_colour(layer: Layer, x: float, y: float) -> tuple[int, int, int]:
    """The layer's colour at the file's point (x, y): the gradient, held at its ends."""
    x1, y1, x2, y2 = layer.line
    length = (x2 - x1) ** 2 + (y2 - y1) ** 2
    t = ((x - x1) * (x2 - x1) + (y - y1) * (y2 - y1)) / length
    stops = [(o, tuple(int(c[i : i + 2], 16) for i in (1, 3, 5))) for o, c in layer.stops]
    if t <= stops[0][0]:
        return stops[0][1]
    for (o0, c0), (o1, c1) in zip(stops, stops[1:]):
        if t <= o1:
            f = (t - o0) / (o1 - o0)
            return tuple(round(a + (b - a) * f) for a, b in zip(c0, c1))
    return stops[-1][1]


def _icon(size: int):
    """The launcher icon, drawn from docs/images/icon.svg (two interlocked T, a slanted hash sign
    in a violet-to-coral gradient on a pale ground, rounded like a launcher's mask). The shapes
    are drawn four times too large and brought down to `size`; the gradients are laid on at
    `size`."""
    from PIL import Image, ImageChops, ImageDraw

    art = read_icon(ICON_SVG.read_text(encoding="utf-8"))
    left, top, width, _ = art.view
    scale = 4
    big = size * scale
    unit = big / width

    def mask_of(polygons) -> "Image.Image":
        mask = Image.new("L", (big, big), 0)
        draw = ImageDraw.Draw(mask)
        for polygon in polygons:
            draw.polygon([((x - left) * unit, (y - top) * unit) for x, y in polygon], fill=255)
        return mask.resize((size, size), Image.BOX)

    clip = Image.new("L", (big, big), 0)
    ImageDraw.Draw(clip).rounded_rectangle((0, 0, big - 1, big - 1), art.radius * unit, fill=255)
    clip = clip.resize((size, size), Image.BOX)
    icon = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    unit_px = width / size
    for layer in art.layers:
        colour = Image.new("RGBA", (size, size))
        pixels = []
        for py in range(size):
            for px in range(size):
                point = (left + (px + 0.5) * unit_px, top + (py + 0.5) * unit_px)
                pixels.append((*_gradient_colour(layer, *point), 255))
        colour.putdata(pixels)
        colour.putalpha(ImageChops.multiply(mask_of(layer.paths), clip))
        icon.alpha_composite(colour)
    return icon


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


BANNER = (2400, 1260)
BANNER_CORNER = 64
BANNER_PHONE = 440
BANNER_GAP = 60
BANNER_FIRST_COLUMN = 1020
BANNER_TEXT_BOX = (120, 0, 840, BANNER[1])
# The owner's line (2026-12-15), one sentence to a line: a break never falls inside a sentence.
BANNER_LINES = ("Lyrics synced. Tags done.", "You did nothing.")
TEXT_GREY = "#3B3752"
SHOT_SHAPE = (1080, 2400)


class Placed(NamedTuple):
    """A phone of the banner: its screenshot and its box (it may reach beyond the picture)."""

    shot: str
    x: int
    y: int
    width: int
    height: int


def banner_layout() -> list[Placed]:
    """The banner's phones: three upright columns right of the text, staggered in height. The
    left one is cut by the top and the bottom, the middle one shows one phone whole with the next
    peeking in from below, the right one is cut by the top, the bottom and the right edge. The
    colours alternate, and the two screens of the same song (lyrics, everything) stand far apart."""
    width = BANNER_PHONE
    height = phone_size(width, SHOT_SHAPE)[1]
    pitch = height + BANNER_GAP
    columns = [
        (-340, ["lyrics.png", "settings.png"]),
        (70, ["stickybee.png", "song.png"]),
        (-560, ["list.png", "everything.png"]),
    ]
    phones = []
    for index, (top, shots) in enumerate(columns):
        x = BANNER_FIRST_COLUMN + index * (width + BANNER_GAP)
        for row, shot in enumerate(shots):
            phones.append(Placed(shot, x, top + row * pitch, width, height))
    return phones


def render_banner():
    """The banner: icon, name and line on the left, the phones of `banner_layout` on the right,
    on a white ground with round corners (transparent outside them)."""
    from PIL import Image, ImageDraw

    width, height = BANNER
    image = Image.new("RGB", BANNER, GROUND)
    draw = ImageDraw.Draw(image)
    box_left, _, box_right, _ = BANNER_TEXT_BOX
    room = box_right - box_left
    name = _font(108, 800)
    name_lines = wrap("Tiggidy Taggidy", room, lambda t: draw.textlength(t, font=name))
    line = _font(50, 500)
    tag_lines = list(BANNER_LINES)
    icon_size, gap_icon, gap_line = 170, 50, 36
    name_step, line_step = round(name.size * 1.12), round(line.size * 1.35)
    block = (
        icon_size + gap_icon + name_step * len(name_lines) + gap_line + line_step * len(tag_lines)
    )
    y = (height - block) // 2
    icon = _icon(icon_size)
    image.paste(icon, (box_left, y), icon)
    y += icon_size + gap_icon
    for text in name_lines:
        draw.text((box_left - 6, y), text, font=name, fill=VIOLET)
        y += name_step
    y += gap_line
    for text in tag_lines:
        draw.text((box_left, y), text, font=line, fill=TEXT_GREY)
        y += line_step
    widest = max(draw.textlength(t, font=font) for font, ts in ((name, name_lines), (line, tag_lines)) for t in ts)
    if widest > room or y > height - 40:
        raise ValueError("the banner's text does not fit its box")
    for phone in banner_layout():
        layer, pad = _shadowed(_phone(Image.open(SHOTS / phone.shot), phone.width), 40, 30)
        image.paste(layer, (phone.x - pad, phone.y - pad), layer)
    banner = image.convert("RGBA")
    mask = Image.new("L", (width * 2, height * 2), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        (0, 0, width * 2 - 1, height * 2 - 1), BANNER_CORNER * 2, fill=255
    )
    banner.putalpha(mask.resize(BANNER, Image.LANCZOS))
    return banner


def main() -> int:
    if not FONT.exists():
        print(f"showcase.py: {FONT} is missing; run it in the toolbox container", file=sys.stderr)
        return 2
    OUT.mkdir(parents=True, exist_ok=True)
    panels = cut(render(PANELS), len(PANELS))
    for index, image in enumerate(panels, start=1):
        image.save(OUT / f"{index}.png", optimize=True)
    overview(panels).save(OUT / "showcase.png", optimize=True)
    render_banner().save(OUT / "banner.png", optimize=True)
    print(
        f"showcase.py: {len(panels)} panels, showcase.png and banner.png in {OUT.relative_to(ROOT)}"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
