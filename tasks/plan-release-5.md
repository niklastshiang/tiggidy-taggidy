# Implementation Plan: release 5, genre and mood, names, untimed lines, the dots

Source specs: `SPEC-genre-mood.md`, `SPEC-names.md`, `SPEC-untimed-lines.md` and SPEC-cover 12 ("From
release 5 on"), approved by the owner on 2026-12-09 ("Ja, freigeben"). Intent: `docs/intent/release-5.md`.
Tasks are named by their module; their state is kept in `tasks/todo.md`, section "Release 5". The models are
in `niklastshiang/models`, release `genre-mood-1` (SPEC-genre-mood, decision 1).

Status: written on 2026-12-09, approved by the owner the same day ("Ja, freigeben"), with the branch `release-5`.

## Overview

The screens are drawn first and built only after the owner's yes. Then four parts, the small ones first, each
usable on its own when it is done: the dots under the cover, the untimed lines, the names, then genre and mood.
Genre and mood begin with the three checks SPEC-genre-mood puts before anything else (the mel bands against
Essentia, MAEST inside the app on the Pixel 6, Symfonium); what they find goes to the owner before the rest of
that part is wired. The name table and the count of the new top categories go to the owner too, before they are
built in.

## Architecture Decisions

- **The branch `release-5`** until the release; a fix to release 4 goes to `main` and is merged into it.
- **Choosing and listening in Rust, the rest in Kotlin** (SPEC-genre-mood): the mel bands, the windows, the
  thresholds, the name table and the names' cleaning are Rust; requests, memory, timing and screens are Kotlin.
- **The mel bands are the core's own**, checked against Essentia's; no new dependency unless the FFT they need is
  not already in the tree, and then the owner is asked first (ADR 0003).
- **`QueueDatabase` 14 → 15 once**, for both parts that need it: the table `genre_mood` (SPEC-genre-mood 11) and
  the names the owner kept (SPEC-names 8). One migration task, with songs in the database.
- **The memories go along in the one place** that moves them to a new stamp (release 4); the new ones are added
  there, and the test over every path that writes (CLAUDE.md, "Memories") covers them.
- **One write per song and run stays:** the clean names, MusicBrainz's genre and the mood join the job's write; a
  heard genre is the service's second write (SPEC-genre-mood 9).
- **`ModelStore` gets groups:** the lyrics' group as today (its manifest still points at `Mes51/potlyrics-align`,
  unchanged) and a genre-mood group from `niklastshiang/models`, each with its own consent, state and "Delete".
- **MusicBrainz through `identify`'s pacer** for the genre lookups and the names' extra search.

## Task List

### Phase 0: before the code
- [x] app-shell-56 (2026-12-09, approved by the owner the same day, "Zeichnungen freigegeben";
      `docs/drawings/release5/`, its section in `docs/drawings/README.md`): drawings for the owner, light and dark, English and German, published privately as before:
      the song view (Genre and Mood with their source line, why there is none, the names card), the list's line
      "<n> songs may have a wrong name", the settings' and the setup's genre-mood models (consent with size and
      licence, progress, "Delete"), the notice after the update. The dots are drawn already
      (`docs/drawings/release5/cover-dots.png`). Size: M
- [x] genre-mood-1 (2026-12-09, proposed; **approved by the owner on 2026-12-10**, "ja passt alles, wie du gesagt hast",
      after the table was shown and the Russian names explained: they are read as top categories, never written):
      the name table proposed from the spike's `choose.py` and `known.py` with the genres of the
      owner's music, and the count of the owner's songs the new top categories turn from met to missing (tags
      delta); both to the owner. **Needs the owner's music.** Size: M
      Done: `spikes/genre-mood/NAMES.md`, written by `names.py` from the model's 400 styles, MusicBrainz's list
      of 2,229 genres (fetched on 2026-12-09, `musicbrainz-genres.txt`) and the genre fields of the 1,744 songs
      on the PC. Of the 400 styles 348 become a genre (328 names, one spelling each; 51 of them spelt otherwise
      than the model does, 32 kept though MusicBrainz lacks them), 9 are a top category, 43 are none. 69
      genres of the owner's music that MusicBrainz has and the model has not are added. **The count:** 1,441
      songs meet "Subgenre" today; the seven new top categories turn 9 of them to missing, the German and
      Russian names one more. Claude's proposals in it, each marked: the German and Russian names, the renames
      that join two styles, Ambient as a genre from MusicBrainz too.
      Approved as proposed, Claude's proposals included: the count of 9 and 10, the 25 German and Russian
      names, the renames, "Not a genre" as `choose.py` has it, Ambient as a genre. genre-mood-7 and tags-24 are free.
- [x] genre-mood-2 (2026-12-10): files for Symfonium: one per format with three genres and two moods joined by "; ", and one
      with an untimed line in its lyrics (SPEC-untimed-lines, testing); the owner reads them in Symfonium. If it
      lists "Electronic; Hardstyle" as one genre, rule 7 goes back to the owner before tags-25. **Needs the
      owner.** Size: S
      Built (2026-12-09), waiting for the owner: 14 files in `spikes/genre-mood/work/symfonium/` (outside git):
      `tiggidy-joined-*` (one value "Hardstyle; Frenchcore; Gabber", moods "Aggressive; Party") and
      `tiggidy-separate-*` (the same as several values) as MP3 with ID3v2.4 and v2.3, FLAC, Ogg Vorbis, Opus
      and M4A, and `tiggidy-untimed-mp3.mp3` and `-flac.flac` with six lines of lyrics, two of them untimed,
      written by the app's own `write_synced_lyrics_to`. The owner copies them to the phone and reads in
      Symfonium: how many genres each song has, and what the untimed lines look like.
      2026-12-10: the files are on the Pixel in `/sdcard/TiggidySymfonium` (outside `Music/` and `Download/`, so
      the installed release leaves them alone). The owner: "Genres werden als einzelne erkannt". Still to hear:
      whether that holds for the `joined` files of every format (rule 7 stands only then), and the untimed lines.
      The owner, asked again: not for `tiggidy-separate-mp3-id3v23`, which Symfonium shows as one genre ("Ich
      glaube…"); read as: every `joined` file shows three genres, so rule 7 ("; " in one value) stands and is the
      form that works in every format. Still to hear: the untimed lines.
      The untimed lines (owner, 2026-12-10): "ja, die zeilen werden angezeigt und sie laufen sonst synchron
      mit". Nothing goes back to the owner; tags-25 is free.
- [x] genre-mood-9 (2026-12-10): the Jamendo spike (SPEC-genre-mood, "Open: more moods"; owner, 2026-12-09): the 56-class head
      over the first spike's songs, the classes that are moods, a threshold each, its answer beside the five moods'
      on a page for the owner; `spikes/genre-mood/RESULTS.md`. **Needs the owner's PC** (the music and the first
      spike's `work/`). The moods are wired (pipeline-23, app-shell-60) only after the owner's decision. Size: M
      Run on 2026-12-10 on the Linux PC (which is "the owner's PC" of this task: the music and the first spike's
      `work/` are here; on the host, the container has no ffmpeg). The owner's verdict over 40 songs: main mood right
      for 28 with the five and for 37 with the head; words right 40 of 55 and 65 of 71. Numbers and what they do not
      say: `spikes/genre-mood/RESULTS.md`. **The owner's decision is open** (the five, the head's 30, or a shorter
      list); the box stays open until it is in the spec.
      **Decided by the owner on 2026-12-10: the head's 30 classes instead of the five** ("Ja, wir nehmen das
      Jamendo-Modell"). SPEC-genre-mood 6 says what changes. New tasks from it, in Phase 5:
      - [x] genre-mood-10: the core hears the moods with the Jamendo head: `MoodModels` is EffNet and the one head,
            `Mood` the 30, the thresholds of rule 6; then the core's answers against the spike's `work/jamendo*.npz`
            over its songs, as genre-mood-5 (`hear_songs.rs`, `app.py`). Size: M
            Built and measured on 2026-12-10 (the PC, `hear_songs` and `app.py compare`), the core against the
            spike's answers over the 997 songs that can be heard (3 are Opus):

            | | The 197 | The 800 | All 997 |
            |---|---|---|---|
            | Main mood the same | 191 (97.0 %) | 769 (96.1 %) | 960 (96.3 %) |
            | The same set of moods | 185 (93.9 %) | 740 (92.5 %) | 925 (92.8 %) |
            | Numbers apart, median / largest | 0.00011 / 0.015 | 0.00012 / 0.018 | |

            The numbers are nearly the same; with 30 classes and thresholds of 0.007 to 0.24 a small difference
            (the decoder and the resampler, as in genre-mood-5) changes which mood is first more often than with
            five (98.7 % there). The spread of the main moods is the same on both sides. No bar was set for this
            measurement; **taken as passed by the owner on 2026-12-10** ("ja"). The same run, MAEST again: main genre the
            same 959 of 997 (96.2 %), as genre-mood-5 found.
      - [x] (2026-12-10; the owner's yes: "ja"; the head fetched from the MTG's server that day is byte for byte
            the spike's file; licence read that day, unchanged: the LICENSE file names BY-NC-ND, models.html
            BY-NC-SA, passed on under the stricter) The model repository: a release `genre-mood-2` with EffNet, the head and MAEST, its README; the head's
            licence read on the web that day. **Needs the owner's yes** (it is public). Size: S
      - [x] models-7: `Manifest.GENRE_MOOD` is the three files of `genre-mood-2` (after the release). Size: S
            2026-12-10: three files, 112,922,657 B. Nothing to migrate: no release of the app has loaded this group.
      app-shell-60 shows the 30 moods' words, not five; their German words are proposed in `jamendo.py`.

### Phase 1: the dots (SPEC-cover 12)
- [x] app-shell-57 (2026-12-09; seen on the emulator at the checkpoint): the magnifier, the moving loading
      shape (still with animations removed), one dot per cover, the "+" at the end; 22 dp, one TalkBack text; the
      candidates' arrival does not move the page shown (tested). Size: S

### Phase 2: untimed lines
- [x] tags-21 (2026-12-09, in one commit with library-23: the old check refuses the new write, so the hook
      takes neither alone): `write_synced_lyrics` puts every line into the lyrics field, `SYLT` keeps the timed
      ones; no time made up; the clean-up keeps both, its test is tags-22's (SPEC-untimed-lines 1, 2, 5, 7). Size: S
- [x] tags-22 (2026-12-09, built before tags-21: the app's check of a write reads the file back, so the
      reading comes first): an MP3 whose `SYLT` and field have the same timed lines is read from the field (3).
      The times stay the `SYLT`'s (milliseconds). The clean-up now replaces both frames of such a song, which
      lifts a known limit of SPEC-lyrics-cleanup 13. Size: S
- [x] library-23 (2026-12-09): the write's check compares all lines of the field and the timed ones of `SYLT` (4);
      a song with a line missing, timed or not, or with one too many gets its copy back. Size: S

### Checkpoint: the dots and the lines
- [x] Passed on 2026-12-09 on the Linux PC's emulator (Android 17, 4 GB, the emulator build of 4eed3df).
      `scripts/check.sh task` green. **The dots,** screenshots read, light in English and dark in German: before
      the search the pill, the magnifier and the "+"; during it a dot, the moving shape and "Looking for covers";
      after it one dot per cover (six pages) and the "+", the cover in the file still the chosen one. A song that
      is not recognised has no magnifier. **The lines:** a copy of one of the owner's songs with its own plain
      text and a line "1 2 3 4" put in, under another name. Aligned in the service (agreement 0.55) and written:
      32 lines read back, the one without a time at its place; the `USLT` in `und` is the `.lrc` byte for
      byte, the `SYLT` has the 31 timed lines; the song view says "32 lines, 31 timed". "Take back change" gave
      the file back with the SHA-256 it was pushed with, and the `.lrc` went. Two built songs (silence, noise)
      were refused before that, as they should be (`LowConfidence`, `LowAgreement`), and nothing was written.
      Not done: Symfonium (genre-mood-2, the owner's), and no phone. The alignment took 19 min here, the
      emulator was short of memory: no timing is meant by that. Left on the emulator: the three test songs in
      `Download/`, the lyrics' models, RAM 4096 in the AVD's `config.ini` (it was 2G).

### Phase 3: the names
- [x] library-24 (2026-12-09): `QueueDatabase` 14 → 15 with songs in it: `genre_mood` (the stamp, an outcome
      and a list each for genres and moods, the genres' source) and the kept names (`names_kept`: title and
      artist per song). An upgraded database has the same columns as a new one (tested). Size: S
- [x] identify-13 (2026-12-09): `clean_names`: the junk words, the artist at the front, " - Topic"; never empty,
      twice is once (SPEC-names 1–4). A table of titles and artists that change, a longer one of those that must
      not (56 good titles among them), and two properties (twice is once; nothing becomes empty, nothing is
      added). Nothing calls it yet. Size: M
- [x] identify-14 (2026-12-09): the owner's music on this PC (`~/Musik`, read only) through `clean_names`: 1,800
      files, all read, 1,799 with a title; **no title and no artist changes**, so there was no change to read.
      (SPEC-names counted 1,744 titles on 2026-12-08; the folder has more files now.) Size: S
- [x] tags-23 (2026-12-09): `write_names`: only title and artist, in the tag the format reads first (12). Over
      copies in memory of the owner's 1,800 songs (496 FLAC, 20 M4A, 3 Opus, 1,281 MP3): 1,799 written, read back
      with the new names and every other field as before, and the old names written back; one MP3 has a second
      ID3v2 tag behind the first, whose names win when read: such a file is refused and stays (a built fixture).
      Found on the way, not changed: the other writes (lyrics, basic tags, tempo, explicit) do not look for a second
      tag; whether one of them is read back wrongly from such a file was not tried. Size: S
- [x] library-25 (2026-12-09): the write's check reads both back (12): `NewNames` in `SongResult` and `songEdit`,
      on the real core for MP3 and FLAC; a name that reads back as another puts the copy back, byte for byte.
      Size: S
- [x] pipeline-22 (2026-12-09): the cleaning in the job before the lookups, one write with the rest of the run,
      only for the items on the bar; the lookups that found nothing are forgotten after a new name, the memories
      go along, no circle (5, 10). `NameCleaning` and `NamesDue` in `pipeline`, wired in `LibraryWorkerFactory`;
      `SongExtras.read` takes the names. 18 new tests (14 in `PipelineNamesTest`). Not yet run on a device:
      that is the checkpoint below. Size: M
- [x] identify-15 (2026-12-09): the suggestions: swapped, misspelt, another song by its sound; the one more search
      under the pacer; several that fit alike give none (6, 7). Core: `suggestion_query`, `suggest_by_text`,
      `suggest_heard` (19 tests, three saved answers fetched today with `fetch_identify_fixtures.py --suggest`).
      Kotlin: `MusicBrainzClient.suggest`, the suggestion remembered with "not found", `Recalled.suggestion` for
      the song view and the list (14 tests). Nothing shows it yet. For the owner at the checkpoint: a song with
      every tag and a good cover is never searched, so it gets no suggestion (SPEC-names 7, "A limit"). Size: M
- [x] app-shell-58 (2026-12-09): the card "Use" / "Keep" in the song view; "Use" in the write on leaving; "Keep"
      remembered while the name stays, also after Retry; undo leaves the song alone (8, 10, 11, 13). 19 tests
      (`SongNameTest` 8, `NamesKeptTest` 3, `NewNameTest` 4, `OwnersWriteTest` +3, `SongRetryTest` +1). The
      forgetting of 10 is one function now, used by the job and by "Use" (`forgetNameMisses`). Not looked at on
      a device yet: that is the checkpoint. For the owner there: the wording of the two other reasons and of the
      list's "name changed" (SPEC-names 8, as built). Size: M
- [x] app-shell-59 (2026-12-09): the list's line and the songs it shows (9, 13). 12 tests (`ListNamesTest` 5,
      `NameSuggestionTest` 3, the builder +2, the controller +2, `IdentityMemoryTest` +1). The card and the line
      ask one rule (`suggestionFor`). Found on the way, not changed: the list reads every recognised song's
      identity on each build to find those heard by their sound; not timed on the phone yet. Size: S

### Checkpoint: the names
- [x] Passed on 2026-12-09 on the Linux PC's emulator (Android 17, the emulator build of 5403668).
      `scripts/check.sh task` green. Five built songs (a tone of 354 s, MP3 with ID3v2.3 and v2.4, FLAC) under
      the names of a recording MusicBrainz has, pushed to `Download/`; MusicBrainz and LRCLIB were asked for real.
      **Cleaning:** "Queen - Bohemian Rhapsody (Official Video)" by "Queen" became "Bohemian Rhapsody" without a
      tap and was recognised in the same run (album, year, track number, cover), as one write: one "Take back
      change" gave the file back with the SHA-256 it was pushed with. **The card and the line,** screenshots read,
      dark in German and light in English: the line counted the songs (2, then 1), its filter listed them and
      closed by itself after the last; the card asked "Is this “Bohemian Rhapsody” by Queen?" with the reason for
      a misspelt and for a swapped name. **"Use"** (a misspelt and a swapped song): the name showed at once with
      "Used when you leave", was written on leaving, the list said "name changed", and the next run recognised
      the song. Taking back, step by step: the file before "Use" byte for byte (SHA-256), then the file as it
      was pushed. **"Keep"** (the FLAC): the card went, the file stayed untouched; after Retry (the song was
      searched again) and a restart of the app it was not asked again. A minute after the undos no file had
      changed again (11). Not done: a song heard under another name (needs the AcoustID key and real music), and
      no phone. Seen on the way, not changed: the list's line after "Use" names the song by its old title
      ("Queen: name changed"); the German texts say "Künstler" in two older places and "Interpret" elsewhere.
      Left on the emulator: the five songs `tiggidy-names-*` in `Download/`, one name kept.

### Phase 4: listening (the checks of SPEC-genre-mood come first)
- [x] genre-mood-3 (2026-12-09): the 96 mel bands at 16 kHz in Rust, against saved values for built signals. Size: M
      Done: `MelBands` in `core/src/genre_mood/mel.rs`, with `rustfft`, which the core has already; no new
      dependency. Essentia's recipe was found by trying its parameters against its own answer (SPEC-genre-mood,
      "First" 2). Four signals built from whole numbers, the same in Python and in Rust (a sawtooth, a sweep
      through every band, noise that ends inside a frame, a click): 51 rows of 96 bands from Essentia 2.1b6, saved
      by `scripts/build_mel_fixtures.py`; the core's largest distance is 0.00026 (sawtooth), the test allows
      0.001, and the bands reach from 0 to above 3. 8 tests; 6 were red against a stub, 2 could not be (the
      guard over the saved values, and that an ear used twice hears as a fresh one). Not shown here: that the
      models answer the same over real songs, which is genre-mood-5.
- [x] genre-mood-4 (2026-12-09): `hear_genres` (three windows, silence for a short song, `TooShort`, the mean, the thresholds of
      4) and `hear_moods` (the whole song, the thresholds of 6) through `models`; an hour without more memory.
      Size: M
      Done: `core/src/genre_mood/hear.rs` (`hear_styles_of`, `choose_genres`, `mood_levels_of`, `choose_moods`,
      `hear_moods` for Kotlin), the networks `Maest`, `EffNet` and `MoodHead` in `models`, and `audio::flow::Flow`,
      which mixes and resamples a song piece by piece: for built songs bit for bit what the whole song gives.
      The tests run stand-in networks built in code, which answer with means of what they got, so a test sees
      which rows reached them: the windows at the quarters (rows 234, 468 and 702 of 2,812 for 45 s), the
      silence after a short song, stereo at 44.1 and 48 kHz, 42 patches in two batches, each head's own number.
      An hour fed to the mood's ear keeps at most 393,632 numbers (1.6 MB), a minute 388,704; the genre's
      windows keep 540,288 for any length. The real models' input and output names and shapes were read
      from the spike's files and are the ones the code uses. 34 new tests (6 for `Flow`, 3 for rows in pieces, 24
      for listening, 1 over the stand-in graphs; the hour takes 12 s); not red against a stub: a missing model or closed
      descriptor, audio that fills no patch, the errors' texts, no audio gives no row, nothing heard gives
      nothing. **Not in this task, said plainly:** `hear_genres` itself, the function that gives names: it
      needs the name table the owner approves in genre-mood-1 and comes with genre-mood-7; until then the
      genre has no export for Kotlin. Found on the way: two descriptors made by `duplicate` share one
      position, so the second pass over a file has to rewind first (to be done where `hear_genres` opens
      the file). The real models have not heard a song through this code yet: genre-mood-5.
- [x] genre-mood-5 (measured 2026-12-09; **taken as passed by the owner on 2026-12-10**, "Bestanden", with 96.2 % and
      98.7 % where 99 % were asked): the app's code against Essentia over the spike's songs: the same main genre and main mood for
      at least 99 %, the spike's numbers within 2 points (success 2). **Needs the spike's songs.** Size: M
      Measured (2026-12-09), not passed, the numbers are the owner's: `core/examples/hear_songs.rs` ran the
      core's listening with the real models over the spike's 1,000 songs (997 heard, 3 Opus not, as
      SPEC-audio says), `spikes/genre-mood/app.py compare` set it beside the spike's saved answers.
      First run: main mood the same for 86.3 % of the first 200. Cause: the spike's ffmpeg mixes stereo
      √2 louder than the mean; the core now does the same (SPEC-genre-mood 4, as built; 3 tests, red first).
      After that: main mood the same for 984 of 997 (98.7 %; 99.5 % of the first 200, 98.5 % of the 800),
      main genre for 959 of 997 (96.2 %; 97.5 % and 95.9 %); numbers apart: moods median 0.006, largest
      0.048; styles median 0.016, largest 0.104. Against the genres in the files the app and the spike are
      level: first 41.6 % and 40.1 % of 137, 42.9 % and 42.6 % of 517; the moods' spread is the same to a
      point. So "within 2 points" holds, "99 % the same" does not. The five songs of the first 200 with
      another main genre have their two best styles 0.003 to 0.018 apart, and for three of them ffmpeg
      with another resampler already picks the other one: the rest is the decoder and the resampler
      (Symphonia and rubato here, ffmpeg there), not the mel bands (genre-mood-3: 0.00026). The 33 of the
      800 were not looked at one by one. For the owner: take 96 % and 98.7 % as passed, or name what to
      try (ffmpeg's resampler rebuilt in the core). On this PC, one thread, median: moods 3 s, styles 27 to
      31 s a song.
- [x] genre-mood-6 (2026-12-10): MAEST inside the app on the Pixel 6, in the service, the app in the background: time and
      memory with the app's own decoding. If the system stops it, the numbers go to the owner; EffNet is the way
      out. **Needs the Pixel 6.** Size: M
      Measured (2026-12-10, Pixel 6, GrapheneOS, Android 17, on USB power, battery 26 to 28 °C, 2.2 GB available
      before): the system stopped nothing. The debug bench got a case `maest-song` that calls the core's new
      `hear_styles(fd, model)` on a file in the app's own folder, and the debug build an application id of its own
      (`-Ptiggidy.idSuffix=.bench`), so that it was installed beside the owner's release 4 and not over it. Each
      run in a fresh process, the job held back 90 s, the service started from the job, battery optimisation off
      for the measuring app, two songs of 240 s:

      | Run | Song | Where | Time, cold | Peak of the process | Best style |
      |---|---|---|---|---|---|
      | 1 | MP3 | service (`/foreground`), screen on | 21.3 s | 947 MB | Hardstyle 0.914 |
      | 3 | MP3 | service, screen off | 21.2 s | 950 MB | Hardstyle 0.914 |
      | 4 | FLAC | service, screen off | 21.0 s | 948 MB | Hardstyle 0.802 |
      | 7 | FLAC | service, screen off | 21.3 s | 946 MB | Hardstyle 0.802 |
      | 5 | FLAC | plain job (`/background`) | 83.6 s | 948 MB | Hardstyle 0.802 |

      The time holds everything: the runtime loaded, the model opened, the song decoded twice, the mel bands, the
      three windows. The peak is the whole process (`VmHWM`), 160 MB over the spike's 788 MB for the network
      alone; after the run 262 MB are left. The core on the PC says Hardstyle 0.916 and 0.799 of the same two
      songs (`work/app-new.tsv`, `work/app.tsv`). The plain job is four times slower than the service, and three
      times slower than the spike's 28.5 s on the small cores without decoding: rule 9 stands.
      Not explained: in runs 2 and 6 nothing was logged within 6.5 minutes. Both were started with the screen
      on and the screen switched off 8 s later; the five others were started with the screen off. After run 6
      the job scheduler held no job of the bench: the launch of the debug activity did not get as far as its
      job, so this is the measurement's own start and says nothing about MAEST or the service. Not measured:
      many songs in a row (heat, the six hours of the service type), less free memory, the real
      `AlignmentService`; those are the last checkpoint's. The measuring app, its battery exemption, the model
      and the two songs are off the phone again.
      Written by Claude until the owner asked for subagents (2026-12-10); the rest by a subagent, the whole
      diff read by a second one: its two findings (the check of the descriptor before the model had no test;
      the peak is this run's only in a fresh process) are closed, each test seen red.

### Checkpoint: before the wiring
- [x] (2026-12-10) genre-mood-2, -5 and -6 passed, or their numbers are with the owner and the spec says what follows
      2026-12-10: -6 passed; -5 taken as passed by the owner (96.2 % and 98.7 %, 99 % asked); -2 waits for the
      owner's look in Symfonium, and with it tags-25.
      Later that day: -2 read by the owner (the joined form is split in every format, the untimed lines are
      shown), so rule 7 stands. Since the plan was written the moods became the Jamendo head's 30 (-9, -10,
      models-7); Phase 6 is built on that.

### Phase 5: the genre's names, the lookups, the writes, the models
- [x] genre-mood-7 (2026-12-10): the name table as the owner approved it in genre-mood-1, with its properties (every style of
      the model in it, one spelling per genre, no top category ever written); `read_genres` and `known_genres`
      over saved answers (3, 5). Size: M
      Done: `names.py` writes the table as data too (`core/src/genre_mood/names.tsv`: 400 styles in the model's
      order, checked against the model's own list; 348 a genre with 328 names, 9 a top category, 43 none; 69
      added; 38 never taken), `names.rs` reads it and names what was heard (`name_styles`, `hear_genres`),
      `known.rs` reads and chooses MusicBrainz's (`read_genres`, `known_genres`); the top categories stay the
      bar's one list (`tags::is_top_category`). What the spec left open is in SPEC-genre-mood 5, "As built".
      **Decided by the owner on 2026-12-10:** MusicBrainz's "Poetry" and "Musical" are taken though the model's
      styles of those names are none ("nehmen"); a genre of the table on the album goes before a genre outside
      the table on the recording ("prima"). The saved answers are five small files built in the API's shape from
      the spike's condensed lists (`work/musicbrainz.jsonl` holds no raw answers); nothing was fetched.
      `names.py` does not write `NAMES.md` byte for byte: the genres with one song come out in another order on
      every run (a Python set); the approved file was left as it is.
      Written by subagents (one built it, one reviewed, one closed the findings); the diff and the table read
      by Claude. The review's findings, all closed with a test seen red: the never-taken names lacked those
      that are none by their group ("Interview", "Soundtrack", "Story" were taken from MusicBrainz); "à" was
      capitalised ("Chanson À Texte"); a negative number of votes refused the whole answer; an empty name in the
      data file was read. Not done: no run over real songs or real MusicBrainz answers (pipeline-23, the last
      checkpoint); no Kotlin caller yet.
- [x] tags-24 (2026-12-10): the new top categories (SPEC-genre-mood, delta), the count told in genre-mood-1. Size: S
      Done: `TOP_CATEGORIES` has 54 names (22 before; the seven English ones and 25 in German and Russian, as
      `names.py` has them and SPEC-tags-bar now says). Case was already folded for every script
      (`str::to_lowercase`), and "Rap/Hip Hop" is one name like "Funk / Soul"; nothing but the list changed. Six
      tests: four seen red, two green at once (a precise genre beside a new name; "Rap/Hip Hop" in a longer
      field, which no field can make red, since "rap" and "hip hop" are categories by themselves). The old test
      that held "Hip-Hop" to be precise lost that entry: it is a top category now. The nine fields of the owner's
      music from genre-mood-1 are a test. Written by a subagent, the diff read by Claude.
- [x] tags-25 (2026-12-10): `write_genre` and `write_mood` for every format: "; ", `TXXX:MOOD` in ID3v2.3, `gnre` beside `©gen`
      goes, the comment "Essentia Mood" untouched (7). Size: M
      Done: `write_genre` and `write_mood` (`core/src/tags/genre_mood.rs`), one value joined by "; " in place of
      every old one, in MP3 and AAC (ID3v2.4 and v2.3), FLAC, Ogg Vorbis, Opus, Speex and M4A; the mood is read
      from `TXXX:MOOD` when there is no `TMOO`. What rule 7 left open is in SPEC-genre-mood 7, "As built".
      Written by a subagent; reviewed by a second one, which ran real names through every format and found one
      defect: a genre ID3 reads as an old reference ("(Post) Punk" came back as "Post", "17" as "Rock") failed
      the write's check. Closed by the first: the genre of an ID3v2 tag is read as the tag holds it, a true
      reference keeps its old meaning (pinned by a test over existing files, green before and after), and a
      name that is such a reference is not written into an MP3 or AAC. The mood's extra read of the tag became
      one read for lyrics, genre and mood. The reviewer's three failing tests were brought in line with that
      decision the same day (the reference names are refused in MP3 and AAC instead of written). Diff read by
      Claude. Not done: no run over real files from several sources (before the release, with pipeline-23).
- [x] library-26 (2026-12-10): the write's check reads both fields back. Size: S
      Done: `WriteGuard.checks` reads genre and mood back and compares each with the declared values joined by
      "; "; a mismatch puts the copy back. `songEdit` takes `genres` and `moods`; no caller sets them yet
      (pipeline-23/24). No new write path, nothing new kept per file; the app's own write keeps its stamp
      (tested).
- [x] models-6 (2026-12-10): groups of files, each with its source, consent, state and "Delete"; the genre-mood group from
      `niklastshiang/models` at the release `genre-mood-1` (not the task), each file checked by its hash (10). Size: M
      Done: `ModelGroup` (`lyrics`, `genre-mood`) names a manifest, a consent key and a job name; a `ModelStore` is
      one group's. The lyrics' group keeps release 4's keys (`consent`, `failure.<name>`) and job name
      (`models-download`), so an installed app needs no migration; the new group has `consent.genre-mood` and
      `models-download-genre-mood`. Both keep their files in `filesDir/models/` (no name is in both, held by a
      test). The job carries its group in its input; one without it, as release 4 enqueued it, is the lyrics';
      an unknown group builds no worker (the subagent's choice, kept). `Manifest.GENRE_MOOD`: the seven files,
      112,753,830 B; size and SHA-256 of each the same in the spec, in `spikes/genre-mood/models/` and in the
      release's own list (`gh release view`, 2026-12-10). 11 tests, 10 seen red by breaking the code one way at
      a time; "no name in both groups" was not made red. Nothing shows the group yet: app-shell-61.
      Written by a subagent, the diff read by Claude.
      CI was red once on this commit (run 48558430681): `theEnqueuedJobCarriesItsGroupInItsInput` looked at what
      the two workers had been given before the second one was built; WorkManager builds and runs a worker on its
      own task executor, whatever executor the test sets. Fixed the same day: the test waits for the end of both
      jobs and leaves none running (22 of 100 runs failed before, 0 of 300 after; seen red for its own reason
      with the scheduler's input taken out). CLAUDE.md's rule "Background work in tests", missed by the
      subagent and by Claude's reading; a brief for work that touches WorkManager now names the rule.
- [x] identify-16 (2026-12-09): a song that misses only its genre is recognised for it (3). Size: S
      Done: `TagsAndCover` asks `Identifier` once for a song whose genre the bar reads as missing (`checkBar`, the
      one rule) while "Subgenre" is on the bar and the job can fill it (`fillable_items`); done songs become
      due for it; nothing is written. 10 tests, 8 red first; not red: a song with a precise genre, and
      Subgenre off the bar. Asleep until pipeline-23 adds "Subgenre" to `fillable_items`: without that gate
      the job opened every song for a genre it cannot write (`SettingsTest` caught it in the task check).

### Phase 6: the wiring
- [x] genre-mood-8: the memory in `genre_mood`: per stamp, the source, why there is none; Retry and a changed
      file clear it; attempts counted, `Model` ends the listening of a run only (11–13). Size: M
      Built on 2026-12-10, **not reviewed by a second agent yet** (the owner ended the session): `GenreMoodMemory`
      on library-24's table, no change to the database. Each field's outcome is `not_yet`, `asked` (MusicBrainz
      had no genre, the listening is still to come), `found` (not in the file yet: written from the memory),
      `written`, or `cannot_be_heard` (until the file changes or Retry); a failed model is not remembered. It
      moves along with the alignment service's write, the owner's change, the undo and a settled write (one test
      over all four, seen red), and Retry forgets it (seen red). The attempts stay `pipeline`'s.
      Open, before the box is ticked:
      - the job's own write does not move it along yet: that is pipeline-23's, with `remember`, `markWritten`
        and the attempts;
      - an independent review, as tags-25 had.
      Closed on 2026-12-10, by a subagent, the diff read by Claude: two reasons by SPEC-tempo 11 (rule 12 as
      decided, Claude's choice): `cannot_be_heard` for a format without a decoder, `nothing_heard` for a damaged
      or too short song. Every test of the memory seen red by a break of the class, but two: the defaults of a
      song not asked about (no break of the class reaches them) and the attempts' test (it checks
      `PipelineMemory`). A value with "; " in it comes back as two: not mended, because the file joins several
      values with the same "; " (rule 7) and such a value cannot be one there either.
      Independent review (a subagent, 2026-12-10), each finding checked by Claude: `markWritten` reads outside its
      transaction and can overwrite a field remembered meanwhile (to mend); a new name does not forget an `asked`
      genre (rule 11 as decided; to build); the paths test seeds the cover but does not tell a settled undo from a
      settled write by it (to strengthen). Not taken: "no test of the upgrade to 15" (`QueueDatabaseUpgradeTest`
      has it); rows of songs that left the queue stay, as those of every other memory (not new, not this task's).
      All three done on 2026-12-10 (a subagent, the diff read by Claude): `markWritten` marks the fields asked for
      inside its transaction; `forgetAskedGenre` in `forgetNameMisses`; the paths test tells the two settles apart.
- [x] pipeline-23: the job: MusicBrainz's genre and the mood in the run's one write, only while plugged in for the
      mood; new before existing; undo and the app's own write; `fillable_items` adds `Subgenre` and `Mood` in the
      same task, not before (1–3, 6, 8, 14, 15). Size: L
      Built on 2026-12-10 by a subagent, the diff read by Claude.
      `GenreMoodStep` around `TempoStep` around `TagsAndCover`: the mood is heard in `read` (the file is open
      only there), the genre looked up in `find` after the others have recognised the song (`GenreClient`, the
      recording and, when it has no genre of the table, the group; `has_table_genre` in the core). A song not
      recognised was `asked` at once (3; changed after the review). Only the fields a write carried become `written`: `markWritten` would
      have marked a found mood the write did not carry. A model that fails stops the listening until the next
      run (`newRun`, from `LibraryWorker`). `fillable_items` names Subgenre and Mood; the song view's tests
      follow ("9 of 11" without "mood cannot be filled"). Not seen red: nine cases a pass-through also passes
      (each says what stays as it is), the job's path in the memory's paths test, `aSongTheJobLeavesAloneIsNotDue`.
      Independent review (a subagent, 2026-12-10), each finding checked by Claude and mended the same day: the mood
      did not count as work left unplugged (so no run waited for the charger); a song not recognised was `asked` for
      good; 400 stopped the run; a song's 503 waits could pass the job's limit (SPEC-genre-mood 3, as built). Not taken:
      a `Model` error counted against the song (the aligner's is not either). The three tests not seen red were seen
      red then. Not tested: `workLeft` itself (it needs hash-checked model files; `songs()` unplugged is).
- [x] pipeline-24: the service: the heard genre as a second write, its place before the songs that wait for their
      alignment, started for them alone, never with the aligner's models open, the notice counts the songs that
      wait without the battery setting (9). Size: L
      Built on 2026-12-10 by a subagent, the diff read by Claude; reviewed independently the same day, the findings decided in SPEC-genre-mood 9 and mended (order new before existing over both kinds of work, the list read once per loop). As built:
      SPEC-genre-mood 9. Not seen red: the negative cases of `toHear` (an empty stub passed them), the open that
      fails, the wiring tests and rule 15's test (written after the code).
- [x] app-shell-60: Genre and Mood in the song view: what the file says, the source line, the five moods
      translated, why there is none (12, 16). Size: M
      Built on 2026-12-10 by a subagent in a worktree, the diff read by Claude: the drawings' rows, the source line,
      the 30 moods as chips (German from `jamendo.py`), the two reasons and, for the mood, the missing models. Not
      drawn, so worded by the subagent in the tempo's style, for the owner: "nothing heard" and the mood's Opus line.
      Not yet seen on the phone or the emulator.
      Reviewed independently the same day; the findings decided in SPEC-genre-mood 16 and mended by a subagent, the
      diff read by Claude: the source line only while the file holds it, the reason also beside a top category,
      "Aggressiv" and "Entspannt", moods read tolerantly, the filled pill for the missing models.
- [x] app-shell-61: the genre-mood models in the setup and the settings, the notice after the update and its "Not
      now" (10). Size: M
      Built on 2026-12-10 by a subagent, the diff read by Claude, with the in-app half of app-shell-62 (the licences
      screen). "Decided" is kept once per group in the models' preferences: consent, "Not now" or Skip; Delete
      leaves it. Not as drawn: the consent is a dialog, not a sheet (the sheet is experimental); "five moods" is now
      "EffNet and the mood model"; Download buttons on the rows. Seen on the Pixel 6 on 2026-12-11 (the notice,
      the group, the licence line). Changed the same day (owner, "bitte die Auffälligkeit mit dem Laden ändern"):
      the German bar lines said "beim Laden" (while charging) beside the download button "Laden"; Subgenre, Mood
      and BPM now say "am Ladekabel", as the LRCLIB check's line does. The drawing follows; English unchanged.
- [x] app-shell-62: README and the app's licences: the models, their authors and their licences. Size: S
      2026-12-10: the README by Claude (what the app writes, the setup, the downloads, the models with authors and
      licences, what leaves the phone); the licences screen with app-shell-61. The mood head's own paper is not named:
      the MTG's page is read again on the day of the release (decision 1).

### Checkpoint: Complete
- [x] Real files (CLAUDE.md, "Files from elsewhere"): names, genre, mood and the untimed lines written and taken back
      over the owner's music outside the repository, every format; the spike's 1,000 songs once more with the app's
      code, the numbers compared. *2026-12-11, by a subagent on the PC, on copies (the owner's 4,162 files the
      same before and after):* 1,802 files (1,281 MP3, 496 FLAC, 20 M4A, 3 Opus, 2 WAV) through genre and mood,
      names and the untimed lines, each taken back step by step and at once (undo's byte rule emulated, not the
      Kotlin `UndoTaker`): every one byte for byte the original; the audio's md5 the same on all 1,791 written;
      no tag value lost (mutagen), only what SPEC-tags says `lofty` evens out (empty FLAC fields and `COMM`
      texts, `image/jpg` → `image/jpeg`, a `\0\0\0` language → `XXX`). Refused as the specs say: 4 MP3 with
      two `ID3v2` tags (genre, mood, names) and the 2 WAV. Found: 5 MP3 already carrying `USLT`/`SYLT` in the
      language `XXX` keep those frames beside the new ones, and reading gives the old lines (only if lyrics are
      written to a song that has some; `tasks/todo.md`). The spike's songs: 300 of the 1,000 (owner: "aus 300
      reicht auch"; `random.Random(20261211)`), 299 heard: main genre the same as the spike's for 95.7 %, main
      mood 97.7 % (the spike's 997: 96.2 % and 98.7 %), level with the spike against the files' own genres.
- [x] On the Pixel 6, plugged in: a new song without genre and mood gets both without a tap; after some nights no
      song in scope misses them but those of SPEC-genre-mood 12, counted; both found in Symfonium
      **Started on 2026-12-11** (the debug build of 4960c08, then 5edbf38, installed over the owner's release 4;
      owner: "Über die App installieren"; the models' "Laden" tapped by the owner at 08:56, 113 MB in 9 s on an
      unmetered network). Seen, plugged in over USB, without a tap: a real download through the browser
      (`Download/JoshWoodward-Breadcrumbs-01-Swansong.mp3`, CC BY 4.0) became 11 of 11 within two minutes (sound,
      cover, 30 timed lines, three moods, BPM); its genre "Pop-Folk" (ID3v1 code 53) was kept. The service then
      heard the genre of 9 songs in about 11 s each (e.g. SSIO "BWL" Gangsta Rap, Kollegah "Sigma" Trap), one at a
      time, no kill, and ended with an empty loop; the song view showed "Auf diesem Telefon gehört" and the moods as
      German chips. Undo of a heard genre (`Undo Test - Gravity.mp3`): only the genre went back ("Rock"), the
      mood of the earlier step stayed, the source line went; the job leaves the song alone after it.
      Found: (1) **a damaged AAC file reads as "too short"** (`Music/Telegram/apashe_&_cherry_lena_-_take_off.m4a`,
      266 s, ffmpeg reports 8,397 errors): `decode_each` (`core/src/audio/mod.rs:313`) ends at the first
      `Unsupported` from the AAC decoder and returns `Ok` with 0.07 s, so the mood says `TooShort` instead of
      damaged (rule 12), and the tempo and the alignment get the same 0.07 s without an error. *Mended the same
      day (owner, "ja"): SPEC-audio "Damage" amended, every packet error counts as damage and more than half
      damaged makes the file `Unreadable`; the file now gives "damaged: 9566 of 11458 packets do not decode".
      Reviewed by a second subagent; the reset after `ResetRequired` is reached by no decoder in use, so
      untested.* (2) Every write of the service starts a short library run (MediaStore's notice, about 1.5 s),
      which finds nothing due; only noise in the log. (3) A song taken back logs "failed before" (the memory reads
      it as failed on purpose, `PipelineMemory.kt:216`); the wording only. Open here: "after some nights" and
      Symfonium. *Skipped for release 5 (owner, 2026-12-11: "machen wir wann anders"); in `tasks/todo.md`.*
- [x] The owner's sample: of 30 songs picked at random the main genre right for at least 25. *2026-12-11: 28 of 30, the rest "passt grob"
      (owner). The 30 drawn with `random.Random(30)` from the 299 songs of the real-files run above, not from the
      phone (there the app had chosen a genre for only 10 songs; the rest kept their own). Wrong: Sickick "Kill Me
      Slowly" as Contemporary R&B, and Kollegah "Kuck auf die Goldkette 2007" as Grime (owner: rather German
      gangsta rap). Only the hearing, not MusicBrainz's way first, was sampled.*
- [x] `scripts/check.sh full` green, CI green. A mutation run only if the owner asks (ADR 0010). *CI (the full tier)
      green on d9c3fde, 2026-12-11, after the history's rewrite; the commits after it change only the plan.*
- [x] Review with the owner (2026-12-11: "ja", without the hand tries the preparation lists as not done); then
      release 5 (`docs/release-checklist.md`)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| Android stops the service while MAEST holds 788 MB (950 MB for the whole process, genre-mood-6) | High | genre-mood-6 before any wiring: not stopped on 2026-12-10, one song at a time; many songs in a row at the last checkpoint; EffNet, loaded anyway, as the way out |
| The mel bands differ from Essentia's and the genres with them | High | genre-mood-5 against Essentia over the spike's songs before the wiring, 99 % or back to work |
| Symfonium shows "A; B" as one genre | Medium | genre-mood-2 before tags-25; rule 7 goes back to the owner |
| The names' cleaning changes a good title | High | Every word must be junk and one a strong one; the 1,744 real titles before the wiring; undo |
| A new name starts work again and again | Medium | The cleaned name cleans to itself, "Use" is a tap; both tested (SPEC-names 10) |
| The new top categories turn many of the owner's songs from met to missing | Medium | Counted and told before tags-24 |
| `niklastshiang/models` or a file in it changes | Medium | Pinned by tag and hash; a file in a release is never changed or removed |
| Release 4 needs a fix while release 5 is built | Medium | The fix goes to `main` and is merged into `release-5` |
| The update's version 15 reads songs again | Low | As with earlier versions: once, in the background |

## Open Questions

Open in the spec: more moods, after the Jamendo spike (genre-mood-9, owner, 2026-12-09). Waiting for the owner, in
this order: the Symfonium files (genre-mood-2), the Jamendo
spike's page (genre-mood-9, on the owner's other PC, owner, 2026-12-09); the drawings were approved on
2026-12-09. The owner's music is needed for genre-mood-1,
identify-14 and the last checkpoint; the spike's songs for genre-mood-5; the Pixel 6 for genre-mood-6 and the
last checkpoint.
