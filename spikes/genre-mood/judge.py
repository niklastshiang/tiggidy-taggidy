#!/usr/bin/env python3
"""judge.py: the model's styles in work/effnet.npz against the precise genres in the files' own tags.
The tags are no truth (most came from a tool), only a yardstick. Prints shares and style names, no song.
judge.py effnet|maest; `--show` prints the sample's songs too, for the terminal only."""
import collections
import json
import re
import sys

import numpy as np

TOP = {"blues", "brass & military", "children's", "classical", "electronic", "folk, world, & country",
       "funk / soul", "hip hop", "jazz", "latin", "non-music", "pop", "reggae", "rock", "stage & screen", "dance",
       "electronica", "rap", "r&b", "metal", "alternative", "indie", "edm", "rap/hip hop", "hip-hop", "soul", "folk"}
# The files' names for what Discogs calls otherwise.
SAME = {"hardcore techno": "hardcore", "hard core": "hardcore", "hardcore hip hop": "hardcore hip-hop",
        "gangsta rap": "gangsta", "trap edm": "trap", "hybrid trap": "trap", "brostep": "dubstep", "hands up": "hands up",
        "drum and bass": "drum n bass", "drum & bass": "drum n bass", "electro-house": "electro house", "punk rock": "punk",
        "idm": "idm", "horrorcore": "horrorcore", "psytrance": "psy-trance", "rawstyle": "hardstyle",
        "euphoric hardstyle": "hardstyle", "pop rap": "pop rap", "dance-pop": "dance-pop"}


def norm(name):
    name = name.lower().strip()
    return SAME.get(name, name)


def own(song):
    """The precise genres of the file."""
    found = [norm(p) for g in song["genre"] for p in re.split(r"[;,]|(?<=\w)/(?=\w)", g)]
    return {g for g in found if g and g not in TOP}


songs = json.load(open("work/songs.json"))
classes = json.load(open("models/discogs400.json"))["classes"]
styles = [c.split("---")[1] for c in classes]
known = {s.lower() for s in styles}
got = np.load(f"work/{sys.argv[1]}.npz")
heard = np.load("work/effnet-new.npz" if sys.argv[1].endswith("-new") else "work/effnet.npz")
# Tags that name the small model's own answer in its order came from it or its like: no yardstick.
echo = set()
for i, p in zip(heard["song"], heard["style"]):
    tags = [g.strip().lower() for v in songs[i]["genre"] for g in v.split(";")]
    best = [styles[k].lower() for k in np.argsort(-p)[:6]]
    if all(t in best for t in tags) and [t for t in best if t in tags] == tags and (
            len(tags) > 1 or tags[0] == best[0]):
        echo.add(i)
n = collections.Counter()
wrong, conf = collections.Counter(), []
for i, p in zip(got["song"], got["style"]):
    song, order = songs[i], np.argsort(-p)
    tags = own(song)
    top = [styles[k] for k in order[:3]]
    if "--show" in sys.argv:
        print(song["artist"][0][:22], "-", song["title"][0][:28], "|", "; ".join(song["genre"])[:44], "|",
              ", ".join(f"{classes[k].split('---')[1]} {p[k]:.2f}" for k in order[:4]))
    n["songs"] += 1
    if i in echo:
        n["tags like the small model's answer, left out"] += 1
        continue
    if not tags & known:
        n["no tag the model knows"] += 1
        continue
    n["judged"] += 1
    first, any3 = norm(top[0]) in tags, any(norm(t) in tags for t in top)
    n["first right"] += first
    n["one of three right"] += any3
    conf.append((p[order[0]], first))
    if not any3:
        wrong[(top[0], "; ".join(sorted(tags & known)))] += 1
for k, v in n.items():
    print(k, v, f"{v / n['judged']:.0%}" if "right" in k else "")
conf.sort(reverse=True)
for k in range(0, len(conf), max(1, len(conf) // 4)):
    part = conf[k:k + len(conf) // 4]
    print(f"confidence {part[-1][0]:.2f}-{part[0][0]:.2f}: first right {np.mean([c[1] for c in part]):.0%} of {len(part)}")
print(wrong.most_common(40))
