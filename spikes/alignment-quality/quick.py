# sanity test: normalisation on/off, star on/off on one song
import json, numpy as np
from run_align import *
from common import *
import sys
sid = sys.argv[1]
songs = {s["id"]: s for s in json.load(open(WORK/"songs.json"))}
s = songs[sid]; lines = parse_lrc(load_lrclib(s["rel"])["lrclib"]["syncedLyrics"])
ref = np.array([l[0] for l in lines]); norm=[l[2] for l in lines]
mix = decode(MUSIC/s["rel"],16000,1)[0]
for nz in (True, False):
    em = emissions(mix, normalize=nz)
    for star in (True, False):
        st, cf = align_lines(em, norm, star=star)
        e = np.abs(np.array(st)-ref); print("norm",nz,"star",star,"median",np.median(e).round(2),"mean",e.mean().round(2),">3s",(e>3).mean().round(2), flush=True)
