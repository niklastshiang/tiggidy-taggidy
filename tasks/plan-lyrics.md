# Implementation Plan: lyrics

Source spec: `SPEC-lyrics.md` (approved 2026-11-29; decisions 1–3: option a). Module
`lyrics` of `CAPABILITY-MAP.md` (done; kept from `tasks/plan.md` on 2026-11-30). Tasks are in
`tasks/todo.md`, named `lyrics-N`. Earlier plans:
`tasks/plan-library.md`, `tasks/plan-tags.md`, `tasks/plan-audio.md`, `tasks/plan-models.md`.

## Overview

`lyrics` finds lyrics on LRCLIB and, when there is only plain text, aligns it on the phone: MMS on
the mix and on the vocals that htdemucs separates, a line timed only when both passes agree within
1 s. The risky parts come first: rebuilding Demucs' STFT around the 8-bit ONNX file correctly, and
whether the Rust path reaches the spike's accuracy on the owner's songs.

## Architecture Decisions

- **Pure parts first, tested by numbers:** text cleaning and the forced alignment are plain
  functions; the alignment is checked against torchaudio's `forced_align` on a committed fixture.
- **Separation checked against a reference, not by ear:** a Python script in
  `spikes/alignment-quality/` wraps the same `htdemucs.onnx` in Demucs' own STFT and overlap-add
  code (MIT) and writes the vocals of one song; the Rust path must match it (signal-to-difference
  ratio ≥ 40 dB). The STFT itself is tested on the host by its round trip.
- **Accuracy on the target data before anything else is built on it:** a host program runs the
  whole Rust path over the spike's 12 songs with the real model files. If it misses the targets
  of success criterion 3, the owner decides before LRCLIB and the phone work.
- **One entry point, two seams:** `align_lyrics` takes a file descriptor and the text and owns
  decoding, both passes and the agreement rule; tests reach the inner steps through crate-internal
  functions that take samples, so the host tests need no model file (tiny ONNX graphs stand in, as
  in `models`).
- **LRCLIB split by decision 2:** Kotlin `LrclibClient` does HTTP only (behind an interface, a fake
  in tests); `choose_lrclib` in Rust reads the JSON with `serde_json` and picks the record.
- **No pipeline yet:** nothing here decides which songs are worked on, writes tags or runs a
  foreground service; that is `pipeline`. A debug button stands in on the phone.

## Task List

### Phase 1: The pure core
- [x] lyrics-1: Text cleaning (section labels, MMS normalisation, the "more than half empty" rule)
      and CTC forced alignment over `*`-separated lines, with the frame-to-time mapping per piece;
      the torchaudio fixture made by a spike script and committed

### Phase 2: The two passes
- [x] lyrics-2: Separation: STFT and inverse as in Demucs (`rustfft`), 7.8 s windows with 25 %
      overlap and Demucs' weighting, the vocals source; a Python reference of one song on the
      desktop; Rust matches it (≥ 40 dB)
- [x] lyrics-3: `align_lyrics`: decode once at 44.1 kHz stereo, pass B (mix) and pass A (vocals)
      to 16 kHz, MMS pieces, alignment, the 1 s agreement rule, `leading_offset_ms`, progress,
      cancel, `LyricsError`; UniFFI export
- [x] lyrics-4: Host evaluation over the spike's 12 songs with the real model files; numbers
      against the spike recorded

### Checkpoint: Accuracy
- [x] Success criterion 3 met (after the resampler fix, owner option A, 2026-11-29) (median within 0.05 s of the spike for A and B, ≤ 2 % of timed lines
      > 3 s off without Run This Town), or the owner decides before lyrics-5

### Phase 3: LRCLIB and the phone
- [x] lyrics-5: `choose_lrclib` in Rust (`serde_json`) and `LrclibClient` in Kotlin (User-Agent
      from decision 3, 500 ms spacing, `Retry-After` with jitter, "try later" for 429, 5xx and
      network failures)
- [x] lyrics-6: Phone check: a debug button aligns one real song from `Music/` in the foreground
      (time, peak memory, `timed_share`) and looks up one song on LRCLIB; test files removed
      afterwards

### Checkpoint: Complete
- [x] Every success criterion of SPEC-lyrics checked (1 and 4 on the phone)
- [x] `scripts/check.sh task` green, CI green
- [x] Review with the owner (accepted, owner, 2026-11-29)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| The ONNX file expects a pre- or post-processing step that Demucs' code does not show (normalisation inside or outside the graph) | High | lyrics-2 compares against a Python reference with the same file; the model card and PotLyrics' code (where published) are read for the exact steps before writing Rust |
| The 1 s rule was read on the same songs it is judged on; the 8-bit Demucs separates worse than the spike's 32-bit one | Medium | lyrics-4 measures the Rust path with the 8-bit file; the owner decides at the checkpoint |
| Alignment memory: back-pointers grow with song length times text length | Medium | One byte per frame and CTC state, two score rows (about 108 MB for 6 min, 3000 tokens); the Demucs sessions are dropped before; lyrics-6 measures the peak |
| Pixel 6 time: 4–6 min per song, more when warm | Medium | Accepted with decision 1; pauses between songs are `pipeline`'s |
| LRCLIB changes its rate rules or answer | Low | Rules in one Kotlin class, parsing in one Rust function; fields missing → `NotFound` |
| `serde_json` or `rustfft` change major version | Low | Pinned exactly; versions into ADR 0003 |

## Open Questions

None.
