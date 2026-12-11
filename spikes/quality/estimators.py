"""The two cutoff estimators and the spectrum they work on.

spectrum():       Hann FFT (2048, hop 1024) over windows of mono audio, full-scale sine = 0 dB.
simple_cutoffs(): estimator (a), highest band within N dB of the 10-15 kHz level.
mornye_cutoff():  estimator (b), a port of Mornye's `estimate_spectral_cutoff` (LGPL-3.0,
                  native_audio_analysis.rs, read 2026-12-11) working on an 8-bit spectrogram.
"""
import math
import numpy as np
from common import NFFT

HOP = NFFT // 2
WIN = np.hanning(NFFT + 1)[:-1].astype(np.float32)
SCALE = WIN.sum() / 2


def frames_db(x):
    """dB frames (n_frames, NFFT/2) of one mono window; bin k is at k * sr / NFFT."""
    n = (len(x) - NFFT) // HOP + 1
    if n < 1:
        return np.zeros((0, NFFT // 2), np.float32)
    idx = np.arange(NFFT)[None, :] + HOP * np.arange(n)[:, None]
    mag = np.abs(np.fft.rfft(x[idx] * WIN, axis=1))[:, : NFFT // 2] / SCALE
    return (20 * np.log10(np.maximum(mag, 1e-6))).astype(np.float32)


def spectrum(windows):
    """All frames of all windows, stacked: (n_frames, 1024) dB."""
    return np.concatenate([frames_db(w) for w in windows])


def simple_cutoffs(db, sr, ns=(30, 40, 50, 60)):
    """Spectrum = median over frames of the dB frames (a mean of power is ruled by a few clicks and
    clipped peaks: their leakage fills the empty band), smoothed over ~200 Hz; cutoff = highest bin >= 10 kHz whose level is
    within N dB of the median level between 10 and 15 kHz. None when there is no ref band or no signal."""
    hz = sr / NFFT
    p = np.median(db, axis=0)
    k = max(1, int(round(200 / hz)))
    sm = np.convolve(np.pad(p, (k, k), mode="edge"), np.ones(k) / k, mode="same")[k:-k]  # edge padding: zeros would be 0 dB
    lo, hi = int(10000 / hz), int(15000 / hz)
    if hi >= len(sm) - 4:
        return {n: None for n in ns}
    ref = float(np.median(sm[lo:hi]))
    out = {}
    for n in ns:
        above = np.nonzero(sm[lo:] >= ref - n)[0]
        out[n] = float((lo + above[-1] + 1) * hz) if len(above) else None
    out["ref"] = ref
    return out


def to_image(db):
    """Mornye's input: 8 bit intensity, 120 dB range, rows = frequency (index 0 = top), columns = time."""
    img = np.clip(np.rint((db + 120.0) / 120.0 * 255.0), 0, 255).astype(np.uint8)
    return np.ascontiguousarray(img.T[::-1])  # (height, width), row 0 = highest frequency


def _pidx(n, f):
    return int(math.floor((n - 1) * f + 0.5))


def _wslice(v, s, e):
    b = min(max(s, 0), len(v))
    e = min(max(e, b), len(v))
    return v[b:e]


def _median(v, s, e):
    sl = _wslice(v, s, e)
    if len(sl) == 0:
        return 0.0
    return float(np.partition(sl, _pidx(len(sl), 0.5))[_pidx(len(sl), 0.5)])


def _tail(v, s, e, check_median):
    sl = _wslice(v, s, e)
    if len(sl) == 0:
        return (0.0, 0.0, 0.0) if check_median(0.0) else None
    srt = np.sort(sl)
    p50 = float(srt[_pidx(len(srt), 0.5)])
    if not check_median(p50):
        return None
    return float(srt[_pidx(len(srt), 0.2)]), p50, float(srt[_pidx(len(srt), 0.8)])


def mornye_cutoff(img, max_frequency):
    """Returns the cutoff in Hz, max_frequency when no edge is found, None when there is too little signal."""
    height, width = img.shape
    if width == 0 or height == 0:
        return None
    target = int(math.floor(width * 0.90))
    srt = np.sort(img, axis=1)
    profile = srt[:, target].astype(float)[::-1].copy()  # profile[height - y - 1] from row y
    hz = max_frequency / height
    line_r = int(min(max(math.ceil(250 / hz), 1), height))
    broad = np.array([_median(profile, i - line_r, i + line_r + 1) for i in range(height)])
    sr_ = int(min(max(math.ceil(50 / hz), 1), height))
    cs = np.concatenate([[0.0], np.cumsum(broad)])
    lo_i = np.maximum(np.arange(height) - sr_, 0)
    hi_i = np.minimum(np.arange(height) + sr_, height - 1) + 1
    sm = (cs[hi_i] - cs[lo_i]) / (hi_i - lo_i)
    central = _wslice(sm, int(math.floor(height * 0.05)), int(math.ceil(height * 0.95)))
    if len(central) == 0:
        low_level = high_level = 0.0
    else:
        s2 = np.sort(central)
        high_level = float(s2[_pidx(len(s2), 0.95)])
        low_level = float(s2[_pidx(len(s2), 0.10)])
    span = high_level - low_level
    if high_level < 24.0:
        return None
    if span < 1.0:
        return max_frequency
    edge_rows = max(math.ceil(200 / hz), 2)
    guard_rows = max(edge_rows, math.ceil(500 / hz))
    min_hz = max(1000.0, min(4000.0, max_frequency * 0.20))
    s_start = max(edge_rows, int(math.floor(min_hz / hz)))
    s_end = max(height - edge_rows - guard_rows, 0)
    cand = [i for i in range(s_start, s_end) if sm[i] - sm[i + edge_rows] > 0.0]
    cand.sort(key=lambda i: -(sm[i] - sm[i + edge_rows]))  # stable, like Rust's sort_by
    min_drop = max(6.0, span * 0.18)
    gap = max(math.ceil(100 / hz), 1)
    support = max(math.ceil(1200 / hz), 3)
    spread_lim = max(4.0, span * 0.06)
    for start in cand:
        if sm[start] - sm[start + edge_rows] < min_drop * 0.60:
            break
        edge = int(math.floor(start + edge_rows / 2.0 + 0.5))
        b_end = edge - gap
        b_start = max(b_end - support, 0)
        a_start = edge + gap
        a_end = min(a_start + support, height)
        if b_end > b_start and a_end > a_start:
            below = _median(sm, b_start, b_end)
            above = _median(sm, a_start, a_end)
            if below - above < min_drop:
                continue
            t = _tail(sm, a_start, height, lambda p50: below - p50 >= min_drop)
            if t is None:
                continue
            p20, tail_level, p80 = t
            if p80 - p20 > spread_lim:
                continue
            base_start = max(edge - math.ceil(3000 / hz), 0)
            if _median(sm, base_start, b_end) - tail_level >= min_drop:
                return min(max((edge + 0.5) * hz, 0.0), max_frequency)
    tail_ref = _median(sm, int(math.floor(height * 0.90)), max(int(math.floor(height * 0.98)), 1))
    margin = max(12.0, span * 0.25)
    for edge in range(s_end - 1, s_start - 1, -1):
        b_end = edge - gap
        b_start = max(b_end - support, 0)
        a_start = edge + gap
        if b_end <= b_start or a_start >= height:
            continue
        below = _median(sm, b_start, b_end)
        if below < tail_ref + margin:
            continue
        t = _tail(sm, a_start, height, lambda p50: below - p50 >= margin)
        if t is None:
            continue
        if t[2] - t[0] <= spread_lim:
            ci = edge - support / 2.0
            return min(max((ci + 0.5) * hz, 0.0), max_frequency)
    base = _median(sm, int(math.floor(height * 0.05)), max(int(math.floor(height * 0.50)), 1))
    top = _median(sm, int(math.floor(height * 0.90)), max(int(math.floor(height * 0.98)), 1))
    lower_top = _median(sm, int(math.floor(height * 0.80)), max(int(math.floor(height * 0.90)), 1))
    ok = base >= 24.0 and top >= 24.0 and (top >= high_level - min_drop or lower_top - top >= max(1.0, span * 0.05))
    return max_frequency if ok else None
