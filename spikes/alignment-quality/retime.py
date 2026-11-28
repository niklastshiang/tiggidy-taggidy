"""Clean re-timing on 3 songs, one process, nothing else started by us, 12 threads."""
import json, time, numpy as np
from run_align import *
from faster_whisper import WhisperModel
ids = ["Sprechgesang_Capital_Bra_Tilidin_mp3", "Sommer_Chillax_Alligatoah_Willst_du_flac", "Sommer_Chillax_Ed_Sheeran_Shape_of_You_mp3"]
songs = {s["id"]: s for s in json.load(open(WORK / "songs.json"))}
models = {m: WhisperModel(m, device="cpu", compute_type="int8", cpu_threads=THREADS) for m in ("tiny", "base")}
res = {}
for sid in ids:
    s = songs[sid]; r = {"audio_s": s["file_duration"]}
    lines = [l[2] for l in parse_lrc(load_lrclib(s["rel"])["lrclib"]["syncedLyrics"])]
    mix = np.load(WORK / "mix" / f"{sid}.npy"); voc = np.load(WORK / "vocals" / f"{sid}.npy")
    t = time.time(); w = decode(MUSIC / s["rel"], 44100, 2); r["decode44k"] = time.time() - t
    t = time.time(); separate(w); r["demucs"] = time.time() - t
    t = time.time(); em = emissions(mix); align_lines(em, lines); r["B_mms+viterbi"] = time.time() - t
    t = time.time(); em = emissions(voc); align_lines(em, lines); r["A_mms+viterbi"] = time.time() - t
    for m, mod in models.items():
        t = time.time(); segs, _ = mod.transcribe(mix, language=s["lang"], word_timestamps=True, beam_size=5, condition_on_previous_text=False); list(segs); r[f"whisper_{m}"] = time.time() - t
    res[sid] = r; print(sid, {k: round(v, 1) for k, v in r.items()}, flush=True)
json.dump(res, open(WORK / "retime.json", "w"), indent=1)
