"""Pooled metrics per genre group (Run This Town excluded: its reference is shifted by ~3 s)."""
import json
import evaluate as E
from common import *
songs = json.load(open(WORK / "songs.json"))
songs = [s for s in songs if "Run_This_Town" not in s["id"]]
groups = {"electronic": ["electronic"], "rap (3 German)": ["rap"], "pop+rock": ["pop", "rock"]}
def mms(v):
    return lambda s, l: (lambda d: (d["starts"], d["conf"]))(json.load(open(WORK / "preds" / f"{v}_{s['id']}.json")))
def wh(m, src):
    def f(s, lines):
        d = json.load(open(WORK / "whisper" / f"{m}_{src}_{s['id']}.json"))
        r = E.match_lines([l[1] for l in lines], [l[2] for l in lines], d["words"]); return [x[0] for x in r], [x[1] for x in r]
    return f
V = {"A": mms("A"), "B": mms("B"), "C-tiny-mix": wh("tiny", "mix"), "C-base-mix": wh("base", "mix"), "C-base-vocals": wh("base", "vocals")}
print("| Group | Variant | Lines | Median (s) | Mean (s) | <=0.5 s | <=1.0 s | >3 s (aligned) | No ts |\n|---|---|---|---|---|---|---|---|---|")
for g, names in groups.items():
    ss = [s for s in songs if s["group"] in names]
    for k, f in V.items():
        t = E.evaluate_variant(f, ss)["total"]
        print(f"| {g} | {k} | {t['n_lines']} | {t['median']:.2f} | {t['mean']:.2f} | {100*t['p05_all']:.0f}% | {100*t['p10_all']:.0f}% | {100*t['bad']:.0f}% | {100*t['unaligned']:.0f}% |")
