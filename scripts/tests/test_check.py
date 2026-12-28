"""Tests for scripts/check.sh and scripts/ci_scope.sh: CI loses no check by splitting the work.

The tools the scripts call are stand-ins that write down how they were called.
"""

import os
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = ROOT / ".github" / "workflows" / "check.yml"
RECORD = '#!/bin/bash\necho "$(basename "$0") $*" >> "$CALLS"\n'
# Gradle does the same work for its tasks in one call or in several, so each is a line of its own.
RECORD_TASKS = '#!/bin/bash\nfor task in "${@:2}"; do echo "gradlew $1 $task" >> "$CALLS"; done\n'
SHA = "a" * 40


def environment(**extra: str) -> dict[str, str]:
    """This process's environment without git's variables (a hook sets them) and CI's."""
    kept = {k: v for k, v in os.environ.items() if not k.startswith(("GIT_", "GITHUB_"))}
    return kept | extra


def executable(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")
    path.chmod(0o755)


class Parts(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.repo = Path(folder.name) / "repo"
        self.tools = Path(folder.name) / "tools"
        self.calls = Path(folder.name) / "calls"
        (self.repo / "scripts").mkdir(parents=True)
        self.tools.mkdir()
        shutil.copy(ROOT / "scripts" / "check.sh", self.repo / "scripts" / "check.sh")
        (self.repo / "scripts" / "env.sh").write_text("", encoding="utf-8")
        (self.repo / "scripts" / "onnxruntime.sh").write_text(
            "provide_onnxruntime() { :; }\n", encoding="utf-8"
        )
        executable(self.repo / "gradlew", RECORD_TASKS)
        for tool in ("cargo", "python3"):
            executable(self.tools / tool, RECORD)
        subprocess.run(["git", "init", "-q", self.repo], check=True, env=environment())

    def run_check(self, *arguments: str) -> tuple[int, list[str]]:
        self.calls.write_text("", encoding="utf-8")
        path = f"{self.tools}{os.pathsep}{os.environ['PATH']}"
        done = subprocess.run(
            ["bash", "scripts/check.sh", *arguments],
            cwd=self.repo,
            env=environment(PATH=path, CALLS=str(self.calls), CI="true", BASE=SHA),
            capture_output=True,
        )
        return done.returncode, self.calls.read_text(encoding="utf-8").splitlines()

    def test_a_failure_of_gradle_shows_every_finding_of_lint(self):
        report = (
            self.repo / "app/build/intermediates/lint_intermediate_text_report/debug"
            "/lintReportDebug/lint-results-debug.txt"
        )
        report.parent.mkdir(parents=True)
        report.write_text("first finding\nsecond finding\n", encoding="utf-8")
        executable(self.repo / "gradlew", '#!/bin/bash\n[[ "$*" != *lintDebug* ]] || exit 3\n')
        done = subprocess.run(
            ["bash", "scripts/check.sh", "task", "build"],
            cwd=self.repo,
            env=environment(PATH=f"{self.tools}{os.pathsep}{os.environ['PATH']}", CI="true"),
            capture_output=True,
            text=True,
        )
        self.assertEqual(done.returncode, 3)
        self.assertIn("second finding", done.stderr)

    def test_the_parts_together_run_every_check_of_the_tier_once(self):
        for tier in ("fast", "task", "full"):
            with self.subTest(tier=tier):
                code, whole = self.run_check(tier)
                self.assertEqual(code, 0)
                self.assertTrue(whole)
                parts = []
                for part in ("core", "tests", "build"):
                    code, calls = self.run_check(tier, part)
                    self.assertEqual(code, 0)
                    parts += calls
                self.assertEqual(sorted(parts), sorted(whole))

    def test_an_unknown_part_is_refused(self):
        self.assertEqual(self.run_check("full", "cor"), (2, []))

    def test_ci_runs_every_part(self):
        matrix = re.search(r"^ +part: \[(.+)\]$", WORKFLOW.read_text(encoding="utf-8"), re.M)
        self.assertIsNotNone(matrix)
        self.assertEqual(matrix[1].split(", "), ["core", "tests", "build"])


class Scope(unittest.TestCase):
    """Who checks a commit; `gh` answers with the pull request's number, then with its state."""

    def scope(self, number: str = "", states: tuple[str, ...] = (), **extra: str) -> str:
        with tempfile.TemporaryDirectory() as folder:
            tools = Path(folder)
            (tools / "states").write_text("".join(f"{s}\n" for s in states), encoding="utf-8")
            executable(
                tools / "gh",
                "#!/bin/bash\n"
                f'if [[ "$*" != *"/pulls/"* ]]; then {number or ":"}; exit; fi\n'
                f'head -n 1 "{tools}/states"\n'
                f'if (($(wc -l < "{tools}/states") > 1)); then sed -i 1d "{tools}/states"; fi\n',
            )
            event = {
                "GITHUB_EVENT_NAME": "push",
                "GITHUB_REF_TYPE": "branch",
                "GITHUB_REF_NAME": "topic",
                "GITHUB_REPOSITORY": "o/r",
                "GITHUB_REPOSITORY_OWNER": "o",
                "GITHUB_SHA": SHA,
                "SCOPE_WAIT": "0",
                "PATH": f"{tools}{os.pathsep}{os.environ['PATH']}",
            }
            return subprocess.run(
                ["bash", str(ROOT / "scripts" / "ci_scope.sh")],
                env=environment(**(event | extra)),
                check=True,
                capture_output=True,
                encoding="utf-8",
            ).stdout.strip()

    def test_a_push_leaves_the_checks_to_its_mergeable_pull_request(self):
        self.assertEqual(self.scope("echo 7", (f"open {SHA} true",)), "check=false")

    def test_an_answer_that_is_not_ready_is_asked_again(self):
        states = (f"open {'b' * 40} true", f"open {SHA} null", f"open {SHA} true")
        self.assertEqual(self.scope("echo 7", states), "check=false")

    def test_every_doubt_means_checking(self):
        for name, number, states in [
            ("no pull request", "", ()),
            ("a conflict, so no run of its own", "echo 7", (f"open {SHA} false",)),
            ("never ready", "echo 7", (f"open {SHA} null",)),
            ("another commit", "echo 7", (f"open {'b' * 40} true",)),
            ("closed meanwhile", "echo 7", (f"closed {SHA} true",)),
            ("GitHub does not answer", "exit 1", ()),
        ]:
            with self.subTest(name):
                self.assertEqual(self.scope(number, states), "check=true")

    def test_main_tags_and_pull_requests_are_always_checked(self):
        mergeable = (f"open {SHA} true",)
        for extra in (
            {"GITHUB_REF_NAME": "main"},
            {"GITHUB_REF_TYPE": "tag"},
            {"GITHUB_EVENT_NAME": "pull_request"},
        ):
            with self.subTest(extra):
                self.assertEqual(self.scope("echo 7", mergeable, **extra), "check=true")


if __name__ == "__main__":
    unittest.main()
