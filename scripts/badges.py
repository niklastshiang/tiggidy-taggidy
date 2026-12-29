"""Renders the README badges with shieldcn.dev into docs/badges/*.svg.

Ported from Stickler's script. The SVGs live in the repository, so the README does not depend on
the service being up. Each row is a rainbow: every badge's gradient starts where the previous one
ends. Hues run from orange over pink, violet and blue to cyan; yellow and green are left out
because white text is hard to read on them. The value (second half) is set bold: shieldcn has no
font weight, so the value's glyph path gets a white outline of its own.

The coverage figures are measured by running the two coverage tools, the version comes from
`gradle.properties`, the AI figures from every device's record in `docs/usage/`. Run it inside the
toolbox container, where the toolchain is (CLAUDE.md, *Toolchain*):

    toolbox run -c tiggidy bash -c 'source scripts/env.sh; source scripts/onnxruntime.sh;
      provide_onnxruntime; python3 scripts/badges.py'     # before a release
"""

from __future__ import annotations

import colorsys
import re
import subprocess
import sys
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "docs" / "badges"
SERVICE = "https://shieldcn.dev/badge"
USER_AGENT = "badges-script"
STYLE = {"font": "jetbrains-mono", "split": "false"}
# shieldcn draws the text as two white paths: the label (slightly transparent) and the value
VALUE_PATH = '<path fill="#fff" d='
BOLD = 'stroke="#fff" stroke-width="0.8" stroke-linejoin="round" '

# Hue path in degrees: orange → red → pink → violet → blue → cyan (no yellow/green)
HUE_START, HUE_END = 30.0, -170.0

RUST_COVERAGE = ["cargo", "llvm-cov", "--workspace", "--quiet", "--summary-only"]
KOTLIN_COVERAGE = ["./gradlew", "--quiet", ":app:koverLogDebug"]


def version(properties: str) -> str | None:
    """The release number in `gradle.properties`."""
    found = re.search(r"^tiggidy\.version=(\d+\.\d+)$", properties, re.M)
    return found.group(1) if found else None


def rust_lines(output: str) -> str | None:
    """Line coverage in whole percent, rounded down, from cargo-llvm-cov's summary: the TOTAL
    row's third percentage (regions, functions, lines)."""
    total = re.search(r"^TOTAL\s.*$", output, re.M)
    shares = re.findall(r"(\d+)(?:\.\d+)?%", total.group(0)) if total else []
    return shares[2] if len(shares) >= 3 else None


def kotlin_lines(output: str) -> str | None:
    """Line coverage in whole percent, rounded down, from Kover's log task."""
    found = re.search(r"application line coverage: (\d+)(?:\.\d+)?%", output)
    return found.group(1) if found else None


def _run(command: list[str]) -> str:
    done = subprocess.run(
        command, cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace"
    )
    return done.stdout


def ai_figures() -> dict[str, str]:
    """What building the app with Claude Code cost, summed over every device's record in
    docs/usage/ (scripts/ai_usage.py --record), not one machine's logs."""
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    import ai_usage  # next to this script

    _rows, total = ai_usage.summary()
    return {
        "ai_cost": f"≈ {total['cost']:,.0f} USD",
        "ai_tokens": f"{total['tokens'] / 1e6:,.0f} M",
    }


def facts() -> dict[str, str]:
    """Version from gradle.properties, coverage from a run of both tools."""
    number = version((ROOT / "gradle.properties").read_text(encoding="utf-8"))
    rust = rust_lines(_run(RUST_COVERAGE))
    kotlin = kotlin_lines(_run(KOTLIN_COVERAGE))
    if not (number and rust and kotlin):
        sys.exit("could not read the version or a coverage figure")
    return {"version": number, "rust": rust, "kotlin": kotlin, **ai_figures()}


def rows(f: dict[str, str]) -> dict[str, list[tuple[str, str, str]]]:
    """(file name, label, message) per row."""
    return {
        "facts": [
            ("license", "license", "GPL-3.0"),
            ("android", "android", "16+"),
            ("coverage", "coverage", f"Rust {f['rust']}% · Kotlin {f['kotlin']}%"),
            ("version", "release", f["version"]),
            ("local", "models run", "on the phone"),
        ],
        "origin": [
            ("built-with", "built with", "Claude Code"),
            ("code", "code", "100% AI"),
            ("decisions", "decisions", "100% human"),
            ("ai-cost", "AI cost", f["ai_cost"]),  # at API prices, see README > ORIGIN
            ("tokens", "tokens", f["ai_tokens"]),
        ],
    }


def hex_at(hue: float) -> str:
    r, g, b = colorsys.hls_to_rgb((hue % 360) / 360, 0.5, 0.85)
    return f"{round(r * 255):02x}{round(g * 255):02x}{round(b * 255):02x}"


def url(label: str, message: str, start: float, end: float) -> str:
    def part(text: str) -> str:  # shields syntax: "-" → "--", "_" → "__", then URL-encode
        return urllib.parse.quote(text.replace("-", "--").replace("_", "__"), safe="")

    query = {**STYLE, "gradient": f"{hex_at(start)},{hex_at(end)},90"}
    return f"{SERVICE}/{part(label)}-{part(message)}-{hex_at(start)}.svg?" + urllib.parse.urlencode(
        query
    )


def bold_value(svg: bytes, file: str) -> bytes:
    """Sets the value bold by outlining its glyph path."""
    text = svg.decode("utf-8")
    if text.count(VALUE_PATH) != 1:
        sys.exit(f"{file}: shieldcn's SVG changed, the value path was not found exactly once")
    return text.replace(VALUE_PATH, VALUE_PATH.replace("d=", BOLD + "d=")).encode("utf-8")


def spans(count: int) -> list[tuple[float, float]]:
    """The hue each of [count] badges starts and ends at: one rainbow over the row."""
    step = (HUE_END - HUE_START) / count
    return [(HUE_START + i * step, HUE_START + (i + 1) * step) for i in range(count)]


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    for name, badges in rows(facts()).items():
        for (file, label, message), (start, end) in zip(badges, spans(len(badges))):
            request = urllib.request.Request(
                url(label, message, start, end), headers={"User-Agent": USER_AGENT}
            )
            with urllib.request.urlopen(request, timeout=30) as response:
                svg = response.read()
            if not svg.lstrip().startswith(b"<svg"):
                sys.exit(f"{file}: no SVG returned")
            (OUT / f"{name}-{file}.svg").write_bytes(bold_value(svg, file))
            print(f"{name}-{file}.svg  {label}: {message}")


if __name__ == "__main__":
    main()
