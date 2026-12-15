# Spec: quality — V1 (thresholds)

Status: approved by the owner on 2026-12-02, with SPEC-app-shell (decisions 1a, 2a). Built
since release 1. The check for damage and upscaled transcodes is built in release 6 by the delta
`SPEC-quality-check.md` (`DeepCheck::Checked`, the reasons `LowCutoff`, `Damaged`, `Unreadable`,
`quality_verdict(facts, deep)`); where this file says it comes later, that file holds.

Module `quality` from `CAPABILITY-MAP.md`, split on 2026-12-02 (owner): the thresholds part is V1,
the check for damage and upscaled transcodes comes later. Rust, in `core/`, exported through
UniFFI. Depends on `tags` for the file's facts; `app-shell` shows the result.

## Objective

One traffic light per song that says whether the file is all right, from what the file itself
says: its format, codec, bitrate, sample rate and bit depth. It answers the bar's item "the file
passes the quality check" (`docs/intent/tiggidy-taggidy.md`) as far as V1 can: a low bitrate or
sample rate is found; a file that claims a high bitrate but was upscaled from a low one is not,
until the later part.

### What it provides

```rust
use crate::tags::FileFacts;            // codec, audio bitrate, sample rate, bit depth, channels;
                                       // read by `tags`' read_song_details (SPEC-tags-bar)
pub enum Light { Green, Yellow, Red }
pub struct Verdict { pub light: Light, pub reasons: Vec<Reason>, pub deep_check: DeepCheck }
pub enum Reason { LowBitrate { kbps: u32 }, LowSampleRate { hz: u32 }, LowBitDepth { bits: u8 },
                  Unknown { what: String } }
pub enum DeepCheck { NotChecked }      // damage, upscaled transcode: the later part

fn quality_verdict(facts: FileFacts) -> Verdict;
```

*As built since release 6* (`SPEC-quality-check.md`, `core/src/quality/mod.rs`; the block above is V1 as approved):

```rust
pub enum Reason { /* as above */ ..., LowCutoff { hz: u32, like_kbps: u32 }, Damaged { places: u32 }, Unreadable }
pub enum DeepCheck { NotChecked, Checked { cutoff_hz: Option<u32>, damaged: u32, unreadable: bool } }

pub fn quality_verdict(facts: &FileFacts, deep: DeepCheck) -> Verdict;
pub fn quality_met(verdict: &Verdict) -> bool;          // green or yellow (decision 2a)
pub fn check_audio(fd: i32) -> Result<DeepCheck, QualityError>;   // check.rs: decodes and estimates
```

## Rules (tested)

- **Bitrate** (lossy codecs, the audio bitrate `lofty` reports; for VBR the average):

  | Codec | Green | Yellow | Red |
  |---|---|---|---|
  | MP3 | ≥ 220 kbps | 160–219 | < 160 |
  | AAC, Vorbis | ≥ 192 kbps | 128–191 | < 128 |
  | Opus | ≥ 128 kbps | 96–127 | < 96 |

- **Lossless** (FLAC, ALAC in MP4): green at ≥ 16 bit, red below; no bitrate rule.
- **Sample rate**, every codec: ≥ 44.1 kHz no effect; 32 kHz up to below 44.1 kHz → at most
  yellow; < 32 kHz → red.
- **The light is the worst** of the rules that apply; every rule that lowered it adds its reason.
- **Unknown facts:** a fact `lofty` does not report is not judged. When the codec's main fact is
  missing (the bitrate of a lossy file, the bit depth of a lossless one), the light is at least
  yellow with `Unknown`, so an unjudged file is never green; `Other` codecs likewise (built in
  quality-1, 2026-12-02).
- **Mono** is reported (`channels`), not judged.
- **Fixed in V1** (decision 1a): the thresholds are constants, not settings.
- **As an item of the bar** (decision 2a): met when the light is green or yellow, not when red; the
  item can be dropped in the settings like the others. `tags`' `check_bar` takes "quality met" as a
  fact (so `tags` does not depend on `quality`).

## Tech Stack

Rust 1.100.1, UniFFI 0.33.0. No new dependency in V1: the facts come from `lofty` through `tags`. Since release 6 the check of the audio uses `rustfft` (the spectrogram; already in the core for `lyrics`) and the core's own decoder (`audio::decode_planned`, SPEC-audio); the cutoff estimator is a port of Mornye's, not a dependency (`SPEC-quality-check.md`, decision 1).

## Project Structure

```
core/src/quality/mod.rs     Verdict, quality_verdict, the UniFFI exports
core/src/quality/check.rs   (release 6) check_audio: three windows, the spectrogram with rustfft, the damage count
core/src/quality/cutoff.rs  (release 6) estimate_spectral_cutoff, the port of Mornye's estimator
core/src/tags/details.rs    FileFacts
```

## Testing Strategy

- Table-driven tests over every codec and every boundary (219/220 kbps for MP3, 191/192 for AAC,
  95/96 and 127/128 for Opus, 15/16 bit, 31 999/32 000 and 44 099/44 100 Hz), the worst-of rule with
  several reasons, unknown facts, `Other`.
- One test through `tags`' reading on generated files (MP3, FLAC, Opus) that the facts arrive
  (SPEC-tags-bar).
- Coverage: Rust lines as `CONSTRAINTS.md` says (95 % when this was built, 85 % since ADR 0010).

## Boundaries

- **Always:** judge only what the file reports; say why a light is not green.
- **Ask first:** other thresholds; thresholds as settings; decoding audio for the check (the later
  part).
- **Never:** change or re-encode a file; call a file damaged or transcoded in V1.

## Success Criteria

1. `quality_verdict` follows the table at every boundary (tests).
2. On the Pixel 6, the song view shows a plausible light for the owner's songs (a 320 kbps MP3
   green, a 128 kbps one red, a FLAC green), checked with a few known files.
3. `scripts/check.sh task` green; coverage as `CONSTRAINTS.md` says.

## Out of Scope (Deferred)

- Damage (decoding errors, truncated files) and upscaled transcodes (spectral cut-off): the later
  part of `quality`, with a spike first.
- Thresholds as settings.
