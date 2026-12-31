# Spec: lyrics — V1

Status: approved by the owner on 2026-11-29 (decisions 1–3: option a); built, checked on the
owner's Pixel 6 and accepted by the owner on 2026-11-29.

Module `lyrics` from `CAPABILITY-MAP.md`. Rust (lookup choice, text, separation, alignment) and
Kotlin (the HTTP request to LRCLIB). Depends on `audio` and `models`; `pipeline` uses it.

## Objective

`lyrics` gives a song synchronised lyrics. It asks LRCLIB first. When LRCLIB has only plain text,
or the song carries plain lyrics of its own, `lyrics` aligns the text with the audio on the phone
and gives every line a start time, or no start time when it is not sure. A wrong line in the wrong
verse is worse than a missing timestamp (`docs/evaluation.md`, section 1).

### What the data says (spike `alignment-quality`, re-read 2026-11-29)

The spike's predictions in `spikes/alignment-quality/work/preds/` were read again for this spec, on
the 11 songs with a usable reference (602 lines; Run This Town left out, its LRCLIB file is shifted).

- **The MMS confidence cannot decide when Demucs is needed.** Its mean per song does not separate
  the four hard-dance songs (where Demucs helps) from the rest: One Tribe 0.57, Shape of You 0.24,
  God Save The Rave 0.21. Assumption 2's "Demucs only when the first pass looks unsure" has no
  measured rule.
- **Agreement between two passes finds the gross errors.** When the pass on the mix (B) and the pass
  on the separated vocals (A) place a line more than 1 s apart, that line is flagged:

  | Rule | Lines without a timestamp | >3 s off, among timed lines | >3 s errors caught |
  |---|---|---|---|
  | A alone (every line timed) | 0 % | 7.6 % | — |
  | A, flag when A and B differ > 0.5 s | 19.3 % | 0.6 % | 93 % |
  | **A, flag when A and B differ > 1 s** | **16.4 %** | **1.2 %** | **87 %** |
  | A, flag when A and B differ > 2 s | 12.6 % | 2.5 % | 72 % |

  The share of flagged lines is highest where alignment is hard (hard dance 20–41 %, Tilidin 0 %,
  Willst du 3 %). The thresholds were read on the same 11 songs they are judged on; there is no
  held-out set. The spike ran Demucs in PyTorch (32-bit), not the 8-bit ONNX file the app uses.
- **The spike's MMS times drift by 20 ms per 10 s piece.** A 10 s piece gives 499 frames, not 500,
  and the spike multiplied the concatenated frame index by 20 ms. The pooled median error barely
  moves when corrected (0.33 → 0.32 s). This module maps frame `f` of piece `p` to
  `p × 10 s + f × 20 ms`.

### What it provides

```rust
/// Kotlin fetches, Rust chooses (decision 2).
pub fn choose_lrclib(get_body: Option<String>, search_body: Option<String>, duration_ms: u64)
    -> Found;
pub enum Found { Synced(Vec<TimedLine>), Plain(String), Instrumental, NotFound }

/// Decodes the song (`audio`), runs both passes (`models`) and aligns `text`.
pub fn align_lyrics(fd: i32, hint: Option<String>, text: String, models_dir: String,
                    progress: Arc<dyn Progress>, cancel: Arc<CancelToken>)
    -> Result<Aligned, LyricsError>;
pub struct Aligned { pub lines: Vec<AlignedLine>, pub agreement: f32 }  // `timed_share` until 2026-12-02
pub struct AlignedLine { pub text: String, pub start_ms: Option<u32>, pub confidence: f64 }
pub trait Progress { fn step(&self, done: u32, total: u32); }   // UniFFI callback interface
pub enum LyricsError { Audio(String), Model(String), NoText, LowConfidence, LowAgreement, Cancelled, TooLong }
```

`TimedLine` is `tags`' type; `Aligned` turns into it one to one (`text`, `start_ms`). Kotlin gets a
small `LrclibClient` (`HttpURLConnection`, as `HttpModelSource`) behind an interface, so the
request rules are tested with a fake.

### Rules (tested)

- **Where the text comes from, in order:** (1) LRCLIB's synced lyrics, used as they are
  but for credits and adverts (since release 4, SPEC-lyrics-cleanup 8);
  (2) LRCLIB's instrumental flag → `Instrumental` (`tags` writes the marker `.lrc`); (3) plain
  lyrics already in the file (`LyricsState.plain`), aligned; (4) LRCLIB's plain lyrics, aligned.
  The song's own plain text comes before LRCLIB's because it belongs to this exact download.
  Since release 14 a text the owner pastes comes before all of them (`SPEC-own-lyrics.md`), and the text of
  another version of the song after all of them (`SPEC-lyrics-wider-search.md`).
  Nothing found → `NotFound`; `pipeline` decides when to ask again (LRCLIB's docs say missing
  songs may be added later by its background fetcher).
- **Lookup:** without a title or an artist there is no request (`NoQuery`, so `pipeline` can tell
  it from "asked, nothing there"; since release 3 such a song is recognised first, SPEC-pipeline). First
  `GET /api/get` with `track_name`, `artist_name`, `album_name` (when known) and `duration` in whole
  seconds (LRCLIB matches ±2 s). On 404, or a record with nothing usable, `GET /api/search` with `track_name` and `artist_name`; of
  its up to 20 records, those within 2 s of the song's duration count; synced before plain, then
  the smallest duration difference, then LRCLIB's order. An instrumental record of the search counts
  only when no record of the answer has lyrics, whatever its length: LRCLIB marks some sung songs as
  instrumental (seen at release 3's check; owner, 2026-12-08). Otherwise nothing is found. A record whose synced text does not parse
  as LRC (`tags`' `parse_lrc`) counts as plain. **Since release 7** (SPEC-lyrics-artist-fallback, owner, 2026-12-19): when the
  whole artist tag brought nothing or plain lyrics only, up to two more `GET /api/search` follow, with the album artist and with the
  first name of the artist tag (cut at a comma, a semicolon, "feat."/"ft."/"featuring" and at a bracket that opens with one of those words); synced lyrics found that way win over plain ones.
- **Being a good client** (LRCLIB docs, read 2026-11-29): requests one after another, at least
  500 ms apart; the User-Agent from decision 3 (`Tiggidy-Taggidy/<versionName>
  (https://github.com/niklastshiang/tiggidy-taggidy)`); a 429 waits for its `Retry-After` plus up to 30 %
  random jitter, and a 429, a 5xx or a network failure ends the lookup as "try later" (the song stays
  open), never as `NotFound`, also when it is a failure of one of the further requests with one artist name
  (SPEC-lyrics-artist-fallback 5: plain lyrics found before are not kept for it, they are found again; since release 8, rule 9, on the third day with such a failure they are kept); the song's other finds are written all the same, and LRCLIB's door closes at
  once for a 429, after three in a row for a 5xx or a network failure (SPEC-pipeline, "A service that does not answer", 2026-12-16). No other header and nothing about the user is sent.
  An answer of more than 16 MB is not read into memory (since 2026-12-31, lyrics-28): it counts as a 413, so nothing is found for
  this song and LRCLIB stays open; a refusal that long keeps its status and its `Retry-After`, without the body.
- **Text for MMS** (as in the spike): empty lines are dropped; a line wholly in square brackets
  (`[Chorus]`) is a section label and is dropped; each remaining line is lower-cased, ä→ae, ö→oe,
  ü→ue, ß→ss, accents removed, typographic apostrophes → `'`, then everything but `a-z` and `'`
  removed. A line with nothing left (digits only, another script) is kept as text and gets no
  timestamp. If more than half of the lines have nothing left, the song is not aligned
  (`NoText`).
- **Two passes on every song (decision 1):** the song is decoded once at 44.1 kHz stereo
  (`audio`'s `Separation`). Pass B: the mix, mixed to mono and resampled to 16 kHz. Pass A: HTD_16k
  separates the vocals (chunks of 7.8 s without overlap, the STFT and its inverse around the network;
  since release 10, before that htdemucs; the exact steps are in `SPEC-lyrics-speed.md`, rules 1 to 3), mixed to mono
  and resampled to 16 kHz. Each pass: 10 s pieces without
  overlap, each piece normalised to zero mean and unit variance, MMS, log-softmax, a `*` column of
  log-probability 0. Since release 10 pass A leaves out a piece whose vocals are more than 40 dB below the song's loudest
  piece: its frames are all blank (`SPEC-lyrics-speed.md`, rules 4 to 6).
- **Alignment:** CTC forced alignment (the Viterbi search of torchaudio's `forced_align`, written in
  Rust) over the tokens `*, line 1, *, line 2, …, *`, so instrumental stretches go to `*`. A line's
  start is the first frame of its first character, minus `audio`'s `leading_offset_ms` (AAC). Memory:
  back-pointers two bits per frame and CTC state (2 × tokens + 1; a 6-minute song with 3000 tokens:
  about 27 MB; one byte each and 108 MB until 2026-12-31, lyrics-29), scores two rows.
- **Which lines get a time** (changed by the owner on 2026-12-02: "lieber Lyrics, die ein
  bisschen schlecht synchronisiert sind, als Zeilen, die komplett fehlen"): every aligned line
  gets pass A's start, also where A and B disagree. Before: only where they placed it within 1 s
  of each other. On the spike's 12 songs (687 lines) the agreeing lines (84 %) are within 1 s of
  the reference for 83 %; the disagreeing ones (16 %) are, with A's start, within 1 s for 44 %,
  within 2 s for 54 %, within 5 s for 72 % (median error 1.3 s; B's 3.6 s).
- **The text must fit the song** (owner, 2026-12-02): the share of aligned lines that A and B
  place within 1 s of each other is the song's agreement. Below 0.4 the text is taken not to
  belong to the recording: no timestamps, `align_lyrics` reports `LowAgreement`, and `pipeline`
  treats it as nothing found. The spike's songs have 0.59 to 1.0; the song that showed the case
  on the phone had 0.19 (LRCLIB's text for "Superstars" against a recording in which Whisper
  heard 4 of the text's 127 longer words).
- Formerly: a line got pass A's start when A and B placed it within 1 s of each
  other; otherwise it got no timestamp.
- **Measured with the Rust code on the host, 2026-12-02** (12 songs, 687 lines, against the
  reference times; an untimed line counts as a miss): within 1 s 71 % before and 78 % after,
  within 2 s 77 % and 84 %. Agreement per song 0.64 to 1.0, none flagged. "Run This Town" is far
  off in both (14 % within 1 s), not looked into. Pass A's starts never decrease. `confidence` is A's mean character probability (shown
  later by `app-shell`, not used to decide for a single line). `timed_share` was the share of lines
  with a time.
- **The floor on the song's confidence** (owner, 2026-12-02, lyrics-7): when the mean `confidence`
  over the lines that were aligned (those with text left for MMS) is below 0.05, the song gets no
  timestamps and `align_lyrics` reports `LowConfidence`. The spike's 12 songs have means of 0.21 to
  0.64 in both passes, the silent test song 0.01 on every line (`tasks/todo.md`, lyrics-7). The
  floor is known to catch silence; an instrumental with music is not measured. Not per line: real
  songs have many single lines below 0.05.
- **Cancelling and progress:** `CancelToken` is checked between HTD_16k's chunks and MMS pieces;
  `Progress.step` is called after each (31 + 2 × 24 steps for a 4-minute song), and `Progress.note` carries a line for the
  app's log. The ONNX sessions are opened per song with `models`' settings and dropped after it.
- **The faster cores** (since release 10): a thread of its own does a song's work with the two networks, on the faster of the CPUs
  the app may use, and opens a session again when Android moves the app (`SPEC-lyrics-speed.md`, rules 7 to 9).

## Tech Stack

Rust 1.100.1 with `audio` and `models`. `serde_json` (MIT OR Apache-2.0) to read LRCLIB's answer
and `rustfft` (MIT OR Apache-2.0) for the separator's STFT, both already in the build through UniFFI and
`rubato` and taken up directly (decision 2). Kotlin `HttpURLConnection` for the request (Android's
trust store, GrapheneOS's Network permission applies). Versions into ADR 0003.

## Commands

```sh
scripts/check.sh fast        # after every change
scripts/check.sh task        # before every commit (Rust and Kotlin coverage as CONSTRAINTS.md says)
```

## Project Structure

```
core/src/lyrics/mod.rs        align_lyrics, Aligned, LyricsError, CancelToken
core/src/lyrics/lrclib.rs     choose_lrclib (pure)
core/src/lyrics/clean.rs      credits and adverts (pure, SPEC-lyrics-cleanup)
core/src/lyrics/text.rs       line cleaning and MMS normalisation (pure)
core/src/lyrics/ctc.rs        forced alignment (pure)
core/src/lyrics/separate.rs   STFT and chunks around HTD_16k
core/src/lyrics/cores.rs      the thread of a song's networks and its CPUs
core/src/lyrics/ffi.rs        UniFFI exports
app/src/main/…/lyrics/        LrclibClient (HTTP), a fake for tests
```

## Testing Strategy

- **Pure, on the host:** text cleaning with German, English and accented examples; `choose_lrclib`
  with LRCLIB answers written in the test (found, 404, search with several records, instrumental,
  synced text that is not LRC); the agreement rule; the frame-to-time mapping across pieces.
- **Forced alignment:** hand-sized cases (one line, a `*` stretch, a repeated line) and a fixture
  of torchaudio's `forced_align` on random emissions, made by a script in
  `spikes/alignment-quality/` and committed as a small JSON file; the Rust path equals it.
- **Separation:** the inverse STFT of the STFT gives the input back (within 1e-4);
  the chunks put together again rebuild a signal; a tiny ONNX graph built in the test (as in `models`) stands in
  for HTD_16k on the host.
- **Kotlin:** `LrclibClient` with a fake connection: query encoding, the User-Agent, 500 ms spacing,
  429 with `Retry-After`, 404, 5xx, a network failure; the requests with one artist name (SPEC-lyrics-artist-fallback).
- **On the target data:** a host program (`core/examples/`, not in CI) runs `align_lyrics` with the
  real model files over the spike's 12 songs from `~/Musik/Sync` and compares with LRCLIB, as
  `evaluate.py` does. Expected: within 0.05 s of the spike's median errors for A and B, and at most
  2 % of timed lines >3 s off (without Run This Town). The numbers go into `tasks/todo.md`.
- **On the phone:** a debug button aligns one real song from `Music/` and logs time, peak memory and
  `timed_share`; one LRCLIB lookup over Wi-Fi.

## Boundaries

- **Always:** a song longer than 20 minutes is not aligned (owner, 2026-12-03; review before
  release 1: the whole song is decoded into memory, and an hour-long mix needs several GB). The
  length comes from the file's properties before anything is decoded; the outcome is
  `LyricsError::TooLong`, which `pipeline` treats as `Audio` (failed until the file changes; no
  retry). LRCLIB's synced lyrics are still written for such a song, only the timing on the phone
  is left out. A text for which the back-pointers would take more than 256 MB (about 8,500 letters in a
  20-minute song, 28,000 in one of 6 minutes) is not aligned either (owner, 2026-12-31, lyrics-30): `NoText`, known before the
  models run. LRCLIB's text of that length counts as not found; the owner's own is offered "Save without times"
  (SPEC-own-lyrics 9). Silence the decoder inserts for gaps in a file's timestamps is limited to 60 s in
  total for the same reason.
- **Always:** a song whose passes agree on fewer than 0.4 of its lines gets no timestamps (until
  2026-12-02: a line not agreed on stayed without a timestamp); no request without title and artist;
  LRCLIB's rate rules; read the song only.
- **Ask first:** another lyrics source; publishing to LRCLIB; changing the 1 s rule or the order of
  sources; another model setting; a new dependency.
- **Never:** Genius or the bundled sources of other players (unofficial Musixmatch, KuGou, …);
  send anything about the user; write timestamps for a song whose two passes agree on fewer than
  0.4 of its lines (until 2026-12-02: guess a timestamp for a line that was not agreed on; such a
  line now gets pass A's start, see Rules).

## Success Criteria

1. `choose_lrclib` and `LrclibClient` follow the lookup and client rules (tests); on the phone one
   real lookup returns synced lyrics for a known song.
2. Text cleaning, forced alignment (equal to the torchaudio fixture), the frame mapping and the
   agreement rule are tested on the host.
3. On the spike's 12 songs the Rust path reaches the spike's accuracy within 0.05 s (median), with
   at most 2 % of timed lines more than 3 s off.
4. On the owner's Pixel 6 one real song is aligned in the foreground; time, peak memory and
   `timed_share` are recorded.
5. `scripts/check.sh task` green; coverage ≥ 85 % (95 % when this was built; ADR 0010, 0011) for
   Rust and Kotlin.

## Out of Scope (Deferred)

- Running lyrics as the progress display (an idea, `docs/intent/tiggidy-taggidy.md`); `Progress`
  reports steps only.
- Publishing aligned lyrics to LRCLIB (open owner question in `tasks/todo.md`).
- Other scripts (Cyrillic, CJK through a romaniser such as uroman); spoken numbers.
- Detecting an instrumental from the audio when no lyrics exist anywhere.
- Word timestamps.

## Decisions (owner, 2026-11-29)

1. **Both passes on every song** (option a): MMS on the mix and on the vocals separated by
   htdemucs; a line whose two starts differ by more than 1 s gets no timestamp (changed on
   2026-12-02, lyrics-9: it gets pass A's start, and the song gets none below 0.4 agreement; see
   Rules). Spike data: 1.2 % of
   timed lines more than 3 s off, 16 % untimed; on the Pixel 6 about 4–6 min for a 4-minute song
   while charging, 2.6 GB. This amends assumption 2 of `CAPABILITY-MAP.md`. Not chosen: MMS on the
   mix only (b: about 1 min, 10 % of lines grossly wrong and not flagged), Demucs only when MMS is
   unsure (c: no rule found in the data).
2. **Kotlin sends the LRCLIB request, Rust reads the answer and chooses** (option a): Android's TLS
   and trust store; `serde_json` and `rustfft` become direct dependencies (both already in the
   build). Not chosen: all in Kotlin (b), all in Rust with its own HTTP and TLS stack (c).
3. **User-Agent** `Tiggidy-Taggidy/<version> (https://github.com/niklastshiang/tiggidy-taggidy)`
   (option a), `<version>` being the app's `versionName`. Not chosen: without the link (b).
