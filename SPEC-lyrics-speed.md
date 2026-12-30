# Delta spec: lyrics-speed — timing lyrics with a smaller separator

Status: **approved by the owner on 2026-12-28** ("ja", an answer to Claude's summary of this spec, which named the
recommendations on the model's licence, its source and the consent, *Decisions*, and the figures and the dependency under
*Success Criteria*). Revised the same day after an independent review; a second answer of that day ("alles ja") changed the
model's source and confirmed four rules of the revision; a third ("ja") approved publishing `lyrics-2` and confirmed the core
rule and the stored record of a download's files (*Decisions*). What no answer named is listed under *Claude's choices*. **Built
on 2026-12-29** in the cloud; the measurements on the owner's computer and on the Pixel 6 (*Success Criteria* 1 to 5) are open.
Release 10. The owner chose what to build on 2026-12-28 (`htd-skip40`
and the service's faster cores, after the tests of `spikes/speed/RESULTS.md`); the rules below were drafted by Claude. Points that are
Claude's own are listed under *Claude's choices*, what is not yet decided under *Open points*.

**Built on top of PR 13** (a draft on 2026-12-28, branch `claude/project-thread-w4zim8`, head `b686357f`), which combines the
finished parts of release 10 on top of release 9 and is not to be merged before the owner says so.

Changes the shipped modules `lyrics` (separation, pass A, cores; SPEC-lyrics) and `models` (the separation's file, its source,
what happens to the old one; SPEC-models); `app-shell`'s texts follow. Unchanged: where lyrics come from, pass B, the CTC
alignment, which lines get a time, the floors 0.4 (agreement) and 0.05 (confidence), the 20-minute limit, how a song is written.

## Why

Timing a song takes long, and nearly all of it is the two networks. On the Pixel 6, projected for a song of 4 minutes from
single steps of a program that is not the app (`spikes/speed/RESULTS.md`, *Phone*): today Demucs 466 s + MMS 281 s; with
HTD_16k and both networks on the two faster cores 127 s + 168 s. Peak memory of the separator 2.2 GB today, 0.4 GB with HTD_16k.
The Pixel 9 Pro XL was not measured.

On accuracy (11 songs, 602 lines, against LRCLIB's times) `htd-skip40` had 89.7 % of lines within 1 s and 3.8 % more than 3 s
off (the app's way: 86.9 % and 7.5 %). It **did not pass** the limit on another song's text: in the test set beforehand (the
next song's text) one pair reached 0.435 where `demucs` had 0.239. The cross-check of all 132 pairs, added after that result,
had `htd-skip40` let 6 wrong texts through both floors (`demucs`: 9); 4 of those 6 are pairs `demucs` had kept below 0.4,
the highest 0.662 where `demucs` had 0.065 (`spikes/speed/work/wrong-texts.md`). The owner chose it knowing this.

## Today

`align_lyrics` separates the vocals with htdemucs (`htdemucs.onnx`, 85,126,406 B; windows of 343,980 samples, 25 % overlap),
runs MMS on every piece of the vocals (pass A) and of the mix (pass B), with 4 threads on whatever cores Android gives the
service (`core/src/lyrics/`, `core/src/models/`).

## What changes

### Separation: HTD_16k

1. The core separates the vocals with HTD_16k instead of htdemucs, exactly as `spikes/speed/bench/src/htd.rs`:
   - 44.1 kHz stereo, chunks of 343,040 samples per channel (`1024 x 335`), **no overlap**; the last chunk is filled with zeros
     and the output cut to the song's length.
   - Per channel a centred STFT: periodic Hann window of 4096, hop 1024, 336 frames, reflect padding at the chunk's ends, no
     scaling; the lowest 1536 bins.
   - Network input and output `[1, 4, 1536, 336]`: left real, left imaginary, right real, right imaginary. One input; its name
     is read from the file; the first output.
   - Inverse: the bins above 1536 are zero; inverse FFT divided by 4096, windowed, added, divided by the sum of the squared
     windows (`torch.istft`).
   - The session is opened with lean memory, as Demucs' was.
2. The htdemucs separation, its STFT, window blending and network wrapper are removed, not kept as a second way.
3. `Progress` counts one step per chunk, then one per MMS piece of each pass (a song of 4 minutes: 31 + 2 x 24). `CancelToken`
   is asked before every chunk and every piece.

### Pass A leaves out pieces without vocals

4. For each piece of pass A (10 s of the separated vocals, mono 16 kHz, from 400 samples on, as today) the level is the root
   mean square of its samples **before** normalising. A piece is left out when `level < loudest * 10^(-40/20)`, `loudest` being
   the highest level of any piece of pass A of this song. That is strictly more than 40 dB below: a piece exactly 40 dB below
   is run. With `loudest` 0 nothing is left out. This is the spike's comparison (`bin/accuracy.rs`, `heard`).
5. MMS does not run on a left-out piece. Its frames are all blank (the blank label 30.0, every other label 0.0, then as any
   other logits), **as many frames as the network would have given** for a piece of that length (499 for a full one). The
   count for a short last piece is computed and checked against the real network (tests).
6. Pass B runs on every piece. A left-out piece counts as a finished step.

### The networks run on the faster cores

7. **A thread of its own** does a song's work with the two networks: started for the song, joined before `align_lyrics`
   returns (`std::thread::scope`; `Progress` is already `Send + Sync`). Only this thread restricts itself, so the restriction
   ends with it, however it ends (result, error, cancel, panic), and the caller's thread, one of `Dispatchers.Default`'s
   shared ones, is never touched. A panic reaches the caller as today (resumed at the join). If the thread cannot be
   started, the song runs on the caller's thread as today: no restriction, 4 threads. Genre and mood networks are not
   changed.
8. **Before each piece of work** (a chunk of the separation, a piece of MMS) that thread reads the set of CPUs it may use. It
   acts when that read differs from the set it **expects** (and before the song's first session):
   1. it clears any restriction of its own (it asks for all of the phone's CPUs);
   2. reads the set again;
   3. applies the rule to it: it reads each CPU's highest frequency
      (`/sys/devices/system/cpu/cpu<n>/cpufreq/cpuinfo_max_freq`), **faster** being those above the lowest of the set;
   4. restricts itself to the faster ones;
   5. reads the set back. **What it expects is always this last read**, never the set it asked for. The sessions get one
      thread per CPU of that read.

   It does not restrict and uses 4 threads (today's behaviour), expecting the set of step 2, when: that read fails; the
   frequency of any of its CPUs cannot be read or parsed; all have the same; fewer than two are faster; restricting fails;
   or the read back shows fewer than two CPUs or fails (the restriction is then cleared). None of these is an error for the
   song. The log says which case it was, with the mask. The core has no logger: its notes go through `Progress` to Kotlin,
   which logs them (owner, 2026-12-28).
   - A read that fails **before a later piece** changes nothing: no action, no reopening.
   - **Reopening:** when it acts in the middle of a step, it closes **that step's** session only and opens it again (its pool
     threads do not have the thread's new mask, and the count may differ). The separator and MMS are still never open
     together (`core/src/lyrics/align.rs`). A reopening that fails (for example after "Delete models") is
     `LyricsError::Model`, as a failure to open at the start, and the song stays waiting.
   - **At most 8 reopenings per song** (confirmed by the owner, 2026-12-28). Only real reopenings count: acting when no
     session is open (before MMS) does not (owner, 2026-12-28). After the eighth it checks no more and goes on with the sessions
     it has.
   - Why: on the Pixel 6 Android moved the app between cpusets (app opened: CPUs 0-7; app left: 0-5), and each move took the
     restriction from every thread, which then had the whole new set. With the app open the rule picks 4-7, in the
     background 4-5.
   - **Newer kernels keep the requested mask** across a cpuset move: from Linux 6.2 (commit `da019032819a`, "sched: Enforce
     user requested affinity", in `torvalds/linux` tag `v6.2` and not in `v6.1`; read 2026-12-28) a thread then has what it
     asked for cut to the new cpuset, or the whole cpuset where the two share no CPU. The rule then does this: from 4-7 (app
     open) to the background the read is 4-5, which differs, so it acts once; from 4-5 (background) to the app open the read
     stays 4-5, nothing happens and the song goes on with its two cores and two threads. The Pixel 6's kernel version was
     not read; what the probe saw is the older behaviour.
9. **The result does not depend on a reopening:** the same song with and without one gives the same lines, with each line's
   start within 20 ms (thread counts can change floating-point sums).

**The probe** (`spikes/affinity`, 2026-12-28, Pixel 6, a normal app process with a `mediaProcessing` foreground service; raw
rows in `spikes/affinity/work/20261228-214108/`, git-ignored) settled that the app's process can read the frequencies and
restrict a thread, that ONNX Runtime's pool threads created afterwards inherit the mask, and that a move between cpusets
removes it. A mask set while the screen was already off held for about 70 s until the screen came on by itself, and after
that with the app still in the background.

**Not verified:** the screen going off over an existing restriction (in the other run the restriction was already gone by
then); a longer time with the screen off; a locked phone. The probe is one phone, one run of each phase, on the cable, a
debug build with its own thread and a tiny model, not the real networks. The Pixel 9 Pro XL was not tried. **Clearing the
restriction by asking for all CPUs was not tried** where the cpuset allows fewer. That the kernel cuts such a request to the
allowed CPUs without an error is its documentation's word (<https://man7.org/linux/man-pages/man2/sched_setaffinity.2.html>
and <https://man7.org/linux/man-pages/man7/cpuset.7.html>, read 2026-12-28). **The cost of a reopening is not measured**; it
is timed in the real app (*Success Criteria* 4). Four threads on CPUs 4-7, as with the app open, were not timed either.

Setting CPUs from Rust needs a safe call (the core forbids `unsafe`): `rustix` (already in `Cargo.lock`), its `thread`
feature, as a direct dependency (approved by the owner, 2026-12-28).

### The model file

10. `htdemucs.onnx` leaves the lyrics group; `htd_16k.onnx` joins it:

| | |
|---|---|
| Source | release `lyrics-2` of <https://github.com/niklastshiang/models>, asset `htd_16k.onnx` |
| Origin | <https://huggingface.co/KTibow/HTD_16k>, file `model_fp16.onnx`, unchanged |
| Origin's revision | `6062ddfd7301c1b2df12084e0d01db7e3bb6cc8d` (head of `main` on 2026-12-28, by the API's `sha`; last modified 2026-12-19) |
| URL | `https://github.com/niklastshiang/models/releases/download/lyrics-2/htd_16k.onnx` |
| Stored as | `filesDir/models/htd_16k.onnx` |
| Size | 26,146,702 B |
| SHA-256 | `1a91f51a11743ad07ff2bc1ac1326b1d9a55e624e131f796776b224faf335f49` |

Size and hash read at Hugging Face on 2026-12-28; the hash equals the one in `spikes/speed/models.sh`. The lyrics group's
total becomes 382,334,975 B (shown as 382 MB; today 441 MB). `mms.onnx` and `mms_vocab.json` keep their present source
(Hugging Face `Mes51/potlyrics-align`, `Manifest.PINNED`). The group then has two sources, and `Manifest` today has one
`baseUrl` for all its files (`<baseUrl>/<name>`), so it gives each file its own URL.

**Source** (decision 2): the file goes unchanged into the owner's public repository `niklastshiang/models` as a new release
`lyrics-2`, with its origin (`KTibow/HTD_16k` at the revision above), its SHA-256 and an open note on the licence. The app
downloads it from there. That repository exists to be a stable source (SPEC-genre-mood), already holds `htdemucs.onnx` in
`lyrics-1` with the note that its licence is not clear, and with it updates and new installs keep working if the original
disappears. The original is one person's repository, with 3 commits, uploaded on 2026-12-19.

**Published:** the owner approved publishing `lyrics-2` on 2026-12-28, and it was published the same day, with
`htd_16k.onnx` of the size and SHA-256 above (read through GitHub's API). A download from the app's URL there gave the expected
SHA-256. The implementation checks that download once more when the app's manifest names the URL.

**If a source is gone:**
- The original (`KTibow/HTD_16k`) disappears: nothing changes for the app.
- The file leaves `lyrics-2`. SPEC-genre-mood says a file of a release there is never changed or removed; **a justified
  request of a rights holder is the exception**. Then the app behaves as for any model file the server no
  longer has (SPEC-models; SPEC-changes-shown 18 to 21). The download fails ("HTTP 404"), which is not a permanent failure,
  so it is tried again with backoff; the app says the server does not have the file and that a newer version of the app may
  know the new place. New installs then cannot download it until the app has another source. A phone that already has
  `htd_16k.onnx` keeps working. A phone without it times no lyrics (14), also one that had the Demucs file before the
  update, because that file is deleted whether or not the new one has arrived (13).

**Licence and attribution** (read on 2026-12-28; `models.sh` names neither):
- Accepted by the owner as MIT, as the model's page declares it, although it is published without a licence text and the
  licences of the models it learned from are unclear (decision 1). The app and the README say this openly.
- The model's page declares `license: mit`. It has no licence text, no `LICENSE` file, no copyright line and asks for no
  attribution.
- The author's code repository, <https://github.com/KTibow/dichroic>, has an MIT `LICENSE`, "Copyright (c) 2026 KTibow". It
  speaks of software and does not name the model files.
- HTD_16k starts from the weights of the `htdemucs_ft` vocals model (checkpoint `04573f0d`, `htd/README.md`, which calls them
  Meta's, MIT) and was then trained to imitate UVR-MDX-NET Voc_FT. The repository's corpus script
  (`src/fetch_corpus.py`) downloads songs from the author's own storage (`KTibow/lyric-asr-audio`) and says nothing of their
  licences. For Voc_FT's weights **no licence was found** (UVR's MIT covers its code only); Demucs' author says of htdemucs'
  weights "not clear" (<https://github.com/adefossez/demucs>).
- The app therefore says it openly, in `models_licences` (in place of its sentence on htdemucs; the one on MMS stays) and
  in the renamed `licences_model_htdemucs`:
  - EN: "HTD_16k by KTibow: declared MIT, but published without a licence text. The licences of the models it learned from
    are unclear, possibly non-commercial."
  - DE: "HTD_16k von KTibow: als MIT angegeben, aber ohne Lizenztext. Die Lizenzen der Modelle, von denen es gelernt hat,
    sind ungeklärt, möglicherweise nicht kommerziell."

  Neither contains "Demucs" (`no_string_names_demucs`). The README's model table says the same and links the three pages.
- **Remaining risk:** the declared MIT may not hold for the weights. The model is published without a licence text, learned from
  Voc_FT, for whose weights no licence was found, starts from HTDemucs' weights, whose licence Demucs' author calls not
  clear, and the licences of the songs it was trained on are not stated. **Accepted by the owner:** he passes the file on publicly, and somebody with rights in the parent models could ask
  for its removal; the app then needs another source. The author could also declare something else.

### Phones that have the Demucs file

11. After the update the lyrics group is not ready: `htd_16k.onnx` is missing. With the lyrics' consent given (the earlier
    consent covers the new file, decision 3), the app enqueues the download at app start and at every run of the library job:
    unique work, `KEEP`, unmetered network only (any network with the switch of `SPEC-models-mobile.md`), resumable, checked by SHA-256, as today. Today only the consent tap
    enqueues it, so without this rule the notice would wait for Wi-Fi for ever. `mms.onnx` is not downloaded again.
12. Not enqueued: without consent ("Delete models" takes it back); when a file of the group has failed for good ("hash
    mismatch", "too large": only the owner's tap tries again, as today); and while synced lyrics are not on the bar
    (`SYNCED_LYRICS` off), also with consent. Switched on again, the next app start or library run enqueues it. A job
    already enqueued is not cancelled by switching off, and the old file is deleted either way (13). While off, the settings'
    row of a missing file does not say "Waiting": it reads as not downloaded and offers "Download" (a part file still reads as
    "x of 26 MB downloaded", a failure as a failure), so `SettingsState.modelRows` takes the lyrics' switch as an input, for
    the lyrics' group only. A job enqueued before the switch went off stays and runs when the network is there: the file
    arrives, the row turns to ready, and no song is timed while the switch is off. Until then "not downloaded" is true of
    the file, and "Download" adds no second job (`KEEP`).
13. **The old file** goes at the first app start or library run of the new version, whether or not the new one has arrived:
    `htdemucs.onnx`, `htdemucs.onnx.part` and the stored failure `failure.htdemucs.onnx`. The new core cannot use them.
    "Delete models" removes them too.
14. **Songs meanwhile** wait, as they do today without models: the service aligns nothing (`alignWanted`), `AfterRun` does not
    start it for alignment, songs that wait for their timing and checks of LRCLIB's times stay as they are in the memory.
    So do songs already aligned whose lines wait for a write grant: `AlignmentLoop` reads `memory.aligned` only while
    `alignWanted`, so their write waits for the new file too. LRCLIB's synced lyrics are written as before; genre and mood
    are heard as before, also for a song that waits for its timing as well (`AfterRun` asks for all songs to hear while a file is
    missing; review of 2026-12-29). **Timing stays off until the phone has reached a network without a data limit (any network with the switch of `SPEC-models-mobile.md`) and the file has
    arrived**, and the notice says so (16).
15. **A download that fails or is stopped** is as today: the part file stays and is resumed with `Range`; a passing failure is
    retried with backoff; a wrong file is deleted and reported. Songs keep waiting.

    **After the download:** when the lyrics' download job ends with every file ready, it enqueues one library run (the
    follow-up run, not manual, unique work `library-follow-up`, `APPEND_OR_REPLACE`), so that the step after the run starts
    the service for the waiting songs (on the charger, as always). Without this they would sit until the next trigger. Not
    `KEEP`: a follow-up run already past that step would swallow the request. With `APPEND_OR_REPLACE` the new run waits
    behind a pending or running one, and a failed or cancelled chain is dropped and the new run starts a fresh one
    (<https://developer.android.com/reference/androidx/work/ExistingWorkPolicy>, read 2026-12-28). "Work on songs now" and a
    follow-up that runs out of its budget already use it, and `LibraryWorker` always ends in success. What it does besides,
    accepted:
    - The new run is not a continuation: it queues skipped songs again, restarts the count of "x of y songs done"
      (SPEC-status 2c) and begins a new run for "Undo the last run" (SPEC-undo 5).
    - A follow-up that runs out of its budget appends its continuation behind the new run, so its stretch is split by it.
    - A trigger or periodic run that runs out of its budget while the new run waits asks for its continuation with `KEEP`,
      which is then dropped; the new run takes the queued songs instead.
16. **The progress line and the size name what this download has to fetch**, not the whole group (the stored record below
    confirmed by the owner, 2026-12-28). When a download of the
    lyrics group is asked for (the owner's tap, or 11), the store records the files that are not ready, unless a record is
    there already; the record goes when every file is ready and with "Delete models". The setup's step and the list's notice
    count the recorded files, or without a record the files that are not ready.
    - On an upgrade that is `htd_16k.onnx` alone: **26 MB**, nowhere 382 MB in the step or the notice. "Downloading: x of
      26 MB" (`setup_models_state_downloading`), the bar the same. While its part file is empty the line names the size:
      "Waiting for a network without a data limit: 26 MB to download" (new string; DE "Wartet auf ein Netz ohne
      Datenlimit: noch 26 MB"). `notice_models_text` gets the same 26 MB. `setup_models_text` says "two models", so for a
      part of the group the setup's step uses a new text that says what is still missing and its size.
    - On a new install the record is the whole group, so today's lines stay: MMS's bytes keep counting after it has arrived,
      and the line does not fall back to "Waiting for a network" before the next file's first byte.
    - The notice's title fits what is missing: with one file counted it speaks of one model (proposed, settled with the
      owner with the release texts: "New lyrics model not downloaded", DE "Neues Songtext-Modell nicht heruntergeladen"),
      otherwise today's `notice_models_title`.
    - A failure is shown as today. The settings list each model in its own row, so the separation's row counts only its file
      once `groupOf` knows it (20), with today's strings. The delete dialog keeps naming the whole group's size.
17. **A downgrade of the app is not supported** (Android refuses it over an installed app). Nothing is kept for it.

**Triggers** (who can change what the enqueue reacts to):

| Who | Change | Enqueued? |
|---|---|---|
| The update | the manifest names a missing file | yes, with consent |
| The download job | writes the part file, then the file or a failure | the unique `KEEP` work is the same one; none after success or a permanent failure |
| "Delete models" | files and consent go | no |
| The deletion of the old file (13) | removes files no manifest names | no |
| The owner's "Download" | consent, enqueue | as today |
| The download job ends with every file ready | appends one library run (15) | that run finds no file missing: no download |
| Synced lyrics switched off or on (12) | the bar | off: no; on: at the next app start or library run, with consent |

### Songs already aligned

18. They stay as they are; nothing is aligned again because the separator changed. Remembered refusals (`no_lyrics`,
    `failed`), pending suggestions and aligned lines that wait for a write grant keep their existing rules (their write waits for
    the new file, 14).

### Guards

19. The floors stay 0.4 and 0.05. That wrong texts pass them (with every way tried, today's included) is known; a stricter
    guard is **separate work** and not part of this change.

### Texts that name Demucs or a size

20. Changed with the code:
    - `values/strings.xml` and `values-de`: `settings_model_separation` ("Vocal separation (HTD_16k)"), `models_licences`
      (consent, setup and settings), `licences_model_htdemucs` (renamed), with the texts under *Licence and attribution*.
    - `shell/licences/LicencesScreen.kt`: the line's name `htdemucs`.
    - `shell/settings/SettingsState.kt`, `groupOf` (around line 165): `htd_16k.onnx` maps to `ModelGroup.SEPARATION`
      (today only `htdemucs.onnx` does; anything else it does not know is the aligner), with a test.
    - `SPEC-genre-mood.md`: the exception to "never changed or removed" for a justified request of a rights holder.
    - `core/src/lyrics` (`ffi.rs`, `align.rs`) and `core/src/models`: the song's thread, the check before each piece and the
      reopening (7 to 9).
    - `models/ModelDownloadWorker.kt`: the library run after a successful lyrics download (15).
    - `library/LibraryWorker.kt`: at every run, the enqueue of a missing file and the removal of the old one (11, 13).
    - `TiggidyApp.kt`: the same at app start.
    - `shell/settings/SettingsState.kt`, `modelRows`: the row while synced lyrics are off (12).
    - `models/Manifest.kt`: a URL per file; `htd_16k.onnx` from `lyrics-2`, the MMS files from where they are now.
    - `models/ModelStore.kt`, `shell/setup/SetupFacts.kt`, `SetupTexts.kt`, `SetupScreen.kt`, `shell/list/ListTexts.kt`
      and `ListParts.kt`, the strings in both languages: the record and the lines of 16.
    - `docs/adr/0004-licence.md`, line 24, where the accepted weights are listed ("Demucs (unclear)").
    - `README.md`: the two downloads' size (441 MB, twice), the diagram and the paragraph on timing ("Demucs: vocals"), the
      model table's row and the sentence under it on where the files come from, the sentence on non-commercial weights; the time per
      song. In the table of network hosts, Hugging Face's row is then the lyrics' alignment model (MMS), and the row of GitHub
      (`niklastshiang/models`) also names the lyrics' vocal separator.
    - `SPEC-lyrics.md`, `SPEC-models.md`, `SPEC-app-shell.md` ("Models": the licence sentence, "441 MB"), `SPEC-genre-mood.md` (its paragraph on the copies of
      the lyrics' models in `niklastshiang/models`: `lyrics-2`, from which the app loads), `CAPABILITY-MAP.md`
      (`audio`, `lyrics`, assumption 2), `docs/adr/0003-versions.md` (`rustfft`'s purpose; `rustix`).
    - The delete and consent dialogs take the size from the manifest: no text to change. The setup's step and the list's
      notice follow 16.
    - "About 10 minutes per song" (`setup_battery_text`, `sync_cost`, `settings_work_check_sub`, both languages, README,
      `docs/wording.md`): changed to what is decided after the real app has been
      timed (*Success Criteria* 4; *Open points*).
    - The release's news entry (SPEC-whats-new), "Neu in Version 10", says that a new 26 MB model is downloaded
      (decision 3). On PR 13 `news_10` already has five points and `NewsEntry.MAX_POINTS` is 5: preferably one sentence
      added to an existing point, the limit unchanged. Which point and the wording are settled with the owner with the
      release texts.
    - In code, not shown to users: `Demucs`, `ModelKind::Demucs`, `DemucsOut`, `run_model`'s shapes, the debug bench,
      `core/examples/separate_compare.rs` (removed) and `evaluate_lyrics.rs`.
    - Specs, plans, intents and spikes of the past stay as written.
    - **Removed tests:** a commit that deletes a test file (such as `core/tests/lyrics_separate.rs`, if it goes) names it
      in its message, `Test-deleted: <path> - <reason>`; a test file that stays and loses assertions on balance (such as the
      htdemucs tests in `core/tests/models_run.rs`) needs `Tests-removed: <path> - <reason>`. The commit-msg hook checks both.

### What CLAUDE.md's rules ask here

- **Memories.** No new state per file. The change of model writes no song and no memory row, so no stamp moves. No path drops
  a waiting song because the model is missing.
- **Work left.** Songs that wait for the new file are songs that wait for alignment: counted as work left, and their way back
  is the next library run or "Work on songs now" after the download. A test lets a waiting song be aligned after the file
  arrives.
- **Triggers.** The library run after the download (15) is started only by the download job's success, and it enqueues no
  download, since no file is then missing: no loop.
- **Work left** (15). The appended run is not lost to a run already under way.
- **Reads that decide.** The only deletion is of three fixed names (13), never "what the manifest does not name" (the folder
  is shared with the genre and mood models). It depends on no read: a missing file is fine; a delete that fails is tried at
  the next start. The enqueue reads the store's states: missing, partial, ready, failed for now, failed for good, and a read
  that throws (nothing enqueued, tried again later); each has a test.
- **Decoders** and `INDEX_READ_VERSION` are not touched.

## Testing Strategy

Names are proposals. Every test is run red for the right reason first; those that cannot be are listed.

| Rule | Test |
|---|---|
| 1 | `htd_inverse_gives_a_low_sound_back`, `htd_stft_has_torchs_unscaled_height`, `htd_chunks_do_not_overlap_and_the_output_has_the_songs_length` (a fake network; lengths 0, 1, one chunk, one chunk + 1), `htd_network_output_of_another_size_is_an_error` |
| 1, over real audio | `core_gives_the_spikes_times_over_real_songs`: the host program of *Success Criteria* compares every line's start with `work/accuracy/*.tsv`, variant `htd-skip40`: the same within 20 ms. Not in CI (models, the owner's music); its output is recorded in `tasks/todo.md` |
| 3 | `progress_counts_chunks_then_pieces`, `cancel_between_chunks_stops` |
| 4 | `a_piece_more_than_40_db_below_the_loudest_is_left_out`, `a_piece_exactly_40_db_below_is_run`, `silent_vocals_leave_nothing_out` |
| 5, 6 | `mms_is_not_run_on_a_left_out_piece`, `a_left_out_piece_keeps_the_later_lines_times`, `pass_b_runs_every_piece`, `computed_frame_count_equals_the_networks` (full and short lengths, the real MMS, host program) |
| 7 | `the_callers_cpus_are_untouched_after_success_error_cancel_and_panic`, `a_panic_reaches_the_caller` |
| 8, the rule as a pure function | `two_faster_of_six`, `four_faster_of_eight`, `all_equal_keeps_four_threads`, `one_faster_core_keeps_four_threads`, `unreadable_frequency_keeps_four_threads`, `unreadable_allowed_set_keeps_four_threads`, `a_failed_restriction_keeps_four_threads` |
| 8, over a fake kernel and fake sessions | `a_changed_set_reopens_once`, `an_unchanged_set_never_reopens`, `a_move_in_the_middle_of_a_song_still_gives_the_whole_song`, `a_reopening_without_faster_cores_uses_four_threads_unrestricted`; a kernel that gives less than asked, one that keeps the requested mask across a move, one that fails every read, and a set that changes between read and restrict, each with the reopenings bounded; `reopenings_stop_at_eight`; `only_the_steps_session_is_reopened` (the two never open together) |
| 8, a failed reopening | `a_failed_reopening_is_a_model_error`; on the Kotlin side the song stays waiting (`a_model_error_in_the_middle_of_a_song_leaves_it_waiting`) |
| 9 | `a_reopening_does_not_change_the_result`: the same lines, starts within 20 ms; in CI with a fake network, and with the real models in the host program of *Success Criteria* with 2 threads, 4 threads and a reopening between them |
| 10 | `manifest_pins_htd_16k` (URL, size, SHA-256), `each_file_has_its_own_url` (the MMS files' URLs unchanged) |
| 11, 12 | `an_update_with_consent_enqueues_the_missing_file`, `no_consent_enqueues_nothing`, `a_permanent_failure_enqueues_nothing`, `only_the_missing_file_is_downloaded`, `the_apps_own_download_does_not_enqueue_again`, `a_partial_file_enqueues_the_download`, `a_passing_failure_enqueues_the_download`, `a_read_that_throws_enqueues_nothing_and_is_tried_later`, `synced_lyrics_off_enqueues_nothing`, `synced_lyrics_off_the_row_reads_not_downloaded_and_offers_download` |
| 13 | `the_old_files_are_deleted`, `the_genre_mood_files_stay`, `delete_models_removes_the_old_files`, `deleting_the_old_file_enqueues_nothing`, `deleting_the_models_enqueues_nothing`, `a_failed_delete_is_tried_at_the_next_start` |
| 14, 15 | `a_waiting_song_stays_waiting_without_the_new_file`, `a_waiting_song_is_aligned_after_the_download`, `a_stopped_download_resumes`, `aligned_lines_wait_for_the_new_file_before_they_are_written` |
| 15 | `a_finished_lyrics_download_enqueues_one_library_run` (not after a failure or a stop, not for genre and mood), `its_run_is_appended_behind_a_running_follow_up_and_runs_after_it`, `its_run_replaces_a_cancelled_chain` |
| 16 | `after_an_upgrade_the_notice_names_26_mb` (step and notice, part file empty and not, both languages; no "382"; the title speaks of one model), `a_new_install_does_not_fall_back_to_waiting_between_files`, `delete_models_drops_the_record`, `the_separation_row_counts_its_file_alone` (and the layout in native graphics mode) |
| 18 | `an_update_aligns_no_finished_song_again` |
| 20 | `no_string_names_demucs` (both languages), `htd_16k_is_in_the_separation_row` |

## Success Criteria

The figures are fixed before the runs. The owner approved on 2026-12-28 the accuracy limits of 1, the 9 of 132 wrong texts
of 2, the 6 minutes and 1.5 GB of 4 (a song of 4 minutes on the Pixel 6) and `rustix` as a direct dependency; the projection
is 295 s for the networks alone, so 6 minutes leaves about a fifth for the rest and the heat.

Criteria 1 and 2 are run by one host program (proposed: `core/examples/evaluate_speed.rs`, not in CI) that runs **the core's
own path** over the 12 songs and all 132 pairs and writes rows that `table.py` and `wrong_table.py` of `spikes/speed` read:
per song `T`, `G` and `R` rows, and `P` rows (way, text's song, agreement, confidence), under the way `core`. Both scripts
compare against the way `demucs`, which the core no longer has, so its output folders also get the spike's stored
`demucs` rows. Those files (`spikes/speed/work/`: `eval.tsv`, `accuracy/`, `wrong-texts/`) are git-ignored and exist only on
the owner's computer.

1. **Accuracy through the core's own path** (not the spike's), 11 songs without Run This Town: at least 85.9 % of lines within
   1 s and at most 8.5 % more than 3 s off; the four hard electronic songs: at least 81.0 % and at most 16.2 % (the limits set
   before the spike, against `demucs`). No song below 0.4 agreement or 0.05 confidence.
2. **Wrong texts:** of the 132 pairs at most 9 pass both floors (`demucs`'s figure; the spike had 6). The one-next-song limit
   of the spike is not a criterion: it is known to fail.
   Counted as met by the owner on 2026-12-30 with 15 on a computer without VNNI, where `demucs` itself lets 24 through: the figure
   compares ways on the same computer only (`tasks/todo.md`, lyrics-20).
3. **The check of LRCLIB's times** (SPEC-pipeline; its 1.5 s rule was read on Demucs' alignment) gives the same verdict for
   each of the 12 songs as today: only Run This Town is replaced. From the spike's files the per-song median differences point
   that way (2.88 s for it, at most 0.84 s for the others); this was not run through `check_lyrics`.
4. **The real app on the Pixel 6** (release build, foreground service, app in the background, screen off, on the cable, battery at most 30 degrees
   at the start), three songs of 4 minutes (within 15 s): each is timed and written within **6 minutes** from the service
   taking it, and the app's peak memory stays below **1.5 GB**. The same three songs are timed with release 9 first, and both
   figures are recorded. Peak memory is `VmHWM` in `/proc/<pid>/status` of the app's process, read after each song, the
   process started anew before each (the mark counts from the process's start). That the shell can read it for a release
   build is **not verified**. **Once more with the app opened and left in the middle of a song**: that song too is within
   6 minutes and 1.5 GB, and the log shows the reopenings. The time each reopening takes is logged and recorded.
5. Upgrade on the Pixel 6 from release 9 with the models present: the old file is gone, only 26 MB are downloaded (from
   the published `lyrics-2`), on Wi-Fi without a tap, the notice names 26 MB, and a waiting song is then timed.
6. `scripts/check.sh task` green; coverage as CONSTRAINTS.md says.

## Claude's choices

- 2: htdemucs is removed, with no setting to choose between the two.
- 4: the exact comparison is the spike's ("more than 40 dB"), not "40 dB or more".
- 7: genre and mood stay as they are.
- 8: fewer than two faster cores, and all cores equal, keep today's 4 threads without a restriction (`phone.sh` used all
  allowed cores when all were equal).
- 11: the enqueue at app start and in the library job.
- 13: the old file goes at once, not only after the new one is ready.
- 18, and 20 but for the news.
- Of *Success Criteria*, what the owner's answer did not name: the floors of 1 (no song below 0.4 agreement or 0.05
  confidence); 3 (the check of LRCLIB's times); 4's conditions of measurement (release build, screen off, the cable, 30
  degrees, three songs, release 9 first) and how memory is read; 5 (the upgrade); 6 (the checks); the host program.

Confirmed by the owner on 2026-12-28, so no longer Claude's alone:

- **7 to 9, the core rule** ("ja"): a thread of its own per song, the check before each piece, at most 8 reopenings per song,
  and a failed reopening leaves the song waiting.
- **16: the stored record** of the files a download has to fetch ("ja").

With the second answer ("alles ja"):


- The wording of the licence lines, which names the missing licence text (*Licence and attribution*).
- 15: a library run after a successful download.
- 12: no automatic download while synced lyrics are off; "Download" is offered in the settings.
- 20: the news stays at five points, with one sentence in an existing point.

Added since and not named in either answer:

- 12: that the settings' row then reads as not downloaded.
- 15: `APPEND_OR_REPLACE` and its side effects.
- 16: the new strings, the notice's title among them.
- 7 to 9: what the answer on the core rule did not name, the 20 ms tolerance and the extra acceptance run with the app opened
  and left (*Success Criteria* 4) among it.
- The EN licence line, changed after the owner confirmed it: "published without a licence text" for "no licence text
  exists", which was too strong. The DE line is as confirmed.

## Out of scope

A stricter guard against wrong texts (separate work). Other settings of the runtime (the dynamic block size did not help).
The genre and mood networks. A second separator to choose from. Timing on the Pixel 9 Pro XL as a condition.

## Decisions (owner, 2026-12-28)

Answered with "ja" to the question whether the spec is released with these three recommendations.

1. **Licence:** HTD_16k is accepted as MIT, as declared on its model page, although no licence text is there and the licences
   of the models it learned from are unclear. The app and the README say this openly; the remaining risk is named above
   (*The model file*).
2. **Source:** replaced by the second answer below. (This answer had said: the original repository, no public copy, a
   private backup.)
3. **Consent:** the earlier consent to the lyrics' model download also covers the new, smaller model, with a note in "Neu in
   Version 10".

Second answer of the same day, "alles ja", to three questions:

- **Source** (replaces 2): HTD_16k goes unchanged into the owner's public repository `niklastshiang/models` as the release
  `lyrics-2`, with its origin, its SHA-256 and an open note on the licence, and the app downloads it from there. The private
  backup is dropped. Risk accepted: the owner passes the file on publicly, and somebody with rights in the parent models
  could ask for its removal; then the app needs another source. The release is published before the app's release 10, after
  the owner has seen its texts.
- **The four rules** of the revision are confirmed (*Claude's choices*).
- **The two issues** found in the revision are closed (15, 16).

Third answer of the same day, "ja", to two questions:

- Yes to pushing the README change to `niklastshiang/models` and publishing the release `lyrics-2`.
- The core rule (7 and 8: its own thread per song, the check before each piece, at most 8 reopenings per song, a failed
  reopening leaves the song waiting) and the stored record of what a download still has to fetch (16) are agreed.

## Open points

- **The time per song** in the app's texts and the README: "about 5 minutes" (owner, 2026-12-29, by card), after one song of 3:37 took
  3 min 58 s on a Pixel 9 Pro XL. *Success Criteria* 4 (three songs on the Pixel 6, screen off) is still open.
- **The reworded EN licence line** ("published without a licence text"): to be settled with the release texts.
- **The notice's title** on an upgrade (16): the wording, to be settled with the release texts.
- **The news:** which point of release 10's entry gets the sentence on the new download, and its wording (20), settled with
  the release texts.
- The points marked **Not verified** (*The networks run on the faster cores*; *Success Criteria* 4), the cost of a
  reopening among them.
