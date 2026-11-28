"""Query LRCLIB for candidate files (read-only on the music dir), save results to work/lrclib/."""
import json, subprocess, sys, time, urllib.parse, urllib.request, pathlib, re
MUSIC = pathlib.Path("/var/home/niklas/Musik/Sync")
OUT = pathlib.Path(__file__).parent / "work" / "lrclib"; OUT.mkdir(parents=True, exist_ok=True)
UA = {"User-Agent": "lyrics-alignment-spike/0"}
def get(url):
    time.sleep(0.6)
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=30) as r:
            return json.load(r)
    except Exception as e:
        return None
def probe(p):
    o = json.loads(subprocess.check_output(["ffprobe","-v","error","-print_format","json","-show_format",str(p)]))
    f = o["format"]; t = {k.lower(): v for k, v in f.get("tags", {}).items()}
    return float(f["duration"]), t
for line in open(pathlib.Path(__file__).parent / "candidates.txt"):
    rel = line.rstrip("\n")
    if not rel: continue
    p = MUSIC / rel
    if not p.exists(): print("MISSING", rel); continue
    dur, t = probe(p)
    key = re.sub(r"\W+", "_", rel)[:80]
    artist, title, album = t.get("artist",""), t.get("title",""), t.get("album","")
    res = None
    if artist and title:
        q = urllib.parse.urlencode(dict(artist_name=artist, track_name=title, album_name=album, duration=int(round(dur))))
        res = get("https://lrclib.net/api/get?"+q)
    if not res or not res.get("syncedLyrics"):
        stem = p.stem
        q = urllib.parse.urlencode(dict(q=stem))
        s = get("https://lrclib.net/api/search?"+q) or []
        s = [x for x in s if x.get("syncedLyrics") and abs(x["duration"]-dur) <= 2]
        res = s[0] if s else None
    if not res or not res.get("syncedLyrics"): print("NO", rel, round(dur,1)); continue
    d = res["duration"]
    ok = abs(d-dur) <= 2
    print("OK" if ok else "DURMISMATCH", rel, round(dur,1), d, len(res["syncedLyrics"].splitlines()))
    if ok:
        json.dump(dict(rel=rel, file_duration=dur, lrclib=res), open(OUT/(key+".json"),"w"), ensure_ascii=False)
