<h1 align="center">Tiggidy-Taggidy</h1>

<p align="center">An Android app that finishes the tags of the songs you download, on the phone, without being asked.</p>

<p align="center"><a href="LICENSE">GPL-3.0-or-later</a> · Android 13 or newer · release 0 (Day 1)</p>

---

## What this is

New songs often arrive half-tagged: no synchronised lyrics, a vague genre, no mood, a small cover.
Tiggidy-Taggidy is meant to notice such songs on the phone and fix them by itself. Its core is
synchronised lyrics. When none can be found, it fetches the plain text and aligns it with the song
using a model that runs on the phone, so every line gets a timestamp. It also adds moods, a
precise subgenre ("Hardstyle", not "Electronic"), the basic tags and a good cover.

**Status: Day 1.** The decisions are made and the scaffold stands. The app only shows that it and
its Rust core run. There is nothing to install yet.

---

## Warnings and limits

- The models it will use have their own licences, and several are non-commercial (MMS: CC BY-NC
  4.0; the Essentia models for genre and mood: CC BY-NC-SA 4.0; Demucs: unclear). They are not
  part of the code and are never stored in this repository.
- Measured in a spike on 12 songs, about 8–10 % of aligned lines land more than 3 seconds off
  (`spikes/alignment-quality/RESULTS.md`).

---

## How it works

- **Interface:** Kotlin with Jetpack Compose and Material 3 (`app/`).
- **Core:** Rust (`core/`), bound to Kotlin with UniFFI: tags, decoding, the service clients, the
  alignment logic and the model runs (ONNX Runtime).
- **Distribution:** signed releases on GitHub, updated through Obtainium; F-Droid later.

The decisions and their reasons are in [`docs/adr/`](docs/adr/).

---

## Build it yourself

Linux, with the toolchain from [`CLAUDE.md`](CLAUDE.md) (*Toolchain*): JDK 21, the Android SDK
(platform 37.1, build tools 36.0.0, NDK r30), Rust 1.100.1 through rustup, cargo-llvm-cov and
cargo-deny.

```sh
git config core.hooksPath .githooks   # once per clone: checks before every commit
scripts/check.sh task                 # lint, format, floor guard, tests, coverage
scripts/run.sh                        # build, install on a phone over USB, start
```

---

## How it is made

Claude (Claude Code) writes the code; the owner makes every decision. The guardrails are an
intent and a spec before code, tests with a coverage floor of 95 %, a guard against weakened checks
([`CONSTRAINTS.md`](CONSTRAINTS.md)), and decisions recorded as ADRs. AI usage is recorded per
device in `docs/usage/`.

---

## Repository layout

```
app/        Android app (Kotlin, Compose)
core/       Rust core
docs/       intent, evaluation, ADRs, lessons, usage
scripts/    checks, floor guard, run, AI usage
spikes/     the two Day 1 experiments (timing on the phone, alignment accuracy)
```

---

## Licence

The app and everything this project creates are under the
[GNU General Public License, version 3 or later](LICENSE). Third-party libraries and models keep
their own licences.
