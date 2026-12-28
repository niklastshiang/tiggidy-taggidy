# Delta spec: undo — what the app wrote can be taken back

Status: approved by the owner on 2026-12-03 ("freigegeben"), with Claude's five choices below.
Built (library-16 to -18, pipeline-14, app-shell-25 to -27); checkpoint passed on the Pixel 6 on
2026-12-03. Intent: `docs/intent/undo.md` (confirmed
by the owner on 2026-12-03).

Changes the shipped modules `library` (it keeps what a write changed and takes a write back),
`pipeline` (it remembers a song that was taken back and leaves it alone) and `app-shell` (the
song view, the list and the settings offer it). For release 2.

What does not change: how a song is read, looked up, aligned and written; the copy before every
write and the check after it (SPEC-library); the scope rules; the bar.

## What changes

### `library`: a step per write

1. **What is kept.** A write that passed its check (SPEC-library, "A copy before every write, a
   check after it") leaves a *step* before its copy goes. A write whose step was not kept whole is put back at the next start (owner, 2026-12-16; SPEC-library, "A row found when the app or the job starts"); an interrupted undo is not (its rule stays). The copy is the file before, the song
   is the file after. The step holds:
   - the bytes of the file before that lie between the common start and the common end of the
     two files (the *part*), as a file in `filesDir/undo/`;
   - where the part belongs (the length of the common start), the size of the file before and
     of the file after, and the SHA-256 of each;
   - the stamp the song had after the write;
   - the `.lrc` next to the song: that this write created it, or the text it had before this
     write changed it, or that the write did not touch it;
   - the song's URI, when it was written, and the number of the run (5);
   - from release 8 on (database version 21), the *change record*: what differs between the song
     before and after, both sides each, built in the same call and stored in the same transaction
     as the step (SPEC-changes-shown 1, 2, 10); it goes with the step in every way a step goes,
     and a write that cannot build it keeps the step without it.

   For Ogg and Opus the part is nearly the whole song, because the write renumbers every page;
   nothing special is done for them. A write of the `.lrc` alone (the core does
   not write lyrics into that kind of file) leaves a step without a part.
2. **Without the step, no write.** The room is asked for before the edit: the copy and the
   part together need at most twice the song's size, plus 50 MB; without that the song is not
   touched, it is skipped and tried again in a later run, and the storage notice shows
   (SPEC-library's rule for the copy, with the larger figure). Should the step still not be
   stored after the edit (the room went meanwhile, or an error), the copy is written back over
   the song and the song is skipped in the same way.
3. **Taking a step back** (`UndoTaker.takeBack(song)`), always the song's newest step:
   - A safety row of the song that is still open (a write or an undo that did not end and was
     not settled at the start, for want of write access, say) is settled first, as at the start
     (SPEC-library). When it is still open afterwards, nothing is changed, the steps stay, and
     the answer is `BUSY` (2026-12-05, review of release 2, finding 1: the fragment such a row
     stands for read as changed outside, and every step of the song went). As built 2026-12-18
     (owner not asked): the tap takes the song's write grant through `GrantTaker` **before** it
     settles, so a repair that waited for a grant runs now; when the song has no grant even then
     (no window, request refused) the answer is `FAILED` (the existing text for a write that
     could not be taken back), not `BUSY`, whose text ("working on songs right now") would be
     false; steps and row stay.
   - The song's SHA-256 is compared with the step's "after". Equal: go on. Equal to the step's
     "before": the step was already taken back (an interrupted undo that went through); only
     the bookkeeping below is done. Anything else: the file was changed outside the app, it is
     left as it is, every step of the song goes, and the answer is `CHANGED_OUTSIDE`.
   - The file before is put together in `filesDir/safety/` from the song's common start, the
     part and the song's common end, and its SHA-256 must be the step's "before"; if not, the
     song is left as it is, the step goes, and the answer is `FAILED`.
   - That file is registered as the song's safety copy (the row of SPEC-library, its "before"
     the step's "after" and its "after" the step's "before"), written over the song, and the
     song's SHA-256 is checked once more. An undo that does not end is thus
     settled like a write that does not end; whichever state the file is found in then, the
     next tap sees it by its checksum.
   - The `.lrc`: one this step created is deleted; one this step changed gets its text back;
     an `.lrc` the app did not create is never touched.
   - The step and its part go. Older steps of the song stay: the next tap takes back the write
     before, down to the file before the app's first write.
   - Needs room for one more copy of the song (its size plus 50 MB); without it nothing is
     changed and the answer is `NO_ROOM`.
4. **The stamp.** Taking back gives the file a new stamp, and that is the app's own doing. Who
   can change a song's stamp: the app's write, the app's writing a copy back, the app's undo,
   another app, the user. Only the last two make the song new again: the queue keeps the stamp
   after the undo as its own (`keep`), and `pipeline` gets it (6). A test shows that a run after
   an undo does not queue the song.
5. **Runs.** A counter in `QueueDatabase` goes up when a run of the job starts that may hand
   songs over (not a continuation of one that reached its budget), "Synchronise now" and Retry's
   run included, and when the clean-up of all songs starts (SPEC-lyrics-cleanup); the alignment service, and
   what the owner chose in the song view (cover, explicit mark, BPM), use the counter as it stands when
   they write. Every step
   carries it. *The last run* is the highest number any step ever carried; it is remembered
   apart, so that taking the last run back does not make the run before it the last one.
   `UndoTaker.takeBackLastRun()` takes back the newest step of every song that has a step of the
   last run, one song after the other, and answers how many went back and how many could not
   (changed outside, no room, failed). A song written in two runs (the second finds what a service had not
   answered for, SPEC-pipeline "One write, then a second") has two steps; "Take back the last run" takes
   back the second only, the first stays and can be taken back with the song's own action, which is true
   to the owner: the last run is what the last run did.
6. **Not during work.** A song that is being written is not taken back at that moment, and
   nothing is taken back while a run of the job or the alignment service is at work: the
   actions say so and do nothing. From its start to its end an undo counts as a write of its
   song in the process: a run of the job or the service that starts meanwhile and comes to the
   song does not write it, and tries it again in a later run, as when the room is short (no
   notice; the alignment loop ends for now, as then). A write and an undo of one song are
   registered under one lock, so they never both begin (2026-12-05, review of release 2,
   finding 4: "not during work" was checked only when the undo began, and a run that started
   during the undo could write the song between the undo's check and its write). Who can start
   such a run during an undo: the job (a new song in the media index, the period, the owner's
   "Run now") and the alignment service; the undo itself writes nothing through the library.
7. **What makes steps go:** being taken back; the song gone from the media index (while the app
   holds `READ_MEDIA_AUDIO`, as for safety rows); a song found changed outside when a step is
   to be taken back; the owner's "Delete undo data". Nothing else: no time limit, no size
   limit (owner, 2026-12-03). A part without a step, or a step without its part, found at the
   start, goes; a step without its part takes every older step of its song with it, because
   each step can only be taken back from the state the newer one left. Storing a part and
   writing its step are one step for this sweep and for "Delete undo data": each waits for the
   other, one lock in the process (2026-12-05, review of release 2, finding 2: the sweep runs at
   every start of the app, the job and the service, and could delete a part stored a moment
   before its step; "Delete undo data" could leave a step without its part). The same holds for
   the file before that an undo builds in the safety folder: it gets its safety row in the step
   that builds it, so a restore at a start in between does not take it for a copy without a row.
8. **`QueueDatabase` version 9:** a table `undo` (one row per step) and the two counters.

### `pipeline`: a song taken back is left alone

9. After a step is taken back, the song's memory is `taken back` under the stamp the file has
   then: no lookup, no alignment, no write, no lyrics check, whatever the song lacks; only the quality check, which reads and writes nothing, still runs (SPEC-quality-check 8; owner, 2026-12-15). The memory is
   written before the undo changes the file, for a stamp not known yet; the undo then names the
   stamp it saw, and when it could not (the process died in between, or the stamp did not move
   in time), the job takes the first stamp it reads the song with, before any work, as the
   undo's (2026-12-05, review of release 2, finding 3: the memory was written only after the
   undo had read its stamp, and a process that died in between left the song to be written
   again by the next run, against the owner's undo). Who can change the stamp between the undo
   and that run: the undo, the start that settles an unfinished undo (both the app's), another
   app or the user while the app is not running, whose change is then taken for the undo's. It ends with
   Retry (which clears the memory, as for `failed`) or with a change of the file from outside
   (a new stamp, as for every memory). Waiting texts and a remembered check of the song go.

### `app-shell`

10. **Song view:** a song with a step shows "Take back change" with the date of the write
    below it. A tap asks once ("The file becomes what it was before <date>."), then takes the
    step back and shows the result: taken back; "The file was changed outside the app, it
    cannot be taken back"; "Not enough storage"; "Could not be taken back". Afterwards the
    view reads the song again; a song that still has a step still shows the action. A step taken
    back is told with its own date, "Taken back: the change of Dec 3, 2026." (not "the file is
    what it was before", which is false while an earlier change is still in the file;
    2026-12-11, app-shell-64). A song
    that was taken back shows "Taken back. The app leaves this song alone." next to Retry.
11. **List:** when the last run has steps, the list's menu has "Take back the last run"; the
    dialog names the number of songs, its confirming button is in the error colour. The result
    is told in one line ("12 songs taken back, 1 could not be"). In the list, a song that was
    taken back reads "taken back".
12. **Settings:** a section "Undo" with the room the undo data takes and a button "Delete undo
    data" (a dialog, the button in the error colour). The cover before the app (SPEC-cover 9) is
    undo data too. Afterwards nothing can be taken back. Since release 6 the covers the swipe found are
    counted in the room and deleted with it, and the button shows whenever there is room to free, also
    with no step left (SPEC-cover 13, app-shell-66).
13. All texts in English and German.

## Claude's choices, for the owner

- Without room for the step the song is not written (2), rather than written without undo.
- A file changed outside loses its steps the moment that is noticed (3), rather than keeping
  data that can never be used.
- Whether the file is still the app's is decided by its checksum at the tap, not by its stamp:
  a stamp can change without the bytes changing.
- A song taken back stays untouched until Retry even when an older step of the app remains in
  it (9).
- The last run stays the last run after it was taken back (5): there is no walking back
  through older runs.

## Testing Strategy

- JVM tests (Robolectric), files built by the tests through the core (MP3, FLAC, M4A, Opus):
  after a write and `takeBack` the song is byte for byte the file before; two writes and two
  undos pass through the file between them; a file changed after the write is left alone and
  its steps go; an undo found half done is finished or seen as done at the next tap; no room;
  the `.lrc` created, changed, foreign; a write without room for the step is undone and
  skipped; steps of a gone song go; the upgrade from version 8 keeps songs, memory and safety
  rows.
- The trigger rule: a run after an undo neither queues the song nor hands it over; after Retry
  it does.
- The last run: steps of two runs, only the newer run's songs go back, and afterwards the
  action is not offered for the older run.
- Screens: the song view's action, dialog and four results; the list's menu entry and dialog;
  the settings' figure and button; both languages.
- Coverage: Kotlin lines ≥ 85 % (95 % when this was built; ADR 0010, 0011).
- Before the release: write and take back on real files from several sources (CLAUDE.md,
  "Files from elsewhere"): the owner's local music through the core and the same byte logic
  outside the phone, and by hand on the Pixel 6.

## Success Criteria

1. The tests above pass; `scripts/check.sh task` green.
2. On the Pixel 6: a new song gets its lyrics; "Take back change" makes the file's SHA-256 the
   one it had before (taken with `adb` before and after), its `.lrc` is gone, and the next run
   leaves the song alone; Retry writes it again.
3. On the Pixel 6: "Take back the last run" after a run over several songs takes all of them
   back.
4. The settings show the room and the button empties it; the song view then offers nothing.

## Boundaries

- Always: the checksum before anything is written over a song; the file is never changed when
  it is not the one the step describes.
- Never: taking back a file the app did not write; touching an `.lrc` the app did not create;
  deleting undo data to make room without the owner's tap.
- Ask first: any limit of time or size on the undo data; a smaller form for Ogg and Opus.
