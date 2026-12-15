# Implementation Plan: release 6, quality control, covers that stay, the icon

Source specs: `SPEC-quality-check.md` (approved by the owner on 2026-12-11, "ja, abgenommen") and SPEC-cover 13
("From release 6 on: the covers found stay", the owner's words of 2026-12-11). Intent:
`docs/intent/quality-control.md`. Spike: `spikes/quality/RESULTS.md` (quality-2). Tasks are named by their module;
their state is kept in `tasks/todo.md`, section "Release 6".

Status: written on 2026-12-11, approved by the owner the same day ("ja").

## Overview

Four parts, the small ones first: the tests' temporary files (they filled the shared `/tmp` today), the covers
that stay, the quality check, then the release. The icon is built already (6a97f1c, 34b5d88). The quality check
begins with the port and its measurement on the PC; the thresholds go to the owner again only if the port misses
the intent's bar.

## Architecture Decisions

- **The branch `release-6`**, merged with `origin/main` before the tag; the tag is `v6`, `versionName` stays 6
  (owner, 2026-12-11; Taaada's `announce.yml` is read from the tagged commit).
- **The check in Rust** (`core/src/quality/`), the scheduling and the memory in Kotlin beside the tempo's; the
  port of Mornye's estimator in a file of its own with its LGPL-3.0 notice.
- **`QueueDatabase` 15 → 16 once**, for both parts that need it: the verdict per file (SPEC-quality-check 5) and
  the covers found per song (SPEC-cover 13).
- **The memories go along in the one place** that moves them to a new stamp; the new one is added there, and
  the test over every path that writes covers it (CLAUDE.md, "Memories").

## Task List

### Phase 1: housekeeping
- [x] The tests' temporary files (2026-12-11): every test of `core/tests/` removes the files it writes under the temp directory (today
      3,241 were left in `/tmp`, 1.8 GB), and `check.sh` points `TMPDIR` and `java.io.tmpdir` at a directory
      of the checkout's `target/`. Size: S
- [x] app-shell-64 (2026-12-11): the undo's wording (found on the phone, 2026-12-11): after one "Take back change" the song
      says the file is as before while an earlier change is still in it; the dialog promises "as before
      <date>". Wording only, drawn for the owner first. Size: S

### Phase 2: the covers that stay (SPEC-cover 13)
- [x] library-28 (2026-12-11): the database's version 16 (the covers found, the quality verdict), migration tested with
      songs in it. Size: S
- [x] app-shell-63 (2026-12-11): the covers found are kept per song across a restart (thumbnails in the app's storage, their
      names and order in the database), shown at once when the song is opened again; dropped as the spec says;
      the room counted with the undo data. Tests: opened again and left on the file's cover writes nothing; a
      change from outside drops them. Size: M

- [x] app-shell-66 (2026-12-11): "Delete undo data" deletes the covers found too (SPEC-cover 13, owner 2026-12-11): their
      files and rows go, the room shown drops to what is left; a song opened afterwards loads its covers again.
      Size: S

### Checkpoint: the covers
- [x] On the emulator, then the Pixel 6: covers found, the app closed and the phone restarted, the song opened:
      the covers are there, nothing was written.
      Done on the Pixel 6 (GrapheneOS, debug build of 276ce8f, 2026-12-11), on a test file made through the media
      index: two archive covers found by the swipe, the song left on its own cover, the app's process stopped
      (`am force-stop`) and started again; the song opened with both covers at once (their dots, no magnifier),
      the first shown 0.8 s after the swipe, and the file's size, `date_modified` and `generation_modified` were
      the same before and after. The phone was not restarted (GrapheneOS asks for the owner's PIN after a
      restart); the covers live in the app's storage and database, which a process restart already reads anew.
      The settings offer "Rückgängig-Daten löschen" with the new sentence; the dialog was cancelled, not run.

### Phase 3: the quality check (SPEC-quality-check)
- [x] quality-3 (2026-12-11): the port of Mornye's `estimate_spectral_cutoff` with its tests (Mornye's cases, built spectra
      with an edge at 16, 19 and 22 kHz). Size: M
- [x] quality-4 (2026-12-11): `check_audio`: three windows, the spectrogram with `rustfft`, the estimate, the damage count;
      `quality_verdict` with the check (rules 2, 3; the tables at every boundary). Size: M
- [x] quality-5 (2026-12-11; real lossy 1.01 % red, to the owner): the measurement of success criterion 2 on the PC with the Rust port over the spike's corpus
      and fakes; the thresholds kept or moved (the owner asked only if the bar is missed). Size: S
- [x] pipeline-25 (2026-12-11): the check in the job at the charger, new songs first, then the existing ones; the memory
      moved along every write path, the trigger test (rules 1, 5, 6). Size: M
- [x] app-shell-65 (2026-12-11; texts approved instead of drawings): the light and its line in the list and the song view; "not checked yet" and "cannot be
      checked for this format"; the licences screen names Mornye. Drawn for the owner first. Size: M

### Checkpoint: the check
- [x] On the Pixel 6 at the charger: a known fake red with its line, a real FLAC green, a damaged file yellow or
      red with its count; the time per song measured (success criterion 3).
      Done 2026-12-11 (debug build of 276ce8f, USB power): a FLAC made from an MP3 at 128 kbit/s (a test file,
      deleted afterwards) red, "Das Spektrum endet bei 16,5 kHz, typisch für eine MP3 mit 128 kbit/s."; a real
      FLAC green, "Beschädigung und Fake-Qualität: nichts gefunden."; a damaged AAC file of the library red,
      "Die Datei lässt sich nicht lesen." (ffmpeg finds 3,235 bad packets of its 11,458 on the PC, and the
      tempo and the heard genre had already failed on it). The check's time on the phone, over the first 34
      songs: median 319 ms, p95 426 ms, at most 550 ms (target: under 1 s). On the PC, every one of the
      library's 20 AAC/M4A files: 18 green, 1 Opus in MP4 (cannot be checked), 1 the damaged file above. The
      take back on the test file said "Zurückgenommen: die Änderung vom 11. Dez. 2026." and kept the verdict;
      the licences screen lists Mornye with what was taken and LGPL-3.0.

### Phase 3b: from the release review (2026-12-11)
- [x] checks (2026-12-11): `check.sh` gives the JVMs a temp directory that stays (`target/tmp/jvm`, files older than a day
      removed at the start); the per-run one made every run start a new Gradle daemon (13 were running).
      Run once as CI runs it, and a failure made to fail. Size: S
- [x] quality-6 (2026-12-11): the cutoff judged only below 95 % of half the sample rate (a 32 kHz FLAC was red); at most
      15 minutes decoded when the length is unknown (SPEC-quality-check 2). Size: S
- [x] app-shell-67 (2026-12-11): the covers kept are not lost by a race (SPEC-cover 13): the swipe waits for the restore;
      kept against the stamp at that moment; the archive's kept covers stay when it was not asked to the
      end; `remember` in one transaction. Size: S
- Left as known, with reasons: a Rust panic in the check counts as an attempt of the song (the test pins it;
  no reachable panic found); one memory query per song when the list is built (a primary-key lookup; to be
  measured on the phone with the owner's library before the tag).

### Phase 3c: from the second review (2026-12-15, the fixes of 3b and the range read again)
- [x] app-shell-68 (2026-12-15): opening a song removes no kept cover (SPEC-cover 13): `CoversFound.open` reads only;
      a stamp from an index row that is behind (after a write of the job, the service or the owner, or a
      settled write) deleted every kept cover. Size: S
- [x] app-shell-69 (2026-12-15): a picture picked while the kept covers are still read waits for them (SPEC-cover 13).
      Size: S
- [x] quality-7 (2026-12-15): the limit for a file of unknown length in samples, the buffer reserved once
      (SPEC-quality-check 2). Size: S
- [x] checks (2026-12-15): the ONNX Runtime for the host tests is cached in CI and its download retried for longer
      (run 48860603969 was red for four answers 429 of Maven Central within 7 s); gitleaks' download too.
      Run once as CI runs it, and a failure made to fail. Size: S
- [x] docs (2026-12-15): the stale wording the documents' review found (SPEC-app-shell, SPEC-audio, SPEC-quality,
      SPEC-quality-check, SPEC-cover 12, CAPABILITY-MAP, ADR 0003 and 0004, the intent, the checklist's lines
      for release 6); `tasks/todo.md`'s release 6 entries.
- Left as known, with reasons: the check of a song that says its length decodes to three quarters of it
  without a limit in time (memory is bounded by the windows; a mix of three hours takes its time at the
  charger); a file that claims more frames than it holds reads "could not be measured"; the upgrade
  test counts 7 of the 14 tables (the migration only adds tables).
- For the owner: a song that failed or was taken back is never checked and says "not checked yet" for
  good (`QualityDue` leaves it out; SPEC-quality-check 6 does not say so).

### Checkpoint: the second review's fixes, on the Pixel 6 (2026-12-15)
- [x] A debug build of 6ad128e (signed with the owner's key) installed over the owner's data (the debug build
      of release 5's code): the list, the weeks and the settings kept; the 34 verdicts of 2026-12-11 were
      still there and no song was checked again. Cold start 1.2 s (four starts, 1,195 to 1,214 ms).
      Five test files made on the PC and pushed into `Music/TiggidyTest/` (removed afterwards), a run by
      "Synchronise now" at USB power:
      a FLAC made from an MP3 at 128 kbit/s: 190 ms, cutoff 16,764 Hz, red, "Das Spektrum endet bei 16,8 kHz,
      typisch für eine MP3 mit 128 kbit/s." (the verdict had followed the job's write of genre and mood);
      a FLAC of white noise at 44.1 kHz: 196 ms, "Top", "Beschädigung und Fake-Qualität: nichts gefunden.";
      a FLAC at 32 kHz: 122 ms, cutoff 16,000 Hz, "OK" from its metadata and not red (quality-6);
      a FLAC at 192 kHz without a length (16 minutes): 355 ms, "das Spektrum ließ sich nicht messen", no
      kill, no crash (quality-7); an MP3 of one hour without a length: 1,074 ms (over the target of 1 s; the
      15 minutes decoded). The process's memory peaked at 397 MB (PSS) over the whole run, the hearing of
      genre and mood included.
      The stop at 20 %: the battery at 9 %, "unplugged" set by `dumpsys battery unplug` (read before, reset
      after; the phone turned its battery saver on and off by itself): "Synchronise now" ran and handed
      over no song; plugged in again, all five ran.
      The icon in the system's app info, light and dark: whole, no holes. The themed icon was not looked at
      (the owner's launcher).
      The covers that stay were not tried again: of four test songs (Swansong, Stickybee, Sigma, Bunker)
      none has a second cover at the archive, so nothing was there to keep; the swipes wrote nothing (the
      files' checksums the same). The checkpoint of 2026-12-11 stands; app-shell-68 and app-shell-69 are
      held by their tests only.
      The memory query per song when the list is built: 41 songs in the phone's index, nothing to measure.
      Seen on the way, for the owner: new songs arriving while the list stands at its top appear above the
      first row shown (the list keeps its place), so the list looks unchanged; the last line of the bar's
      legend ("Fehlt, das kann diese Version noch nicht ergänzen") is cut off at the dialog's lower edge;
      the dialog of "Synchronise now" says the BPM are measured only at the charger, not that the quality
      check is, and says nothing when the battery is already under 20 % and unplugged.

### Phase 4: the release
- [x] F-Droid's rules read on the day (2026-12-15; `tasks/todo.md`, "Release 6: preparation"); what they ask of
      release 6 is with the owner.
- [x] (2026-12-15) `docs/release-checklist.md`; the release's name `Release v6: <catcher>` and its first paragraph, and the
      README's changes, approved by the owner before the tag.

## Risks and Mitigations

| Risk | Mitigation |
|---|---|
| The Rust port measures other cutoffs than the Python one | quality-5 measures again before the check is wired |
| A real file marked red (a false alarm) | yellow when unsure; the owner's judged fakes counted; the line says why |
| Encoders other than lame cut elsewhere | the line names the measured frequency, not a verdict on the source |
| The check takes longer than the target on the small cores | measured on the Pixel 6 (checkpoint); fewer windows if needed |

## Open Questions

- Settled by the owner on 2026-12-15:
  - the title: "Release v6: Your FLAC was an MP3 in disguise" ("find ich gut. Häng noch 'in disguise' an");
  - "Release v6", with the "v" ("Titel mit v"); CLAUDE.md and the checklist say so now.
- Asked of the owner on 2026-12-11, not yet answered: the first paragraph proposed: "At the charger,
  Tiggidy Taggidy now looks past the label: it reads each song's spectrum and decodes it, and a
  "lossless" file that was once an MP3, or a file with damaged places, turns the quality light
  yellow or red with one line that says why. Covers found by the swipe now stay with the song,
  across restarts."
- The memory query per song when the list is built: 41 songs in the phone's index on 2026-12-15, nothing to
  measure there; one query for all songs stays an idea for a large library.
