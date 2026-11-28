"""Shared helpers for the alignment-quality spike."""
import json, pathlib, re, subprocess, unicodedata
import numpy as np

ROOT = pathlib.Path(__file__).parent
WORK = ROOT / "work"
MUSIC = pathlib.Path("/var/home/niklas/Musik/Sync")
MODELS = pathlib.Path("/var/home/niklas/Projekte/Coding/2026-11-28_Tiggidy-Taggidy/spikes/alignment-phone/models")
THREADS = 12

# (relative path under Musik/Sync, language, group, short genre description)
SONGS = [
    ("Harder. Better. Fasterrr./Sefa - One Tribe (Defqon.1 2019 Anthem).mp3", "en", "electronic", "hardstyle anthem, sparse vocals"),
    ("Hands Up (Or Down)/Scooter & Harris & Ford - God Save the Rave.mp3", "en", "electronic", "hard dance / hands-up, loud lead, shouted vocals"),
    ("Hands Up (Or Down)/Scooter - J'adore Hardcore.flac", "en", "electronic", "hardcore techno, shouted vocals"),
    ("Hard with Style/Harris & Ford, KYANU, DJ Gollum - Welcome to the Club.mp3", "en", "electronic", "hard dance with sung vocals"),
    ("Sprechgesang/Capital Bra - Tilidin.mp3", "de", "rap", "German rap, fast"),
    ("Sprechgesang/Haftbefehl - 069.flac", "de", "rap", "German rap, fast"),
    ("Sprechgesang/Olexesh - Gopnik.mp3", "de", "rap", "German rap"),
    ("Sommer Chillax/Jay-Z, Rihanna, Kanye West - Run This Town.mp3", "en", "rap", "English hip-hop with sung hook"),
    ("Sommer Chillax/Ed Sheeran - Shape of You.mp3", "en", "pop", "pop"),
    ("Pussyrock/Linkin Park - In the End (Album Version).mp3", "en", "rock", "nu-metal / rock with rap verses"),
    ("Sommer Chillax/Alligatoah - Willst du.flac", "de", "pop", "German pop / rap-pop"),
    ("Eiserne Faust/Hämatom - Wir sind keine Band.mp3", "de", "rock", "German metal / rock"),
]

def song_id(rel):
    return re.sub(r"\W+", "_", rel)[:80]

def load_lrclib(rel):
    d = json.load(open(WORK / "lrclib" / (song_id(rel) + ".json")))
    return d

def norm_text(s):
    """Romanise: lowercase, ae/oe/ue/ss, strip accents, keep only a-z and apostrophe."""
    s = s.lower()
    for a, b in (("ä", "ae"), ("ö", "oe"), ("ü", "ue"), ("ß", "ss"), ("’", "'"), ("‘", "'"), ("`", "'"), ("´", "'")):
        s = s.replace(a, b)
    s = unicodedata.normalize("NFKD", s)
    s = "".join(c for c in s if not unicodedata.combining(c))
    return re.sub(r"[^a-z']", "", s)

LRC_RE = re.compile(r"\[(\d+):(\d+(?:\.\d+)?)\]")

def parse_lrc(text):
    """-> list of (time_s, raw_text, normalised_text), only lines with at least one letter, sorted by time."""
    out = []
    for line in text.splitlines():
        ts = LRC_RE.findall(line)
        if not ts:
            continue
        raw = LRC_RE.sub("", line).strip()
        n = norm_text(raw)
        if not re.search(r"[a-z]", n):
            continue
        for m, s in ts:
            out.append((int(m) * 60 + float(s), raw, n))
    out.sort(key=lambda x: x[0])
    return out

def decode(path, sr, ch):
    """Decode with the system ffmpeg to float32 [ch, n]."""
    raw = subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(path), "-f", "f32le", "-ac", str(ch), "-ar", str(sr), "-"])
    a = np.frombuffer(raw, dtype=np.float32)
    return a.reshape(-1, ch).T.copy()
