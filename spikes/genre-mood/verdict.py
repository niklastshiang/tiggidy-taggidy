#!/usr/bin/env python3
"""verdict.py: the owner's verdict of 2026-12-08 on the 30 songs of work/urteil-sent.json (main genre, main mood)."""
import json

WRONG = set("A1 B1 A3 A6 B6 S6 B7 A8 B9 A12 B16 A18 A20 B21 A24 A25 B25 B26 A29 B29".split())
rows = list(enumerate(json.load(open("work/urteil-sent.json")), 1))


def right(kind, songs):
    return f"{sum(f'{kind}{n}' not in WRONG for n, _ in songs)} of {len(songs)}"


known = [x for x in rows if x[1]["M"]]
rest = [x for x in rows if not x[1]["M"]]
print("MusicBrainz", right("M", known), "| mood", right("S", rows))
for kind, name in (("A", "small (EffNet)"), ("B", "large (MAEST)")):
    total = sum(f"M{n}" not in WRONG for n, _ in known) + sum(f"{kind}{n}" not in WRONG for n, _ in rest)
    print(f"{name}: alone {right(kind, rows)}; where MusicBrainz knows nothing {right(kind, rest)}; MusicBrainz first: {total} of 30")
print("both models wrong:", [n for n, _ in rows if {f"A{n}", f"B{n}"} <= WRONG])
same = [x for x in rows if x[1]["A"][0] == x[1]["B"][0]]
print("both name the same:", len(same), "right", right("A", same))

print("\nRound 2: the 58 songs of the sample without a precise genre from the recording, its album or its artist")
WRONG2 = set(("a2 a3 a6 a7 b8 a10 a12 b12 a13 a17 b17 a19 b19 a20 c20 S21 a22 S23 a24 c24 a26 a29 b29 b30 a31 S31 a32 S33 a35 "
              "c38 b39 S39 a42 b42 b44 b46 a47 a48 S48").split())
songs = {}
for n, r in rest:
    songs[r["song"]] = {k: f"{k}{n}" not in WRONG for k in "AB"}
moods = []
for n, r in enumerate(json.load(open("work/urteil2-sent.json")), 1):
    for k, (_, sources) in zip("abc", r["genres"]):
        for source in sources:
            songs.setdefault(r["song"], {})[source] = f"{k}{n}" not in WRONG2
    if r["S"]:
        moods.append(f"S{n}" not in WRONG2)
artist = [s for s in songs.values() if "M" in s]
none = [s for s in songs.values() if "M" not in s]
print("songs", len(songs), "| with the artist's genre", len(artist), "| without", len(none), "| mood", sum(moods), "of", len(moods))
for what, part in (("all", songs.values()), ("artist known", artist), ("artist unknown", none)):
    print(f"  {what}:", ", ".join(f"{name} {sum(s[k] for s in part if k in s)} of {sum(k in s for s in part)}"
                                  for k, name in (("M", "artist"), ("A", "small"), ("B", "large"))))
for k, name in (("A", "small"), ("B", "large")):
    print(f"  {name} alone {sum(s[k] for s in songs.values())}, the artist first, then {name}: {sum(s.get('M', s[k]) for s in songs.values())} of {len(songs)}")
only = [(s["A"], s["B"]) for s in songs.values()]
print("  only the small right", only.count((True, False)), "| only the large right", only.count((False, True)))
