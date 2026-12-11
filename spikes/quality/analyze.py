"""Step 4: rates per estimator and rule set. Prints counts and rates only, no names or paths.
usage: analyze.py [list]  (list: describe the real files that come out red, without names)"""
import json, sys
import numpy as np
from common import *

R = [json.loads(l) for l in open(f"{CACHE}/all.jsonl")]
EST = {"mornye": lambda r: r["mornye"], **{f"simple{n}": (lambda n: lambda r: r["simple"][str(n)])(n) for n in (30, 40, 50, 60)}}


def cuts(group, est):
    return np.array([np.nan if EST[est](r) is None else EST[est](r) / 1000 for r in R if r["group"] == group])


def rates(est, real, fake, red, yellow):
    """red/yellow rates; a missing cutoff (None) is no verdict."""
    out = []
    for g in (real, fake):
        c = cuts(g, est)
        out.append((np.mean(c <= red) * 100, np.mean((c > red) & (c <= yellow)) * 100))
    return out


if __name__ == "__main__":
    for tag in ("mp3_128", "mp3_192", "mp3_320", "aac_256"):
        v = np.array([r["mornye"] / 1000 for r in R if r["group"].startswith("fake") and r["claimed"] == tag and r["mornye"]])
        if len(v):
            print(f"fake {tag}: n={len(v)} Mornye cutoff p5/p50/p95 kHz", np.round(np.percentile(v, [5, 50, 95]), 1))
    print("\nsweep (red <= R, yellow <= Y; kHz)  rows: est, real-red%, real-yellow%, fake-red%, fake-red+yellow%")
    for kind in ("lossless", "lossy"):
        print("==", kind)
        for est in EST:
            for red, yellow in [(16.5, 19), (16.5, 18.5), (16.5, 18), (16.5, 17.5), (16.5, 17), (16.5, 16.5), (17, 18.5), (17.5, 19), (17.5, 18.5), (18, 19.5), (18, 20), (18, 18.5)]:
                (rr, ry), (fr, fy) = rates(est, "real_" + kind, "fake_" + kind, red, yellow)
                print(f"{est:9s} R{red:<5} Y{yellow:<5} real red {rr:4.1f} yel {ry:4.1f} | fake red {fr:5.1f} red+yel {fr + fy:5.1f}")


def search():
    """For each estimator and kind: among (R, Y) with real red <= 1% and fake red+yellow >= 90%, the one with
    the fewest real yellow, then the most fake red."""
    print("\nbest rule sets (real red <= 1 %, fakes red+yellow >= 90 %), fewest real yellow, then most fake red")
    for kind in ("lossless", "lossy"):
        for est in EST:
            best = None
            for red in np.arange(15.5, 20.01, 0.25):
                for yellow in np.arange(red, 20.51, 0.25):
                    (rr, ry), (fr, fy) = rates(est, "real_" + kind, "fake_" + kind, red, yellow)
                    if rr <= 1.0 and fr + fy >= 90:
                        key = (ry, -fr)
                        if best is None or key < best[0]:
                            best = (key, red, yellow, rr, ry, fr, fr + fy)
            print(kind, est, "none fits" if best is None else
                  f"R<={best[1]:.2f} Y<={best[2]:.2f}: real red {best[3]:.1f} yel {best[4]:.1f}; fake red {best[5]:.1f} red+yel {best[6]:.1f}")


def describe(est="mornye", red=17.0):
    print("\nreal files with a cutoff <= red kHz (described, not named)")
    for r in R:
        if r["group"].startswith("real") and EST[est](r) is not None and EST[est](r) / 1000 <= red:
            print(f"  {r['group']}: claimed {r['claimed']}, {r['sr']} Hz, {r['ch']} ch, cutoff {EST[est](r)/1000:.1f} kHz, "
                  f"level {r['rms_db']:.0f} dBFS rms, side/mid {r['side_db']:.0f} dB, simple40 {r['simple']['40']/1000:.1f} kHz")


if __name__ == "__main__":
    search()
    describe()
    for g in ("real_lossless", "real_lossy"):
        n = [r for r in R if r["group"] == g and r["mornye"] is None]
        print(g, "Mornye gives no cutoff for", len(n), "files; their level dBFS:", [round(r["rms_db"]) for r in n])


def proposal():
    """Rates of the proposed rule sets, fakes split by how they were made."""
    print("\nproposals (Mornye estimator)")
    for kind, fakes in (("lossless", ["fake_lossless"]), ("lossy", ["fake_lossy", "fake_lossy192"])):
        for red, yellow in ((17.25, 19.0), (17.25, 18.0), (17.0, 19.0), (17.5, 19.0)):
            def rt(group, tag=None):
                c = np.array([np.nan if r["mornye"] is None else r["mornye"] / 1000 for r in R
                              if r["group"] == group and (tag is None or r["claimed"] == tag)])
                return len(c), np.mean(c <= red) * 100, np.mean((c > red) & (c <= yellow)) * 100
            n, a, b = rt("real_" + kind)
            line = f"{kind} R<={red} Y<={yellow}: real n={n} red {a:.1f} yel {b:.1f}"
            for g in fakes:
                for tag in sorted({r["claimed"] for r in R if r["group"] == g}):
                    n, a, b = rt(g, tag)
                    line += f" | {g}/{tag} n={n} red {a:.0f} yel {b:.0f}"
            print(line)
    for kind, fk in (("lossless", "fake_lossless"), ("lossy", "fake_lossy")):
        pass

if __name__ == "__main__":
    proposal()
