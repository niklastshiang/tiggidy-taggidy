#!/usr/bin/env python3
"""judge.py: the candidates' numbers from $WORK/*.jsonl against the tempos in
$WORK/songs.json (WORK=work: the BPM values in the files; work/score: score.py's).

Prints shares only, no song. `--doubt` writes work/doubt.json: the songs whose value every
candidate contradicts (half and double counted as right), to be tapped by hand. A tapped tempo goes
into work/tapped.json ({"<song>": bpm}, null for a song without a beat) and then counts.
"""
import glob
import json
import os
import statistics
import sys
from collections import defaultdict

TOLERANCE = 0.04
WORK = os.environ.get("WORK", "work")


def near(bpm, true):
    return bool(bpm) and abs(bpm - true) <= TOLERANCE * true


def mean(beats):
    return 60 * (len(beats) - 1) / (beats[-1] - beats[0]) if len(beats) > 2 else 0


def median(beats):
    return 60 / statistics.median(b - a for a, b in zip(beats, beats[1:])) if len(beats) > 2 else 0


def level(beats):
    """The level most of the song has by the median gap; gaps of another level and lost stretches
    left out; the average over what is left (SPEC-tempo, "The spike", 6)."""
    if len(beats) <= 2:
        return 0
    gaps = [b - a for a, b in zip(beats, beats[1:])]
    middle = statistics.median(gaps)
    kept = [g for g in gaps if abs(g - middle) <= 0.15 * middle]
    return 60 * len(kept) / sum(kept) if kept else 0


songs = json.load(open(f"{WORK}/songs.json"))
try:
    tapped = {int(k): v for k, v in json.load(open(f"{WORK}/tapped.json")).items()}
except FileNotFoundError:
    tapped = {}
truth = {i: tapped.get(i, s["bpm"]) for i, s in enumerate(songs)}
found = defaultdict(dict)
for name in ("dsp", "small", "large"):
    for path in glob.glob(f"{WORK}/{name}.jsonl"):
        for line in open(path):
            d = json.loads(line)
            if "beats" in d:
                for how in (level, mean, median):
                    found[d["method"], d["part"], how.__name__][d["song"]] = how(d["beats"])
            elif "bpm" in d:
                found[d["method"], d["part"], ""][d["song"]] = d["bpm"]

print(f"{'method':8} {'part':5} {'from beats':10} {'songs':>5} {'right':>6} {'+half/double':>12} "
      f"{'half':>5} {'double':>6} {'third/triple':>12} {'none':>5}")
for (method, part, how), values in sorted(found.items()):
    pairs = [(v, truth[i]) for i, v in values.items() if truth[i]]
    n = len(pairs)
    count = lambda factor: sum(near(v, t * factor) for v, t in pairs)
    right, half, double = count(1), count(0.5), count(2)
    print(f"{method:8} {part:5} {how:10} {n:5} {right / n:6.1%} {(right + half + double) / n:12.1%} "
          f"{half / n:5.1%} {double / n:6.1%} {(count(3) + count(1 / 3)) / n:12.1%} "
          f"{sum(not v for v, _ in pairs):5}")

if "--doubt" in sys.argv:
    full = {k: v for k, v in found.items() if k[1] == "full" and k[2] in ("", "level")}
    doubt = [i for i in truth if truth[i] and i not in tapped
             and not any(near(v.get(i), truth[i] * f) for v in full.values() for f in (1, 0.5, 2))]
    json.dump([{"song": i, "file": songs[i]["bpm"], **{k[0]: round(v.get(i, 0), 1) for k, v in full.items()}}
               for i in doubt], open(f"{WORK}/doubt.json", "w"), indent=1)
    print(len(doubt), "songs contradicted by every candidate")
