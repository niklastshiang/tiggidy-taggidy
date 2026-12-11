"""Shared helpers of the quality-1 spike. Work files live under CACHE, never in the repository."""
import json, os, subprocess, numpy as np

CACHE = os.path.expanduser("~/.cache/tiggidy-spike-quality")
MUSIC = os.path.expanduser("~/Musik")
SEED = 20261211
WIN_S = 20.0
FRACS = (0.25, 0.5, 0.75)
NFFT = 2048


def probe(path):
    """Audio stream facts via ffprobe, or None."""
    r = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries",
                        "stream=codec_name,sample_rate,channels,bit_rate,bits_per_raw_sample:format=bit_rate,duration",
                        "-of", "json", path], capture_output=True, text=True)
    try:
        j = json.loads(r.stdout)
        s = j["streams"][0]
        f = j["format"]
        br = int(s.get("bit_rate") or f.get("bit_rate") or 0)
        return dict(codec=s["codec_name"], sr=int(s["sample_rate"]), ch=int(s["channels"]), kbps=br // 1000,
                    dur=float(f.get("duration") or 0))
    except Exception:
        return None


def window_starts(dur):
    if dur <= WIN_S:
        return [0.0]
    return [max(0.0, min(dur - WIN_S, dur * f - WIN_S / 2)) for f in FRACS]


def decode(path, start, sr, ch=2):
    """Decode WIN_S seconds from `start` as float32 (n, 2) at the native rate."""
    r = subprocess.run(["ffmpeg", "-v", "quiet", "-ss", f"{start:.3f}", "-t", f"{WIN_S}", "-i", path,
                        "-vn", "-ac", "2", "-f", "f32le", "-"], capture_output=True)
    a = np.frombuffer(r.stdout, dtype=np.float32)
    return a[: len(a) // 2 * 2].reshape(-1, 2)
