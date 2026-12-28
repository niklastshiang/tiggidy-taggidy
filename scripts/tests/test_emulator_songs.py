"""Tests for scripts/emulator_songs.py: the files are what the journeys in the emulator count on."""

import importlib.util
import tempfile
import unittest
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
_spec = importlib.util.spec_from_file_location(
    "emulator_songs", ROOT / "scripts" / "emulator_songs.py"
)
assert _spec and _spec.loader
songs = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(songs)


class Songs(unittest.TestCase):
    def test_every_song_and_the_new_one_are_written(self):
        with tempfile.TemporaryDirectory() as folder:
            songs.write(Path(folder), 3)
            names = sorted(p.relative_to(folder).as_posix() for p in Path(folder).rglob("*.mp3"))
        expected = [f"Music/testsong-000{n}.mp3" for n in (1, 2, 3)] + ["new-song.mp3"]
        self.assertEqual(expected, names)

    def test_a_frame_has_the_length_its_header_says(self):
        # Layer III: 144 * bit rate / sample rate, without padding.
        self.assertEqual(104, len(songs.FRAME))

    def test_the_tag_ends_where_the_audio_begins(self):
        data = songs.song(2)
        size = 0
        for byte in data[6:10]:
            size = size << 7 | byte
        self.assertEqual(songs.FRAME[:4], data[10 + size : 14 + size])

    def test_every_25th_song_has_no_tag(self):
        self.assertTrue(songs.song(25).startswith(songs.FRAME))

    def test_a_cover_has_its_side(self):
        picture = songs.png(20, (1, 2, 3))
        start = picture.index(b"IDAT") + 4
        self.assertEqual(20 * (1 + 20 * 3), len(zlib.decompress(picture[start:-16])))


if __name__ == "__main__":
    unittest.main()
