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

    python3 scripts/fetch_identify_fixtures.py blinding_lights_single …

fetches the named cases only and leaves the others' files as they are.

    python3 scripts/fetch_identify_fixtures.py --acoustid

fetches only the AcoustID answers (identify-9): for each recording in ACOUSTID, its AcoustID tracks
(`track/list_by_mbid`), then a lookup of the first by its track id with the `meta` the app sends.
That needs the application key, read from `~/.gradle/gradle.properties`
(`tiggidy.acoustid.client`) without printing it, and sent as a header. Stored without the fields
the app never reads; `acoustid_full_get_lucky.json` keeps one answer whole.

    python3 scripts/fetch_identify_fixtures.py --suggest

fetches only the answers to the one more search of SPEC-names 7 (identify-15), for the cases in
SUGGEST, into `suggest_<name>.json` (the first five recordings of each answer) and
`suggest_cases.json`. A test compares the query written here with the core's.

    python3 scripts/fetch_identify_fixtures.py --differs

fetches only the answers for the cases in DIFFERS (identify-17), free-licensed songs, into
`mb_search_differs_<name>.json` and `differs_cases.json`.
"""

import json
import pathlib
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "core" / "tests" / "data" / "identify"
USER_AGENT = "Tiggidy-Taggidy/3 ( https://github.com/niklastshiang/tiggidy-taggidy )"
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
    "blinding_lights_single": ("Blinding Lights", "The Weeknd", "Blinding Lights - Single", 200000, "an album tag with an addition MusicBrainz does not have"),
    "nothing": ("Zqxj Vorpal Wobble Nine", "Nobody In Particular", None, 200000, "nothing found"),
}

# name: title tag, artist tag, duration in ms, what the case is for (SPEC-names 6)
SUGGEST = {
    "misspelt": ("Bohemain Rhapsody", "Queen", 354000, "two letters of the title the wrong way round"),
    "swapped": ("Queen", "Bohemian Rhapsody", 354000, "the artist as title and the title as artist"),
    "nothing": ("Zqxj Vorpal Wobble Nine", "Nobody In Particular", 200000, "nothing like it"),
}

SUGGEST_KEPT = 5

# name: title, artist, album tag, duration in ms, what the case is for (SPEC-suggestions 3, identify-17):
# free-licensed songs (Josh Woodward, CC BY), asked as the app asks, the album tag in the case's words
DIFFERS = {
    "gravity": ("Gravity", "Josh Woodward", "Dirty Wings", 235000, "an album with two editions"),
    "let_it_in": (
        "Let It In", "Josh Woodward", "Free! Music! Sampler: FreeMixter", 241000,
        "an album tag that names a sampler the song is on",
    ),
}

# name: the MusicBrainz recording whose AcoustID track is looked up, what the case is for
ACOUSTID = {
    "get_lucky": ("833f00e1-781f-4edd-90e4-e52712618862", "the album take, also on samplers and a single"),
    "bohemian_rhapsody": ("b1a9c0e9-d987-4042-ae91-78d6a3267d69", "a recording on hundreds of releases"),
    "about_a_girl": ("b2e623ea-378b-4479-bb75-fa202aacbfc9", "the studio take of Bleach"),
    "das_model": ("934c2b4b-8767-489c-a2b6-2d8e5daa853c", "Die Mensch·Maschine, German title"),
    "ghostbusters": ("ef0f234d-f392-40e7-a141-ec365efee438", "a song found on samplers"),
}
ACOUSTID_URL = "https://api.acoustid.org/v2"
ACOUSTID_META = "recordings sources releasegroups releases tracks"
ACOUSTID_DROP = {"country", "releaseevents", "track_count", "medium_count"}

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
    if duration is not None:
        parts.append(f"dur:[{duration - TOLERANCE_MS} TO {duration + TOLERANCE_MS}]")
    if not album:
        return " AND ".join(parts)
    # Of the additions the core drops, the cases have this one.
    names = dict.fromkeys([album, album.removesuffix(" - Single")])
    return " ".join([f"+{part}" for part in parts] + [f"release:{lucene(name)}" for name in names])


def suggestion_query(title: str, artist: str, duration: int) -> str:
    """The core's `suggestion_query`, for names of plain letters, digits and spaces."""

    def words(name: str) -> str:
        return " ".join(f"+{word}~" for word in re.findall(r"\w+", name.lower()) if word != "and")

    return (
        f"((recording:({words(title)}) AND artist:({words(artist)})) "
        f"OR (recording:{lucene(artist)} AND artist:{lucene(title)})) "
        f"AND dur:[{duration - TOLERANCE_MS} TO {duration + TOLERANCE_MS}]"
    )


def fetch_suggest() -> int:
    manifest = {}
    for name, (title, artist, duration, why) in SUGGEST.items():
        q = suggestion_query(title, artist, duration)
        body = mb("recording", {"query": q, "limit": "25", "fmt": "json"})
        if body is None:
            raise SystemExit(f"{name}: no answer")
        search = strip(json.loads(body))
        # The first few are enough to choose from, and the whole answer is 290 kB.
        search["recordings"] = (search.get("recordings") or [])[:SUGGEST_KEPT]
        write_json(f"suggest_{name}.json", search)
        manifest[name] = {"title": title, "artist": artist, "duration_ms": duration, "query": q, "why": why}
        print(name, "done:", why, file=sys.stderr)
    (OUT / "suggest_cases.json").write_text(json.dumps(manifest, indent=1, ensure_ascii=False) + "\n")
    return 0


def fetch_differs() -> int:
    manifest = {}
    for name, (title, artist, album, duration, why) in DIFFERS.items():
        q = query(title, artist, album, duration)
        body = mb("recording", {"query": q, "limit": "25", "fmt": "json"})
        if body is None:
            raise SystemExit(f"{name}: no answer")
        write_json(f"mb_search_differs_{name}.json", strip(json.loads(body)))
        manifest[name] = {
            "title": title, "artist": artist, "album": album, "duration_ms": duration, "query": q, "why": why,
        }
        print(name, "done:", why, file=sys.stderr)
    (OUT / "differs_cases.json").write_text(json.dumps(manifest, indent=1, ensure_ascii=False) + "\n")
    return 0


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


def acoustid_key() -> str:
    properties = pathlib.Path.home() / ".gradle" / "gradle.properties"
    for line in properties.read_text().splitlines():
        name, _, value = line.partition("=")
        if name.strip() == "tiggidy.acoustid.client":
            return value.strip()
    raise SystemExit("no tiggidy.acoustid.client in ~/.gradle/gradle.properties")


def acoustid(path: str, params: dict[str, str], key: str) -> dict:
    """POSTs to AcoustID, at most 2 requests a second; an error stops with its code only."""
    time.sleep(0.6)
    request = urllib.request.Request(
        f"{ACOUSTID_URL}/{path}",
        data=urllib.parse.urlencode({**params, "format": "json"}).encode(),
        headers={"User-Agent": USER_AGENT, "Accept": "application/json", "Acoustid-App-Key": key},
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        raise SystemExit(f"AcoustID {path}: HTTP {error.code}") from None


def strip_acoustid(value):
    """Without the release fields the app never reads, and tracks without their titles."""
    if isinstance(value, dict):
        return {
            k: strip_acoustid(v)
            for k, v in value.items()
            if k not in ACOUSTID_DROP and not (k in ("title", "artists") and "position" in value)
        }
    if isinstance(value, list):
        return [strip_acoustid(v) for v in value]
    return value


def fetch_acoustid() -> int:
    key = acoustid_key()
    for name, (mbid, why) in ACOUSTID.items():
        tracks = acoustid("track/list_by_mbid", {"mbid": mbid}, key).get("tracks") or []
        if not tracks:
            raise SystemExit(f"{name}: no AcoustID track")
        answer = acoustid("lookup", {"trackid": tracks[0]["id"], "meta": ACOUSTID_META}, key)
        if answer.get("status") != "ok":
            raise SystemExit(f"{name}: status {answer.get('status')}")
        if name == "get_lucky":
            write_json("acoustid_full_get_lucky.json", answer)
        write_json(f"acoustid_{name}.json", strip_acoustid(answer))
        print(name, "done:", why, file=sys.stderr)
    return 0


def main() -> int:
    if "--acoustid" in sys.argv[1:]:
        return fetch_acoustid()
    if "--suggest" in sys.argv[1:]:
        return fetch_suggest()
    if "--differs" in sys.argv[1:]:
        return fetch_differs()
    OUT.mkdir(parents=True, exist_ok=True)
    named = sys.argv[1:]
    manifest = {}
    if named:
        manifest = json.loads((OUT / "cases.json").read_text())
    else:
        for old in [*OUT.glob("mb_*.json"), *OUT.glob("caa_*.json")]:
            old.unlink()
    for name in named or CASES:
        title, artist, album, duration, why = CASES[name]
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
    # README.md is kept by hand: it also says where the other files come from.
    return 0


if __name__ == "__main__":
    sys.exit(main())
