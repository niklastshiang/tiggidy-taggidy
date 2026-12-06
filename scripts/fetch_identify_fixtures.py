#!/usr/bin/env python3
"""Fetches the answers `identify` and `cover` are tested against (task identify-2).

For a fixed set of cases (the clues a song's tags could give), asks MusicBrainz the search
SPEC-identify rule 1 describes, and the Cover Art Archive for the listings of a few of the
releases found, and stores the bodies under `core/tests/data/identify/`. Run by hand, never in
a check: the tests read the stored files. One MusicBrainz request per second, with the app's
User-Agent (SPEC-identify rule 7).

    python3 scripts/fetch_identify_fixtures.py

The search answers are stored without the fields the app never reads (areas, ids of types,
label info), so the fixtures stay small; `mb_search_full_do_they_know.json` keeps one answer
whole, to show the parser copes with everything the service sends.

AcoustID answers are not fetched here: they need the application key (tasks/plan.md, phase 0).
"""

import json
import pathlib
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "core" / "tests" / "data" / "identify"
USER_AGENT = "Tiggidy-Taggidy/2 ( https://github.com/niklastshiang/tiggidy-taggidy )"
MB = "https://musicbrainz.org/ws/2"
CAA = "https://coverartarchive.org"
TOLERANCE_MS = 3000

# name: title, artist, album, duration in ms, what the case is for
CASES = {
    "bohemian_rhapsody": ("Bohemian Rhapsody", "Queen", None, 354000, "on countless compilations and live albums"),
    "bohemian_with_album": ("Bohemian Rhapsody", "Queen", "A Night at the Opera", 354000, "the album tag names it"),
    "get_lucky_feat": ("Get Lucky", "Daft Punk feat. Pharrell Williams", None, 369000, "feat. in the artist tag"),
    "get_lucky_radio": ("Get Lucky (Radio Edit)", "Daft Punk", None, 248000, "a bracketed version in the title"),
    "about_a_girl": ("About a Girl", "Nirvana", None, 168000, "the studio recording"),
    "about_a_girl_live": ("About a Girl", "Nirvana", "MTV Unplugged in New York", 217000, "the live one"),
    "here_comes_the_sun": ("Here Comes the Sun", "The Beatles", None, 185000, "remasters and reissues"),
    "ghostbusters": ("Ghostbusters", "Ray Parker Jr.", None, 239000, "a soundtrack and a single"),
    "das_model": ("Das Model", "Kraftwerk", None, 222000, "German title; also the file-name case"),
    "sandstorm": ("Sandstorm", "Darude", None, 225000, "radio edit and original mix"),
    "sound_of_silence": ("The Sound of Silence", "Simon & Garfunkel", None, 185000, "an ampersand"),
    "radio_sylvan_esso": ("Radio", "Sylvan Esso", "What Now", 212000, "a one-word title, album named"),
    "dragonborn": ("Dragonborn", "Headhunterz", None, None, "no duration known"),
    "do_they_know": ("Do They Know It's Christmas?", "Band Aid", None, 222000, "straight and curly apostrophes"),
    "nothing": ("Zqxj Vorpal Wobble Nine", "Nobody In Particular", None, 200000, "nothing found"),
}

DROP = {
    "release-events", "artist-credit-id", "status-id", "primary-type-id", "secondary-type-ids",
    "type-id", "sort-name", "iso-3166-1-codes", "label-info", "packaging-id", "tags", "isrcs",
    "barcode", "packaging", "text-representation", "cover-art-archive", "asin", "quality",
}


def get(url: str, tries: int = 3) -> bytes | None:
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.read()
    except urllib.error.HTTPError as error:
        if error.code == 404:
            return None
        if error.code == 503 and tries > 1:
            time.sleep(5)
            return get(url, tries - 1)
        raise


def lucene(text: str) -> str:
    return '"' + text.replace("\\", "\\\\").replace('"', '\\"') + '"'


def query(title: str, artist: str, album: str | None, duration: int | None) -> str:
    parts = [f"recording:{lucene(title)}", f"artist:{lucene(artist)}"]
    if album:
        parts.append(f"release:{lucene(album)}")
    if duration is not None:
        parts.append(f"dur:[{duration - TOLERANCE_MS} TO {duration + TOLERANCE_MS}]")
    return " AND ".join(parts)


def mb(path: str, params: dict[str, str]) -> bytes | None:
    time.sleep(1.1)
    return get(f"{MB}/{path}?{urllib.parse.urlencode(params)}")


def strip(value):
    if isinstance(value, dict):
        return {k: strip(v) for k, v in value.items() if k not in DROP}
    if isinstance(value, list):
        return [strip(v) for v in value]
    return value


def write_json(name: str, value) -> None:
    (OUT / name).write_text(json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n")


def save_listing(name: str, body: bytes | None) -> None:
    if body is None:
        (OUT / name).write_text("404\n")
    else:
        write_json(name, json.loads(body))


def releases_of_interest(search: dict) -> list[str]:
    """The earliest plain album and the first compilation among the answer's releases."""
    plain, compilation = [], []
    for recording in search.get("recordings") or []:
        for release in recording.get("releases") or []:
            group = release.get("release-group") or {}
            secondary = group.get("secondary-types") or []
            if group.get("primary-type") == "Album" and not secondary and release.get("status") == "Official":
                plain.append((release.get("date") or "9999", release["id"]))
            elif "Compilation" in secondary:
                compilation.append(release["id"])
    chosen = [min(plain)[1]] if plain else []
    return chosen + compilation[:1]


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    for old in OUT.glob("*.json"):
        old.unlink()
    manifest = {}
    for name, (title, artist, album, duration, why) in CASES.items():
        q = query(title, artist, album, duration)
        body = mb("recording", {"query": q, "limit": "25", "fmt": "json"})
        search = json.loads(body)
        if name == "do_they_know":
            write_json("mb_search_full_do_they_know.json", search)
        write_json(f"mb_search_{name}.json", strip(search))
        listings = []
        for release_id in releases_of_interest(search):
            short = release_id[:8]
            save_listing(f"caa_release_{short}.json", get(f"{CAA}/release/{release_id}/"))
            listings.append(release_id)
        manifest[name] = {
            "title": title, "artist": artist, "album": album, "duration_ms": duration,
            "query": q, "why": why, "listings": listings,
        }
        print(name, "done", file=sys.stderr)
    (OUT / "cases.json").write_text(json.dumps(manifest, indent=1, ensure_ascii=False) + "\n")
    (OUT / "README.md").write_text(
        "# Saved answers for identify and cover\n\n"
        f"Fetched on {time.strftime('%Y-%m-%d')} by `scripts/fetch_identify_fixtures.py`, as the services\n"
        "answered then; `cases.json` names each case, its clues and the query asked. `404` means the\n"
        "archive had no listing for that release.\n"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
