"""Tests for scripts/release_setup.py: the rules come before the key, and nothing secret is printed."""

import base64
import contextlib
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))

import release_setup


class PropertiesTest(unittest.TestCase):
    def test_lines_as_gradle_reads_them(self):
        text = "# a=comment\n\n one = first \ntwo=a=b\nthree=back\\\\slash\\:colon\nbare\n"
        expected = {"one": "first", "two": "a=b", "three": "back\\slash:colon"}
        self.assertEqual(expected, release_setup.properties(text))


class SetupTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)
        self.store = self.folder / "signing.p12"
        self.store.write_bytes(b"the key")
        self.values = {
            release_setup.STORE: str(self.store),
            release_setup.PASSWORD: "pass-word",
            release_setup.KEY_PASSWORD: "pass-word",
            release_setup.ACOUSTID: "acoustid-key",
        }
        self.policies: list[dict] = []
        self.calls: list[tuple[tuple[str, ...], str | None]] = []

    def gh(self, *arguments: str, given: str | None = None) -> str:
        self.calls.append((arguments, given))
        if arguments[:2] == ("api", "user"):
            return "62063364\n"
        if arguments[-1].endswith("/deployment-branch-policies"):
            return json.dumps({"total_count": len(self.policies), "branch_policies": self.policies})
        return ""

    def run_setup(self, certificate: str = release_setup.OWNER_CERTIFICATE) -> str:
        file = self.folder / "gradle.properties"
        file.write_text("".join(f"{name}={value}\n" for name, value in self.values.items()))
        printed = io.StringIO()
        with (
            mock.patch.object(release_setup, "PROPERTIES", file),
            mock.patch.object(release_setup, "gh", self.gh),
            mock.patch.object(release_setup, "certificate", lambda *_: certificate),
            contextlib.redirect_stdout(printed),
        ):
            release_setup.main()
        return printed.getvalue()

    def secrets(self) -> dict[str, tuple[tuple[str, ...], str | None]]:
        return {
            arguments[2]: (arguments[3:], given)
            for arguments, given in self.calls
            if arguments[:2] == ("secret", "set")
        }

    def test_the_rules_are_there_before_the_key(self):
        self.run_setup()
        kinds = [arguments[:4] for arguments, _ in self.calls]
        environment = "repos/niklastshiang/tiggidy-taggidy/environments/release"
        rules = kinds.index(("api", "-X", "PUT", environment))
        policy = kinds.index(("api", "-X", "POST", f"{environment}/deployment-branch-policies"))
        first_secret = next(i for i, kind in enumerate(kinds) if kind[0] == "secret")
        self.assertLess(rules, policy)
        self.assertLess(policy, first_secret)
        given = json.loads(self.calls[rules][1] or "")
        self.assertEqual([{"type": "User", "id": 62063364}], given["reviewers"])
        self.assertTrue(given["deployment_branch_policy"]["custom_branch_policies"])
        self.assertEqual(("-f", "name=v*", "-f", "type=tag"), self.calls[policy][0][4:])

    def test_a_second_run_does_not_add_the_tag_rule_again(self):
        self.policies = [{"id": 1, "name": "v*", "type": "tag"}]
        self.run_setup()
        self.assertFalse([1 for arguments, _ in self.calls if "POST" in arguments])

    def test_the_signing_key_goes_into_the_environment_only(self):
        self.run_setup()
        secrets = self.secrets()
        self.assertEqual({"SIGNING_KEYSTORE", "SIGNING_PASSWORD", "ACOUSTID_CLIENT"}, set(secrets))
        for name in ("SIGNING_KEYSTORE", "SIGNING_PASSWORD"):
            self.assertEqual(("--env", "release"), secrets[name][0][-2:])
        self.assertEqual(b"the key", base64.b64decode(secrets["SIGNING_KEYSTORE"][1] or ""))
        self.assertEqual("pass-word", secrets["SIGNING_PASSWORD"][1])
        self.assertEqual("acoustid-key", secrets["ACOUSTID_CLIENT"][1])

    def test_no_value_is_printed_or_stands_in_a_command(self):
        printed = self.run_setup()
        commands = " ".join(" ".join(arguments) for arguments, _ in self.calls)
        for value in ("pass-word", "acoustid-key", base64.b64encode(b"the key").decode()):
            self.assertNotIn(value, printed)
            self.assertNotIn(value, commands)

    def refused(self, reason: str, **setup: str) -> None:
        with self.assertRaisesRegex(SystemExit, reason) as stopped:
            self.run_setup(**setup)
        self.assertNotIn("pass-word", str(stopped.exception))
        self.assertEqual([], self.calls)

    def test_nothing_reaches_github_when_something_is_wrong(self):
        self.refused("is not the key", certificate="00")
        self.values[release_setup.KEY_PASSWORD] = "another"
        self.refused("a password of its own")
        del self.values[release_setup.ACOUSTID]
        self.refused("tiggidy.acoustid.client")

    def test_a_key_file_that_is_not_there(self):
        self.store.unlink()
        self.refused("there is no key file")


if __name__ == "__main__":
    unittest.main()
