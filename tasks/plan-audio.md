# Implementation Plan: audio

Source spec: `SPEC-audio.md` (approved 2026-11-29). Module `audio` of `CAPABILITY-MAP.md`.
Tasks are in `tasks/todo.md`, named `audio-N`. Earlier plans: `tasks/plan-library.md`,
`tasks/plan-tags.md`.

## Overview

`audio` decodes a song with Symphonia and converts it to 16 kHz mono (MMS) or 44.1 kHz stereo
(Demucs), keeping the timing exact. No Opus in V1. Everything runs in Rust; only a debug probe is
exported through UniFFI for the phone check.

## Architecture Decisions

- **Pure parts apart from Symphonia and rubato:** channel mixing, the delay bookkeeping and the
  silence fill for skipped packets are plain functions with exact tests.
- **Test files built in code** (`core/tests/support/`): a FLAC with VERBATIM subframes carrying a
  known sine (bit-exact decode) is added; silent MP3 and ADTS AAC come from the tags builders.
  Ogg Vorbis needs a real setup header; if that cannot be built reasonably in code, Vorbis
  decoding is checked on the phone only (Symphonia tests it upstream) and the owner is told.
- **Dependencies:** Symphonia =0.6.1 (ADR 0002) with the features for MP3, FLAC, Vorbis, AAC,
  MP4, Ogg and ADTS only; `rubato` =5.1.0 (approved 2026-11-29). Both into ADR 0003.

## Task List

### Phase 1: Decoding
- [x] audio-1: `decode` to the source's PCM: formats, errors, damaged packets, AAC leading offset
- [x] audio-2: Channel conversion (mono mix, stereo duplicate)
- [x] audio-3: Resampling with rubato to 16 kHz / 44.1 kHz, delay removed, `Target`

### Checkpoint: Core
- [x] `scripts/check.sh task` green, Rust line coverage ≥ 95 %

### Phase 2: On the phone
- [x] audio-4: `probe_audio(fd)` through UniFFI, a debug button, the phone check with real songs
      (time and peak memory for a 6-minute song)

### Checkpoint: Complete
- [x] Every success criterion of SPEC-audio checked (5 on the phone)
- [x] `scripts/check.sh task` green, CI green
- [x] Review with the owner (2026-11-29: accepted)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| Resampling shifts timestamps | High | Delay compensation tested with a sine's start and zero crossings |
| Symphonia fails on some real files of the owner | Medium | `Unreadable` skips the song; the phone check uses real MP3, FLAC and M4A |
| Separation target (127 MB per 6-minute song) is heavy on the 8 GB Pixel 6 | Medium | Measured in audio-4; streaming is a later change if needed |
| An Ogg Vorbis file cannot be built in code | Low | Phone check covers Vorbis; Symphonia tests it upstream |

## Open Questions

None.
