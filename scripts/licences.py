#!/usr/bin/env python3
"""Writes the licences the app shows (SPEC-app-shell, *About: Licences*), or checks them.

    ./gradlew :app:runtimeLibraries
    python3 scripts/licences.py            # writes app/src/main/assets/licences/
    python3 scripts/licences.py --check    # compares it with what the app is built from

The Rust crates are the ones `cargo tree` links for the phone, their texts come from the crates.
The Android libraries are the release build's, as the Gradle task lists them; their licences are in
ANDROID below, read from their POMs. A text no package carries is in `scripts/licences/`. A crate
or a group this script knows no licence text for stops it: somebody has to look.

Exit 0: written, or up to date. 1: not up to date. 2: the script could not run.
"""

import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
STORED = ROOT / "scripts" / "licences"
ASSETS = ROOT / "app" / "src" / "main" / "assets" / "licences"
ANDROID_LIST = ROOT / "app" / "build" / "licences" / "android.txt"
TARGET = "aarch64-linux-android"
INDEX = "index.json"

# The licence the app takes where a library offers several, the first that is offered.
PREFERRED = ["MIT", "ISC", "Zlib", "0BSD", "BSD-2-Clause", "BSD-3-Clause", "Apache-2.0", "MPL-2.0"]

# A licence's own file in a crate that has one per licence.
OWN_FILE = {"MIT": "license-mit", "Apache-2.0": "license-apache", "0BSD": "license-0bsd", "Zlib": "license-zlib"}

# Crates whose package has no licence text: the stored one, or None when none is published.
CRATE_TEXTS = {
    "lofty": "lofty.txt",
    "ogg_pager": "lofty.txt",
    "uniffi": "uniffi.txt",
    "uniffi_core": "uniffi.txt",
    "uniffi_pipeline": "uniffi.txt",
    "rusty-chromaprint": None,
    "dasp_frame": "dasp.txt",
    "dasp_sample": "dasp.txt",
}

_APACHE = ("Apache-2.0", ["apache-2.0.txt"])
# Group (or its beginning, with a dot at the end): name or None for the group, licence, texts, page.
ANDROID = {
    "androidx.": (None, *_APACHE, "https://developer.android.com/jetpack/androidx"),
    "com.google.guava": ("ListenableFuture (Guava)", *_APACHE, "https://github.com/google/guava"),
    "com.microsoft.onnxruntime": (
        "ONNX Runtime", "MIT", ["onnxruntime.txt", "onnxruntime-notices.txt"], "https://onnxruntime.ai",
    ),
    "net.java.dev.jna": ("JNA", *_APACHE, "https://github.com/java-native-access/jna"),
    "org.jetbrains": ("JetBrains annotations", *_APACHE, "https://github.com/JetBrains/java-annotations"),
    "org.jetbrains.kotlin": ("Kotlin standard library", *_APACHE, "https://kotlinlang.org"),
    "org.jetbrains.kotlinx": ("kotlinx libraries", *_APACHE, "https://github.com/Kotlin"),
    "org.jspecify": ("JSpecify", *_APACHE, "https://jspecify.dev"),
}


# Code taken from another project and ported into this one: not a dependency, so neither `cargo`
# nor Gradle lists it, but its licence asks for the credit. `texts`: stored files, and "own" for the
# app's own licence (GPL-3.0, which LGPL-3.0 refers to).
PORTED = [
    {
        "name": "Mornye",
        "licence": "LGPL-3.0",
        "url": "https://github.com/mornyeapp/Mornye",
        # By language, the app's own: the screen shows the one of its interface (English when a
        # language has none).
        "taken": {
            "en": "the spectral cutoff estimator, ported to Rust",
            "de": "der Schätzer für das Ende des Spektrums, nach Rust übertragen",
        },
        "texts": ["lgpl-3.0.txt", "own"],
    },
]

# Fonts in app/src/main/res/font/, unchanged from their source; the version is the file's own.
FONTS = [
    {
        "name": "Nunito",
        "version": "3.602",
        "licence": "OFL-1.1",
        "url": "https://github.com/googlefonts/nunito",
        "texts": ["nunito.txt"],
    },
]


class Unknown(Exception):
    """Something this script has no licence or no text for."""


def choose(expression: str) -> str:
    """The licence the app takes from an SPDX expression of alternatives."""
    offered = [part.strip() for part in re.split(r" OR |/", expression)]
    for licence in PREFERRED:
        if licence in offered:
            return licence
    raise Unknown(f"no licence to take from '{expression}'")


def crates(tree: str) -> set[tuple[str, str]]:
    """Name and version of every crate from elsewhere in `cargo tree --prefix none --format {p}`."""
    found = set()
    for line in tree.splitlines():
        match = re.match(r"(\S+) v(\S+)(.*)", line)
        # The project's own crates are named with their path.
        if match and "(/" not in match[3]:
            found.add((match[1], match[2]))
    return found


def licence_file(names: list[str], licence: str) -> str | None:
    """The file of a crate that holds the text of `licence`, or None."""
    by_lower = {name.lower(): name for name in sorted(names, reverse=True)}
    own = OWN_FILE.get(licence)
    for lower, name in by_lower.items():
        if own and re.fullmatch(re.escape(own) + r"(\.\w+)?", lower):
            return name
    # One file for the whole crate: only when there is no file per licence to choose from.
    if any(lower.startswith("license-") for lower in by_lower):
        return None
    for lower, name in by_lower.items():
        if re.fullmatch(r"(license|licence|copying)(\.\w+)?", lower):
            return name
    return None


def android(listed: str) -> list[dict]:
    """The Android libraries, one per group, from lines `group:artifact:version`."""
    versions: dict[str, set[str]] = {}
    for line in listed.split():
        group, artifact, version = line.split(":")
        if not artifact.endswith("-bom"):
            versions.setdefault(group, set()).add(version)
    libraries = []
    for group, of_group in versions.items():
        known = ANDROID.get(group) or next(
            (entry for start, entry in ANDROID.items() if start.endswith(".") and group.startswith(start)), None
        )
        if known is None:
            raise Unknown(f"no licence known for the Android group '{group}': read its POM, add it to ANDROID")
        name, licence, texts, url = known
        libraries.append(
            {
                "name": name or group,
                "version": ", ".join(sorted(of_group, key=_version_key, reverse=True)),
                "licence": licence,
                "url": url,
                "texts": [_stored(text) for text in texts],
            }
        )
    return libraries


def _version_key(version: str) -> list[int]:
    return [int(number) for number in re.findall(r"\d+", version)]


def _clean(text: str) -> str:
    lines = text.removeprefix("﻿").replace("\r\n", "\n").split("\n")
    return "\n".join(line.rstrip() for line in lines).strip("\n") + "\n"


def _stored(name: str) -> str:
    return _clean((STORED / name).read_text(encoding="utf-8"))


def rust(packages: list[dict], linked: set[tuple[str, str]]) -> list[dict]:
    """The crates of `linked`, with their texts, from `cargo metadata`'s packages."""
    libraries = []
    for package in packages:
        name, version = package["name"], package["version"]
        if (name, version) not in linked or package["source"] is None:
            continue
        licence = choose(package["license"] or "")
        folder = Path(package["manifest_path"]).parent
        file = licence_file([path.name for path in folder.iterdir() if path.is_file()], licence)
        if file:
            # Apache-2.0, section 4 (d): a NOTICE goes along with the licence.
            notice = [path.name for path in folder.iterdir() if path.name.lower() in ("notice", "notice.txt", "notice.md")]
            carried = [file] + (sorted(notice) if licence == "Apache-2.0" else [])
            texts = [_clean((folder / each).read_text(encoding="utf-8")) for each in carried]
        elif name in CRATE_TEXTS:
            texts = [_stored(CRATE_TEXTS[name])] if CRATE_TEXTS[name] else []
        else:
            raise Unknown(f"no text of {licence} in {name} {version}: add it to scripts/licences/ and CRATE_TEXTS")
        url = package["repository"] or f"https://crates.io/crates/{name}"
        libraries.append({"name": name, "version": version, "licence": licence, "url": url, "texts": texts})
    missing = linked - {(library["name"], library["version"]) for library in libraries}
    if missing:
        raise Unknown(f"cargo metadata does not name {sorted(missing)}")
    return libraries


def ported(own_licence: str) -> list[dict]:
    """The sources credited in PORTED (core/src/quality/cutoff.rs), with their texts."""
    return [
        {
            "name": each["name"],
            "version": "",
            "licence": each["licence"],
            "url": each["url"],
            "taken": each["taken"],
            "texts": [_clean(own_licence) if text == "own" else _stored(text) for text in each["texts"]],
        }
        for each in PORTED
    ]


def fonts() -> list[dict]:
    """The fonts the app carries, with their texts."""
    return [{**each, "texts": [_stored(text) for text in each["texts"]]} for each in FONTS]


def files(libraries: list[dict], own_licence: str) -> dict[str, str]:
    """What the assets folder holds: the index, and each text once under its hash."""
    out: dict[str, str] = {}

    def put(text: str) -> str:
        name = hashlib.sha256(text.encode()).hexdigest()[:16] + ".txt"
        out[name] = text
        return name

    index = {
        "app": put(_clean(own_licence)),
        "libraries": [
            {**library, "texts": [put(text) for text in library["texts"]]}
            for library in sorted(libraries, key=lambda it: (it["name"].lower(), _version_key(it["version"])))
        ],
    }
    out[INDEX] = json.dumps(index, indent=1, ensure_ascii=False) + "\n"
    return out


def differences(wanted: dict[str, str], there: dict[str, str]) -> list[str]:
    """What is wrong with the files there, in words; empty when they are as wanted."""

    def libraries(of: dict[str, str]) -> set[str]:
        index = json.loads(of.get(INDEX, '{"libraries": []}'))
        return {f"{it['name']} {it['version']} ({it['licence']})" for it in index["libraries"]}

    found = [f"not in the app's licences: {it}" for it in sorted(libraries(wanted) - libraries(there))]
    found += [f"no longer in the app: {it}" for it in sorted(libraries(there) - libraries(wanted))]
    if not found and wanted != there:
        changed = {name for name in wanted.keys() | there.keys() if wanted.get(name) != there.get(name)}
        found = [f"differs: {name}" for name in sorted(changed)]
    return found


def _cargo(*arguments: str) -> str:
    return subprocess.run(
        ["cargo", *arguments], cwd=ROOT, check=True, stdout=subprocess.PIPE, encoding="utf-8"
    ).stdout


def _collect() -> dict[str, str]:
    edges = ["-e", "normal,no-proc-macro", "--target", TARGET, "--prefix", "none", "--format", "{p}"]
    linked = crates(_cargo("tree", "--locked", "-p", "tiggidy-core", *edges))
    metadata = json.loads(_cargo("metadata", "--locked", "--format-version", "1", "--filter-platform", TARGET))
    toolchain = re.search(r'channel = "([^"]+)"', (ROOT / "rust-toolchain.toml").read_text(encoding="utf-8"))
    standard = {
        "name": "Rust standard library",
        "version": toolchain[1],
        "licence": "MIT",
        "url": "https://www.rust-lang.org",
        "texts": [_stored("rust-std.txt")],
    }
    libraries = rust(metadata["packages"], linked) + [standard]
    libraries += android(ANDROID_LIST.read_text(encoding="utf-8"))
    own = (ROOT / "LICENSE").read_text(encoding="utf-8")
    return files(libraries + ported(own) + fonts(), own)


def main(arguments: list[str]) -> int:
    if arguments not in ([], ["--check"]):
        print(__doc__, file=sys.stderr)
        return 2
    try:
        wanted = _collect()
    except (Unknown, OSError, subprocess.CalledProcessError) as error:
        print(f"licences: {error}", file=sys.stderr)
        return 2
    there = {path.name: path.read_text(encoding="utf-8") for path in ASSETS.glob("*")} if ASSETS.is_dir() else {}
    if arguments == ["--check"]:
        found = differences(wanted, there)
        for line in found:
            print(f"licences: {line}", file=sys.stderr)
        if found:
            print("licences: run scripts/licences.py and commit app/src/main/assets/licences/", file=sys.stderr)
        return 1 if found else 0
    ASSETS.mkdir(parents=True, exist_ok=True)
    for name in there.keys() - wanted.keys():
        (ASSETS / name).unlink()
    for name, text in wanted.items():
        (ASSETS / name).write_text(text, encoding="utf-8", newline="\n")
    print(f"licences: {len(json.loads(wanted[INDEX])['libraries'])} libraries, {len(wanted) - 1} texts")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
