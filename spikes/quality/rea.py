"""Recompute estimator (a) only, into the jsonl of measure.py (when (a) changed, (b) and the timings stay)."""
import json, sys
from concurrent.futures import ProcessPoolExecutor
from common import *
import estimators as E, measure
js = list(measure.jobs())
def f(r):
    group, key, claimed, sr, ch, files, starts = js[r["i"]]
    wins = [decode(p, st, sr).mean(axis=1) for p, st in zip(files, starts)]
    wins = [w for w in wins if len(w) >= E.NFFT * 4]
    r["simple"] = {str(k): v for k, v in E.simple_cutoffs(E.spectrum(wins), sr).items()}
    r.pop("i"); r["key"] = key
    return r
if __name__ == "__main__":
    rs = [dict(json.loads(l), i=i) for i, l in enumerate(open(f"{CACHE}/all.jsonl"))]
    with ProcessPoolExecutor(10) as ex:
        out = list(ex.map(f, rs, chunksize=4))
    open(f"{CACHE}/all.jsonl", "w").write("".join(json.dumps(r) + "\n" for r in out))
    print("done")
