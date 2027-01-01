"""Tests for scripts/release.py: what may become a release, and with which signature."""

import base64
import contextlib
import io
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))

import release

# `aapt2 dump badging` and `apksigner verify --print-certs` on the published APK of release 7
# (2026-12-28), cut to the lines that are read and a few beside them.
BADGING = """\
package: name='ng.tshia.tiggidytaggidy' versionCode='8' versionName='7' platformBuildVersionName='17' platformBuildVersionCode='37' compileSdkVersion='37' compileSdkVersionCodename='17'
application-label:'Tiggidy Taggidy'
native-code: 'arm64-v8a'
"""
CERTIFICATES = """\
Signer #1 certificate DN: CN=Tiggidy-Taggidy
Signer #1 certificate SHA-256 digest: af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4
Signer #1 certificate SHA-1 digest: efe0d2e7ea2ddff3a8870fed5077be82c45a2ee2
"""


def without_git_variables() -> dict[str, str]:
    """The environment without what git gives a hook, which would point at the real repository."""
    return {name: value for name, value in os.environ.items() if not name.startswith("GIT_")}


class TagTest(unittest.TestCase):
    def setUp(self):
        self.config = (ROOT / ".git").is_dir() and (ROOT / ".git" / "config").read_bytes()
        environment = mock.patch.dict(os.environ, without_git_variables(), clear=True)
        environment.start()
        self.addCleanup(environment.stop)
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.repo = Path(folder.name)
        self.git("init", "--quiet", "--initial-branch=main")
        (self.repo / "tasks").mkdir()
        (self.repo / "gradle.properties").write_text("# number\ntiggidy.version=12.1\nother=1\n")
        self.write_notes("<!-- As published. -->\n\nFirst paragraph.\n\n### New\n")
        self.commit()
        self.git("update-ref", "refs/remotes/origin/main", "HEAD")

    def tearDown(self):
        if self.config:
            self.assertEqual(self.config, (ROOT / ".git" / "config").read_bytes())

    def git(self, *arguments: str) -> None:
        identity = ["-c", "user.name=T", "-c", "user.email=t@example.org", "-c", "tag.gpgSign=false"]
        subprocess.run(["git", *identity, *arguments], cwd=self.repo, check=True)

    def commit(self) -> None:
        self.git("add", "--all")
        self.git("-c", "commit.gpgSign=false", "commit", "--quiet", "--message", "state")

    def write_notes(self, text: str) -> None:
        (self.repo / "tasks" / "release-12.1-notes.md").write_text(text)

    def tag(self, name: str = "v12.1", message: str = "Release 12.1: A catcher") -> None:
        self.git("tag", "--annotate", "--message", message, name)

    def refused(self, reason: str, tag: str = "v12.1") -> None:
        with self.assertRaisesRegex(release.Refused, reason):
            release.check_tag(tag, self.repo)

    def test_a_tag_that_fits_passes_and_gives_title_and_notes(self):
        self.tag()
        release.check_tag("v12.1", self.repo)
        self.assertEqual("Release 12.1: A catcher", release.title("v12.1", self.repo))
        self.assertEqual("First paragraph.\n\n### New\n", release.notes("v12.1", self.repo))

    def test_names_that_are_no_release_tag(self):
        names = ("12.1", "v9", "v10", "v9.1.0", "v9.01", "v09.1", "v0.1", "v12.1-rc1", "version12.1", "v")
        for name in names:
            with self.subTest(name):
                self.refused("is not a release tag", name)

    def test_a_number_that_is_not_the_apps(self):
        self.tag("v13.0", "Release 13.0: A catcher")
        self.refused("tiggidy.version is 12.1", "v13.0")

    def test_a_tag_without_a_message(self):
        self.git("tag", "v12.1")
        self.refused("has no message")

    def test_a_title_of_another_form(self):
        messages = ("Release v12.1: A catcher", "Release 12.0: A catcher", "Release 12.1", "v12.1")
        for message in messages:
            with self.subTest(message):
                self.git("tag", "--force", "--annotate", "--message", message, "v12.1")
                self.refused("not 'Release 12.1: <catcher>'")

    def test_notes_that_are_missing_empty_or_a_draft(self):
        self.tag()
        for text, reason in (
            ("<!-- DRAFT of the notes -->\n\nText.\n", "still says DRAFT"),
            ("<!-- As published. -->\n\n", "has no text"),
            ("", "has no text"),
        ):
            with self.subTest(text):
                self.write_notes(text)
                self.refused(reason)
        (self.repo / "tasks" / "release-12.1-notes.md").unlink()
        self.refused("is missing")

    def test_a_commit_that_is_not_on_main(self):
        self.write_notes("Changed beside main.\n")
        self.commit()
        self.tag()
        self.refused("is not on main")

    def test_an_older_commit_of_main_passes(self):
        self.tag()
        (self.repo / "later").write_text("x")
        self.commit()
        self.git("update-ref", "refs/remotes/origin/main", "HEAD")
        release.check_tag("v12.1", self.repo)


class VersionCodeTest(unittest.TestCase):
    """The rule of app/build.gradle.kts (ADR 0014)."""

    def test_the_examples_of_the_rule(self):
        examples = {"7.0": 8, "10.0": 11, "11.0": 12, "12.0": 12000, "12.1": 12001, "13.0": 13000, "12.34": 12034}
        for number, code in examples.items():
            with self.subTest(number):
                self.assertEqual(code, release.version_code(number))

    def test_numbers_that_no_release_can_have(self):
        for number in ("9", "9.1", "10.1", "11.1", "12.1000", "12.01", "12.0.0"):
            with self.subTest(number), self.assertRaises(release.Refused):
                release.version_code(number)


def badging(number: str, code: int) -> str:
    """The measured output with another number and code, and what a build that updates itself has."""
    updates = "".join(f"uses-permission: name='{name}'\n" for name in release.UPDATE_PERMISSIONS)
    return updates + BADGING.replace("versionCode='8'", f"versionCode='{code}'").replace(
        "versionName='7'", f"versionName='{number}'"
    )


class ApkTest(unittest.TestCase):
    def faults(
        self,
        output: str = badging("12.1", 12001),
        certificates: str = CERTIFICATES,
        number: str = "12.1",
    ):
        found = release.apk_faults(output, certificates, number, release.OWNER_CERTIFICATE)
        return " / ".join(found)

    def test_an_apk_that_fits_passes(self):
        self.assertEqual("", self.faults())
        self.assertEqual("", self.faults(badging("10.0", 11), number="10.0"))

    def test_another_number_or_id(self):
        fits = badging("12.1", 12001)
        self.assertIn("versionCode", self.faults(number="13.0"))
        self.assertIn("versionCode", self.faults(badging("12.1", 13)))
        self.assertIn("versionCode", self.faults(badging("12", 12001)))
        self.assertIn("versionCode", self.faults(fits.replace("taggidy' ", "taggidy.bench' ")))
        self.assertIn("nothing", self.faults(""))

    def test_a_build_for_a_store_is_no_release(self):
        """Whoever has it would never get another version by itself (ADR 0015)."""
        fits = badging("12.1", 12001)
        for permission in release.UPDATE_PERMISSIONS:
            with self.subTest(permission):
                line = f"uses-permission: name='{permission}'\n"
                self.assertIn(line, fits)
                self.assertIn(permission, self.faults(fits.replace(line, "")))

    def test_a_debug_build(self):
        self.assertIn("debug build", self.faults(badging("12.1", 12001) + "application-debuggable\n"))

    def test_native_code_for_the_emulator_or_none(self):
        both = badging("12.1", 12001).replace("'arm64-v8a'", "'arm64-v8a' 'x86_64'")
        self.assertIn("native code", self.faults(both))
        self.assertIn("native code", self.faults(badging("12.1", 12001).replace("native-code", "densities")))

    def test_a_foreign_a_second_or_no_signature(self):
        foreign = CERTIFICATES.replace("af2d", "0000")
        self.assertIn("signed by", self.faults(certificates=foreign))
        self.assertIn("signed by", self.faults(certificates=CERTIFICATES + foreign))
        self.assertIn("signed by", self.faults(certificates=""))


class SignTest(unittest.TestCase):
    """The program that signs is a script here; the workflow's trial signs with the real one."""

    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.home = Path(folder.name)
        tools = self.home / "build-tools" / "36.0.0"
        tools.mkdir(parents=True)
        self.signer = tools / "apksigner"
        self.signed = self.home / "signed.apk"

    def sign(self, script: str, **variables: str) -> None:
        self.signer.write_text(f"#!/bin/sh\n{script}\n")
        self.signer.chmod(0o755)
        environment = {"PATH": os.environ["PATH"], "ANDROID_HOME": str(self.home), **variables}
        with mock.patch.dict(os.environ, environment, clear=True):
            release.sign(Path("unsigned.apk"), self.signed)

    def key(self) -> str:
        # Broken into lines, as `base64` prints it without -w0.
        return base64.encodebytes(b"a key file" * 20).decode()

    def test_the_key_file_is_there_while_signing_and_gone_afterwards(self):
        seen = self.home / "seen"
        script = f'echo "$@" > {seen}; cat "$3" > {seen}.key; ls -ld "$(dirname "$3")" > {seen}.mode'
        self.sign(script, SIGNING_KEYSTORE=self.key(), SIGNING_PASSWORD="secret-word")
        arguments = seen.read_text()
        self.assertEqual(b"a key file" * 20, Path(f"{seen}.key").read_bytes())
        self.assertTrue(Path(f"{seen}.mode").read_text().startswith("drwx------"))
        self.assertFalse(Path(arguments.split()[2]).exists())
        self.assertIn("env:SIGNING_PASSWORD", arguments)
        self.assertNotIn("secret-word", arguments)

    def test_the_key_file_is_gone_after_a_failure_too(self):
        seen = self.home / "seen"
        with self.assertRaisesRegex(release.Refused, "wrong password"):
            self.sign(
                f'echo "$3" > {seen}; echo "wrong password" >&2; exit 1',
                SIGNING_KEYSTORE=self.key(),
                SIGNING_PASSWORD="x",
            )
        self.assertFalse(Path(seen.read_text().strip()).exists())

    def test_without_a_key_or_with_a_broken_one_nothing_is_signed(self):
        for variables, reason in (
            ({}, "is not set"),
            ({"SIGNING_KEYSTORE": "", "SIGNING_PASSWORD": ""}, "is not set"),
            ({"SIGNING_KEYSTORE": self.key()}, "is not set"),
            ({"SIGNING_KEYSTORE": "no base64!", "SIGNING_PASSWORD": "x"}, "is not base64"),
        ):
            with self.subTest(variables), self.assertRaisesRegex(release.Refused, reason):
                self.sign("exit 0", **variables)


class MainTest(unittest.TestCase):
    def test_a_refusal_ends_with_1_and_its_reason(self):
        errors = io.StringIO()
        with contextlib.redirect_stderr(errors):
            self.assertEqual(1, release.main(["tag", "9"]))
        self.assertIn("release: '9' is not a release tag", errors.getvalue())


if __name__ == "__main__":
    unittest.main()
