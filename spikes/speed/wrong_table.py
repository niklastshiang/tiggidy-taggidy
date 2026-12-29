"""The table of wrong_texts.sh: how often another song's text would pass the app's guards.
Usage: wrong_table.py <eval.tsv> <out dir>   (standard library only)"""
import pathlib
import sys

# The app writes only when both are reached (core/src/lyrics/align.rs).
AGREEMENT_FLOOR = 0.4
CONFIDENCE_FLOOR = 0.05
BASE = "demucs"


def value(text):
    return None if text == "-" else float(text)


def read(eval_file, out):
    """The songs' ids, and {(way, song, text's song): (agreement, confidence)}."""
    rows = pathlib.Path(eval_file).read_text(encoding="utf-8").splitlines()
    ids = [row.split("\t")[1] for row in rows if row.startswith("S\t")]
    pairs, missing = {}, []
    for song in ids:
        file = pathlib.Path(out) / f"{song}.tsv"
        if not file.exists():
            missing.append(song)
            continue
        for row in file.read_text(encoding="utf-8").splitlines():
            _, way, text, agreement, confidence = row.split("\t")
            pairs[way, song, text] = (value(agreement), value(confidence))
    return ids, missing, pairs


def over(values):
    return values[0] is not None and values[0] >= AGREEMENT_FLOOR


def written(values):
    return over(values) and values[1] is not None and values[1] >= CONFIDENCE_FLOOR


def show(x):
    return "-" if x is None else f"{x:.3f}"


def both(values):
    return f"agreement {show(values[0])}, confidence {show(values[1])}"


def report(missing, pairs):
    ways = list(dict.fromkeys(way for way, _, _ in pairs))
    wrong = {key: v for key, v in pairs.items() if key[1] != key[2]}
    lines = [f"not measured yet: {song}" for song in missing]
    lines += [
        "",
        "## Another song's text",
        "",
        f"The app writes only when agreement >= {AGREEMENT_FLOOR} and confidence >= {CONFIDENCE_FLOOR}.",
        "",
        "| Way | pairs | agreement >= 0.4 | pass both limits (written wrongly) | highest agreement |",
        "|---|---|---|---|---|",
    ]
    for way in ways:
        mine = [v for key, v in wrong.items() if key[0] == way]
        highest = max((v[0] for v in mine if v[0] is not None), default=None)
        lines.append(
            f"| {way} | {len(mine)} | {sum(map(over, mine))} | {sum(map(written, mine))} "
            f"| {show(highest)} |"
        )
    for way in ways:
        high = [(key, v) for key, v in wrong.items() if key[0] == way and over(v)]
        lines += ["", f"## {way}", "", f"Pairs with agreement >= {AGREEMENT_FLOOR}:", ""]
        lines += [
            f"- {song} with the text of {text}: {both(v)}"
            f"{', passes both limits' if written(v) else ''}"
            for (_, song, text), v in high
        ] or ["- none"]
        if way == BASE:
            continue
        lines += ["", f"Below {AGREEMENT_FLOOR} with {BASE} but not with {way}:", ""]
        lines += [
            f"- {song} with the text of {text}: {show(v[0])}, "
            f"{BASE} {show(wrong[BASE, song, text][0])}"
            for (_, song, text), v in high
            if not over(wrong[BASE, song, text])
        ] or ["- none"]
    lines += [
        "",
        "## Each song's own text, to compare with the G rows of work/accuracy",
        "",
        "| Way | song | agreement | confidence |",
        "|---|---|---|---|",
    ]
    lines += [
        f"| {way} | {song} | {show(v[0])} | {show(v[1])} |"
        for way in ways
        for (name, song, text), v in pairs.items()
        if name == way and song == text
    ]
    return "\n".join(lines)


def main():
    _, missing, pairs = read(*sys.argv[1:])
    if not pairs:
        sys.exit("no song has been measured")
    print(report(missing, pairs))


if __name__ == "__main__":
    main()
