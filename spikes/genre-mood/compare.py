#!/usr/bin/env python3
"""compare.py: small, large and both averaged, against the files' tags (songs whose tags the small model did not
make), song by song: who is right where the other is not."""
import contextlib
import io
import json
import sys
from math import comb

import numpy as np

import choose

sys.argv[1:] = ["effnet"]
with contextlib.redirect_stdout(io.StringIO()):
    from judge import echo, known, norm, own, songs
SAME = {"gangsta rap": "gangsta", "drum and bass": "drum n bass", "hardcore hip hop": "hardcore hip-hop"}
a, b = (dict(zip(g["song"], g["style"])) for g in (np.load("work/effnet.npz"), np.load("work/maest.npz")))
ids = [i for i in a if i not in echo and own(songs[i]) & known]
mb = {r["song"]: r for r in map(json.loads, open("work/musicbrainz.jsonl"))}


def hit(p, i):
    got = [norm(g) for g, _ in choose.genres(p)]
    got = [SAME.get(g, g) for g in got]
    return got[0] in own(songs[i]), any(g in own(songs[i]) for g in got)


result = {"small": [hit(a[i], i) for i in ids], "large": [hit(b[i], i) for i in ids],
          "both": [hit(np.sqrt(a[i] * b[i]), i) for i in ids]}
print("songs", len(ids))
for name, got in result.items():
    print(f"{name:6} first {np.mean([g[0] for g in got]):.0%}  any {np.mean([g[1] for g in got]):.0%}")
for x, y in (("small", "large"), ("small", "both"), ("large", "both")):
    for k, what in enumerate(("first", "any")):
        up = sum(q[k] and not p[k] for p, q in zip(result[x], result[y]))
        down = sum(p[k] and not q[k] for p, q in zip(result[x], result[y]))
        n, m = up + down, max(up, down)
        chance = min(1, 2 * sum(comb(n, j) for j in range(m, n + 1)) / 2**n) if n else 1
        print(f"{x} -> {y}, {what}: {up} better, {down} worse (by chance {chance:.2f})")
