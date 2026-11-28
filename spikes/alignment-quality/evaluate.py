"""Compute all metrics from work/preds and work/whisper; write work/metrics.json and work/tables.md."""
import json, math
import numpy as np
from rapidfuzz import fuzz
from common import *

THR = 0.6

def match_lines(lines_raw, lines_norm, words, thr=THR):
    """Monotonic line -> transcript-word-window matching. Returns (start or None, similarity) per line."""
    W = [(norm_text(w[0]), w[1]) for w in words]
    W = [(t, s) for t, s in W if t]
    nW, nL = len(W), len(lines_norm)
    cache = {}
    def sim(i, a, b):
        k = (i, a, b)
        if k not in cache:
            cache[k] = fuzz.ratio(lines_norm[i], "".join(t for t, _ in W[a:b])) / 100
        return cache[k]
    NEG = -1e9
    f = np.full((nL + 1, nW + 1), NEG); f[0, :] = 0  # f[i][p]: best score for lines < i, consuming words < p (prefix max)
    back = {}
    for i in range(nL):
        nw = max(1, len(lines_raw[i].split()))
        row = np.full(nW + 1, NEG)
        # skip line
        row[:] = f[i]
        for p in range(nW + 1):
            back[(i + 1, p)] = ("skip", p)
        for a in range(nW):
            if f[i, a] <= NEG / 2: continue
            for k in range(max(1, nw - 2), nw + 4):
                b = a + k
                if b > nW: break
                sc = sim(i, a, b)
                if sc >= thr and f[i, a] + (sc - thr) > row[b]:
                    row[b] = f[i, a] + (sc - thr); back[(i + 1, b)] = ("match", a)
        # allow skipping words (prefix max)
        for p in range(1, nW + 1):
            if row[p - 1] > row[p]:
                row[p] = row[p - 1]; back[(i + 1, p)] = ("word", p - 1)
        f[i + 1] = row
    # backtrack
    res = [(None, 0.0)] * nL
    i, p = nL, int(np.argmax(f[nL]))
    while i > 0:
        kind, q = back[(i, p)]
        if kind == "skip": i -= 1; p = q
        elif kind == "word": p = q
        else:
            a = q; b = p
            res[i - 1] = (W[a][1], sim(i - 1, a, b)); i -= 1; p = a
    return res

def stats(err, signed):
    err = np.asarray(err, float)
    return dict(n=int(len(err)), median=float(np.median(err)), mean=float(err.mean()),
                p03=float((err <= 0.3).mean()), p05=float((err <= 0.5).mean()), p10=float((err <= 1.0).mean()),
                bad=float((err > 3).mean()), offset=float(np.median(signed)))

def evaluate_variant(pred_fn, songs):
    per, allerr, allsigned, allconf, allsong = {}, [], [], [], []
    tot_lines = 0; tot_unal = 0
    per_lines_all = []
    for s in songs:
        lines = parse_lrc(load_lrclib(s["rel"])["lrclib"]["syncedLyrics"])
        ref = np.array([l[0] for l in lines])
        starts, conf = pred_fn(s, lines)
        ok = [i for i, t in enumerate(starts) if t is not None]
        err = np.array([abs(starts[i] - ref[i]) for i in ok]); sg = np.array([starts[i] - ref[i] for i in ok])
        n = len(lines)
        d = stats(err, sg) if len(ok) else None
        if d:
            d["n_lines"] = n; d["unaligned"] = 1 - len(ok) / n
            # all-lines denominators (unaligned count as misses)
            d["p03_all"] = float((err <= 0.3).sum() / n); d["p05_all"] = float((err <= 0.5).sum() / n); d["p10_all"] = float((err <= 1.0).sum() / n)
            off = float(np.median(sg))
            d["median_after_offset"] = float(np.median(np.abs(sg - off)))
            d["p05_after_offset"] = float((np.abs(sg - off) <= 0.5).mean())
            d["bad_after_offset"] = float((np.abs(sg - off) > 3).mean())
            d["bad_all"] = float((err > 3).sum() / n)
        per[s["id"]] = d
        allerr += list(err); allsigned += list(sg); allconf += [conf[i] for i in ok]; allsong += [s["id"]] * len(ok)
        tot_lines += n; tot_unal += n - len(ok)
        per_lines_all.append((s["id"], np.array([conf[i] for i in ok]), err, sg))
    allerr = np.array(allerr)
    tot = stats(allerr, allsigned); tot["n_lines"] = tot_lines; tot["unaligned"] = tot_unal / tot_lines
    tot["p03_all"] = float((allerr <= 0.3).sum() / tot_lines); tot["p05_all"] = float((allerr <= 0.5).sum() / tot_lines); tot["p10_all"] = float((allerr <= 1.0).sum() / tot_lines)
    tot["bad_all"] = float((allerr > 3).sum() / tot_lines)
    # median over songs of per-song median offset-corrected error, pooled after-offset
    pa = []
    for sid, c, e, sg in per_lines_all:
        if len(e): pa += list(np.abs(sg - np.median(sg)))
    pa = np.array(pa); tot["median_after_offset"] = float(np.median(pa)); tot["p05_after_offset"] = float((pa <= 0.5).mean()); tot["bad_after_offset"] = float((pa > 3).mean())
    # confidence test: bottom 20 % per song (by confidence), pooled
    flagged_bad = flagged = bad_total = 0
    from itertools import chain
    scores, bads = [], []
    for sid, c, e, sg in per_lines_all:
        if len(e) < 5: continue
        k = max(1, math.ceil(0.2 * len(e))); idx = np.argsort(c)[:k]
        flagged += k; flagged_bad += int((e[idx] > 3).sum()); bad_total += int((e > 3).sum())
        scores += list(c); bads += list(e > 3)
    conf = dict(flagged=flagged, bad_in_flagged=flagged_bad, share_bad_in_flagged=flagged_bad / flagged if flagged else None,
                bad_total=bad_total, recall=flagged_bad / bad_total if bad_total else None, base_rate_bad=bad_total / max(1, len(scores)))
    # AUROC: does low confidence rank bad lines lower
    scores, bads = np.array(scores), np.array(bads)
    if 0 < bads.sum() < len(bads):
        order = scores.argsort().argsort() + 1
        n1 = bads.sum(); n0 = len(bads) - n1
        auc = (order[~bads].sum() - n0 * (n0 + 1) / 2) / (n0 * n1)  # P(conf(good) > conf(bad))
        conf["auroc"] = float(auc)
    return dict(per_song=per, total=tot, confidence=conf)

def main():
    songs = json.load(open(WORK / "songs.json"))
    P = WORK / "preds"
    def pred_mms(v):
        def f(s, lines):
            d = json.load(open(P / f"{v}_{s['id']}.json")); return d["starts"], d["conf"]
        return f
    def pred_whisper(model, src, thr=THR):
        def f(s, lines):
            d = json.load(open(WORK / "whisper" / f"{model}_{src}_{s['id']}.json"))
            r = match_lines([l[1] for l in lines], [l[2] for l in lines], d["words"], thr)
            return [x[0] for x in r], [x[1] for x in r]
        return f
    variants = {"A": pred_mms("A"), "B": pred_mms("B")}
    for m in ("tiny", "base"):
        for src in ("mix", "vocals"):
            if all((WORK / "whisper" / f"{m}_{src}_{s['id']}.json").exists() for s in songs):
                variants[f"C-{m}-{src}"] = pred_whisper(m, src)
                for thr in (0.5, 0.7):
                    variants[f"C-{m}-{src}@{thr}"] = pred_whisper(m, src, thr)
    out = {k: evaluate_variant(f, songs) for k, f in variants.items()}
    EXC = "Sommer_Chillax_Jay_Z_Rihanna_Kanye_West_Run_This_Town_mp3"
    songs_ex = [s for s in songs if s["id"] != EXC]
    out_ex = {k: evaluate_variant(f, songs_ex) for k, f in variants.items()}
    # timing
    tim = {s["id"]: json.load(open(P / f"timing_align_{s['id']}.json")) for s in songs}
    dur = sum(s["file_duration"] for s in songs)
    T = {"audio_seconds": dur}
    T["A"] = sum(t["decode44k"] + t["demucs"] + t["resample_vocals"] + t["mms_emissions_vocals"] + t["viterbi_vocals"] for t in tim.values())
    T["A_demucs_only"] = sum(t["demucs"] for t in tim.values())
    T["B"] = sum(t["decode16k"] + t["mms_emissions_mix"] + t["viterbi_mix"] for t in tim.values())
    T["B_mms_only"] = sum(t["mms_emissions_mix"] for t in tim.values())
    for m in ("tiny", "base"):
        for src in ("mix", "vocals"):
            files = [WORK / "whisper" / f"{m}_{src}_{s['id']}.json" for s in songs]
            if all(f.exists() for f in files):  # a Whisper run that was not made is left out
                T[f"whisper-{m}-{src}"] = sum(json.load(open(f))["seconds"] for f in files)
    json.dump(dict(metrics=out, metrics_excl_run_this_town=out_ex, timing=T, per_song_timing=tim), open(WORK / "metrics.json", "w"), indent=1)
    # tables
    L = []
    f2 = lambda x: "-" if x is None else f"{x:.2f}"
    pc = lambda x: "-" if x is None else f"{100*x:.0f}%"
    L.append("| Variant | Lines | Median err (s) | Mean err (s) | <=0.3 s | <=0.5 s | <=1.0 s | >3 s (of aligned) | >3 s (of all lines) | No timestamp | Median err after per-song offset (s) |")
    L.append("|---|---|---|---|---|---|---|---|---|---|---|")
    for k, v in out.items():
        t = v["total"]
        L.append(f"| {k} | {t['n_lines']} | {f2(t['median'])} | {f2(t['mean'])} | {pc(t['p03_all'])} | {pc(t['p05_all'])} | {pc(t['p10_all'])} | {pc(t['bad'])} | {pc(t['bad_all'])} | {pc(t['unaligned'])} | {f2(t['median_after_offset'])} |")
    L.append("")
    L.append("Confidence test (bottom 20 % of lines per song by confidence):\n")
    L.append("| Variant | Base rate >3 s | >3 s in flagged 20 % | Share of all >3 s lines caught | AUROC (conf of good > bad) |")
    L.append("|---|---|---|---|---|")
    for k, v in out.items():
        c = v["confidence"]
        L.append(f"| {k} | {pc(c['base_rate_bad'])} | {pc(c['share_bad_in_flagged'])} ({c['bad_in_flagged']}/{c['flagged']}) | {pc(c['recall'])} ({c['bad_in_flagged']}/{c['bad_total']}) | {f2(c.get('auroc'))} |")
    for k, v in out.items():
        L.append(f"\n### Per song: {k}\n")
        L.append("| Song | Group | Lines | Median err | Mean err | <=0.3 | <=0.5 | <=1.0 | >3 s (aligned) | No ts | Median signed offset |")
        L.append("|---|---|---|---|---|---|---|---|---|---|---|")
        for s in songs:
            d = v["per_song"][s["id"]]
            if d is None: L.append(f"| {s['artist']} - {s['title']} | {s['group']} | - | no line aligned |"); continue
            L.append(f"| {s['artist']} - {s['title']} | {s['group']} | {d['n_lines']} | {f2(d['median'])} | {f2(d['mean'])} | {pc(d['p03_all'])} | {pc(d['p05_all'])} | {pc(d['p10_all'])} | {pc(d['bad'])} | {pc(d['unaligned'])} | {d['offset']:+.2f} |")
    L.append("\n### Sensitivity: all songs except Run This Town (reference shifted by ~2.9 s)\n")
    L.append("| Variant | Lines | Median err | Mean err | <=0.3 | <=0.5 | <=1.0 | >3 s (aligned) | No ts | >3 s in flagged 20 % | share of >3 s caught | AUROC |")
    L.append("|---|---|---|---|---|---|---|---|---|---|---|---|")
    for k, v in out_ex.items():
        t = v["total"]; c = v["confidence"]
        L.append(f"| {k} | {t['n_lines']} | {f2(t['median'])} | {f2(t['mean'])} | {pc(t['p03_all'])} | {pc(t['p05_all'])} | {pc(t['p10_all'])} | {pc(t['bad'])} | {pc(t['unaligned'])} | {pc(c['share_bad_in_flagged'])} | {pc(c['recall'])} | {f2(c.get('auroc'))} |")
    L.append("\n### Share of lines >3 s off after removing each song's median offset (all songs)\n")
    for k, v in out.items(): L.append(f"- {k}: {pc(v['total']['bad_after_offset'])}")
    L.append("\n### Timing (s, summed over %d songs, %.0f s of audio)\n" % (len(songs), dur))
    for k, v in T.items(): L.append(f"- {k}: {v:.1f}")
    open(WORK / "tables.md", "w").write("\n".join(L))
    print("\n".join(L[:40 + len(out)]))

if __name__ == "__main__":
    main()
