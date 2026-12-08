#!/usr/bin/env python3
"""listen.py [new]: the small model (Discogs-EffNet) over the songs of work/sample.json, or over 800 others, with Essentia's own
audio front end, and the five mood heads on its embeddings. Writes the song's mean of the 400 styles, the
embeddings and the moods to work/effnet.npz (work/effnet-new.npz)."""
import json
import multiprocessing
import random
import subprocess
import sys
import time

import essentia
import essentia.standard as es
import numpy as np
import onnxruntime

essentia.log.infoActive = essentia.log.warningActive = False

# The column that says yes: the models' files order them differently.
MOODS = {"aggressive": 0, "happy": 0, "party": 1, "relaxed": 1, "sad": 1}
FRAME, HOP, PATCH, PATCH_HOP = 512, 256, 128, 64


def mel(path):
    """96 log mel bands at 16 kHz, one row every 256 samples."""
    # ffmpeg decodes: Essentia's MonoLoader crashes on some of the files.
    command = ["ffmpeg", "-v", "error", "-i", path, "-map", "0:a:0", "-ac", "1", "-ar", "16000", "-f", "f32le", "-"]
    audio = np.frombuffer(subprocess.run(command, capture_output=True, check=True).stdout, dtype=np.float32)
    bands = es.TensorflowInputMusiCNN()
    return np.array([bands(f) for f in es.FrameGenerator(audio, frameSize=FRAME, hopSize=HOP, startFromZero=True)],
                    dtype=np.float32)


def patches(path):
    """The bands in patches of 128 rows, one every 64 (about 1 s)."""
    rows = mel(path)
    return np.stack([rows[s:s + PATCH] for s in range(0, len(rows) - PATCH + 1, PATCH_HOP)])


def wanted():
    """The songs to run over, and what the results' file is called after the model's name."""
    songs = json.load(open("work/songs.json"))
    first = json.load(open("work/sample.json"))
    if sys.argv[1:] == ["new"]:
        # The rules of choose.py were set on the first songs; these test them.
        rest = [i for i, s in enumerate(songs) if i not in set(first) and s["genre"] and 60 < s["seconds"] < 900]
        return [(i, songs[i]["path"]) for i in random.Random(6).sample(rest, 800)], "-new"
    return [(i, songs[i]["path"]) for i in first], ""


def start():
    global net, heads
    options = onnxruntime.SessionOptions()
    options.intra_op_num_threads = 1
    net = onnxruntime.InferenceSession("models/effnet.onnx", options)
    heads = {m: onnxruntime.InferenceSession(f"models/mood_{m}-discogs-effnet-1.onnx", options) for m in MOODS}


def song(job):
    i, path = job
    try:
        x = patches(path)
        began = time.monotonic()
        parts = [net.run(None, {"melspectrogram": x[k:k + 32]}) for k in range(0, len(x), 32)]
        styles, embeddings = (np.concatenate([p[k] for p in parts]) for k in (0, 1))
        moods = [heads[m].run(None, {"embeddings": embeddings})[0][:, yes].mean() for m, yes in MOODS.items()]
        return i, styles.mean(0), embeddings.mean(0), time.monotonic() - began, moods
    except (subprocess.CalledProcessError, ValueError) as e:
        print("song", i, type(e).__name__, str(e)[:80], file=sys.stderr)
        return i, None, None, 0, None


if __name__ == "__main__":
    jobs, suffix = wanted()
    with multiprocessing.Pool(4, start) as pool:
        got = [g for g in pool.imap_unordered(song, jobs) if g[1] is not None]
    np.savez_compressed(f"work/effnet{suffix}.npz", song=[g[0] for g in got], style=np.stack([g[1] for g in got]),
                        embedding=np.stack([g[2] for g in got]), mood=np.array([g[4] for g in got]))
    print("songs", len(got), "of", len(jobs), "seconds in the network, one thread:", round(np.mean([g[3] for g in got]), 1))
