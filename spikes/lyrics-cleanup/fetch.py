#!/usr/bin/env python3
"""LRCLIB's lyrics for the songs in work/songs.json, into work/lrclib.jsonl (outside git).

One request at a time, one a second; sends title, artist and length only. Can be started again:
songs already asked for are left out. Stops at the tenth failure in a row.
"""
import json
import time
import urllib.error
import urllib.parse
import urllib.request

OUT = "work/lrclib.jsonl"
songs = json.load(open("work/songs.json"))
try:
    done = {json.loads(line)["song"] for line in open(OUT)}
except FileNotFoundError:
    done = set()
failures = 0
with open(OUT, "a") as out:
    for i, song in enumerate(songs):
        if i in done or not song["title"] or not song["artist"]:
            continue
        query = {"track_name": song["title"], "artist_name": song["artist"], "duration": song["len"]}
        request = urllib.request.Request(
            "https://lrclib.net/api/get?" + urllib.parse.urlencode(query),
            headers={"User-Agent": "lyrics-cleanup-check/1"},
        )
        start = time.monotonic()
        answer = None
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                got = json.load(response)
            answer = {"synced": got.get("syncedLyrics"), "plain": got.get("plainLyrics")}
        except urllib.error.HTTPError as error:
            if error.code == 404:
                answer = {}
        except (OSError, ValueError):
            pass
        if answer is None:
            failures += 1
            if failures == 10:
                raise SystemExit("ten failures in a row")
            time.sleep(10)
            continue
        failures = 0
        out.write(json.dumps({"song": i, **answer}, ensure_ascii=False) + "\n")
        out.flush()
        time.sleep(max(0, 1 - (time.monotonic() - start)))
