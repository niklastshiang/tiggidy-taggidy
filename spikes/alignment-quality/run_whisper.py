"""Variant C transcription. Usage: run_whisper.py <tiny|base> <mix|vocals> [song_id ...]"""
import json, sys, time
import numpy as np
from faster_whisper import WhisperModel
from common import *

def main():
    model_name, src = sys.argv[1], sys.argv[2]; sel = sys.argv[3:]
    (WORK / "whisper").mkdir(exist_ok=True)
    model = WhisperModel(model_name, device="cpu", compute_type="int8", cpu_threads=THREADS)
    for s in json.load(open(WORK / "songs.json")):
        if sel and s["id"] not in sel: continue
        out = WORK / "whisper" / f"{model_name}_{src}_{s['id']}.json"
        if out.exists(): continue
        audio = np.load(WORK / ("mix" if src == "mix" else "vocals") / f"{s['id']}.npy")
        t = time.time()
        segs, info = model.transcribe(audio, language=s["lang"], word_timestamps=True, beam_size=5,
                                      vad_filter=False, condition_on_previous_text=False)
        words = []
        for sg in segs:
            for w in sg.words or []:
                words.append([w.word, w.start, w.end, w.probability])
        el = time.time() - t
        json.dump(dict(seconds=el, words=words), open(out, "w"), ensure_ascii=False)
        print(model_name, src, s["id"], round(el, 1), len(words), flush=True)

if __name__ == "__main__":
    main()
