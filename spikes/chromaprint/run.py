"""identify-1: rusty-chromaprint against fpcalc over the owner's files, both looked up at AcoustID.

Run inside the toolbox (fpcalc is there): python3 run.py. Reads ~/Musik/Sync only; writes the
per-file details (paths, recording ids) to work/, which stays out of git, and prints a summary
without file names. The application key is read from ~/.gradle/gradle.properties and sent only
as a form field; it is never printed, nor is a raw answer.
"""

import json
import random
import subprocess
import time
import urllib.parse
import urllib.request
from pathlib import Path

MUSIC = Path.home() / "Musik" / "Sync"
HERE = Path(__file__).parent
FP = HERE / "fp" / "target" / "release" / "chromaprint-spike"
WORK = HERE / "work"
PICK = {"mp3": 13, "flac": 7, "m4a": 1}
ALSO = {"opus": 3}  # the core does not decode Opus: text only (SPEC-identify rule 9)
AGENT = "Tiggidy-Taggidy/spike (https://github.com/niklastshiang/tiggidy-taggidy)"


def app_key():
    for line in (Path.home() / ".gradle" / "gradle.properties").read_text().splitlines():
        name, _, value = line.partition("=")
        if name.strip() == "tiggidy.acoustid.client":
            return value.strip()
    raise SystemExit("no tiggidy.acoustid.client")


def pick():
    chosen = []
    rng = random.Random(2026_12_06)
    for ext, count in {**PICK, **ALSO}.items():
        files = sorted(p for p in MUSIC.rglob("*") if p.suffix.lower() == "." + ext)
        chosen += [(ext, p) for p in rng.sample(files, min(count, len(files)))]
    return chosen


def fpcalc(path):
    plain = subprocess.run(["fpcalc", "-json", str(path)], capture_output=True, text=True)
    raw = subprocess.run(["fpcalc", "-raw", "-plain", str(path)], capture_output=True, text=True)
    if plain.returncode != 0:
        return None
    answer = json.loads(plain.stdout)
    return int(answer["duration"]), answer["fingerprint"], [int(x) for x in raw.stdout.split(",")]


def ours(path):
    line = subprocess.run([str(FP), str(path)], capture_output=True, text=True).stdout.strip()
    parts = line.split("\t")
    if parts[0] == "error":
        return parts[1]
    return int(parts[0]), parts[1], [int(x) for x in parts[2].split(",")]


def bit_error(a, b):
    n = min(len(a), len(b))
    return sum(bin(x ^ y).count("1") for x, y in zip(a, b)) / (32 * n) if n else 1.0


last = [0.0]


def lookup(key, duration, fingerprint):
    """The top recording and its score, or an error code; never the raw answer."""
    wait = 0.5 - (time.monotonic() - last[0])
    if wait > 0:
        time.sleep(wait)
    form = urllib.parse.urlencode(
        {"client": key, "meta": "recordings", "duration": duration, "fingerprint": fingerprint,
         "format": "json"}
    ).encode()
    request = urllib.request.Request(
        "https://api.acoustid.org/v2/lookup", data=form, headers={"User-Agent": AGENT}
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            answer = json.load(response)
    except urllib.error.HTTPError as e:
        try:
            error = json.load(e).get("error", {})
            return {"error": f"HTTP {e.code} code {error.get('code')}"}
        except ValueError:
            return {"error": f"HTTP {e.code}"}
    finally:
        last[0] = time.monotonic()
    if answer.get("status") != "ok":
        return {"error": f"status {answer.get('status')} code {answer.get('error', {}).get('code')}"}
    for result in sorted(answer.get("results", []), key=lambda r: -r.get("score", 0)):
        recordings = result.get("recordings") or []
        if recordings:
            return {"recording": recordings[0]["id"], "score": round(result["score"], 3)}
    return {"recording": None, "score": None}


def main():
    key = app_key()
    WORK.mkdir(exist_ok=True)
    rows = []
    for number, (ext, path) in enumerate(pick(), 1):
        theirs, mine = fpcalc(path), ours(path)
        row = {"n": number, "format": ext, "path": str(path)}
        if theirs is None:
            row["fpcalc"] = "error"
        if isinstance(mine, str):
            row["ours"] = mine
        if theirs is not None and not isinstance(mine, str):
            row["duration"] = [theirs[0], mine[0]]
            row["items"] = [len(theirs[2]), len(mine[2])]
            row["bit_error"] = round(bit_error(theirs[2], mine[2]), 4)
            row["fpcalc"] = lookup(key, theirs[0], theirs[1])
            row["ours"] = lookup(key, mine[0], mine[1])
            row["same"] = (
                row["fpcalc"].get("recording") is not None
                and row["fpcalc"].get("recording") == row["ours"].get("recording")
            )
        rows.append(row)
        brief = {k: v for k, v in row.items() if k != "path"}
        for side in ("fpcalc", "ours"):
            if isinstance(brief.get(side), dict) and brief[side].get("recording"):
                brief[side] = {"found": True, "score": brief[side]["score"]}
        print(json.dumps(brief))
    (WORK / "results.json").write_text(json.dumps(rows, indent=1))
    compared = [r for r in rows if "same" in r]
    found = [r for r in compared if r["fpcalc"].get("recording")]
    print(f"compared {len(compared)}, fpcalc found {len(found)}, "
          f"same top recording {sum(r['same'] for r in compared)}")


if __name__ == "__main__":
    main()
