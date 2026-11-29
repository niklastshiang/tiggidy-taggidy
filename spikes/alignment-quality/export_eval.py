"""Exports the evaluated songs and reference lines for core/examples/evaluate_lyrics.rs.

Usage: export_eval.py <out.tsv>

One block per song of work/songs.json: a `S<TAB>id<TAB>path<TAB>duration_s<TAB>n_lines` row, then
n_lines rows `L<TAB>lrclib_start_s<TAB>text`, the lines exactly as evaluate.py scores them
(parse_lrc: lines with a letter after romanising, sorted by time).
"""
import json, sys
from common import *

def main():
    out = []
    for s in json.load(open(WORK / "songs.json")):
        lines = parse_lrc(load_lrclib(s["rel"])["lrclib"]["syncedLyrics"])
        out.append(f"S\t{s['id']}\t{MUSIC / s['rel']}\t{s['file_duration']}\t{len(lines)}")
        for t, raw, _ in lines:
            out.append(f"L\t{t!r}\t{' '.join(raw.split())}")
    open(sys.argv[1], "w").write("\n".join(out) + "\n")

if __name__ == "__main__":
    main()
