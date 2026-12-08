#!/usr/bin/env python3
"""choose.py: from the models' numbers to the one to three genres and moods a song would get. A draft of the
rules for the spec. Run alone, it scores the genres against the files' tags and counts the moods."""
import collections
import json

import numpy as np

# No genre a listener would look for, a language or a place rather than a sound, or too wide.
DROP = {"K-pop", "J-pop", "Experimental", "Vocal", "Ballad", "Spoken Word", "Instrumental", "Electro", "Parody", "Novelty",
        "Comedy", "Screw", "Halftime", "Bassline", "Neo-Classical", "Conscious", "Hip Hop", "Non-Music", "Leftfield",
        "Soundtrack", "Score", "Theme", "Abstract", "Modern", "Contemporary", "Radioplay", "Dialogue", "Monolog"}
NAME = {"Gangsta": "Gangsta Rap", "Thug Rap": "Gangsta Rap", "Drum n Bass": "Drum and Bass", "Prog Rock": "Progressive Rock",
        "Hardcore Hip-Hop": "Hardcore Hip Hop", "Thrash": "Thrash Metal", "Psy-Trance": "Psytrance"}
# What a mood's number has to reach to say something about a song: most songs of the sample have "party" at 0.87.
MOOD = {"aggressive": 0.65, "happy": 0.45, "party": 0.95, "relaxed": 0.40, "sad": 0.18}
classes = json.load(open("models/discogs400.json"))["classes"]


def genres(p, second=0.35, part=0.6):
    """The best style, and up to two more that are sure on their own and close to the first."""
    best = {}
    for c, v in zip(classes, p):
        parent, name = c.split("---")
        if name in DROP or parent in ("Non-Music", "Stage & Screen", "Children's"):
            continue
        if name == "Hardcore" and parent == "Rock":
            name = "Hardcore Punk"
        name = NAME.get(name, name)
        best[name] = max(best.get(name, 0), float(v))
    order = sorted(best.items(), key=lambda g: -g[1])
    return [order[0]] + [g for g in order[1:3] if g[1] >= second and g[1] >= part * order[0][1]]


def moods(row):
    ratio = sorted(((float(v) / MOOD[n], n) for n, v in zip(MOOD, row)), reverse=True)
    return [n for k, (r, n) in enumerate(ratio[:3]) if k == 0 or r >= 1]


if __name__ == "__main__":
    import sys
    sys.argv[1:] = ["effnet"]
    import contextlib
    import io
    with contextlib.redirect_stdout(io.StringIO()):
        from judge import echo, norm, own, songs
    norms = {"gangsta rap": "gangsta", "drum and bass": "drum n bass", "hardcore hip hop": "hardcore hip-hop"}
    for name in ("effnet", "maest"):
        got, n, names = np.load(f"work/{name}.npz"), collections.Counter(), collections.Counter()
        for i, p in zip(got["song"], got["style"]):
            mine = genres(p)
            names.update(g for g, _ in mine)
            n["genres"] += len(mine)
            n["songs"] += 1
            tags = own(songs[i])
            if i in echo or not tags:
                continue
            right = [norms.get(norm(g), norm(g)) in tags for g, _ in mine]
            n["judged"] += 1
            n["first"] += right[0]
            n["any"] += any(right)
            n["more"] += len(right) - 1
            n["more right"] += sum(right[1:])
        print(f"{name}: {n['genres'] / n['songs']:.2f} genres a song; of {n['judged']}: first right {n['first'] / n['judged']:.0%}, "
              f"any {n['any'] / n['judged']:.0%}; second and third right {n['more right']} of {n['more']}")
        print("  ", len(names), "names:", names.most_common(45))
    count, size = collections.Counter(), collections.Counter()
    for row in np.load("work/effnet.npz")["mood"]:
        got = moods(row)
        count.update(got)
        size[len(got)] += 1
    print("moods", dict(count), "per song", dict(size))
