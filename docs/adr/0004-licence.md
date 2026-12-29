# ADR 0004: Licence

- Status: accepted
- Date: 2026-11-28
- Decided by: owner

## Context

The project's code needs a licence that fits its core dependencies and the channels from ADR 0001
(GitHub Releases now, F-Droid later; F-Droid requires a free licence). In Stickler the licence was
changed from MIT to GPL on day 5, and six places had to follow; deciding on Day 1 avoids that.

Licences of what the app builds on, read on 2026-11-28:

| Dependency | Licence | With GPL-3.0 |
|---|---|---|
| UniFFI, Symphonia | MPL-2.0 | Compatible through MPL section 3.3 (FSF), unless a file carries the "Incompatible With Secondary Licenses" notice (Exhibit B) |
| `ort`, lofty, Jetpack Compose, Kotlin standard library | MIT, Apache-2.0 or both | Compatible; Apache-2.0 is compatible with GPLv3, not with GPLv2 |
| ONNX Runtime | MIT | Compatible |
| JNA | Apache-2.0 OR LGPL-2.1-or-later | Compatible |
| `rusty-chromaprint` (since release 3) | MIT, as declared in its `Cargo.toml` | Compatible |
| `taktus` (since release 4) | Apache-2.0, with a NOTICE | Compatible with GPLv3 |
| Mornye's spectral cutoff estimator (`estimate_spectral_cutoff` and its helpers, ported to Rust in `core/src/quality/cutoff.rs`; since release 6; source read on 2026-12-11) | LGPL-3.0 | The file stays under LGPL-3.0 as a part of this GPL-3.0-or-later app (its header; SPEC-quality-check, decision 1); listed with its licence texts on the app's licences screen |
| Model weights: MMS (CC BY-NC 4.0), HTD_16k (declared MIT without a licence text, the models it learned from unclear; until release 9 Demucs, unclear), Essentia models (CC BY-NC-SA 4.0) | Not code | Separate works with their own licences; accepted by the owner on 2026-11-28 (`docs/intent/tiggidy-taggidy.md`), HTD_16k on 2026-12-28 (`SPEC-lyrics-speed.md`) |

## Options

1. **GPL-3.0-or-later** (recommended): changed versions that are passed on stay free and come
   with their source. Every dependency above is compatible. Matches Stickler (its ADR 0007).
2. **MIT OR Apache-2.0**, the Rust ecosystem's usual pair: others may take the code into closed
   products. Statically linking Chromaprint (LGPL) brings its own obligations.
3. **AGPL-3.0**: no gain, as the app has no server part.

## Decision

"Code ist GPL 3 oder später", clarified as "Ich meine die App": the app as a whole, meaning
everything this project creates (code, its own graphics and icons, scripts and documentation),
is under the GNU General Public License, version 3 or later (`GPL-3.0-or-later`). Third-party
parts keep their own licences, the model weights included.

## Consequences

- `LICENSE` holds the GPL-3.0 text from gnu.org. The licence appears as `GPL-3.0-or-later` in the
  places that carry one: `Cargo.toml` (`license` field), the README, and the app's About screen.
- The model weights are not covered by the GPL and keep their own licences. The README and the
  app name each model and its licence. Weights are never committed to the repository. Whether
  they are bundled in the APK or downloaded on first use is decided in the spec.
- On F-Droid the non-commercial weights earn the "Non-Free Assets" anti-feature; the app can
  still be listed.
- Dependencies are checked for licence compatibility in the checks (for Rust, `cargo-deny` or an
  equivalent, set up in the scaffold), including the MPL Exhibit B notice.
- Code under AGPL or GPL-incompatible licences cannot be copied in. Metadator (AGPL-3.0) stays a
  source of ideas only, as the evaluation already says.
- Most of the code is written with an AI assistant. How far such code is protected by copyright
  is unsettled, so the GPL's protection may be weaker than for code written by hand (the owner's
  information, not legal advice).

## Sources

All read on 2026-11-28.

- FSF, licence list (MPL-2.0, Apache-2.0): <https://www.gnu.org/licenses/license-list.html>
- Symphonia licence: <https://raw.githubusercontent.com/pdeljanov/Symphonia/master/LICENSE>
- UniFFI licence: <https://raw.githubusercontent.com/mozilla/uniffi-rs/main/LICENSE>
- JNA licence: <https://raw.githubusercontent.com/java-native-access/jna/master/LICENSE>
- Chromaprint licence: <https://raw.githubusercontent.com/acoustid/chromaprint/master/LICENSE.md>
- crates.io metadata for `ort`, `lofty`, `uniffi`, `symphonia`: <https://crates.io/api/v1/crates/ort>
  (same pattern)
- ONNX Runtime for Android (MIT):
  <https://central.sonatype.com/artifact/com.microsoft.onnxruntime/onnxruntime-android>
- F-Droid, Anti-Features: <https://f-droid.org/en/docs/Anti-Features/>
- Stickler ADR 0007 (GPL-3.0-or-later instead of MIT), `~/Projekte/Coding/stickler/docs/adr/0007-gpl.md`
- `docs/evaluation.md` and `docs/intent/tiggidy-taggidy.md` in this repository.
