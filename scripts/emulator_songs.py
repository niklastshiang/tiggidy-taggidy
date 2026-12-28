#!/usr/bin/env python3
"""Makes the songs of the tests in the emulator (SPEC-emulator-tests.md): MP3 files of silence.

Nothing in them comes from anywhere else. They differ in what the app looks at: most have a title,
an artist and an album, some a cover, a year, a track number or lyrics without times, a few nothing
at all. The same number gives the same files.

    python3 scripts/emulator_songs.py <folder> <count>

writes <folder>/Music/testsong-0001.mp3 ... and <folder>/new-song.mp3, which a test adds later.
"""

import struct
import sys
import zlib
from pathlib import Path

SECONDS = 30
COVER_SIDE = 600

# One frame of MPEG-1 Layer III, 32 kbit/s, 44.1 kHz, mono, no CRC: the header, and zeros for the
# side information and the data, which a decoder reads as silence.
FRAME = bytes([0xFF, 0xFB, 0x10, 0xC0]).ljust(144 * 32_000 // 44_100, b"\0")
SAMPLES_PER_FRAME = 1152


def audio(seconds: int) -> bytes:
    return FRAME * (seconds * 44_100 // SAMPLES_PER_FRAME)


def png(side: int, colour: tuple[int, int, int]) -> bytes:
    """A square picture of one colour."""

    def chunk(kind: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    row = b"\0" + bytes(colour) * side
    header = struct.pack(">IIBBBBB", side, side, 8, 2, 0, 0, 0)
    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(row * side))
        + chunk(b"IEND", b"")
    )


def id3(frames: list[tuple[str, bytes]]) -> bytes:
    """An ID3v2.3 tag of [frames]; nothing when there are none."""
    if not frames:
        return b""
    body = b"".join(
        name.encode("ascii") + struct.pack(">IH", len(data), 0) + data for name, data in frames
    )
    size = bytes(len(body) >> shift & 0x7F for shift in (21, 14, 7, 0))
    return b"ID3\x03\x00\x00" + size + body


def text(value: str) -> bytes:
    return b"\0" + value.encode("latin-1")


def tags(number: int) -> list[tuple[str, bytes]]:
    """What song [number] has; every 25th has nothing."""
    if number % 25 == 0:
        return []
    album = number // 12
    frames = [
        ("TIT2", text(f"Testsong {number:04d}")),
        ("TPE1", text(f"Test Artist {number % 60:02d}")),
        ("TALB", text(f"Test Album {album:02d}")),
    ]
    if number % 3 == 0:
        frames += [("TYER", text(str(1990 + number % 35))), ("TRCK", text(str(number % 12 + 1)))]
    if number % 5 == 0:
        lyrics = "\n".join(f"Line {line} of song {number}" for line in range(1, 21))
        frames.append(("USLT", b"\0eng\0" + lyrics.encode("latin-1")))
    if number % 2 == 0:
        colour = (album * 37 % 256, album * 91 % 256, album * 151 % 256)
        frames.append(("APIC", b"\0image/png\0\x03\0" + png(COVER_SIDE, colour)))
    return frames


def song(number: int) -> bytes:
    return id3(tags(number)) + audio(SECONDS)


def new_song() -> bytes:
    return id3([("TIT2", text("Brand new song")), ("TPE1", text("Test Artist"))]) + audio(SECONDS)


def write(folder: Path, count: int) -> None:
    music = folder / "Music"
    music.mkdir(parents=True, exist_ok=True)
    for number in range(1, count + 1):
        (music / f"testsong-{number:04d}.mp3").write_bytes(song(number))
    (folder / "new-song.mp3").write_bytes(new_song())


if __name__ == "__main__":
    if len(sys.argv) != 3 or not sys.argv[2].isdigit():
        sys.exit(__doc__)
    write(Path(sys.argv[1]), int(sys.argv[2]))
