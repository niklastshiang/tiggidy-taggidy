#!/usr/bin/env python3
"""app.py: the app's own listening (the Rust core, task genre-mood-5) against the spike's, which heard the same songs
through Essentia's mel bands and ffmpeg's decoder. Prints counts and shares, no song.

    app.py list [new]      writes work/app-list[-new].tsv for core/examples/hear_songs.rs
    app.py compare [new]   reads work/app[-new].tsv, which that program wrote, and compares

Between the two, from the repository's root, with ORT_DYLIB_PATH set (scripts/onnxruntime.sh):

    cargo run --release --example hear_songs -- spikes/genre-mood/work/app-list.tsv spikes/genre-mood/models \\
        spikes/genre-mood/work/app.tsv 10
"""
import collections
import contextlib
import io
import json
import sys

import numpy as np

import choose

MOODS = list(choose.MOOD)


def read(path):
    """The app's rows: moods and styles by song, the errors, and the seconds each took."""
    moods, styles, errors, seconds = {}, {}, collections.Counter(), {"M": [], "S": []}
    for row in open(path, encoding="utf-8"):
        song, what, a, b = row.rstrip("\n").split("\t")
        if what == "E":
            errors[(a, b)] += 1
            continue
        seconds[what].append(float(a))
        (moods if what == "M" else styles)[int(song)] = np.array(b.split(), dtype=np.float32)
    return moods, styles, errors, seconds


def main():
    suffix = "-new" if sys.argv[2:] == ["new"] else ""
    songs = json.load(open("work/songs.json"))
    small, large = np.load(f"work/effnet{suffix}.npz"), np.load(f"work/maest{suffix}.npz")
    if sys.argv[1] == "list":
        with open(f"work/app-list{suffix}.tsv", "w", encoding="utf-8") as out:
            for i in small["song"]:
                out.write(f"{i}\t{songs[i]['path']}\n")
        print("songs", len(small["song"]))
        return
    moods, styles, errors, seconds = read(f"work/app{suffix}.tsv")
    print("songs", len(small["song"]), "| the app heard: moods", len(moods), "styles", len(styles), "| not heard:", dict(errors))
    print("seconds a song on this PC, one thread, median: moods", round(float(np.median(seconds["M"])), 1),
          "styles", round(float(np.median(seconds["S"])), 1))

    # The moods, against Essentia's bands on the same network.
    theirs = dict(zip(small["song"], small["mood"]))
    both = [i for i in theirs if i in moods]
    same = sum(choose.moods(moods[i])[0] == choose.moods(theirs[i])[0] for i in both)
    same_all = sum(choose.moods(moods[i]) == choose.moods(theirs[i]) for i in both)
    apart = np.array([np.abs(moods[i] - theirs[i]).max() for i in both])
    print(f"main mood the same: {same} of {len(both)} ({same / len(both):.1%}); all moods the same: {same_all}; "
          f"numbers apart: median {np.median(apart):.4f}, largest {apart.max():.4f}")
    main_mood = collections.Counter(choose.moods(moods[i])[0] for i in both)
    size = collections.Counter(len(choose.moods(moods[i])) for i in both)
    print("  main mood:", {m: f"{main_mood[m] / len(both):.0%}" for m in MOODS}, "moods a song:", dict(sorted(size.items())))
    spike_mood = collections.Counter(choose.moods(theirs[i])[0] for i in both)
    print("  the spike's:", {m: f"{spike_mood[m] / len(both):.0%}" for m in MOODS})

    # The styles: the model's order to the order of discogs400.json, as maest.py does.
    labels = json.load(open("models/maest_config.json"))["id2label"]
    order = [[labels[str(k)] for k in range(400)].index(c) for c in choose.classes]
    ours = {i: p[order] for i, p in styles.items()}
    theirs = dict(zip(large["song"], large["style"]))
    both = [i for i in theirs if i in ours]
    first = lambda p: choose.genres(p)[0][0]
    names = lambda p: [g for g, _ in choose.genres(p)]
    same = sum(first(ours[i]) == first(theirs[i]) for i in both)
    same_all = sum(names(ours[i]) == names(theirs[i]) for i in both)
    apart = np.array([np.abs(ours[i] - theirs[i]).max() for i in both])
    print(f"main genre the same: {same} of {len(both)} ({same / len(both):.1%}); all genres the same: {same_all}; "
          f"scores apart: median {np.median(apart):.4f}, largest {apart.max():.4f}")

    # The spike's yardstick (compare.py): the files' own precise genres.
    sys.argv[1:] = ["effnet" + suffix]
    with contextlib.redirect_stdout(io.StringIO()):
        from judge import echo, known, norm, own
    alias = {"gangsta rap": "gangsta", "drum and bass": "drum n bass", "hardcore hip hop": "hardcore hip-hop"}
    ids = [i for i in both if i not in echo and own(songs[i]) & known]

    def hit(p, i):
        got = [alias.get(norm(g), norm(g)) for g in names(p)]
        return got[0] in own(songs[i]), any(g in own(songs[i]) for g in got)

    for who, source in (("the app", ours), ("the spike", theirs)):
        hits = [hit(source[i], i) for i in ids]
        print(f"against the files' genres, {len(ids)} songs, {who}: first {np.mean([h[0] for h in hits]):.1%}, "
              f"any {np.mean([h[1] for h in hits]):.1%}")


if __name__ == "__main__":
    main()
