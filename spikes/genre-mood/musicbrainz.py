#!/usr/bin/env python3
"""musicbrainz.py N: what MusicBrainz knows as genres for N songs of work/songs.json (picked with a fixed
seed into work/sample.json), into work/musicbrainz.jsonl. At most one request a second. Close to the
app's rule (SPEC-identify): the same title and artist, a length within 3 s, and the genres of up to three
such recordings together. Prints counts, no song."""
import json
import os
import random
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = "https://musicbrainz.org/ws/2/"
last = 0.0


def get(path, **query):
    global last
    url = BASE + path + "?" + urllib.parse.urlencode({**query, "fmt": "json"})
    for attempt in range(30):
        time.sleep(max(0, last + 1.1 - time.monotonic()))
        last = time.monotonic()
        try:
            request = urllib.request.Request(url, headers={"User-Agent": "genre-coverage-script/1.0"})
            return json.load(urllib.request.urlopen(request, timeout=30))
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return {}
            time.sleep(min(60, 5 * (attempt + 1)))
        except (urllib.error.URLError, TimeoutError, ConnectionError):
            time.sleep(min(60, 5 * (attempt + 1)))
    raise SystemExit("MusicBrainz does not answer")


def quoted(text):
    return '"' + re.sub(r'(["\\])', r"\\\1", text) + '"'


def plain(text):
    text = re.sub(r"\s*[(\[](feat|ft)\.? .*?[)\]]", "", text, flags=re.I)
    return "".join(c for c in text.casefold() if c.isalnum())


def genres(entity):
    found = sorted(entity.get("genres", []), key=lambda g: -g["count"])
    return [[g["name"], g["count"]] for g in found if g["count"] > 0]


def main():
    songs = json.load(open("work/songs.json"))
    if not os.path.exists("work/sample.json"):
        known = [i for i, s in enumerate(songs) if s["title"] and s["artist"] and s["genre"] and s["seconds"] > 60]
        json.dump(random.Random(5).sample(known, int(sys.argv[1])), open("work/sample.json", "w"))
    sample = json.load(open("work/sample.json"))
    out = "work/musicbrainz.jsonl"
    done = {json.loads(line)["song"] for line in open(out)} if os.path.exists(out) else set()
    artists = {}
    with open(out, "a") as sink:
        for i in sample:
            if i in done:
                continue
            song = songs[i]
            artist = re.split(r";| feat\.? | ft\.? ", song["artist"][0], flags=re.I)[0].strip()
            title = re.sub(r"\s*[(\[](feat|ft)\.? .*?[)\]]", "", song["title"][0], flags=re.I).strip()
            found = get("recording", query=f"recording:{quoted(title)} AND artist:{quoted(artist)}", limit=10)
            hits = [r for r in found.get("recordings", []) if plain(r["title"]) == plain(title)
                    and abs((r.get("length") or 0) / 1000 - song["seconds"]) <= 3][:3]
            row = {"song": i, "found": bool(hits)}
            if hits:
                hit = hits[0]
                total = {}
                for r in hits:
                    for name, count in genres(get("recording/" + r["id"], inc="genres")):
                        total[name] = total.get(name, 0) + count
                row["recording"] = sorted(total.items(), key=lambda g: -g[1])
                groups = [g["release-group"] for r in hits for g in r.get("releases", []) if "release-group" in g]
                groups.sort(key=lambda g: "Compilation" in g.get("secondary-types", []))
                if groups:
                    row["group"] = genres(get("release-group/" + groups[0]["id"], inc="genres"))
                who = hit["artist-credit"][0]["artist"]["id"]
                if who not in artists:
                    artists[who] = genres(get("artist/" + who, inc="genres"))
                row["artist"] = artists[who]
            sink.write(json.dumps(row, ensure_ascii=False) + "\n")
            sink.flush()
    rows = [json.loads(line) for line in open(out)]
    print("songs", len(rows), "found", sum(r["found"] for r in rows))
    for k in ("recording", "group", "artist"):
        print(k, "has genres", sum(bool(r.get(k)) for r in rows))
    print("any", sum(any(r.get(k) for k in ("recording", "group", "artist")) for r in rows))


if __name__ == "__main__":
    main()
