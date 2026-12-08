#!/usr/bin/env python3
"""maest.py: the larger model (MAEST, 30 s, quantised, 92 MB) over the same songs: three windows of 30 s around
1/4, 1/2 and 3/4 of the song, the mean of their styles. Writes work/maest.npz."""
import json
import multiprocessing
import time

import numpy as np
import onnxruntime

import listen

LENGTH = 1876


def start():
    global net
    options = onnxruntime.SessionOptions()
    options.intra_op_num_threads = 1
    net = onnxruntime.InferenceSession("models/maest_model_quantized.onnx", options)


def song(job):
    i, path = job
    mel = listen.mel(path)
    if len(mel) < LENGTH:
        mel = np.pad(mel, ((0, LENGTH - len(mel)), (0, 0)))
    mel = (mel - 2.06755686098554) / (1.268292820667291 * 2)
    began = time.monotonic()
    logits = [net.run(None, {"input_values": mel[None, s:s + LENGTH].astype(np.float32)})[0][0]
              for s in sorted({int((len(mel) - LENGTH) * q) for q in (0.25, 0.5, 0.75)})]
    return i, (1 / (1 + np.exp(-np.array(logits)))).mean(0), time.monotonic() - began


if __name__ == "__main__":
    songs = json.load(open("work/songs.json"))
    jobs = [(i, songs[i]["path"]) for i in json.load(open("work/sample.json"))]
    with multiprocessing.Pool(8, start) as pool:
        got = list(pool.imap_unordered(song, jobs))
    labels = json.load(open("models/maest_config.json"))["id2label"]
    classes = json.load(open("models/discogs400.json"))["classes"]
    order = [[labels[str(k)] for k in range(400)].index(c) for c in classes]
    np.savez_compressed("work/maest.npz", song=[g[0] for g in got], style=np.stack([g[1] for g in got])[:, order])
    print("songs", len(got), "seconds in the network, one thread:", round(np.mean([g[2] for g in got]), 1))
