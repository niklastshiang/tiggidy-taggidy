"""Tests for scripts/release_keeps.py: what R8 must have left in the release APK."""

import importlib.util
import io
import unittest
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
_spec = importlib.util.spec_from_file_location(
    "release_keeps", ROOT / "scripts" / "release_keeps.py"
)
assert _spec and _spec.loader
release_keeps = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(release_keeps)

BINDINGS = """
internal object UniffiLib {
    init { Native.register(UniffiLib::class.java, findLibraryName(componentName = "x")) }
    external fun uniffi_tiggidy_core_fn_func_version(uniffi_out_err: UniffiRustCallStatus,
    ): RustBuffer.ByValue
    external fun ffi_tiggidy_core_rustbuffer_free(`buf`: RustBuffer.ByValue,
    ): Unit
}
"""


def strings(*names: str) -> bytes:
    """Names as a dex file's string table holds them: length, name, zero byte."""
    return b"".join(bytes([len(name)]) + name.encode() + b"\x00" for name in names)


def apk(*dex: bytes) -> bytes:
    """An APK with these dex files, as bytes."""
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w") as archive:
        for number, content in enumerate(dex, start=1):
            archive.writestr("classes.dex" if number == 1 else f"classes{number}.dex", content)
        archive.writestr(
            "lib/arm64-v8a/libtiggidy_core.so", strings("ffi_tiggidy_core_rustbuffer_free")
        )
    return out.getvalue()


JNA = strings(*release_keeps.JNA_CLASSES)


class NamesTest(unittest.TestCase):
    def test_every_external_function_of_the_bindings_is_named(self) -> None:
        self.assertEqual(
            ["uniffi_tiggidy_core_fn_func_version", "ffi_tiggidy_core_rustbuffer_free"],
            release_keeps.external_functions(BINDINGS),
        )


class MissingTest(unittest.TestCase):
    names = ["uniffi_tiggidy_core_fn_func_version", "ffi_tiggidy_core_rustbuffer_free"]

    def test_nothing_is_missing_when_the_dex_files_hold_every_name(self) -> None:
        first = strings("uniffi_tiggidy_core_fn_func_version") + JNA
        second = strings("ffi_tiggidy_core_rustbuffer_free")
        self.assertEqual([], release_keeps.missing(apk(first, second), self.names))

    def test_a_function_r8_removed_or_renamed_is_named(self) -> None:
        dex = strings("uniffi_tiggidy_core_fn_func_version") + JNA
        self.assertEqual(
            ["ffi_tiggidy_core_rustbuffer_free"], release_keeps.missing(apk(dex), self.names)
        )

    def test_a_name_in_the_native_library_alone_does_not_count(self) -> None:
        # The fixture's .so holds the name; only the dex files are read.
        self.assertIn(
            "ffi_tiggidy_core_rustbuffer_free",
            release_keeps.missing(apk(JNA), self.names),
        )

    def test_a_jna_class_that_is_gone_is_named(self) -> None:
        gone = release_keeps.JNA_CLASSES[0]
        rest = strings(*release_keeps.JNA_CLASSES[1:])
        self.assertEqual([gone], release_keeps.missing(apk(rest), []))

    def test_a_name_must_stand_alone_not_inside_a_longer_one(self) -> None:
        longer = ["uniffi_tiggidy_core_fn_func_version_two", "an_uniffi_tiggidy_core_fn_func_version"]
        dex = strings(*longer) + JNA
        self.assertEqual(
            ["uniffi_tiggidy_core_fn_func_version"],
            release_keeps.missing(apk(dex), ["uniffi_tiggidy_core_fn_func_version"]),
        )

    def test_bindings_without_any_function_are_an_error(self) -> None:
        with self.assertRaises(SystemExit) as raised:
            release_keeps.check(apk(JNA), "class Nothing")
        self.assertEqual(2, raised.exception.code)


class MainTest(unittest.TestCase):
    def test_a_file_that_is_not_there_is_exit_2_not_a_missing_function(self) -> None:
        self.assertEqual(2, release_keeps.main(["/nowhere/app.apk", "/nowhere/bindings.kt"]))

    def test_anything_but_two_arguments_is_exit_2(self) -> None:
        self.assertEqual(2, release_keeps.main(["only-one"]))


if __name__ == "__main__":
    unittest.main()
