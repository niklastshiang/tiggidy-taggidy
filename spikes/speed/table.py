"""The tables of accuracy.sh: how far each variant's line starts are from LRCLIB's, against the
app's own way (`demucs`). Usage: table.py <eval.tsv> <out dir>   (standard library only)"""
import pathlib
import statistics
import sys

SHIFTED = "Run_This_Town"  # LRCLIB's times are about 3 s off for the owner's file (lyrics-9)
ELECTRONIC = ("Sefa", "God_Save", "adore_Hardcore", "Welcome_to_the_Club")


def read(eval_file, out):
    songs = []
    for row in pathlib.Path(eval_file).read_text(encoding="utf-8").splitlines():
        kind, *rest = row.split("\t")
        if kind == "S":
            songs.append({"id": rest[0], "seconds": float(rest[2]), "ref": []})
        else:
            songs[-1]["ref"].append(float(rest[0]))
    done = []
    for song in songs:
        file = pathlib.Path(out) / f"{song['id']}.tsv"
        if not file.exists():
            print(f"not measured yet: {song['id']}")
            continue
        song.update(T={}, G={}, R={})
        for row in file.read_text(encoding="utf-8").splitlines():
            kind, variant, *rest = row.split("\t")
            if kind == "R":
                at = None if rest[1] == "-" else float(rest[1])
                song["R"].setdefault(variant, []).append(at)
            else:
                song[kind][variant] = [None if x == "-" else float(x) for x in rest]
        done.append(song)
    return done


def errors(songs, variant):
    """The distance of every line; a line without a time counts as far off."""
    return [
        abs(at - ref) if at is not None else float("inf")
        for song in songs
        for at, ref in zip(song["R"][variant], song["ref"], strict=True)
    ]


def share(values, test):
    return 100 * sum(map(test, values)) / len(values)


def accuracy(title, songs):
    if not songs:
        return
    lines = sum(len(s["ref"]) for s in songs)
    print(f"\n## {title} ({len(songs)} songs, {lines} lines)\n")
    print("| Way | Median (s) | within 0.5 s | within 1 s | more than 3 s off | moved over 0.5 s against the app |")
    print("|---|---|---|---|---|---|")
    base = [at for s in songs for at in s["R"]["demucs"]]
    for variant in songs[0]["R"]:
        e = errors(songs, variant)
        now = [at for s in songs for at in s["R"][variant]]
        moved = [
            abs(a - b) if None not in (a, b) else float(a is not b) for a, b in zip(now, base)
        ]
        print(
            f"| {variant} | {statistics.median(e):.2f} | {share(e, lambda x: x <= 0.5):.1f} % "
            f"| {share(e, lambda x: x <= 1):.1f} % | {share(e, lambda x: x > 3):.1f} % "
            f"| {share(moved, lambda x: x > 0.5):.1f} % |"
        )


def guards(songs):
    print("\n## The guards (the app writes nothing below 0.4 agreement or 0.05 confidence)\n")
    print("| Way | lowest agreement | lowest confidence | highest agreement with another song's text |")
    print("|---|---|---|---|")
    for variant in songs[0]["G"]:
        own, sure, other = zip(*(s["G"][variant] for s in songs), strict=True)
        wrong = [x for x in other if x is not None]
        print(
            f"| {variant} | {min(x if x is not None else 0 for x in own):.2f} | {min(sure):.2f} "
            f"| {f'{max(wrong):.2f}' if wrong else '-'} |"
        )


def times(songs):
    minutes = sum(s["seconds"] for s in songs) / 60
    print("\n## Time on this computer, and the pieces left out\n")
    print("| Way | separation, s per minute of song | pass A, s per minute | pieces left out |")
    print("|---|---|---|---|")
    for variant in songs[0]["T"]:
        separation, speech, left_out, pieces = map(sum, zip(*(s["T"][variant] for s in songs)))
        print(
            f"| {variant} | {separation / minutes:.1f} | {speech / minutes:.1f} "
            f"| {left_out:.0f} of {pieces:.0f} |"
        )


def main():
    songs = read(*sys.argv[1:])
    if not songs:
        sys.exit("no song has been measured")
    fair = [s for s in songs if SHIFTED not in s["id"]]
    hard = [s for s in fair if any(name in s["id"] for name in ELECTRONIC)]
    accuracy("All songs but Run This Town", fair)
    accuracy("Hard electronic music alone, where the separation matters most", hard)
    accuracy("Every song", songs)
    guards(songs)
    times(songs)


if __name__ == "__main__":
    main()
