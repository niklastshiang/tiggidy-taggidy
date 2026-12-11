"""Step 5: count decode errors per file with ffmpeg (stand-in for the core's skipped_packets).
Counts only (no names are printed): writes CACHE/damage.json = {path: n_error_lines}."""
import json, os, subprocess
from concurrent.futures import ThreadPoolExecutor
from common import *

files = sorted(os.path.join(d, f) for d, _, fs in os.walk(MUSIC) for f in fs
               if f.lower().endswith((".flac", ".m4a", ".wav", ".mp3")))


def errs(p):
    r = subprocess.run(["ffmpeg", "-v", "error", "-nostdin", "-i", p, "-vn", "-f", "null", "-"], capture_output=True, text=True)
    return p, len([l for l in r.stderr.splitlines() if l.strip()])

with ThreadPoolExecutor(6) as ex:
    res = dict(ex.map(errs, files))
json.dump(res, open(f"{CACHE}/damage.json", "w"))
print("files", len(res), "with errors", sum(v > 0 for v in res.values()))
