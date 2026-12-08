#!/usr/bin/env python3
"""moods.py: how the five moods spread over the sample, and against the top genres. Prints no song without --show."""
import json
import sys

import numpy as np

from listen import MOODS

songs = json.load(open("work/songs.json"))
got = np.load("work/effnet.npz")
names, m = list(MOODS), got["mood"]
print("share over 0.5, quartiles:")
for k, n in enumerate(names):
    print(f"  {n:11} {np.mean(m[:, k] > .5):.0%}", np.round(np.quantile(m[:, k], [.1, .25, .5, .75, .9]), 2))
best = m.argmax(1)
print("the best of the five:", {n: int((best == k).sum()) for k, n in enumerate(names)})
print("songs with none over 0.5:", int((m.max(1) < .5).sum()))
rank = np.argsort(np.argsort(m, 0), 0) / len(m)
for word in ("Hardstyle", "Gabber", "Hip Hop", "Metal", "Dubstep", "Pop", "Classical", "Trance"):
    has = [any(word in g for g in songs[i]["genre"]) for i in got["song"]]
    print(f"  {word:10} n={sum(has):3}", dict(zip(names, np.round(m[has].mean(0), 2).tolist())))
if "--show" in sys.argv:
    for i, row in list(zip(got["song"], m))[:70]:
        s = songs[i]
        print(s["artist"][0][:20], "-", s["title"][0][:26], "|", "; ".join(s["mood"]), "|",
              " ".join(f"{n[:3]} {v:.2f}" for n, v in zip(names, row)))
