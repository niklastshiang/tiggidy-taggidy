# Delta spec: write grants while the app is visible

Status: direction confirmed by the owner on 2026-12-18 with "prima, machen wir so", to the proposal: grants are taken silently whenever the app is visible; the app says so and
notifies when songs wait; no alignment without a grant; a refused song does not end the run; a new download waits until the app was opened once. Which release carries it
and the questions at the end that are not marked answered are still open. Intent: the owner, 2026-12-18, after installing on the Pixel 9: "mir kommt es so vor, als kommt die App
nicht weiter" and "warum es die ganzen Lieder von mir nicht eingereiht hat". Decision: ADR 0012 (accepted, owner, 2026-12-18).
What was found and measured: ADR 0007 "Found on 2026-12-18" and `spikes/write-grants/RESULTS.md` (Pixel 9 Pro XL, 2026-12-18).

Correction of fact (2026-12-18): the Pixel 9 took an update that morning and restarted at 08:34 phone time (boot reason `reboot,ota`, read on the phone at 10:13). The block was first seen at 08:10 on GrapheneOS 2026121001; the visible write at 08:40 and every measurement of `spikes/write-grants` ran on 2026121601. So the block holds on both builds, and the way out is measured on the newer one.

Changes the shipped modules `library` (the grant check and the taker, the queue state, one write path), `pipeline` (the sink and the alignment loop ask first) and
`app-shell` (when the grants are taken, one notification, two lines on the status card of the draft `SPEC-status.md`). What does not change: what is looked up,
aligned, checked and written; the charger, network and battery rules; the scope; the three permissions of ADR 0007 (still `MANAGE_MEDIA`, never `MANAGE_EXTERNAL_STORAGE`).
It replaces SPEC-library "Writing", first bullet, from "its PendingIntent sent with background activity starts allowed" on, once the owner has confirmed (a later step edits it).

## The fact this rests on

A write request (`MediaStore.createWriteRequest`) is let through by the system only while the app has a visible window (spike: 9 of 9 blocked from a job, 9 of 9 from a
foreground service, 9 of 9 within 3 s after leaving, after a swipe, and from expedited work, with all three sending modes; allowed in every case with a window).
The grant it makes stays with the app: 19 minutes later, with the screen off and the keyguard showing, after the task was swiped away, after the process was killed and
restarted by a job, and after a write, files were still writable. So the app asks once, while the owner has it open, for every song that has no grant, and background
work only writes to songs that have one.

## What changes

1. **The taker.** One class in `library/` (`GrantTaker`) is the only code that sends a write request (`createWriteRequest`, `requestWriteAccess`). It runs a pass:
   - **When:** whenever the app has a visible window: the activity's start and every return to the front (`AppOpen` goes from closed to open); when the setup ends and
     when a permission screen is left with all requirements met (the first pass of a fresh install); when the app's own first scan (`MediaLibrary.refresh`, while the app
     is open) finds songs; and by the button of the status card (7). Not from a job, the service, a receiver or expedited work.
   - **For which songs:** every song of the index in scope (the scope of SPEC-library) whose write grant is missing (2), in batches of **250 URIs** one after the other. The
     system allows 2000 per request for an app that targets Android 16 or higher (`IllegalArgumentException` above; MediaStore reference, read 2026-12-18); the spike
     measured 5, 50 and 300 files in one request (136 ms, 257 to 751 ms, 1466 ms, all `RESULT_OK`, no dialog: the media provider's `PermissionActivity` shows for
     under a second and closes by itself). A batch is never sent when the first check says that every song has its grant.
   - **How it is sent:** from the app's process by the same `PendingIntent.send` with `ALLOW_ALWAYS` as today (`MediaStoreFiles.requestWriteAccess`), on a coroutine of the
     activity's lifecycle that is cancelled at `onStop`. Chosen by the code: `library/` has no activity (the song view, undo, the settling and "Accept all" all call
     `MediaFiles.requestWriteAccess(uris)`), and the spike showed that a request sent by a job of the same process while the activity is visible is allowed the same
     (`BAL_ALLOW_VISIBLE_WINDOW [realCaller]`, granted in 125 ms) and by the activity itself. The mode does not matter (spike). The price: no result code; a cancelled or
     refused request shows only as "no grant after the wait" (6).
   - **The wait:** after a batch returns, the taker asks again (2) every 100 ms until all of its URIs have a grant, at most 5 s. The grants arrive a little after the request
     (spike: 19 of 50 at 40 ms, 50 of 50 at 400 ms). The first open for writing is never earlier than that.
   - **After a batch:** the songs that now have a grant and were waiting (3) go back into the queue, and the job's trigger is enqueued once (the usual constraints: charger,
     network; `ExistingWorkPolicy.KEEP`). Nothing else starts by the taker, and no extra tap is needed (5).
2. **How the app knows which songs have a grant: it asks the system, per song, and keeps no table.** `Context.checkUriPermission(uri, Process.myPid(), Process.myUid(),
   Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == PERMISSION_GRANTED` (the spike's `hasGrant`; `checkUriPermissions(List, pid, uid, flags)`, API 34, is the same for a list).
   Measured: it said 0 of 1 before the request and 40 of 40 after, and every answer matched the write that followed; 300 checks took under 0.3 s. Behind the interface
   `MediaFiles.hasWriteGrant(uris): Set<Uri>`. No row of the app's own says that a grant exists, so there is nothing to go stale (CLAUDE.md "Memories": no state per file is
   added; the queue state of 3 is per song and is dropped when the song's stamp changes, by the queue's own rule). A check is a question, never a promise: the write still
   handles an open that fails (4).
3. **Background work asks first, never requests.** The job (`LibraryRun`/sink), the alignment service and the settling at start check (2) before they do anything with a song:
   - a song without a grant is **set aside as "waits for the app"** (queue state `WAITING_FOR_GRANT`, distinct from `SKIPPED`, from set-aside after I/O errors and from
     failed): it is **not looked up** at any service, not heard, not aligned, **not counted as failed or skipped, not an I/O error and not `NOT_READY`**, and does not end
     the run (`NOT_READY_IN_A_ROW` and `IO_ERRORS_IN_A_ROW` do not count it); the run goes on with the next song. A new sink result `WAITS` carries it.
   - the alignment loop checks before it aligns (today it aligns, minutes of work, before it knows it may write: `AlignmentLoop.kt`), and again before the write.
   - `WorkLeft` (SPEC-status 7) counts waiting songs apart: they are not "work left" for `AfterRun` (no service is started for them), not for the charger line, and are
     counted by the card and the notification.
   - the write path asks the system only to open: `openWithRetries` (10 tries, a second apart) becomes **one** try. No grant at that moment is `WriteResult.REFUSED`, as
     today, but its meaning is "no grant": before the safety copy and its row exist (the copy is made after the open), so there is nothing to put back; the song goes back
     to "waits for the app" (not `NOT_READY`, no end of the run); no retry loop. The settling at start (`WriteGuard`, `requestWriteAccess` plus 10 tries per row) asks
     (2), and a row without a grant stays with its copy until the next visible start (as "Without write access row and copy stay").
4. **Owner-started work goes through the taker.** Everything that runs because the owner tapped, or at the app's start, while the window is visible, calls
   `GrantTaker.take(uris)` instead of `requestWriteAccess`: it returns at once when all have grants (2), sends and waits as in 1 when the app is visible, and sends nothing
   when it is not. Per path:
   | Path | Needs anything new |
   |---|---|
   | The song view: accept, the owner's own change | `take` for that song at the tap; it normally has its grant already |
   | Undo (`UndoTaker`) | `take` for the song at the tap |
   | Clean-up (SPEC-lyrics-cleanup) | `take` for the songs it will touch at the tap that starts it |
   | "Accept all" (expedited, goes on after the app is left) | the grants of **all** songs of the run are taken at the tap, in the visible moment, before the work is enqueued; a song that has none after the wait is left out and reported ("n songs could not be written to yet"); the run in the background only checks (2) |
   | "Look for suggestions", the manual mode's sweep | writes nothing, needs nothing; in the automatic mode the sweep runs in the job and follows 3 |
   | The repair at start (`WriteGuard`) | runs while the app opens: asks as in 4 first row; without a grant the row stays |
5. **When grants arrive, the work that waited starts by itself:** the taker's trigger (1, last bullet) under the job's usual rules; the owner taps nothing but the app's icon.
6. **Failures and edges.**
   | Case | What the app does | What it says |
   |---|---|---|
   | The request is refused or cancelled with a window visible (no grant after 5 s) | the batch's songs stay waiting; no second try in this pass; the next visible moment asks again; the pass goes on with the next batch | status card state W2 (7) with its button |
   | `MANAGE_MEDIA` was taken away | the taker sends nothing (a real dialog would appear: never shown from this path); `Permissions` already lists it as missing, so the run does not start | the existing notice for the missing permission, not a new one |
   | A grant is gone when the write comes (another program changed the file, a restart of the phone, time: **none of these measured**) | the open fails: `REFUSED`, no copy was made; the song waits (3); no retry loop | the card and the notification as for any waiting song |
   | The app is opened while a job runs | the pass runs in parallel (it only requests and checks); songs it frees go into the queue; the trigger waits behind the run's lock | none |
   | More songs than one batch | batches of 250 in turn; the pass stops at `onStop`; what is left waits for the next visible moment | W1 shows the count |
   | A song deleted meanwhile | the check and the request may fail for its URI; the batch is sent without the URIs the index no longer holds; a request that throws for a gone file ends that batch only, logged; the song is dropped by the index's usual rule | none |
   | The first run right after the setup | the setup is visible, so the pass at its end takes every grant before the first run | W1 while it takes |
   | The app leaves the front mid-pass (Home) | the coroutine is cancelled; a request already sent may still be granted; nothing is half-kept, because the check is the only truth | none |
   | The system gives a grant to fewer songs than asked | the others wait; no error is invented | W2 if any is left after the wait |
7. **What the owner is told.**
   - **Status card** (the draft `SPEC-status.md`; the card is read only while the app is open, so a song cannot "wait for the app to be opened" on it: it shows what the pass is doing, and what it could not do):
     | # | State and when it holds | Title / sentence (English) | Button | Place in the order of SPEC-status 2 |
     |---|---|---|---|---|
     | W1 | **Taking write access:** a pass is going | "Getting write access" / "Asking Android for write access to %1$d songs." | none | after 1, before 2 |
     | W2 | **Write access missing:** a pass ended and %1$d songs in scope still have no grant | "%1$d songs cannot be written to yet" / "Android did not give the app write access to them. Open the app again to try once more." | "Try again" (starts a pass) | after 8, before 10 |
     "Everything is done" (state 10) also needs: no song waits for a grant. Both read the same count as the notification (one function).
   - **One notification** when a run of the job or the service **ends** with songs waiting for the grant that were not announced: title "3 new songs are ready" ("1 new song is ready"; German "3 neue Songs sind bereit", "1 neuer Song ist bereit"), text "Open Tiggidy Taggidy once so it may write to them." (German "Öffne Tiggidy Taggidy einmal, damit sie in die Songs schreiben darf."); no song name; own low-importance channel `grants` ("Waiting for you"), next free id (8 as of today); a tap opens the app at the list (the pass and the trigger follow by 1). The rules are those of app-shell-77 (SPEC-suggestions, "app-shell-77"): at most **one announcement in 24 hours** (own memory in the preferences file `grant_notice`, no table), **never while the app is open** (`AppOpen`), only the end of a run announces (never per song), a key per song is a short digest of its URI (not its stamp), the memory is written before the post and given back when the post is refused, `canShow` is asked first, and the notification is taken away when no song waits any more or the app opens. Whether it shares the 24 hours with the suggestions' notification is an open question (own, proposed).
8. **After a restart of the phone, or any time a grant does not survive** (not measured, see below) the design degrades by itself: the songs without a grant wait, the notification says so once, the card says so, and the next time the owner opens the app the pass takes the grants again. Songs written before the restart keep what was written.

## Who can change what (CLAUDE.md "Triggers" and "Memories")

State: *the grant* (the system's, per app and file), *the queue state `WAITING_FOR_GRANT`* (per song, the app's), *the announced keys* (preferences).
| Who | Does | Effect |
|---|---|---|
| The owner opens the app / taps the notification / taps "Try again" | starts a pass | grants appear; waiting songs return to the queue; one trigger enqueued |
| The owner takes `MANAGE_MEDIA` away, clears the data, uninstalls | the system drops or ends the app's rights | no pass sends; background sees no grants; every song waits |
| The system (restart, time, the media scanner) | may end a grant (not measured) | checked fresh each time (2), so no stale truth |
| Another app changes a file | the stamp changes: the song is new (the queue's rule) and its waiting state ends with the old stamp | looked up again when it has a grant |
| The job / the service | sets a song aside as waiting; never requests | queue state only; the media index is not touched |
| **The app itself:** the taker's request, a grant, the app's own write | a grant changes no file and no stamp (**phone step 5 reads the stamp before and after**); a write moves the stamp through the existing rule (`memory.follow`, `WrittenStamps`) | **must not make a song new again nor waiting again; must not enqueue more than the one trigger; test below** |

The write's endings (the table in SPEC-library, "Writing" and the repair at start) gain one row: *no grant at the open*: written nothing, no copy, no row, no undo step, stamp unchanged; song waits.
Holders of a stamp at once (view, restore, swipe, job) are unchanged: the taker holds none and reads none. A change touches only rows of the caller's stamp in one transaction, as before.

## Measured and not measured

| Fact | Result |
|---|---|
| Request from job, foreground service, expedited work, within 3 s after leaving, after a swipe; modes ALLOW_ALWAYS, ALLOWED, none | blocked, `BAL_BLOCK result code=102`, write refused: 9 of 9 for job, service, grace; A, B, C after a swipe; expedited 1 of 1 |
| Request with a visible window, from the activity, and from a job of the same process | allowed, silent, `RESULT_OK`: 164 ms (1 file), 136 ms (5), 257 to 751 ms (50), 1466 ms (300) |
| Writes after the grant: at once after Home; after the task was swiped away and the process died; after `am kill` and a restart by a job; a second and third write; screen off with the keyguard showing | worked, every case |
| Writes 1, 5, 15 minutes after (ran at 66 s, 6 min 57 s, 19 min 9 s), screen off | worked; the grant had not ended |
| **Not measured** | hours, overnight, **a restart of the phone**; another app changing the file; a media rescan; stock Android (GrapheneOS 2026121601 only); the 2000 limit; real songs (8 KB WAVs); whether a grant changes a file's stamp; whether the grant belongs to the file or to its row when the file is replaced; the flash of the media provider's window over a list of many batches |

**Phone steps before the release, in this order:** (1) overnight: grant, leave the phone idle on the charger, write the next morning; (2) restart: grant, restart, write without the app (expect: grants gone or not; the design copes with both); (3) another app changes a granted file, then a write; (4) a media rescan of a granted file, then a write; (5) the stamp of three songs before and after a pass (no change), and no extra job enqueued by a pass; (6) 1000 songs of real music from several sources in 4 batches of 250: time, the flash, the list stays usable; (7) a download while the app is closed: the notification, the tap, the run; (8) the lifecycle log of the app while a batch is requested: `onPause` only, or `onStop` too, and the number of passes in a minute.

## Testing Strategy

- **State (no Compose):** a table, with a fake of `MediaFiles.hasWriteGrant` and a fake request that grants after a delay, over: all granted (no request); none; some; 250 and 251 songs (two batches); the fake grants only some in 5 s (those wait, the pass goes on); a refused batch; the app not visible (nothing sent); stopped between batches; a song gone; a grant gone between check and open (`REFUSED`, no copy, no row, waits).
- **Background never requests:** like `LibraryCallersTest`, a test reads the sources: `createWriteRequest` and `requestWriteAccess` appear only in `GrantTaker` and `MediaStoreFiles`; the job, the service, `AcceptAllWorker`, `WriteGuard` and `MediaLibrary.write` do not name them. A second test runs `take` with the visibility fake closed and counts the requests (none).
- **A refused song does not end the run:** a run over 5 songs, the 2nd and 4th without a grant: the other three are written, the run ends as a run that finished its queue does, not with `SINK_NOT_READY`, `NOT_READY_IN_A_ROW` and `IO_ERRORS_IN_A_ROW` untouched, no lookup for the two (the fakes of the services count none), they are `WAITING_FOR_GRANT`, not skipped or failed.
- **Alignment:** a song without a grant is not aligned (the aligner fake counts none); one whose grant goes after the alignment is not written, waits, and ends no run.
- **`AfterRun`:** waiting songs start no service.
- **The notification:** one for songs not announced; none while `AppOpen` is open; none within 24 hours; none without `canShow`; one for a new song after the day; the count is the card's; text singular and plural in both languages; taken away when none waits; the memory is written first and given back on a refused post.
- **Triggers:** the app's own write, a pass, a grant and the job's setting aside leave every song's stamp, its memories and its "new" state as they were, and enqueue no job except the one trigger after a pass that freed songs.
- **Memories:** the queue state across the endings of a write (written, put back, stopped, killed) and for every holder of the stamp (view, restore, swipe, job): a song whose stamp changed while it waited is new, not waiting.
- **Background work in tests** (CLAUDE.md): a test that starts a pass, a run, the service or a view model's first build waits for its end (the taker's coroutine is joined; the waits use the test's clock, no sleeping).
- **Compose and native graphics:** the two card states and the notification texts in German and English, at font scale 2.0.

## Boundaries

- **Always:** a request only with a visible window; background code asks the system for the grant and never trusts an old answer; a song without a grant is "waiting", never "failed".
- **Ask first:** a wider permission (`SYSTEM_ALERT_WINDOW`, `MANAGE_EXTERNAL_STORAGE`); another notification; sending requests at any time the window is not the owner's.
- **Never:** a per-song dialog from this path; a ten-second retry loop; a table that says a grant exists; a request from a job, a service, a receiver or expedited work.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green.
2. Pixel 9, fresh setup: after the setup every song has its grant (the card says "Getting write access" and goes), and the first run writes without a tap.
3. A song downloaded with the app closed: the job leaves it, the notification comes once; the owner opens the app; within a minute, on the charger, the song is looked up and written.
4. With the app open and the charger on, songs wait for nothing: no state W2 on the card.
5. The log of the run shows no `Background activity launch blocked` from the app's own uid in a run with the app closed.

## Open questions for the owner

1. ~~Is "without being asked, as long as you opened the app once since the download" acceptable against the intent?~~ **Answered:** the owner agreed on 2026-12-18 ("prima, machen wir so") to the proposal that said a new download waits until the app was opened once. The intent document is edited with SPEC-library when this ships.
2. The notification: wording, and one in 24 hours of its own (proposed) or shared with the suggestions' one?
3. ~~Does release 7 become the release of this fix, with the suggestions' unfinished rest in release 8?~~ **Answered:** the owner, 2026-12-18: "Release 7 fix". Release 7 ships the write grants and what of the suggestions is finished; the unfinished rest of the suggestions moves to release 8.
4. May a wider permission (`SYSTEM_ALERT_WINDOW`: untested; `MANAGE_EXTERNAL_STORAGE`) be considered instead, so that nothing has to be opened (ADR 0012, options)?
5. May the `WAITING_FOR_GRANT` songs stay un-looked-up until the app is opened, even when everything else could be done in the background (proposed: yes)?

## As built in the first slice (library-37, pipeline-31, app-shell-90); owner not asked

Where the code differs from the text above, the code is what runs; each point is also a question to the owner.

1. **No version step.** WAITING_FOR_GRANT is a new value of the existing text column songs.state; no column, no DDL. The database stays at version 17. A migration test opens a version-17 database with a row in every old state and takes the new one.
2. **The run is started with enqueueWhenCharging, not the trigger.** enqueueTrigger is content-URI triggered and does not start by itself; a pass that returned songs asks for one charging run (once per pass, only if a song came back).
3. **The sink's check is the gate's.** SelfLibrary.canWrite(song) asks the system for the grant in the AUTOMATIC mode; the MANUAL mode needs none, since it writes nothing. Pipeline.process returns WAITS before it looks anything up; a grant that goes between the check and the write ends the same way (WriteResult.REFUSED is now "no grant at the open" and maps to WAITS).
4. **MediaLibrary.write goes through GrantTaker.take** (which sends only while a window is visible) instead of requestWriteAccess; the 10-try pause is gone. "Accept all" therefore sends nothing when the app is not visible and relies on the grants taken earlier. (UndoTaker and the repair at start moved in the second slice, below.)
5. **Hooks.** The pass starts in MainActivity.onStart (start and return; the return from the settings screen is an onStart too, so there is no separate hook) and after a first scan that ended DONE (the setup's end and the list's first scan). onStop cancels it. A pass that starts while another goes on queues behind it (a mutex), it is not dropped.
6. **Waiting songs are no work.** PipelineMemory.rows() leaves them out, so waiting(), checks() and toAlign() skip them and the alignment service does not pick them; LibraryWorkerFactory.workLeft and ManualSync.genreWaiting subtract them.
7. **A pass takes grants for every song of the queue** (DONE ones too), so a song whose file changed meets its grant already. Songs the old build looked up and left waiting for the alignment are DONE and have no grant yet: without this the alignment service would still align them (pipeline-32 is not built).
8. **A pass asks nothing without `MANAGE_MEDIA`** (`GrantPass.mayAsk`, `MediaStore.canManageMedia`), as 6 says; a request would show the system's own dialog. Found in the review of the first slice.
9. **The wait is 50 looks, 100 ms apart, plus the time the looks take** (each look is one call to the system per song of the batch), not exactly 5 s. A list with nothing missing is looked at once. The pass runs on a worker thread, never on the main thread.
10. **A song deleted meanwhile:** the batch is the queue's URIs as they are; the "sent without the URIs the index no longer holds" of 6 is **not built**. A request that throws ends its batch only, so the other songs of that batch wait until the next visible moment. Whether the system refuses a whole request for one gone URI is not measured.
11. **Not measured: whether the media provider's window stops the activity.** Its theme is a dialog theme (`PickerDialogTheme`, AOSP `AndroidManifest.xml`, read 2026-12-18), which pauses the activity below it and does not stop it; a test shows that a pause neither cancels a pass nor starts another. If the window did stop the activity, a batch the system never grants would start a pass at every return: phone step 8.
12. **A downgrade:** a build older than this one that reads the new value fails in `SongQueue.state` (`QueueState.valueOf`, called by `MediaIndex`); Android refuses an install over a higher version code unless adb is told to allow it, so this needs an explicit downgrade of the owner's phone and a new row. The migration test shows that the new code opens a version-17 database and takes the value; it does not show what an older build does.

### The states and the paths (CLAUDE.md "Memories")

| Path | What happens to a song's queue state and stamp |
|---|---|
| Written (sink DONE) | DONE; stamp follows the write as before (WrittenStamps, memory.follow) |
| No grant at the check or at the open | QUEUED to WAITING_FOR_GRANT, compare-and-set from QUEUED; no copy, no row, no undo step, stamp unchanged; the streaks of not-ready and I/O errors are neither counted nor reset |
| Put back (undo, the owner's change) | the undo does not touch the queue state; a changed stamp from outside makes the song QUEUED again |
| Stopped (the run's stop, the app's stop) | a song set aside stays WAITING; the pass is cancelled and leaves rows as they are |
| Killed (process death between the check and the write) | the row is QUEUED or WAITING; either is found again by the next run or pass |
| A pass | returnWaiting(uris): only rows that are WAITING and have a grant, in one transaction, origin kept |
| The index's report of the app's own write | a waiting song whose stamp is the one the app's write kept stays waiting; a changed file makes it QUEUED |
| Another app changes the file | the new stamp: QUEUED (as for DONE) |
| The song left the index | row and memory removed (as before) |

Holders of the stamp at once: the view, the restore, the swipe and the job hold it as before; the taker and the pass hold none and change only rows that are WAITING, by uri, in one transaction. The test WaitingForGrantTest runs this table.

### Questions for the owner from the first slice

A. May the database stay at version 17 (no step)? B. Is one charging run per pass right, or should a pass that returned songs ask for a faster start? C. Is "no grant, no look-up" right in the MANUAL mode too (it is not asked there today)? D. May "Accept all" depend on grants taken earlier until library-38? E. Is a pass for songs that are already DONE (point 7) worth its one request, or should it ask only for waiting and queued ones? (The review of the first slice found that it must: songs the old build left waiting for the alignment are DONE, and without a grant the service would align them for nothing. Cost: a look per song at each start, about 1 ms each, off the main thread; 2000 songs: about 2 s, no request when all have grants.)

From the review of the first slice: F. May one gone song in the queue keep the other 249 of its batch without a grant until the next opening (point 10), or should the pass drop URIs the index no longer holds before it sends? G. Do pipeline-32 (no alignment without a grant: one wasted alignment of about 12 minutes per service start while a song has no grant) and library-38 (undo and the repair at start through the taker) belong to the release of the first slice? H. The repair at start still sends its own request from the job or the service and waits up to 4 seconds per damaged file (5 tries, a second apart), which the system blocks in the background; the copy stays for the next start. Acceptable until pipeline-32? (Answered by the code: no longer; second slice, point 5.)

## As built in the second slice (pipeline-32, and the rest of library-38 that can run in the background); owner not asked

Where the code differs from the text above, the code is what runs; each point is also a question to the owner (I to N below).

1. **The loop asks before it aligns, hears or checks, and again before it writes** (`AlignmentLoop`, `SelfLibrary.canWrite`, the same question as the job's: the system's answer for each song, per round of the loop, never a request). A song without a grant is left out of the lists of what to align, to check, to write and to hear: it is not tried (it is not in `tried`), not counted as an attempt, not parked, not counted by the progress notice (`n of m` counts the songs that will really be aligned), and it ends nothing. The loop goes on with the songs that have a grant; a grant taken meanwhile (the owner opens the app, the pass runs) is seen at the next song. The manual mode needs none (it writes nothing: the plan is kept as a suggestion), as in the first slice.
2. **What "waits" means for a song that was looked up already.** Its text is in `pipeline`'s memory (`waiting`) and the queue says DONE; `markWaiting` still sets only a QUEUED song aside (tested), so such a song does **not** get the queue state WAITING_FOR_GRANT. It keeps its text, its row and its place (`since`); it is simply not work while it has no grant. The count of "songs that wait for the app" that the card and the notification will show (app-shell-91, 92) has to add these songs; the function for it is not built (question K).
3. **The service does not start when no song with a grant waits:** `PipelineMemory.toAlign(includeBacklog, canWrite)` counts waiting, to-check and kept songs that may be written to (`canWriteNow(context)`, which is the gate's rule: the system's answer in the automatic mode, none in the manual mode); the battery check of the step after the run, the job's "work left" for the charger and the count of songs to hear (`genreWaiting`) use it. The service, once started, ends at once when the grants went in between (EMPTY).
4. **A grant gone between the alignment and the write keeps the aligned result.** Where it is kept: **`pipeline`'s memory, the row of the song in the `pipeline` table** (no new table, no column, the database stays at version 17): the outcome of the song's row of a waiting text or of a check becomes `aligned`, the lines as LRC in the `text` column, under the file's stamp, with the place (`since`) it had (`PipelineMemory.keepAligned`, one statement, only for that stamp and only from `waiting` or `check`). The loop writes such a song first, with no model and no alignment, as soon as it has a grant (`PipelineMemory.aligned`). It is kept (a) when the check before the write finds no grant, (b) when the write comes back `REFUSED` (no grant at the open: nothing copied, nothing written, the stamp unchanged), both for an alignment and for the replacement of a check. A `NO_ROOM` or any other end keeps what it kept before (the text stays `waiting`, the loop ends with NOT_READY as before). The song reads as `Memory.Waiting` (its text is the lines' text) to the job and the list. `WriteResult.REFUSED` no longer ends the loop (it did not end the job's run in the first slice either); it did for a genre that was heard, which is now remembered as found and written by the job later.
5. **The repair at start asks, never requests** (`WriteGuard.restoreOne`): it asks `hasWriteGrant` for a file a copy has to go back over (a whole file is still not asked about); with a grant it opens for writing **once** (the ten-second loop is gone) and repairs as before; without one it sends nothing, waits nowhere, and keeps the row and the copy for the next visible moment. It runs at the start of the process, of the job, of the service, of "Accept all" and before an undo, so it sends nothing in any of them. The owner's decision of 2026-12-16 stands (SPEC-suggestions, "Release 7, the repair at start"): an edit whose undo step was not kept whole is put back, in both modes; this slice only moves *when*: at the first start with a grant.
6. **The visible pass runs the repair** (`GrantPass`): the files with a row of a write that did not end (`SafetyRows.writing()`) are added to the URIs the pass takes grants for (also a file that is not in the scope), and when there are such rows the repair (`restoreInterruptedWrites`) runs once the grants are in, as a unit (`NonCancellable`, so that a copy is not stopped by the app leaving the front), **before** the pass returns waiting songs to the queue and asks for its charging run (review, 2026-12-18: a run asked for first could read or write a file that is half written); a repair that throws is logged and does not keep the songs back. It starts no run and moves no song: only the pass's own return of waiting songs asks for one charging run. Without `MANAGE_MEDIA` the pass does nothing, repair included (as before).
7. **The owner's undo goes through `GrantTaker.take`** (`UndoTaker`, one try to open): no direct caller of `requestWriteAccess` is left (`WriteRequestersTest`). The tap is visible, so the taker sends. When it cannot (no window, no grant) the undo ends `FAILED`, its step stays, nothing waits. (The other owner's paths went through the taker in the first slice: `MediaLibrary.write`. "Accept all" has no further change here; question D of the first slice stays.)
8. **No loop between the pass and the writes** (CLAUDE.md, "Triggers"): the pass starts only from the visible hooks (the activity, the first scan); the loop, the service, the job and the repair never name it (`WriteRequestersTest`, source read); a pass writes no file and the repair changes the stamp only as the app's own doing (`settled`: kept, rows follow), so the index's report of it neither queues a song nor starts a pass.

### The states and the endings of the aligned result and of the repair (CLAUDE.md "Memories")

| Path | What happens |
|---|---|
| Aligned, written | the row goes (`Memory.New`); stamp follows the write as before |
| Aligned, no grant at the check before the write, or REFUSED at the open | outcome `aligned` under the same stamp and place; no copy, no row of the write guard, no undo step, stamp unchanged; the loop goes on |
| Aligned, put back (the check failed; `FAILED`) | as before: the song is failed under the stamp it has |
| Aligned, stopped (Cancel, the time limit) | the write in hand ends as it began (`NonCancellable`); a result not yet written stays as the text (`waiting`): aligned again, as before |
| Aligned, killed (process death between the alignment and its keeping, or during the write) | **the result is lost** if it was not kept yet: the text row is `waiting` and the song is aligned again (12 minutes). Kept only when the grant is missing; keeping before every write was not built (question J) |
| A kept result and the app's own write of another field | the row follows the new stamp (`follow`), like a waiting text |
| A kept result and a change from outside | another stamp: the row is inert, the song reads as new, the job decides again; `keepAligned` of the old stamp changes nothing |
| A kept result and the owner's clean-up / a taken-back write / Retry / the job finding the song done | as for a waiting text: `cleanUp` goes through the lines; `rememberTakenBack`, `forget` and `settle` replace or drop the row |
| Every holder of the stamp (the view, the restore, the swipe, the job) | none of them reads or writes the aligned row except through `follow`/`settle` by stamp, in one statement each; nothing is deleted on a stamp that may be behind except `settle`, which is the job's word that the song is done (as before) |
| Repair: no grant | row and copy stay; no request, no wait; the next visible pass takes the grant and runs the repair |
| Repair: with a grant | as in SPEC-suggestions, "the repair at start", one open try |
| Repair: killed in the middle (copy-back) | as before: the row is still there, the next start judges again |
| Undo: no window and no grant | `FAILED`, step kept |

`WaitingForGrantTest` runs the queue's table with the real write, the real put-back, the real undo and a real killed write (the two rows the review of the first slice found empty).

### Questions for the owner from the second slice

I. May a song whose text waits for its alignment and has no grant stay DONE in the queue (it is no work and not counted), instead of getting the state WAITING_FOR_GRANT (which would send it through the job again when the grants come)? J. Should the aligned lines be kept before every write, not only when the grant is missing (a kill during the write then loses nothing; one more statement per alignment)? K. The notification and the card (app-shell-91, 92) must count the songs whose alignment waits for a grant too: one function for both (not built). L. An undo that cannot get its grant ends `FAILED` with the existing text; does it want its own text ("open the app first", it is visible when the owner taps, so this arises only in an edge)? M. The repair's whole-file branch asks nothing; a file whose copy waits for a grant is repaired at the next visible start only: is a notification for it wanted (the card says nothing today)? N. `REFUSED` no longer ends the loop for a heard genre either.

## As built in the third slice (2026-12-18: the undo's grant, the repair before a write, "Accept all" at the tap, app-shell-91); owner not asked

Each point is also a question to the owner (O to S below). Where it differs from the text above, the code is what runs.

1. **The undo takes its grant before it settles** (`UndoTaker.takeBack`). A song with an open `writing` row (a repair that waited for a grant) used to make the undo answer `BUSY` ("working on songs right now"), a false reason. Now the tap takes the song's grant through the taker first, then settles, and only a row that is still open after that ends the undo: `BUSY` when the song has its grant (something else holds it), `FAILED` (the existing text) when it has none (no window, request refused). Steps and row stay. SPEC-undo, point 3, says so.
2. **A write never begins over an unfinished one** (`WriteGuard.repairFirst`, called by `MediaLibrary.writeOne` after the song's claim). Found (2026-12-18, before the change): a song with an open `writing` row and a damaged file, with a grant (taken at an accept's tap, or the job's check passing), was written over: `begin` copied the damaged file as a new safety copy and the edit went into the damage (test `RepairComesFirstTest`, red as `WRITTEN`). Every write of the app (the job's sink, the alignment loop, "Accept all", a single accept, the owner's change, the clean-up) ends in `MediaLibrary.write`, the only place that opens a song for writing besides the repair and the undo. Now `writeOne` first settles the song's open rows (the repair, as at the start: asked, never requested; the caller took the grant at the tap); a song whose row is still open afterwards is **not written, nothing is touched**, and the result is `REFUSED` (the existing text of the accept paths: "The app is not allowed to change music files yet ... Nothing was written."; for the job it is "waits"). A repair that did run changes the file's stamp, so the edit that was meant for the old stamp ends `CHANGED` ("the song changed meanwhile"): the owner or the next run starts over on the repaired file. In the automatic mode nothing else touches such a song: the job's look-up and the alignment loop ask the grant first (the gate), and a song with a row and without a grant has none. In the manual mode no grant is needed to read or to store a suggestion; an accept or "Accept all" on such a song repairs first (the tap took the grant) or ends refused; the safety copy is never replaced by a copy of the damaged file (the copy stays the file before, test over its bytes). SPEC-suggestions, "Release 7, the repair at start", rule 8.
   | Open `writing` row of the song when a write comes | What happens | Row, copy | Stamp |
   |---|---|---|---|
   | none | the write goes on as before | as before | as before |
   | row, file whole (the write had ended, or someone else's later one) | the repair ends the row (no write, no grant needed); the write goes on | row and copy go | unchanged, or the repair's told stamp; a stale stamp of the caller ends `CHANGED` |
   | row, file damaged, grant there | the copy goes back, the row ends; the caller's edit ends `CHANGED` | go | the repaired file's stamp, told as the app's own doing (`settled`, rows follow) |
   | row, file damaged, no grant (no window, refused) | nothing is touched; `REFUSED` | **stay** (copy = file before) | unchanged |
   | row of an undo or of a write that is going on in this process | the song is claimed by that write: `NO_ROOM`/held, as before | untouched | untouched |
   | killed during `repairFirst` (copy-back) | as the repair at start: the next start or pass judges again | row stays until the copy is back | follows from the row |
   Holders of the song's stamp (the view, the restore, the swipe, the job, the repair): `repairFirst` runs under the song's write claim, so none of them writes it meanwhile; it touches only the rows of this song, one statement each; nothing is deleted on a stamp that may be behind.
3. **"Accept all" takes the grants at the tap** (`AcceptAllStarter`, parameter `takeGrants`; `startAcceptAll` passes the taker of the app). Called after the plan is known to have songs and before the run is begun and its work enqueued (so before `enqueue`). A song that has no grant afterwards is **not dropped from the run**: it ends as `REFUSED` in the worker (which only checks), its suggestions stay untouched, and the existing card text counts it ("%1$d songs: Android did not allow the change; their suggestions wait."). A taker that throws is logged and does not stop the run. The single accept (`MediaLibrary.write`) already takes its song's grant at the tap.
4. **app-shell-91, the notification** (`GrantNotice`, `PlatformGrantNotifier`, `SongsWaitingForTheApp`; own preferences file `grant_notice`; channel `grants` "Waiting for you", low importance; id 8). **As built; owner not asked: its own limit of once per 24 hours** (`GRANT_NOTICE_INTERVAL_MS`, one constant), not shared with the suggestions' notification (the owner has not decided: question O), and not again while the number has not grown since it was posted (the remembered number falls when fewer wait, so a number that fell and grew again counts as grown from the lower one). Text, English: "%1$d song waits for you to open the app" / "%1$d songs wait for you to open the app", "Android lets the app write to your songs only while it is open."; German: "%1$d Song wartet darauf, dass du die App öffnest" / "%1$d Songs warten darauf, dass du die App öffnest", "Android erlaubt der App nur bei geöffneter App, in deine Songs zu schreiben." A tap opens the app; the start takes the grants (the pass).
   - **The one count** (question K): `SongsWaitingForTheApp.count()`, the union by song of (a) the queue state `WAITING_FOR_GRANT`, in every mode; (b) songs whose alignment, check or kept aligned result waits (`pipeline`'s memory) and that have no grant now, **in the automatic mode only**; (c) songs with an open `writing` row (a repair that waits) and no grant now, in every mode. A song with a grant by now is not counted (the pass returns it). The status card of SPEC-status (a draft for release 8) will read the same function.
   - **Manual mode:** the app writes nothing by itself there, so nothing waits for a grant except (a) a song set aside in an earlier automatic mode and (c) a repair; accepted writes go through the owner's tap, which takes its grants. Suggestions are never "waiting for the app".
   - **Who can change the count** (CLAUDE.md, "Triggers"): the job (sets songs aside), the alignment loop (keeps aligned results, ends a service run), the pass (takes grants, returns songs, runs the repair), the owner (opens the app, undoes, changes the mode, takes `MANAGE_MEDIA` away), the app's own writes (a repair or a write moves a row). **Only the end of a run of the job or of the service may post** (`noticeRunEnded`), and only while no window of the app is visible; `refresh` (the pass's end, the app opening or leaving the front) only takes the notification away (app visible, or nothing waits) and lowers the remembered number; it never posts, so the app's own pass cannot raise the notification it then cancels (tests `GrantNoticeTest`). The memory is written before the post and given back when the post is refused; `canShow` is asked first; a clock set back counts the day from now.
   - **State per file:** none (the notice keeps a time and one number in the preferences, no table, nothing per file); it is dropped by uninstalling or clearing the data.
   - Limits: a notification that is up is not re-worded when the number falls (it only goes at zero or when the app opens).
5. **Not built:** app-shell-92 (the status card, SPEC-status, an unconfirmed draft for release 8).

*Review of the third slice (2026-12-18, a fresh agent).* (1) Measured by running the old behaviour: a write with a grant over a damaged file ended `WRITTEN`, the old row and copy stayed, and the next settling judged the old row against the new, whole file and deleted the original copy: the copy of the file before was lost, not only replaced (`RepairComesFirstTest`). (2) A refusal by the open row alone, where the file would open for writing without a grant (the media provider lets an app with `MANAGE_MEDIA` open it), is its own test; the no-window tests alone passed without the refusal. (3) `takeGrantsAtTheTap` is named only by `AcceptAllWiring` (`WriteRequestersTest`); the taker it builds sends nothing without a visible window. (4) `GrantNoticeWiringTest` holds that the functions the pass and the app's opening and leaving call never post, on the real stores. (5) Not measured: the cost of `checkUriPermission` for a large count (the count asks it only for songs that are not already set aside and have a row or a kept result); a repair followed by an accept was reasoned (the rows follow the repaired file's stamp through `settledFollow`, so the accept ends `Behind`/"changed", the suggestions stay), not run end to end.

### Questions for the owner from the third slice

O. Does the notification share its 24 hours with the suggestions' one (built: own, once per 24 hours, and not again while the number has not grown)? P. A song whose repair cannot run is refused (`REFUSED`, "not allowed to change music files yet") although the cause may be the repair, not the grant: wanted, or its own text? Q. After a repair the accept that the owner tapped ends as "changed meanwhile" and has to be tapped again: wanted, or should the accept go on with the repaired file at its new stamp? R. An undo with no grant and no window ends `FAILED` (question L: own text?). S. Should a notification that is up be re-worded when the number falls?

## Tasks (in dependency order)

| Task | Size | What | After |
|---|---|---|---|
| library-37 | M | MediaFiles.hasWriteGrant, GrantTaker (batches of 250, the visible guard, the wait), the queue state WAITING_FOR_GRANT, tests 1, 2. **Built, not seen on the phone.** | |
| pipeline-31 | M | **First slice, with library-37 and app-shell-90:** the sink checks before it looks up; the result WAITS; LibraryRun goes on; one open try; the work-left check and the after-run step leave waiting songs out; the tests of "A refused song" and "Background never requests". **Built, not seen on the phone.** | library-37 |
| app-shell-90 | S | The pass at start, at return, at the setup's end and after the first scan; waiting songs go back to the queue and one run is enqueued. **Built, not seen on the phone.** | library-37 |
| pipeline-32 | S | The alignment loop and the service ask before aligning and before the write; the settling at start asks (the repair at start moves to take). **Built 2026-12-18 ("As built in the second slice"), not seen on the phone.** | pipeline-31 |
| library-38 | S | The owner's paths (undo, repair) go through take; "Accept all" takes the grants of its songs at the tap. **Built 2026-12-18 (second slice: the undo and the repair at start; third slice: "Accept all" at the tap, the undo's grant before it settles, the repair before every write); not seen on the phone.** | library-37 |
| app-shell-91 | S | The notification (7), its memory and rules, the tests. **Built 2026-12-18 ("As built in the third slice"); not seen on the phone.** | pipeline-31 |
| app-shell-92 | S | The card's W1 and W2 (after SPEC-status is confirmed and its card is built) | app-shell-90, SPEC-status tasks |
| app-shell-93 | S | German strings, native-graphics tests | app-shell-91, app-shell-92, owner's texts |
| spike-write-grants-2 | S | The phone steps 1 to 8, overnight and restart first, plus: hasWriteGrant on the real phone, and that the charging run starts within a minute after a pass | |

The first slice (library-37, pipeline-31, app-shell-90) is releasable by itself: it makes the owner's phone write again.
