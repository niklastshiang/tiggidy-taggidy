"""Tests for scripts/floor_guard.py: every floor violation is detected, clean diffs are not.

Standard library only: `python3 -m unittest discover -s scripts/tests`.
"""

import importlib.util
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
_spec = importlib.util.spec_from_file_location("floor_guard", ROOT / "scripts" / "floor_guard.py")
assert _spec and _spec.loader
floor_guard = importlib.util.module_from_spec(_spec)
sys.modules["floor_guard"] = floor_guard  # needed for @dataclass
_spec.loader.exec_module(floor_guard)


def diff_for(path, added=(), removed=(), *, new=False):
    old = "/dev/null" if new else f"a/{path}"
    lines = [f"diff --git a/{path} b/{path}", f"--- {old}", f"+++ b/{path}", "@@ -1 +1 @@"]
    lines += [f"-{t}" for t in removed] + [f"+{t}" for t in added]
    return "\n".join(lines)


def deletion(path):
    return "\n".join([f"diff --git a/{path} b/{path}", f"--- a/{path}", "+++ /dev/null"])


def rules(diff):
    return {rule for rule, _, _ in floor_guard.check(diff)}


RUST = "core/src/lib.rs"
KOTLIN = "app/src/main/kotlin/ng/tshia/tiggidytaggidy/MainActivity.kt"
PYTHON = "scripts/example.py"


class CleanDiffs(unittest.TestCase):
    def test_clean_rust_kotlin_and_python_pass(self):
        self.assertEqual(floor_guard.check(diff_for(RUST, ["pub fn f() -> u32 {", "    1", "}"])), [])
        self.assertEqual(floor_guard.check(diff_for(KOTLIN, ["fun f(): Int = 1"])), [])
        self.assertEqual(floor_guard.check(diff_for(PYTHON, ["def f() -> int:", "    return 1"])), [])

    def test_real_failures_and_settings_pass(self):
        for path, line in [
            (RUST, '    panic!("the core got a closed file descriptor")'),
            (RUST, '    unreachable!("checked above")'),
            (RUST, "#[cfg(test)]"),
            (RUST, "#![forbid(unsafe_code)]"),
            (KOTLIN, '    error("no audio track in $uri")'),
            (KOTLIN, "    abortOnError = true"),
            (KOTLIN, "    warningsAsErrors = true"),
            (KOTLIN, "} catch (e: IOException) {"),
        ]:
            with self.subTest(line=line):
                self.assertEqual(rules(diff_for(path, [line])), set())

    def test_docs_may_name_patterns(self):
        line = "- No new suppression comments: `#[allow(`, `@Suppress(`, `# noqa`"
        self.assertEqual(rules(diff_for("CONSTRAINTS.md", [line])), set())


class AddedViolations(unittest.TestCase):
    def test_flagged(self):
        cases = [
            # Rust
            (RUST, "#[allow(dead_code)]", "silenced-checker"),
            (RUST, "#![allow(clippy::all)]", "silenced-checker"),
            (RUST, "#[expect(clippy::unwrap_used)]", "silenced-checker"),
            (RUST, "#[rustfmt::skip]", "silenced-checker"),
            (RUST, "#[cfg_attr(test, allow(unused))]", "silenced-checker"),
            (RUST, "#[coverage(off)]", "silenced-checker"),
            (RUST, "    todo!()", "unfinished-work"),
            (RUST, '    unimplemented!("later")', "unfinished-work"),
            ("core/tests/tags.rs", "#[ignore]", "test-made-easier"),
            ("core/tests/tags.rs", '#[ignore = "slow"]', "test-made-easier"),
            # Kotlin and Android
            (KOTLIN, '@Suppress("UNUSED")', "silenced-checker"),
            (KOTLIN, '@file:Suppress("MagicNumber")', "silenced-checker"),
            (KOTLIN, '@SuppressLint("NewApi")', "silenced-checker"),
            (KOTLIN, '@SuppressWarnings("unchecked")', "silenced-checker"),
            ("app/src/main/AndroidManifest.xml", 'tools:ignore="ProtectedPermissions"', "silenced-checker"),
            (KOTLIN, "// noinspection SpellCheckingInspection", "silenced-checker"),
            (KOTLIN, "@ExcludeFromCoverage", "silenced-checker"),
            ("app/build.gradle.kts", "    abortOnError = false", "silenced-checker"),
            ("app/build.gradle.kts", "    ignoreFailures = true", "silenced-checker"),
            (KOTLIN, '    TODO("tagging")', "unfinished-work"),
            (KOTLIN, "    throw NotImplementedError()", "unfinished-work"),
            (KOTLIN, "} catch (e: Exception) {}", "unfinished-work"),
            ("app/src/test/kotlin/ng/tshia/tiggidytaggidy/VersionTest.kt", "    @Ignore", "test-made-easier"),
            ("app/src/test/kotlin/ng/tshia/tiggidytaggidy/VersionTest.kt", "    @Disabled", "test-made-easier"),
            ("app/src/test/kotlin/ng/tshia/tiggidytaggidy/VersionTest.kt", "    assumeTrue(isCi)", "test-made-easier"),
            # Python scripts
            (PYTHON, "x = 1  # noqa: E501", "silenced-checker"),
            (PYTHON, "y = f()  # type: ignore", "silenced-checker"),
            (PYTHON, "if debug:  # pragma: no cover", "silenced-checker"),
            (PYTHON, "    raise NotImplementedError", "unfinished-work"),
            (PYTHON, "except Exception: pass", "unfinished-work"),
            (PYTHON, "@unittest.skip('red')", "test-made-easier"),
            (PYTHON, "        self.skipTest('later')", "test-made-easier"),
            # any language
            (RUST, "// TODO later", "unfinished-work"),
            (KOTLIN, "// FIXME", "unfinished-work"),
        ]
        for path, line, rule in cases:
            with self.subTest(line=line):
                self.assertIn(rule, rules(diff_for(path, [line])))

    def test_secret_is_flagged_but_redacted(self):
        token = "ghp_" + "A" * 36
        findings = floor_guard.check(diff_for(RUST, [f'const T: &str = "{token}";']))
        self.assertEqual([(r, t) for r, _, t in findings], [("secret", "<redacted>")])
        self.assertNotIn(token, str(findings))

    def test_binaries_and_keys_are_flagged(self):
        for path in ["music/song.mp3", "models/mms.onnx", "app/release.apk", "keys/upload.jks",
                     "app/src/main/jniLibs/arm64-v8a/libcore.so", "song.opus", "keystore.p12"]:
            with self.subTest(path=path):
                self.assertIn("binary-in-git", rules(diff_for(path, ["x"], new=True)))


class TestsMadeEasier(unittest.TestCase):
    def test_deleted_test_files_are_flagged(self):
        for path in ["core/tests/version.rs", "core/src/tags/tests.rs",
                     "app/src/test/kotlin/ng/tshia/tiggidytaggidy/VersionTest.kt",
                     "app/src/androidTest/kotlin/ng/tshia/tiggidytaggidy/UiTest.kt",
                     "scripts/tests/test_floor_guard_copy.py"]:
            with self.subTest(path=path):
                self.assertIn("test-deleted", rules(deletion(path)))

    def test_a_reason_in_the_message_lets_exactly_that_deletion_pass(self):
        gone = "app/src/test/kotlin/ng/tshia/tiggidytaggidy/library/SongSinkTest.kt"
        other = "core/tests/version.rs"
        message = (
            "Remove the placeholder sink\n\n"
            f"Test-deleted: {gone} - the class it tested is gone\n"
        )
        reasons = floor_guard.deletion_reasons(message)
        self.assertEqual(reasons, {gone})
        self.assertEqual(floor_guard.check(deletion(gone), reasons), [])
        both = deletion(gone) + "\n" + deletion(other)
        self.assertEqual([p for _, p, _ in floor_guard.check(both, reasons)], [other])

    def test_a_deletion_line_needs_a_reason(self):
        for line in [
            "Test-deleted: core/tests/version.rs",
            "Test-deleted: core/tests/version.rs -",
            "Test-deleted: core/tests/version.rs -   ",
            "  Test-deleted: core/tests/version.rs - indented",
            "test-deleted: core/tests/version.rs - lower case",
        ]:
            with self.subTest(line=line):
                self.assertEqual(floor_guard.deletion_reasons(line), set())
        for dash in ["-", "–", "—"]:
            line = f"Test-deleted: core/tests/version.rs {dash} merged into lib tests"
            self.assertEqual(floor_guard.deletion_reasons(line), {"core/tests/version.rs"})

    def test_deferred_deletions_are_left_to_the_commit_msg_hook(self):
        diff = deletion("core/tests/version.rs")
        self.assertEqual(floor_guard.check(diff, defer_deletions=True), [])
        # Deferring touches no other rule.
        removed = diff_for("core/tests/lib.rs", [], ["    assert!(ok);"])
        self.assertIn("assertion-removed", {r for r, _, _ in floor_guard.check(removed, defer_deletions=True)})

    def test_a_reason_in_the_message_lets_exactly_that_files_removed_tests_pass(self):
        named = "app/src/testDebug/kotlin/ng/tshia/tiggidytaggidy/debug/SetupDebugScreenTest.kt"
        other = "core/tests/lib.rs"
        message = f"Remove the interval control\n\nTests-removed: {named} - the control is gone\n"
        removals = floor_guard.removal_reasons(message)
        self.assertEqual(removals, {named})
        removed = diff_for(named, [], ["    assertEquals(1, shown)"])
        self.assertIn("assertion-removed", rules(removed))
        self.assertEqual(floor_guard.check(removed, removals=removals), [])
        both = removed + "\n" + diff_for(other, [], ["    assert!(ok);"])
        self.assertEqual({p for _, p, _ in floor_guard.check(both, removals=removals)}, {other})
        # A reason for removed tests does not excuse deleting the file.
        self.assertIn("test-deleted", {r for r, _, _ in floor_guard.check(deletion(named), removals=removals)})

    def test_a_removal_line_needs_a_reason(self):
        for line in [
            "Tests-removed: core/tests/lib.rs",
            "Tests-removed: core/tests/lib.rs -   ",
            "  Tests-removed: core/tests/lib.rs - indented",
            "Test-deleted: core/tests/lib.rs - the other line",
        ]:
            with self.subTest(line=line):
                self.assertEqual(floor_guard.removal_reasons(line), set())
        for dash in ["-", "–", "—"]:
            line = f"Tests-removed: core/tests/lib.rs {dash} the function is gone"
            self.assertEqual(floor_guard.removal_reasons(line), {"core/tests/lib.rs"})

    def test_deferred_removals_are_left_to_the_commit_msg_hook(self):
        removed = diff_for("core/tests/lib.rs", [], ["    assert!(ok);"])
        self.assertEqual(floor_guard.check(removed, defer_removals=True), [])
        # Deferring touches no other rule.
        gone = deletion("core/tests/version.rs")
        self.assertIn("test-deleted", {r for r, _, _ in floor_guard.check(gone, defer_removals=True)})

    def test_removed_assertions_are_flagged(self):
        for path, line in [
            ("core/tests/version.rs", "    assert_eq!(version(), 0);"),
            ("core/tests/version.rs", "    assert!(ok);"),
            ("app/src/test/kotlin/ng/tshia/tiggidytaggidy/VersionTest.kt", "    assertEquals(0, v)"),
            ("app/src/test/kotlin/ng/tshia/tiggidytaggidy/VersionTest.kt", "    assertThat(v).isEqualTo(0)"),
            ("scripts/tests/test_x.py", "        self.assertEqual(f(), 1)"),
        ]:
            with self.subTest(line=line):
                self.assertIn("assertion-removed", rules(diff_for(path, [], [line])))

    def test_changed_assertion_is_not_a_removal(self):
        path = "core/tests/version.rs"
        diff = diff_for(path, ["    assert_eq!(f(), 2);"], ["    assert_eq!(f(), 1);"])
        self.assertEqual(rules(diff), set())

    def test_net_loss_of_assertions_is_flagged(self):
        path = "core/tests/version.rs"
        diff = diff_for(path, ["    assert_eq!(f(), 1);"],
                        ["    assert_eq!(f(), 1);", "    assert_eq!(g(), 2);"])
        self.assertIn("assertion-removed", rules(diff))


class Constraints(unittest.TestCase):
    ROW = "| Rust coverage | line coverage >= {0} % | `cargo llvm-cov --fail-under-lines {0}` | task |"

    def test_threshold_loosened_is_flagged(self):
        diff = diff_for("CONSTRAINTS.md", [self.ROW.format(90)], [self.ROW.format(95)])
        self.assertIn("threshold-loosened", rules(diff))

    def test_threshold_tightened_is_silent(self):
        diff = diff_for("CONSTRAINTS.md", [self.ROW.format(98)], [self.ROW.format(95)])
        self.assertEqual(rules(diff), set())

    def test_kover_min_bound_is_a_minimum(self):
        row = "| Kotlin coverage | Kover `minBound({0})` | `./gradlew koverVerify` | task |"
        self.assertIn("threshold-loosened",
                      rules(diff_for("CONSTRAINTS.md", [row.format(80)], [row.format(95)])))

    def test_rule_removed_is_flagged(self):
        diff = diff_for("CONSTRAINTS.md", [], ["| Lint | Zero errors | clippy | fast |"])
        self.assertIn("rule-removed", rules(diff))

    def test_new_exception_is_flagged(self):
        row = "| W1 | coverage | core/src/x.rs | reason | owner | 2027-01-01 |"
        self.assertIn("new-exception", rules(diff_for("CONSTRAINTS.md", [row])))

    def test_an_approval_in_the_message_lets_exactly_that_row_pass(self):
        rows = ["| E1 | unsafe | core/fd/ | reason | owner | 2027-12-01 |",
                "| W2 | coverage | core/src/x.rs | reason | owner | 2027-01-01 |"]
        message = "Add the crate\n\nException-approved: E1 - owner, 2026-12-01, option (a)\n"
        approved = floor_guard.approved_exceptions(message)
        self.assertEqual(approved, {"E1"})
        self.assertEqual(floor_guard.check(diff_for("CONSTRAINTS.md", rows[:1]), approved=approved), [])
        findings = floor_guard.check(diff_for("CONSTRAINTS.md", rows), approved=approved)
        self.assertEqual([(r, t[:4]) for r, _, t in findings], [("new-exception", "| W2")])

    def test_an_approval_line_needs_a_decision(self):
        for line in [
            "Exception-approved: E1",
            "Exception-approved: E1 -",
            "Exception-approved: E1 -   ",
            "  Exception-approved: E1 - indented",
            "exception-approved: E1 - lower case",
            "Exception-approved: X1 - not an exception id",
        ]:
            with self.subTest(line=line):
                self.assertEqual(floor_guard.approved_exceptions(line), set())
        for dash in ["-", "–", "—"]:
            self.assertEqual(floor_guard.approved_exceptions(f"Exception-approved: W3 {dash} ok"),
                             {"W3"})

    def test_deferred_exceptions_are_left_to_the_commit_msg_hook(self):
        row = "| E1 | unsafe | core/fd/ | reason | owner | 2027-12-01 |"
        self.assertEqual(floor_guard.check(diff_for("CONSTRAINTS.md", [row]), defer_exceptions=True), [])
        # Deferring touches no other rule.
        loosened = diff_for("CONSTRAINTS.md", [Constraints.ROW.format(90)], [Constraints.ROW.format(95)])
        self.assertIn("threshold-loosened",
                      {r for r, _, _ in floor_guard.check(loosened, defer_exceptions=True)})


def clean_git_env():
    """The environment for a program that works on a temporary repository.

    A hook that git starts gets GIT_DIR, GIT_INDEX_FILE, GIT_WORK_TREE and more, which point at
    the real repository: a `git init` or `git config` that inherits them writes into the real
    one (lesson, 2026-12-18: core.bare, user.name and user.email of the shared config).
    """
    return {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}


class CommandLine(unittest.TestCase):
    def run_guard(self, cwd):
        return subprocess.run(
            [sys.executable, str(ROOT / "scripts" / "floor_guard.py")],
            cwd=cwd, capture_output=True, text=True, encoding="utf-8", env=clean_git_env(),
        )

    def git(self, cwd, *args):
        subprocess.run(["git", *args], cwd=cwd, check=True, capture_output=True, env=clean_git_env())

    def test_git_on_a_temporary_repository_ignores_the_variables_a_hook_gets(self):
        with tempfile.TemporaryDirectory() as real, tempfile.TemporaryDirectory() as tmp:
            self.git(real, "init", "-q")
            config = Path(real, ".git", "config")
            before = config.read_bytes()
            hook_env = {
                "GIT_DIR": str(Path(real, ".git")),
                "GIT_WORK_TREE": real,
                "GIT_INDEX_FILE": str(Path(real, ".git", "index")),
            }
            saved = {k: os.environ.get(k) for k in hook_env}
            os.environ.update(hook_env)
            try:
                self.git(tmp, "init", "-q")
                self.git(tmp, "config", "user.name", "guard")
                self.assertEqual(self.run_guard(tmp).returncode, 0)
            finally:
                for k, v in saved.items():
                    if v is None:
                        os.environ.pop(k, None)
                    else:
                        os.environ[k] = v
            self.assertEqual(config.read_bytes(), before)
            self.assertIn("guard", Path(tmp, ".git", "config").read_text())

    def test_first_commit_is_checked_against_the_empty_tree(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.git(tmp, "init", "-q")
            Path(tmp, "lib.rs").write_text("pub fn f() -> u32 {\n    1\n}\n")
            self.assertEqual(self.run_guard(tmp).returncode, 0)
            Path(tmp, "stub.rs").write_text("pub fn g() {\n    todo!()\n}\n")
            self.git(tmp, "add", "stub.rs")
            proc = self.run_guard(tmp)
            self.assertEqual(proc.returncode, 1)
            self.assertIn("unfinished-work", proc.stderr)

    def guard(self, cwd, *args):
        return subprocess.run(
            [sys.executable, str(ROOT / "scripts" / "floor_guard.py"), *args],
            cwd=cwd, capture_output=True, text=True, encoding="utf-8", env=clean_git_env(),
        )

    def repo_with_a_test(self, tmp):
        self.git(tmp, "init", "-q")
        self.git(tmp, "config", "user.email", "guard@example.invalid")
        self.git(tmp, "config", "user.name", "guard")
        Path(tmp, "tests").mkdir()
        Path(tmp, "tests", "old.rs").write_text("#[test]\nfn t() {\n    assert!(true);\n}\n")
        self.git(tmp, "add", ".")
        self.git(tmp, "commit", "-q", "-m", "a test")

    def test_the_commit_msg_hook_reads_the_reason_from_the_message_file(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.repo_with_a_test(tmp)
            Path(tmp, "tests", "old.rs").unlink()
            self.assertEqual(self.guard(tmp).returncode, 1)
            self.assertEqual(self.guard(tmp, "--defer-deletions").returncode, 0)
            message = Path(tmp, "MSG")
            message.write_text("Remove it\n")
            self.assertEqual(self.guard(tmp, "--message", str(message)).returncode, 1)
            message.write_text("Remove it\n\nTest-deleted: tests/old.rs - covered elsewhere\n")
            # The message file itself is untracked and harmless.
            self.assertEqual(self.guard(tmp, "--message", str(message)).returncode, 0)
            self.assertEqual(self.guard(tmp, "--message", str(Path(tmp, "none"))).returncode, 2)

    def test_the_commit_msg_hook_reads_the_reason_for_removed_tests(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.repo_with_a_test(tmp)
            Path(tmp, "tests", "old.rs").write_text("#[test]\nfn t() {\n}\n")
            self.assertEqual(self.guard(tmp).returncode, 1)
            self.assertEqual(self.guard(tmp, "--defer-removals").returncode, 0)
            message = Path(tmp, "MSG")
            message.write_text("Drop it\n")
            self.assertEqual(self.guard(tmp, "--message", str(message)).returncode, 1)
            message.write_text("Drop it\n\nTests-removed: tests/old.rs - covered elsewhere\n")
            self.assertEqual(self.guard(tmp, "--message", str(message)).returncode, 0)

    def test_ci_reads_the_reasons_from_the_commits_since_the_base(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.repo_with_a_test(tmp)
            base = subprocess.run(["git", "rev-parse", "HEAD"], cwd=tmp, capture_output=True,
                                  text=True, check=True, env=clean_git_env()).stdout.strip()
            self.git(tmp, "rm", "-q", "tests/old.rs")
            self.git(tmp, "commit", "-q", "-m", "drop it")
            self.assertEqual(self.guard(tmp, "--base", base).returncode, 1)
            self.git(tmp, "commit", "-q", "--amend", "-m",
                     "drop it\n\nTest-deleted: tests/old.rs - covered elsewhere")
            self.assertEqual(self.guard(tmp, "--base", base).returncode, 0)

    def test_a_new_exception_passes_with_its_approval_from_the_hook_or_ci(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.repo_with_a_test(tmp)
            base = subprocess.run(["git", "rev-parse", "HEAD"], cwd=tmp, capture_output=True,
                                  text=True, check=True, env=clean_git_env()).stdout.strip()
            Path(tmp, "CONSTRAINTS.md").write_text(
                "| ID | Rule |\n|----|------|\n| E1 | unsafe | core/fd/ | why | owner | 2027-12-01 |\n"
            )
            self.git(tmp, "add", "CONSTRAINTS.md")
            self.assertEqual(self.guard(tmp).returncode, 1)
            self.assertEqual(self.guard(tmp, "--defer-exceptions").returncode, 0)
            message = Path(tmp, "MSG")
            message.write_text("Add E1\n")
            self.assertEqual(self.guard(tmp, "--message", str(message)).returncode, 1)
            message.write_text("Add E1\n\nException-approved: E1 - owner, 2026-12-01\n")
            self.assertEqual(self.guard(tmp, "--message", str(message)).returncode, 0)
            message.unlink()
            self.git(tmp, "commit", "-q", "-m", "Add E1")
            self.assertEqual(self.guard(tmp, "--base", base).returncode, 1)
            self.git(tmp, "commit", "-q", "--amend", "-m",
                     "Add E1\n\nException-approved: E1 - owner, 2026-12-01")
            self.assertEqual(self.guard(tmp, "--base", base).returncode, 0)

    def test_exit_code_two_outside_git(self):
        with tempfile.TemporaryDirectory() as tmp:
            # scripts/check.sh puts the temp folder under the checkout's target/, which is inside
            # a repository: git must not look above the folder.
            env = {**clean_git_env(), "GIT_CEILING_DIRECTORIES": str(Path(tmp).parent)}
            proc = subprocess.run(
                [sys.executable, str(ROOT / "scripts" / "floor_guard.py")],
                cwd=tmp, capture_output=True, text=True, encoding="utf-8", env=env,
            )
        self.assertEqual(proc.returncode, 2)


if __name__ == "__main__":
    unittest.main()
