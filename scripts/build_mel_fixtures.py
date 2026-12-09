#!/usr/bin/env python3
"""Builds the values the core's mel bands are tested against (task genre-mood-3).

For four signals built from whole numbers, so that Rust builds the very same samples, it asks
Essentia for the 96 log mel bands the genre and mood models take (`TensorflowInputMusiCNN` over
frames of 512 samples every 256, at 16 kHz, as `spikes/genre-mood/listen.py` does) and stores
them in `core/tests/data/genre_mood/mel.json`, rounded to five decimals. Run by hand, never in a
check: the test reads the stored file. It needs Essentia, which the spike's environment has:

    spikes/genre-mood/.venv/bin/python scripts/build_mel_fixtures.py

`core/tests/genre_mood_mel.rs` builds the same signals; a change here is a change there.
"""

import json
import pathlib

OUT = pathlib.Path(__file__).resolve().parent.parent / "core/tests/data/genre_mood/mel.json"


def saw():
    """A sawtooth of 440 Hz, half as loud as can be: every harmonic up to the top."""
    return [((n * 440 * 65536 // 16000) % 65536 - 32768, 65536) for n in range(4096)]


def sweep():
    """A triangle wave that rises from 49 Hz to 7.8 kHz: every band in turn."""
    samples, phase = [], 0
    for n in range(8192):
        phase = (phase + 200 + n * 31800 // 8192) % 65536
        samples.append((phase - 16384 if phase < 32768 else 49152 - phase, 32768))
    return samples


def noise():
    """Quiet noise that ends inside a frame: the last row is filled up with silence."""
    samples, state = [], 1
    for _ in range(1000):
        state = (state * 1664525 + 1013904223) % 2**32
        samples.append(((state >> 16) - 32768, 327680))
    return samples


def click():
    """One sample as loud as can be in silence."""
    return [(32767 if n == 300 else 0, 32767) for n in range(600)]


def main():
    import essentia
    import essentia.standard as es
    import numpy as np

    essentia.log.infoActive = essentia.log.warningActive = False
    bands = es.TensorflowInputMusiCNN()
    values = {}
    for build in (saw, sweep, noise, click):
        audio = np.array([np.float32(n) / np.float32(d) for n, d in build()], dtype=np.float32)
        frames = es.FrameGenerator(audio, frameSize=512, hopSize=256, startFromZero=True)
        values[build.__name__] = [[round(float(v), 5) for v in bands(frame)] for frame in frames]
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(values, separators=(",", ":")) + "\n", encoding="utf-8")
    print({name: len(rows) for name, rows in values.items()})


if __name__ == "__main__":
    main()
