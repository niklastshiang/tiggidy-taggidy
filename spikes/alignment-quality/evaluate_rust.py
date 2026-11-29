"""Tables for core/examples/evaluate_lyrics.rs: Rust pass A, pass B and the product rule against the
spike's A and B (work/preds). Usage: evaluate_rust.py <eval.tsv> <out_dir>   (uses only numpy)"""
import json, sys, pathlib
import numpy as np

WORK = pathlib.Path(__file__).parent / "work"
RTT = "Run_This_Town"

def read_eval(path):
    songs = []
    for row in open(path, encoding="utf-8").read().splitlines():
        c = row.split("\t", 4)
        if c[0] == "S": songs.append(dict(id=c[1], dur=float(c[3]), ref=[]))
        else: songs[-1]["ref"].append(float(c[1]))
    return songs

def read_out(path):
    t, r = {}, []
    for row in open(path, encoding="utf-8").read().splitlines():
        c = row.split("\t")
        num = lambda x: None if x == "-" else float(x) / 1000
        if c[0] == "T": t[c[1]] = float(c[2])
        else: r.append((num(c[2]), num(c[4]), num(c[5])))
    return t, r

def err(pred, ref):
    return np.array([abs(p - q) for p, q in zip(pred, ref) if p is not None])

def stats(e, n):
    if len(e) == 0: return None
    return dict(n=n, timed=len(e), median=np.median(e), mean=e.mean(), p05=(e <= .5).sum() / len(e),
                p10=(e <= 1).sum() / len(e), bad=(e > 3).sum() / len(e), untimed=1 - len(e) / n)

def fmt(d):
    if d is None: return "| - |"
    return f"| {d['n']} | {d['median']:.2f} | {d['mean']:.2f} | {100*d['p05']:.0f}% | {100*d['p10']:.0f}% | {100*d['bad']:.1f}% | {100*d['untimed']:.1f}% |"

def main():
    songs = read_eval(sys.argv[1]); out = pathlib.Path(sys.argv[2])
    rows = []  # per song: dict of pred lists
    for s in songs:
        t, r = read_out(out / f"{s['id']}.tsv")
        sp = {v: json.load(open(WORK / "preds" / f"{v}_{s['id']}.json"))["starts"] for v in "AB"}
        a = [x[1] for x in r]; b = [x[2] for x in r]; prod = [x[0] for x in r]
        rows.append(dict(id=s["id"], ref=s["ref"], t=t, A=a, B=b, P=prod, sA=sp["A"], sB=sp["B"],
                         # the spike's product rule, same agreement (<= 1 s) on its own times
                         sP=[x if (x is not None and y is not None and abs(x - y) <= 1) else None for x, y in zip(sp["A"], sp["B"])]))
    heads = "| Song | Lines | Median (s) | Mean (s) | <=0.5 s | <=1 s | >3 s | untimed |\n|---|---|---|---|---|---|---|---|"
    for name, sel in (("all 12 songs", rows), ("without Run This Town", [r for r in rows if RTT not in r["id"]])):
        print(f"\n## {name}\n")
        for var, label in (("A", "Rust pass A"), ("sA", "spike A"), ("B", "Rust pass B"), ("sB", "spike B"),
                           ("P", "Rust product rule (A when A, B agree <= 1 s)"), ("sP", "spike data, same rule")):
            print(f"\n### {label}\n\n{heads}")
            for r in sel:
                print(f"| {r['id'][:48]} " + fmt(stats(err(r[var], r["ref"]), len(r["ref"]))))
            pooled = np.concatenate([err(r[var], r["ref"]) for r in sel]); n = sum(len(r["ref"]) for r in sel)
            print("| **pooled** " + fmt(stats(pooled, n)))
    print("\n## Rust vs spike, per line (same variable, seconds apart)\n\n| Pass | median diff | share > 0.1 s | share > 0.5 s | lines None in one only |\n|---|---|---|---|---|")
    for v, sv in (("A", "sA"), ("B", "sB")):
        d, none = [], 0
        for r in rows:
            for x, y in zip(r[v], r[sv]):
                if (x is None) != (y is None): none += 1
                elif x is not None: d.append(abs(x - y))
        d = np.array(d); print(f"| {v} | {np.median(d):.3f} | {100*(d>.1).mean():.1f}% | {100*(d>.5).mean():.1f}% | {none} |")
    print("\n## Run time (s)\n\n| Song | audio | decode alone | through separation | MMS pass A (+resample, open) | MMS pass B | align + rest | total | x real time |\n|---|---|---|---|---|---|---|---|---|")
    tot = {}
    for r, s in zip(rows, songs):
        t = r["t"]
        print(f"| {r['id'][:48]} | {s['dur']:.0f} | {t['decode_alone']:.1f} | {t['through_separation']:.1f} | {t['mms_pass_a_incl_resample_open']:.1f} | {t['mms_pass_b']:.1f} | {t['alignment_and_rest']:.1f} | {t['total']:.1f} | {t['total']/s['dur']:.2f} |")
        for k, v in t.items(): tot[k] = tot.get(k, 0) + v
    dur = sum(s["dur"] for s in songs)
    print(f"| **sum** | {dur:.0f} | {tot['decode_alone']:.0f} | {tot['through_separation']:.0f} | {tot['mms_pass_a_incl_resample_open']:.0f} | {tot['mms_pass_b']:.0f} | {tot['alignment_and_rest']:.0f} | {tot['total']:.0f} | {tot['total']/dur:.2f} |")

if __name__ == "__main__":
    main()
