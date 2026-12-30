# Spec: models — V1

Status: approved by the owner on 2026-11-29 (source of the files: option A); built, checked on the
owner's Pixel 6 and accepted by the owner on 2026-11-29.

Module `models` from `CAPABILITY-MAP.md`. Kotlin (download, consent state) and Rust (ONNX Runtime
sessions). Depends on no other module; `lyrics` uses it.

## Objective

`models` gets the two networks of V1 onto the phone and runs them: MMS for forced alignment
(16 kHz mono in, per-frame character scores out) and HTD_16k for vocal separation (since release 10, before that htdemucs; used on every
song, CAPABILITY-MAP assumption 2 as amended). The models are not in the APK: after the user's
consent the app downloads them once (CAPABILITY-MAP assumption 5), checks each file against a
pinned SHA-256 and keeps them in the app's own storage. The licences were accepted by the owner on
2026-11-28 (`docs/intent/tiggidy-taggidy.md`: non-commercial weights are acceptable).

### The files (source: decision 1)

| Model | File | Size | SHA-256 | Licence |
|---|---|---|---|---|
| MMS forced aligner (from `torchaudio.pipelines.MMS_FA`, int8) | `mms.onnx` | 356,188,094 B | `63937a0b…aa2421` | CC BY-NC 4.0 |
| MMS vocabulary (28 labels) | `mms_vocab.json` | 179 B | from the manifest | CC BY-NC 4.0 |
| HTD_16k (fp16; STFT/iSTFT outside), since release 10 | `htd_16k.onnx` | 26,146,702 B | `1a91f51a…335f49` | declared MIT, published without a licence text (see below) |

HTD_16k (<https://huggingface.co/KTibow/HTD_16k>) replaced htdemucs in release 10 (`SPEC-lyrics-speed.md`, *The model file*: its origin,
licence and the risk the owner accepted). It comes from the release `lyrics-2` of <https://github.com/niklastshiang/models>; `Manifest`
gives a file a URL of its own where its source differs. An app that had htdemucs deletes that file and fetches the new one by itself
(rules 11 to 16 there).

Up to release 9, the licence of the htdemucs weights, read on 2026-12-03: the code is MIT
(<https://github.com/facebookresearch/demucs>, `LICENSE`); the author's own repository says "The
license of the weights is not clear: MusDB contains some data that were only usable for research
purpose" (<https://github.com/adefossez/demucs>, README, "License"). The conversion's page calls
the file MIT without a source and puts its repository as a whole under CC BY-NC 4.0. The app and
the README say "not clear, possibly non-commercial". The owner accepted non-commercial weights
on 2026-11-28.

MMS and its vocabulary come from Hugging Face `Mes51/potlyrics-align` at commit `c30e0817def29f3689809105a268ead3450a17d9`
(read 2026-11-29), URLs `https://huggingface.co/Mes51/potlyrics-align/resolve/<commit>/<file>`,
public, no token. Total about 382 MB. Since release 5 the files of SPEC-genre-mood are a second group with its own
source, consent and "Delete" (models-6, `ModelGroup`); this spec describes the lyrics' group.

### What it provides

- **Kotlin `ModelStore`:** the state of each file (missing, downloading with bytes done, ready,
  failed with reason), `consent()` recorded once, `download()` as a WorkManager job on an unmetered
  network (the same rule as the library job; since release 13 on any network while the owner's switch is on, `SPEC-models-mobile.md`), resumable with HTTP `Range`, checked with SHA-256
  before it counts as ready (a wrong hash deletes the file and reports it), stored in
  `filesDir/models/`. `delete()` frees the space and takes the consent back (owner, 2026-12-03: after "Delete models"
  nothing waits for Wi-Fi). No download without consent.
  A failed file stores a short reason: the status ("HTTP 404"), "incomplete", "hash mismatch",
  "too large", and, since release 8 (models-46, SPEC-changes-shown 18 to 21), the fixed "network"
  for a connection error (no host, timeout, reset, TLS) and "no space" for a full disk (found by
  `ENOSPC` or "No space left" in the message, as the platform gives no typed exception); the
  platform's own text goes to the log only. `ModelProblem.of(reason)` is the pure, total function
  that names the group of a stored reason (the server has no such file, is busy, sent a wrong
  file, was interrupted, no storage, other: a status counts only from 100 to 599, Claude's choice);
  it only chooses a text, and the worker's rule (only "hash mismatch" and "too large" are
  permanent) is unchanged.
- **Rust `models` (`core/src/models/`):** `Session::open(path)` for each model through `ort` with
  `load-dynamic` on the `libonnxruntime.so` from the official AAR; settings from the spike (CPU,
  4 threads, or as many as the lyrics' thread has CPUs); one wrapper per network (`Mms`, `Htd`) with the shapes the files define; errors as one
  `ModelError`. No model logic beyond running the network: the alignment search and the STFT are
  `lyrics`'.
- **No telemetry.** `onnxruntime-android` 1.31.1 carries Microsoft's telemetry client: its
  manifest adds a content provider (`ai.onnxruntime.TelemetryInitializer`) that starts the client
  when the app starts, and its native library names `mobile.events.data.microsoft.com` (read from
  the AAR on 2026-12-02). The app sends nothing about its use to anyone: the provider is removed
  from the merged manifest (held by `NoTelemetryTest`), and the core builds its environment with
  `with_telemetry(false)` (the binding's default is on). Checked again with every update of the
  AAR.

## Spike first (plan: `models-1`)

The timing spike ran as an `adb shell` program on a 16 GB phone. Before anything is built:
load ONNX Runtime **inside the app** on the owner's **Pixel 6 (8 GB)** and run one MMS piece and one
Demucs window, measuring time and peak memory, in the foreground and from a background job. If
Demucs does not fit, `lyrics` gets a decision to make (no Demucs in V1, or a smaller setting) before
its spec.

## Tech Stack

`ort` =2.0.0-rc.15 (MIT OR Apache-2.0, ADR 0002; MSRV 1.92, targets ONNX Runtime 1.31) with
`load-dynamic`; `onnxruntime-android` =1.31.1 from Maven Central (MIT, the version the spike used;
1.32.0 is newest but untested with this `ort`), packaged for `arm64-v8a` only (the AAR's arm64
library is 34 MB and is stored uncompressed in the APK, as Android does for native libraries by
default, so the APK grows by about 34 MB — measured in models-1: debug APK 45.8 → 72.9 MB; every
phone with Android 16 that the owner targets is 64-bit — other ABIs would add about 40 MB). Kotlin download with `HttpURLConnection` and
`MessageDigest` (no new dependency). Versions into ADR 0003.

## Testing Strategy

- **Kotlin:** the download state machine with a fake HTTP source (resume from a byte offset, hash
  mismatch deletes, no consent no download, unmetered constraint on the job), under Robolectric.
- **Rust:** session opening and running on the host need ONNX Runtime for Linux; tests use a tiny
  ONNX model built in the test (an identity or matmul graph written as bytes) loaded through
  `load-dynamic` from the host `libonnxruntime.so`, which the check script provides (to be set up in
  the plan; if it cannot run on the host, the run functions are covered on the phone and listed in
  CONSTRAINTS.md with the reason).
- **On the phone:** the spike, then a real download of the three files with consent, the hash
  check, and one MMS and one HTD_16k run through the debug screen.

## Boundaries

- **Always:** consent before any download; SHA-256 before use; unmetered network unless the owner's
  switch allows any (`SPEC-models-mobile.md`, owner, 2026-12-30); app-private
  storage; pinned commit and hashes.
- **Ask first:** a different model or source; another network or download location; shipping
  another ABI; a new dependency.
- **Never:** put the models into the APK or git; download without consent; use a file whose hash
  does not match.

## Success Criteria

1. The spike's numbers for the Pixel 6 are recorded (time, peak memory, foreground and job).
2. Without consent nothing is downloaded; with consent the three files arrive on Wi-Fi, resume
   after an interruption, and are ready only after their SHA-256 matched; a corrupted file is
   deleted and reported.
3. MMS and HTD_16k sessions open from the stored files and run one input each on the phone with the
   expected output shapes.
4. `delete()` frees the space; the state survives a restart.
5. `scripts/check.sh task` green; coverage ≥ 85 % (95 % when this was built; ADR 0010, 0011) for
   Rust and Kotlin.

## Out of Scope (Deferred)

- The consent screen's design (`app-shell`); a debug button stands in.
- Hardware acceleration (NNAPI); model updates; other models (Whisper, Essentia).

## Decisions (owner, 2026-11-29)

1. **Source of the files: option A.** The original authors publish no ONNX (Meta's MMS weights
   are PyTorch only, 1.26 GB, CC BY-NC 4.0; Demucs' repository is archived and has no export), so
   the files come from the PotLyrics conversion `Mes51/potlyrics-align`, pinned to a commit and
   checked by SHA-256: the smallest (441 MB, int8), already run on a phone, licences known (MMS
   CC BY-NC 4.0, Demucs MIT). Risk accepted: if the repository is deleted, new installs cannot
   download until another source is set. Not chosen: converting the original weights ourselves
   and hosting them under the owner's account (B), or preparing that as a fallback now (C).
