#!/usr/bin/env python3
"""jamendo.py: more moods than five? The MTG-Jamendo mood/theme head (56 classes) on Discogs-EffNet, against the five
mood heads of the first spike (SPEC-genre-mood, "Open: more moods"; owner, 2026-12-09).

    python3 jamendo.py listen          EffNet over work/sample.json's songs, the head per patch, the mean per song
                                       → work/jamendo.npz
    python3 jamendo.py listen new      the same over the 800 others of listen.py → work/jamendo-new.npz
    python3 jamendo.py spread          the thresholds and how the moods spread (no song printed)
    python3 jamendo.py page            40 songs, the five moods' answer and the head's side by side in a random
                                       order, for the owner → work/jamendo-urteil.html (+ .json, the key)
    python3 jamendo.py verdict "Falsch: X1a Y3b …"   the owner's line → the counts for RESULTS.md

Needs, beside the first spike's work/ and models/effnet.onnx: models/mtg_jamendo_moodtheme-discogs-effnet-1.onnx and
its .json (https://essentia.upf.edu/models/classification-heads/mtg_jamendo_moodtheme/). Prints no song name."""
import html
import json
import random
import sys

import numpy as np

HEAD = "models/mtg_jamendo_moodtheme-discogs-effnet-1"
# The head's classes that say how a song feels. Left out: themes and uses (advertising, christmas, film, trailer, …),
# tempo (fast, slow) and form (ballad, melodic, soundscape). Claude's choice, for the owner.
MOODS = ["calm", "cool", "dark", "deep", "dramatic", "dream", "emotional", "energetic", "epic", "fun", "funny", "groovy",
         "happy", "heavy", "hopeful", "inspiring", "love", "meditative", "melancholic", "motivational", "party",
         "positive", "powerful", "relaxing", "romantic", "sad", "sexy", "soft", "upbeat", "uplifting"]
GERMAN = {"calm": "Ruhig", "cool": "Cool", "dark": "Düster", "deep": "Tief", "dramatic": "Dramatisch",
          "dream": "Verträumt", "emotional": "Emotional", "energetic": "Energisch", "epic": "Episch", "fun": "Spaßig",
          "funny": "Witzig", "groovy": "Groovig", "happy": "Fröhlich", "heavy": "Schwer", "hopeful": "Hoffnungsvoll",
          "inspiring": "Inspirierend", "love": "Liebe", "meditative": "Meditativ", "melancholic": "Melancholisch",
          "motivational": "Motivierend", "party": "Party", "positive": "Positiv", "powerful": "Kraftvoll",
          "relaxing": "Entspannend", "romantic": "Romantisch", "sad": "Traurig", "sexy": "Sexy", "soft": "Sanft",
          "upbeat": "Beschwingt", "uplifting": "Erhebend", "aggressive": "Aggressiv", "relaxed": "Entspannt"}
# A class counts for a song when it reaches the share of songs it is highest for: its 90th percentile.
SHARE = 0.10


def classes():
    return json.load(open(HEAD + ".json"))["classes"]


def _start():
    """Each worker's own sessions, as in listen.py."""
    global net, head
    import onnxruntime
    options = onnxruntime.SessionOptions()
    options.intra_op_num_threads = 1
    net = onnxruntime.InferenceSession("models/effnet.onnx", options)
    head = onnxruntime.InferenceSession(HEAD + ".onnx", options)


def listen(new):
    """Like listen.py, with the Jamendo head beside the five: the mean of its 56 outputs over the song's patches."""
    import multiprocessing
    import listen as first

    sys.argv[1:] = ["new"] if new else []
    jobs, suffix = first.wanted()
    with multiprocessing.Pool(4, _start) as pool:
        got = [g for g in pool.imap_unordered(_song, jobs) if g[1] is not None]
    np.savez_compressed(f"work/jamendo{suffix}.npz", song=[g[0] for g in got], tags=np.stack([g[1] for g in got]))
    print("songs", len(got), "of", len(jobs))


def _song(job):
    import subprocess
    import listen as first
    i, path = job
    try:
        x = first.patches(path)
        embeddings = np.concatenate([net.run(None, {"melspectrogram": x[k:k + 32]})[1] for k in range(0, len(x), 32)])
        return i, tags(head, embeddings)
    except (subprocess.CalledProcessError, ValueError) as e:
        print("song", i, type(e).__name__, str(e)[:80], file=sys.stderr)
        return i, None


def tags(session, embeddings):
    """The head's 56 outputs for each patch's embedding, averaged over the song."""
    name = session.get_inputs()[0].name
    return session.run(None, {name: embeddings.astype(np.float32)})[0].mean(0)


def thresholds(values, names):
    """Per mood class the value a song needs: the class's 90th percentile over the songs given."""
    keep = [names.index(m) for m in MOODS]
    return dict(zip(MOODS, np.quantile(values[:, keep], 1 - SHARE, axis=0).tolist())), keep


def choose(row, names, limit):
    """The best mood by its value over its threshold, and up to two more that reach theirs (as SPEC-genre-mood 6)."""
    ratio = sorted(((float(row[names.index(m)]) / limit[m], m) for m in MOODS), reverse=True)
    return [m for k, (r, m) in enumerate(ratio[:3]) if k == 0 or r >= 1]


def five(row):
    from choose import moods
    return moods(row)


def load():
    names = classes()
    here = np.load("work/jamendo.npz")
    try:
        basis, where = np.load("work/jamendo-new.npz")["tags"], "the 800 others"
    except FileNotFoundError:
        basis, where = here["tags"], "the sample itself (run 'listen new' for the 800 others)"
    limit, _ = thresholds(basis, names)
    return names, here, limit, where


def spread():
    names, here, limit, where = load()
    print("thresholds from", where)
    print(" ".join(f"{m} {limit[m]:.3f}" for m in MOODS))
    chosen = [choose(r, names, limit) for r in here["tags"]]
    count = {m: sum(c[0] == m for c in chosen) for m in MOODS}
    print("main mood over", len(chosen), "songs:", {m: n for m, n in sorted(count.items(), key=lambda x: -x[1]) if n})
    print("songs with 1, 2, 3 moods:", [sum(len(c) == n for c in chosen) for n in (1, 2, 3)])
    print("classes never the main mood:", [m for m in MOODS if not count[m]])


def page():
    names, here, limit, _ = load()
    songs = json.load(open("work/songs.json"))
    effnet = np.load("work/effnet.npz")
    five_of = dict(zip(effnet["song"], effnet["mood"]))
    jam = dict(zip(here["song"], here["tags"]))
    judged = [r["song"] for r in json.load(open("work/urteil-sent.json"))]
    rest = [i for i in json.load(open("work/sample.json")) if i not in judged and i in jam and i in five_of]
    order = random.Random(9)
    picked = [i for i in judged if i in jam and i in five_of] + order.sample(rest, min(10, len(rest)))
    rows = []
    for i in picked[:40]:
        answers = [("five", five(five_of[i])), ("jamendo", choose(jam[i], names, limit))]
        order.shuffle(answers)
        s = songs[i]
        rows.append({"song": int(i), "name": f"{s['artist'][0]} – {s['title'][0]}",
                     "X": answers[0], "Y": answers[1]})
    json.dump(rows, open("work/jamendo-urteil.json", "w"), ensure_ascii=False)
    cards = ""
    for n, r in enumerate(rows, 1):
        cells = ""
        for k in "XY":
            words = "".join(
                f'<button data-k="{k}{n}{"abc"[j]}" aria-pressed="false" class="{"m" if j == 0 else ""}">'
                f'{html.escape(GERMAN.get(m, m))}</button>' for j, m in enumerate(r[k][1]))
            cells += f'<div class="c"><small>Stimmung {k}</small><div class="w">{words}</div></div>'
        cards += f'<section><h2>{n}. {html.escape(r["name"])}</h2><div class="g">{cells}</div></section>'
    open("work/jamendo-urteil.html", "w").write(f"""<!doctype html><html lang="de"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Stimmung: was stimmt nicht?</title><style>
*{{box-sizing:border-box;margin:0}}body{{font:16px/1.4 system-ui,sans-serif;background:#fafbf3;color:#1c1b21;padding:20px 16px 150px;max-width:900px;margin:auto}}
h1{{font-size:24px;margin-bottom:6px}}p{{margin-bottom:8px;color:#47463f}}section{{margin-top:20px}}h2{{font-size:16px;margin-bottom:6px}}
.g{{display:grid;grid-template-columns:1fr 1fr;gap:8px}}.c{{padding:8px 12px;border-radius:12px;border:2px solid #d8d6c8;background:#fff}}
small{{display:block;font-size:12px;color:#5f5e55;margin-bottom:4px}}.w{{display:flex;flex-wrap:wrap;gap:6px}}
button{{font:inherit;padding:6px 12px;min-height:44px;border-radius:22px;border:2px solid #d8d6c8;background:#f3f1e6;color:inherit;cursor:pointer}}
button.m{{font-weight:700}}button[aria-pressed=true]{{background:#ffdad6;border-color:#ba1a1a;text-decoration:line-through}}button:focus-visible{{outline:3px solid #7a5a00}}
footer{{position:fixed;inset:auto 0 0;background:#eee4c4;padding:12px 16px;border-top:1px solid #c9c0a0}}footer div{{max-width:870px;margin:auto}}output{{display:block;font-family:monospace;font-size:14px;user-select:all;overflow-wrap:anywhere}}</style>
<h1>Stimmung: was stimmt nicht?</h1><p>Zu jedem Lied zwei Vorschläge, X und Y, in zufälliger Reihenfolge. Tippe <b>jedes Wort</b> an, das <b>nicht</b>
zu dem Lied passt; das fett geschriebene ist die Hauptstimmung. Bei einem Lied, das du nicht kennst, lass alles, wie es ist, und nenne mir die Nummer.</p>{cards}
<footer><div>Schick mir am Ende diese Zeile:<output id="o">Falsch: nichts</output></div></footer><script>
const o=document.getElementById('o');document.querySelectorAll('button').forEach(b=>b.onclick=()=>{{b.setAttribute('aria-pressed',b.getAttribute('aria-pressed')!=='true');
const x=[...document.querySelectorAll('[aria-pressed=true]')].map(e=>e.dataset.k);o.textContent='Falsch: '+(x.join(' ')||'nichts')}})</script></html>""")
    print(len(rows), "songs on the page")


def verdict(line, unknown=()):
    """The owner's line: for the five and for the head, the main mood right, and every word right, in n of m."""
    wrong = set(line.replace("Falsch:", "").split()) - {"nichts"}
    rows = json.load(open("work/jamendo-urteil.json"))
    tally = {"five": [0, 0, 0, 0], "jamendo": [0, 0, 0, 0]}
    for n, r in enumerate(rows, 1):
        if n in unknown:
            continue
        for k in "XY":
            source, words = r[k]
            marks = [f"{k}{n}{c}" not in wrong for c in "abc"[:len(words)]]
            t = tally[source]
            t[0] += marks[0]
            t[1] += 1
            t[2] += sum(marks)
            t[3] += len(marks)
    for source, (main, songs, right, words) in tally.items():
        print(f"{source}: main mood right {main} of {songs}; words right {right} of {words}, {words / max(songs, 1):.1f} a song")
    return tally


if __name__ == "__main__":
    what = sys.argv[1:2]
    if what == ["listen"]:
        listen(sys.argv[2:] == ["new"])
    elif what == ["spread"]:
        spread()
    elif what == ["page"]:
        page()
    elif what == ["verdict"]:
        verdict(" ".join(sys.argv[2:]))
    else:
        print(__doc__)
