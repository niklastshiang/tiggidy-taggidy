#!/usr/bin/env python3
"""songs.py MUSIC: every song under MUSIC with its title, artist, album, genres and moods, read only,
into work/songs.json (one entry per title and artist). Prints counts, no song."""
import collections
import json
import os
import re
import sys

import mutagen

KEYS = {
    "title": ("TIT2", "title", "\xa9nam"),
    "artist": ("TPE1", "artist", "\xa9ART"),
    "album": ("TALB", "album", "\xa9alb"),
    "genre": ("TCON", "genre", "\xa9gen"),
    "mood": ("TMOO", "mood", "TXXX:MOOD", "TXXX:mood", "----:com.apple.iTunes:MOOD"),
}


def values(tags, keys):
    out = []
    for key in keys:
        try:
            got = tags.get(key)
        except (KeyError, ValueError):
            continue
        if got is None:
            continue
        got = got.genres if key == "TCON" else getattr(got, "text", got)
        for v in got if isinstance(got, (list, tuple)) else [got]:
            v = v.decode("utf-8", "replace") if isinstance(v, bytes) else str(v)
            out += [p.strip() for p in v.split("\0") if p.strip()]
    return list(dict.fromkeys(out))


songs, seen = [], set()
for folder, _, names in sorted(os.walk(os.path.expanduser(sys.argv[1]))):
    for name in sorted(names):
        if not re.search(r"\.(mp3|flac|m4a|opus|ogg)$", name, re.I):
            continue
        path = os.path.join(folder, name)
        try:
            file = mutagen.File(path)
        except mutagen.MutagenError:
            file = None
        if file is None:
            print("unreadable: 1")
            continue
        got = {k: values(file.tags or {}, keys) for k, keys in KEYS.items()}
        key = (" ".join(got["title"]).lower(), " ".join(got["artist"]).lower())
        if key in seen and key != ("", ""):
            continue
        seen.add(key)
        songs.append({"path": path, "seconds": round(file.info.length, 1), **got})
json.dump(songs, open("work/songs.json", "w"), ensure_ascii=False)
print("songs", len(songs))
for k in KEYS:
    print(k, sum(bool(s[k]) for s in songs))
for k in ("genre", "mood"):
    print(k, collections.Counter(v for s in songs for v in s[k]).most_common(70))
