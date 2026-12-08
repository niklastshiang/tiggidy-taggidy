#!/usr/bin/env python3
"""known.py: how many songs of work/musicbrainz.jsonl have a genre more precise than a top category, and where from."""
import json

WIDE = {"electronic", "hip hop", "rock", "pop", "metal", "dance", "edm", "electronica", "rap", "r&b", "alternative", "indie",
        "classical", "jazz", "blues", "folk", "soul", "funk", "reggae", "country", "latin", "electro", "ambient", "instrumental"}


def precise(found, least=1):
    return [g for g, n in found or [] if g not in WIDE and n >= least]


if __name__ == "__main__":
    rows = [json.loads(line) for line in open("work/musicbrainz.jsonl")]
    n = len(rows)
    print("songs", n, "found", sum(r["found"] for r in rows))
    for k in ("recording", "group", "artist"):
        print(f"  {k}: any genre {sum(bool(r.get(k)) for r in rows)}, a precise one {sum(bool(precise(r.get(k))) for r in rows)}")
    print("  precise from the recording or its album:", sum(bool(precise(r.get("recording")) or precise(r.get("group"))) for r in rows))
    print("  with the artist too:", sum(any(precise(r.get(k)) for k in ("recording", "group", "artist")) for r in rows))
