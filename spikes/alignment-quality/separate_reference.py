"""Reference for core/src/lyrics/separate.rs: Demucs' own STFT/iSTFT (torch) and apply.py's
overlap-add around the same htdemucs.onnx. Reads raw little-endian f32 (interleaved stereo,
44.1 kHz), writes the vocals the same way. Recipe: demucs-recipe notes of lyrics-2 (2026-11-29).

    uv run python separate_reference.py <input.f32> <vocals.f32> [model.onnx]
"""

import math
import sys
import time

import numpy as np
import onnxruntime as ort
import torch as th
import torch.nn.functional as F

SEGMENT = 343_980
STRIDE = 257_985
VOCALS = 3


def spectro(x, n_fft=4096, hop=1024):
    *lead, length = x.shape
    x = x.reshape(-1, length)
    z = th.stft(x, n_fft, hop, window=th.hann_window(n_fft), win_length=n_fft,
                normalized=True, center=True, return_complex=True, pad_mode="reflect")
    return z.view(*lead, *z.shape[-2:])


def ispectro(z, hop, length):
    *lead, bins, frames = z.shape
    n_fft = 2 * bins - 2
    z = z.reshape(-1, bins, frames)
    x = th.istft(z, n_fft, hop, window=th.hann_window(n_fft), win_length=n_fft,
                 normalized=True, length=length, center=True)
    return x.view(*lead, x.shape[-1])


def spec(x):
    hop = 1024
    frames = math.ceil(x.shape[-1] / hop)
    pad = hop // 2 * 3
    x = F.pad(x, (pad, pad + frames * hop - x.shape[-1]), mode="reflect")
    z = spectro(x)[..., :-1, :]
    return z[..., 2:2 + frames]


def ispec(z, length):
    hop = 1024
    z = F.pad(F.pad(z, (0, 0, 0, 1)), (2, 2))
    pad = hop // 2 * 3
    total = hop * math.ceil(length / hop) + 2 * pad
    return ispectro(z, hop, total)[..., pad:pad + length]


def main():
    src, dst = sys.argv[1], sys.argv[2]
    model = sys.argv[3] if len(sys.argv) > 3 else "../alignment-phone/models/htdemucs.onnx"
    pcm = np.fromfile(src, dtype="<f4").reshape(-1, 2).T.copy()
    frames = pcm.shape[1]
    session = ort.InferenceSession(model, providers=["CPUExecutionProvider"])
    half = SEGMENT // 2
    weight = th.cat([th.arange(1, half + 1), th.arange(SEGMENT - half, 0, -1)]).float() / half
    out = th.zeros(2, frames)
    total = th.zeros(frames)
    started = time.time()
    for offset in range(0, frames, STRIDE):
        valid = min(SEGMENT, frames - offset)
        chunk = th.zeros(1, 2, SEGMENT)
        chunk[0, :, :valid] = th.from_numpy(pcm[:, offset:offset + valid])
        z = spec(chunk)
        mag = th.view_as_real(z).permute(0, 1, 4, 2, 3).reshape(1, 4, 2048, 336)
        spec_out, wave = session.run(None, {"mix": chunk.numpy(), "mag": mag.numpy()})
        x = th.tensor(spec_out)
        b, s, c, f, t = x.shape
        zout = th.view_as_complex(x.view(b, s, -1, 2, f, t).permute(0, 1, 2, 4, 5, 3).contiguous())
        sources = ispec(zout, SEGMENT) + th.tensor(wave)
        vocals = sources[0, VOCALS]
        out[:, offset:offset + valid] += weight[:valid] * vocals[:, :valid]
        total[offset:offset + valid] += weight[:valid]
    out /= total
    print(f"reference separated in {time.time() - started:.1f} s", file=sys.stderr)
    out.T.contiguous().numpy().astype("<f4").tofile(dst)


main()
