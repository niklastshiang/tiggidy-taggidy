"""Step 2: build fakes from the real lossless files (windows only, under CACHE/fakes).

Lossless fakes: window -> MP3 128 / 192 (libmp3lame, CBR) -> FLAC.
Lossy fakes:    window -> MP3 128 (not kept) -> MP3 320 and AAC 256 (native ffmpeg encoder).
Per song three windows are cut (same places as measure.py), each encoded on its own.
"""
import json, os, random, subprocess
from concurrent.futures import ThreadPoolExecutor
from common import *

FK = f"{CACHE}/fakes"
os.makedirs(FK, exist_ok=True)
corpus = json.load(open(f"{CACHE}/corpus.json"))
src = [x for x in corpus["lossless"] if x["sr"] <= 48000 and x["ch"] == 2 and x["dur"] > 30]
random.Random(SEED + 1).shuffle(src)
lossless_src, lossy_src = src[:150], src[150:250]


def ff(*a):
    subprocess.run(["ffmpeg", "-v", "error", "-y", *a], check=True)


def build(job):
    kind, i, x = job
    out = []
    for w, st in enumerate(window_starts(x["dur"])):
        b = f"{FK}/{kind}{i:03d}_w{w}"
        ff("-ss", f"{st:.3f}", "-t", str(WIN_S), "-i", x["path"], "-vn", "-c:a", "pcm_s16le", b + "_src.wav")
        if kind == "ll":
            for k in (128, 192):
                ff("-i", b + "_src.wav", "-c:a", "libmp3lame", "-b:a", f"{k}k", b + f"_{k}.mp3")
                ff("-i", b + f"_{k}.mp3", "-c:a", "flac", b + f"_mp3_{k}.flac")
                os.remove(b + f"_{k}.mp3")
        else:
            kb = "192k" if kind == "lz" else "128k"  # lz: the same chain from an MP3 at 192
            ff("-i", b + "_src.wav", "-c:a", "libmp3lame", "-b:a", kb, b + "_128.mp3")
            ff("-i", b + "_128.mp3", "-c:a", "libmp3lame", "-b:a", "320k", b + "_mp3_320.mp3")
            ff("-i", b + "_128.mp3", "-c:a", "aac", "-b:a", "256k", b + "_aac_256.m4a")
            os.remove(b + "_128.mp3")
        os.remove(b + "_src.wav")
    return i


jobs = [("ll", i, x) for i, x in enumerate(lossless_src)] + [("ly", i, x) for i, x in enumerate(lossy_src)]
if os.environ.get("ONLY_LZ"):
    jobs = [("lz", i, x) for i, x in enumerate(lossy_src[:60])]
with ThreadPoolExecutor(10) as ex:
    list(ex.map(build, jobs))
print("sources", len(lossless_src), len(lossy_src))
