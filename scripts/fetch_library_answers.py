#!/usr/bin/env python3
"""Asks MusicBrainz for the searches of a library (task identify-17), once each.

Reads `<folder>/queries.json` (written by `core/tests/identify_library.rs`), asks each search the
way the app does (SPEC-identify rule 1: `limit=25`, the app's User-Agent, at most one request a
second) and keeps the answer in `<folder>/answers/<sha1 of the search>.json` (and which answer
belongs to which search in `<folder>/answers.json`); what is kept is never asked again. A 503 is waited out politely (5, 10, 20, 40, 60 s, then the song is left for a later
run); anything else that is not an answer is left for a later run too. The folder is outside the
repository: it holds the names of a library. Run by hand, never in a check.

    python3 scripts/fetch_library_answers.py <folder>

Prints how many answers are kept and how many are still missing.
"""

import hashlib
import json
import pathlib
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

USER_AGENT = "Tiggidy-Taggidy/7 (https://github.com/niklastshiang/tiggidy-taggidy)"
MB = "https://musicbrainz.org/ws/2/recording"
WAITS = (5, 10, 20, 40, 60)


def key(query: str) -> str:
    return hashlib.sha1(query.encode("utf-8")).hexdigest()


def ask(query: str) -> bytes | None:
    """The body of the answer, or None when the service does not answer after the waits."""
    url = MB + "?" + urllib.parse.urlencode({"query": query, "limit": "25", "fmt": "json"})
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
    for wait in (*WAITS, None):
        try:
            with urllib.request.urlopen(request, timeout=60) as response:
                return response.read()
        except urllib.error.HTTPError as error:
            if error.code != 503 or wait is None:
                print(f"HTTP {error.code}, left for a later run", file=sys.stderr)
                return None
            retry = error.headers.get("Retry-After", "")
            time.sleep(max(wait, int(retry) if retry.isdigit() else 0))
        except (urllib.error.URLError, TimeoutError) as error:
            print(f"no answer ({type(error).__name__}), left for a later run", file=sys.stderr)
            return None
    return None


def main(folder: pathlib.Path) -> int:
    answers = folder / "answers"
    answers.mkdir(parents=True, exist_ok=True)
    queries = sorted({q for q in json.loads((folder / "queries.json").read_text()) if q})
    missing = 0
    for query in queries:
        target = answers / f"{key(query)}.json"
        if target.exists():
            continue
        time.sleep(1.1)
        body = ask(query)
        if body is None:
            missing += 1
            continue
        target.write_bytes(body)
    # Which file holds the answer to which search, for the test that reads them.
    kept = {q: f"{key(q)}.json" for q in queries if (answers / f"{key(q)}.json").exists()}
    (folder / "answers.json").write_text(json.dumps(kept, indent=1, ensure_ascii=False))
    print(f"{len(queries) - missing} of {len(queries)} answers kept, {missing} missing")
    return 0


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    sys.exit(main(pathlib.Path(sys.argv[1])))
