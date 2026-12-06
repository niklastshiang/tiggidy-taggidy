# Spike chromaprint: `rusty-chromaprint` against `fpcalc` (identify-1)

Run on 2026-12-06 on the PC (toolbox `tiggidy`), over files from the owner's music in
`~/Musik/Sync` (read only; the per-file details with paths stay in `work/`, outside git).

**Result: passed.** For 20 of 20 files the app can decode, AcoustID gave the same answer for the
fingerprint `rusty-chromaprint` computed from the app's own decoding as for `fpcalc`'s: the same
top recording 18 times, and nothing found for either fingerprint twice. The criterion of
`tasks/plan.md` was at least 19 of 20.

## How

- **Ours:** `fp/` decodes the song with the core's `audio::decode_source` (Symphonia, as the app
  does), takes the first 120 s at the song's own rate and channels, converts to 16-bit, and runs
  `rusty-chromaprint` 0.3.0 with `Configuration::preset_test2()` (Chromaprint's default
  algorithm, as `fpcalc`); the raw fingerprint is compressed with the crate's
  `FingerprintCompressor` and base64-encoded (URL-safe, no padding) as `fpcalc` prints it.
- **Theirs:** `fpcalc` 1.5.1 (Fedora 42's `chromaprint-tools`, FFmpeg 61), default length 120 s.
- **Compared:** the raw fingerprints item by item (bit error rate), and the top recording of an
  AcoustID lookup (`meta=recordings`, the application key, at most 2 requests per second) for
  each. `run.py` does both; it never prints the key or a raw answer.
- **Files:** a seeded random pick: 13 MP3, 7 FLAC, the one M4A, 3 Opus.

## Numbers

| | |
|---|---|
| Files the app decodes | 20 (13 MP3, 7 FLAC) |
| Same number of fingerprint items | 20 of 20 (948 for 120 s; 846 for a 107 s song) |
| Bit error rate, ours against `fpcalc` | 0.3 % to 2.0 %, median about 1.3 % |
| Found by AcoustID with `fpcalc`'s fingerprint | 18 |
| Found with ours | the same 18 |
| Same top recording | 18 of 18; the other 2 found by neither |
| AcoustID score, `fpcalc` | 0.965 to 1.0 |
| AcoustID score, ours | 0.964 to 0.993; lower than `fpcalc`'s by 0.000 to 0.016 |
| Lowest score of ours | 0.964, well above the 0.9 of SPEC-identify decision 3 |

The small differences come from the resampling to 11 025 Hz (`rusty-chromaprint` uses `rubato`,
`fpcalc` FFmpeg's resampler); they cost a few thousandths of the score and changed no answer.

## Not covered

- **AAC in MP4:** the owner's only `.m4a` holds Opus, not AAC, so no AAC file was in the sample.
  The core decodes AAC with Symphonia like the rest; a file with AAC goes into the real-files
  check before the release (`tasks/plan.md`, "Real files").
- **Opus** (the `.m4a` and three `.opus`): the core does not decode Opus (`Unsupported`), so such
  a song is searched by text only (SPEC-identify rule 9). `fpcalc` fingerprints them; the app
  does not.

## The crate (read on 2026-12-06)

- `rusty-chromaprint` 0.3.0 (2024-10-26) is the newest release on crates.io; the repository
  (<https://github.com/darksv/rusty-chromaprint>, 47 stars, not archived) had commits on
  2026-03-13 (parameters of algorithms 3 and 4, a Clippy allow) and 2026-01-19 that are not
  released; the app uses the default algorithm (TEST2), which they do not touch.
- **Licence:** `Cargo.toml` says `MIT`; neither the published crate nor the repository has a
  licence file or a copyright line. It is a port of Chromaprint, whose own code is MIT (the
  library as a whole LGPL-2.1 because of what it bundles, ADR 0004). MIT fits the app's
  GPL-3.0-or-later. As there is no licence text to ship, the app's notices name the crate, its
  repository and "MIT, as declared in its Cargo.toml" (`tasks/todo.md`).
- **Dependencies:** `rustfft` 6.2 (the core has 6.4.1, one version) and `rubato` 0.16 (0.16.2 in the lock), which is a
  second `rubato` next to the core's 5.1.0 (`cargo-deny` allows several versions). Both MIT or
  Apache-2.0.

## What follows

identify-9 may go ahead: `fingerprint` from `audio`'s decoder, the first 120 s, as `fp/` does it.
