#!/usr/bin/env python3
"""Checks that R8 left in the release APK what the Rust core is reached through (ADR 0009).

JNA binds every `external fun` of the generated bindings to the core by its name, and finds its
own classes from native code. A keep rule that no longer holds shows only on a phone, as a crash
at the first call; this reads the APK's dex files instead and names what is gone.

    python3 scripts/release_keeps.py <release.apk> <generated bindings .kt>

Exit 0: everything is there. 1: something is missing. 2: the check could not run.
"""

import io
import re
import sys
import zipfile
from pathlib import Path

# The classes of JNA the bindings and its native side cannot do without.
JNA_CLASSES = [
    "Lcom/sun/jna/Native;",
    "Lcom/sun/jna/Structure;",
    "Lcom/sun/jna/Pointer;",
    "Lcom/sun/jna/Callback;",
]

_EXTERNAL = re.compile(r"\bexternal fun (\w+)\(")
_DEX = re.compile(r"classes\d*\.dex")


def external_functions(bindings: str) -> list[str]:
    """The names of the functions the bindings bind to the core, in their order."""
    return _EXTERNAL.findall(bindings)


def _entry(name: str) -> bytes:
    """A name as a dex file's string table holds it: its length, the name, a zero byte."""
    encoded = name.encode()
    if len(encoded) > 127:
        sys.exit(f"release_keeps: '{name}' is longer than one length byte holds")
    return bytes([len(encoded)]) + encoded + b"\x00"


def missing(apk: bytes, functions: list[str]) -> list[str]:
    """Those of the JNA classes and of [functions] that no dex file of the APK names."""
    with zipfile.ZipFile(io.BytesIO(apk)) as archive:
        dex = [archive.read(name) for name in archive.namelist() if _DEX.fullmatch(name)]
    return [
        name
        for name in JNA_CLASSES + functions
        if not any(_entry(name) in content for content in dex)
    ]


def check(apk: bytes, bindings: str) -> list[str]:
    """What is missing in the APK; ends with 2 when the bindings name no function at all."""
    functions = external_functions(bindings)
    if not functions:
        print("release_keeps: no `external fun` in the bindings; nothing to check", file=sys.stderr)
        sys.exit(2)
    return missing(apk, functions)


def main(arguments: list[str]) -> int:
    if len(arguments) != 2:
        print(__doc__, file=sys.stderr)
        return 2
    try:
        apk = Path(arguments[0]).read_bytes()
        bindings = Path(arguments[1]).read_text(encoding="utf-8")
    except OSError as error:
        print(f"release_keeps: {error}", file=sys.stderr)
        return 2
    gone = check(apk, bindings)
    for name in gone:
        print(f"release_keeps: R8 removed or renamed {name}", file=sys.stderr)
    return 1 if gone else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
