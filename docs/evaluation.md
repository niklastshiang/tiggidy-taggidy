# Evaluation

Written on 2026-11-28 for the intent in `docs/intent/tiggidy-taggidy.md`. It answers one main
question and gives a recommendation per topic.

**How to read it.** Four research agents read the web on 2026-11-28; every source is listed at
the end. Their findings were cross-checked against each other. The licence claims about MMS,
Whisper and Demucs were checked a second time at the primary source. Nothing else was verified
independently. *Estimate* marks a judgement, not a measurement. *Not confirmed* means no source
was found; it does not mean the thing does not exist.

## The short version

1. **The project is worth building.** No open-source Android app was found that creates
   synchronised lyrics with a model on the device, or that tags new songs on its own. The
   closest one, Metadator, is a manual tag editor.
2. **Phone or PC is still open, and only a measurement can close it.** No published timing
   exists for these models on an Android phone. For the accurate chain the estimate is 2 to 5
   minutes per song on a flagship phone and 6 to 20 minutes on a mid-range phone. For the light
   chain it is 1 to 3 minutes. A spike of one to two days replaces the estimate with numbers.
3. **Rust can carry almost everything below the interface:** tags, decoding, fingerprints, the
   service clients, the alignment logic and the model runs. Android itself forces a Kotlin
   layer for finding files, asking for write access and running in the background.
4. **The interface is the one real conflict.** Material 3 Expressive is official and mostly
   stable in Jetpack Compose. Flutter has only pieces of it. The owner has to choose between the
   look he wants now and one code base for a later desktop version.
5. **Mood is the weakest feature.** There is no free database to look moods up in, and the
   available models are mediocre.

## The main question: do the models run on a phone?

**Answer today: probably yes as a background job, not confirmed.**

What supports it:

- PotLyrics, a desktop app, runs vocal separation (htdemucs, 8-bit) and a CTC aligner (MMS,
  8-bit) as ONNX models on a CPU. It needs about 100 to 130 seconds for a 4-minute song with
  8 threads. Its page does not name the hardware.
- A wav2vec2 base model (95 million parameters) ran at about real time on a Raspberry Pi 4.
  The MMS aligner is three times that size.

What is missing: any measurement of Demucs or a wav2vec2-class aligner on a phone, and any
figure for memory use. Android 17 also introduces per-app memory limits whose numbers were not
found.

| Chain | Flagship phone | Mid-range phone |
|---|---|---|
| Separation, then CTC alignment | 2–5 min | 6–20 min |
| Whisper tiny or base, then matching lines | 1–3 min | 3–8 min |

All four cells are estimates. Each is the PotLyrics figure times a factor of 2 to 4 for a
phone's CPU, its heat throttling and its mix of fast and slow cores. They can be off by a
factor of 2 to 3.

The app works in the background while the phone charges, so even 15 minutes per song would be
acceptable for a handful of new songs a day. The limit that matters is Android's: a foreground
service of type `mediaProcessing` may run 6 hours in 24.

### The spike that settles it

One to two days, no product code, nothing shipped:

1. Take the ready-made ONNX models from PotLyrics (htdemucs and MMS) as a measuring probe.
2. Build a small Rust binary that loads them through ONNX Runtime and processes a 4-minute
   song in 10-second windows. Run it on the owner's phone, first on the CPU with XNNPACK, then
   with NNAPI.
3. Measure seconds per model, peak memory, and the time of the third run in a row (heat).
4. Do the same with Whisper tiny and base through sherpa-onnx.
5. Check the quality on about ten songs that already have synchronised lyrics on LRCLIB: hide
   the timestamps, align the plain text, compare. Report the median error and the share of
   lines within half a second, with and without separation.
6. Decide: under 5 minutes on the owner's phone means phone. Over 15 minutes means PC app.

The spike also answers two open stack questions for free: whether the `ort` crate's Android
binaries work, and how much NNAPI helps.

## Recommendation per topic

### 1. Synchronised lyrics

**Sources.** Use LRCLIB first. It needs no key, returns plain and synchronised lyrics, and
looks a song up by title, artist and duration. Its server is MIT-licensed and can be
self-hosted. Limits are about 90 requests a minute with a User-Agent. Lyrics the app aligns
itself can be published back to LRCLIB, which would let other users benefit.

The legal status of LRCLIB's lyrics data is not documented anywhere that was found. That is a
risk the project shares with every player that uses it.

Avoid the sources many open-source players bundle: unofficial Musixmatch, KuGou, Paxsenix,
Spotify wrappers. They rest on reverse-engineered or aggregating APIs of commercial services.

**Alignment.** Build two stages and let the spike decide which becomes the default:

| Stage | How | Licence of the weights | Evidence for singing |
|---|---|---|---|
| Light | Whisper tiny or base transcribes; the app matches each known line to the recognised text and leaves uncertain lines without a timestamp | MIT | None found. The Python tool lyric-align works this way. |
| Accurate | Demucs isolates the vocals; a CTC aligner (MMS) places the text | MMS: CC BY-NC 4.0. Demucs: "not clear" according to its repository | One song in PotLyrics: median 67 ms. Research with Demucs on the Jamendo set: mean 0.31 s, median 0.05 s, 93 % correct. |

The owner accepted both non-commercial licences on 2026-11-28. No free multilingual aligner
that is ready to use was found; the free XLS-R model would need training first.

Line timestamps are much easier to get right than word timestamps. A mean error of 0.3 seconds
does not hurt. A single line placed in the wrong verse does, because an aligner always returns
an answer. The app therefore needs a confidence check and must be able to say "not sure" for a
line.

**Storage.** Write an `.lrc` file next to the song, and additionally a `SYLT` frame into MP3
files. Players confirmed to read these: Gramophone, Namida, Medoly. Whether players read
synchronised lyrics from Vorbis comments or MP4 tags was not confirmed. Android's own media
index does not expose embedded lyrics.

### 2. Recognising the song and the basic tags

Chromaprint fingerprint, then AcoustID, then MusicBrainz; a text search on MusicBrainz from
the file name and existing tags as the fallback.

- MusicBrainz: core data is CC0, one request per second, a User-Agent with contact is
  mandatory.
- AcoustID: free for non-commercial use, needs an application key. **From 2027-01-01 every
  lookup also needs a key that each user obtains personally**, according to its web service
  page. For the owner that is one sign-up. For other users it is a hurdle, so the text search
  must work without it.
- Chromaprint counts as LGPL 2.1 as a whole and must be built with KissFFT, not FFTW3. A pure
  Rust port exists (`rusty-chromaprint`), but it is two years old and its compatibility with
  the original is not confirmed.

### 3. Precise genre

Look it up first, listen second.

1. **MusicBrainz genres.** The list contains "hardstyle", "euphoric hardstyle", "frenchcore"
   and "gabber". They are user tags, so coverage per song is uneven and was not measured.
2. **A model as the fallback and as a second opinion:** the Essentia head with 400 Discogs
   styles on the Discogs-EffNet backbone. `Electronic---Hardstyle` is one of its classes. The
   backbone is an 18 MB ONNX file, small enough for a phone *(estimate; no phone timing
   found)*. Its published scores suggest it often misses individual styles, so its answer
   should be shown as a suggestion when it stands alone.

All Essentia models are CC BY-NC-SA 4.0. That is the same kind of licence as MMS; the owner's
decision on MMS was not asked for these models explicitly (see *Decisions*). Only the models
are needed, not the Essentia library, which is AGPL. The audio preparation that feeds the
model would have to be rebuilt in Rust to match Essentia's exactly; that is this document's
own inference and a risk to test early.

Discogs and Last.fm have the finest genre tags, but Last.fm allows only non-commercial use by
contract and the Discogs terms could not be read (the pages refused access).

### 4. Mood

No free database for moods exists: AcousticBrainz was shut down in 2022, and MusicBrainz has
no mood field. That leaves models, all from Essentia and all CC BY-NC-SA:

| Model | Output | Quality |
|---|---|---|
| Valence and arousal (DEAM) | Two numbers, from which four quadrants follow: happy, angry, sad, calm | Usable for a coarse mood |
| Mood and theme (MTG-Jamendo), 56 classes | Words such as "energetic", "dark", "melancholic" | Weak. Some classes are themes ("christmas", "corporate"), not moods |
| Binary mood heads (happy, sad, aggressive, relaxed, party) | Yes or no per mood | Figures not read |

Recommendation: start with valence and arousal plus the binary heads, and treat the 56-class
model as an experiment. The mood head runs on the same backbone as the genre model, so the
expensive part is computed once for both.

Tags: `TMOO` in ID3v2.4, `MOOD` in Vorbis comments. The Vorbis and MP4 names are convention,
not confirmed by a standard.

### 5. Quality check

Mornye's "audio quality label" turned out to be a display of metadata only: format, bit
depth, sample rate and bitrate, with "Hi-Res" from 24 bit and "Lossless" below. It does not
analyse the audio.

Tiggidy Taggidy should do three things, all as warnings:

1. **Metadata**, as Mornye does, against thresholds the owner sets.
2. **Damage:** decode the whole file and check FLAC's built-in checksum.
3. **Upscaled transcodes:** find the frequency where the spectrum cuts off. Below about 16 kHz
   in a lossless file is a strong suspicion; 16 to 20 kHz is a hint.

No tool does the third reliably. Loud remasters and old recordings trigger false alarms, and a
good transcode from a high bitrate cannot be detected at all. The app can say "suspicious",
never "fake". Building the heuristic in Rust is simple; no existing library is worth adopting.

### 6. Cover

Cover Art Archive, at 1200 pixels: no key, tied to the MusicBrainz release that step 2 already
found. It will not have a cover for every song.

The usual second sources are not clean. Apple's terms allow covers only to promote its store.
Deezer's terms on covers were not found. Discogs images are restricted. Metadator uses Deezer
anyway.

Keep embedded covers near 1000 pixels and under about 1 MB; large pictures cause trouble in
Ogg files and on hardware players.

### 7. Finding new songs and writing to them on Android

Current Android is 17 (API 37). The workable route for an app outside Google Play:

- **Notice new songs:** a WorkManager job triggered by changes in the media index, with the
  conditions "charging" and "unmetered network". Long runs go into a foreground service of
  type `mediaProcessing`.
- **Write tags:** through the media index with `createWriteRequest`, which shows a system
  dialog per batch. With the `MANAGE_MEDIA` permission, which the user grants once in the
  settings, the dialog disappears. That is what makes "without being asked" possible.
- **Write `.lrc` files:** one-time access to the music folder through the system's folder
  picker.
- **Avoid** `MANAGE_EXTERNAL_STORAGE`. Metadator shows the media-index route works without it.

Whether the folder picker can still grant the `Download` folder was not confirmed, and it
matters if songs land there. Battery savers of some phone makers can stop background jobs;
this was not examined.

### 8. Stack

**Rust core.** This part of the owner's wish holds without reservation:

| Job | Crate | Note |
|---|---|---|
| Tags | `lofty` (MIT or Apache 2.0), active | Covers MP3, FLAC, Ogg, Opus, MP4. Has a type for `SYLT` but does not parse it by default; needs a prototype. |
| Decoding | `symphonia` (MPL 2.0) | |
| Models | `ort` (ONNX Runtime) or the `sherpa-onnx` crate | `ort` is still a release candidate, and its Android binaries are not confirmed. Pure Rust runtimes (tract, candle, burn) have no evidence for these models. |
| Fingerprint | Chromaprint through its C library, or `rusty-chromaprint` after a test | |
| Clients, matching, LRC, cut-off heuristic | plain Rust | Testable without a screen or a phone |

Rust never needs a file path: Kotlin opens the file and hands over a file descriptor.

**What must stay Kotlin:** queries to the media index, the write-permission dialog, the folder
picker, WorkManager, the foreground service and its notification. Mornye, the owner's model,
has a substantial Kotlin layer for the same reasons. On Android it connects Rust through
UniFFI and a method channel, not through `flutter_rust_bridge`.

**Interface: the conflict.**

| | Kotlin and Jetpack Compose | Flutter |
|---|---|---|
| Material 3 Expressive | Official. Material3 1.5.0, stable since 2026-11-18, has most components; the loading indicator and shape morphing are still experimental. | Official pieces only (icon button, elevated button, motion). The rest comes from a community package by a single unverified uploader, or is built by hand. |
| Android plumbing | Direct | Through a Kotlin bridge either way |
| Later desktop version | A second interface | The same interface |
| F-Droid build | Standard | Allowed, but no accepted app combining Flutter and Rust was found |

The owner's principle *More than one OS* asks for Flutter as soon as a second system is
targeted. With Android as the only target it does not apply yet.

Recommendation: decide after the spike, because the spike says whether a desktop version is a
real prospect.

- If the phone carries the models and Android stays the target: **Compose on a Rust core.**
  It delivers the look the owner asked for, today, with the least friction.
- If it becomes a PC app, or the owner wants desktop for certain: **Flutter on the same Rust
  core**, as the principle says, accepting a partly hand-built Expressive look.

Either way the Rust core is written first and is the larger part, so little is lost by
waiting.

### 9. Distribution

| Channel | Fits? |
|---|---|
| GitHub Releases with Obtainium | Works from day one. The owner signs. |
| IzzyOnDroid | **Ruled out** (found later on 2026-11-28): its inclusion policy rejects apps whose code was written wholly or partly by generative AI. Source: <https://izzyondroid.org/docs/general/AppInclusionPolicy/> |
| F-Droid main repository | Possible later. Requires a build from source that F-Droid can repeat. |
| Accrescent | Allow-listed developers only. |

Three things make the F-Droid main repository uncertain: prebuilt ONNX Runtime binaries inside
a Rust build (no official statement and no example found), the non-commercial model licences
(anti-feature *NonFreeAssets*), and models downloaded at first start (an app on IzzyOnDroid
carries *NonFreeNet* for loading models from Hugging Face). None of these blocks IzzyOnDroid
or GitHub Releases.

The models are too large for a 30 MB APK, so they will be downloaded on first start.

F-Droid's interim policy neither forbids nor requires labelling AI-generated code.

Google's developer verification started on 2026-09-30 in four countries and is announced
worldwide for 2027. It currently applies to participating stores, and F-Droid is not one of
them. What it will mean for apps installed from F-Droid or a download is open.

### 10. Existing projects

| Project | What to take |
|---|---|
| Metadator (Kotlin, Compose, AGPL 3.0) | The proof that writing through the media index works; its backup-before-write idea. Copying code would make the app AGPL. It could also be the manual editor the app hands a song to. |
| Mornye (Flutter, Rust, LGPL 3.0) | The architecture: Rust backend, thin Kotlin bridges. Its quality label as a display. |
| LRCGET (Rust, MIT) | An LRCLIB client in Rust to learn from. |
| beets, Picard, OneTagger | Logic only: beets' genre tree and whitelist, Picard's matching. Python or GPL, not for direct reuse. |
| lyric-align (Python, MIT) | The method for the light alignment stage. |
| Stickler | No shared code: Python on the desktop. Shared experience: Demucs, model licences, and comparing model chains against reference data, which is what the spike does. |

## Decisions for the owner

1. **Run the spike?** Recommended, before anything else.
2. **Interface:** Compose or Flutter. Recommended: decide after the spike.
3. **Essentia models for genre and mood:** accept CC BY-NC-SA, as with MMS and Demucs?
   Without them there is no mood at all and genre only where MusicBrainz has it.
4. **AcoustID:** accept that each user needs a personal key from 2027, with text search as the
   fallback?
5. **Cover sources:** Cover Art Archive only, or also Deezer despite unclear terms?
6. **First channel:** GitHub Releases, then IzzyOnDroid. F-Droid main later, if at all?
7. **Write access:** ask for `MANAGE_MEDIA` once, so that tagging runs without dialogs?
8. **Publish aligned lyrics back to LRCLIB?**

## What was not examined

- Timing and memory of any model on a phone (the spike).
- Lighter vocal separators than Demucs.
- Whether word timestamps from Whisper are good enough for singing.
- How long F-Droid takes to accept an app, and a working recipe for Rust with Flutter there.
- The terms of Discogs, Last.fm and Deezer at the source; the pages refused access.
- Which lyrics formats Auxio, Poweramp and Symphony read.
- The catalogues of F-Droid and IzzyOnDroid for similar apps; only web searches were run.

## Sources

All read on 2026-11-28.

**Lyrics and alignment**

- <https://lrclib.net/docs.md>, <https://github.com/tranxuanthang/lrclib>,
  <https://github.com/tranxuanthang/lrcget>
- <https://huggingface.co/Mes51/potlyrics-align>
- <https://docs.pytorch.org/audio/stable/generated/torchaudio.pipelines.MMS_FA.html>,
  <https://huggingface.co/facebook/mms-300m>,
  <https://huggingface.co/MahmoudAshraf/mms-300m-1130-forced-aligner>
- <https://github.com/openai/whisper>, <https://huggingface.co/facebook/wav2vec2-xls-r-300m>
- <https://github.com/adefossez/demucs>, <https://github.com/facebookresearch/demucs>,
  <https://huggingface.co/StemSplitio/htdemucs-onnx>
- <https://arxiv.org/pdf/2102.09202>, <https://arxiv.org/abs/2306.07744>,
  <https://arxiv.org/pdf/2202.05993>
- <https://github.com/m-bain/whisperX>, <https://github.com/jianfch/stable-ts>,
  <https://pypi.org/project/lyric-align/>
- <https://github.com/k2-fsa/sherpa-onnx>, <https://github.com/pykeio/ort>,
  <https://onnxruntime.ai/docs/execution-providers/NNAPI-ExecutionProvider.html>
- <https://github.com/sonos/tract>, <https://github.com/huggingface/candle>,
  <https://github.com/tracel-ai/burn>, <https://github.com/tazz4843/whisper-rs>
- <https://context7.com/foedusprogramme/gramophone>,
  <https://www.mintlify.com/namidaco/namida/playback/lyrics>,
  <https://issuetracker.google.com/issues/70259031>

**Recognition, genre, mood, quality, cover**

- <https://musicbrainz.org/doc/MusicBrainz_API/Rate_Limiting>,
  <https://musicbrainz.org/doc/About/Data_License>, <https://musicbrainz.org/genres>,
  <https://musicbrainz.org/doc/Cover_Art_Archive/API>
- <https://acoustid.org/webservice>,
  <https://github.com/acoustid/chromaprint/blob/master/LICENSE.md>,
  <https://docs.rs/crate/rusty-chromaprint/latest>
- <https://essentia.upf.edu/models.html>,
  <https://essentia.upf.edu/models/classification-heads/genre_discogs400/genre_discogs400-discogs-effnet-1.json>,
  <https://essentia.upf.edu/models/classification-heads/mtg_jamendo_moodtheme/mtg_jamendo_moodtheme-discogs-effnet-1.json>,
  <https://essentia.upf.edu/models/classification-heads/deam/deam-msd-musicnn-2.json>,
  <https://github.com/MTG/essentia>
- <https://community.metabrainz.org/t/acousticbrainz-making-a-hard-decision-to-end-the-project/572828>
- <https://www.last.fm/api/tos>, <https://beets.readthedocs.io/en/stable/plugins/lastgenre.html>
- <https://github.com/mornyeapp/Mornye/blob/main/lib/utils/audio_quality_badge_policy.dart>
- <https://guillain-rdcde.github.io/FLAC_Detective/technical-details.html>,
  <https://arxiv.org/html/2407.21545v1>
- <https://performance-partners.apple.com/search-api>, <https://developers.deezer.com/guidelines>
- <https://wiki.xiph.org/VorbisComment>, <https://jampal.sourceforge.net/frames.html>

**Android, interface, distribution**

- <https://developer.android.com/jetpack/androidx/releases/compose-material3>
- <https://github.com/flutter/flutter/issues/168813>,
  <https://flutter.dev/blog/whats-new-in-flutter-3-47>,
  <https://pub.dev/packages/material_ui/changelog>,
  <https://pub.dev/packages/material_3_expressive>
- <https://github.com/mornyeapp/Mornye>,
  <https://raw.githubusercontent.com/mornyeapp/Mornye/main/CONTRIBUTING.md>,
  <https://github.com/fzyzcjy/flutter_rust_bridge>
- <https://developer.android.com/about/versions/17/behavior-changes-all>,
  <https://developer.android.com/develop/background-work/services/fgs/timeout>,
  <https://developer.android.com/develop/background-work/services/fgs/service-types>,
  <https://developer.android.com/reference/androidx/work/Constraints.Builder>,
  <https://developer.android.com/training/data-storage/shared/media>
- <https://github.com/Serial-ATA/lofty-rs>, <https://github.com/pdeljanov/Symphonia>,
  <https://github.com/taglib/taglib>
- <https://f-droid.org/docs/Inclusion_Policy/>, <https://f-droid.org/docs/Anti-Features/>,
  <https://f-droid.org/docs/Reproducible_Builds/>, <https://gitlab.com/fdroid/admin/-/issues/699>
- <https://izzyondroid.org/docs/general/AppInclusionPolicy/>,
  <https://github.com/ImranR98/Obtainium>,
  <https://accrescent.app/docs/guide/publish/requirements.html>
- <https://developer.android.com/developer-verification>,
  <https://f-droid.org/en/2026/02/24/open-letter-opposing-developer-verification.html>
- <https://github.com/BobbyESP/Metadator>
