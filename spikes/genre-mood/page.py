#!/usr/bin/env python3
"""page.py: 30 songs of the sample with what MusicBrainz and the two models say, for the owner to judge, as one
page without any outside parts: work/urteil.html. A is the small model, B the larger one; the page does not say so."""
import collections
import html
import json

import numpy as np

import choose
from known import precise

GERMAN = {"aggressive": "Aggressiv", "happy": "Fröhlich", "party": "Party", "relaxed": "Entspannt", "sad": "Traurig"}
SMALL = {"and", "n"}


def title(name):
    fixed = {"edm": "EDM", "idm": "IDM", "r&b": "R&B", "uk garage": "UK Garage"}
    return fixed.get(name) or " ".join(w if w in SMALL else w[:1].upper() + w[1:] for w in name.split())


songs = json.load(open("work/songs.json"))
small, large = np.load("work/effnet.npz"), np.load("work/maest.npz")
a, b = dict(zip(small["song"], small["style"])), dict(zip(large["song"], large["style"]))
mood = dict(zip(small["song"], small["mood"]))
rows, seen = [], collections.Counter()
for line in open("work/musicbrainz.jsonl"):
    r = json.loads(line)
    s = songs[r["song"]]
    who = s["artist"][0].split(" feat")[0].split(";")[0]
    if seen[who] == 2 or len(rows) == 30:
        continue
    seen[who] += 1
    mb = next((p for k in ("recording", "group", "artist") if (p := precise(r.get(k)))), [])[:3]
    i = r["song"]
    rows.append({"song": i, "name": f"{s['artist'][0]} – {s['title'][0]}", "M": [title(g) for g in mb],
                 "A": [g for g, _ in choose.genres(a[i])], "B": [g for g, _ in choose.genres(b[i])],
                 "S": [GERMAN[m] for m in choose.moods(mood[i])]})
json.dump(rows, open("work/urteil.json", "w"), ensure_ascii=False)
cards = ""
for n, r in enumerate(rows, 1):
    cells = "".join(
        f'<button data-k="{k}{n}" aria-pressed="false"><small>{label}</small><b>{html.escape(r[k][0])}</b>'
        f'<i>{html.escape(", ".join(r[k][1:])) if k != "S" else html.escape(" · ".join(r[k][1:]))}</i></button>'
        if r[k] else f'<div class="none"><small>{label}</small>nichts gefunden</div>'
        for k, label in (("M", "MusicBrainz"), ("A", "Modell A"), ("B", "Modell B"), ("S", "Stimmung")))
    cards += f'<section><h2>{n}. {html.escape(r["name"])}</h2><div class="g">{cells}</div></section>'
open("work/urteil.html", "w").write(f"""<!doctype html><html lang="de"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Genre und Stimmung: was stimmt nicht?</title><style>
*{{box-sizing:border-box;margin:0}}body{{font:16px/1.4 system-ui,sans-serif;background:#fafbf3;color:#1c1b21;padding:20px 16px 150px;max-width:900px;margin:auto}}
h1{{font-size:24px;margin-bottom:6px}}p{{margin-bottom:8px;color:#47463f}}section{{margin-top:20px}}h2{{font-size:16px;margin-bottom:6px}}
.g{{display:grid;grid-template-columns:repeat(4,1fr);gap:8px}}@media(max-width:640px){{.g{{grid-template-columns:1fr 1fr}}}}
button,.none{{font:inherit;text-align:left;padding:8px 12px;border-radius:12px;border:2px solid #d8d6c8;background:#fff;color:inherit;min-height:74px}}
button{{cursor:pointer;display:flex;flex-direction:column;justify-content:flex-start}}.none{{border-style:dashed;background:none;color:#6b6a61}}small{{display:block;font-size:12px;color:#5f5e55}}b{{display:block}}i{{font-style:normal;font-size:14px;color:#47463f}}
button[aria-pressed=true]{{background:#ffdad6;border-color:#ba1a1a}}button[aria-pressed=true] b{{text-decoration:line-through}}button:focus-visible{{outline:3px solid #7a5a00}}
footer{{position:fixed;inset:auto 0 0;background:#eee4c4;padding:12px 16px;border-top:1px solid #c9c0a0}}footer div{{max-width:870px;margin:auto}}output{{display:block;font-family:monospace;font-size:14px;user-select:all;overflow-wrap:anywhere}}</style>
<h1>Was stimmt nicht?</h1><p>Tippe an, was <b style="display:inline">falsch</b> ist. Es zählt das fett geschriebene Genre und die fett geschriebene Stimmung; alles Übrige darf bleiben.
Bei einem Lied, das du nicht kennst, lass alles, wie es ist, und nenne mir die Nummer.</p>{cards}
<footer><div>Schick mir am Ende diese Zeile:<output id="o">Falsch: nichts</output></div></footer><script>
const o=document.getElementById('o');document.querySelectorAll('button').forEach(b=>b.onclick=()=>{{b.setAttribute('aria-pressed',b.getAttribute('aria-pressed')!=='true');
const x=[...document.querySelectorAll('[aria-pressed=true]')].map(e=>e.dataset.k);o.textContent='Falsch: '+(x.join(' ')||'nichts')}})</script></html>""")
print(len(rows), "songs; MusicBrainz has a genre for", sum(bool(r["M"]) for r in rows))
