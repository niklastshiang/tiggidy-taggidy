#!/usr/bin/env python3
"""artists.py: for the sample's songs whose recording MusicBrainz does not find, the genres of the artist alone:
taken when exactly one artist has the name and genres, or one has the name with a search score 20 above the next.
Into work/artists.json. Prints counts, no song."""
import json
import re

from known import precise
from musicbrainz import genres, get, plain, quoted

songs = json.load(open("work/songs.json"))
rows = [r for r in map(json.loads, open("work/musicbrainz.jsonl")) if not r["found"]]
out, why = {}, {"no such artist": 0, "several": 0, "no genre": 0}
for r in rows:
    name = re.split(r";| feat\.? | ft\.? | & | with |, ", songs[r["song"]]["artist"][0], flags=re.I)[0].strip()
    found = [a for a in get("artist", query=f"artist:{quoted(name)}", limit=10).get("artists", []) if plain(a["name"]) == plain(name)]
    if not found:
        why["no such artist"] += 1
        continue
    if len(found) > 1 and found[0]["score"] - found[1]["score"] < 20:
        why["several"] += 1
        continue
    got = genres(get("artist/" + found[0]["id"], inc="genres"))
    if not precise(got):
        why["no genre"] += 1
        continue
    out[r["song"]] = got
json.dump(out, open("work/artists.json", "w"), ensure_ascii=False)
print("recording not found", len(rows), "| precise genres from the artist", len(out), "|", why)
