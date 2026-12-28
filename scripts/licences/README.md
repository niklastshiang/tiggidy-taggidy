# Licence texts a package does not carry

`scripts/licences.py` takes a Rust crate's licence text from the crate itself. These are the ones it
cannot find there, read on 2026-12-07:

| File | For | Source |
|------|-----|--------|
| `lofty.txt` | `lofty`, `ogg_pager` | `LICENSE-MIT` of <https://github.com/Serial-ATA/lofty-rs>, tag `0.26.0` (read on 2026-12-08, unchanged) |
| `uniffi.txt` | `uniffi`, `uniffi_core`, `uniffi_pipeline` | `LICENSE` of <https://github.com/mozilla/uniffi-rs>, tag `v0.33.0` |
| `dasp.txt` | `dasp_frame`, `dasp_sample` | `LICENSE-MIT` of <https://github.com/RustAudio/dasp>, commits `221b810` and `97c3bb9` the two 0.11.0 packages were made from (read on 2026-12-28, the same in both) |
| `rust-std.txt` | the Rust standard library | `LICENSE-MIT` of <https://github.com/rust-lang/rust>, tag `1.100.1` |
| `apache-2.0.txt` | the Android libraries under Apache-2.0 | `AL2.0` of <https://github.com/java-native-access/jna>, tag `5.19.1`: the licence's own text |
| `onnxruntime.txt` | ONNX Runtime | `onnxruntime/LICENSE` in the Python package `onnxruntime` 1.31.1 (PyPI, manylinux aarch64); the Android package has none and the repository is gone from GitHub |
| `onnxruntime-notices.txt` | what ONNX Runtime contains | `ThirdPartyNotices.txt` in `com.microsoft.onnxruntime:onnxruntime:1.31.1` (Maven Central) |
| `lgpl-3.0.txt` | Mornye (`PORTED` in `licences.py`: code ported into `core/src/quality/cutoff.rs`) | <https://www.gnu.org/licenses/lgpl-3.0.txt>, the FSF's text, read on 2026-12-11; the GPL-3.0 it refers to is the repository's `LICENSE` |
| `nunito.txt` | Nunito, the app's font (`FONTS` in `licences.py`) | `ofl/nunito/OFL.txt` of <https://github.com/google/fonts>, read on 2026-12-28, with the font file `Nunito[wght].ttf` beside it (version 3.602, from googlefonts/nunito commit `8c6a9bb`) |

When one of these libraries is updated, its text is read again at the new version.
