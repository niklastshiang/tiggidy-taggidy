# Delta spec: changes shown — what the app changed, said in the app

Status: Confirmed by the owner on 2026-12-22 at one checkpoint ("Ja" to the recommendations as a whole, with the instruction to fix the contradictions between the drafts and then build all tasks in the proposed order). He did not read the single sentences, and the strip's mark for "declined" is drawn during the build; he sees the texts and the drawing in screenshots afterwards and may change them. Every open question below is answered with Claude's recommendation (owner, 2026-12-22, "Ja" at that checkpoint as a whole, not per question). The build order is in `tasks/plan-release-8.md`, "The build of 2026-12-22". Intent: the owner decided on 2026-12-22, "ja" to each of Claude's recommendations, items 6 and 9 of "Decided for release 8" (`tasks/plan-release-8.md`): "What the app changed (C2, C3). The undo card in the song view shows 'before → after' per changed item, in the form of the suggestions (whether the app keeps enough for it is not checked yet); the dialog of 'take back the last run' lists the run's songs" and "A failed model download shows a translated reason with a next step" (C8). The findings are in `docs/user-view-release-8.md` (C2, C8). Release 8.

Changes the shipped modules `library` (what a step keeps; the list of a run), `models` (what a failed download says about itself) and `app-shell` (the song view's undo card, the dialog of "Undo the last run" (today "Take back the last run"), the model rows in the settings and the setup). What does not change: what is written, looked up, aligned and checked; the copy before every write and the check after it; how a step is taken back (SPEC-undo 3); the scope, the bar, the modes. This spec only shows more of what is already true; it starts no work and writes no file.

Not in this spec: a "since your last visit" digest (owner, 2026-12-22: not now); where the lyrics' times came from (LRCLIB or timed on the phone): a fixed point of the interview for the lyrics theme. The record below leaves room for it (rule 6) and shows nothing of it.

Every sentence the owner will read is in the string tables (`Texts`). They use the word list (`docs/wording.md`) from the start; the owner sees them in screenshots after the build and may change them (owner, 2026-12-22, one checkpoint).

## What the app keeps for undo today (read from the code, 2026-12-22)

Part A of the wish ("before → after per item") needs to know this first.

1. **A step is a byte difference, not a list of fields.** `UndoStep` (`app/src/main/kotlin/ng/tshia/tiggidytaggidy/library/Undo.kt:32-50`) holds: the uri, the name of a *part* (the bytes of the file before that lie between the common start and the common end of the file before and the file after), the length of the common start (`prefix`), both sizes, both SHA-256, the `.lrc` change (`NONE`, `CREATED`, `CHANGED`, Undo.kt:17-26) and, for `CHANGED`, the text the `.lrc` had (`lrcText`), the run number, `createdAt`. The table is `undo` (`QueueDatabase.kt:361-377`; the stamp after the write is `after_size`, `after_date_modified`, `after_generation_modified`, all nullable; `Undo.kt:249-255`). `UndoStore.record` builds it from the safety copy and the song (`Undo.kt:455-480`). There is no column for a tag value, a title, a picture or a lyrics count.
2. **One place makes a step:** `Library.kt:586` (`guardedBy`) calls `WriteGuard.Ticket.keepStep` (`WriteGuard.kt:191-218`), after the checks (`WriteGuard.kt:468-528`) passed. Every write of the app goes through it: the job, the alignment service, the owner's change in the song view (cover, explicit mark, BPM), the lyrics clean-up, "Accept", "Accept all". The `.lrc` is recorded in `Library.placeLrc` (`Library.kt:334-397`), on the same step or, when the tags were not written, on a step of its own without a part. (That the owner's own changes and the service pass through `Library.write` is taken from SPEC-undo 5 and the single call site; the callers were not each opened.)
3. **The file before can be rebuilt, not read as fields:** `UndoTaker.putTogether` (`UndoTaker.kt:264-297`) writes common start + part + common end into `filesDir/safety/` and checks its SHA-256 (needs the song's size plus 50 MB, SPEC-undo 3). For Ogg and Opus the part is nearly the whole song (SPEC-undo 1). Reading tags from that rebuilt file would work (the core's `read_song_details`), but costs room, time and a descriptor on every opening of the song view.
4. **What exists at the moment of the write, and is thrown away:** the ticket reads the song as it was (`ticket.before: SongDetails`, `WriteGuard.kt:167`, `:372`, null when the core could not read it) and the check reads it again after the edit (`inspect(descriptor)`, `WriteGuard.kt:479-481`), then drops both. `SongDetails` (`core/src/tags/details.rs:20-37`) has title, artist, album, album artist, duration, lyrics (`LyricsState`: synced lines with start times, plain text, instrumental; `core/src/tags/read.rs:20-39`), year, track number, genre, mood (each one string), BPM, the cover's size and type, and the explicit mark. The cover's bytes come from `readCover` (`WriteGuard.kt:135`). The suggestions already show the same pairs, as `Said` (`Empty`, `Words`, `Lyrics`, `Cover`; `shell/song/SongSuggestions.kt:30-45`).
5. **Other undo data:** the cover before the app's *first* change of a song, one file per song (`cover/BeforeCovers.kt:13-26`, SPEC-cover 9), not per step.
6. **What the song view reads:** `SongWiring.kt:124` gives only `UndoSteps(database).newest(uri)?.createdAt` (`SongState.kt:138`, `SongScreen.kt:251,262`); the card (`SongParts.kt:690-760`) prints `song_undo_written` (`:747`). The list reads only counts: `UndoTaker.songsOfLastRun` (`UndoTaker.kt:99`), `songsOfRun` (`:105`), into `ListState.lastRunSongs` (`ListState.kt:107`), and the dialog prints a number (`LastRunDialog.kt:22-39`; shown at `ListScreen.kt:124-138`).

**Conclusion, two sentences:** the app keeps, per write, the bytes needed to rebuild the file before, the two checksums, the stamp after, the run and the date, and the text of a changed `.lrc`, but no tag value; "before → after" per item is therefore not available from what is kept, except for the `.lrc` (`lrcText` before, the file now after) and the file's size. The cheapest honest way to have it is to keep a small *change record* with each step at the moment of the write, when both sides are already read (see rule 1 and open question 1).

## What changes

### A. The undo card says what changed

1. **A change record is kept with every step** (recommended; open question 1). A new nullable column `undo.changes` (JSON text; **`QueueDatabase` version 21**, a step from 20; version 20 is the run journal of `SPEC-status.md`, library-33, which is built first; the database is at 19 today, `QueueDatabase.kt:500`) holds the record of the write, built in `keepStep` from `ticket.before` and the song after the edit, and stored in the very transaction that stores the step (`UndoSteps.add`'s transaction, `Undo.kt:229-237`), so the record exists if and only if the step does. It holds, per item that **differs** between before and after, both sides:
   - values that are text (title, artist, album, genre, mood): the string as the file says it, cut at 200 characters (a flag says "cut"); genre and mood as one value, as the core reads them (joined with `"; "`, `WriteGuard.kt:882`);
   - year, track number, BPM: the number; explicit: the mark (on/off);
   - lyrics: of which kind (none, plain, synced, instrumental), the number of lines and the number of timed lines; **never the text** (the undo's part holds the bytes; the dialog "read" of the suggestions is not offered here);
   - cover: the size in pixels and the type, and a small picture of each side (longest edge 96 px, JPEG, estimated 3 to 8 KB each; measured by library-84 on 2026-12-22 over 400 real covers of the owner's library (album art and book covers, Pillow, JPEG quality 80, longest edge 96 px): median 2.6 KB, 95th percentile 3.6 KB, largest 18.6 KB, so the estimate is a little high for the typical cover; the record drops a thumbnail that is larger than 24 KB, as Claude's choice, so that one cover cannot take more room than that);
   - the `.lrc`: created, or changed, with the counts of its lines before and after (the text is already in `lrcText`).
   A version number (`"v":1`) is part of the record. Items that do not differ are not recorded. A write after which no item differs has an empty list.
2. **"Differs" is judged on what the core reads, not on what the code meant to write.** Before and after are two reads of the same kind (`inspect`); so a field the write changed by accident shows up too. A side the core could not read (`ticket.before == null`, WriteGuard.kt:372) is recorded as "not read": the item is then listed with only its after side and a flag; if the whole before is not read, the record is empty and says so, and the card uses rule 9.
3. **The card** (`UndoCard`, SongParts.kt:690) shows, under "Undo" and the date line (kept: `song_undo_written`), one block per recorded item of the **newest step**: the item's name (the bar's names: `BarItem.label()`, as the suggestions' `label()` does, SongSuggestionsCard.kt:716-734), then "Before: …" and "After: …" (the suggestions' "Now: …" / "Suggested: …" form, SongSuggestionsCard.kt:358-359, in the past tense of an undo). Order: as the suggestions: title and artist, album, year, track number, cover, lyrics, genre, mood, BPM, then explicit. An empty side reads "empty", for lyrics "none", for a cover "none" (the existing words, `song_sugg_empty`, `song_sugg_no_lyrics`, `song_sugg_no_cover`). Lyrics read "none → 23 lines, 23 timed" in form (the existing plural `song_lyrics_counts`, strings.xml:301-304); plain lyrics "12 lines, without times"; instrumental "instrumental". A cover shows its two small pictures side by side with their sizes (`song_sugg_px`), stacked above font scale 1.3, as the suggestions do (SongSuggestionsCard.kt:556).
4. **The items of the bar, one by one** (`core/src/tags/bar.rs:8-20` and the explicit mark):

   | Item | Before / after come from | Shown as | Note |
   | --- | --- | --- | --- |
   | Title, Artist (`BarItem.Title`, `Artist`) | `tags.title`, `tags.artist` | text; one block each (not one "title and artist" block) | the suggestions join them (`NameParts.BOTH`); a record keeps them apart, the card may join a pair that changed together (task decides; test for both) |
   | Album | `tags.album` | text | |
   | Year | `year` | number | |
   | Track number | `track_number` | number | |
   | Cover | `readCover` of the safety copy (before) and of the song, or `SongResult.cover` when given (after) | two small pictures and sizes | a picture the platform cannot decode (not JPEG or PNG): no picture, sizes and type only |
   | Subgenre (bar) = genre (file) | `genre` | text, "; " kept | |
   | Mood | `mood` | text, "; " kept | |
   | BPM | `bpm` | number | |
   | Synced lyrics | `tags.lyrics`; for the `.lrc` its text | "none → 23 lines, 23 timed" | no text, no source |
   | Explicit (not a bar item) | `explicit` | "not marked" / "marked as explicit" | |
   | Quality | nothing: the quality check reads and writes nothing (SPEC-quality-check 8) | never shown | |
   | Album artist | `album_artist` | never shown | the app does not write it (`SongResult` has no field for it, Library.kt:54-107); a change of it would be an accident and is recorded like any other differing field only if the owner agrees (open question 6) |

5. **Several writes since the kept state.** A song can have several steps (a second write in the same run, SPEC-pipeline "One write, then a second"; the writes of later runs; the owner's own changes). Taking back always takes the newest (SPEC-undo 3), so the card shows the **newest step's** record, with its own date, and under it one line for the rest: "N earlier changes by the app can be taken back after this one (the oldest from <date>)." No merged "oldest before → file now" line is built (open question 3). After a take-back the next older step's record shows.
6. **The record leaves room** (`"v"`, extra keys ignored when read) for a source per item; none is recorded or shown now (owner, 2026-12-22: the interview decides).
7. **Steps without a record** (every step written before this release; a step of the `.lrc` alone has a record of its `.lrc` only; a step whose record could not be read or parsed, or has a version this build does not know): the card shows what it shows today (the date line) and one more line, "What exactly changed was not kept for this change." Nothing is rebuilt for them (open question 2). For a step that created or changed the `.lrc` the line may add the `.lrc`'s facts from the columns that exist (`lrc`, `lrcText`).
8. **When the file is not what the record says.** The card never decides anything on the stamp; it only labels. Who can hold a song's stamp at the same time and what the card does with each answer (the tables of CLAUDE.md "Memories" and "Reads that decide"):

   | The current stamp (`MediaFiles.stamp`) compared with the step's `after_*` | What it can mean | The card | The step |
   | --- | --- | --- | --- |
   | equal | the file is as the app left it | block as in 3 | kept |
   | differs, and a newer step exists | the newest step is the one that moved the stamp: not this case; the card reads the newest step | block of the newest step | kept |
   | differs, no newer step | another app or the owner changed the file; or the index is behind (the stamp after was read too early, Library.kt:500-509); or an undo that ended but whose bookkeeping did not | block as in 3 plus "The file may have been changed since, by you or another app. Undoing checks this first." | **kept** (nothing is forgotten on the word of a stamp that may be behind; the tap decides by checksum, SPEC-undo 3) |
   | the step's `after_*` is null (the index was late) | stamp after unknown | block as in 3, no extra line | kept |
   | stamp is null (file gone, in the trash, query failed, pending: `MediaFiles.stamp`, `isGone`, Undo.kt:546) | cannot be told | block as in 3, no extra line (the song view itself shows a gone song its own way) | kept (the sweep decides, only while the app can see its songs, SPEC-write-grants R7) |
   | a write or an undo of the song is open (a safety row, `UndoTaker.unsettled`) or going on | the file is between two states | no extra line; the take-back's own answers (`BUSY`, `FAILED`) stay | kept |

9. **The card is absent** when the song has no step (as today: `undoWrittenAt == null`); after a take-back, the result line shows as today (`song_undo_done` and the others) and the next older step's card below it, if there is one. "Too old" does not exist as a state: steps have no time limit (SPEC-undo 7); an old step only has no record (rule 7) or a file that changed outside (rule 8, and the tap's answer `CHANGED_OUTSIDE`).
10. **Memories per file and per stamp (CLAUDE.md).** The record is **not** a memory kept by stamp: it belongs to a step, a step belongs to a file by its SHA-256 (`sha_after`), and every way a step goes takes its record along because it is a column of the step's row: taken back (`UndoTaker.drop`, UndoTaker.kt:199), found changed outside (`forget`, :195), the song gone from the media index (`UndoStore.sweep`, Undo.kt:539-556), a step without its part (same sweep), "Delete undo data" (`UndoStore.clear`, Undo.kt:571-576). Nothing moves along on a stamp, so no write path has to carry it. The paths that **create** a record are exactly the paths that create a step (`keepStep`, one call site): the job, the alignment service, the owner's cover, explicit mark and BPM, the clean-up, "Accept", "Accept all", the `.lrc` of a write whose tags were refused. The ways a write can end: **written** (step and record in one transaction); **put back** because the step could not be kept (Library.kt:592-600): neither exists; **put back** because a check failed (`checks` false): neither exists; **stopped** (cancel): the file goes back, neither exists; **killed** between the edit and the step: the write is put back at the next start (SPEC-undo 1, SPEC-library), neither exists; an **undo** takes the step and its record away together. The undo's room figure counts the record (`UndoStore.bytes` gets the size of the column, so "Delete undo data" frees what was counted).
11. **Triggers (CLAUDE.md).** Who changes what the card shows: the app's write (adds a step), the app's undo (removes one), the owner, another app, the system (a changed stamp). Building or showing the card, or the list of a run (B), writes no file, posts nothing, enqueues no job, changes no stamp and no row. The record is written inside a write that is happening anyway and changes nothing the trigger rules look at (the media index, a file's stamp). Test: showing the card does not trigger a job and leaves the queue database's other tables as they were.
12. **Reader changes.** `INDEX_READ_VERSION` (`shell/index/SongIndexer.kt:39`, now 5) is **not** raised: nothing the index reads from an indexed file changes (the record is read from the queue database, not from the song). A test pins the constant to 5 in this change, so a later reader change cannot hide in it. `QueueDatabase` goes to **version 21**: a column added, in a step of its own after version 20 (the run journal of `SPEC-status.md`, a table added; built first); a step of releases 2 to 7 (written before this column existed) is read again with an absent record (rule 7) and shows "What exactly changed was not kept" (owner, 2026-12-22, item d); no row is lost.
13. **Decoders (CLAUDE.md).** The record is built from the core's tag reader and an image decoder. Every answer is listed: *the core cannot read the song before* (null, rule 2: record without a before side); *cannot read it after* (cannot happen here: the check returns false and the write is put back, WriteGuard.kt:479-485); *a field is missing* (empty side); *a field is not valid text* (what the core returns; cut at 200); *a cover is not JPEG or PNG, or the decoder returns null, or is too large to decode* (no thumbnail; sizes and type only; decoding is bounded by sampling to 96 px, so memory is bounded in pixels, not in the picture's size); *a lyrics value with zero lines* (kind "none"). None of these ends or delays the write: a record that cannot be built is stored as absent, logged, and the step is kept. Run over real files from several sources before the release (success criterion 6).

**Claude's choices in the build of the record (library-85, 2026-12-22):**

- The record is JSON: `{"v":1,"before_read":true,"items":[{"k":"year","b":<value or null>,"a":<value or null>,"br":true}]}`; a value has a type tag (`text`, `num`, `mark`, `lyrics`, `pic`, `lines`). `br` false says that the before side could not be read. A record whose version is not 1, or that does not parse, reads as no record; an item or a key this build does not know is skipped.
- A song the core could not read before: `before_read` false and no items (the `.lrc` item of the same write may still be added).
- Album artist is recorded when it differs (`album_artist`), so a later build can show it; the card does not (open question 6).
- Lyrics: "differs" is judged on the core's lyrics state, so different text with the same counts is an item with the same counts on both sides; two spellings of "no lyrics" are none. Plain lyrics count their non-blank lines; instrumental has no counts.
- Cover: the item exists when the core's facts (size, type) differ, or when the write gave a picture and the file's picture before has other bytes. When the facts are the same and the write gave none, the cover is not read at all (most writes leave it alone). A before side that cannot be read is listed with `br` false, and only when the facts say that the cover differs. The thumbnail is a JPEG, quality 80, longest edge 96, left out above 24 KB or when the decoder gives up; a picture the decoder cannot measure has no thumbnail but keeps the facts. Robolectric's decoder is not the phone's, so its answers for broken pictures are checked on the phone (phone step).
- The `.lrc` is an item (`lrc`) with line counts (non-blank lines): before null means created. It is added to the record of the step that wrote the tags; a step without a record gets none from it. A step of the `.lrc` alone has a record of that item only.
- The record is built in `WriteGuard.Ticket.keepStep` from `ticket.before` and the check's read (`ticket.after`, kept by `checks`); a build that fails is logged and the step is kept without a record.

**Claude's choices in the read side (library-86, 2026-12-22):**

- `UndoTaker.cardOf(uri)` gives the newest step, its record (null for no record, one that does not parse, or a version this build does not know), the earlier steps (their number and the date of the oldest, null for none) and the file's label (`FileVsStep`: as left, maybe changed, unknown). The label is "unknown" when the step has no stamp after, the index has no stamp now (gone, trashed, pending, failed query, no read permission), or a write or undo of the song is open or going on; it reads and deletes nothing.
- `songsOfLastRunList(songOf)` and `songsOfRunList(run, songOf)` (null when the run is no longer the last) give the newest step of each song whose newest step is of that run, in one query with the records; each row has the uri, the date, the record (or none) and whether `songOf` knows the song. The sorting by title is the dialog's (app-shell-142), which has the titles.

**Claude's choices in the card's state (app-shell-140, 2026-12-22):**

- `UndoCardState.of(SongUndo)` (`shell/parts/UndoCardState.kt`) has no Compose in it. Its body is one of: the items (in the order of `ChangeItem`, which is the order of rule 3; the album artist is left out), "no details" (no record, one that does not parse, a version this build does not know, or a song the core could not read before with no item in its record) or "nothing visible" (a record whose items the owner cannot see: none, or only the album artist). Each side of an item is empty, not read, or a value.
- Title and artist stay two blocks (rule 4's table leaves the joining to the task; the record keeps them apart and so does the state).
- The `.lrc` is an item of its own after the others, named "Lyrics file" / "Songtext-Datei" (`song_undo_item_lrc`, new), with its line counts; the spec's tables name no text for it.
- `UndoCardTexts` (same package) turns a state into words from resources, so that both languages are tested without a screen: the before and after lines of an item (a side that was not read has no before line), the captions of the two cover pictures, the line about the earlier steps, the one sentence of a body without items, and the line of rule 8. A `.lrc` side counts its lines as timed ones (every line of a `.lrc` has a time); a cover the platform could not measure says its type; an empty explicit mark reads "not marked as explicit". The strings of tables B and C are added by the tasks that use them (app-shell-142, 143), because lint fails on a string nothing uses.
- The label of rule 8 is a flag (`maybeChanged`) that is set for a step with a record and for one without; every other answer of the stamp sets nothing.

### B. The dialog of "Undo the last run" lists the songs

14. **What a run is, and where its songs are recorded** (read from the code). A run is a number from the counter in `QueueDatabase`: it goes up when a run of the job starts that may hand songs over (`LibraryWorker.startOfRun`, `LibraryWorker.kt:236`), "Work on songs now" and Start over included, and when the clean-up of all songs starts (`CleanUpWiring.kt:56`); "Accept all" reserves its own number (`AcceptAll.kt:679`, `UndoSteps.reserveRun`, Undo.kt:282). The alignment service and the owner's own changes in the song view use the counter as it stands (SPEC-undo 5; stated there, not re-read in each caller), so **a song the service aligned, or one the owner changed in its view, after a job run is part of that job's run.** A run's songs are recorded nowhere but in the steps: `UndoSteps.ofLastRun()` and `ofRun(run)` (`Undo.kt:304-314`) give the **newest step of every song that has a step of that run**. A song written in two runs counts for the second only (SPEC-undo 5). The "last run" is the highest number any step ever carried (`Undo.kt:235`, `:316-317`) and stays so after it was taken back.
15. **The dialog** (`LastRunDialog`, used by the list's menu, ListScreen.kt:124-132, and by the end card of an "Accept all" run, ListScreen.kt:137) keeps its title, its sentence with the count (`last_run_text`) and its buttons, and gets under the sentence a **list of the run's songs**, one row each, in a scrolling area. The sentence and the buttons do not scroll.
   - **Source:** the newest step of each song of that run (rule 14), read when the dialog is asked for. New: `UndoTaker.songsOfLastRunList()` / `songsOfRunList(run)` returning, per step: uri, `createdAt`, the change record (or its absence), and whether the song is known to the index.
   - **A row** shows: the song's title (`SongRow.title`, ListState.kt:19-22; the same fallback as the list for a song without a title), under it the artist (when there is one), under it "Changed: <names of the items from the record>" (e.g. "Changed: lyrics, cover, genre"; the names are the bar's names, lowercase in the sentence as in the tables below; at most as many as fit, wrapping, no ellipsis). A step without a record reads "Details not kept". A song the index does not hold (`songOf` returns null, as in `takeBackLastRun`, UndoTaker.kt:88-97, where it is counted as "could not") is listed last with "not on the phone any more" and no title (its file name is not known to the app). No thumbnail, no date (all rows share the run).
   - **Order:** by title, case-insensitive, then artist, then uri; stable and the same on every opening. (Open question 4.)
   - **How many before it scrolls or folds:** none are folded. The list area is a lazy column, at most 60 % of the window's height; short runs show all rows without scrolling; a longer run scrolls inside the dialog with a visible scrollbar-less fade. A lazy column composes only the rows on screen, so a run of 800 songs costs what 8 do. The sentence above the list states the full number (`last_run_text`), so nobody counts rows.
   - **A run of several hundred songs:** the first opening reads the records of all newest steps in one query (not one query per row), on the I/O dispatcher; the dialog shows the sentence at once and the rows when read (a loading line "…" for at most that read; test with 800 steps). The dialog never shows more than the steps it holds; a run of 1 song shows one row.
16. **The list shown is the list taken.** Today the menu entry's dialog is asked with a count only and confirmed with "the last run as it stands" (`ListController.takeBackLastRun`, `ListController.kt:134-146`), while the end card's dialog is tied to a run number and checked again (`confirmTakeBackRun`, :290-313, answer `RUN_NOT_LAST`). So that a run that begins between the question and the tap cannot make the dialog's list untrue, the menu entry's dialog also carries the run number it listed and confirms with `takeBackRun(run)` (`UndoTaker.kt:112`), which answers null and takes nothing when a later run exists; the owner is told as for the end card (`RUN_NOT_LAST`). (Claude's choice, small; open question 5.)
17. **Songs that could not be taken back** are told as today (`last_run_done_not`, one line under the notices); this spec adds nothing there.

### C. A failed model download says why, and what to do

18. **Every reason the code can produce** (read from `models/ModelStore.kt`, `HttpModelSource.kt`, `ModelDownloadWorker.kt`, and every reader of `FileState.Failed`; the stored text is the whole contract: `prefs "failure.<file>"`, ModelStore.kt:163-166, :253). The owner's plan names three ("HTTP 404", "hash mismatch", "incomplete"); **the code has more**:

   | # | Reason text stored (today shown raw) | Where it comes from | Retried by itself? |
   | --- | --- | --- | --- |
   | 1 | `HTTP <status>` for any status other than 200 and 206 | ModelStore.kt:183-187 (e.g. 404, 403, 410, 416, 429, 500, 503; also 300 or 304, which `HttpModelSource` does not follow, HttpModelSource.kt:88) | yes (`Result.retry`, ModelDownloadWorker.kt:83) |
   | 2 | `too large` | the server says or sends more than the pinned size (ModelStore.kt:189-192, :214-217, constant :36) | no: `permanent` (:28), `Result.failure` (ModelDownloadWorker.kt:79-82) |
   | 3 | `incomplete` | the stream ended before the pinned size (ModelStore.kt:218); the part file stays and the next try resumes (:176-179, :194-196) | yes |
   | 4 | `hash mismatch` | the file is whole but its SHA-256 is not the pinned one; the part is deleted (ModelStore.kt:222-225, constant :33) | no: permanent |
   | 5 | `redirect <status> without a Location`, `too many redirects` | HttpModelSource.kt:31-32 | yes |
   | 6 | `refusing <protocol> to <host>` | a redirect to a non-https address (HttpModelSource.kt:37-43) | yes |
   | 7 | the message of any other `IOException`, else its class name | ModelStore.kt:235-237: unknown host, connect or read timeout (30 s and 60 s, HttpModelSource.kt:84-85), connection reset, TLS errors, disk full when writing the part file (the platform's own English text, e.g. "No space left on device"), a file that cannot be moved into place (`Files.move`, ModelStore.kt:226-231) | yes |
   | 8 | a text stored by an older build that no current rule produces | prefs persist across updates | whatever the current rule for its text says |

   Not stored, and so not shown: `DownloadStopped` (a stopped job; the part files stay, ModelStore.kt:42, :233-234, ModelDownloadWorker.kt:72-75) and "no consent" (no attempt). A failure is shown only between two attempts: the next attempt clears it at its start (ModelStore.kt:161); with WorkManager's backoff that can be hours. The store keeps one failure per file; the screens show the first failed file of a group (SettingsState.kt:174-177, SetupFacts.kt:38 and :43-44).
19. **Where it is shown:** the settings' model row (`SettingsTexts.kt:165-166`, "Failed: %1$s" in the row's second part, SettingsTexts.kt:151-168) and the setup's and the list notice's download step (`SetupTexts.kt:153`), both through `settings_model_failed` with the raw text as argument. A failed row offers the download button again (`GenreMoodModels.kt:49-51`; for the lyrics' rows the default of `ModelRowView`, SettingsScreen.kt:570, is "not Ready").
20. **Six groups, each with a short reason and a next step** (the grouping is mine, open question 7):

   | Group | Holds reasons | The next step is true because |
   | --- | --- | --- |
   | G1 The server has no such file | #1 with a status that is not 408, 429 or 5xx (404, 403, 410, 416, 300, 304 …), #5, #6 | the worker retries, but nothing the owner does helps; a newer app may name the new place |
   | G2 The server is busy | #1 with 408, 429 or any 5xx | the worker retries by itself |
   | G3 The file is not the expected one | #2, #4 | the part was deleted; no more automatic tries (permanent); the button offers a new try; "Delete models" also clears the failure (ModelStore.kt:140-143) |
   | G4 The download was interrupted | #3, and #7 that is a network error (unknown host, timeout, reset, TLS) | the part file stays and the next try resumes |
   | G5 Not enough storage | #7 that is a full disk | the worker retries once the owner freed room |
   | G6 Something else | #8, and every #7 that is not clearly G4 or G5 | the worker retries; nothing more is promised |

21. **How a stored reason becomes a group** (a pure function `ModelProblem.of(reason)` in `models`, one place for the settings and the setup): exact text for #2, #3, #4; the prefix "HTTP " followed by an integer for #1 (a number that does not parse: G6); the two redirect texts and "refusing " for G1; for #7 the *type* is decided where the exception is caught (`ModelStore.fetch` catches `java.net.UnknownHostException`, `SocketException`, `SocketTimeoutException`, `javax.net.ssl.SSLException` and a message containing "ENOSPC" or "No space left" — the last by message because the platform gives no typed exception; **not verified on the phone**, see the open facts) and stores a short fixed reason (`"network"`, `"no space"`) instead of the platform's text, the platform's text going to the log (`Log.w`) only; nothing else changes in what is stored, so an old stored text still maps (rule 18, #8: G6) and the worker's rule (`permanent` only #2 and #4) is untouched. **Reads that decide:** the function is total: every string, including the empty string and a string never seen, gives a group (G6); nothing is deleted, restored or retried on the word of the group (it only chooses a text); a test feeds all of the table above plus 30 invented strings.
22. **Raw text is never shown.** The raw reason goes to the log and is no longer on a screen (no host names, no platform text). The settings show "<size> · Failed: <short reason>" and, under the row, the next step as a second sentence in the model row's supporting text; the setup and the list notice show "Failed: <short reason>. <next step>" in the progress line (`Fix.DownloadModels.progressText`, SetupTexts.kt:150-162). A layout that depends on text widths is tested in native graphics mode at font scale 2.0 in both languages (CLAUDE.md, lesson 2026-12-03).

## Texts

All strings are in `app/src/main/res/values/strings.xml` and `values-de/strings.xml`. German with umlauts, plain style, the app speaks of itself as "die App", "du" to the owner. The sentences below use the word list (`docs/wording.md`) from the start (owner, 2026-12-22): "Undo" / "Rückgängig" is the one name ("Take back" / "Zurücknehmen" goes), "Handy", "Herunterladen" for downloads, "Start over" / "Neu beginnen" for the song-level Retry. The existing keys of table B (`last_run_*`) show their **final** text, which is the list's; the keys keep their old text until the wording pass (app-shell-146 to 149, the last build step) changes them, and `docs/wording.md` shows the same final text.

### A. Undo card (SongParts.kt)

| Key | Now, English | Now, German | Proposed English | Proposed German |
| --- | --- | --- | --- | --- |
| `song_undo_label` (strings.xml:384 / de :377) | Undo | Rückgängig | unchanged | unchanged |
| `song_undo_written` (:385 / de :378) | The app changed this file on %1$s. | Die App hat diese Datei am %1$s geändert. | unchanged (stays the date line, and the only line of a step without a record) | unchanged |
| `song_undo_before` (new) | — | — | Before: %1$s | Vorher: %1$s |
| `song_undo_after` (new) | — | — | After: %1$s | Danach: %1$s |
| `song_undo_cover_before` (new, caption and content description) | — | — | Cover before | Cover vorher |
| `song_undo_cover_after` (new) | — | — | Cover after | Cover danach |
| `song_undo_lyrics_plain` (new, plural; "12 lines, without times") | — | — | one: %1$d line, without times / other: %1$d lines, without times | one: %1$d Zeile, ohne Zeiten / other: %1$d Zeilen, ohne Zeiten |
| lyrics, synced | `song_lyrics_counts` (:301-304 / de :300-303): %1$d line(s), %2$d timed | %1$d Zeile(n), %2$d mit Zeit | unchanged, reused | unchanged, reused |
| lyrics, instrumental / none | `song_sugg_lyrics_instrumental`, `song_sugg_no_lyrics` | instrumental, keiner | unchanged, reused | unchanged, reused |
| empty text, no cover | `song_sugg_empty`, `song_sugg_no_cover` | leer, keins | unchanged, reused | unchanged, reused |
| cover size | `song_sugg_px` | %1$d × %2$d px | unchanged, reused | unchanged, reused |
| `song_undo_explicit_on` (new; or reuse `owners_change_explicit_on` "marked as explicit", strings.xml:426, if its German reads as a state: the task checks) | — | — | marked as explicit | als explizit markiert |
| `song_undo_explicit_off` (new) | — | — | not marked as explicit | nicht als explizit markiert |
| `song_undo_earlier` (new, plural) | — | — | one: %1$d earlier change by the app can be undone after this one (the oldest from %2$s). / other: %1$d earlier changes by the app can be undone after this one, one after the other (the oldest from %2$s). | one: Davor gibt es %1$d frühere Änderung der App, die sich danach rückgängig machen lässt (die älteste vom %2$s). / other: Davor gibt es %1$d frühere Änderungen der App, die sich danach nacheinander rückgängig machen lassen (die älteste vom %2$s). |
| `song_undo_maybe_changed` (new) | — | — | The file may have been changed since, by you or by another app. Undoing checks this first. | Die Datei wurde seitdem vielleicht geändert, von dir oder von einer anderen App. Beim Rückgängigmachen prüft die App das zuerst. |
| `song_undo_no_details` (new) | — | — | What exactly changed was not kept for this change. | Was genau sich geändert hat, wurde bei dieser Änderung nicht festgehalten. |
| `song_undo_nothing_visible` (new; a record whose list of items is empty) | — | — | The app rewrote the file, but no value you can see is different. | Die App hat die Datei neu geschrieben, aber kein Wert, den du sehen kannst, ist anders. |
| item names | `bar_item_*`, `song_tag_genre`, `song_explicit` | Titel, Interpret, Album, Jahr, Titelnummer, Cover, Subgenre, Stimmung, BPM, synchronisierte Songtexte, Genre, Explicit | unchanged, reused (the lyrics' name is "Lyrics" in the suggestions' `song_sugg_item_lyrics`, strings.xml:687, and is used here) | unchanged, reused |
| `song_undo_text`, `song_undo_done` and the other result lines (:387-395) | as today | as today | unchanged | unchanged |

### B. Dialog of "Undo the last run" (LastRunDialog.kt)

| Key | Now, English | Now, German | Proposed English | Proposed German |
| --- | --- | --- | --- | --- |
| `last_run_button` (:227 / de :226) | Take back the last run | Letzten Lauf zurücknehmen | Undo the last run | Letzten Lauf rückgängig machen |
| `last_run_title` (:228 / de :227) | Take back the last run? | Letzten Lauf zurücknehmen? | Undo the last run? | Letzten Lauf rückgängig machen? |
| `last_run_text` (plural, :229-232 / de :228-231) | one: %1$d song becomes what it was before the last run. The app then leaves it alone until you tap Retry on it. / other: … | one: %1$d Song wird wieder so, wie er vor dem letzten Lauf war. Die App lässt ihn danach in Ruhe, bis du bei ihm „Nochmal versuchen“ tippst. / other: … | one: %1$d song becomes what it was before the last run. The app then leaves it alone until you tap Start over on it. / other: %1$d songs become what they were before the last run. The app then leaves them alone until you tap Start over on them. | one: %1$d Song wird wieder so, wie er vor dem letzten Lauf war. Die App lässt ihn danach in Ruhe, bis du bei ihm „Neu beginnen“ tippst. / other: %1$d Songs werden wieder so, wie sie vor dem letzten Lauf waren. Die App lässt sie danach in Ruhe, bis du bei ihnen „Neu beginnen“ tippst. |
| `last_run_confirm` (:233 / de :232) | Take back | Zurücknehmen | Undo | Rückgängig |
| `last_run_row_changed` (new) | — | — | Changed: %1$s | Geändert: %1$s |
| `last_run_row_no_details` (new) | — | — | Details not kept | Einzelheiten nicht festgehalten |
| `last_run_row_gone` (new) | — | — | not on the phone any more | nicht mehr auf dem Handy |
| `last_run_loading` (new, only while the records are read) | — | — | Reading the songs … | Die Songs werden gelesen … |
| item names in the row | the same as above, lower case at the start of the sentence: "lyrics, cover, genre" | "Songtext, Cover, Genre" (the German noun of `song_sugg_item_lyrics`, de :687 region; the task reads it) | | |

### C. Model download (SettingsTexts.kt, SetupTexts.kt)

| Key | Now, English | Now, German | Proposed English | Proposed German |
| --- | --- | --- | --- | --- |
| `settings_model_failed` (strings.xml:561 / de :553) | Failed: %1$s | Fehlgeschlagen: %1$s | unchanged (the argument is now a short reason below, never the raw text) | unchanged |
| `model_problem_missing` (new, G1, short reason) | raw "HTTP 404" etc. | raw | the server does not have the file | der Server hat die Datei nicht |
| `model_problem_missing_next` (new) | — | — | The app cannot fix this. It tries again now and then, and a newer version of the app may know the new place. | Das kann die App nicht beheben. Sie versucht es immer wieder, und eine neuere Version der App kennt vielleicht den neuen Ort. |
| `model_problem_busy` (new, G2) | raw | raw | the server is busy | der Server ist gerade überlastet |
| `model_problem_busy_next` (new) | — | — | The app tries again by itself. You do not have to do anything. | Die App versucht es von selbst noch einmal. Du musst nichts tun. |
| `model_problem_wrong` (new, G3) | raw "hash mismatch" / "too large" | raw | the file is not the expected one | die Datei ist nicht die erwartete |
| `model_problem_wrong_next` (new) | — | — | The app threw it away. Tap Download to try once more. If it fails again, only an update of the app will help. | Die App hat sie verworfen. Tippe auf „Herunterladen“, um es noch einmal zu versuchen. Klappt es wieder nicht, hilft nur ein Update der App. |
| `model_problem_interrupted` (new, G4) | raw "incomplete" etc. | raw | the download was interrupted | der Download wurde unterbrochen |
| `model_problem_interrupted_next` (new) | — | — | What has arrived is kept. The app goes on by itself as soon as a network without a data limit is there. | Was angekommen ist, bleibt erhalten. Die App macht von selbst weiter, sobald ein Netz ohne Datenlimit da ist. |
| `model_problem_space` (new, G5) | raw | raw | not enough storage | nicht genug Speicher |
| `model_problem_space_next` (new) | — | — | Free some storage on the phone. The app then goes on by itself. | Gib Speicher auf dem Handy frei. Danach macht die App von selbst weiter. |
| `model_problem_other` (new, G6) | raw | raw | the download did not work | der Download hat nicht geklappt |
| `model_problem_other_next` (new) | — | — | The app tries again by itself. If it keeps failing, a newer version of the app may help. | Die App versucht es von selbst noch einmal. Klappt es weiter nicht, hilft vielleicht eine neuere Version der App. |

"Tap Download" / "Tippe auf „Herunterladen“" names the setup step's button (`setup_models_action`: "Download" / today "Laden", strings.xml:112 / de :111; the wording pass makes it "Herunterladen", the text here already uses the final word). The settings' button on a failed row carries a label this spec did not read (SettingsScreen.kt:589-600); the task takes the label from there and the sentence follows it.

## Testing Strategy

Every rule has a named test; each is run red for the right reason before the code, and the author's report lists those that were not (CLAUDE.md, "Subagents").

| Rule | Test (new unless named) | Kind |
| --- | --- | --- |
| 1, 2 | `ChangeRecordBuilderTest`: one case per item of the table in 4 (differs, same, empty before, empty after), text cut at 200, genre and mood kept with "; ", a before that is null, an empty list | JVM |
| 1, 10 | `UndoChangesAllPathsTest`: a write by each source (job, service, owner's cover, explicit mark, BPM, clean-up, "Accept", "Accept all", an `.lrc`-only write) leaves a step with a record; a write put back (no room for the step, a failed check, a cancel) leaves neither; record and step are in one transaction (a failing insert leaves none) | JVM, Robolectric, files built through the core (MP3, FLAC, M4A, Opus) |
| 10 | `UndoChangesGoWithStepTest`: take back, changed outside, sweep of a gone song, a step without its part, "Delete undo data" each remove the record; the room figure counts it and "Delete undo data" frees what was counted | JVM |
| 12 | `QueueDatabaseUpgradeTest` (extend): version 20 to 21 (and 19 to 21 through 20) keeps songs, memories, safety rows, journal rows and steps; an old step reads with no record; `IndexReadVersionPinTest`: `INDEX_READ_VERSION == 5` | JVM |
| 3, 4 | `UndoCardStateTest` (no Compose): the card's state for each item, each kind of lyrics, each cover answer (picture, no picture, none), explicit on and off | JVM |
| 5 | `UndoCardEarlierStepsTest`: one, two, three steps; after a take-back the older one shows; a second step in the same run | JVM |
| 7, 9 | `UndoCardNoRecordTest`: a step written before the column (version 20 and older), a record that does not parse, an unknown version, a `.lrc`-only step; no step: no card; the result line with the older step's card | JVM + Compose |
| 8 | `UndoCardStampTest`: each row of the table of rule 8, **and that no row of it deletes or forgets a step** (the step is still there after the card was built) | JVM (the fake `MediaFiles` gives each answer: equal, differs, null, pending, trash) |
| 11 | `ChangesShownTriggerTest`: building the card and the dialog's list enqueues no job, posts no notification, changes no stamp and writes no row outside `undo` reads | JVM |
| 13 | `ChangeRecordDecodersTest`: a cover that is not JPEG or PNG, a decoder that returns null, a 20 000 × 20 000 header, a core that cannot read before; the write ends `WRITTEN` in all of them | JVM, with built fixtures |
| 14, 15 | `LastRunListTest`: the rows of a run come from the newest step of each song of that run and no other; a song written in two runs is in the second only; order; a song unknown to the index is last; no record: "Details not kept" | JVM |
| 15 | `LastRunDialogScreenTest` (native graphics, both languages, font scale 1.0 and 2.0): 1 song, 3 songs, 800 songs (only visible rows composed; the sentence and the buttons stay), long titles, a song without artist | Compose |
| 16 | `LastRunDialogRunNumberTest`: a run that begins between the question and the tap: nothing is taken back, `RUN_NOT_LAST` shows; the list taken equals the list shown | JVM (`ListController`, fake clock; the test waits for the end of its coroutines) |
| 18, 21 | `ModelProblemTest`: every row of the table of rule 18 (and 30 invented strings, the empty string, "HTTP", "HTTP 99999999999", "HTTP x") gives a group; groups as in 20; G3 only for #2 and #4 | JVM |
| 21 | `ModelStoreFailureReasonsTest` (extend `ModelStoreTest`): a fake source that throws each exception type; the stored text is the short fixed one; the platform's text is not stored; `permanent` unchanged | JVM |
| 22 | `ModelFailureTextsTest` (native graphics, both languages, font scale 2.0): a row and a setup step per group; no raw text on screen; the next step is shown | Compose |
| texts | `StringsPairedTest` (exists: both languages carry the same keys; extend with the new ones) | JVM |
| Background work | every test that starts a worker, a loop or a view model's first build waits for its end, no sleeping (CLAUDE.md) | |

On the phone, with the screenshot read before the owner is told (CLAUDE.md): after the job wrote lyrics and a cover for a song in "Just do it": the card shows both items with before and after; a song with two steps shows the older-steps line; a run of the owner's library: the dialog lists the songs; a model download with the network switched off and with the server's address made wrong (a debug source), both in German.

## Boundaries

- **Always:** the card and the dialog show only what the record says; a side that was not read is said, not guessed; the take-back's own checks (checksum, grant, room) decide, never the card; the record is written in the step's transaction.
- **Ask first:** storing more of a song's content than a count (lyrics text, full pictures) in the undo data; rebuilding records for old steps; a source per item (the interview); a limit of time or size on undo data (SPEC-undo, Boundaries).
- **Never:** a record of a title, an artist or a text that leaves the phone; a step or a record deleted on the word of a stamp; a raw error text or a host name on a screen; a shown "next step" that is not true of what the app does (the worker's retry and `permanent` decide what is promised).

## Success Criteria

1. The tests above pass; `scripts/check.sh task` is green.
2. Pixel 9: a song that "Just do it" gave lyrics and a cover shows, in its song view, "Lyrics: Before: none, After: 23 lines, 23 timed" and "Cover" with two small pictures, besides today's date line; the take-back works as before.
3. A song with two steps shows the newest step's items and the line about the earlier one; after the take-back the older step's card shows.
4. "Undo the last run" after a multi-song run lists the songs by title with what changed; with the 697-copy library of release 2's check, or a comparable one of several hundred songs, the dialog opens at once and scrolls steadily.
5. A model download that fails (a debug source: 404, 503, a wrong hash, a cut stream, a full disk) shows a German reason with a next step, never raw text; the next step is true (the worker retries, or does not, as the text says).
6. Before the release (CLAUDE.md, "Files from elsewhere", "Decoders"): records built for writes over real files of several sources (free-licensed ones, or the owner's own outside the repository) in MP3, FLAC, M4A and Opus; what breaks becomes a built fixture.
7. The owner can say from the card what the app did to a song without another app.

## Open questions for the owner

All eight are answered with the recommendation written next to them (owner, 2026-12-22, "Ja" at one checkpoint to the recommendations as a whole; he did not answer them one by one).

1. **Is a change record kept with every new step? (the whole of A depends on it)** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** **(a) A record per step at the write** (rule 1): one nullable column, database version 21, some hundred bytes of text per step and, for a cover change, two small pictures (estimated 6 to 16 KB, not measured: library-84 measures it); counted in "Undo" in the settings and freed by "Delete undo data"; old steps stay without it.
2. **Steps that already exist (everything written in releases 2 to 7) have no record.** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** Show today's line and "What exactly changed was not kept for this change"; rebuild nothing (item d).
3. **Several steps: only the newest step's items, with a line for the older ones (rule 5), or one merged "oldest before → file now"?** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** The newest step only.
4. **The dialog's order.** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** By title, because the owner scans for a song he knows, and it is stable.
5. **May the menu entry's dialog be tied to the run number it listed (rule 16)?** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** Yes.
6. **Album artist, and any other field the core reads but the app does not write.** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** Left out of the card (it is not the app's change) but kept in the record's version-1 shape so it can be added; the test of rule 2 covers "a field the app did not mean to change".
7. **Model failures: six groups instead of the three the plan named; may `ModelStore.fetch` store the short fixed reasons "network" and "no space"?** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** Yes to both (item j: six groups); the platform's text goes to the log only.
8. **The sentences themselves** (tables A, B, C, English and German). **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** The sentences stand with the words of the word list from the start ("Undo", "Handy", "Herunterladen", "Start over"); the owner sees them in screenshots and may change them.

## Facts not verified in the code

- That the alignment service's and the owner's own writes pass the counter as it stands to `keepStep` (SPEC-undo 5 says so; only `result.run` at Library.kt:586 was read, which is null for them).
- Where `SuggestionCodec` is (named in Suggestions.kt:42; no definition was found by search), and so exactly how `Said.Words` is built for genre and mood; rule 4 asks the task to reuse it.
- That the platform's disk-full exception carries "ENOSPC" or "No space left" in its message on the target phones (rule 21).
- The label of the download button on a failed lyrics-model row in the settings (SettingsScreen.kt:589-600 was only seen to exist).
- That a tap on that button on a failed row starts the download again for the lyrics' group as it does in the setup (the genre-and-mood section offers it, GenreMoodModels.kt:49-51).
- The size of a 96 px JPEG cover on real covers (the estimate 3 to 8 KB).
- That `SongRow.title` for a song without a title has a fallback in the list (ListState.kt:19-22 was read; the fallback was not).

## Tasks

No task waits for an answer of the owner any more (owner, 2026-12-22); the order of the build is in `tasks/plan-release-8.md`, "The build of 2026-12-22" (phase 6: library-84, 85, 86, models-46, app-shell-140 to 143, after library-33's database version 20). Ids: `app-shell` from 140 as asked. For `library` the next free number in `tasks/todo.md` is 44 (highest there: library-43), plus 40 gives **library-84**; for `models` the highest in `tasks/todo.md` is models-5, so the next free is 6, plus 40 gives **models-46** (the specs mention models-7 as the highest anywhere; 46 is clear of it). Each task: tests first, run red for the right reason, the diff read before the commit.

| Task | Size | What | After |
| --- | --- | --- | --- |
| library-84 | S | **Database version 21**, after library-33's version 20 (SPEC-status): column `undo.changes`, `QueueDatabase` **version 21** (after library-33's version 20), `UndoStep.changes` read and written, the record counted in `UndoStore.bytes`; upgrade test, pin of `INDEX_READ_VERSION` (rules 10, 12). Measure a 96 px cover thumbnail on real covers | library-33 |
| library-85 | M | `ChangeRecord` (JSON, version 1) and its builder from before and after `SongDetails`, covers and `.lrc` facts; the ticket keeps the check's read of the song after; `keepStep` stores it in the step's transaction; all-paths test; decoders test (rules 1, 2, 10, 13) | 84 |
| library-86 | S | Read side: the newest step with its record and the count and oldest date of the older steps; the list of a run's songs from `ofRun`/`ofLastRun`, with the records in one query; the stamp answer of rule 8 as a value, forgetting nothing (rules 5, 8, 14) | 84 |
| models-46 | S | `ModelProblem.of` (pure, total); `ModelStore.fetch` stores short fixed reasons for network and no space errors and logs the platform's text; the worker's rule unchanged (rules 18, 20, 21) | |
| app-shell-140 | S | Strings of A, B, C in both languages and the strings-paired test; the card's state (`UndoCardState`: items, earlier steps, the label of rule 8, no-details) without Compose (rules 3, 4, 5, 7, 8, 9) | 86 |
| app-shell-141 | M | The undo card in the song view: rows, cover pictures, lyrics line, the earlier-steps line, font scale 2.0 and both languages in native graphics mode; the trigger test; phone check (rule 11) | 140, 85 |
| app-shell-142 | M | The dialog of "Undo the last run": list, loading line, order, the run number of the menu entry's dialog, the 800-song test (rules 14 to 17) | 86, 140 |
| app-shell-143 | S | The model rows and the setup line say the short reason and the next step; native graphics test in both languages (rules 19, 22) | 46, 140 |
| app-shell-144 | S | **An open phone step, blocks no task:** checkpoint on the phone: the screenshots of the card, the dialog and a failed download in German are read; records over real files of several sources (success criteria 2 to 6). The release's "what is new" entry (which mentions this work) is written by the one closing task app-shell-150, not here | 141 to 143 |
