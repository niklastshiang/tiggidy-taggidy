"""Variants A (demucs + MMS) and B (MMS on mix). Usage: run_align.py [song_id ...]"""
import json, sys, time
import numpy as np, torch, torchaudio, onnxruntime as ort
from common import *

torch.set_num_threads(THREADS)
(WORK / "mix").mkdir(exist_ok=True); (WORK / "vocals").mkdir(exist_ok=True); (WORK / "preds").mkdir(exist_ok=True)
VOCAB = json.load(open(MODELS / "mms_vocab.json"))["labels"]
IDX = {c: i for i, c in enumerate(VOCAB)}  # '-' blank = 0, '*' = 28
_sess = None

def session():
    global _sess
    if _sess is None:
        so = ort.SessionOptions(); so.intra_op_num_threads = THREADS; so.inter_op_num_threads = 1
        _sess = ort.InferenceSession(str(MODELS / "mms.onnx"), so, providers=["CPUExecutionProvider"])
    return _sess

def emissions(wav16, chunk_s=10, normalize=True):
    """wav16: float32 [n] at 16 kHz -> log-probs [t, 29] (28 classes + zero '*' column)."""
    s = session(); n = chunk_s * 16000; outs = []
    for i in range(0, len(wav16), n):
        x = wav16[i:i + n]
        if len(x) < 400: break
        if normalize:
            x = (x - x.mean()) / np.sqrt(x.var() + 1e-7)
        lg = s.run(["logits"], {"audio": x[None].astype(np.float32)})[0][0]
        outs.append(lg)
    lg = np.concatenate(outs, 0)
    lp = torch.log_softmax(torch.from_numpy(lg), -1)
    return torch.cat([lp, torch.zeros(lp.shape[0], 1)], 1)  # '*' column, as in the torchaudio MMS_FA tutorial

def align_lines(em, lines, star=True):
    """em [t,29] log-probs. lines: list of normalised strings. Returns start times (s) and confidence per line."""
    tokens, owner = [], []   # owner: line index per token (-1 for star)
    if star: tokens.append(IDX["*"]); owner.append(-1)
    for li, l in enumerate(lines):
        for ch in l:
            tokens.append(IDX[ch]); owner.append(li)
        if star: tokens.append(IDX["*"]); owner.append(-1)
    tg = torch.tensor([tokens], dtype=torch.int32)
    ali, sc = torchaudio.functional.forced_align(em[None], tg, blank=0)
    spans = torchaudio.functional.merge_tokens(ali[0], sc[0].exp())
    assert len(spans) == len(tokens), (len(spans), len(tokens))
    starts = [None] * len(lines); conf = [[] for _ in lines]
    for sp, ow in zip(spans, owner):
        if ow < 0: continue
        if starts[ow] is None: starts[ow] = sp.start * 0.02
        conf[ow].append(sp.score)
    return starts, [float(np.mean(c)) for c in conf]

def separate(wav44):
    from demucs.pretrained import get_model
    from demucs.apply import apply_model
    m = get_model("htdemucs").eval()
    w = torch.from_numpy(wav44)
    ref = w.mean(0); w = (w - ref.mean()) / ref.std()
    with torch.no_grad():
        src = apply_model(m, w[None], device="cpu", shifts=0, split=True, overlap=0.25, progress=False, num_workers=0)[0]
    v = src[m.sources.index("vocals")] * ref.std() + ref.mean()
    return v.numpy()

def main():
    songs = json.load(open(WORK / "songs.json"))
    sel = sys.argv[1:]
    for s in songs:
        if sel and s["id"] not in sel: continue
        sid = s["id"]; path = MUSIC / s["rel"]
        lines = parse_lrc(load_lrclib(s["rel"])["lrclib"]["syncedLyrics"])
        norm = [l[2] for l in lines]
        tim = {}
        t = time.time(); mix16 = decode(path, 16000, 1)[0]; tim["decode16k"] = time.time() - t
        np.save(WORK / "mix" / f"{sid}.npy", mix16)
        # B
        t = time.time(); em = emissions(mix16); tim["mms_emissions_mix"] = time.time() - t
        t = time.time(); st, cf = align_lines(em, norm); tim["viterbi_mix"] = time.time() - t
        json.dump(dict(starts=st, conf=cf), open(WORK / "preds" / f"B_{sid}.json", "w"))
        # A
        vp = WORK / "vocals" / f"{sid}.npy"
        t = time.time(); w44 = decode(path, 44100, 2); tim["decode44k"] = time.time() - t
        t = time.time(); v = separate(w44); tim["demucs"] = time.time() - t
        t = time.time()
        v16 = torchaudio.functional.resample(torch.from_numpy(v.mean(0)), 44100, 16000).numpy()
        tim["resample_vocals"] = time.time() - t
        np.save(vp, v16.astype(np.float32))
        t = time.time(); em = emissions(v16); tim["mms_emissions_vocals"] = time.time() - t
        t = time.time(); st, cf = align_lines(em, norm); tim["viterbi_vocals"] = time.time() - t
        json.dump(dict(starts=st, conf=cf), open(WORK / "preds" / f"A_{sid}.json", "w"))
        json.dump(tim, open(WORK / "preds" / f"timing_align_{sid}.json", "w"))
        print(sid, {k: round(v, 1) for k, v in tim.items()}, flush=True)

if __name__ == "__main__":
    main()
