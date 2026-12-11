"""Step 3: cutoffs of the real corpus and of the fakes -> CACHE/<out>.jsonl (per-song values stay in the cache).
usage: measure.py <out> [workers] [limit]"""
import glob, json, os, sys, time
from concurrent.futures import ProcessPoolExecutor
import numpy as np
from common import *
import estimators as E


def one(job):
    group, key, claimed, sr, ch, files, starts = job
    t0 = time.perf_counter()
    wins, mid_e, side_e = [], 1e-20, 1e-20
    for f, st in zip(files, starts):
        a = decode(f, st, sr)
        if len(a) < NFFT * 4:
            continue
        m = a.mean(axis=1)
        mid_e += float((m ** 2).sum()); side_e += float((((a[:, 0] - a[:, 1]) / 2) ** 2).sum())
        wins.append(m)
    t_dec = time.perf_counter() - t0
    if not wins:
        return dict(group=group, key=key, claimed=claimed, sr=sr, ok=False)
    t0 = time.perf_counter(); db = E.spectrum(wins); t_fft = time.perf_counter() - t0
    t0 = time.perf_counter(); s = E.simple_cutoffs(db, sr); t_a = time.perf_counter() - t0
    t0 = time.perf_counter(); img = E.to_image(db); mc = E.mornye_cutoff(img, sr / 2); t_b = time.perf_counter() - t0
    n = sum(len(w) for w in wins)
    return dict(group=group, key=key, claimed=claimed, sr=sr, ch=ch, ok=True, secs=n / sr, frames=int(db.shape[0]),
                rms_db=10 * np.log10(mid_e / n + 1e-20), side_db=10 * np.log10(side_e / mid_e),
                simple={str(k): v for k, v in s.items()}, mornye=mc,
                t_decode=t_dec, t_fft=t_fft, t_simple=t_a, t_mornye=t_b)


def jobs():
    c = json.load(open(f"{CACHE}/corpus.json"))
    for kind in ("lossless", "lossy"):
        for i, x in enumerate(c[kind]):
            yield (f"real_{kind}", f"r{kind[:5]}{i:03d}", x["codec"] + str(x["kbps"]), x["sr"], x["ch"],
                   [x["path"]] * len(window_starts(x["dur"])), window_starts(x["dur"]))
    seen = {}
    for p in sorted(glob.glob(f"{CACHE}/fakes/*_w0_mp3_*")) + sorted(glob.glob(f"{CACHE}/fakes/*_w0_aac_*")):
        b = os.path.basename(p)
        tag = b.split("_w0_")[1].rsplit(".", 1)[0]
        pre = b.split("_w0_")[0]
        files = sorted(glob.glob(f"{CACHE}/fakes/{pre}_w?_{tag}.*"))
        grp = {"ll": "fake_lossless", "ly": "fake_lossy", "lz": "fake_lossy192"}[pre[:2]]
        yield (grp, f"{pre}_{tag}", tag, probe(files[0])["sr"], 2, files, [0.0] * len(files))


if __name__ == "__main__":
    out, workers = sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 10
    lim = int(sys.argv[3]) if len(sys.argv) > 3 else None
    js = list(jobs())[:lim]
    mode = "w"
    if os.environ.get("ONLY_GROUP"):  # measure one more group and append it to <out>.jsonl
        js = [j for j in js if j[0] == os.environ["ONLY_GROUP"]]
        mode = "a"
    with ProcessPoolExecutor(workers) as ex, open(f"{CACHE}/{out}.jsonl", mode) as fo:
        for r in ex.map(one, js, chunksize=2):
            fo.write(json.dumps(r) + "\n")
    print("done", len(js))
