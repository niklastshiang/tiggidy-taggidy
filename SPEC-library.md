# Spec: library — V1

Status: approved by the owner on 2026-11-28; built and accepted on the owner's phone on 2026-11-29
(owner: criterion 5 by JVM tests only). Updated on 2026-11-29 to the spike's result
(`spikes/background-write/RESULTS.md`) and the owner's answers at the spike checkpoint.

Module `library` from `CAPABILITY-MAP.md`. Kotlin, in `app/`. Depends on no other module; `pipeline`
uses it.

## Objective

`library` is the app's only contact with the phone's shared storage. It notices songs that other
apps put into `Music/` or `Download/`, opens them for reading, and writes the results back: tags
into the song itself, and a `.lrc` file next to it. It also owns the one-time setup of the
permissions and the background job that runs the work.

The user is the owner, on a Pixel 9 Pro XL with GrapheneOS (until 2026-11-29; since then a Pixel 6, Android 17, GrapheneOS); other users on Android 16 or newer (ADR 0008)
come later. Success means: after the setup, a song the owner downloads is picked up and written
back without the owner doing anything. The spike showed that Android allows the write from the
background on the owner's phone, so no notification tap is needed (ADR 0007).

### What it provides to `pipeline`

```kotlin
/** `pipeline` implements it; the background job hands it one queued song at a time. */
fun interface SongSink {
    suspend fun process(song: Song): SinkResult   // DONE, SKIPPED, NOT_READY, IO_ERROR or WAITS
}

interface Library {
    /** A read-only file descriptor for Rust (ADR 0002) and the file's stamp; the caller closes it. */
    fun openForReading(song: Song): OpenedSong

    /** Writes tags and `.lrc` files for a batch; see "Writing" below. */
    suspend fun write(batch: List<SongResult>): WriteOutcome
}

data class Song(val uri: Uri, val relativePath: String, val displayName: String,
                val mimeType: String, val durationMs: Long, val generationAdded: Long)
```

New songs reach `pipeline` through `SongSink`, not through a `newSongs()` call: the job decides
when work may run (plug state, budget), so it pushes songs instead of `pipeline` pulling them
(2026-11-29, library-6 to library-8). `DONE` marks the song done; `SKIPPED` marks it skipped, and
skipped songs go back into the queue at the start of the next run (except those whose remembered answer says nothing is due, SPEC-status F10, `SPEC-why-again.md`), so a file still being changed
is not retried at once (not at the start of a follow-up run, which continues the same work: review
before release 1, 2026-12-03; until then a library with more skipped songs than one run's budget
handles would queue them all again in every follow-up, never reach the songs behind them and never
stop); `WAITS` (2026-12-18, SPEC-write-grants 3) sets a song aside as waiting for the app's write grant: it is
not looked up, not counted as skipped, failed or not ready, and does not end the run; the app takes the
grants while a window is visible and puts such songs back in the queue; `NOT_READY` leaves it queued and ends the hand-over, or skips it once a song of the run was
finished (SPEC-pipeline, "A service that does not answer", last bullet; review of release 3, finding 2);
since 2026-12-16 a service that does not answer is not a reason for it, except for want of any network:
such a song is `SKIPPED`, or `DONE` after a write, and asked for what is missing in a later run. The run
that ends unplugged queues one run for the charger also while a service failed and songs are due
(`workLeft`), as it did when such songs stayed queued.

`OpenedSong` holds the descriptor and the file's stamp at reading time: size, `DATE_MODIFIED` and
`GENERATION_MODIFIED` (the generation as well, because `DATE_MODIFIED` counts whole seconds).
`SongResult` carries, per song, that stamp, the tag changes (as a function that edits an open
read-write file descriptor, done in Rust by `tags`) and, from library-9, the `.lrc` text; for the check after the write also the lyrics, the basic tags,
the cover, the BPM and the explicit mark it meant to write.
`WriteOutcome` lists each song as written, changed or gone since it was read (both skipped), refused
(write access not granted), without room, unsupported or failed (the edit threw). A refusal of the
core counts as unsupported only when the file is byte for byte as before; when an earlier part of the
same edit is already in it, the safety copy goes back and the song has failed (review of release 3,
finding 1).

### Scope rules (tested)

- **In scope:** audio rows of the media index whose `RELATIVE_PATH` starts with `Music/` or
  `Download/`, on any external volume, with one of the MIME types `audio/mpeg`, `audio/flac`,
  `audio/ogg`, `audio/opus`, `audio/mp4`, `audio/x-m4a`, `audio/aac`, and that the owner did not leave
  out (release 9, `SPEC-leave-out.md`).
- **Gone songs leave the queue** (2026-11-29, found on the owner's phone): when a song's turn
  comes, the run first checks that its media-index row still exists; a deleted song is removed
  from the queue and never handed to `pipeline`. An error while checking stops the run and keeps
  the song queued.
- **Never touched:** anything outside those folders; rows with `IS_PENDING = 1` (another app is
  still writing them); files the app did not open through the media index.
- **New** means a row whose URI the queue does not know yet, found among the rows with a
  `GENERATION_MODIFIED` above the generation stored after the last run, per volume
  (`MediaStore.getGeneration`, read before the query). Not `GENERATION_ADDED`: a download is
  inserted as pending, which already fires the trigger, and when it is finished only its
  `GENERATION_MODIFIED` moves; a query by `GENERATION_ADDED` would lose it once a run has stored a
  later generation. Known URIs (songs already queued, done or skipped, also after the app wrote
  their tags) stay as they are (2026-11-29, found while planning library-4).
- **A known song whose file changed is looked at again** (owner, 2026-12-02, found on the phone:
  four songs replaced by retagged files without lyrics stayed "done" for good). A known URI
  among the rows above the stored generation whose state is done is queued again, with its
  origin kept (a new song stays new, an existing one existing); `pipeline` then decides as for
  any song, so a song that still has everything is read once and is done again without a write.
  A song that is gone takes its entry in `pipeline`'s memory with it, and since release 6 its quality
  verdict and the covers the swipe found (as built, the rows of `identify`, `cover`, `tempo` and `genre_mood` stay behind, and so do those of the kept names; release review, 2026-12-15).
- **The app's own write does not queue the song again** (owner, 2026-12-03; before, the one
  extra read was accepted, and on the phone a song whose lyrics had just been written without
  power read "queued" until the charger came). After a write through `library`, the song's
  queue row keeps the file's stamp as the write left it (size, modification time and the media
  index's generation, read again after the write). A known, done song among the changed rows is
  queued again only when its stamp differs from the kept one; a change by anyone else moves the
  stamp and queues it as before. A row without a kept stamp (written before this rule) behaves
  as before.
- **A done song with more to do is queued again** (2026-12-07, found on the phone: after the update
  from release 2 to release 3's build, the 30 songs whose lyrics were done stayed "done", and none
  of them got a tag or a cover). "Done" says the lyrics are done. At the start of every run that
  is no continuation, where skipped songs go back into the queue, `pipeline` names the done songs
  `identify`, `cover` or, at the charger, `tempo` still has work on (SPEC-identify, "pipeline"), and they are queued again
  with their origin kept. Songs in any other state stay as they are.
- **A known song that moved or was renamed** (review before release 1, 2026-12-03; until then
  the queue kept the first name and folder, so the `.lrc` went to the old place): a known URI
  among the changed rows takes the row's folder, name and type. A known song whose folder is no
  longer in scope leaves the queue, `pipeline`'s memory and the index, as a deleted one does.
- **Follow-up runs of "Synchronise now"** keep to its rule: without power they stop at 20 %
  battery, as the alignment does (SPEC-pipeline).
- **The existing library once, then only new songs** (owner, 2026-11-28): on the first run after
  the setup, every in-scope song already on the phone is queued as the backlog. From then on only
  new songs are queued. New songs go before the backlog. At minutes per song the backlog takes
  many job runs; its progress survives restarts.

### Noticing new songs

- **Since release 13 no run waits for a network, only its lookups do** (owner, 2026-12-30; `SPEC-work-offline.md`, which wins over every "unmetered" below). "Work on songs now" so has no network
  rule either: it stands behind a follow-up, and its switch for mobile data is asked before every request.
- **When the job runs** (owner, 2026-11-29): a WorkManager job runs on a content-URI trigger on
  `MediaStore.Audio.Media.EXTERNAL_CONTENT_URI` (descendants included) and periodically, with the
  constraint "unmetered network" only, which needs the `INTERNET` permission (see Setup). It does
  not use the constraint "charging". (The library-1 spike blamed "charging" for a job that did not
  start; the job-start spike found the real cause: the app had no `INTERNET` permission.)
- **The owner's "Work on songs now" on a network with a data limit** (SPEC-status F6; owner, 2026-12-18, "4. ja, wenn man das explizit aktiviert"; app-shell-84b): the one-time run that "Work on songs now" queues
  (and its continuations, which stay manual) asks for an unmetered network, like every other run, **unless the owner switched on "Work on songs now may use mobile data"**
  in the settings (off by default; kept in the settings' preferences as `manual_metered`): then it asks for any connected network (`NetworkType.CONNECTED`). Nothing else changes: the trigger, the periodic job,
  an automatic follow-up or continuation and the run that waits for the charger keep the constraint "unmetered network" whatever the switch says, and the alignment service never needed a network. The switch is read when the run is queued
  (the owner's tap, or a manual run's continuation), so a change holds from the next queued run on. Such a run **takes the place of a follow-up that only waits** (2026-12-30, seen on the phone: it stood behind one that waited for a
  network without a data limit, and did not start); a run that is at work is never replaced, the manual one queues behind it, and with the switch off nothing changes (`LibraryScheduler.enqueueManual`). **Who can change it:** the owner, by the settings' switch, and nobody else; no run, the service, the status card
  or a reload writes it, and turning it starts no run (tests: `ManualMeteredTest`, `ManualMeteredSettingTest`, `LibraryWorkerTest`).
- **Check interval, a setting** (owner, 2026-11-29): the periodic run's interval is set by the
  user: 15 minutes (the default, WorkManager's minimum), 1 hour, 4 hours, 12 hours, 1 day or 1 week
  (owner, 2026-12-02: up to once a week, fewer steps; 30 minutes and 2 hours went, a stored one
  reads as the default).
  A shorter interval means work starts sooner after the phone is plugged in; a longer one means
  fewer wake-ups while it is not. Changing it re-schedules the periodic run at once
  (`ExistingPeriodicWorkPolicy.UPDATE`); the value survives restarts.
- **Plugged in or not:** each run reads the plug state itself (`ACTION_BATTERY_CHANGED`,
  `EXTRA_PLUGGED`; any of AC, USB, wireless counts). Unplugged, it only updates the queue: it
  re-registers the trigger, queries rows above the stored generation and queues them, then ends.
  Plugged in, it also hands queued songs to `pipeline`. A run the user started with "Synchronise now"
  (SPEC-app-shell; owner, 2026-12-02) hands them over unplugged too and does not stop when unplugged. The stored generation moves only after the
  rows are queued.
- **Work that waits for the charger starts when it comes** (owner, 2026-12-02; found in
  pipeline-7: after plugging in, the work went on only at the next periodic run, which with the
  check interval up to a week could be a week away). A run that ends unplugged with work left
  (queued songs, or songs waiting for alignment, a check (since release 6 also the quality check), their tempo or their mood, or, while the MAEST file is
  ready, a genre only the service can hear: SPEC-genre-mood 9) queues one one-time run that requires charging
  (WorkManager's charging constraint, with the job's network rule as for every run; one at a
  time, kept if one already waits). It does what a plugged-in run does. The periodic run stays.
  When that run itself ends unplugged with work left, the next one starts 15 minutes later at the
  earliest (library-22, 2026-12-08). WorkManager goes by the battery's status ("charging" or "full"),
  the job by the plug, and the two can differ, for instance "full" with the charger already
  gone. Without the wait the run started itself again at once: on the emulator 225 times in 20
  seconds. (15 minutes is Claude's choice: WorkManager's shortest interval, as for the periodic run.)
- **A song can be put back to work inside another store's transaction** (library-63, SPEC-standings 15): `SongQueue.requeueIn(w, uri)` is
  `requeue` on the caller's `SQLiteDatabase` (state `QUEUED`, origin and the rest of the row stay; 0 rows for a song the queue does not know), so the owner's
  take-back of a no deletes the no and queues the song in one commit; only the follow-up run (WorkManager) comes after it.
- **A retry also while plugged in, and the songs set aside count as work** (library-36, SPEC-status faults F1 and F5; owner,
  2026-12-18, "5. ja"; built 2026-12-22). (F1) A run that ends **plugged in** while a service did not answer and songs are due
  for it (`failedAndDue`: a door is closed with names or covers due, or lyrics wait for LRCLIB) queues the same one run that requires
  charging, **with the 15 minutes' wait** (a run behind itself when it is the charging run: the successor), whatever the run's origin
  (trigger, periodic, follow-up, charging, manual: Claude's choice). The wait is the bound: the retry comes at most once in 15 minutes, only
  while a door is closed or lyrics wait, asks only for what is missing, and ends at the first run that finds every door open. The
  run's journal row says `CHARGING`. **Bounded since the review of 2026-12-23** (SPEC-status, "Review fix F2"): the waits grow
  (15 minutes, 1 hour, 4 hours) and there is no fourth retry until a run that is not a run for the charger, or progress, resets the count. (F5) A song that is set aside (SPEC-pipeline, "Those three are set aside") counts as work left in
  `workLeft`, with the filter of `next` (without "work on existing songs" the backlog's set-aside songs do not count): an unplugged run
  that has only such songs left queues the run for the charger, which hands them over again (a run tries the songs set aside once,
  when nothing else is queued). A song that waits for the app's write grant is no work here as before (SPEC-write-grants 3). It is no loop:
  a plugged-in run asks for nothing because of set-aside songs, and the charging run's successor waits 15 minutes.

  | The run ends as | Retry for a service that did not answer | Run for the charger because of set-aside songs |
  | --- | --- | --- |
  | handed over, plugged in | the delayed charging run, if a door is closed or lyrics wait | none |
  | handed over, unplugged | the charging run as before (its own `workLeft`) | counted in `workLeft` |
  | budget (a continuation is queued) | the delayed charging run besides the continuation | as the run's end says |
  | only queued, unplugged | as unplugged | counted in `workLeft` |
  | permission missing | none (nothing was asked) | none |
  | failed (the run threw) | none (the doors are not known) | none |
  | stopped (cancelled) | none: the next trigger or the periodic run asks again | none |
  | killed (the process died) | none: nothing is written, the next trigger or periodic run asks again | the songs stay set aside in the queue and count at the next run |
- **Long work in job pieces:** lookups, tags and covers run inside the job; alignment runs in the
  foreground service the job starts (SPEC-pipeline, decision 1; allowed with battery optimisation
  off, `spikes/fgs-speed`). The job works in pieces that end well before JobScheduler's 10-minute limit per run; while
  songs are left, the job queues a follow-up run (one-time work, same constraint) until the queue is
  empty. Between songs it re-reads the plug state and stops when unplugged; an unfinished song stays
  queued. Progress is shown in an ordinary notification.
  Since release 8 (library-34, SPEC-status 2a to 2d and 12): the notification and the status card read one source, `Progress`
  (`looking` while the songs are not counted, `update(x, y)` from the first moment of the hand-over and after every song that
  ended). x is the songs of the stretch (a run and its continuations; `RunProgress`, in memory) that ended `DONE` or
  `SKIPPED`; y is x plus `SongQueue.toHandOver` (queued, not set aside, with the filter of `next`). A song that waits for a grant,
  one that is set aside and one whose file is gone leave the work and count in neither. An I/O error of a song before any song was
  finished counts only once the system turns out to work (else the song is set aside). The text is "x of y songs done" (plural by y)
  with a bar; with no total (the queue cannot be read, or y is 0) the text is "Looking at which songs need work." and the bar has no
  value, never "0 of 0". An automatic run that is unplugged posts no notification (it hands nothing over); a manual run posts one from the
  start even if its charge turns out too low. Every run of the job also writes one row to the run journal (SPEC-status 9 to 11).

### Catch-up run at the start of the process (library-43, owner, 2026-12-21)

- **Rule.** When the app's process starts (`TiggidyApp.onCreate`, after `LibraryScheduler.start`), one run
  without a content trigger is asked for: `enqueueFollowUp(ExistingWorkPolicy.KEEP)`, the follow-up work
  with the job's network rule (unmetered). It is asked for (a) **always** when the newest recorded exit
  of the app's process was requested by the user (`ApplicationExitInfo.REASON_USER_REQUESTED`: a force
  stop, or the removal of the task from Recents) and is newer than the last exit that was answered,
  without regard to the stored time; (b) otherwise at most once in 24 hours
  (`CATCH_UP_INTERVAL_MS`, 2026-12-21, Claude's choice), the net for causes not known. It is 24 hours
  and not 15 minutes because a run that is not a continuation queues skipped songs again and asks the
  network for them again (`LibraryRun`: `requeueSkipped`, `requeueDone`; up to three LRCLIB requests per
  song that is due in a later run), and the periodic job already starts the process and runs every 15
  minutes by default: (b) at 15 minutes could double the runs (up to about 96 more a day). (a) covers
  the one cause that is known. Both times are kept in the preferences file `catch_up`
  (`last_asked`, `answered_exit`) in one `commit` whose result is the answer, written **before** the work
  is enqueued; the whole of it (reading the exit, storing, asking) runs in one coroutine off the main
  thread, as the other heavy work of `onCreate`; in case (a)
  the exit's timestamp is stored as answered, in case (b) the answered one stays. A write that fails
  asks for nothing. If the exit records cannot be read (an exception, an empty list) it is case (b).
  The run is an ordinary run: it reads every media row above the stored generation, so a song that
  arrived while no run was looking is found. What `start()` requires today (nothing: it asks neither for
  the setup nor for the permission) the catch-up run requires too; the run itself reports a missing
  permission or an unfinished setup as every run does, and queues nothing before the setup is done.
- **Why** (found on the Pixel 6 on 2026-12-21, `tasks/plan-release-7.md`, "a download right after the
  task was removed was not noticed"). With the task removed from Recents the system gives the process's
  exit the reason "user requested"; in the new process WorkManager takes that for a force stop (it reads
  the same exit record), cancels the trigger job the process was started for and schedules a new one,
  which sees only changes made after that. The song stayed unnoticed for three minutes, until the next
  change. A run that reads the media index does not depend on a trigger, so one run closes the gap
  whoever started the process. *Why (a) and not the limit alone:* the owner opens the app (a start, a
  catch-up asked for), swipes it away two minutes later, a song arrives three minutes after that: the
  trigger job's new process is cancelled by WorkManager and the limit says "not due". Exactly the
  condition under which WorkManager cancels its jobs is therefore asked about, and (b) stays for the
  causes nobody has seen.
- **Who can cause what.** *The condition of (a)*, a user-requested exit: only the owner (swipe from
  Recents, force stop in the system settings) or the system on his behalf; the app cannot end its own
  process with that reason (it ends with `System.exit`, a crash or the system's memory kill, which are
  other reasons and ask for nothing by (a)). *The start of the process*: the system, for a job of the app
  (the trigger job, the periodic job, the charging run, a follow-up run); the alignment service, started
  by a run; the owner, by opening the app or by a tap on a notification; no receiver of the app's own
  (the manifest holds none and no boot receiver, checked 2026-12-21; WorkManager's own boot receiver only
  starts the process to reschedule its jobs). Each start asks at most once for (a) per exit and at
  most once in 24 hours for (b).
- **Why no loop follows.** The catch-up run runs in the process that asked for it and does not end it.
  (a): each user-requested exit is followed by one start that asks once; the exit's timestamp is stored as
  answered before the ask, so a second start that sees the same newest record (no other exit happened in
  between) does not ask for it again; (b) alone decides then. Nothing in a run asks for a process: the end
  of a run, the app's own writes (tags, covers, the `.lrc` file) and the worker's own re-enqueue of the
  trigger call `enqueueTrigger`, not the catch-up (a test holds this). A process that dies by another
  reason and starts again at once asks again only after 24 hours.
- **The time stored first, on purpose.** If the enqueue throws, the times stay stored and the start asks
  for nothing again (within 24 hours, and for the same exit): a process that crashes at each start cannot
  ask for a run at each start. The exception is logged and does not stop `onCreate`. A stored time **in
  the future** (the clock was set back) is treated as due and is replaced by now, so it cannot block (b)
  for ever (as in `GrantNotice`); a stored `answered_exit` in the future is treated as none and is
  replaced, so a later user-requested exit is answered.
- **What is read of the exit records.** *Reversal of the first version of this section (same day), which
  did not read them because the limit alone seemed enough; it is not, see "Why".* Only the newest record
  (`getHistoricalProcessExitReasons(null, 0, 1)`), and of it only the reason and the timestamp; nothing
  else of it is read, kept or logged. The reading is a function of its own so that a test replaces it;
  an exception in it is caught and logged in that one place, and counts as "cannot be read".
- **Log:** tag `TiggidyLibrary`, "catch-up run asked for at the start of the process"; no file names.

### Writing

- **Tags** (2026-12-18, SPEC-write-grants, ADR 0012, as built in the first slice): `GrantTaker.take`
  sends `MediaStore.createWriteRequest` for the songs of the batch that have no write grant, in
  batches of 250, and only while a window of the app is visible; the system lets the request's activity
  start only then. Each song is then opened `"rw"` through its URI, once; a song without a grant at that
  moment is `REFUSED` before any copy or row exists, and waits (`WAITING_FOR_GRANT`, sink result
  `WAITS`; neither skipped nor failed, and it ends no run). The song is edited in place. *Before
  2026-12-18:* one request per batch, its `PendingIntent` sent with background activity starts
  allowed (as in the spike), each song tried once a second for up to 10 seconds while the grant arrives. Before editing,
  the song's stamp is compared with the one from reading; if it differs or the song is gone, the
  song is skipped. *2026-12-18:* the start with background activity starts allowed held on GrapheneOS build
  2026111801 as measured in the spike; it does not hold on GrapheneOS build 2026121001: there the system blocks
  the request's activity while the app is not visible and every write is refused. Stock Android was not measured
  (ADR 0007, "Found on 2026-12-18"). Correction of fact (2026-12-18): the Pixel 9 took an update that morning and restarted at 08:34 phone time (boot reason `reboot,ota`, read on the phone at 10:13). The block was first seen at 08:10 on GrapheneOS 2026121001; the visible write at 08:40 and every measurement of `spikes/write-grants` ran on 2026121601. So the block holds on both builds, and the way out is measured on the newer one.
- **A copy before every write, a check after it** (owner, 2026-12-03; review before release 1:
  the edit changes the file in place, for Ogg and MP4 by emptying it and writing it back, so a
  full disk or a killed process in that moment left a fragment):
  - Before the edit the song is copied into the app's own storage (`filesDir/safety/`), and a
    row in `QueueDatabase` says which copy belongs to which URI, with the stamp at reading and the
    SHA-256 of the copy (the file before). As soon as the edit has finished, before the check, the
    row learns the SHA-256 of the file after it; when the check then fails and the copy is to go
    back, the row forgets it again (2026-12-05, review of release 2, finding 1; `QueueDatabase`
    version 10, rows of older versions have no checksums).
    `MediaSource.countInScope(): Int?` (release 8, library-44, SPEC-says-what-it-does 3) counts the in-scope rows of every volume with the same read and scope rule as the index (`rowsModifiedAbove(volume, null)`, `inScope`); null without the read permission, on a null cursor and on any exception but a cancellation, never zero for "do not know". The interface's default answer is null, so a fake that does not count says "unknown" (Claude's choice: the fakes of other tests stay as they are).
    `QueueDatabase` version 22 (release 8, review fix F3) adds the column `songs.requeues`, how often the owner's "Start over" or "Suggest it after all" put the song back in the queue: a run that ends a song compares it with the value it read when it took the song (SPEC-standings, "Review fix F3"); a row of an older version starts at 0.
    `QueueDatabase` version 21 (release 8, library-84) adds the column `undo.changes`, the change record of a step (JSON text, null for a step written before; SPEC-changes-shown 1, 10, 12); it is counted in `UndoStore.bytes` and goes with its step.
    `QueueDatabase` version 20 (release 8, library-33) adds the table `run_journal`, the last 100 runs of the job and the service (SPEC-status 9 to 11).
    Also release 8, each short, the rules in the delta specs: `Declined.takeBackIn` (library-63, `SPEC-standings.md` 9, 15) deletes the declined answers of one item for one song, only those given while the file said what the view showed, and `SongQueue.requeueIn` puts the song back in the queue inside the caller's transaction, so both happen or neither; `ChangeRecord` (library-85, `ChangeRecord.kt`; `SPEC-changes-shown.md` 1, 2, 10) is built by its builder when a step is written and stored in the step's transaction (the column of version 21), and the read side (library-86, `SPEC-changes-shown.md` 5, 8, 14) gives the newest step with its record, the older steps and the songs of a run in one query; the doors of the outside services and the songs that wait for LRCLIB are one holder for the whole process (`ServiceDoors.shared`, library-35, `SPEC-status.md` 7).
    `QueueDatabase` version 18 (release 8, lyrics-16) adds the column `later_failures` to `pipeline`, version 19 (lyrics-17) the column `later_day` (SPEC-lyrics-artist-fallback 9).
    `QueueDatabase` version 17 (release 7, library-29) adds `suggestions` and `declined` (SPEC-suggestions 1, 9); the
    names kept moved from `names_kept` into `declined`. The cover's row in `suggestions` also holds `cover_notes`, a nullable JSON text:
    the release of a wrong cover it replaces, the release of a stand-in, and the album's other songs, which the automatic write hands to the
    extras after a write (SPEC-suggestions, "the bookkeeping of a cover"); it is null in every other row.
    `QueueDatabase` version 16 (release 6, library-28) adds the tables `quality_check` (SPEC-quality-check 1, 5)
    and `covers_found` (SPEC-cover 13); version 15 added `genre_mood` and `names_kept`.
    Without room for the copy (the file's size plus 50 MB free; twice the file's size plus
    50 MB since undo, whose part of a step needs room too, SPEC-undo 2) the song is not
    written: it is skipped and tried again in a later run, and a notice says that storage is
    short. A copy
    that cannot be made although there is room (the song cannot be read to its end) is not a
    matter of storage: the song is `failed` for this stamp, nothing is written, no notice, and
    the songs after it go on (second review, 2026-12-03: every such error counted as "no room"
    and ended the alignment loop at the same song each time).
    A song that is being taken back or written in the process at that moment is not written
    either, and tried again in a later run as when the room is short, without the notice
    (SPEC-undo, 6; 2026-12-05, review of release 2, finding 4). This is looked at again under the
    lock that registers a write, for a write as for an undo (2026-12-08, review of release 4: two
    writes of one song could both begin, and the second copied a half-written file). A song stays
    held until the media index shows the write, and its stamp is compared only once it is held: the
    next one to write never goes by the file before (second review of release 4). The song stays
    held until what is remembered of its rows has followed it too (2026-12-15, review of release 7, races): the guard is given a
    `moved(uri, before, after)` callback, `MediaLibrary` calls it after the stamp is known and before it lets the song go, and the
    safety row of a checked write goes only after it (a death between the two is settled at the next start, which tells the new stamp to `settled`).
    When the write was good but the follow cannot be done now (a throw, a cancel, a media index that shows the old stamp too long), the
    copy goes at once and a small row (state `following`: song, old stamp, checksum of the file now) waits for the next settling, which
    never writes to the file (SPEC-suggestions, "Review of phase 2, races", 2). The claim is not a mutex: whoever finds the song held is refused (`NO_ROOM`, `BUSY`) and never waits; a callback that runs
    under it must not take it again. Lock order and the reasoning: SPEC-suggestions, "Review of phase 2, races".
  - After the edit the file is read again with `tags`: it must open, its audio facts (codec,
    duration, sample rate, channels) must equal those from before (a raw AAC's duration may
    grow by up to a tenth: `lofty` estimates it from the file's size, and a first tag's header
    counts as audio; a smaller tag does not shorten it, `core/tests/tags_no_frame_lost.rs`),
    and its lyrics, basic tags, cover, BPM and explicit mark must be the ones written. If so, the row and the copy go. If not, the copy is written back over the
    file, the row goes, and the song is `failed`. When the copy cannot be written back, row and
    copy stay, and the next settling of unfinished writes (below) takes them up, in this
    process as well as after a restart (second review, finding H, 2026-12-05: such a write
    counted as going on until the process ended, and every settling in between passed it
    over). Writing the copy back gives the file a new stamp, and that is the app's own doing: `WriteOutcome.after` carries the stamp the file has
    after a write or after the copy went back (also when it went back because there was no room for
    the undo step). Everything remembered of the song goes along to it in every path that writes: the
    job, the alignment service, the owner's change, the clean-up, and the settling of a write that did
    not end (below; not when someone else changed the file since); the index reads the file again
    (2026-12-08, reviews of release 4: after a failed write a cover the owner had chosen no longer
    counted as theirs). A run that is stopped during a write ends after the write and what is
    remembered of it. `pipeline`
    remembers `failed` under that stamp (second review, 2026-12-03: remembered under the stamp from before, the song read as
    new at the next run and was looked up, written, found wrong and overwritten with its copy
    again in every run). Who can change the stamp here: the app's write, the app's writing
    back, another app, the user; only the last two make the song new again.
  - A row found when the app or the job starts means a write did not end. The file is read
    first, and only a whole file is left as it is (only row and copy go); any other gets the
    copy written back over it. The file is first read through a descriptor for
    reading. Write access is asked for, and the file opened for writing, only for a file that
    gets the copy (judged again on that descriptor). A whole file needs none, so its row goes
    even while no grant is there. A settling that put nothing back does not wait for the index
    (SPEC-suggestions, "Release 7, the repair at start"). Whole is (owner, 2026-12-05, "checksum and decoding"; review of
    release 2, finding 1: `lofty` writes a FLAC whose new metadata does not fit its padding again
    from the start, and an undo empties the song and streams the file before into it; a process
    that died in between left the start of the file, which opens with the STREAMINFO of the whole
    song, so its audio facts equalled the copy's, the fragment was kept and the only whole copy
    deleted):
    - a file whose SHA-256 is the row's "before" or "after": the write never began or went
      through. Went through, but its undo step was not kept whole (no step of the song leads from
      the row's "before" to its "after", with its part; an older step does not count): the copy
      goes back, so the song is as before the write and a later run finds the same thing again
      (owner, 2026-12-16; before, the edit stayed without a step and could not be taken back).
      This holds for the app's and the owner's writes in both modes, and only for a file that is
      exactly the edit, with a copy whole by the row's "before" checksum, and not for an
      undo's row (a step leads from the row's "after" to its "before"), nor when no undo store
      is given (no step is kept then by design). Without write access row and copy stay, as for a
      damaged file;
    - otherwise a file that opens with `tags` and whose audio decodes to its end with as many
      frames as its header claims (the core's `audio_completeness`, SPEC-audio): someone
      changed the file since, while the app was not running;
    - when decoding cannot tell (Opus, which the core does not decode; an MP3 without a Xing
      header, a raw AAC or Ogg Vorbis, whose header claims no length), a file that opens with
      `tags` and whose audio facts (codec, duration, sample rate, channels, with the tolerance
      the check after a write has) equal the copy's. For these the duration `tags` reads comes
      from the end of the file or its size (Opus and Vorbis: the last page's granule position;
      MP3 without Xing and raw AAC: the size), so a file cut short reads shorter and gets the
      copy. When the copy itself cannot be read, a file that opens stays.
    A row of an older version, without checksums, is settled by the decoding and the
    comparison alone. A healthy file is never overwritten by an older copy (2026-12-03, after
    the first build wrote the copy back in every case). This happens before any other work.
    Who can change the file between the write and the settling: the app's write, its writing
    back and its undo (they leave the bytes of a checksum, or a fragment when the process died),
    another app and the user (their file decodes whole and stays).
    Over real files (2026-12-05, the owner's local music, 1,797 files, in memory): every file
    cut to 60 % was not whole by decoding, or could not be told and fell to the comparison (194
    MP3 without Xing, 3 Opus); after a lyrics write every file had the verdict it had before.
    27 files untouched since download (17 FLAC, 9 MP3, 1 M4A) do not decode to their end, and
    ffmpeg finds the same broken frames in each: for these a settling that the checksums cannot
    decide writes the copy back, which is the same damaged file, so nothing is lost but the
    lyrics of the write.
  - A row whose song the media index does not show belongs to a deleted song only while the
    app holds `READ_MEDIA_AUDIO`: then row and copy go. Without the permission the index
    answers nothing for every song, so nothing is settled and rows and copies stay until the
    app can see its songs again (second review, 2026-12-03: a permission taken away during a
    write killed the process, and the next start deleted the only good copy of the half-written
    file). Not covered: a removable volume that is not mounted at that moment.
  - The copy is kept only for the moments of the write. What lets the owner take a write back
    later is not this copy but the step `SPEC-undo.md` adds: the part of the file the write
    changed, kept before the copy goes.
- **`.lrc`:** created through the media index next to the song, same base name. In `Music/…` with
  MIME type `application/lrc`; in `Download/…` as a download (`MediaStore.Downloads`). An existing
  `.lrc` that the app did not create is never overwritten; one it created may be updated.
- **In the background:** the spike (`library-1`) showed that the write request passes from a
  background job without a dialog on the owner's phone (GrapheneOS, Android 17), so writing
  happens in the background. There is no notification-tap path.

### Setup

A setup screen (drawn by `app-shell`, state from `library`) shows each requirement and whether it
is met, with a button that opens the right system page. `library` provides the state, the intents
for the system pages and the check interval; the real screen is built in `app-shell` from drawings
the owner approves first. Until then a plain screen in the debug build shows the same state and
buttons (owner, 2026-11-29):

1. `READ_MEDIA_AUDIO` (runtime dialog)
2. `ACCESS_MEDIA_LOCATION` (runtime dialog)
3. `MANAGE_MEDIA` (Settings → Media management apps, `ACTION_REQUEST_MANAGE_MEDIA`)
4. `POST_NOTIFICATIONS` (runtime dialog; asked for, owner 2026-11-28: progress and the
   "permission missing" notice depend on it; **not required since release 8, library-37b**, owner
   2026-12-18, "3 nur hinweis", confirmed 2026-12-22: without it the app works, only the notices
   are not shown, and a notice in the app says so; `Requirement.blocksRuns` is false for it)
5. `INTERNET`, GrapheneOS's Network permission (Settings → the app → Network; owner, 2026-11-29):
   without it no job with a network constraint starts, although `dumpsys` shows the constraint as
   satisfied (`spikes/job-start/RESULTS.md`). On other systems it is always granted.
   On GrapheneOS `checkSelfPermission` reports `INTERNET` as granted even when the Network
   permission is off; the app reads it by creating an `AF_INET` socket, which fails with `EPERM`
   then (`spikes/network-permission/RESULTS.md`).
6. On GrapheneOS: a hint that Storage Scopes does not work with this app.

The same screen holds the check interval (see "Noticing new songs").

**Debug sink, a switch for tests** (owner, 2026-11-29): in the debug build only, a switch on the
debug setup screen replaces the placeholder sink with a test sink, so the whole path (background
write, `.lrc`, `Music/`) can be checked on the phone before `pipeline` exists. It acts only on
files whose name starts with `tiggidy-test`: it rewrites their first byte unchanged and writes a
one-line `.lrc`. On any other song it answers NOT_READY, so the run stops there and the owner's
library is never touched. Off by default; the release build has no switch.

**Notification texts** (progress, "permission missing") are written in English as a first version;
approved by the owner at the checkpoint (owner, 2026-11-29). The app re-checks the state
on every start and every job run; a missing permission pauses the job and shows a notification
instead of failing silently. Since release 8 (library-37b) only a permission that **blocks a run**
does so (`Requirement.blocksRuns`: Music access, Media location, Media management, Network;
`PermissionState.blocking`, and `complete` means that none of them is missing); a missing
notification permission pauses nothing, and the pause notice names only the blocking ones
(`RunOutcome.PermissionMissing` carries them).

## Tech Stack

Kotlin, Jetpack Compose (setup screen only), AndroidX WorkManager (approved by the owner on
2026-11-28, version in ADR 0003), MediaStore, `SharedPreferences` for the check interval (no new
dependency). Versions as in ADR 0003.

## Commands

```sh
scripts/check.sh fast        # after every change
scripts/check.sh task        # before every commit (also the hook)
scripts/run.sh               # build, install on the phone, start
```

## Project Structure

```
app/src/main/kotlin/ng/tshia/tiggidytaggidy/library/   Library, scope rules, generation store,
                                                         worker, interval setting, writer
app/src/test/kotlin/ng/tshia/tiggidytaggidy/library/   JVM tests (JUnit 4, Robolectric)
spikes/background-write/                                library-1: the spike app code and RESULTS.md
```

## Code Style

ktfmt (Kotlin style) as enforced by Spotless. Decisions live in plain functions that take values
and return values; Android calls stay in thin adapters around them.

```kotlin
/** Whether a media-index row belongs to the songs the app may touch (SPEC-library, scope rules). */
fun inScope(relativePath: String, mimeType: String, isPending: Boolean): Boolean =
    !isPending &&
        (relativePath.startsWith("Music/") || relativePath.startsWith("Download/")) &&
        mimeType.lowercase() in SUPPORTED_MIME_TYPES
```

## Testing Strategy

- **JVM tests (JUnit 4, Robolectric)** for the scope rules, the generation store, the job's
  decision by plug state, the check interval (allowed values, default, re-scheduling), the job
  pieces and follow-up runs, the skip rule for changed files, the `.lrc` placement (path and
  MIME type per folder), the permission state, and the worker's flow with a fake `Library`
  dependency. Robolectric's MediaStore and ContentResolver shadows cover the adapters where they
  can.
- **Coverage:** at least 85 % of lines (95 % when this was built; ADR 0011) for the Kotlin code
  (CONSTRAINTS.md). The device-only part (what MediaProvider and GrapheneOS actually allow) sits in
  thin adapters; if Robolectric cannot run them, they are listed in CONSTRAINTS.md with that reason,
  and covered by the spike and the manual check below.
- **On the owner's phone:** every phone step is collected and run together when the owner hands
  over the phone (owner, 2026-11-29); the module's checkpoints stay open until then. The spike `library-1` and, at the end, a manual check script in the
  plan (download a song into `Download/` and one into `Music/…`, plug the phone into a mains
  charger on Wi-Fi, see tags and `.lrc` written within the check interval). Test songs come from
  real downloads: a file pushed with `adb push` stays `IS_PENDING` (spike).

## Boundaries

- **Always:** touch only in-scope songs; open files through the media index; re-check permissions
  before each run; keep unfinished songs queued; write tests first.
- **Ask first:** adding WorkManager or any other dependency; any new permission; changing the scope
  folders or MIME types; changing when the job runs or the interval choices.
- **Never:** `MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (ADR 0007);
  file paths instead of URIs; overwriting a `.lrc` the app did not create; deleting or moving a song.

## Success Criteria

1. On the owner's phone (GrapheneOS), after the setup, an MP3 downloaded into `Download/` and a FLAC
   copied into `Music/<folder>/` are both queued, also while the phone is unplugged, and work on
   them starts within the check interval (default 15 minutes) after the phone is plugged in on
   Wi-Fi, at any time of day (owner, 2026-11-28). Unplugging stops the work after the current
   song.
2. For both, a test edit (a tag set by the spike, later by `pipeline`) is written into the file and
   a `.lrc` appears next to it, with no dialog beyond the one-time setup.
3. A song that another app is still writing (`IS_PENDING`) is not touched until it is finished.
4. Songs outside `Music/` and `Download/`, and files of other types, are never opened.
5. A song changed between reading and writing is skipped and picked up again later.
6. After the setup, the songs already in `Music/` and `Download/` are queued once as the backlog,
   new songs go first, and the backlog's progress survives a restart of the phone.
7. With a permission revoked, the job pauses and a notification says which one is missing.
8. Changing the check interval (on the debug screen until `app-shell`) re-schedules the periodic
   run, and the new value holds after a restart of the phone.
9. `scripts/check.sh task` is green, with Kotlin line coverage at least 85 % (95 % when this was
   built; ADR 0011).

## Out of Scope (Deferred)

- Other folders than `Music/` and `Download/` (e.g. `Podcasts/`, `Audiobooks/`): later, if asked.
- A backup of the whole original file: not planned. Undo of written tags is built since
  release 2 (`SPEC-undo.md`).
- A time window (e.g. only at night) as a setting: later, if the owner wants it.
- SD cards and USB storage beyond what "any external volume" covers without extra code: untested.

## Open Questions

1. ~~Existing songs~~: decided, the existing library once, then only new songs.
2. ~~Delay~~: decided, as soon as the phone charges on Wi-Fi, at any time of day.
3. ~~Notification permission~~: decided, required; since release 8 (library-37b) a notice only, it no longer pauses the job (owner, 2026-12-18, "3 nur hinweis").
4. ~~Spike result~~: known (`spikes/background-write/RESULTS.md`): the write passes from the
   background; the job may not start a `mediaProcessing` service; the "charging" constraint is not
   reliable on the owner's phone.
5. ~~When the job runs~~: decided (owner, 2026-11-29), on the trigger and periodically, plug state
   read by the job, the interval a setting (default 15 minutes).
