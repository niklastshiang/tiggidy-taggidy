"""Tests for scripts/licences.py: which libraries and which texts the app shows."""

import contextlib
import importlib.util
import io
import json
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
_spec = importlib.util.spec_from_file_location("licences", ROOT / "scripts" / "licences.py")
assert _spec and _spec.loader
licences = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(licences)


def library(name: str, version: str = "1.0.0", texts: tuple[str, ...] = ("text\n",)) -> dict:
    return {"name": name, "version": version, "licence": "MIT", "url": "https://x", "texts": list(texts)}


class ChooseTest(unittest.TestCase):
    def test_mit_is_taken_where_it_is_offered(self):
        self.assertEqual("MIT", licences.choose("Apache-2.0 OR MIT"))
        self.assertEqual("MIT", licences.choose("Unlicense/MIT"))

    def test_the_only_licence_is_taken(self):
        self.assertEqual("MPL-2.0", licences.choose("MPL-2.0"))

    def test_licences_that_hold_together_are_not_taken_apart(self):
        with self.assertRaises(licences.Unknown):
            licences.choose("MIT AND BSD-3-Clause")

    def test_an_unknown_licence_stops_the_script(self):
        with self.assertRaises(licences.Unknown):
            licences.choose("SSPL-1.0")


class CratesTest(unittest.TestCase):
    def test_the_projects_own_crates_are_left_out_and_repeats_count_once(self):
        tree = "tiggidy-core v2.0.0 (/home/x/core)\nrubato v0.16.2\nrubato v5.1.0\nrubato v5.1.0 (*)\n\n"
        self.assertEqual({("rubato", "0.16.2"), ("rubato", "5.1.0")}, licences.crates(tree))


class LicenceFileTest(unittest.TestCase):
    def test_the_licences_own_file_comes_first(self):
        names = ["LICENSE", "LICENSE-APACHE.md", "LICENSE-MIT.md", "README.md"]
        self.assertEqual("LICENSE-MIT.md", licences.licence_file(names, "MIT"))

    def test_one_file_for_the_crate_is_its_licence(self):
        self.assertEqual("LICENSE.txt", licences.licence_file(["LICENSE.txt", "src.rs"], "MIT"))

    def test_another_licences_file_is_not_taken(self):
        self.assertIsNone(licences.licence_file(["LICENSE-APACHE", "COPYING"], "MIT"))

    def test_a_crate_without_a_text_has_none(self):
        self.assertIsNone(licences.licence_file(["Cargo.toml"], "MIT"))


class RustTest(unittest.TestCase):
    def package(self, folder: str, name: str) -> dict:
        return {
            "name": name,
            "version": "1.0.0",
            "source": "registry",
            "license": "MIT",
            "repository": None,
            "manifest_path": str(Path(folder) / "Cargo.toml"),
        }

    def test_the_text_comes_from_the_crate(self):
        with tempfile.TemporaryDirectory() as folder:
            (Path(folder) / "LICENSE").write_bytes(b"\nMIT  \r\nCopyright X\r\n\r\n")
            found = licences.rust([self.package(folder, "a")], {("a", "1.0.0")})
        self.assertEqual(["MIT\nCopyright X\n"], found[0]["texts"])
        self.assertEqual("https://crates.io/crates/a", found[0]["url"])

    def test_the_notice_of_an_apache_crate_goes_along(self):
        with tempfile.TemporaryDirectory() as folder:
            (Path(folder) / "LICENSE").write_text("Text\n", encoding="utf-8")
            (Path(folder) / "NOTICE").write_text("Made by X\n", encoding="utf-8")
            package = self.package(folder, "a")
            mit = licences.rust([package], {("a", "1.0.0")})
            apache = licences.rust([{**package, "license": "Apache-2.0"}], {("a", "1.0.0")})
        self.assertEqual(["Text\n"], mit[0]["texts"])
        self.assertEqual(["Text\n", "Made by X\n"], apache[0]["texts"])

    def test_a_crate_not_linked_is_left_out(self):
        with tempfile.TemporaryDirectory() as folder:
            self.assertEqual([], licences.rust([self.package(folder, "a")], set()))

    def test_a_crate_without_a_text_stops_the_script(self):
        with tempfile.TemporaryDirectory() as folder, self.assertRaises(licences.Unknown):
            licences.rust([self.package(folder, "a")], {("a", "1.0.0")})

    def test_a_crate_known_to_publish_none_has_no_text(self):
        with tempfile.TemporaryDirectory() as folder:
            name = "rusty-chromaprint"
            found = licences.rust([self.package(folder, name)], {(name, "1.0.0")})
        self.assertEqual([], found[0]["texts"])

    def test_a_linked_crate_the_metadata_does_not_name_stops_the_script(self):
        with self.assertRaises(licences.Unknown):
            licences.rust([], {("a", "1.0.0")})


class AndroidTest(unittest.TestCase):
    def test_a_group_is_one_library_with_its_versions_newest_first(self):
        found = licences.android("androidx.core:core:1.19.0\nandroidx.core:core-viewtree:1.0.0\nandroidx.core:core-ktx:1.19.0\n")
        self.assertEqual([("androidx.core", "1.19.0, 1.0.0", "Apache-2.0")], [(it["name"], it["version"], it["licence"]) for it in found])

    def test_a_bill_of_materials_is_no_library(self):
        self.assertEqual([], licences.android("androidx.compose:compose-bom:2026.11.01\n"))

    def test_onnx_runtime_has_its_notices_too(self):
        found = licences.android("com.microsoft.onnxruntime:onnxruntime-android:1.31.1\n")
        self.assertEqual(2, len(found[0]["texts"]))
        self.assertIn("Copyright (c) Microsoft Corporation", found[0]["texts"][0])
        self.assertTrue(found[0]["texts"][1].startswith("THIRD PARTY SOFTWARE NOTICES"))

    def test_an_unknown_group_stops_the_script(self):
        with self.assertRaises(licences.Unknown):
            licences.android("com.example:thing:1.0\n")


class FilesTest(unittest.TestCase):
    def test_a_text_two_libraries_share_is_there_once(self):
        out = licences.files([library("b"), library("A")], "GPL\n")
        index = json.loads(out["index.json"])
        self.assertEqual(["A", "b"], [it["name"] for it in index["libraries"]])
        self.assertEqual(index["libraries"][0]["texts"], index["libraries"][1]["texts"])
        self.assertEqual(3, len(out))
        self.assertEqual("GPL\n", out[index["app"]])


class PortedTest(unittest.TestCase):
    """Code taken from another project and ported: credited with its name, page, part and licence."""

    def test_mornye_is_credited_for_the_cutoff_estimator_with_lgpl_and_gpl(self):
        found = licences.ported("GNU GENERAL PUBLIC LICENSE\nVersion 3\n")
        self.assertEqual(["Mornye"], [it["name"] for it in found])
        mornye = found[0]
        self.assertEqual("https://github.com/mornyeapp/Mornye", mornye["url"])
        self.assertEqual("LGPL-3.0", mornye["licence"])
        self.assertEqual(
            {
                "en": "the spectral cutoff estimator, ported to Rust",
                "de": "der Schätzer für das Ende des Spektrums, nach Rust übertragen",
            },
            mornye["taken"],
        )
        self.assertTrue(mornye["texts"][0].lstrip().startswith("GNU LESSER GENERAL PUBLIC LICENSE"))
        self.assertIn("GNU GENERAL PUBLIC LICENSE", mornye["texts"][1])
        self.assertTrue(licences._clean(mornye["texts"][0]) == mornye["texts"][0])

    def test_the_credit_reaches_the_index_with_both_texts(self):
        out = licences.files(licences.ported("GPL text\n"), "GPL text\n")
        index = json.loads(out[licences.INDEX])
        mornye = index["libraries"][0]
        self.assertEqual(
            "der Schätzer für das Ende des Spektrums, nach Rust übertragen", mornye["taken"]["de"]
        )
        self.assertEqual("the spectral cutoff estimator, ported to Rust", mornye["taken"]["en"])
        self.assertEqual(2, len(mornye["texts"]))
        self.assertEqual("GPL text\n", out[mornye["texts"][1]])
        # The app's own GPL text is the very file, stored once.
        self.assertEqual(index["app"], mornye["texts"][1])

    def test_a_library_without_a_part_taken_has_no_such_field(self):
        index = json.loads(licences.files([library("a")], "G")[licences.INDEX])
        self.assertNotIn("taken", index["libraries"][0])


class FontsTest(unittest.TestCase):
    def test_every_font_in_the_app_is_named_with_the_open_font_licence(self):
        folder = licences.ROOT / "app" / "src" / "main" / "res" / "font"
        found = licences.fonts()
        self.assertEqual(sorted(path.stem for path in folder.iterdir()), sorted(it["name"].lower() for it in found))
        for font in found:
            self.assertEqual("OFL-1.1", font["licence"])
            self.assertIn("SIL OPEN FONT LICENSE Version 1.1", font["texts"][0])


class DifferencesTest(unittest.TestCase):
    def test_the_same_files_do_not_differ(self):
        self.assertEqual([], licences.differences(licences.files([library("a")], "G"), licences.files([library("a")], "G")))

    def test_an_added_and_a_removed_library_are_named(self):
        wanted = licences.files([library("a", "1.1.0")], "G")
        there = licences.files([library("a", "1.0.0")], "G")
        self.assertEqual(
            ["not in the app's licences: a 1.1.0 (MIT)", "no longer in the app: a 1.0.0 (MIT)"],
            licences.differences(wanted, there),
        )

    def test_a_changed_text_is_found(self):
        wanted = licences.files([library("a")], "G")
        there = dict(wanted)
        name = next(name for name in there if name != "index.json")
        there[name] = "something else"
        self.assertEqual([f"differs: {name}"], licences.differences(wanted, there))

    def test_nothing_there_names_every_library(self):
        self.assertEqual(
            ["not in the app's licences: a 1.0.0 (MIT)"],
            licences.differences(licences.files([library("a")], "G"), {}),
        )


class MainTest(unittest.TestCase):
    def test_an_unknown_argument_is_refused(self):
        with contextlib.redirect_stderr(io.StringIO()):
            self.assertEqual(2, licences.main(["--chekc"]))


if __name__ == "__main__":
    unittest.main()
