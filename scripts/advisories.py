#!/usr/bin/env python3
"""Looks up known vulnerabilities of the Android libraries in the release build (CONSTRAINTS.md).

    ./gradlew :app:runtimeLibraries
    python3 scripts/advisories.py

What `cargo deny check advisories` does for the Rust crates. The names and versions of the
libraries (the same list the licences are made of) go to OSV, https://osv.dev, and nothing else.
Build tools and test libraries are not in the app and not asked for.

Exit 0: nothing known. 1: a known vulnerability. 2: the script could not run, or OSV did not answer.
"""

import json
import sys
import time
import urllib.request
from collections.abc import Callable
from pathlib import Path

ANDROID_LIST = Path(__file__).resolve().parent.parent / "app" / "build" / "licences" / "android.txt"
SERVICE = "https://api.osv.dev/v1/querybatch"
TIMEOUT_S = 30
WAITS_S = (5, 20, 60)

Ask = Callable[[list[dict]], object]


class NoAnswer(Exception):
    """OSV's answer does not speak for every library."""


def known(listed: str, ask: Ask) -> list[tuple[str, str]]:
    """The vulnerabilities of the libraries in lines `group:artifact:version`, with their library."""
    open_queries = {}
    for line in listed.split():
        name, version = line.rsplit(":", 1)
        open_queries[line] = {"package": {"ecosystem": "Maven", "name": name}, "version": version}
    if not open_queries:
        raise NoAnswer("the list of libraries is empty")
    found = set()
    while open_queries:
        answer = ask(list(open_queries.values()))
        results = answer.get("results") if isinstance(answer, dict) else None
        if not isinstance(results, list) or len(results) != len(open_queries):
            raise NoAnswer("OSV did not answer for every library")
        further = {}
        for (library, query), result in zip(open_queries.items(), results, strict=True):
            found.update((library, vulnerability["id"]) for vulnerability in result.get("vulns", []))
            if token := result.get("next_page_token"):
                further[library] = query | {"page_token": token}
        open_queries = further
    return sorted(found)


def ask_osv(queries: list[dict]) -> object:
    """One request to OSV, asked again a few times while it does not answer."""
    body = json.dumps({"queries": queries}).encode()
    request = urllib.request.Request(SERVICE, body, {"Content-Type": "application/json"})
    for wait in (*WAITS_S, None):
        try:
            with urllib.request.urlopen(request, timeout=TIMEOUT_S) as reply:
                return json.load(reply)
        except OSError:
            if wait is None:
                raise
            time.sleep(wait)


def main(path: Path = ANDROID_LIST, ask: Ask = ask_osv) -> int:
    try:
        findings = known(path.read_text(encoding="utf-8"), ask)
    except (OSError, ValueError, NoAnswer) as problem:
        print(f"advisories: could not check: {problem}", file=sys.stderr)
        return 2
    for library, vulnerability in findings:
        print(f"advisories: {library}: https://osv.dev/vulnerability/{vulnerability}", file=sys.stderr)
    return 1 if findings else 0


if __name__ == "__main__":
    sys.exit(main())
