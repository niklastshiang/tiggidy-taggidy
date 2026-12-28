#!/usr/bin/env python3
"""Gives GitHub what the release workflow needs (ADR 0013). The owner runs it, once, where the key is.

    python3 scripts/release_setup.py

It makes the environment `release` (only tags `v*`, only after the owner's approval) and puts three
secrets into GitHub: the signing key and its password into that environment, the app's AcoustID key
into the repository. They are read from ~/.gradle/gradle.properties and the key file it names, go to
`gh` through its standard input, and are never printed. Needs `gh` (signed in) and `openssl`.
"""

import base64
import json
import os
import re
import subprocess
import sys
from pathlib import Path

from release import OWNER_CERTIFICATE

REPOSITORY = "niklastshiang/tiggidy-taggidy"
ENVIRONMENT = "release"
PROPERTIES = Path.home() / ".gradle" / "gradle.properties"
STORE, PASSWORD, KEY_PASSWORD, ACOUSTID = (
    "tiggidy.signing.storeFile",
    "tiggidy.signing.storePassword",
    "tiggidy.signing.keyPassword",
    "tiggidy.acoustid.client",
)


def properties(text: str) -> dict[str, str]:
    """The `name=value` lines of a properties file; a backslash keeps the character after it."""
    found = {}
    for line in text.splitlines():
        name, separator, value = line.strip().partition("=")
        if separator and not name.startswith(("#", "!")):
            found[name.strip()] = re.sub(r"\\(.)", r"\1", value.lstrip())
    return found


def gh(*arguments: str, given: str | None = None) -> str:
    """Runs gh; its own error message is shown, what it was given is not."""
    result = subprocess.run(
        ["gh", *arguments], input=given, stdout=subprocess.PIPE, text=True, check=False
    )
    if result.returncode != 0:
        sys.exit(f"release_setup: 'gh {arguments[0]}' failed, see above; run it again when mended")
    return result.stdout


def certificate(store: Path, password: str) -> str:
    """The SHA-256 of the certificate in the key file, so that no wrong file is uploaded."""
    environment = {**os.environ, "SIGNING_PASSWORD": password}
    opened = subprocess.run(
        ["openssl", "pkcs12", "-in", str(store), "-nokeys", "-passin", "env:SIGNING_PASSWORD"],
        env=environment, capture_output=True, check=False,
    )  # fmt: skip
    if opened.returncode != 0:
        sys.exit("release_setup: the key file does not open with the password beside it")
    printed = subprocess.run(
        ["openssl", "x509", "-noout", "-fingerprint", "-sha256"],
        input=opened.stdout, capture_output=True, check=False,
    )  # fmt: skip
    return printed.stdout.decode().rpartition("=")[2].strip().replace(":", "").lower()


def make_environment() -> None:
    owner = int(gh("api", "user", "--jq", ".id"))
    path = f"repos/{REPOSITORY}/environments/{ENVIRONMENT}"
    rules = {
        "reviewers": [{"type": "User", "id": owner}],
        "deployment_branch_policy": {"protected_branches": False, "custom_branch_policies": True},
    }
    gh("api", "-X", "PUT", path, "--input", "-", given=json.dumps(rules))
    policies = f"{path}/deployment-branch-policies"
    there = json.loads(gh("api", policies))["branch_policies"]
    if not any(policy["name"] == "v*" and policy.get("type", "tag") == "tag" for policy in there):
        gh("api", "-X", "POST", policies, "-f", "name=v*", "-f", "type=tag")


def main() -> None:
    if not PROPERTIES.is_file():
        sys.exit(f"release_setup: {PROPERTIES} is missing; run this on the computer with the key")
    values = properties(PROPERTIES.read_text(encoding="utf-8"))
    missing = [name for name in (STORE, PASSWORD, KEY_PASSWORD, ACOUSTID) if not values.get(name)]
    if missing:
        sys.exit(f"release_setup: not in {PROPERTIES}: {', '.join(missing)}")
    if values[PASSWORD] != values[KEY_PASSWORD]:
        sys.exit("release_setup: the key has a password of its own; the workflow knows only one")
    store = Path(values[STORE]).expanduser()
    if not store.is_file():
        sys.exit(f"release_setup: there is no key file at {store}")
    if certificate(store, values[PASSWORD]) != OWNER_CERTIFICATE:
        sys.exit(f"release_setup: {store} is not the key the releases are signed with (ADR 0006)")

    # The environment with its rules first: the key never lies in one that is open.
    make_environment()
    print(f"environment '{ENVIRONMENT}': only tags v*, only after your approval")
    keystore = base64.b64encode(store.read_bytes()).decode()
    in_environment = ("--repo", REPOSITORY, "--env", ENVIRONMENT)
    gh("secret", "set", "SIGNING_KEYSTORE", *in_environment, given=keystore)
    gh("secret", "set", "SIGNING_PASSWORD", *in_environment, given=values[PASSWORD])
    gh("secret", "set", "ACOUSTID_CLIENT", "--repo", REPOSITORY, given=values[ACOUSTID])
    print("secrets set: SIGNING_KEYSTORE, SIGNING_PASSWORD (environment), ACOUSTID_CLIENT")


if __name__ == "__main__":
    main()
