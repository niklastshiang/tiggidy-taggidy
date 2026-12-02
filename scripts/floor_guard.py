#!/usr/bin/env python3
"""Floor guard: diff-based check of the floor from CONSTRAINTS.md.

Port of the reference from agent-skills/constraint-driven-development
(references/floor-guard.md). Contract: exit 0 = clean, 1 = violation, 2 = guard could not
run. Reports the rule and location, never the value of a secret. Adapted from Stickler's
port (GPL-3.0-or-later, same owner) to this project's languages: Rust, Kotlin and the Python
scripts.

Usage: python scripts/floor_guard.py [--base <ref>] [--message <file>] [--defer-deletions]
       [--defer-exceptions]   (default base: HEAD = uncommitted work)

A deleted test file passes only with a reason in the commit message (CONSTRAINTS.md), one line
per file:  Test-deleted: <path> - <reason>
The commit-msg hook gives the message (--message); with --base the messages of the commits
since the base count. The pre-commit check runs before a message exists and passes
--defer-deletions, leaving that one rule to the commit-msg hook (owner, 2026-11-30).

Tests removed from a test file that stays (it loses assertions on balance) pass the same way, one
line per file:  Tests-removed: <path> - <reason>
The pre-commit check passes --defer-removals for it (owner, 2026-12-02).

A new row in the Exceptions table of CONSTRAINTS.md passes the same way, once the owner agreed
to it, one line per row:  Exception-approved: <ID> - <the owner's decision and date>
The pre-commit check passes --defer-exceptions for it (owner, 2026-12-01).
"""

from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
from dataclasses import dataclass
from pathlib import Path


def git(args: list[str], *, diff_exit: bool = False) -> str | None:
    """Call git; None on error. `diff --no-index` exits with 1 when there are differences."""
    proc = subprocess.run(
        ["git", *args], capture_output=True, text=True, encoding="utf-8", errors="replace"
    )
    if proc.returncode == 0 or (diff_exit and proc.returncode == 1):
        return proc.stdout
    return None


def bail(msg: str) -> None:
    print(f"floor-guard: {msg}", file=sys.stderr)
    sys.exit(2)


@dataclass
class Line:
    file: str
    text: str


SUPPRESSIONS = re.compile(
    # Rust: lint allowances, rustfmt skips, coverage switches
    r"#!?\[\s*(allow|expect)\s*\(|#!?\[\s*rustfmt::skip\b|\bcoverage\s*\(\s*off\s*\)"
    r"|#!?\[\s*cfg_attr\s*\([^)]*\b(allow|expect)\s*\("
    # Kotlin and Android: annotations, Lint switches, IDE inspections, coverage exclusions
    r"|@(file\s*:\s*)?Suppress(Lint|Warnings)?\s*\(|tools:ignore\s*=|//\s*noinspection\b"
    r"|\bExclude(d)?FromCoverage\b|\babortOnError\s*=\s*false"
    r"|\bwarningsAsErrors\s*=\s*false|\bignoreFailures\s*=\s*true"
    # Python (scripts): linters and coverage
    r"|#\s*noqa|#\s*type:\s*ignore|#\s*pragma:\s*no\s*cover"
    r"|gitleaks:allow"
)
STUBS = re.compile(
    r"\btodo!\s*\(|\bunimplemented!\s*\("  # Rust placeholders
    r"|\bTODO\s*\(|\bNotImplementedError\b"  # Kotlin: TODO() throws NotImplementedError
    r"|catch\s*\([^)]*\)\s*\{\s*\}"  # Kotlin: an empty catch
    r"|raise\s+NotImplementedError|except\b[^:]*:\s*pass\b|\bpass\s*#\s*stub"  # Python
    r"|\bTODO\b|\bFIXME\b"
)
SKIPS = re.compile(
    r"#\[\s*ignore\b"  # Rust
    r"|@Ignore\b|@Disabled\b|\bAssume\.assume\w*\(|\bassume(True|False)\s*\("  # JUnit
    r"|\bunittest\.skip\w*\b|\.skipTest\(|@pytest\.mark\.(skip|xfail)\b|\bpytest\.skip\("
)
# Patterns only; the value is never printed.
SECRETS = re.compile(
    r"\bhf_[A-Za-z0-9]{30,}\b|\bgh[pousr]_[A-Za-z0-9]{30,}\b|BEGIN [A-Z ]*PRIVATE KEY"
)
BINARIES = re.compile(
    r"\.(wav|mp3|flac|ogg|opus|m4a|aac|ckpt|pth|pt|safetensors|onnx|ort|apk|aab|aar|so"
    r"|jks|keystore|p12)$",
    re.IGNORECASE,
)
EXCEPTION_ROW = re.compile(r"^\| *((?:W|E)\d+) *\|")
# "Test-deleted: <path> - <reason>" (hyphen, en or em dash); the reason must not be empty.
DELETION_REASON = re.compile(r"^Test-deleted:[ \t]*(\S+)[ \t]+[-–—][ \t]+\S", re.MULTILINE)
# "Tests-removed: <path> - <reason>": tests taken out of a test file that stays.
REMOVAL_REASON = re.compile(r"^Tests-removed:[ \t]*(\S+)[ \t]+[-–—][ \t]+\S", re.MULTILINE)
# "Exception-approved: <ID> - <decision>"; the decision must not be empty.
EXCEPTION_APPROVAL = re.compile(
    r"^Exception-approved:[ \t]*((?:W|E)\d+)[ \t]+[-–—][ \t]+\S", re.MULTILINE
)

MIN_BEFORE = re.compile(
    r"(>=|>|≥|at least|minimum|\bmin\b|no less than|not fall|not drop|mindestens"
    r"|fail[-_]under(-lines)?=?|minbound\()\s*$"  # the text before is lower-cased
)
MAX_BEFORE = re.compile(
    r"(<=|<|≤|at most|maximum|\bmax\b|no more than|under|below|not grow|not exceed|höchstens)\s*$"
)
MIN_AFTER = re.compile(r"^\s*\S*\s*(?:\|\s*)?(or more|or higher|must not fall|must not drop)")
MAX_AFTER = re.compile(r"^\s*\S*\s*(?:\|\s*)?(or less|or lower|must not grow|must not exceed)")


def is_test(path: str) -> bool:
    return bool(
        re.search(r"(^|/)test_[^/]*\.py$|_test\.py$", path)  # Python (scripts)
        or re.search(r"(^|/)tests/.*\.rs$|(^|/)tests?\.rs$", path)  # Rust
        or re.search(r"(^|/)src/(test|androidTest)/.*\.kt$|Test\.kt$", path)  # Kotlin
    )


def is_constraints(path: str) -> bool:
    return path.endswith("CONSTRAINTS.md")


def is_guard(path: str) -> bool:
    """The guard itself and its tests contain the patterns on purpose."""
    return path.endswith("scripts/floor_guard.py") or path.endswith(
        "scripts/tests/test_floor_guard.py"
    )


def rule_key(text: str) -> str | None:
    s = text.strip()
    if s.startswith("|"):
        cells = [c.strip() for c in s.split("|") if c.strip()]
        return cells[0] if cells else ""
    if re.match(r"^[-*] ", s):
        return s[2:].split(":")[0].strip()
    return None


def thresholds(text: str) -> list[tuple[float, str | None]]:
    out: list[tuple[float, str | None]] = []
    for m in re.finditer(r"\d+(?:\.\d+)?", text):
        before = text[max(0, m.start() - 24) : m.start()].lower()
        after = text[m.end() : m.end() + 40].lower()
        if MIN_BEFORE.search(before) or MIN_AFTER.search(after):
            direction: str | None = "min"
        elif MAX_BEFORE.search(before) or MAX_AFTER.search(after):
            direction = "max"
        else:
            direction = None
        out.append((float(m.group()), direction))
    return out


def parse_diff(diff: str) -> tuple[list[Line], list[Line], list[str], list[str]]:
    """Unified diff → added/removed lines, deleted and new files."""
    added: list[Line] = []
    removed: list[Line] = []
    deleted: list[str] = []
    created: list[str] = []
    file = old_file = ""
    in_header = False

    def path_of(s: str) -> str:
        return re.sub(r"^[ab]/", "", s)

    for line in diff.split("\n"):
        if line.startswith("diff "):
            in_header = True
        elif line.startswith("@@"):
            in_header = False
        elif in_header:
            if line.startswith("--- "):
                old_file = path_of(line[4:])
            elif line.startswith("+++ "):
                new_file = path_of(line[4:])
                file = old_file if new_file == "/dev/null" else new_file
                if new_file == "/dev/null":
                    deleted.append(file)
                elif old_file == "/dev/null":
                    created.append(file)
        elif line.startswith("+"):
            added.append(Line(file, line[1:]))
        elif line.startswith("-"):
            removed.append(Line(file, line[1:]))
    return added, removed, deleted, created


def deletion_reasons(message: str) -> set[str]:
    """The paths a commit message gives a reason for deleting."""
    return {m.group(1) for m in DELETION_REASON.finditer(message)}


def removal_reasons(message: str) -> set[str]:
    """The test files a commit message gives a reason for removing tests from."""
    return {m.group(1) for m in REMOVAL_REASON.finditer(message)}


def approved_exceptions(message: str) -> set[str]:
    """The IDs of the Exceptions rows a commit message says the owner approved."""
    return {m.group(1) for m in EXCEPTION_APPROVAL.finditer(message)}


def check(
    diff: str,
    reasons: set[str] | frozenset[str] = frozenset(),
    *,
    defer_deletions: bool = False,
    approved: set[str] | frozenset[str] = frozenset(),
    defer_exceptions: bool = False,
    removals: set[str] | frozenset[str] = frozenset(),
    defer_removals: bool = False,
) -> list[tuple[str, str, str]]:
    """The findings of `diff`; a deleted test file in `reasons` passes, and with
    `defer_deletions` deleted test files are left to the commit-msg hook. Likewise a new
    Exceptions row whose ID is in `approved`, and every new row with `defer_exceptions`; and a
    test file that loses assertions when it is in `removals`, every such file with
    `defer_removals`."""
    added, removed, deleted, created = parse_diff(diff)
    findings: list[tuple[str, str, str]] = []

    def flag(rule: str, path: str, text: str) -> None:
        findings.append((rule, path, text.strip()[:120]))

    for f in created:
        if BINARIES.search(f):
            flag("binary-in-git", f, "audio, weights, builds and keys do not belong in the repo")

    for ln in added:
        if is_guard(ln.file):
            continue
        is_doc = ln.file.endswith(".md")  # docs name the patterns without applying them
        if SUPPRESSIONS.search(ln.text) and not is_doc:
            flag("silenced-checker", ln.file, ln.text)
        if STUBS.search(ln.text) and not is_doc:
            flag("unfinished-work", ln.file, ln.text)
        if SKIPS.search(ln.text) and not is_doc:
            flag("test-made-easier", ln.file, ln.text)
        if SECRETS.search(ln.text):
            flag("secret", ln.file, "<redacted>")
        row = EXCEPTION_ROW.match(ln.text.strip()) if is_constraints(ln.file) else None
        if row and not defer_exceptions and row.group(1) not in approved:
            flag("new-exception", ln.file, ln.text)

    for f in deleted:
        if is_test(f) and not defer_deletions and f not in reasons:
            flag("test-deleted", f, "file deleted (no 'Test-deleted: <path> - <reason>' line)")
    # A changed assertion (removed + new in the same file) is not a weakening;
    # it is reported when a test file loses assertions on balance.
    assertion = re.compile(
        r"\bassert\w*!?\s*\(|\bassert\b|\bfail\s*\(|\bpanic!\s*\("  # Rust, JUnit, Python
        r"|\bassertThat\b|\bshould\w*\b|\bself\.assert\w+\("
    )
    lost: dict[str, list[str]] = {}
    for ln in removed:
        if is_test(ln.file) and ln.file not in deleted and assertion.search(ln.text):
            lost.setdefault(ln.file, []).append(ln.text)
    for path, texts in lost.items():
        gained = sum(1 for a in added if a.file == path and assertion.search(a.text))
        if len(texts) > gained and not defer_removals and path not in removals:
            for text in texts:
                flag("assertion-removed", path, text)

    removed_rules = [r for r in removed if is_constraints(r.file) and rule_key(r.text) is not None]
    added_rules = [a for a in added if is_constraints(a.file) and rule_key(a.text) is not None]
    for r in removed_rules:
        a = next((x for x in added_rules if rule_key(x.text) == rule_key(r.text)), None)
        if a is None:
            if not EXCEPTION_ROW.match(r.text.strip()):
                flag("rule-removed", r.file, r.text)
            continue
        before, after = thresholds(r.text), thresholds(a.text)
        verdict = None
        for direction in ("min", "max", None):
            was = [n for n, d in before if d == direction]
            now = [n for n, d in after if d == direction]
            for i, b in enumerate(was):
                if verdict:
                    break
                if i >= len(now):
                    verdict = "threshold-removed"
                elif now[i] == b:
                    continue
                elif (
                    (direction == "min" and now[i] < b)
                    or (direction == "max" and now[i] > b)
                    or direction is None
                ):
                    verdict = "threshold-loosened" if direction else "threshold-changed"
        if verdict:
            flag(verdict, r.file, f"{r.text}  ->  {a.text}")
    return findings


EMPTY_TREE = "4b825dc642cb6eb9a060e54bf8d69288fbee4904"  # git's well-known empty tree


def collect_diff(base: str) -> tuple[str, str]:
    """The diff of the work since `base` (untracked files included) and the merge base."""
    top = git(["rev-parse", "--show-toplevel"])
    if not top:
        bail("not inside a git work tree")
    os.chdir(top.strip())
    if base == "HEAD" and git(["rev-parse", "--verify", "--quiet", "HEAD"]) is None:
        # No commit yet (the first commit): everything is new, compared with the empty tree.
        merge_base = EMPTY_TREE
    else:
        merge_base = git(["merge-base", base, "HEAD"])
    if not merge_base:
        bail(f"no merge base against {base}")
    tracked = git(["diff", "--unified=0", merge_base.strip(), "--"])
    if tracked is None:
        bail("could not diff")
    untracked_list = git(["ls-files", "--others", "--exclude-standard"])
    if untracked_list is None:
        bail("could not list untracked files")
    parts = [tracked]
    for f in filter(None, untracked_list.split("\n")):
        d = git(["diff", "--no-index", "--unified=0", "/dev/null", f], diff_exit=True)
        if d is None:
            bail(f"could not diff untracked file {f}")
        parts.append(d)
    return "\n".join(parts), merge_base.strip()


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default="HEAD")
    parser.add_argument("--message", help="the commit message file (commit-msg hook)")
    parser.add_argument(
        "--defer-deletions",
        action="store_true",
        help="leave deleted test files to the commit-msg hook (pre-commit, no message yet)",
    )
    parser.add_argument(
        "--defer-exceptions",
        action="store_true",
        help="leave new Exceptions rows to the commit-msg hook (pre-commit, no message yet)",
    )
    parser.add_argument(
        "--defer-removals",
        action="store_true",
        help="leave removed assertions to the commit-msg hook (pre-commit, no message yet)",
    )
    args = parser.parse_args()
    diff, merge_base = collect_diff(args.base)
    messages: list[str] = []
    if args.message:
        try:
            messages.append(Path(args.message).read_text(encoding="utf-8"))
        except OSError as e:
            bail(f"could not read the commit message: {e}")
    if args.base != "HEAD":
        log = git(["log", "--format=%B", f"{merge_base}..HEAD"])
        if log is None:
            bail("could not read the commit messages")
        messages.append(log)
    findings = check(
        diff,
        {path for m in messages for path in deletion_reasons(m)},
        defer_deletions=args.defer_deletions,
        approved={row for m in messages for row in approved_exceptions(m)},
        defer_exceptions=args.defer_exceptions,
        removals={path for m in messages for path in removal_reasons(m)},
        defer_removals=args.defer_removals,
    )
    if not findings:
        print("floor-guard: clean")
        sys.exit(0)
    print(f"floor-guard: {len(findings)} floor violation(s):", file=sys.stderr)
    for rule, path, text in findings:
        print(f"  [{rule}] {path}: {text}", file=sys.stderr)
    print(
        "\nEvery finding lowers the bar. Fix the code or use a registered exception.",
        file=sys.stderr,
    )
    sys.exit(1)


if __name__ == "__main__":
    main()
