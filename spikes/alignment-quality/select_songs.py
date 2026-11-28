import json
from common import *
out = []
for rel, lang, grp, desc in SONGS:
    d = load_lrclib(rel)
    lines = parse_lrc(d["lrclib"]["syncedLyrics"])
    print(grp, rel, d["file_duration"], d["lrclib"]["duration"], len(lines))
    out.append(dict(id=song_id(rel), rel=rel, lang=lang, group=grp, desc=desc, n_lines=len(lines),
                    file_duration=d["file_duration"], lrclib_duration=d["lrclib"]["duration"],
                    artist=d["lrclib"]["artistName"], title=d["lrclib"]["trackName"]))
json.dump(out, open(WORK / "songs.json", "w"), indent=1, ensure_ascii=False)
