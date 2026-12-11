"""Step 1: probe every file under ~/Musik read-only and pick the real corpus (fixed seed)."""
import json, os, random, sys
from concurrent.futures import ThreadPoolExecutor
from common import *

files = [os.path.join(d, f) for d, _, fs in os.walk(MUSIC) for f in fs
         if f.lower().endswith((".flac", ".m4a", ".wav", ".mp3"))]
files.sort()
with ThreadPoolExecutor(8) as ex:
    facts = list(ex.map(probe, files))
lossless, lossy, other = [], [], 0
for p, f in zip(files, facts):
    if not f:
        other += 1; continue
    f["path"] = p
    if f["codec"] in ("flac", "alac") or f["codec"].startswith("pcm_"):
        lossless.append(f)
    elif (f["codec"] == "mp3" and f["kbps"] >= 256) or (f["codec"] == "aac" and f["kbps"] >= 192):
        lossy.append(f)
rng = random.Random(SEED)
pick = lambda l: rng.sample(l, min(300, len(l)))
corpus = dict(lossless=pick(lossless), lossy=pick(lossy))
json.dump(corpus, open(f"{CACHE}/corpus.json", "w"))
print("files probed", len(files), "unprobeable", other)
print("eligible lossless", len(lossless), "lossy", len(lossy))
for k, v in corpus.items():
    from collections import Counter
    print(k, len(v), Counter((x["codec"], x["sr"]) for x in v).most_common(), "mono", sum(x["ch"] == 1 for x in v))
