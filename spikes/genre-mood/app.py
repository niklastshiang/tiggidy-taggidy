#!/usr/bin/env python3
"""app.py: the app's own listening (the Rust core, task genre-mood-5) against the spike's, which heard the same songs
through Essentia's mel bands and ffmpeg's decoder. Prints counts and shares, no song.

    app.py list [new]      writes work/app-list[-new].tsv for core/examples/hear_songs.rs
    app.py compare [new] [file.tsv]   reads work/app[-new].tsv (or the file given), which that program wrote,
                           and compares: the moods with the Jamendo head's (work/jamendo[-new].npz), the genres
                           with MAEST's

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
import jamendo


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
    suffix = "-new" if "new" in sys.argv[2:] else ""
    given = [a for a in sys.argv[2:] if a.endswith(".tsv")]
    songs = json.load(open("work/songs.json"))
    small, large = np.load(f"work/effnet{suffix}.npz"), np.load(f"work/maest{suffix}.npz")
    if sys.argv[1] == "list":
        with open(f"work/app-list{suffix}.tsv", "w", encoding="utf-8") as out:
            for i in small["song"]:
                out.write(f"{i}\t{songs[i]['path']}\n")
        print("songs", len(small["song"]))
        return
    moods, styles, errors, seconds = read(given[0] if given else f"work/app{suffix}.tsv")
    print("songs", len(small["song"]), "| the app heard: moods", len(moods), "styles", len(styles), "| not heard:", dict(errors))
    print("seconds a song on this PC, one thread, median: moods", round(float(np.median(seconds["M"])), 1),
          "styles", round(float(np.median(seconds["S"])), 1))

    # The moods: the head's 56 means against the spike's (jamendo.py), and what each chooses from them.
    names, _, limit, _ = jamendo.load()  # the thresholds of the 800 songs, as rule 6 has them
    kept = [names.index(m) for m in jamendo.MOODS]
    spike = np.load(f"work/jamendo{suffix}.npz")
    theirs = dict(zip(spike["song"], spike["tags"]))
    both = [i for i in theirs if i in moods]
    ours = {i: jamendo.choose(moods[i], names, limit) for i in both}
    spikes = {i: jamendo.choose(theirs[i], names, limit) for i in both}
    same = sum(ours[i][0] == spikes[i][0] for i in both)
    same_set = sum(set(ours[i]) == set(spikes[i]) for i in both)
    same_order = sum(ours[i] == spikes[i] for i in both)
    apart = np.array([np.abs(moods[i][kept] - theirs[i][kept]) for i in both])
    print(f"moods, {len(both)} songs: main mood the same: {same} ({same / len(both):.1%}); same set of moods: "
          f"{same_set} ({same_set / len(both):.1%}), in the same order: {same_order}; numbers apart over the "
          f"{len(kept)} classes: median {np.median(apart):.5f}, largest {apart.max():.5f}")
    main_mood = collections.Counter(ours[i][0] for i in both)
    size = collections.Counter(len(ours[i]) for i in both)
    print("  main mood:", {m: f"{main_mood[m] / len(both):.0%}" for m in jamendo.MOODS if main_mood[m]},
          "moods a song:", dict(sorted(size.items())))
    spike_mood = collections.Counter(spikes[i][0] for i in both)
    print("  the spike's:", {m: f"{spike_mood[m] / len(both):.0%}" for m in jamendo.MOODS if spike_mood[m]})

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
