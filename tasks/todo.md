# To do

The modules and V1 are in `CAPABILITY-MAP.md`; the module specs follow. These points came out of
the Day 1 kickoff (2026-11-28) and belong in a module spec or before it.

## Open questions for the owner (from `docs/evaluation.md`)

- [ ] AcoustID: from 2027-01-01 every user needs a personal key; text search as the fallback.
- [ ] Covers: Cover Art Archive only, or also Deezer despite its unclear terms.
- [ ] Publish aligned lyrics back to LRCLIB.
- [ ] Running lyrics as a progress display: an idea, not a requirement.
- [ ] Alignment: the V1 default (MMS on the plain mix, Demucs when unsure, unsure lines without a
      timestamp) is agreed in `CAPABILITY-MAP.md` but not measured as a combination; nor is a
      cross-check between MMS and Whisper (`lyrics` spec).

## Before or with the first features

- [ ] Opus decoding: a short spike, MediaCodec or libopus (ADR 0002).
- [ ] The timing spike ran as a program over USB, not as an app: Android's limits on memory and
      background work are untested.
- [ ] `lofty`'s `SYLT` support and the fingerprint library (Chromaprint or `rusty-chromaprint`)
      are checked when those features are specified (ADR 0002).
- [ ] F-Droid: ask early (forum or draft merge request) whether the prebuilt ONNX Runtime passes
      (ADR 0001, ADR 0002).
- [ ] About 480 MB of probe files are still on the owner's phone in `/data/local/tmp/tiggidy`,
      kept to repeat the measurement inside the real app. Delete them when the owner says so:
      `adb shell rm -r /data/local/tmp/tiggidy`.

## Owner's tasks

- [ ] Create the signing key (ADR 0006) and back it up; then add the four `tiggidy.signing.*`
      entries to `~/.gradle/gradle.properties`.
- [ ] When Google's developer verification is announced for Germany: decide on registering
      (ADR 0001).
- [ ] When the app works: make the repository public, after the history check in ADR 0005.
