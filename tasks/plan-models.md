# Implementation Plan: models

Source spec: `SPEC-models.md` (approved 2026-11-29; source of the files: option A). Module
`models` of `CAPABILITY-MAP.md`. Tasks are in `tasks/todo.md`, named `models-N`. Earlier plans:
`tasks/plan-library.md`, `tasks/plan-tags.md`, `tasks/plan-audio.md`.

## Overview

`models` puts ONNX Runtime into the app, runs MMS and htdemucs from files in app storage, and
downloads those files after the user's consent (Wi-Fi only, resumable, SHA-256 checked). The
riskiest part comes first: whether Demucs fits into the memory of the owner's 8 GB Pixel 6 when it
runs inside the app.

## Architecture Decisions

- **Risk first:** the runtime and a thin `Session` go in before the downloader, so the Pixel 6
  measurement (models-2) can run on model files pushed by adb. If Demucs does not fit, the owner
  decides before anything else is built on it.
- **ONNX Runtime packaging:** `onnxruntime-android` =1.31.1 as a Gradle dependency, `arm64-v8a`
  only (`abiFilters`); `ort` =2.0.0-rc.15 with `load-dynamic` loads `libonnxruntime.so` by name.
  Both already decided in ADR 0002; versions into ADR 0003.
- **Host tests for Rust:** the check script fetches the official ONNX Runtime 1.31.1 for Linux
  x64 (GitHub release, pinned SHA-256) into the toolbox cache and CI, and the tests load it through
  `load-dynamic`. Test models are tiny graphs written as protobuf bytes in the test (no model files
  in git). If that does not hold, the run functions are covered on the phone and named in
  CONSTRAINTS.md with the reason.
- **Downloader in Kotlin, logic apart from I/O:** the state machine (consent, per-file state,
  resume offset, hash verdict) is pure and tested with a fake source; `HttpURLConnection` and
  `MessageDigest` sit behind one small interface. No new dependency.
- **No foreground service:** the download runs as a WorkManager job (unmetered); if the system
  stops it after its time limit, the next run resumes with HTTP `Range`. A foreground notification
  would be an owner decision.

## Task List

### Phase 1: Runtime on the phone
- [x] models-1: ONNX Runtime in the app: AAR arm64 packaged, `ort` in `core`, `Session::open` and
      `run` for a float tensor, `ModelError`; host tests with ONNX Runtime for Linux and built test
      graphs; the check script and CI provide the runtime
- [x] models-2: Spike on the Pixel 6: `mms.onnx` and `htdemucs.onnx` pushed by adb into app
      storage; a debug button runs one 10 s MMS piece and one 7.8 s Demucs window (normal and lean
      memory) in the foreground and from a background job; time and peak memory recorded

### Checkpoint: Runtime
- [x] Spike numbers in `tasks/todo.md`; if Demucs does not fit, the owner decides before models-3

### Phase 2: Download
- [x] models-3: `ModelStore` logic: the pinned manifest (URLs at the commit, sizes, SHA-256),
      consent, per-file state, resume offset, hash check (mismatch deletes), `delete()`; state kept
      across restarts
- [x] models-4: The download job (WorkManager, unmetered, only with consent) with the real HTTP
      source; debug buttons for consent, download, state and delete; `run_mms` and
      `run_demucs_window` open the stored files and check the output shapes

### Phase 3: On the phone
- [x] models-5: Phone check: a real download of the three files on Wi-Fi with consent, an
      interruption and resume, a corrupted file deleted and reported, one MMS and one Demucs run
      from the downloaded files, `delete()` and a restart; the files removed afterwards

### Checkpoint: Complete
- [x] Every success criterion of SPEC-models checked (1–4 on the phone)
- [x] `scripts/check.sh task` green, CI green
- [x] Review with the owner (accepted, owner, 2026-11-29)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| Demucs needs 2.2–4.4 GB; the Pixel 6 has 8 GB and Android may kill the app | High | Measured first (models-2), lean memory setting; the owner decides before `lyrics` |
| `ort` is a release candidate and changes its API | Medium | Pinned exactly (ADR 0002); one thin wrapper in `core/src/models/` |
| ONNX Runtime for Linux cannot run in the check script or CI | Medium | Pinned download with hash; fallback named in CONSTRAINTS.md |
| A 441 MB download is stopped by the system | Medium | Resume with `Range` on the next run; tested with an interruption on the phone |
| The Hugging Face repository is deleted | Low now | Accepted by the owner (option A); the source is one manifest entry |
| APK grows by about 34 MB (native library stored uncompressed) | Low | arm64 only |

## Open Questions

None.
