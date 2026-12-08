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
