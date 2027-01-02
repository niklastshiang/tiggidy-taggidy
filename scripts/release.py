#!/usr/bin/env python3
"""The steps of .github/workflows/release.yml that need more than one line (ADR 0013).

    python3 scripts/release.py tag <tag>                    may this tag become a release?
    python3 scripts/release.py sign <unsigned> <signed>     signs with the key from the environment
    python3 scripts/release.py apk <apk> <number>           is this the owner's release <number>?
    python3 scripts/release.py notes <tag> <file>           prints the title, writes the notes
    python3 scripts/release.py news <tag> <file>            writes the news the app reads (ADR 0016)

`sign` reads SIGNING_KEYSTORE (the PKCS12 file in base64) and SIGNING_PASSWORD. `apk` compares with
the owner's certificate, or with `--certificate <sha-256>` in the workflow's trial on a pull request.
Exit 0: yes, done. 1: no, with the reasons. 2: called wrongly.
"""

import argparse
import base64
import binascii
import json
import os
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ElementTree
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APPLICATION_ID = "ng.tshia.tiggidytaggidy"
# Public, every APK carries it (ADR 0006, checked on the APKs of the releases).
OWNER_CERTIFICATE = "af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4"

# A release number, <major>.<minor> (ADR 0014): two numbers, no leading zeros.
_NUMBER = re.compile(r"(0|[1-9]\d*)\.(0|[1-9]\d*)")
_TAG = re.compile(r"v([1-9]\d*\.(?:0|[1-9]\d*))")
_VERSION = re.compile(r"^tiggidy\.version=(\S+)\s*$", re.MULTILINE)
_COMMENT = re.compile(r"\A\s*<!--(.*?)-->", re.DOTALL)
_CERTIFICATE = re.compile(r"certificate SHA-256 digest: ([0-9a-f]{64})")
_PACKAGE = re.compile(r"^package: name='([^']*)' versionCode='([^']*)' versionName='([^']*)'", re.M)
_NATIVE = re.compile(r"^(?:alt-)?native-code: (.*)$", re.MULTILINE)


class Refused(Exception):
    """The release must not go on; the message says why."""


def run(*command: str, cwd: Path | None = None) -> str:
    """The output of a command; what it wrote as an error becomes the reason when it fails."""
    result = subprocess.run(command, cwd=cwd, capture_output=True, text=True, check=False)
    if result.returncode != 0:
        raise Refused(f"{Path(command[0]).name} failed: {(result.stderr or result.stdout).strip()}")
    return result.stdout


def version_code(number: str) -> int:
    """The version code of release <number>, as app/build.gradle.kts has it: the major number plus
    one up to release 11.0, whose codes are published, and major * 1000 + minor after it."""
    match = _NUMBER.fullmatch(number)
    if match:
        major, minor = int(match[1]), int(match[2])
        if minor <= 999 and (minor == 0 or major >= 12):
            return major + 1 if major <= 11 and minor == 0 else major * 1000 + minor
    raise Refused(f"'{number}' is no release number")


def release_number(tag: str) -> str:
    match = _TAG.fullmatch(tag)
    if not match:
        raise Refused(f"'{tag}' is not a release tag: 'v' and <major>.<minor>, such as v12.0")
    version_code(match[1])
    return match[1]


def title(tag: str, root: Path = ROOT) -> str:
    """The release's title, which is the first line of the annotated tag's message."""
    number = release_number(tag)
    if run("git", "cat-file", "-t", f"refs/tags/{tag}", cwd=root).strip() != "tag":
        raise Refused(f"{tag} has no message: git tag -a {tag} -m 'Release {number}: <catcher>'")
    subject = run(
        "git", "for-each-ref", "--format=%(contents:subject)", f"refs/tags/{tag}", cwd=root
    ).strip()
    if not re.fullmatch(rf"Release {re.escape(number)}: \S.*", subject):
        raise Refused(f"the tag's message is '{subject}', not 'Release {number}: <catcher>'")
    return subject


def notes(tag: str, root: Path = ROOT, language: str = "") -> str:
    """The release notes without the comment at the top of their file; [language] is ".de" or none."""
    path = f"tasks/release-{release_number(tag)}-notes{language}.md"
    file = root / path
    if not file.is_file():
        raise Refused(f"{path} is missing")
    text = file.read_text(encoding="utf-8")
    comment = _COMMENT.match(text)
    if comment and "DRAFT" in comment[1]:
        raise Refused(f"the comment at the top of {path} still says DRAFT")
    body = text[comment.end() :] if comment else text
    if not body.strip():
        raise Refused(f"{path} has no text")
    return body.strip() + "\n"


# The sections of the notes that the app shows, by their heading in each language.
SECTIONS = {
    "en": {"New": "new", "Changed": "changed", "Fixed": "fixed"},
    "de": {"Neu": "new", "Geändert": "changed", "Behoben": "fixed"},
}
_POINT = re.compile(r"\*\*(.+?)\*\*\s*(.*)", re.DOTALL)
_MARKS = re.compile(r"\[([^\]]+)\]\([^)]*\)|\*\*([^*]+)\*\*|`([^`]+)`")


def plain(text: str) -> str:
    """Markdown as the app shows it: links, bold and code without their marks, in one line."""
    return " ".join(_MARKS.sub(lambda m: m[1] or m[2] or m[3], text).split())


def changes(text: str, language: str, path: str) -> dict[str, list[dict[str, str]]]:
    """The points of New, Changed and Fixed in the notes [text]: a title in bold and what follows."""
    found: dict[str, list[dict[str, str]]] = {"new": [], "changed": [], "fixed": []}
    for part in re.split(r"^### ", text, flags=re.MULTILINE)[1:]:
        heading, _, body = part.partition("\n")
        kind = SECTIONS[language].get(heading.strip())
        if kind is None:
            continue
        for item in re.split(r"^- ", body, flags=re.MULTILINE)[1:]:
            match = _POINT.match(item)
            if not match:
                raise Refused(f"{path}: a point of '{heading}' has no title in bold: {item[:60]!r}")
            found[kind].append({"title": plain(match[1]).rstrip(":,"), "text": plain(match[2])})
    return found


def points(number: str, root: Path) -> dict[str, list[dict[str, str]]]:
    """The points of the news window in every language the app has."""
    name = re.compile(rf"news_{number.replace('.', '_')}_(\d+)_(title|text)")
    found = {}
    for file in sorted((root / "app/src/main/res").glob("values*/strings.xml")):
        language = file.parent.name.removeprefix("values").removeprefix("-") or "en"
        texts: dict[int, dict[str, str]] = {}
        for string in ElementTree.parse(file).getroot().iter("string"):
            if match := name.fullmatch(string.get("name", "")):
                # The escapes of a string resource: \' \" \n \@ \?
                text = re.sub(r"\\(.)", lambda m: " " if m[1] == "n" else m[1], "".join(string.itertext()))
                texts.setdefault(int(match[1]), {})[match[2]] = " ".join(text.split())
        found[language] = [{"title": p["title"], "text": p["text"]} for _, p in sorted(texts.items())]
        if not found[language]:
            raise Refused(f"{file.relative_to(root)} has no news of release {number}")
    if "en" not in found:
        raise Refused("the app has no English texts")
    return found


def news(tag: str, root: Path = ROOT) -> str:
    """What the installed app shows of this release before it is installed (SPEC-update-sheet)."""
    number = release_number(tag)
    lists = {}
    for language, suffix in (("en", ""), ("de", ".de")):
        path = f"tasks/release-{number}-notes{suffix}.md"
        lists[language] = changes(notes(tag, root, suffix), language, path)
    counts = [[len(of) for of in lists[language].values()] for language in ("en", "de")]
    if counts[0] != counts[1]:
        raise Refused(f"the notes have {counts[0]} new, changed and fixed points, the German ones {counts[1]}")
    if not any(counts[0]):
        raise Refused(f"the notes of {number} have no point under New, Changed or Fixed")
    content = {"format": 1, "number": number, "points": points(number, root), "changes": lists}
    return json.dumps(content, ensure_ascii=False, indent=1) + "\n"


def check_tag(tag: str, root: Path = ROOT) -> None:
    """The tag, the number in the code, the title, the notes and the news fit, and it is on main."""
    number = release_number(tag)
    version = _VERSION.search((root / "gradle.properties").read_text(encoding="utf-8"))
    if not version or version[1] != number:
        found = version[1] if version else "missing"
        raise Refused(f"the tag is {tag}, but tiggidy.version is {found}")
    title(tag, root)
    news(tag, root)
    commit = run("git", "rev-parse", f"refs/tags/{tag}^{{commit}}", cwd=root).strip()
    on_main = run("git", "rev-list", "origin/main", cwd=root).split()
    if commit not in on_main:
        raise Refused(f"{tag} is on {commit[:7]}, which is not on main")


def build_tool(name: str) -> str:
    """A program of the Android build tools; from the PATH where no SDK is set."""
    home = os.environ.get("ANDROID_HOME")
    return str(Path(home) / "build-tools" / "36.0.0" / name) if home else name


def sign(unsigned: Path, signed: Path) -> None:
    """Signs with the key from the environment, which is on the disk only while this runs."""
    keystore = os.environ.get("SIGNING_KEYSTORE", "")
    if not keystore or not os.environ.get("SIGNING_PASSWORD"):
        raise Refused(
            "the signing key is not set: run scripts/release_setup.py where the key is (ADR 0013)"
        )
    try:
        content = base64.b64decode("".join(keystore.split()), validate=True)
    except binascii.Error:
        raise Refused("SIGNING_KEYSTORE is not base64") from None
    with tempfile.TemporaryDirectory() as folder:  # mkdtemp: readable by this user only
        file = Path(folder) / "signing.p12"
        file.write_bytes(content)
        # v3 alone, as every release so far (ADR 0006); no --key-pass: PKCS12 has one password.
        run(
            build_tool("apksigner"), "sign", "--ks", str(file), "--ks-type", "pkcs12",
            "--ks-pass", "env:SIGNING_PASSWORD", "--v1-signing-enabled", "false",
            "--v2-signing-enabled", "false", "--v3-signing-enabled", "true",
            "--v4-signing-enabled", "false", "--out", str(signed), str(unsigned),
        )  # fmt: skip


# What an APK needs to update itself (ADR 0015); `-Ptiggidy.updates=false` leaves both out.
UPDATE_PERMISSIONS = (
    "android.permission.REQUEST_INSTALL_PACKAGES",
    "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION",
)


def apk_faults(badging: str, certificates: str, number: str, certificate: str) -> list[str]:
    """What `aapt2 dump badging` and `apksigner verify --print-certs` say against the APK."""
    faults = []
    package = _PACKAGE.search(badging)
    expected = (APPLICATION_ID, str(version_code(number)), number)
    if not package or package.groups() != expected:
        found = package.groups() if package else "nothing"
        faults.append(f"id, versionCode and versionName are {found}, not {expected}")
    if "application-debuggable" in badging:
        faults.append("it is a debug build")
    native = _NATIVE.findall(badging)
    if native != ["'arm64-v8a'"]:
        faults.append(f"its native code is for {native}, not for arm64-v8a alone")
    for permission in UPDATE_PERMISSIONS:
        if f"uses-permission: name='{permission}'" not in badging:
            faults.append(f"it cannot update itself without {permission}")
    signers = set(_CERTIFICATE.findall(certificates))
    if signers != {certificate}:
        faults.append(f"it is signed by {sorted(signers)}, not by {certificate}")
    return faults


def check_apk(apk: Path, number: str, certificate: str) -> None:
    badging = run(build_tool("aapt2"), "dump", "badging", str(apk))
    certificates = run(build_tool("apksigner"), "verify", "--print-certs", str(apk))
    run(build_tool("zipalign"), "-c", "-P", "16", "4", str(apk))
    faults = apk_faults(badging, certificates, number, certificate)
    if faults:
        raise Refused(f"{apk.name}: " + "; ".join(faults))


def main(arguments: list[str]) -> int:
    parser = argparse.ArgumentParser(description="The steps of the release workflow (ADR 0013).")
    steps = parser.add_subparsers(dest="step", required=True)
    step = steps.add_parser("tag")
    step.add_argument("tag")
    step = steps.add_parser("sign")
    step.add_argument("unsigned", type=Path)
    step.add_argument("signed", type=Path)
    step = steps.add_parser("apk")
    step.add_argument("apk", type=Path)
    step.add_argument("number")
    step.add_argument("--certificate", default=OWNER_CERTIFICATE)
    step = steps.add_parser("notes")
    step.add_argument("tag")
    step.add_argument("file", type=Path)
    step = steps.add_parser("news")
    step.add_argument("tag")
    step.add_argument("file", type=Path)
    given = parser.parse_args(arguments)
    try:
        if given.step == "tag":
            check_tag(given.tag)
        elif given.step == "sign":
            sign(given.unsigned, given.signed)
        elif given.step == "apk":
            check_apk(given.apk, given.number, given.certificate)
        elif given.step == "news":
            given.file.write_text(news(given.tag), encoding="utf-8")
        else:
            given.file.write_text(notes(given.tag), encoding="utf-8")
            print(title(given.tag))
    except Refused as reason:
        print(f"release: {reason}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
