<p align="center">
  <img src="docs/images/icon.svg" width="96" alt="Tiggidy Taggidy's icon: a white tag on a violet square" />
</p>

<h1 align="center">
  <code>TIGGIDY://TAGGIDY</code>
</h1>

<p align="center">
  <strong>Synchronised lyrics for every new song. On the phone, without being asked.</strong>
</p>

<p align="center">
  <a href="LICENSE"><img src="docs/badges/facts-license.svg" alt="license: GPL-3.0-or-later" /></a>
  <img src="docs/badges/facts-android.svg" alt="Android 16 or newer" />
  <img src="docs/badges/facts-coverage.svg" alt="test coverage of the Rust core and the Kotlin app" />
  <a href="https://github.com/niklastshiang/tiggidy-taggidy/releases/latest"><img src="docs/badges/facts-version.svg" alt="release" /></a>
  <img src="docs/badges/facts-local.svg" alt="the models run on the phone" />
</p>

<p align="center"><sub>Badges: <a href="scripts/badges.py">scripts/badges.py</a>, rendered with <a href="https://shieldcn.dev">shieldcn</a>.</sub></p>

<p align="center">
  <a href="#-install-the-app"><strong>Install</strong></a> ·
  <a href="#-the-app">The app</a> ·
  <a href="#-warnings-and-limits">Warnings</a> ·
  <a href="#-results">Results</a> ·
  <a href="https://github.com/niklastshiang/tiggidy-taggidy/releases">Releases</a>
</p>

---

## `> WHAT IS THIS`

**Tiggidy Taggidy** is an Android app that notices the songs you download and gives each one
synchronised lyrics, by itself. You copy or download a song into `Music/` or `Download/`; a little
later the song carries its lyrics with a time for every line, in the file and as an `.lrc` file
next to it, and your player shows them as the song plays.

It asks [LRCLIB](https://lrclib.net) first. When LRCLIB has the lyrics with times, they are
written as they are, within seconds. When it has only the plain text, or the song already carries
plain lyrics, the app times the text itself: two open models on the phone listen to the song and
place every line. That takes minutes per song, so it happens while the phone charges.

The app also shows every song against a bar you set: synchronised lyrics, title, artist, album,
year, genre, mood, tempo, cover. **So far it fills in the lyrics only**; the other items are shown
and are the plan (see [`> ROADMAP`](#-roadmap)). What it wrote can be taken back.

---

## `> THE APP`

<p align="center">
  <img src="docs/screenshots/list.png" width="270" alt="The list: the newest songs on top, each with a strip that shows which items of the bar it meets" />
  <img src="docs/screenshots/song.png" width="270" alt="A song: the items of the bar one by one, the synced lyrics, and the file's quality as a traffic light" />
  <img src="docs/screenshots/settings.png" width="270" alt="The settings: which items belong to the bar, the colours, the check interval, the models" />
</p>

<p align="center"><sub><b>The list</b>: new songs on top, what each one still lacks &nbsp;·&nbsp; <b>A song</b>: the bar item by item, in the colours of its cover &nbsp;·&nbsp; <b>Settings</b>: your bar, the colours, the models, the undo data</sub></p>

<p align="center"><sub>The songs are by Josh Woodward (<a href="https://www.joshwoodward.com">joshwoodward.com</a>), <a href="https://creativecommons.org/licenses/by/4.0/">CC BY 4.0</a>.</sub></p>

**How it goes**

1. Start the app and walk through the setup: seven steps, each one permission or setting with the
   reason for it. A step can be skipped and fixed later from the list.
2. In the last step, agree to the download of the two models (441 MB, once), or skip it: then the
   app only uses what LRCLIB has with times.
3. Put the phone on the charger. The app reads your songs once and starts on them; new songs are
   picked up when they arrive and at the check interval you set.
4. Open the app whenever you like: the list shows each song and what it still lacks. **Synchronise
   now** starts a run without the charger, down to 20 % battery.

---

## `> WARNINGS AND LIMITS`

Read this before you install it.

- **The app writes into your music files.** The lyrics go into the file's lyrics field (and a
  `SYLT` frame in MP3), and an `.lrc` file is put next to the song. Every other tag and the cover
  stay as they are; before each write the app keeps a copy of the file, reads the file again
  afterwards and puts the copy back unless the audio is unchanged and the lyrics are the ones it
  meant to write.
- **What the app wrote can be taken back**, per song or the last run as a whole, as long as
  the song has not been changed by another program since. The app keeps only the part of the
  file its write changed; the settings show how much room that takes and can delete it. Keep a
  backup of music you cannot replace all the same.
- **It works on your existing songs too**, not only on new ones, unless you switch "Also work on
  existing songs" off in the settings.
- **Timing done on the phone is not exact.** On 12 test songs, 78 % of the lines started within one
  second of a reference and 84 % within two (see [`> RESULTS`](#-results)). A text that does not
  belong to the recording is left out as a whole.
- **Release 2 was tried on one phone**, a Pixel 6 with GrapheneOS and Android 17: with a handful
  of songs for the timing on the phone and the undo, and with some 730 songs for the list and a
  run of lyrics from LRCLIB. "Synchronise now" without the charger and its stop at 20 % were not
  tried by hand this time (the battery stood near 100 %); the tests cover them.
- **Not supported:** Opus files (skipped), songs longer than 20 minutes (not timed on the phone),
  phones that are not 64-bit ARM, Android 15 and older.
- **The models are for non-commercial use**, see [`> MODELS`](#-models).
- **What leaves the phone:** for each song one or two requests to `lrclib.net` with the song's
  title, artist, album and length, and the model download from Hugging Face. Nothing else, and
  nothing about you.

<details>
<summary><b>Known in release 2</b>: smaller things that are not fixed yet</summary>

- After LRCLIB could not be reached, the song is tried again only at the next run.
- "Delete models" while a download is running can leave the download going.
- Two songs with the same name and different endings in one folder (`Song.mp3`, `Song.flac`) share
  one `.lrc` file.
- A screen may miss one update when two runs end at the same moment; it is right again when the
  app is opened the next time.
- When a write fails and the phone has no room left to put the file back as it was, the song can
  keep the app's write without an undo step for it.
- The app's icon is still the placeholder of the first day.

</details>

---

## `> INSTALL THE APP`

Every [release](https://github.com/niklastshiang/tiggidy-taggidy/releases) has one file,
`tiggidy-taggidy-<release>.apk`, signed with the same key every time.

| What | How much |
|---|---|
| System | Android 16 or newer on a 64-bit ARM phone |
| The app | 42 MB |
| Download on first start | 441 MB for the two models, after you agree; only on a network without a data limit |
| Memory | about 2.8 GB while a song is timed on the phone |
| Time | seconds for a song LRCLIB has with times; 7 to 14 minutes on a Pixel 6 for one timed on the phone |

**With [Obtainium](https://obtainium.imranr.dev)** (recommended, it also brings the updates): add
the app with the address `https://github.com/niklastshiang/tiggidy-taggidy`.

**By hand:** download the APK from the newest release and open it; Android asks once whether your
browser or file manager may install apps.

The setup then asks for what the app needs, one thing per step: access to your music, the
location stored in media files (Android puts this under "Photos and videos" and wants it before
an app may change media files without a question each time), the right to change media files
without asking, notifications (for the progress while songs are timed), unrestricted
battery use, and the model download. On GrapheneOS it also asks for the Network permission.

**Removing it:** uninstall the app as any other; its models and its data go with it. The lyrics it
wrote stay in your songs.

---

## `> RESULTS`

**How well the phone times a text.** 12 songs (pop, rap, hard dance; 687 lines) whose LRCLIB entry
has times, timed again from the plain text and compared line by line:

| | Within 1 s | Within 2 s |
|---|---|---|
| All 12 songs | 78 % | 84 % |

One of the 12 pulls the figure down, and there the reference is the one that is off: its LRCLIB
times run up to 5 s late against the recording. For such songs the settings have a switch, off by
default, that checks LRCLIB's times against the audio on the phone and replaces them only when
they are clearly off.

**What it costs on a Pixel 6**, measured with real songs: 7 to 14 minutes per song of three to
five minutes, a peak of 2.8 GB of memory, the battery up to 38 °C. That is why songs are timed
only while the phone charges, one at a time, in a service that shows a notification and can be
cancelled there or in the app.

The measurements and how they were made: [`spikes/alignment-quality/RESULTS.md`](spikes/alignment-quality/RESULTS.md),
[`spikes/alignment-phone/RESULTS.md`](spikes/alignment-phone/RESULTS.md), [`SPEC-lyrics.md`](SPEC-lyrics.md).

---

## `> HOW IT WORKS`

```
  new song ──► noticed ──► LRCLIB ──┬─ lyrics with times ───────────────────────► written
  (Music/,     (background  lookup  │
   Download/)   job)                ├─ plain text ──► timed on the phone ───────► written
                                    │                (while charging)
                                    │                 Demucs: vocals ─┐
                                    │                 MMS on vocals ──┼─ agree?
                                    │                 MMS on the mix ─┘
                                    └─ nothing ─────► asked again later
```

- **Noticing.** A background job wakes when the media index changes and at the check interval,
  on a network without a data limit. It finds the songs in `Music/` and `Download/` that are new
  or changed.
- **Timing on the phone.** The text is aligned with the audio twice with
  [MMS](https://github.com/facebookresearch/fairseq/tree/main/examples/mms): once on the vocals
  that [Demucs](https://github.com/adefossez/demucs) separates, once on the plain mix. Every line
  gets the start from the vocals; the share of lines on which both passes agree says whether the
  text belongs to the song at all.
- **Writing.** A copy first, then the write, then the file is read again and compared. A write
  that was cut off is repaired from the copy at the next start.
- **The parts.** The interface is Kotlin with Jetpack Compose (`app/`). Tags, decoding, the
  alignment and the model runs are a Rust core (`core/`), bound with UniFFI; the models run on
  ONNX Runtime, whose telemetry is switched off.

The modules and their order are in [`CAPABILITY-MAP.md`](CAPABILITY-MAP.md), each module's rules in
its `SPEC-<module>.md`, the decisions in [`docs/adr/`](docs/adr/).

---

## `> MODELS`

Tiggidy Taggidy ships no model. It downloads two files once, after you agree, from a fixed commit
of a public conversion and checks each against a stored SHA-256.

| Model | For | Size | Licence |
|---|---|---|---|
| [MMS forced aligner](https://github.com/facebookresearch/fairseq/tree/main/examples/mms) (Meta) | placing each line in the audio | 356 MB | CC BY-NC 4.0 |
| [htdemucs](https://github.com/adefossez/demucs) (Meta) | separating the vocals | 85 MB | code MIT; weights not clear, possibly non-commercial |

Both as ONNX files from [`Mes51/potlyrics-align`](https://huggingface.co/Mes51/potlyrics-align) on
Hugging Face. The app names the licences before the download. Read on 2026-12-03.

---

## `> ROADMAP`

**Next**

- [ ] Covers and the basic tags: from MusicBrainz and the Cover Art Archive, a fingerprint with
  an AcoustID key of your own, a cover chosen by hand (release 3)
- [ ] Subgenre and mood from models on the phone
- [ ] Tempo
- [ ] Warnings for damaged files and upscaled transcodes
- [ ] Opus
- [ ] F-Droid

**Done**

- [x] **Release 2:** undo, per song or for the last run; a louder look (Material 3 Expressive),
  a song shown in the colours of its cover
- [x] **Release 1:** synchronised lyrics for new songs, without being asked, on the phone

---

## `> BUILD IT YOURSELF`

Linux, with the toolchain from [`CLAUDE.md`](CLAUDE.md) (*Toolchain*): JDK 21, the Android SDK
(platform 37.1, build tools 36.0.0, NDK r30), Rust 1.100.1 through rustup, cargo-llvm-cov and
cargo-deny.

```console
git clone https://github.com/niklastshiang/tiggidy-taggidy.git
cd tiggidy-taggidy/
git config core.hooksPath .githooks   # once per clone: checks before every commit
scripts/check.sh task                 # lint, format, floor guard, tests, coverage
scripts/run.sh                        # build, install on a phone over USB, start
```

Without a phone: `./gradlew -Ptiggidy.emulator=true :app:assembleDebug` adds x86_64 for an Android
17 emulator.

---

## `> ORIGIN`

<p align="center">
  <img src="docs/badges/origin-built-with.svg" alt="built with Claude Code" />
  <img src="docs/badges/origin-code.svg" alt="code: 100% AI" />
  <img src="docs/badges/origin-decisions.svg" alt="decisions: 100% human" />
  <img src="docs/badges/origin-ai-cost.svg" alt="AI cost at API prices" />
  <img src="docs/badges/origin-tokens.svg" alt="tokens used" />
</p>

The code of this project comes from an AI: Claude (Anthropic) programmed, tested and documented
it in Claude Code.

The project owner provides the goal and the songs, makes every decision and tries each release on
the phone.

<details>
<summary><b>How the code is kept honest</b>: four rules the repository enforces</summary>

- **Intent and specification first, then code.** What a module does is set out in its
  `SPEC-<module>.md`, the plan in [`tasks/`](tasks/). Decisions are recorded in
  [`docs/adr/`](docs/adr/).
- **Tests first** and a minimum line coverage of 85 %, for the Rust core and the Kotlin app
  each; a mutation run shows what the core's tests check.
- **A floor guard checks every diff.** It triggers when checks are silenced, tests are skipped or
  limits are lowered. Such a commit is blocked, see [`CONSTRAINTS.md`](CONSTRAINTS.md).
- **Measure on the phone.** What a song costs and how exact the timing is was measured in spikes
  before it was built ([`spikes/`](spikes/)), and every module ends with a check on the owner's
  phone, recorded in [`tasks/todo.md`](tasks/todo.md). Before the release a reviewer with no
  knowledge of the session read the code; what it found is fixed or listed above.

</details>

<details>
<summary><b>What the AI cost</b>: about 465 USD at API prices for releases 1 and 2 (about 155 for release 2)</summary>

Claude Code logs the tokens of every response;
[`scripts/ai_usage.py`](scripts/ai_usage.py) sums them and prices them with Anthropic's
[API prices](https://platform.claude.com/docs/en/about-claude/pricing). Every computer that works
on the project records its days in [`docs/usage/`](docs/usage/), and the table adds them up. On a
subscription the real cost differs; this is what the same work would cost on the API.

| Device | Days | Active time | Responses | Tokens | Cost (API, USD) |
|---|---|---:|---:|---:|---:|
| linux | 2026-11-28 to 2026-12-05 | 30.7 h | 4,727 | 1,011 M | 414.43 |
| windows | 2026-11-30 to 2026-12-03 | 8.2 h | 637 | 152 M | 50.50 |
| **Total** | | 38.9 h | 5,364 | 1,163 M | 464.93 |

</details>

---

## `> MORE DETAILS`

<details>
<summary><b>Repository layout</b>: where what is</summary>

```
tiggidy-taggidy/
├── app/                 # the Android app (Kotlin, Compose): library, pipeline, shell, models
├── core/                # the Rust core: audio, tags, lyrics, models, quality, pipeline
├── CAPABILITY-MAP.md    # the modules; SPEC-<module>.md next to it, one per module
├── CONSTRAINTS.md       # the quality bar and its floor
├── docs/                # intent, evaluation, adr/, drawings/, lessons, usage/, release checklist
├── scripts/             # check.sh, floor_guard.py, run.sh, ai_usage.py, badges.py
├── spikes/              # eight finished experiments with their results
└── tasks/               # plans and the task list with every phone check
```

</details>

---

## `> LICENSE`

**The code of Tiggidy Taggidy** is under the
[**GNU General Public License, version 3 or later**](LICENSE) (GPL-3.0-or-later). You may use,
study, change and share it; whoever passes on a changed version must pass it on under the same
licence, with its source code. Copyright © 2026 Niklas Tshiang Tshiananga.

**The models** are not affected by this. The app downloads them only when you agree; they are not
in the repository and come with their own licences, see [`> MODELS`](#-models). MMS is for
non-commercial use only, and for the Demucs weights that is not clear: whoever downloads them is
bound by those terms.

**The libraries** built into the app keep their own licences; the checks let no Rust library in
whose licence does not fit the GPL. The app lists them all with their licence texts under
*Settings > About > Licences*, without a network. [`rusty-chromaprint`](https://github.com/darksv/rusty-chromaprint),
which makes the fingerprints for AcoustID, publishes no licence text: it is under MIT, as declared
in its `Cargo.toml`.

**The lyrics** come from [LRCLIB](https://lrclib.net) and belong to their authors.

---

<p align="center">
  <a href="https://github.com/niklastshiang/tiggidy-taggidy/releases">Releases</a> ·
  <a href="https://github.com/niklastshiang/tiggidy-taggidy/issues">Report a bug</a>
</p>
