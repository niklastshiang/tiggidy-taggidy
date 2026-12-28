"""duplicates-1: how far the fingerprints of the same recording and of other music lie apart.

    python3 run.py <folder with music> <work folder> [--variants 60]

Reads the music only. Of a seeded pick of the songs it makes other files of the same recording
(encoders, bitrates, loudness, a little silence before it) and other versions of it (another
master, faster, slower, higher), all in the work folder, and compares each with its original; then
it compares every two songs of the folder. Needs `ffmpeg`, `ffprobe`, `cargo` and `numpy`.
Prints numbers, and the names only of the pairs of the folder that sound the same.
"""

import argparse
import concurrent.futures
import json
import os
import random
import subprocess
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
SOUNDS = {".mp3", ".flac", ".ogg", ".oga", ".m4a"}
# How far two prints are moved against each other, in items of 0.124 s.
SHIFTS = 24
MASTER = "equalizer=f=90:t=q:w=1:g=4,equalizer=f=7000:t=q:w=1:g=5"
VARIANTS = {
    "same: flac": ("flac", []),
    "same: mp3 128": ("mp3", ["-b:a", "128k"]),
    "same: mp3 64": ("mp3", ["-b:a", "64k"]),
    "same: aac 96": ("m4a", ["-c:a", "aac", "-b:a", "96k"]),
    "same: 8 dB quieter, mp3 192": ("mp3", ["-af", "volume=-8dB", "-b:a", "192k"]),
    "same: 0.7 s of silence before": ("flac", ["-af", "adelay=700:all=1"]),
    "same: 1.9 s of silence before": ("flac", ["-af", "adelay=1900:all=1"]),
    "master: louder bass and treble": ("flac", ["-af", f"volume=-6dB,{MASTER}"]),
    "master: the same, compressed hard": (
        "flac",
        ["-af", f"volume=-6dB,{MASTER},acompressor=threshold=0.06:ratio=8:makeup=4,alimiter=limit=0.9"],
    ),
    "other: 1 % faster": ("flac", ["-af", "atempo=1.01"]),
    "other: 3 % faster": ("flac", ["-af", "atempo=1.03"]),
    "other: a semitone higher": ("flac", ["-af", "aresample=44100,asetrate=46722,aresample=44100"]),
    "other: sides only (voice taken out)": ("flac", ["-af", "pan=stereo|c0=c0-c1|c1=c1-c0"]),
}


def run(*command):
    done = subprocess.run(command, capture_output=True, text=True, check=True)
    return done.stdout


def duration(path):
    try:
        return float(
            run("ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", path),
        )
    except (subprocess.CalledProcessError, ValueError):
        return 0.0


def make(job):
    source, target, options = job
    if not target.exists():
        part = target.with_name("part-" + target.name)
        run("ffmpeg", "-v", "error", "-nostdin", "-y", "-t", "125", "-i", str(source), "-vn",
            *options, str(part))
        part.rename(target)


def prints(tool, paths):
    """The fingerprint of each path the core can decode."""
    parts = [paths[i::os.cpu_count()] for i in range(os.cpu_count())]
    with concurrent.futures.ThreadPoolExecutor() as pool:
        texts = pool.map(lambda part: run(str(tool), *map(str, part)) if part else "", parts)
    found = {}
    for line in "".join(texts).splitlines():
        path, raw = line.rsplit("\t", 1)
        if not raw.startswith("error"):
            found[path] = np.array(raw.split(","), dtype=np.uint64).astype(np.uint32)
    return found


def distance(a, b):
    """The smallest share of bits that differ, over every shift that leaves three quarters."""
    best = 1.0
    for shift in range(-SHIFTS, SHIFTS + 1):
        x, y = (a[shift:], b) if shift >= 0 else (a, b[-shift:])
        n = min(len(x), len(y))
        if n < 0.75 * min(len(a), len(b)) or n == 0:
            continue
        best = min(best, float(np.bitwise_count(x[:n] ^ y[:n]).sum()) / (32 * n))
    return best


def row(name, values):
    v = np.array(values)
    print(f"{name:40} {len(v):6} {v.min():7.3f} {np.median(v):7.3f} {v.max():7.3f}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("music", type=Path)
    parser.add_argument("work", type=Path)
    parser.add_argument("--variants", type=int, default=60)
    arguments = parser.parse_args()
    arguments.work.mkdir(parents=True, exist_ok=True)
    built = json.loads(
        run("cargo", "metadata", "--no-deps", "--format-version", "1",
            "--manifest-path", str(HERE / "fp/Cargo.toml")),
    )["target_directory"]
    subprocess.run(
        ["cargo", "build", "--release", "-q", "--manifest-path", str(HERE / "fp/Cargo.toml")],
        check=True,
    )
    tool = Path(built) / "release/duplicates-spike"

    files = sorted(p for p in arguments.music.rglob("*") if p.suffix.lower() in SOUNDS)
    with concurrent.futures.ThreadPoolExecutor(os.cpu_count()) as pool:
        lengths = dict(zip(files, pool.map(lambda p: duration(str(p)), files)))
    files = [p for p in files if lengths[p] >= 45]
    pick = random.Random(12).sample(files, min(arguments.variants, len(files)))
    jobs = [
        (source, arguments.work / f"{i}-{k}.{extension}", options)
        for i, source in enumerate(pick)
        for k, (extension, options) in enumerate(VARIANTS.values())
    ]
    with concurrent.futures.ThreadPoolExecutor(os.cpu_count()) as pool:
        list(pool.map(make, jobs))
    songs = prints(tool, files)
    made = prints(tool, [target for _, target, _ in jobs])

    print(f"{len(files)} songs of 45 s or more, {len(songs)} of them decoded\n")
    print(f"{'share of bits that differ':40} {'pairs':>6} {'least':>7} {'median':>7} {'most':>7}")
    for k, name in enumerate(VARIANTS):
        values = [
            distance(songs[str(source)], made[str(target)])
            for i, source in enumerate(pick)
            for target in [jobs[i * len(VARIANTS) + k][1]]
            if str(source) in songs and str(target) in made
        ]
        row(name, values)

    pairs = []
    names = [p for p in files if str(p) in songs]
    for i, a in enumerate(names):
        for b in names[i + 1 :]:
            pairs.append((distance(songs[str(a)], songs[str(b)]), a, b))
    pairs.sort(key=lambda pair: pair[0])
    row("two songs of the folder", [d for d, _, _ in pairs])
    alike = [d for d, a, b in pairs if abs(lengths[a] - lengths[b]) <= 2]
    if alike:
        row("of them within 2 s of each other", alike)
    print("\nthe closest pairs of the folder:")
    for d, a, b in pairs[:15]:
        print(f"{d:.3f}  {abs(lengths[a] - lengths[b]):6.1f} s  {a.name}  |  {b.name}")


if __name__ == "__main__":
    main()
