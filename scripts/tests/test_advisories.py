"""Tests for scripts/advisories.py: a known vulnerability of a library in the app is not missed."""

import contextlib
import importlib.util
import io
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
_spec = importlib.util.spec_from_file_location("advisories", ROOT / "scripts" / "advisories.py")
assert _spec and _spec.loader
advisories = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(advisories)

LISTED = "androidx.work:work-runtime:2.12.0\nnet.java.dev.jna:jna:5.19.1\n"


class Service:
    """Stands in for OSV: gives the answers of its list, one after the other."""

    def __init__(self, *answers):
        self.answers = list(answers)
        self.asked = []

    def __call__(self, queries):
        self.asked.append(queries)
        answer = self.answers.pop(0)
        if isinstance(answer, Exception):
            raise answer
        return answer


class KnownTest(unittest.TestCase):
    def test_every_library_is_asked_for_with_its_version(self):
        service = Service({"results": [{}, {}]})
        self.assertEqual([], advisories.known(LISTED, service))
        self.assertEqual(
            [
                [
                    {
                        "package": {"ecosystem": "Maven", "name": "androidx.work:work-runtime"},
                        "version": "2.12.0",
                    },
                    {
                        "package": {"ecosystem": "Maven", "name": "net.java.dev.jna:jna"},
                        "version": "5.19.1",
                    },
                ]
            ],
            service.asked,
        )

    def test_a_finding_names_the_library_it_is_about(self):
        service = Service({"results": [{}, {"vulns": [{"id": "GHSA-b"}, {"id": "GHSA-a"}]}]})
        self.assertEqual(
            [("net.java.dev.jna:jna:5.19.1", "GHSA-a"), ("net.java.dev.jna:jna:5.19.1", "GHSA-b")],
            advisories.known(LISTED, service),
        )

    def test_the_pages_after_the_first_are_read(self):
        service = Service(
            {"results": [{"vulns": [{"id": "GHSA-a"}], "next_page_token": "more"}, {}]},
            {"results": [{"vulns": [{"id": "GHSA-b"}]}]},
        )
        self.assertEqual(["GHSA-a", "GHSA-b"], [found for _, found in advisories.known(LISTED, service)])
        self.assertEqual("more", service.asked[1][0]["page_token"])
        self.assertEqual("androidx.work:work-runtime", service.asked[1][0]["package"]["name"])

    def test_an_answer_that_leaves_a_library_out_is_no_answer(self):
        for answer in ({}, {"results": [{}]}, {"results": None}, []):
            with self.assertRaises(advisories.NoAnswer):
                advisories.known(LISTED, Service(answer))

    def test_a_list_without_libraries_is_no_answer(self):
        with self.assertRaises(advisories.NoAnswer):
            advisories.known("\n", Service())


class MainTest(unittest.TestCase):
    def run_main(self, service, listed=LISTED):
        said = io.StringIO()
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "android.txt"
            if listed is not None:
                path.write_text(listed, encoding="utf-8")
            with contextlib.redirect_stderr(said):
                code = advisories.main(path, service)
        return code, said.getvalue()

    def test_nothing_known_passes(self):
        self.assertEqual((0, ""), self.run_main(Service({"results": [{}, {}]})))

    def test_a_finding_fails_and_says_where_to_read_it(self):
        code, said = self.run_main(Service({"results": [{"vulns": [{"id": "GHSA-a"}]}, {}]}))
        self.assertEqual(1, code)
        self.assertIn("androidx.work:work-runtime:2.12.0: https://osv.dev/vulnerability/GHSA-a", said)

    def test_no_answer_and_no_list_are_not_a_pass(self):
        self.assertEqual(2, self.run_main(Service(OSError("no network")))[0])
        self.assertEqual(2, self.run_main(Service(), listed=None)[0])


if __name__ == "__main__":
    unittest.main()
