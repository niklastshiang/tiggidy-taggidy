# opus-decoding-1: can the Rust core decode Opus

Run on 2026-12-21 on the PC (AMD Ryzen AI 5 340, 12 cores; Rust 1.100.1, release build, one thread). Facts about
outside projects were read on the same day from the crates.io API, the GitHub API and the crates' sources
(`~/.cargo/registry`). Nothing in the product (`core/`, `app/`) was changed; the owner has not decided to build
this. Code: `bench/` (its own Cargo project, not in the workspace), `make-files.sh`, `run.sh`,
`android-sizes.sh`; the raw output is `results.txt`.

**Result: yes. Two ways decode Ogg Opus the way libopus does, as far as 16 generated files show: libopus
itself through `symphonia-adapter-libopus` 0.3.0 (a C build with cmake), and the pure-Rust `opus-pure` 0.2.6.**
Both give the exact number of samples libopus gives (pre-skip and end trimming right) and differ from it by
at most 5e-5 (`opus-pure`; the adapter 0, it is libopus). Two other pure-Rust decoders (`opus-decoder`, which
SPEC-audio names, and `opus-rs`) are not good enough. Sixteen files from one encoder is a small test: no
real music and nothing from another encoder was tried (below).

## The candidates

Versions and dates from crates.io, last commits and open issues from GitHub, all read on 2026-12-21.
"cargo deny" is `cargo deny check licenses bans sources` and `advisories` with the repository's `deny.toml`, run
over the spike's lock file with every candidate in it: all passed (every licence is on the allow list).

| Candidate | Version (date) | Licence | Upkeep | Build for the app |
|---|---|---|---|---|
| **libopus 1.6.1** through `symphonia-adapter-libopus` 0.3.0 (2026-05-16) over `opusic-sys` 0.7.9 (2026-11-29) | adapter MIT OR Apache-2.0; libopus and `opusic-sys` BSD-3-Clause | adapter: last commit 2026-11-15, no open issue, 6 closed (pre-skip, channels, Symphonia 0.6); `opusic-sys`: last commit 2026-11-29, no open issue; one maintainer each | C: `opusic-sys` builds the bundled libopus with **cmake** and the NDK toolchain file (it reads `ANDROID_NDK_HOME`). Worked for aarch64, armv7 and x86_64 in this spike, with cmake 4.5.1 from a PyPI wheel in a virtualenv (the container has no cmake; `make` it has) |
| `opus-pure` 0.2.6 | 2026-11-30, repository created 2026-08-27 | BSD-3-Clause | last commit 2026-11-30, no open issue (4 closed in late November, one of them SILK decoding drifting from libopus), 7 stars | pure Rust, no dependency, MSRV 1.88; builds for the three Android targets; about 160 lines that mention `unsafe` (SIMD) |
| `rusty-opus` 1.2.1 | 2026-11-23, repository created 2026-07-08 | BSD-3-Clause | last commit 2026-12-05, one open issue (#32, since 2026-11-14: a 5.1 stream "decodes to noise"; my 5.1 file decoded as libopus does) | pure Rust, no dependency, about 220 lines that mention `unsafe` |
| `opuscule` 0.2.2 | 2026-10-20 | MPL-2.0 | last commit 2026-10-20, no issue; its README calls it "nearly vibe-coded", correct "against the reference vectors" | pure Rust, `forbid(unsafe_code)`, `no_std` |
| `opus-rs` 0.1.42 | 2026-11-10 | BSD-3-Clause | last commit 2026-11-19; open: #120 (fails RFC 8251 test vector 07 under `opus_compare`), #121 | pure Rust, about 285 lines that mention `unsafe` |
| `opus-decoder` 0.1.1 (the one in SPEC-audio) | 2026-03-12 | MIT OR Apache-2.0 | last commit 2026-07-11; open: #8 (writes debug logs to a hard-coded path), #9 (panic on a stereo stream), #10 (mono output is the left channel, not the downmix) | pure Rust, `forbid(unsafe_code)` |
| Symphonia itself | 0.6.1 (2026-08-13) | MPL-2.0 | issue #8 "Status of OPUS Codec" is still open (last activity 2025-10-05, the adapter's announcement); the maintainer's last word in it (2024-12-27) was about a contributed decoder whose author had closed the pull request; the adapter's README says Symphonia has no native Opus decoder | none to add: `symphonia` has no Opus codec feature |
| Android `MediaCodec` (Kotlin) | the platform | | developer.android.com "Supported media formats", read 2026-12-21: Opus decoder since Android 5.0, Ogg and MP4 and Matroska files | nothing to build; see the next section |

Not looked at in depth: `unsafe-libopus` (libopus run through c2rust; last commit 2024-07-08), `opus` 0.4.0
(a safe wrapper over `opusic-sys`), `audiopus`/`audiopus_sys` (last release 2021), `mousiki` (its repository
address gives 404).

What the Symphonia 0.6.1 Ogg demuxer gives for an Opus file (read in its source and seen on all 16 files):
codec Opus, 48 kHz, the channel count from `OpusHead`, the whole `OpusHead` as `extra_data`, the pre-skip as
`track.delay`, and `num_frames` = the length **including the pre-skip**. It trims the end of the last
packet (`trim_end`, from the last page's granule position) but leaves `trim_start` at 0 for the first
packet, so the pre-skip is the decoder's job; the adapter takes it from `OpusHead` itself.

## How it was tried

16 Ogg Opus files in `work/` (outside git), made by `make-files.sh` with the host's ffmpeg 9.0.3 and its
libopus encoder (the container has neither ffmpeg nor opusenc; nothing was installed): a stereo sweep, a
stereo "chord with noise and a beat" (24 s), a mono sweep, a mono spoken phrase (ALSA's
`/usr/share/sounds/alsa/Front_Center.wav`, repeated; not copied into the repository), 5.1 (mapping family 1,
4 streams, 2 coupled), an odd length (10.0137 s) and one of 0.05 s. Bitrates 12 to 256 kbit/s, SILK/voip, CELT/audio
and low delay, frame sizes 2.5, 10, 20 and 60 ms, input rates 8, 16 and 48 kHz, VBR and CBR. No free-licensed
Opus file was found in the repository or the spikes, and the owner's own files were not used.

The **reference** is libopus 1.6 (Fedora's `opus-1.6-3`) through ffmpeg's `libopus` decoder to 32-bit float
(`-request_sample_fmt flt`; the first try gave 16-bit values and was thrown away). The bench
(`bench/src/main.rs`) probes the file with Symphonia as the core does, feeds the packets to one candidate,
drops the pre-skip and applies Symphonia's `trim_end`, and compares sample by sample with the reference. libopus
through `opusic-sys` (bundled 1.6.1) was run the same way as a second check of the reference: it equals ffmpeg's
output to float rounding in all 16.

## Numbers

Over the 16 files. "Frames" counts files whose number of frames per channel equals the reference's. "Max
difference" is the largest `|sample - reference|` on a scale of 1.0 (a 16-bit step is 3.1e-5); "worst SNR" is
the signal over the difference. Speed is seconds of audio per second of decoding, the median over the music
files (best of three runs, demuxing not counted); it was not measured on the phone.

| Decoder | Frames right | Errors on good files | Max difference | Worst SNR | Speed |
|---|---|---|---|---|---|
| libopus 1.6.1 (`opusic-sys`) | 16 of 16 | 0 | 0 | 137 dB | 700x |
| `opus-pure` 0.2.6 | 16 of 16 | 0 | 4.7e-5 (one file; else 1e-6) | 127 dB | 570x |
| `rusty-opus` 1.2.1 | 16 of 16 | 0 | 1e-6 | 133 dB | 470x |
| `opuscule` 0.2.2 | 16 of 16 | 0 | 9e-6 | 99 dB | 440x |
| `opus-rs` 0.1.42 | 16 of 16 | 0 | **4.9e-3** (the 2.5 ms file) | **54 dB** | 460x |
| `opus-decoder` 0.1.1 | 15 of 16 | **501 (the 5.1 file: every packet "invalid")** | **0.36** (the 24 kbit/s stereo file) | **28 dB** | **4x** |

- **Length:** all frame counts, where a decoder decodes the file at all, equal the reference's. Symphonia's
  `num_frames` is larger by the pre-skip (312 or 120 frames) than the decoded length, as the table above says.
- **`opus-decoder`:** besides the 5.1 failure, two files differ audibly from libopus (the 24 kbit/s stereo file at
  28 dB, one mono 16 kbit/s file at 52 dB), the rest sit at 16-bit rounding (about 9e-6), and it runs at 2 to 20 times
  real time (4 on the median music file). Its source holds leftover debug code that opens `<working directory>/.cursor/debug-bea564.log`
  for appending (`celt/bands.rs`, `celt/mdct.rs`; behind trace flags I did not follow); whether that is why it is
  slow was not read. Not usable.
- **`opus-rs`:** the one bad file is the one with 2.5 ms frames (the other 15 are at 1e-6); its own open issue #120
  says it fails an RFC 8251 test vector.
- **libopus through the adapter, as Symphonia's own `AudioDecoder` with `gapless(true)`** (the interface
  `core/src/audio/mod.rs` uses): equal to libopus in 15 of 15 files; the 5.1 file does not open
  (the adapter accepts 1 or 2 channels and answers `Unsupported` otherwise).
- **Garbage in:** 4000 mutated packets (bit flips, cuts, random bytes) per decoder and file, five files (stereo
  CELT, stereo SILK/hybrid, mono, 2.5 ms, 5.1): no panic and no non-finite sample in any of the five decoders that
  decode (`opus-decoder` rejected every 5.1 packet); `opus-pure`, `rusty-opus`, `opuscule` and `opus-rs`
  accepted between 0 and 15 packets more or fewer than libopus out of 4000 per run (`results.txt`; I did not compare packet by packet).

### Size, aarch64 / armv7 / x86_64

Stripped release binary of the bench (fat LTO, opt-level 3) built for the three Android targets with the NDK linker;
the engine's share is the difference to a binary with Symphonia's Ogg demuxer only. Linked, not run: no phone.

| | aarch64 | armv7 | x86_64 |
|---|---|---|---|
| no decoder | 571 KB | 444 KB | 618 KB |
| libopus (bundled) | +162 KB | +123 KB | +189 KB |
| `opus-pure` | +265 KB | +188 KB | +319 KB |
| `rusty-opus` | +302 KB | +196 KB | +348 KB |
| `opuscule` | +166 KB | +122 KB | +196 KB |

## What the core would need

Where it would plug in (`core/src/audio/mod.rs`, SPEC-audio, read on 2026-12-21):

1. `open()` (line 543) returns `Unsupported("Opus")` for `CODEC_ID_OPUS` before a decoder is made; the line goes. The
   decoder comes from `symphonia::default::get_codecs()`; it becomes a registry with the defaults plus Opus
   (`CodecRegistry::new()`, `register_enabled_codecs`, `register_audio_decoder::<…>()`, what the adapter's README shows).
   For the adapter that is the whole decoder part. A pure-Rust decoder needs a Symphonia `AudioDecoder` of its own
   (about the adapter's 100 lines: `OpusHead` pre-skip, `trim`, one packet to one buffer, errors), and, for 5.1, the
   channel mapping table from `OpusHead`.
2. **`claimed_frames`:** `completeness()` compares the decoded frames with `num_frames` within the largest packet.
   For Opus `num_frames` includes the pre-skip while the decoder drops it, so the two differ by 312 (opusenc) or
   120 frames; a file with packets of 5 ms or less (240 frames) would come out `Incomplete` although whole. The claim must be
   `num_frames - delay` for Opus. (This is read from the code and the numbers above, not run in the core.) With it,
   `completeness()` stops answering `Unknown` for Opus: the check after a write (SPEC-library) can judge Opus files.
3. **CLAUDE.md "Decoders"**, to be written into SPEC-audio for Opus: every error the library can return (libopus:
   bad arg, buffer too small, internal error, invalid packet; the adapter adds `Unsupported` for more than 2 channels
   and for a missing rate or channels), what each is (a bad packet is damage and counts toward the "more than half"
   rule; more than 2 channels: `Unsupported`, as today), every range of the facts (channels 1 to 255 and mapping
   families 0, 1, 2, 3 and 255; pre-skip larger than the file; a file that ends before the pre-skip; a length of 0;
   packets of 2.5 to 120 ms; a granule position that is missing or wrong, which Symphonia's end trim and
   `num_frames` depend on), memory bounded in samples (libopus and the pure-Rust decoders need at most 5760 frames
   per packet per channel; the core's loop already bounds the gap it fills), and a run over real files from several
   encoders.
4. **What Opus files then get:** alignment, fingerprint, tempo, heard genre and mood, the completeness check. Every
   spec that says "Opus: left out" changes (SPEC-audio's Formats rule and its damage amendment; the quality
   check; "Opus is searched by text" in identify, todo line 481), each with a delta spec and its tests. Whether
   `INDEX_READ_VERSION` is affected was not read.
5. **Build:** the adapter needs cmake (in the container, in CI, and for F-Droid later) and `ANDROID_NDK_HOME`
   reaching `opusic-sys`'s `build.rs` through rust-android-gradle; this was tried with cargo, not with Gradle. The
   licence texts need one more library (libopus, BSD-3-Clause; `scripts/licences.py --check`). The core's
   `unsafe_code = "forbid"` is about its own code and is untouched either way (E1 is not needed).
6. **Tests:** Opus builders already exist in `core/tests/support`; real files from at least three encoders (opusenc,
   ffmpeg, a recording app) are needed, free-licensed or the owner's outside the repository, plus a built fixture
   for what breaks; the phone steps (speed on the small cores, the 3 Opus files of the owner's library, the notice
   of a new Opus song going through the whole path).

**Size, by Claude's reading:** the decoder with the adapter is **S** (a registry, one line removed, the claim fixed,
the channel limit). With a pure-Rust decoder it is **M** (the wrapper, the multistream mapping, a decoder
nobody else runs in an app). The whole task, with the delta specs, the tests over real files, the phone
steps and the licence and build changes, is **M** either way, and **L** through MediaCodec (see below).

## Risks

- Test coverage of this spike: 16 files, one encoder (libopus 1.6 through ffmpeg), generated signals and one
  spoken phrase; no RFC 8251 test vectors, no hybrid-mode music, no file from `opusenc`, YouTube or a phone, no
  chained or multiplexed Ogg, no file with a non-zero output gain (the adapter ignores `OpusHead`'s gain field;
  ffmpeg's `libopus` decoder, as far as I know, applies it; not checked).
- The pure-Rust crates are 3 to 5 months old, each by one or two authors, with SIMD `unsafe`; the issues of the
  November weeks (drift from libopus fixed in `opus-pure`, 5.1 and RFC vector failures in others) show that the field
  moves. libopus is the reference every other decoder is measured against.
- Speed on the phone is not measured. At 450 to 700 times real time on this PC the margin is large, but the
  core decodes whole songs before aligning, and the small cores are several times slower (tempo-1: a 241 s MP3
  decodes in 1.8 s there).
- libopus in the app is C code decoding downloaded files: a memory error in it is not caught by
  Rust; in this spike it never misbehaved on the mutated packets. A pure-Rust
  decoder's `unsafe` SIMD is a smaller, newer version of the same risk.
- One maintainer each for `symphonia-adapter-libopus` and `opusic-sys`; if one stops, the pin stays and the
  adapter's 100 lines can be copied (MIT OR Apache-2.0).

## MediaCodec (Kotlin): not tried

Not built and not run (no device, and no adb allowed in this spike). By reading: the platform has an Opus decoder
since Android 5.0 and opens Ogg files, so nothing is added to the APK. But the decoded samples would have to come
from Kotlin into the core (the core takes a `Read + Seek` and decodes inside Rust: `decode_planned`, the
fingerprint's head, `completeness`), pre-skip and end trimming would be done by hand from `csd-0`, and the
whole path could not run on Linux in `cargo test` or Robolectric. ADR 0002 chose Symphonia in Rust for exactly that
("Keeps decoding testable on Linux without a phone"). I estimate L and would not do it unless a decoder in Rust is
ruled out.

## What was not tried

- A phone: no arm64 run, no speed on the small cores, no Gradle build of the core with libopus.
- Real music and other encoders (above); the RFC 8251 test vectors; Opus in MP4 or Matroska (the core has no
  `mkv` feature; Symphonia's MP4 issue about Opus channels was closed 2026-05-22).
- i686 Android; 7.1 and other families than 1, mapping family 255 and the projection families 2 and 3 (ambisonics).
- Whether `opus-pure`'s and `rusty-opus`'s SIMD paths agree with their scalar ones on the phone's cores.
- `unsafe-libopus`, the `opus` wrapper crate, the old FFI crates.
- The cause of `opus-decoder`'s speed.

## Recommendation (Claude's)

If the owner wants Opus decoded at all (3 of about 1800 songs on 2026-11-29, 0.2 %; what a song gets from the core, that is alignment, fingerprint,
tempo, heard genre and mood and the quality check, is the reason to do it), take **libopus through `symphonia-adapter-libopus`** 0.3.0:
it is the reference, fits the interface the core already uses, brings pre-skip right, and is the least code. The
price is a C build (cmake, NDK) and the app's size grows by about 160 KB on arm64. If a C build in the toolchain is
not wanted, **`opus-pure`** 0.2.6 was the best pure-Rust decoder here (equal to libopus within 5e-5, fast, no
dependency), with a wrapper of about 100 lines to write and a newer, less proven codebase to depend on. Not
`opus-decoder` (SPEC-audio's name for it should be replaced) and not `opus-rs`. If a real-music check over files from
other encoders, on the phone, ever disagrees with libopus, that decides it in libopus's favour.

## Open questions for the owner

1. Do you want Opus decoded at all, given 3 files in about 1800 and that they still get tags, lyrics from LRCLIB and
   a cover today? (If not, this spike's answer is "possible, not needed".)
2. Is a C build (cmake in the container, CI and later F-Droid; libopus in the APK) acceptable, or must the core stay
   pure Rust (then `opus-pure`, with its youth as the price)?
3. May Claude install cmake in the container (`sudo dnf install cmake`; the spike used a PyPI wheel in a virtualenv
   instead because nothing may be installed in a spike)?
4. Is a whole-task estimate of M, with a phone step on the three Opus files, right for a release, or should it wait for
   the lyrics release (8)?
5. May the three Opus files of your library be used (outside the repository, as for the other spikes) to check the
   chosen decoder against libopus before anything ships?
