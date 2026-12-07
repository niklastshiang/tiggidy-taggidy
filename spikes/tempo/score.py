#!/usr/bin/env python3
"""score.py DIR: Stickler's songs with a score, as work/score/{songs.json,paths.txt} for judge.py.

The tempo of a song is the one its score has for the longest time; in 6/8 and 12/8 (3/8) the beat
is the dotted quarter. A score at exactly 120, MIDI's value for "not said", is left out. Needs
`mido`. Reads DIR only.
"""
import glob
import json
import os
import sys
from collections import Counter

import mido

songs, unsaid = [], 0
for folder in sorted(glob.glob(os.path.join(sys.argv[1], "*/"))):
    audio = [p for e in ("flac", "mp3", "m4a") for p in sorted(glob.glob(os.path.join(folder, "*." + e)))]
    aligned = os.path.join(folder, "aligned.json")
    if not audio and os.path.exists(aligned):
        audio = [json.load(open(aligned))["audio"]]
    score = os.path.join(folder, "score.mid")
    if not audio or not os.path.exists(score):
        continue
    tempo, meter, last, held, meters = 500_000, (4, 4), 0.0, Counter(), Counter()
    now = 0.0
    for message in mido.MidiFile(score):
        now += message.time
        held[tempo] += message.time
        meters[meter] += message.time
        if message.type == "set_tempo":
            tempo = message.tempo
        elif message.type == "time_signature":
            meter = (message.numerator, message.denominator)
    meter = meters.most_common(1)[0][0]
    compound = meter[1] == 8 and meter[0] % 3 == 0
    if held.most_common(1)[0][0] == 500_000:
        unsaid += 1
        continue
    bpm = 60e6 / held.most_common(1)[0][0]
    songs.append({"path": audio[0], "bpm": bpm * (2 / 3 if compound else 1), "compound": compound,
                  "meter": meter, "steady": held.most_common(1)[0][1] / sum(held.values())})
os.makedirs("work/score", exist_ok=True)
json.dump(songs, open("work/score/songs.json", "w"))
open("work/score/paths.txt", "w").write("".join(s["path"] + "\n" for s in songs))
print(len(songs), "songs,", sum(s["compound"] for s in songs), "compound,", unsaid, "left out")
