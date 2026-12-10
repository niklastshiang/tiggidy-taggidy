#!/usr/bin/env python3
"""names.py: the proposal for the genres' name table (SPEC-genre-mood 5, task genre-mood-1), and the count of the
songs the new top categories turn from met to missing (SPEC-genre-mood, delta of `tags`). Writes NAMES.md for the
owner and, for the core, the same table as data: core/src/genre_mood/names.tsv (genre-mood-7, read by the core with
`include_str!`); prints counts, no song.

It starts from choose.py (DROP, NAME) and known.py (WIDE), takes the spelling from MusicBrainz's list of genres
(musicbrainz-genres.txt: https://musicbrainz.org/ws/2/genre/all?fmt=txt, fetched on 2026-12-09) and looks into
work/songs.json for the genres the owner's files have.
"""
import collections
import json
import os
import re

import choose

# The table as the core reads it, beside the code that reads it.
TSV = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "core", "src", "genre_mood", "names.tsv")

# The 22 top categories of core/src/tags/bar.rs, and the ones SPEC-genre-mood adds.
TOP_NOW = ["blues", "brass & military", "children's", "classical", "electronic", "folk, world, & country", "funk / soul",
           "hip hop", "jazz", "latin", "non-music", "pop", "reggae", "rock", "stage & screen", "dance", "electronica",
           "rap", "r&b", "metal", "alternative", "indie"]
TOP_NEW = ["edm", "hip-hop", "rap/hip hop", "folk", "country", "soul", "funk"]
# The categories' names in German and Russian: a proposal.
TOP_ELSEWHERE = ["elektronisch", "elektronische musik", "klassik", "klassische musik", "volksmusik und country",
                 "электронная музыка", "электроника", "рок", "поп", "поп-музыка", "хип-хоп", "рэп", "классика",
                 "классическая музыка", "джаз", "блюз", "метал", "регги", "танцевальная музыка", "фолк", "кантри",
                 "соул", "фанк", "альтернатива", "инди"]
# Styles of the model that are no genre to look for (choose.py), and whole groups of them.
NONE = choose.DROP | {"DJ Battle Tool", "Education", "Promotional", "Political", "Religious", "Audiobook"}
NO_PARENT = ("Non-Music", "Stage & Screen", "Children's")
# The model's name, with its group where the name stands twice, and the one spelling it gets.
RENAME = dict(choose.NAME) | {
    ("Rock", "Hardcore"): "Hardcore Punk", ("Electronic", "Hardcore"): "Hardcore Techno",
    "Goth Rock": "Gothic Rock", "Brit Pop": "Britpop", "Bossanova": "Bossa Nova", "Darkwave": "Dark Wave",
    "Avantgarde": "Avant-Garde", "Crust": "Crust Punk", "Power Violence": "Powerviolence", "Fusion": "Jazz Fusion",
    "Jazzy Hip-Hop": "Jazz Rap", "Swingbeat": "New Jack Swing", "RnB/Swing": "New Jack Swing",
    "Nueva Cancion": "Nueva Canción", "Space-Age": "Space Age Pop", "Bubblegum": "Bubblegum Pop",
    "Future Jazz": "Nu Jazz", "Rhythmic Noise": "Power Noise", "Hindustani": "Hindustani Classical",
    "Cut-up/DJ": "Turntablism", "Italodance": "Italo Dance", "Minimal": "Minimal Techno", "Tribal": "Tribal House",
    "Acid": "Acid House", "Ghetto": "Ghetto House", "Bop": "Bebop", "Cha-Cha": "Cha-Cha-Chá", "Ragga HipHop": "Ragga Hip-Hop",
    "Romani": "Romani Music", "Rhythm & Blues": "R&B",
}
SMALL = {"and", "of", "the", "in", "de", "del", "la", "y", "n", "'n'", "n'", "à"}
SPECIAL = {"uk": "UK", "us": "US", "edm": "EDM", "idm": "IDM", "ebm": "EBM", "r&b": "R&B", "dj": "DJ", "mpb": "MPB",
           "aor": "AOR", "nwobhm": "NWOBHM", "hi-nrg": "Hi-NRG", "nrg": "NRG", "oi!": "Oi!", "rnb": "RnB", "nyc": "NYC",
           "2-step": "2-Step", "k-pop": "K-Pop", "j-pop": "J-Pop", "c-pop": "C-Pop", "lo-fi": "Lo-Fi"}


def key(name):
    """What two spellings of one genre have in common."""
    return re.sub(r"[^\w]+", " ", name.lower().replace("&", " and ").replace(" n ", " and ")).strip()


def title(name):
    """MusicBrainz writes its genres in lower case; the table in title case."""
    words = []
    for place, word in enumerate(name.split()):
        if word in SPECIAL:
            words.append(SPECIAL[word])
        elif word in SMALL and place:
            words.append(word)
        else:
            words.append("/".join("-".join(SPECIAL.get(p, p[:1].upper() + p[1:]) for p in part.split("-")) for part in word.split("/")))
    return " ".join(words)


def subgenre(values, top):
    """has_subgenre of core/src/tags/bar.rs."""
    norm = lambda text: " ".join(text.lower().split())
    for value in re.split(r"[\0;]", "\0".join(values)):
        rest = norm(value)
        for name in top:
            if "/" in name or "," in name:
                rest = rest.replace(name, "/")
        if any(part not in top for part in map(norm, re.split(r"[/,]", rest)) if part):
            return True
    return False


def table():
    """For each style of the model: ("genre", name, note), ("top", name, ""), or ("none", "", "")."""
    musicbrainz = {}
    for line in open("musicbrainz-genres.txt", encoding="utf-8"):
        if line.strip():
            musicbrainz.setdefault(key(line.strip()), line.strip())
    top = {key(name) for name in TOP_NOW + TOP_NEW}
    rows = []
    for style in choose.classes:
        parent, name = style.split("---")
        if parent in NO_PARENT or name in NONE:
            rows.append((style, "none", "", ""))
            continue
        target = RENAME.get((parent, name), RENAME.get(name))
        found = musicbrainz.get(key(target or name))
        if key(target or name) in top:
            rows.append((style, "top", target or name, ""))
        elif found:
            rows.append((style, "genre", title(found), "" if title(found) == name else "spelling"))
        else:
            rows.append((style, "genre", target or name, "not in MusicBrainz"))
    return rows, musicbrainz, top


def write_tsv(rows, added):
    """The table as data for the core. The top categories are not copied: a `top` row only carries the name that was
    found to be one, and the core holds that against its own list (core/src/tags/bar.rs). Sorted where a set is
    written, so that a run gives the same bytes."""
    lines = ["# The genres' names, written by spikes/genre-mood/names.py: do not edit, change names.py and run it again.",
             "# style<TAB>the model's style<TAB>genre, top or none<TAB>the name the app writes (a top category: the name that",
             "# was found to be one; none: empty), in the model's order.",
             "# added<TAB>a genre of the owner's music that MusicBrainz has and the model has not.",
             "# never<TAB>a name that is never taken from any source: the name of every style that is none, except the names",
             "# that are in added (Poetry and Musical are styles of the model that are none and also among the added genres; by",
             "# the owner's decision of 2026-12-10 MusicBrainz's \"poetry\" and \"musical\" are taken, the model's own styles of",
             "# those names stay none)."]
    lines += [f"style\t{style}\t{kind}\t{name}" for style, kind, name, _ in rows]
    lines += [f"added\t{name}" for name in sorted(added)]
    # NAMES.md section 3: "the names of 'Not a genre'", every style that is none, whether by its name (NONE) or by its
    # group (NO_PARENT). One exception, on purpose: Poetry and Musical are styles of the model that are none and also
    # among the 69 genres added from the owner's music. By the owner's decision of 2026-12-10 MusicBrainz's "poetry"
    # and "musical" are taken, and the model's own styles of those names stay none.
    none = {style.split("---")[1] for style, kind, _, _ in rows if kind == "none"}
    lines += [f"never\t{name}" for name in sorted(none - set(added))]
    with open(TSV, "w", encoding="utf-8", newline="\n") as sink:
        sink.write("\n".join(lines) + "\n")


def main():
    rows, musicbrainz, top = table()
    songs = json.load(open("work/songs.json"))
    kinds = collections.Counter(kind for _, kind, _, _ in rows)
    genres = {key(name): name for _, kind, name, _ in rows if kind == "genre"}
    spellings = collections.defaultdict(set)
    for _, kind, name, _ in rows:
        if kind == "genre":
            spellings[key(name)].add(name)
    assert all(len(names) == 1 for names in spellings.values()), [n for n in spellings.values() if len(n) > 1]

    # The count for the delta of `tags`.
    now = set(TOP_NOW)
    met = [s for s in songs if subgenre(s["genre"], now)]
    lost = [s for s in met if not subgenre(s["genre"], now | set(TOP_NEW))]
    lost_all = [s for s in met if not subgenre(s["genre"], now | set(TOP_NEW) | set(TOP_ELSEWHERE))]
    why = collections.Counter("; ".join(sorted({" ".join(v.split()) for g in s["genre"] for v in g.split(";")})) for s in lost_all)

    # The genres of the owner's files.
    values = collections.Counter()
    for song in songs:
        values.update({" ".join(v.split()) for g in song["genre"] for v in re.split(r"[;\0]", g) if v.strip()})
    never = {key(name) for name in NONE}
    added, unknown, tops = {}, {}, {}
    for value, count in values.items():
        k = key(value)
        if k in top or value.lower() in TOP_ELSEWHERE:
            tops[value] = count
        elif k in genres:
            continue
        elif k in musicbrainz and k not in never:
            name = title(musicbrainz[k])
            added[name] = added.get(name, 0) + count
        else:
            unknown[value] = count

    out = ["# The genres' names: a proposal for the owner", "",
           "Task genre-mood-1 (SPEC-genre-mood 5), written by `names.py` on 2026-12-09. The table says what the app writes",
           "for each of the model's 400 styles, and which of MusicBrainz's genres it takes at once. Nothing of it is built",
           "yet: genre-mood-7 builds what the owner approves here. To change a line, change `RENAME`, `NONE` or the top",
           "categories in `names.py` and run it again.", "",
           "## 1. The count: what the new top categories do to the bar", "",
           f"Of {len(songs)} songs in the owner's music on the PC, {len(met)} meet \"Subgenre\" today. With the seven new top",
           f"categories ({', '.join(title(t) for t in TOP_NEW)}) **{len(lost)}** of them turn from met to missing; with the German",
           f"and Russian names too, {len(lost_all)}. Their genre fields:", ""]
    out += [f"- {count} × \"{value}\"" for value, count in why.most_common()] or ["- none"]
    there = sorted(value for value in values if value.lower() in TOP_ELSEWHERE)
    out += ["", "The German and Russian names proposed (in the owner's music on the PC: " + (", ".join(there) or "none") + "; the files",
            "on the phone have more, tasks/todo.md): " + ", ".join(TOP_ELSEWHERE) + ".", "",
            "## 2. The model's 400 styles", "",
            f"{kinds['genre']} become a genre, {kinds['top']} are a top category and are never written, {kinds['none']} are",
            f"none. The {kinds['genre']} styles give {len(genres)} genres, each with one spelling: MusicBrainz's in title case",
            "where MusicBrainz has the genre.", "", "### Not a genre (never written)", ""]
    for parent in sorted({s.split("---")[0] for s, kind, _, _ in rows if kind == "none"}):
        out.append(f"- {parent}: " + ", ".join(s.split("---")[1] for s, kind, _, _ in rows if kind == "none" and s.startswith(parent + "---")))
    out += ["", "### A top category (never written; the next style is taken)", "",
            ", ".join(f"{s.replace('---', ' / ')}" for s, kind, _, _ in rows if kind == "top") or "none", "",
            "### Another name than the model's", "", "| The model's style | The app writes | |", "|---|---|---|"]
    for style, kind, name, note in rows:
        if kind == "genre" and name != style.split("---")[1]:
            out.append(f"| {style.replace('---', ' / ')} | {name} | {'not in MusicBrainz' if note == 'not in MusicBrainz' else ''} |")
    out += ["", "### Kept as the model names them, and not in MusicBrainz's list", "",
            ", ".join(f"{name} ({style.split('---')[0]})" for style, kind, name, note in rows
                      if kind == "genre" and note == "not in MusicBrainz" and name == style.split("---")[1]), "",
            "### Kept as the model names them, as MusicBrainz does", ""]
    for parent in sorted({s.split("---")[0] for s, _, _, _ in rows}):
        same = [name for s, kind, name, note in rows if kind == "genre" and not note and s.startswith(parent + "---")]
        if same:
            out.append(f"- {parent}: " + ", ".join(same))
    out += ["", "## 3. MusicBrainz's genres", "",
            "A genre MusicBrainz gives is taken at once when it is one of the table's: the genres of section 2 and those of",
            "the owner's music below. Any other is taken only when the recording and its album have no precise one besides",
            "it (rule 5, \"not too detailed\"). Never taken: the top categories, and the names of \"Not a genre\" above,",
            "Experimental, Instrumental, Spoken Word and Electro among them. known.py also held Ambient to be too wide; here",
            "it is a genre, as from the model (Claude's proposal).", "",
            f"### From the owner's music, added to the table ({len(added)} genres MusicBrainz has and the model has not)", "",
            ", ".join(f"{name} ({count})" for name, count in sorted(added.items(), key=lambda a: -a[1])), "",
            f"### In the owner's music and no name the table writes ({len(unknown)} values)", "",
            "Some are the model's own names for a genre the table spells otherwise (Gangsta, Hardcore, Italodance), some",
            "are \"Not a genre\" above, some are in no list. The app leaves a field with such a value as it is (rule 2).", "",
            ", ".join(f"{name} ({count})" for name, count in sorted(unknown.items(), key=lambda a: -a[1])), "",
            "## 4. For the owner", "",
            "1. Section 1: is the count acceptable, and are the German and Russian names the right ones?",
            "2. \"Another name than the model's\": the lines marked \"not in MusicBrainz\" and the renames that join two styles",
            "   (Gangsta and Thug Rap, Swingbeat and RnB/Swing, Rhythm & Blues as R&B, which is a top category) are Claude's",
            "   guesses.",
            "3. \"Not a genre\": the list is choose.py's, which the spike's numbers were measured with.", ""]
    open("NAMES.md", "w", encoding="utf-8").write("\n".join(out))
    write_tsv(rows, added)
    print("styles", dict(kinds), "genres", len(genres), "| met", len(met), "lost", len(lost), "with de/ru", len(lost_all),
          "| added", len(added), "unknown", len(unknown), "top values in the files", len(tops))
    print("rename targets MusicBrainz lacks:", sorted({t for t in RENAME.values() if key(t) not in musicbrainz and key(t) not in top}))


if __name__ == "__main__":
    main()
