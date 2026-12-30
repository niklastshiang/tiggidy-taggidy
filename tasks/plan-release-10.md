# Implementation Plan: release 10, faster, more tags, better words

Begun on 2026-12-28, stacked on release 9 (`claude/project-thread-ifqxfz`). The owner's words: "v10 für Geschwindigkeit und weitere
Tags und bessere Texte". Each part was built on a branch of its own; on 2026-12-28 the four that were ready (#9, #10, #11, #12)
were brought together on one branch and checked as a whole. Speed is still to come: it waits for measurements on the owner's
machine.
## More tags (`SPEC-more-tags.md`, drawing `docs/drawings/release10/`)

Chosen by the owner on 2026-12-28 from a card: album artist, disc number, loudness, all off at first.

- [x] **tags-26**: read and write the three; the bar's items.
- [x] **identify-23**: the release's artist and the song's disc; the one more search for songs recognised before.
- [x] **loudness-1**: the measurement in Rust.
- [x] **loudness-2**: the memory, the step in the job, the songs left (database version 24, index read version 6).
- [x] **app-shell-158**: the switches, the setup's step, the song view, the suggestions, the undo card and the log.

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone.

## A number for new songs (`SPEC-new-songs-badge.md`, drawing `docs/drawings/release10/new-songs-badge.png`)

The owner's idea of 2026-12-28; its own branch and pull request, stacked on the tags' because both raise the database's version.

- [x] **library-88**: which songs the owner has seen (database version 25).
- [x] **app-shell-159**: the number on Songs, in the pill and at the corner.

Its phone steps are in the spec.

## The texts (`SPEC-music-tone.md`)

- [x] 30 texts with a touch of music, chosen by the owner on 2026-12-28; the page "What the app is doing" keeps the plain ones.

## Cover sizes (`SPEC-cover-steps.md`)

- [x] **app-shell-160**, **cover-7**: steps of 500, 800 and 1000 px, and the songs due for a larger one.
- [x] **app-shell-161**, **cover-8**: the upper limit as a setting, off at first.

## Open phone and eyes steps

- [ ] Time and heat of the loudness measurement beside the tempo's; whether the two should share the decoding.
- [ ] One song per format in Symfonium: the album artist, an album of two discs, the loudness with ReplayGain on.
- [ ] Real files from several sources (CLAUDE.md, "Files from elsewhere"): the three written into MP3, FLAC, M4A, Ogg and Opus files
      other programs made.
- [ ] Switching the items on with a full library: how many songs become due, and how the run gets through them.
- [ ] The bar with fourteen segments in the list at font scale 1 and 2.
- [ ] The longer titles of the setup, the status card and the cover swipe at font scale 1 and 2 (`SPEC-music-tone.md`).
- [ ] The number on Songs (`SPEC-new-songs-badge.md`) and the cover sizes (`SPEC-cover-steps.md`): the lists at the end of the specs.
- [ ] The upgrade from release 9's database (version 23 to 25 in one step) with the owner's library.

## Towards the release

- [x] The code of the four parts reviewed by a reviewer without knowledge of the sessions (2026-12-28). Mended: a loudness that was measured
      and not written is work left; a tag the write would refuse is known before the measurement (the BPM too); "Look for suggestions"
      moves the memories of the tempo and the loudness along; an album's songs are found by the album artist the write gives.
- [x] The number, the news window, the notes as a draft, the README, the checklist, the lessons.
- [x] The catcher chosen by the owner (2026-12-29, "Lyrics in double time"; the day before it was "Turn it up? No need").
- [x] The first paragraph shown to the owner (2026-12-29).
- [ ] The phone steps above, with the owner's yes of 2026-12-28 (a test app beside his, one test song changed); the results in the notes and the README.
- [ ] Speed: built as planned below (`SPEC-lyrics-speed.md`, 2026-12-29); its measurements on the owner's computer and the phone are open.

## The round on the phone, in its order

The owner's yes (card, 2026-12-28) covers this round only: a test app beside his app, it may read the songs, it may change one test song.
No title, artist or folder name of his songs goes into a report or a picture.

1. **Build** in WSL on the PC that built release 9's test app: its debug key has to be the same, or the update over that app is refused.
   `./gradlew -Ptiggidy.idSuffix=.r8test :app:assembleDebug` on this branch's green commit. If the test app is gone from the phone, the tag `v9` is
   built and installed first in the same way, opened, and left until its list is there.
2. **Before the update:** the test app stands on "Ask first" (Settings, "Work"); it stays there for the whole round, so that no song of the
   owner is written. Name, size and time of every audio file are listed (`adb shell`, kept on the PC, not in the report).
3. **The update** (database 23 to 25): it opens, the news shows release 10 only, all songs are there, no number on Songs, the three tags are off,
   "Make large covers smaller" is off, the setting of the cover step is as it was.
4. **The look:** news, settings page "Your bar" and "Cover", the list with fifteen items on, a song; German at font scale 1 and 2, dark once. The
   phone's own settings are read first and put back.
5. **The test song** (made for it, with a title, an artist and an album, without the three tags) is pushed and scanned: the number on Songs is 1,
   stays while the list is looked at, is gone after leaving it.
   The badge on Suggestions with another place open, font scale 1 and 2: not cut (it was in release 9); the ripple when a place is touched.
6. **At the charger**, with the three tags on: how many songs became due; the loudness of about 50 songs is measured (time per song from the run
   journal, battery temperature before and after from `dumpsys battery`). The test song's loudness is accepted alone: the values are read back from
   the file, the audio is the same, then undo: SHA-256 as before.
7. **A cover over 1200 px** in the test song, "Make large covers smaller" on: the suggestion makes it smaller; accepted, then undone byte for byte.
8. **After it:** the list of step 2 again, no other file changed; the test song deleted, the phone's settings back, WLAN debugging off.
9. **With the owner:** the test song in Symfonium with ReplayGain on, before step 6 undoes it.

**Done on 2026-12-29** on the Pixel 9 Pro XL with 6610f845: steps 1 to 4, 7 and 8; of step 5 the badge in large type.
All 1,586 audio files have their size and time of before. Of step 6 only the counts: of 735 songs 57 miss the album artist, 52 the
disc number, 722 the loudness; 275 instead of 310 songs reach the bar, now that 800 pixels count. Nothing was measured or written of
the three tags, because the job waits for a network Android calls connected, and the firewall there replaces certificates. The
owner tried both with the draft release's APK on another network the same day: the models were ready, and one song's loudness was
written. Album artist and disc number are still unwritten on a phone. Three faults of the
display were mended afterwards (bf325a57). Step 9 is open.

## Speed (`SPEC-lyrics-speed.md`): HTD_16k and the service's faster cores

Planned on 2026-12-28 on branch `claude/lyrics-speed`, on top of PR 13 (head b686357f, merged here; its CI is green) with the
spec and the two spikes (`spikes/speed`, `spikes/affinity`) merged in. The spec was approved by the owner on 2026-12-28, and so
was **this plan, on 2026-12-28** ("ja"), with steps 1 to 3 to begin at once. Tasks are in `tasks/todo.md`.

### Order and why

The two things that can sink the change come first. (1) The core with HTD_16k has to meet the accuracy limits on the owner's
computer (the spike measured its own program, not the core). (2) Choosing cores and reopening sessions rests on one probe on one
phone. The model file, the upgrade and the texts follow: they are known work.

Every task: tests first, each seen red for the right reason, those that cannot be listed (spec, *Testing Strategy*);
`scripts/check.sh fast` after a change and `scripts/check.sh task` before its commit. A single Rust test file runs in the toolbox
with `source scripts/env.sh; source scripts/onnxruntime.sh; provide_onnxruntime; cargo test --test <name>`, app tests with
`./gradlew :app:testDebugUnitTest --tests '*<class>'`. A commit that deletes a test file or takes assertions out of one says so
(`Test-deleted:`, `Tests-removed:`). The branch is not installed over the owner's app between lyrics-18 and models-47: the core
asks for `htd_16k.onnx`, which the manifest does not name yet.

### Phase 1: the core with HTD_16k (risk 1)

- **lyrics-18: HTD_16k separates, htdemucs is gone** (rules 1 to 3).
  - Goal: the separation of `spikes/speed/bench/src/htd.rs` in the core, as the only one, with lean memory; progress and cancel per chunk.
  - Files: `core/src/lyrics/separate.rs` (rewritten), `align.rs` (step count), `ffi.rs` (file name); `core/src/models/networks.rs`,
    `mod.rs` (the input's name read from the file), `ffi.rs` (`ModelKind`); debug bench `ModelBench*.kt`, `ModelsDebug.kt` and their
    tests; `core/examples/separate_compare.rs` removed, `evaluate_lyrics.rs`; `core/tests/lyrics_separate.rs`, `lyrics_align.rs`,
    `lyrics_ffi.rs`, `models_run.rs`; `docs/adr/0003-versions.md` (`rustfft`'s purpose).
  - Tests first: `htd_inverse_gives_a_low_sound_back`, `htd_stft_has_torchs_unscaled_height`,
    `htd_chunks_do_not_overlap_and_the_output_has_the_songs_length`, `htd_network_output_of_another_size_is_an_error`,
    `progress_counts_chunks_then_pieces`, `cancel_between_chunks_stops`.
  - Acceptance: no htdemucs code path is left; the separator is closed before MMS opens (existing test); floors and limits untouched.
  - Check: `scripts/check.sh task`.
- **lyrics-19: pass A leaves out pieces without vocals** (rules 4 to 6). After lyrics-18.
  - Files: `core/src/lyrics/align.rs`; `core/tests/lyrics_align.rs`.
  - Tests first: `a_piece_more_than_40_db_below_the_loudest_is_left_out`, `a_piece_exactly_40_db_below_is_run`,
    `silent_vocals_leave_nothing_out`, `mms_is_not_run_on_a_left_out_piece`, `a_left_out_piece_keeps_the_later_lines_times`,
    `pass_b_runs_every_piece`.
  - Acceptance: the level is taken before normalising; a left-out piece is all blank with the computed number of frames and counts
    as a step.
  - Check: `scripts/check.sh task`.
- **lyrics-20: the core's own path measured on the owner's computer** (success criteria 1 to 3). After lyrics-19.
  - Goal: `core/examples/evaluate_speed.rs` (not in CI). For the 132 pairs the passes are computed once per song and every text is
    aligned on them, so `align.rs` gets a seam between emissions and alignment that the product path uses too.
  - Files: the new example, `align.rs`, `ffi.rs`; rows for `spikes/speed/table.py` and `wrong_table.py` under the way `core`, beside
    copies of the stored `demucs` rows. Needs `spikes/speed/work/` of the main checkout (git-ignored, not in a new worktree),
    `models/` (`models.sh`) and the 12 songs.
  - Tests first: the existing alignment tests hold the seam (a refactor, not seen red). On the real files:
    `core_gives_the_spikes_times_over_real_songs` (every start within 20 ms of `htd-skip40`),
    `computed_frame_count_equals_the_networks` (full and short pieces, real MMS), the limits of criterion 1, at most 9 of 132 wrong
    texts, and `check_lyrics` replacing only Run This Town.
  - Acceptance: the figures are written into `tasks/todo.md`, song names only as in the spike's files.
  - Check: the program's output; `scripts/check.sh task`.

**Checkpoint `lyrics` (accuracy):** criteria 1 to 3 met, checks green. A missed limit stops the plan and goes to the owner; no
limit is moved.

### Phase 2: the faster cores, with reopening (risk 2)

- **lyrics-21: the core rule** (rule 8, steps 3 and 5, and its fallbacks).
  - Files: new `core/src/lyrics/cores.rs` (a pure function, and a trait for the kernel with the real one through
    `rustix::thread` and `cpuinfo_max_freq`); `core/Cargo.toml` (`rustix` direct, feature `thread`, the version checked on crates.io
    that day), `Cargo.lock`, `docs/adr/0003-versions.md`, licences asset if the version changes; `core/tests/lyrics_cores.rs`.
  - Tests first: `two_faster_of_six`, `four_faster_of_eight`, `all_equal_keeps_four_threads`, `one_faster_core_keeps_four_threads`,
    `unreadable_frequency_keeps_four_threads`, `unreadable_allowed_set_keeps_four_threads`, `a_failed_restriction_keeps_four_threads`.
  - Acceptance: no `unsafe`; each fallback says which case it was, with the mask.
  - Check: `scripts/check.sh task` (`cargo deny`, licences).
- **lyrics-22: a thread of its own per song, restricted before the first session** (rule 7; rule 8 up to the first piece).
  - Files: `core/src/lyrics/ffi.rs`, `align.rs`, `cores.rs`; `core/tests/lyrics_cores.rs`, `lyrics_ffi.rs`.
  - Tests first: `the_callers_cpus_are_untouched_after_success_error_cancel_and_panic`, `a_panic_reaches_the_caller`,
    `a_thread_that_cannot_start_runs_on_the_caller_with_four_threads` (not named in the spec's table).
  - Acceptance: both lyrics sessions get one thread per CPU of the last read; genre and mood unchanged.
  - Note: `spawn_scoped` drops its closure when it fails, so what the song needs is lent to it, not moved.
  - Check: `scripts/check.sh task`.
- **lyrics-23: the check before each piece, reopening, at most 8** (rules 8 and 9). After lyrics-22.
  - Files: `cores.rs` (a wrapper around each step's network that holds its own session and opener, so only that step's is
    reopened), `align.rs`, `ffi.rs`; what the log says and each reopening's time leave the core through a new `Progress` method
    (the core has no logger; see *Open*), logged by `pipeline/AlignmentLoop.kt` and `debug/LyricsDebug.kt`;
    `core/examples/evaluate_speed.rs` (2 threads, 4 threads, a reopening between).
  - Tests first, over a fake kernel that behaves as the probe saw (a move gives every thread the whole new set) and fake sessions:
    `a_changed_set_reopens_once`, `an_unchanged_set_never_reopens`, `a_move_in_the_middle_of_a_song_still_gives_the_whole_song`,
    `a_reopening_without_faster_cores_uses_four_threads_unrestricted`; bounded reopenings for a kernel that gives less than asked,
    one that keeps the requested mask across a move, one that fails every read, and a set that changes between read and restrict;
    `reopenings_stop_at_eight`, `only_the_steps_session_is_reopened`, `a_failed_reopening_is_a_model_error`,
    `a_reopening_does_not_change_the_result`; on the Kotlin side that a note reaches the log.
  - Acceptance: a read that fails before a later piece changes nothing; same lines with and without a reopening, starts within
    20 ms, also with the real models.
  - Check: `scripts/check.sh task`, the host program.

**Checkpoint `lyrics` (cores):** checks green; a fresh-context review of phases 1 and 2. Proposed by this plan, not in the spec:
a first look on the Pixel 6 with a test app beside the owner's (models pushed by adb): the notes in the log, screen off and
locked over an existing restriction, the app opened and left, and whether `/proc/<pid>/status` is readable. It needs the
owner's yes and the phone.

### Phase 3: the model file and phones that have the Demucs file

- **models-47: `htd_16k.onnx` from `lyrics-2`** (rule 10; rule 20's `groupOf`). After the accuracy checkpoint.
  - Files: `models/Manifest.kt` (a URL per file), `shell/settings/SettingsState.kt` (`groupOf`); `ModelStoreTest`,
    `SettingsStateTest` and the tests that name the 441 MB or `htdemucs.onnx` (`SetupFacts*`, `SetupFlow*`, `SettingsWiringTest`,
    `SettingsRouteTest`, `ModelsDebugTest`).
  - Tests first: `manifest_pins_htd_16k`, `each_file_has_its_own_url`, `htd_16k_is_in_the_separation_row`.
  - Acceptance: group total 382,334,975 B; the MMS files' URLs unchanged; **the file downloaded once from the app's URL has the
    pinned size and SHA-256** (published 2026-12-28; checked again here and written into `tasks/todo.md`).
  - Check: `scripts/check.sh task`; `curl` into an empty folder and `sha256sum`.
- **models-48: the old file goes** (rule 13).
  - Files: `models/ModelStore.kt`, `TiggidyApp.kt`, `library/LibraryWorker.kt` (at every run, also one that ends for a missing
    permission); `ModelStoreTest`, `LibraryWorkerTest`.
  - Tests first: `the_old_files_are_deleted`, `the_genre_mood_files_stay`, `delete_models_removes_the_old_files`,
    `deleting_the_old_file_enqueues_nothing`, `deleting_the_models_enqueues_nothing`, `a_failed_delete_is_tried_at_the_next_start`.
  - Acceptance: exactly three fixed names (file, part file, stored failure), never "what the manifest does not name".
  - Check: `scripts/check.sh task`.
- **models-49: the missing file is asked for without a tap** (rules 11, 12; the download part of 15; the triggers table). After models-48.
  - Files: a function beside `ModelDownloadScheduler.kt`, `TiggidyApp.kt`, `LibraryWorker.kt`; tests in `models/` and
    `LibraryWorkerTest`.
  - Tests first: `an_update_with_consent_enqueues_the_missing_file`, `no_consent_enqueues_nothing`,
    `a_permanent_failure_enqueues_nothing`, `only_the_missing_file_is_downloaded`, `the_apps_own_download_does_not_enqueue_again`,
    `a_partial_file_enqueues_the_download`, `a_passing_failure_enqueues_the_download`,
    `a_read_that_throws_enqueues_nothing_and_is_tried_later`, `synced_lyrics_off_enqueues_nothing`, `a_stopped_download_resumes`
    (holds behaviour that exists).
  - Acceptance: unique work, `KEEP`, unmetered; `mms.onnx` not fetched again; a throw at start does not take the process down.
  - Check: `scripts/check.sh task`.
- **models-50: a library run after the download** (rule 15). After models-47.
  - Files: `models/ModelDownloadWorker.kt` and its factory, `TiggidyWorkerFactory.kt`; `ModelDownloadWorkerTest`.
  - Tests first: `a_finished_lyrics_download_enqueues_one_library_run` (not after a failure or a stop, not for genre and mood),
    `its_run_is_appended_behind_a_running_follow_up_and_runs_after_it`, `its_run_replaces_a_cancelled_chain`.
  - Acceptance: follow-up, not manual, `library-follow-up`, `APPEND_OR_REPLACE`.
  - Check: `scripts/check.sh task`.
- **models-51: the record of what a download has to fetch** (rule 16, the store). After models-49.
  - Files: `models/ModelStore.kt`; `ModelStoreTest`.
  - Tests first: `delete_models_drops_the_record`; written when a download is asked for and none is there, kept while files
    arrive, gone when all are ready.
  - Acceptance: without a record the files that are not ready count.
  - Check: `scripts/check.sh task`.
- **pipeline-53: songs across the change** (rules 14, 15, 18; the Kotlin half of rule 8's failed reopening).
  - Files: tests only, unless one is red: `AlignmentLoopTest`, `AfterRunTest`, `QueueDatabaseUpgradeTest` or `PipelineMemoryTest`.
  - Tests first: `a_waiting_song_stays_waiting_without_the_new_file`, `a_waiting_song_is_aligned_after_the_download` (the "work
    left" rule), `aligned_lines_wait_for_the_new_file_before_they_are_written`, `an_update_aligns_no_finished_song_again`,
    `a_model_error_in_the_middle_of_a_song_leaves_it_waiting`. Most hold behaviour that exists: listed as not seen red, or made
    red by a mutation that is then taken back.
  - Check: `scripts/check.sh task`.

**Checkpoint `models`:** an upgrade over the old files on the emulator or in a test: old files gone, one file fetched, one run
appended, the waiting song aligned.

### Phase 4: what is seen

- **app-shell-176: the row while synced lyrics are off** (rule 12). After models-47.
  - Files: `SettingsState.kt` (`modelRows`, `SettingsInput`), `SettingsWiring.kt`; `SettingsStateTest`.
  - Test first: `synced_lyrics_off_the_row_reads_not_downloaded_and_offers_download`.
  - Acceptance: only for the lyrics' group; part file and failure read as before. Check: `scripts/check.sh task`.
- **app-shell-177: the step and the notice name what is missing** (rule 16). After models-51.
  - Files: `SetupFacts.kt`, `Requirements.kt`, `SetupTexts.kt`, `SetupScreen.kt`, `ListTexts.kt`, `ListParts.kt`, the list's state,
    strings in both languages.
  - Tests first: `after_an_upgrade_the_notice_names_26_mb` (step and notice, part file empty and not, both languages, no "382",
    one model in the title), `a_new_install_does_not_fall_back_to_waiting_between_files`, `the_separation_row_counts_its_file_alone`,
    and the layout in native graphics mode.
  - Acceptance: 26 MB on an upgrade; the delete dialog still names the whole group. Check: `scripts/check.sh task`.
- **app-shell-178: the names and the licence lines** (rule 20, *Licence and attribution*). After models-47, not beside app-shell-177 (same files).
  - Files: `values` and `values-de` (`settings_model_separation`, `models_licences`, `licences_model_htdemucs` renamed),
    `LicencesScreen.kt`; `SettingsScreenTest`, `SetupModelsLayoutTest`, `SetupStepScreenTest`, `LicencesScreenTest`.
  - Test first: `no_string_names_demucs` (both languages).
  - Acceptance: the spec's EN and DE sentences word for word. Check: `scripts/check.sh task`; screenshots read on the phone or emulator.
- **app-shell-179: the papers and the news** (rule 20, the rest; decision 3).
  - Files: `README.md` (every place rule 20 names; drafts to the owner first), `SPEC-lyrics.md`, `SPEC-models.md`,
    `SPEC-app-shell.md`, `SPEC-genre-mood.md` (the rights-holder exception; `lyrics-2`), `CAPABILITY-MAP.md`, `docs/adr/0003`,
    `0004`, one sentence in a point of `news_10` (limit stays 5), `tasks/release-10-notes.md`.
  - Test first: none new; `NewsEntriesTest` and `NewsLayoutTest` hold.
  - Acceptance: no live document names Demucs or 441 MB; past specs and spikes unchanged. Check: `rg -i "demucs|441 ?MB"`,
    `scripts/check.sh task`.

**Checkpoint `app-shell`:** `scripts/check.sh task` green, coverage as CONSTRAINTS.md says (criterion 6); the branch's `full` tier in CI
once it is pushed (the owner asks for the push).

### Phase 5: on the phone, and with the owner

- **lyrics-24: the real app on the Pixel 6** (criterion 4). Needs phone and owner.
  1. **Before any update of the install that is measured:** the three songs of 4 minutes timed with release 9, time and `VmHWM`.
  2. The release build of this branch: the same songs, app in the background, screen off, on the cable, at most 30 degrees,
     the process new before each; then one song with the app opened and left in the middle, the reopenings and their times from the log.
  3. **Added to the spec's conditions:** one song with the screen off and the phone locked for the whole song, well past the 70 s
     the probe covered, with the notes showing which cores it kept.
  - Acceptance: each within 6 minutes and 1.5 GB; figures in `tasks/todo.md`; the display is put to sleep afterwards.
- **app-shell-180: the upgrade from release 9 with the models present** (criterion 5). Needs phone and owner; the old version must
  be on the phone with its models first, so it is prepared together with lyrics-24 step 1.
  - Acceptance: old file gone, 26 MB fetched on Wi-Fi from `lyrics-2` without a tap, the notice says 26 MB, a waiting song timed.
- **app-shell-181: the texts the owner settles** (*Open points*). After lyrics-24.
  - The time per song (`setup_battery_text`, `sync_cost`, `settings_work_check_sub`, both languages, README, `docs/wording.md`;
    Claude recommends the measured figure, rounded up), the reworded EN licence line, the notice's title, the news sentence.
  - Acceptance: the owner's yes; no "about 10 minutes" left unless that is the figure. Check: `scripts/check.sh task`.

### Side by side

- The core is one lane, in order: lyrics-18, 19, 20, 21, 22, 23 (the same files).
- After the accuracy checkpoint, beside lyrics-21 to 23: models-47, then a chain models-48, 49, 51 (same files), with models-50
  and app-shell-176 beside it, and pipeline-53. Then app-shell-177, 178, 179 one after the other (strings, README).
- lyrics-18 and models-47 both touch `ModelsDebugTest`. lyrics-23 and pipeline-53 both touch `AlignmentLoop`'s tests.
- One heavy build at a time on the owner's computer; a worktree's Rust `target` is over 10 GB and does not fit beside others in `/tmp`.

### Every rule of the spec, and its task

| Spec | Task |
|---|---|
| Rules 1, 2, 3 | lyrics-18; 1 over real audio: lyrics-20 |
| 4, 5, 6 | lyrics-19; frame count with the real MMS: lyrics-20 |
| 7 | lyrics-22 |
| 8 | lyrics-21 (rule, fallbacks), 22 (before the first session), 23 (before each piece, reopening, cap, log); song stays waiting: pipeline-53 |
| 9 | lyrics-23 |
| 10, *The model file* | models-47; *If a source is gone*: no new code (existing failure handling), the SPEC-genre-mood exception: app-shell-179 |
| *Licence and attribution*, decisions 1 and 2 | app-shell-178, 179 |
| 11 | models-49 (decision 3, the consent carries over) |
| 12 | models-49 (no enqueue), app-shell-176 (the row) |
| 13 | models-48 |
| 14 | pipeline-53 |
| 15 | models-49 (stopped, resumed), 50 (the run), pipeline-53 |
| 16 | models-51, app-shell-177 |
| 17 | nothing to build |
| 18 | pipeline-53 |
| 19 | nothing changes; the existing floor tests, lyrics-20 (132 pairs) |
| 20 | models-47 (`groupOf`), app-shell-178, 179, 181; code names: lyrics-18 |
| Triggers | models-49, 50 |
| CLAUDE.md: work left, reads that decide | pipeline-53, models-49, models-48 |
| Success criteria 1, 2, 3 / 4 / 5 / 6 | lyrics-20 / lyrics-24 / app-shell-180 / every checkpoint |
| Open points | app-shell-181; *Not verified*: the cores checkpoint and lyrics-24 |

### Overlaps

- **PR 13:** its `news_10` has five points, the limit; `tasks/plan-release-10.md`'s phone round uses a test app that upgrades from
  release 9, which app-shell-180 can join. Its head still moves: merge it in again before building.
- **PRs 14 to 19** (releases 11 and 12, all on PR 13's branch): strings, `SettingsState`, the list, README. #19 adds nine
  languages, so renamed and new strings need them when the two meet; #16 changes the settings' look. Their task numbers
  (app-shell-162 to 175, library-89 to 91) are left free here.

### Decided with the plan's approval (owner, 2026-12-28)

1. **The log of rules 8 and 9:** the core has no logger. Its notes go through `Progress` to Kotlin (no new dependency; the
   UniFFI interface changes).
2. **The cap of 8:** only real reopenings count. Acting at a step's boundary, when no session is open (before MMS), does not.
3. **The first session:** rule 8 acts "before the song's first session"; a set that changes between the separator's last chunk
   and the opening of MMS needs no reopening, MMS opens with the new count.

### Open (to settle before or while building)

The numbers go on from the three decided points. The owner's app on the Pixel 6 is still version 7 (2026-12-28); it must be
on version 9 before the comparison of lyrics-24 and app-shell-180.

4. **lyrics-24:** which install measures release 9 and the branch (the owner's own app writes his songs; a release build cannot
   take pushed model files), and which three songs.
5. **Reading a release build:** whether `VmHWM` is readable and whether its log lines survive R8 is not verified.
6. **Unplugged** with the screen off and locked is covered by neither the spec nor this plan.
