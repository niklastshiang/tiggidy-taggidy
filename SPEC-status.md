# Delta spec: status — what the app is doing, and what it waits for

Status: **Confirmed by the owner on 2026-12-22 at one checkpoint ("Ja" to the recommendations as a whole, with the instruction to fix the contradictions between the drafts and then build all tasks in the proposed order). He did not read the single sentences, and the strip's mark for "declined" is drawn during the build; he sees the texts and the drawing in screenshots afterwards and may change them.** Drafted on 2026-12-18, brought up to date on 2026-12-22 for release 8. Every open question below is answered with Claude's recommendation written next to it (owner, 2026-12-22, "Ja" at that one checkpoint; not a quote per question). The build order is in `tasks/plan-release-8.md`, "The build of 2026-12-22". Intent: the owner's wish, quoted as he said it: "Woher sehe ich, wie weit die App mit der **Built on 2026-12-22 and 23, not yet seen on a phone** (the phone steps are listed at the end of `tasks/plan-release-8.md`, "The build of 2026-12-22").
Analyse ist? ... Es sollte irgendwo eine sinnvolle Info geben, wie der Zustand ist. Ob sie wartet oder irgendwas" (owner, 2026-12-18, after installing on a Pixel 9). Release 7 (or later: the owner decides, see the faults below). Since "Release 7 fix" (owner, 2026-12-18) this spec is for release 8 (Claude's reading); the owner answered several of its open questions on 2026-12-18 (marked below, quotes are his).

**Decided for release 8 (owner, 2026-12-22, "ja" to each of Claude's nine recommendations; `tasks/plan-release-8.md`, "Decided for release 8", item 4, findings C1, D4, D5, B8, B10 of `docs/user-view-release-8.md`):** this card is built in release 8. The owner's wish of 2026-12-21, "Todo für nächstes Release x von y songs fertig mit laufendem Balken, wenn möglich", is the card's state 2, "Working" (rules 2a to 2e); it is not a display of its own. With it go F4 and F6 as the owner decided them on 2026-12-18 (below), a state for songs that wait for the app to be opened (D4: states 12 and 13), and the empty list's sentence narrowed to the permissions that block (B8, rule 2f).

The setup step for the bar (which items the app checks) is `SPEC-setup-bar.md` and not part of this spec.

Changes the shipped modules `app-shell` (list, settings), `library` (a journal of runs, the progress notification, one rule of the permission check) and `pipeline` (the hearing's progress, the
service's journal row). What does not change: what is looked up, heard, aligned and checked; the charger, network and battery rules; the scope; every write.
This spec only shows and records; it starts no work and writes no file. (The exceptions are F4, F6 and the follow-ups F1, F2, F5, each its own task and its own decision of the owner.) The faults it found (below) are separate. The text of the list's rows for a song that waits for the app (D4, "the row texts say nothing about it") is not part of this spec; it is the row's, in `SPEC-app-shell.md`.

## What changes

### The status card

1. **One card at the top of the list** (above the notices' fixes, below the top bar), present whenever the index holds at least one song, in every state **except 10, "Done"**, where it is hidden (owner, 2026-12-18, to open question 1: "Ausblenden, wenn fertig."; rule 4 keeps it hidden only when "done" is known). It has a title, one sentence, at most one button, and in state 2 a bar. The first matching state of the table below wins. The card is the list's own element and **replaces** the built card "N songs could not be unlocked for writing" (`GrantsLeftNotice`, `ListScreen.kt:262-263`, `list_grants_left_*`), which is state 13 in this card's form (SPEC-write-grants 7 said it goes when this card is built); the notices of the permissions stay (they carry the fixes).
2. **The states** (the first match wins, evaluated in the order **1, 2, 3, 4, 12, 9, 5, 6, 7, 8, 13, 10, 11**; the numbers are names, 12 and 13 are SPEC-write-grants' W1 and W2; `%1$d` and `%2$d` are filled in; English and German strings are given below, in "The texts"):

   | # | State, and when it holds | Title / sentence (English) | Button | Source of truth | New? |
   | --- | --- | --- | --- | --- | --- |
   | 1 | **Paused:** a notice with a requirement is shown, for the permissions that stop every run: **four** (Music access, Media location, Media management, Network; `PermissionState.complete` at `Permissions.kt:78`, the check at `LibraryRun.kt:93-94`). After F4 (owner, 2026-12-18, "3 nur hinweis") Notifications is no longer one of them: with notifications off the app works and the card says so by its notice only | "Paused" / "Until the permissions above are allowed, the app does no work at all, not even looking for new songs." | none (the notices have theirs) | `ListState.notices` with `step.requirement != null` **and** a requirement the run needs (one list, shared with the empty list's sentence, rule 2f) | text changed |
   | 2 | **Working:** a run of the job holds the lock, or a follow-up of its stretch waits to start (rule 2d) | "Working on songs" / "%1$d of %2$d songs done." and a bar; without a known total "Looking at which songs need work." and a bar without a value | none | `LibraryRun.isRunning()` (`LibraryRun.kt:270`); numbers from the run's progress (2a to 2e) | flow and counts new |
   | 3 | **Timing:** the service has a song | "Timing lyrics" / "Song %1$d of %2$d: %3$s." | Cancel (as today) | `AlignmentProgress.now` | no |
   | 4 | **Listening:** the service hears a song for its genre | "Listening for the genre" / "Song %1$d of %2$d: %3$s." | Cancel | `AlignmentProgress.now` with a kind (today `PublishingNotice.hearing` sets null, `AlignmentProgress.kt:43-47`) | kind new |
   | 12 | **Getting write access (W1):** a pass for write grants is going, or the app has just come to the front, songs wait for the app, MANAGE_MEDIA is held and no pass has ended yet (the pass starts within the first moments, `GrantWork.visible`) | "Getting write access" / "Asking Android for write access to %1$d songs." | none | a pass state (rule 2g); the count of `SongsWaitingForTheApp.count()` | state new |
   | 9 | **Stopped at low battery:** the last service run ended `BATTERY_LOW`, the phone is still unplugged and the charge still at or under 20 % | "Stopped at %1$d %% battery" / "%2$d songs still wait. Plug the phone in or start again." | "Work on songs now" | the journal's last service row; `readLowWithoutCharger` (`Battery.kt:41`) | journal new |
   | 5 | **Waiting for the charger:** unplugged, work is left, nothing runs | "Waiting for the charger" / "%1$d songs wait. Lookups, timing, BPM and the quality check happen only while the phone charges." | "Work on songs now" (opens today's dialog) | `readPluggedIn` (`Power.kt:13`); work left: a summary of `PipelineMemory.toAlign`, `tempoDue`, `qualityDue`, `genreMoodDue`, queued songs minus set-aside minus songs that wait for the app, as `LibraryWorkerFactory.workLeft` counts (`LibraryWorker.kt:205-232`) | summary new |
   | 6 | **Waiting for a network without a data limit:** a job of the library is `ENQUEUED` and no unmetered network is there (alone, or with 5: "Waiting for the charger and a network without a data limit") | "Waiting for a network without a data limit" / "%1$d songs wait. The app goes on when Wi-Fi is there." | none | `WorkManager.getInfosForUniqueWork` of `library-trigger`, `library-follow-up`, `library-charging`, `library-periodic`; `ConnectivityManager` (`NET_CAPABILITY_NOT_METERED`) | both new |
   | 7 | **A service did not answer:** a door is closed, or songs wait for LRCLIB, and songs are due for it | "%1$s did not answer" / "%2$d songs wait for it. The app asks again at its next look, %3$s." (%3$s: "in about 15 minutes" when the periodic job's next time is known, "when the phone charges" when unplugged, else "when a new song comes or you tap Work on songs now") | "Work on songs now" | `ServiceBreaker.reasonClosed`, `LyricsLater`; a closed door's reason is only what `safeReason` built | holder and accessor new |
   | 8 | **Waiting for the owner:** manual mode, songs have suggestions | "Waiting for your answer" / "%1$d songs have suggestions." | "Look through" (as today) | `ListState.offersSuggestions`, `suggestionSongs` | no (the card of suggestions stays; this line is its summary when nothing is running) |
   | 13 | **Songs wait for write access (W2):** a pass ended and %1$d songs still have no grant (Android refused them, or gave fewer than asked) | "%1$d songs cannot be written to yet" / "Android did not give the app write access to them. Open the app again to try once more." (the built `list_grants_left_*` strings stay as they are; see "The texts") | "Try again" (starts one pass, as today) | the pass state (2g) and `SongsWaitingForTheApp.count()`, the one count of the notification | state new (replaces the built card) |
   | 10 | **Done:** nothing above holds, the work-left summary was read and is zero, no song waits for the app, no run is going | "Everything is done" / "Last looked at 14:05. Next look in about 11 minutes." | none | the journal's last job row (time); `WorkInfo.nextScheduleTimeMillis` of `library-periodic` | journal new |
   | 11 | **Cannot be read:** a fact the table needs cannot be read (see 4) | "Cannot tell what the app is doing" / "Look at What the app is doing in the settings." | none | the resolver | new |

   Text of 10 without a journal row: "The app has not looked yet." Without a known next time the second sentence is left out; "Last looked" is never replaced by a guess.

   **2a. What x and y are (state 2; read from `LibraryRun`, `SongQueue`, `ProgressNotifier` on 2026-12-22).** Today `LibraryRun` calls `progress.update(done, queue.queuedCount())` (`LibraryRun.kt:111`) only after a song ended `DONE`, with *done* = songs ended `DONE` in this run and *left* = the rows in the queue state `QUEUED` (`SongQueue.kt:275`). That *left* is **not** a usable y: it also counts songs that are set aside (`setAside` keeps the state `QUEUED`, `SongQueue.kt:212`) and, when the owner switched "work on existing songs" off, the backlog the run never takes (`next` filters by origin, `SongQueue.kt:70`), so it would never reach zero. The numbers for the card and the notification are therefore new and defined here:
   - **x, "done":** the songs this *stretch* (2c) took from the queue and ended as `DONE`, `SKIPPED` ("nothing found"; an I/O error that skipped the song counts too). "Done" means the job is through with the song, whether or not it found something; it does **not** mean the song is aligned (alignment is the service's and has its own state 3, "song n of m"). A song that ended `WAITS` (no write grant; it is set aside as `WAITING_FOR_GRANT`, `LibraryRun.kt:192`), a song set aside after I/O or not-ready streaks, and a song whose file is gone (`queue.remove`, `LibraryRun.kt:181-185`) count in neither x nor y: they leave the work. Songs that wait for the app are the card's states 12 and 13.
   - **y, "of":** x plus the songs still to take: a new count `SongQueue.toHandOver(includeBacklog)`, the rows in `QUEUED` with `set_aside = 0` and the same origin filter as `next` (so it is exactly what the run can still take). Read after the hand-over has begun and again after every song, so y grows when a new song arrives during the run and falls by the songs that leave the work as above; it is never a promise, only "what the run now knows".
   - **Where the numbers come from:** `LibraryRun`'s `Progress` interface (`Notices.kt:17-23`) gets the two numbers and a phase (looking, handing over); one implementation posts the notification (`ProgressNotifier`, `Notices.kt:26-64`), the other publishes a `StateFlow` in a process-wide holder `RunProgress` (as `AlignmentProgress` does for the service) that the card reads. One source, so the notification and the card cannot disagree; the notification says the same sentence as the card, "x of y songs done" (`notification_progress_text` takes x and y instead of done and left, and has a plural: owner, 2026-12-21 and 2026-12-22, "x von y Songs fertig"), and gets a determinate bar.
   **2b. When y is not known.** The run holds the lock before the hand-over begins (the index refresh, the requeue, the sweep of waiting suggestions, `LibraryRun.kt:93-105`) and, unplugged, ends after the index refresh without a hand-over (`QueuedOnly`, `LibraryRun.kt:102`). In that phase, or when the queue cannot be read (a thrown error is an unknown fact), the card shows state 2 with the sentence "Looking at which songs need work." and a bar **without a value** (the indeterminate one); never "0 of 0". When the hand-over has begun and y is 0 the run ends at once: the card shows the bar without a value until the lock is gone. Work in the lock's place (`LibraryRun.inPlaceOfARun`, `LibraryRun.kt:276`) holds the lock too and is no run: it carries no phase, so the card does not claim songs are being worked on (state 2 does not hold; the next state that holds shows).
   **2c. A stretch, not a run.** A run stops starting songs after 5 minutes (`WorkBudget.START_CUTOFF_MS`) and queues a continuation (`LibraryWorker.kt:98-107`, tag `CONTINUATION_TAG`), so a backlog such as the 729 songs of 2026-12-21 is worked in many runs. A bar that starts at 0 every 5 minutes would be false. A **stretch** is a run and its continuations; `RunProgress` keeps x across them (the continuation starts with the x its predecessor ended with) and a run that is no continuation starts a new stretch at 0. The holder lives in the process and is kept in no table: after a killed process the stretch begins again at 0 of what is left, which is smaller but never wrong. "Work on songs now" (a manual run) always begins a stretch, and its follow-ups carry on as the code does today (`LibraryScheduler.enqueueFollowUp` with `manual`).
   **2d. Between two runs of a stretch.** The continuation is queued as unique work with an unmetered-network constraint (`LibraryScheduler.kt:47-48`) and starts within seconds, but the lock is free in between. State 2 therefore also holds while `library-follow-up` is `ENQUEUED` with the continuation tag, an unmetered network is there and the phone is plugged in or the stretch is manual: the bar then shows the last numbers of the stretch. If no unmetered network is there, state 6 holds, as for any waiting job. Without this clause the card would show "Cannot tell" (11) or a wrong "Waiting" in the gap.
   **2e. What the card does not say:** no time left ("about 40 minutes": ask first, see Boundaries), no per-song names for the job (the job's songs are many and fast), no count of songs aligned.
   **2f. The empty list's sentence (B8, `ListStateBuilder.kt:225-231`, `ListScreen.kt:656-668`, `list_empty_waiting`).** The code already chooses `WAITING_FOR_PERMISSIONS` only for unmet steps with a requirement, but the sentence says "as soon as everything above is allowed", and above it stand also the battery notice and the models' notice, which do not block reading songs. The sentence now names what blocks, from the same list as state 1: "Songs are read as soon as %1$s is allowed." with the names of the unmet blocking requirements (`Requirement.label`: Music access, Media location, Media management, Network; joined with commas and "and"). After F4 Notifications is not in the list: a list without songs and with only the notifications notice shows "No songs in Music or Download yet." The list is empty only while the index holds no song, so this sentence and the card (rule 1) never show together.
   **2g. The pass state (D4).** `GrantPassOutcome` (`GrantPass.kt:287`) answers null both while a pass goes on and when none has ended, so it cannot tell state 12 from "no pass yet". It gets a third value: *none yet since the app came to the front*, *going*, *ended with n left*. Who sets it: the pass (begin, end), the app's coming to the front (reset to *none yet*), and a pass cancelled at `onStop` (reset to *none yet*, not "ended"). State 12 holds while *going*, or *none yet* with songs waiting, MANAGE_MEDIA held and a window visible; state 13 holds for *ended with n > 0 left* (n read again with the card, as `SongsWaitingForTheApp.count()` says). Without MANAGE_MEDIA nothing is asked (SPEC-write-grants "R4"), no pass is going, and state 1 already holds (the permission is one of the four).
   **2h. Why 12 and 13 stand where they do (D4; SPEC-write-grants 7 said "after 1, before 2" and "after 8, before 10"; this rule replaces those places).** The app can only show a card while it is open, and while it is open the pass takes the grants within seconds, so a song "waits for the app to be opened" on the card only (a) for those seconds (12) and (b) when the system refused it (13). The closed-app case is the notification's (at most once in 24 hours, `GRANT_NOTICE_INTERVAL_MS`, `GrantNotice.kt:32`). **12 stands after 2, 3, 4:** a run or the service with a bar is more to say than a pass of seconds, the run does not need the pass (a set-aside song is the pass's), and a card that changed to "Getting write access" and back at every opening of the app would flicker; 12 stands before 9, 5, 6 and 7 because it holds only while the app has just come to the front and clears itself. **13 stands after 8, before 10:** it is a wait for the owner's action (a tap or opening the app again) like 8, but it holds for the songs the system refused and not for all, so the waits that hold for every song (5, 6, 7: charger, network, service) come first and 13 comes before "Done", which it must forbid. The counts of 5, 6 and 7 leave out the songs that wait for the app (`LibraryWorker.kt:209-210`), so no song is counted in two states.
3. **Order matters and is tested:** 1 before everything (a paused app does nothing, whatever else is true); 2, 3, 4 before the waits (what happens now beats what waits); 12 after 4;
   9 before 5 (an unplugged phone at the floor would else show 5 and never 9); 5 and 6 before 7; 7 before 8; 8 before 13; 13 before 10. States 2 to 4 are shown only while they are true now (state 2 also in the gap of 2d), never from a journal row.
4. **The card is hidden in state 10 only when "done" is known** (owner, 2026-12-18, "Ausblenden, wenn fertig."): with unknown facts state 11 still shows, and the details view in the settings still says when the app last looked (14). **The card never claims work that is not happening.** Every fact is read as known or unknown (`Known<T>`: the battery status is missing, the WorkManager query
   throws, the connectivity service answers null, the queue cannot be read, the count of songs that wait for the app throws). A state whose condition needs an unknown fact does not hold; if none holds because of unknown facts, state 11
   shows, never 10. "Everything is done" needs: no notice with a requirement, no run, work-left summary read and zero, no closed door with songs due, no song waiting for the app.
   "Working" and "Timing" are shown only while the lock or the service's progress says so (or in the gap of 2d); a run killed by the system leaves no row, and the card falls back by the
   next reading (the lock is gone with the process).
5. **When it is read:** when the list is built (as today), after `RunSignal` (the job's `finally`, `LibraryWorker.kt:73-76`, and a pass's end), when the plug state or the connectivity changes (a receiver and a network callback
   that live while the list is open), when the progress holder changes (a flow, at most once a second for the bar), and once a minute while the list is open and at the front (for "in about N minutes"). It is read-only: building the card
   starts no job, enqueues nothing, posts no notification, writes no file and no row. **The count of songs that wait for the app** costs one `checkUriPermission` per candidate (`SongsWaitingForTheApp.uris()`, `WaitingForTheApp.kt:71-84`; not measured for 10 000 songs): it is read off the main thread, only when the queue or the repairs hold a waiting row or the pass state is not *none yet*, and not by the once-a-minute tick; the last answer is kept until the next `RunSignal` or pass end.
6. **Triggers** (CLAUDE.md): who can change what the card shows, and what it does about it.
   - The owner: plugs or unplugs, switches Wi-Fi, grants a permission, switches notifications off or on, taps Work on songs now, Cancel, "Try again", opens or leaves the app, changes the check interval, the mode, the bar. The card follows by 5.
   - The system: Doze, a killed process (the stretch's x, the lock and the pass state are gone with it), a network that goes, a job that is delayed, a grant that does not survive a restart. The card follows by 5 and never by a guess.
   - The app itself: a run ends and writes the journal row (7), the service starts or ends, a pass begins and ends, the run publishes x and y after every song. These change the card, and nothing else: the journal write is not a
     change of the media index (it is a table of the queue database), so it starts no trigger job; the publishing of x and y writes no table and posts only the one existing notification (a quiet update of the same id). Its test shows that after a journal write, a progress update and a pass state change no job is enqueued and no media stamp changes.
7. **The numbers are the card's, not a second truth:** "%1$d songs wait" in 5 and 6 are the same count as the dialog's of "Work on songs now" and the battery notice's
   (one function, `WorkLeft`), so the three cannot disagree; the count in 12 and 13 is the notification's (`SongsWaitingForTheApp.count()`); x and y are the notification's and the card's (2a).
8. **What the card may say about the future:** only what a source says. "In about N minutes" is the periodic job's next time (`library-periodic`, `ENQUEUED`) rounded
   up to whole minutes; with the job `RUNNING`, absent or the time in the past nothing is said. The card never says when the charger "will" come, and never how long the bar needs.

### The run journal

9. **A table `run_journal`** in the queue database (**database version 20**, a step from 19; no existing table changes; `SPEC-changes-shown.md` adds version 21 after it). One row for each run of the job and each run of the service, written in
   the `finally` of `LibraryWorker.doWork` (`LibraryWorker.kt:73-85`) and of the service's launch (`AlignmentService.kt:96-108`): `kind` (job, service), `started` and
   `ended` (wall-clock milliseconds), `manual`, `outcome` (`RunOutcome` name, or "failed" when the run threw), `stop` (`StopReason` or `LoopEnd` name), `done`, counts of
   songs left (queued, waiting for alignment, to check, tempo, quality, genre and mood due, set aside, waiting for the app), `followUp` (none, follow-up, charging) and `whyNot` when none was queued
   (plugged, nothing left, manual, permission missing, run failed), the services whose door was closed at the end (names only).
10. **No song, title, artist, URI or text** goes into a row, nor a reason beyond `safeReason` (the rule of the breaker's log). Only the last 100 rows are kept; the
   write that adds one deletes the older ones in one transaction. A journal that cannot be written is logged and never fails or delays a run; the card then shows
   "Last looked" from the rows it has, and a failure to read the journal is an unknown fact (4).
11. **The journal is no memory of a file** (CLAUDE.md "Memories"): it is kept per run, not per stamp, and nothing is moved along by any write path. It is dropped on
   purpose only by the limit of 100 (and by uninstalling), not by "Delete undo data". A killed process leaves no row for its run. The same holds for `RunProgress` (2c): per stretch, in memory, no file's stamp.

### A running job is seen from its start

12. **The progress notification** (`ProgressNotifier`, id 1) and state 2 appear when the run holds the lock after the permission check (`LibraryRun.kt:93-94`): with the bar without a value while the phase is "looking" (2b), and with "0 of N songs done" and a determinate bar from the first moment of the hand-over (`LibraryRun.kt:104`), updated after **every** song that ended (today only after `DONE`, `LibraryRun.kt:110-112`, so a run that ends every song as `SKIPPED` shows nothing). It is cleared as today in the `finally` (`LibraryRun.kt:114-116`). An unplugged run that only updates the queue shows **no notification** (it is short and hands nothing over); the card shows its state 2 with the indeterminate bar for those seconds.
13. **The hearing has a card:** `AligningNow` gets a kind (aligning, hearing); the list's card and the dialog's "running" line (`SyncDialog.kt:39,61-62`) use it.

### The details view

14. **Settings, a section "What the app is doing"** (read-only; read when it opens and every second while open, as the models' rows are): the phone (plugged in or
   not; charge; battery setting "Unrestricted" yes or no; network: none, with a data limit, without; GrapheneOS Network permission), the four library jobs
   (`library-trigger`, `library-periodic` with its interval and next time, `library-follow-up`, `library-charging`) each with its WorkManager state and, for the
   two one-time ones, whether it is waiting for the charger or the network (from the same facts as 6; "unknown" when not readable), the service (running or not), the last
   5 journal rows (time, job or service, what it ended with, counts, follow-up or why none), the counts of the work-left summary, the count of songs that wait for the app and the pass state, the services' doors (`Service.label`:
   open, probing, or closed with the reason), and the models' states.

### What the texts are

15. **English and German** in string resources, with the plain style of `notice_*` and `sync_*`; both languages are given below, confirmed at the checkpoint of 2026-12-22 without the owner reading the single sentences (open question 6); he sees them in screenshots. No jargon: not "job", "service", "door", "constraint" or "WorkManager" on the card; the details view may say "service" (a named outside service) but not the library's internals; no ids, no URIs. The texts use the word list (`docs/wording.md`) from the start (owner, 2026-12-22): the button is "Work on songs now" / "Jetzt bearbeiten" (the key `sync_button`, whose text the list changes), the timing is "Timing" / "Taktung". Exception, decided by the owner: the card and the progress notification say "x of y songs done" / "x von y Songs fertig", his own words of 2026-12-21; "done" is the word for what the app has finished handling (the card's state 10, "Everything is done", too), and "meets the bar" is the word for the bar.

#### The texts (new or changed; `%1$d` etc. as in the table; plurals have one and other forms)

| Where | English | German |
| --- | --- | --- |
| 1, title | Paused | Pausiert |
| 1, sentence (changed) | Until the permissions above are allowed, the app does no work at all, not even looking for new songs. | Bis die Berechtigungen oben erteilt sind, arbeitet die App gar nicht, sie sucht nicht einmal nach neuen Songs. |
| 2, title (the notification's today) | Working on songs | Songs werden bearbeitet |
| 2, sentence, total known (plural by y) | one: %1$d of %2$d song done. / other: %1$d of %2$d songs done. | one: %1$d von %2$d Song fertig. / other: %1$d von %2$d Songs fertig. |
| `notification_progress_text` (the notification, same numbers as the card, plural by y, no full stop) | one: %1$d of %2$d song done / other: %1$d of %2$d songs done | one: %1$d von %2$d Song fertig / other: %1$d von %2$d Songs fertig |
| 2, sentence, total not known | Looking at which songs need work. | Die App sieht nach, welche Songs Arbeit brauchen. |
| 2, bar's description (accessibility) | Progress: %1$d %% | Fortschritt: %1$d %% |
| 3, title / sentence (existing strings `list_progress_*`) | Timing lyrics / Song %1$d of %2$d: %3$s. | Songtexte takten / Song %1$d von %2$d: %3$s. |
| 4, title / sentence (new) | Listening for the genre / Song %1$d of %2$d: %3$s. | Das Genre wird herausgehört / Song %1$d von %2$d: %3$s. |
| 12, title / sentence (plural by the count) | Getting write access / Asking Android for write access to %1$d songs. | Schreibzugriff wird geholt / Android wird um Schreibzugriff für %1$d Songs gebeten. (one: für 1 Song) |
| 9, title / sentence | Stopped at %1$d %% battery / %2$d songs still wait. Plug the phone in or start again. | Bei %1$d %% Akku gestoppt / %2$d Songs warten noch. Stecke das Handy an oder starte neu. |
| 5, title / sentence | Waiting for the charger / %1$d songs wait. Lookups, timing, BPM and the quality check happen only while the phone charges. | Wartet auf das Ladegerät / %1$d Songs warten. Suche, Taktung, BPM und Qualitätsprüfung laufen nur, solange das Handy lädt. |
| 6, title / sentence | Waiting for a network without a data limit / %1$d songs wait. The app goes on when Wi-Fi is there. | Wartet auf ein Netz ohne Datenlimit / %1$d Songs warten. Die App macht weiter, sobald WLAN da ist. |
| 5 and 6 together, title | Waiting for the charger and a network without a data limit | Wartet auf das Ladegerät und ein Netz ohne Datenlimit |
| 7, title / sentence | %1$s did not answer / %2$d songs wait for it. The app asks again at its next look, %3$s. | %1$s hat nicht geantwortet / %2$d Songs warten darauf. Die App fragt beim nächsten Mal wieder, %3$s. |
| 7, %3$s | in about 15 minutes / when the phone charges / when a new song comes or you tap Work on songs now | in etwa 15 Minuten / wenn das Handy lädt / wenn ein neuer Song kommt oder du „Jetzt bearbeiten“ tippst |
| 8, title / sentence | Waiting for your answer / %1$d songs have suggestions. | Wartet auf deine Antwort / %1$d Songs haben Vorschläge. |
| 13, title / sentence (the built strings `list_grants_left_title`, `_text`; the first draft of this row, "cannot be written to yet", was never used and is gone, 2026-12-23) | %1$d songs could not be unlocked for writing / Android did not give the app write access. Open the app again, or try now. | %1$d Songs konnten nicht zum Schreiben freigegeben werden / Android hat der App keinen Schreibzugriff gegeben. Öffne die App noch einmal oder versuche es jetzt. |
| 13, button (built, `list_grants_try_again`) | Try again | Nochmal versuchen |
| 10, title / sentence | Everything is done / Last looked at %1$s. Next look in about %2$d minutes. | Alles erledigt / Zuletzt nachgesehen um %1$s. Nächster Blick in etwa %2$d Minuten. |
| 10, without a row | The app has not looked yet. | Die App hat noch nicht nachgesehen. |
| 11, title / sentence | Cannot tell what the app is doing / Look at What the app is doing in the settings. | Die App kann nicht sagen, was sie tut / Sieh unter „Was die App gerade tut“ in den Einstellungen nach. |
| Empty list (2f, changed) | Songs are read as soon as %1$s is allowed. | Songs werden gelesen, sobald %1$s erlaubt ist. |
| Empty list, only Notifications off after F4 | (the existing) No songs in Music or Download yet. | (the existing) Noch keine Songs in Music oder Download. |
| F3, card line (open question 3) | The system did not let the app start the timing. | Das System hat der App den Start der Taktung nicht erlaubt. |
| F6, dialog line (switch off, question 7) | Lookups for lyrics, tags and covers wait for a network without a data limit; songs that wait for timing start at once. | Das Suchen von Songtexten, Tags und Covern wartet auf ein Netz ohne Datenlimit; wartende Songs werden sofort bearbeitet. |
| F6, switch (question 7) | “Work on songs now” may use mobile data / Off: lookups wait for a network without a data limit. | „Jetzt bearbeiten“ darf mobile Daten nutzen / Aus: Das Suchen wartet auf ein Netz ohne Datenlimit. |
| F4, notice (changed, `notice_notifications_text`) | The app works without them, but it cannot tell you what it is doing. | Die App arbeitet auch ohne sie, kann dir aber nicht sagen, was sie gerade tut. |

The test that holds the word list (`docs/wording.md`, last section) allows "done" / "fertig" in `notification_progress_text` and in the card's strings of states 2 and 10, and nowhere for the bar.

### Claude's choices while building app-shell-80 (2026-12-22)

- **The work left** (rule 7) is `songsWithWorkLeft` (`WorkLeft.kt`): the songs with any work left, each counted once, with a song that waits for the app's grant left out, and the same origin filter as the run. The dialog's line "N songs wait for alignment" stays the timing count: it says another thing, and the dialog's sentence is not changed by this task.
- **State 3** is drawn by the list's own progress card (live numbers and Cancel), which stands in the card's place at the top while a status card is wired; without one it keeps its old place.
- **5 and 6 together** use the sentence of 5. The sentences of 5, 6 and the minutes of 10 have a singular ("1 song waits", "in about 1 minute").
- **State 6** needs work left (n > 0): the periodic job is always enqueued, and a phone with nothing to do is not waiting for a network.
- **A connectivity service that answers null is unknown; no network at all is a plain "no unmetered network".** A journal that cannot be read does not take "done" away: the card is hidden then anyway, and the time is just missing.
- **The gap of 2d** needs the follow-up with the continuation tag enqueued, an unmetered network, and the stretch manual (its tag) or the phone plugged in.
- **The bar without a value** carries no percentage in its description.

### Claude's choices while building app-shell-92 (2026-12-22)

- **State 13 uses the built strings** (`list_grants_left_title`, `_text`, `list_grants_try_again`), as the table says: "N songs could not be unlocked for writing" / "Android did not give the app write access. Open the app again, or try now." / "Try again". The words in the table's English column are not used; the German of the table likewise.
- **State 12** shows while a pass goes (whatever the permission says) and, before the first pass of this visit, when MANAGE_MEDIA is held and songs wait; it needs a count above 0. **State 13** needs a pass that ended with songs left (`Ended(left > 0)`) and a count of the notification's above 0 now; a pass that ended with none left says nothing. "Done" needs the count to be read and 0; an unreadable count gives state 11.
- The count is read once per reading, off the main thread, as the other facts are. The amber notice (`GrantsLeftNotice`) stays only for a list without a status card state: `ListRoute` always wires the card, but its state is null until the first reading, so the notice can show for that moment (checked 2026-12-23; it is kept, with its test `ListGrantsCardTest`).

### Claude's choices while building app-shell-81 (2026-12-22)

- **State 4** is the list's progress card in its hearing form (label "Listening for the genre", the song, Cancel); `ProgressCard` has the kind of `AligningNow`, and the dialog's running line says "The genre of a song is being listened for right now." while the service hears.
- **State 7** names the first closed door (the services' order) or LRCLIB when only songs wait for its answer; the number is the songs due for the services (as the job counts them for its follow-up, without the songs that wait for the app) plus the songs that wait for LRCLIB. "Asks again" says the periodic job's time first, then "when the phone charges" while unplugged, else the owner's tap or a new song.
- **State 8** shows only in the manual mode (as `offersSuggestions`), with the button "Look through" (the key of the suggestions' card), and does not replace that card.
- **State 9** needs the last service row's end `BATTERY_LOW`, the phone unplugged and at the floor now, and songs left; the percent is the charge now. "Done" needs the doors read (an unreadable door is an unknown fact).

### Claude's choices while building app-shell-82 (2026-12-22)

- **The section** lies between "Undo" and "Setup" in the settings, in blocks: the phone, the runs (the four jobs and the service), the last five journal rows, what is left (the work-left count and the groups of `songsLeftNow`), write access (the notification's count and the pass state), the services' doors, the models. It is read when the screen comes to the front and every second while it is on top (`StatusDetailsController`, `FollowWhile`); it starts nothing and writes nothing.
- **"For the two one-time ones"** (14): the follow-up and the run for the charger say what they wait for (the charger, a network without a data limit), from the facts of state 6; the trigger and the periodic job give their state only (the trigger also waits for a change of the media, which the card cannot read). A queued job whose wait cannot be read says so.
- **The service** is "at work" while it has a song in hand (`AlignmentProgress`), not while its loop merely runs between two songs.
- **A door** is "being asked again" while `closedForMs` is 0 (the probe is due or on its way), "closed" with the safe reason otherwise, "open" when it would be asked.
- **A journal row** says time, kind, the outcome and stop in words (an outcome or stop the code does not know reads as plain "Ended" and is not shown raw), "Done" for the job only, "Left" (the queue's count) when it was read, the follow-up or why none, the services that did not answer, and "Started by you". No row shows a name of an enum.
- **The network permission** is the socket probe of the setup (`canOpenInetSocket`: it opens and closes a socket and sends nothing).
- **New strings** are `settings_status_title` and `status_details_*`, in both languages.

### Claude's choices while building app-shell-84b (2026-12-22)

- **Where the switch lives:** the last row of the card with "Also work on existing songs", the check of the lyrics and the interval slider (the section of "Check for new songs every" / "Also look for new songs every"); its key is `manual_metered` in the settings' preferences, off by default.
- **Its sub-line** has two forms, one for each position (the table gave only the off one): off, "Off: Lookups wait for a network without a data limit."; on, "On: The lookups of that run may use a network with a data limit." / "An: Das Suchen darf dabei ein Netz mit Datenlimit nutzen." (`settings_work_metered_off`, `_on`).
- **The dialog's line** has two forms as well: with the switch off the spec's text (new key `sync_metered_off`, next to the old `sync_*` keys, which are not touched); with it on "The lookups for lyrics, tags and covers may use a network with a data limit, because you allowed it in the settings." (`sync_metered_on`; German "..., weil du es in den Einstellungen erlaubt hast."). It shows only while nothing runs (as the other lines).
- **What it changes in the job:** the follow-up that "Work on songs now" queues, and the continuation of a manual run, ask for `NetworkType.CONNECTED` instead of `UNMETERED` while the switch is on; the switch is read when the run is queued. No other job changes (SPEC-library, "The owner's Work on songs now on a network with a data limit").

### Claude's choices while building app-shell-83 and app-shell-93 (2026-12-22)

- The layout test of the card already held every state that has a card, in both languages at font scale 1.0 and 2.0 (app-shell-80, 92); the two tasks add the singular of 12 and 13 ("1 song"), a guard that the list of states holds every state with a card (an exhaustive `when`, so a new state fails to compile until it is listed), and the German sentence of 13 as built (`list_grants_left_text`). The German of 12 was in place and tested. The German of 13 in the table above stays unused, as app-shell-92 chose. The two tasks share one commit because nothing was left to build for either.

### Review fix F2 (2026-12-23): the retries of F1 and F2 are bounded

Read from the code: the retry of F1 (`LibraryWorker`, plugged in while a service did not answer) and the retry of F2 (`AlignmentService.askForARun`) each queued the run for the charger 15 minutes later with nothing that counted them, so a service that stayed down for a day, or a loop that ended at once (a broken model), cost a job run, and possibly a start of the foreground service, every 15 minutes while the phone charged. Each retry is also a run that may itself ask for the next, and the job starts the service and the service asks the job: the two chains kept each other alive.

1. **One count for both chains** (`RetryChain`, kept in the app's "library" preferences, so that it survives the process): the number of retries asked since the count was last reset, and the number of songs left at the last of them (the sum of the journal's groups; one group that cannot be read makes it unknown). Both the job and the service ask it before they queue a retry: the first retry waits **15 minutes**, the second **1 hour**, the third **4 hours**, and there is **no fourth**: the run's journal row says no run was queued, with the reason "asked often enough, waits for the next regular look" (`RETRIES_USED`). (Claude's choice: the three waits and the stop after the third.) A count that cannot be read or kept asks as the first one (the retry is never lost to a broken store); it is logged.
2. **Who resets it:** every run of the job that is not itself a run for the charger (the periodic run, the trigger run, a continuation, the owner's "Work on songs now", Start over's run); a run for the charger that ends plugged in and finds no service waiting (the chain is over); the service's end when nothing is left, or when the loop ended `EMPTY`; the owner's Cancel; and progress: a retry that finds fewer songs left than the last retry found (an unknown count is never progress). Nothing else: a retry that does not help does not reset itself.
3. **The songs stay work left** (CLAUDE.md "Work left"): the bound only stops the retries; `workLeft`, the set-aside songs and the due songs still count, and the periodic run, a trigger, a manual run or a song that arrives is the way back to work; a test shows that the periodic run still hands a song over when the retries are used up.
4. **Who can cause a retry (triggers):** the end of a run of the job and the end of the service's loop, both through the one count; a retry that is queued runs the job, which may start the service, which may ask again: the count is shared, so the two together ask at most three times between two resets. A waiting run that is kept (`ExistingWorkPolicy.KEEP`) is not a second one: the system's own rule stays.
5. **The ways it ends** (the table the tests run): the retry is queued (count +1); the chain is used up (no run, row says `RETRIES_USED` for the job; the service's row says no follow-up); progress (count back to 0, the first wait); a fresh run (count back to 0); the store cannot be read or written (the first wait, logged).

### Review fix F7 (2026-12-23): the card listens only while a screen is looked at

Read from the code: `StatusController` collected `statusTriggers()` (a run's end, and the run's progress at most once a second) for the whole life of the controller, so a long run read the card's facts every second with the app in the background. The reads already ran on `io` (`resolve` is `withContext(io)`; `refresh` only queues one request, conflated), so nothing ran on the main thread; that is now pinned by a test. **Now** the triggers are collected only while a screen that shows the card calls `StatusController.watch(true)`: `WatchWhileStarted(onTop)` in `ListRoute` tells it from the screen's lifecycle (at least STARTED and on top: the same condition as `WatchPlugAndNetwork` and the minute's `FollowWhile`, which stop in the background by themselves). Coming back reads the facts once (`watch(true)` calls `refresh`, conflated with a progress emission that arrives with it); stopping, leaving the composition or another screen on top stops the listening. What changed while nobody looked is read on the return, never lost. `refresh()` (the list's own, a plug or network change, the minute) is not gated. Tests: `StatusControllerTest.aRunsSignalsAreNotReadWhile…`, `theReadingRunsOnTheIoDispatcher…`, `WatchWhileStartedTest`.

## Faults found while writing this

The status does not mend these; each shows up on the card as it is. The owner decides which go into release 8 (proposed mend in one line each; sizes in the tasks). Line numbers read on 2026-12-22.

| # | Fault | Where | Proposed mend |
| --- | --- | --- | --- |
| F1 | A run that ends plugged in while a service did not answer queues no follow-up; the retry waits for the next trigger or periodic run (up to a week) | `LibraryWorker.kt:93` | queue the charging job with its 15 minutes' delay also when plugged in and a door is closed with songs due (bounded: only while a door is closed) |
| F2 | The service ends plugged in with work left (Cancel, time limit, model problem, no write access) and queues nothing | `AlignmentService.kt:96-108`, `:180-184` | enqueue a follow-up with a delay, except after Cancel, which stays until the next run (to say on the card) |
| F3 | A refused start of the foreground service is only logged | `AfterRun.kt:37-40`, `AlignmentService.kt:71-76` | write it into the journal and give the card the line "The system did not let the app start the timing." (open question 3) |
| F4 | Notifications off stops every run, but its notice says only "The app cannot tell you what it is doing" | `Permissions.kt` (`PermissionState.missing` :74, `complete` :78), `LibraryRun.kt:93-94`, `LibraryWorker.kt:88` (the notice of the missing), `notice_notifications_text` | **Decided (owner, 2026-12-18, "3 nur hinweis"); in scope for release 8 (owner, 2026-12-22, plan item 4):** a missing notification permission no longer stops the run; a notice only. This is a **change of a rule of the library** (`LibraryRun`'s permission check, `PermissionState.complete`), with its own task (library-37b below) and the specs it touches: SPEC-library (the permission check and the paused state) and SPEC-app-shell (the notice for the permission, state 1 of the card, which then lists four permissions, not five; `PermissionNotifier` names only the blocking ones). Its test: with only POST_NOTIFICATIONS missing a run hands songs over, and with it missing the card is not "Paused". |
| F5 | Set-aside songs read "queued", are not in `workLeft` and cause no follow-up | `SongQueue.kt:212-228`, `LibraryWorker.kt:298-303` | count them in `workLeft` (the successor delay bounds it) and in the card |
| F6 | "Work on songs now" on a network with a data limit: the lookups wait for one without, the alignment starts at once; the dialog does not say | `LibraryScheduler.kt:47-48`, `ManualSync.kt:81-82`, `SyncDialog.kt` | **Decided (owner, 2026-12-18, "4. ja, wenn man das explizit aktiviert"); in scope for release 8 (owner, 2026-12-22):** the manual run may use a network with a data limit only when the owner has switched that on explicitly (a setting, off by default; where the switch lives and its text are open question 7). With it off, the dialog says that the look-ups wait for a network without a data limit. |

## Claude's choices, for the owner

**Made while building library-35 (2026-12-22, not asked):** the holder is `ServiceDoors.shared` (`pipeline/ServiceDoors.kt`): the one `ServiceBreaker` and the one `LyricsLater` of the
job's factory, so every factory of the process (and the card and the details view, which read it) sees the same doors. "Closed until" is
`ServiceBreaker.closedForMs(service)`: the time left until the next probe is due (0 while a probe is on its way, null when the service would be
asked); `ServiceDoors.closed()` lists the closed services with the `safeReason` text and that time, and `songsWaitingForLyrics()` counts the songs
that wait for LRCLIB. The owner's "Look for suggestions" keeps its own breaker per tap (`LookupWiring`), as before: it is no part of the job's doors.

**Made while building pipeline-29 (2026-12-22, not asked):** the service's journal row has `outcome` "ended" (the loop returned; its `LoopEnd`
name is `stop`), "failed" (it threw) or "cancelled" (the service was destroyed); `stop` is `TIME_LIMIT` when the system's time limit ended it;
`done` is 0 (the loop does not count songs), no follow-up, no closed doors (the service has no breaker until library-35), the counts are the
job's (`songsLeftNow`). A hearing is published as `AligningNow` with `kind = HEARING`; the list's timing card and the song view's "aligning"
mark show the `ALIGNING` kind only until the status card (app-shell-80, 81) says "Listening for the genre" (so nothing visible changes yet), while the
places that ask whether the service is at work (the lookup claim, the clean-up, "Accept all") now see it busy while a song is heard.

**Made while building library-33 and library-34 (2026-12-22, not asked):** the journal's counts are null (not 0) for a group that could not be
read; its outcome for a run whose coroutine was cancelled is "cancelled" (a killed process still leaves no row); its "to align" count is the songs
waiting for alignment plus those with aligned lines to write, "to check" those to check; its "waiting for the app" count is the queue's songs in the
waiting state, without the per-song grant check of `SongsWaitingForTheApp` (the card's own count stays the notification's); the notification's
"Looking at which songs need work." is the string `progress_looking` (the card uses the same key); an I/O error that skipped a song before any
song was finished counts in x only when a later song ended well (else it is set aside and leaves the work); a manual run posts the notification
from its start even when it ends at once for a low charge.

**Made while building library-36 (2026-12-22, not asked):** the retry of F1 is asked by every run that ends plugged in, a manual one too (the
spec named no origin), and by the charging run itself as its own successor; "a service did not answer" is `failedAndDue` as `workLeft` has it
(a closed door with songs due, or lyrics waiting for LRCLIB), read at the end of the run by `LibraryWorkerFactory.failedNow`; a read of it that
throws says no (the next trigger asks again) and is logged. The 15 minutes' wait is the one of the successor (`enqueueWhenCharging(delayed = true)`;
a waiting run is kept). F5 counts the songs set aside in `workLeft` with the filter of `next` (`SongQueue.setAsideCount(includeBacklog)`); the card's
count of them is app-shell's. The table of the ways to end is in SPEC-library, "A retry also while plugged in".

**Made while building pipeline-30 (2026-12-22, not asked):** the service asks for the run of F2 (one run for the charger, 15 minutes later, `CHARGING`
in its journal row) after every end except `EMPTY` and the owner's Cancel (the button's action: `ownerCancelled`; a loop that ends `CANCELLED` for
another reason, the time limit or a destroyed service, does ask); that includes `UNPLUGGED` and `BATTERY_LOW`, which the spec did not name (no
other run waits for the charger for them), a loop that threw and a destroyed service. Work that cannot be counted is taken as work left; a run
that cannot be queued is logged. "Work left" is `serviceWorkLeft`: the count of the step after a run (to align, to hear) without its notice,
whatever the plug, the models and the battery setting say. F3's row is `outcome` "refused" of kind SERVICE, with the counts of the songs left and
no `stop`; it is written for both refusals (`AfterRun`'s start, the service's foreground entry), in a scope of its own off the main thread for the
second. The card's line is app-shell's: it shows only while the last SERVICE row says "refused" and the start is still refused.

Precedence as in 3 (the card is hidden when done: owner, 2026-12-18); the card says only what a source says (8), so there is no "next look" for a trigger-only phone; the journal keeps 100 rows
and no titles; "Work on songs now" is the one button of 5, 7 and 9; x counts a song "done" when the job is through with it, aligned or not; y is "what the run now knows" and may grow; the bar spans a stretch of runs, in memory, and starts again after a killed process; a pass of seconds (12) does not hide a run's bar.

## Testing Strategy

Every rule has at least one named test (the name is the test's intended name, written red first for the right reason):

| Rule | Test |
| --- | --- |
| 2, 3 order | `StatusResolverTest.eachPairOfStatesBothTrueTheEarlierWins` (one row per state, every pair of the order 1, 2, 3, 4, 12, 9, 5, 6, 7, 8, 13, 10, 11) |
| 1 (and F4) | `StatusResolverTest.pausedNeedsOneOfTheFourBlockingPermissions`; `LibraryRunTest.aMissingNotificationPermissionDoesNotStopTheRun`; `PermissionNotifierTest.theNoticeNamesOnlyTheBlockingOnes` |
| 2a x and y | `LibraryRunTest.xCountsDoneAndSkippedAndYIsWhatCanStillBeTaken` (set-aside songs, backlog with "existing songs" off, a gone file, a song that waits for a grant, a song that arrives meanwhile); `SongQueueTest.toHandOverUsesTheFilterOfNext` |
| 2b y unknown | `StatusResolverTest.beforeTheHandOverTheBarHasNoValue`; `StatusResolverTest.anUnreadableQueueGivesNoNumbers`; `StatusResolverTest.workInTheLocksPlaceIsNoWorking` |
| 2c stretch | `RunProgressTest.aContinuationKeepsXAndAnyOtherRunStartsAtZero`; `RunProgressTest.aKilledProcessStartsAtZero` (a fresh holder) |
| 2d gap | `StatusResolverTest.betweenTwoRunsTheLastNumbersShowWhileTheFollowUpWaitsToStart`; with no unmetered network state 6 |
| 12 notification | `LibraryRunTest.theNotificationComesAtTheStartOfARunWhoseSongsAllEndSkipped`; `LibraryRunTest.anUnpluggedRunThatOnlyQueuesPostsNoNotification`; `ProgressNotifierTest.theBarIsDeterminateWithATotalAndNotWithout` |
| 2f B8 | `ListStateBuilderTest.theEmptySentenceNamesOnlyTheBlockingPermissions` (battery and models notices present, notifications off alone gives "No songs") |
| 2g, 2h, 12, 13 (D4) | `GrantPassStateTest.noneYetGoingEndedAndTheResetAtTheComingToTheFront` (also: a pass cancelled at `onStop` resets); `StatusResolverTest.twelveHoldsWhileAPassGoesAndNotWhenAMediaManagementIsMissing`; `StatusResolverTest.thirteenShowsTheSongsTheSystemRefusedAndTheCountOfTheNotification` (the fake of the system gives each answer: no grant, a grant by now, a gone song, a throw); `StatusResolverTest.songsThatWaitForTheAppAreInNoOtherCount` |
| 4 unknown facts | `StatusResolverTest.everyUnknownFactInTurnGivesElevenNeverTen` (each fact: battery, WorkManager, connectivity, queue, count of waiting) |
| 5 reading | `StatusReadTest.buildingTheCardStartsNothing` (no job, no notification, no file, no row); the card is read again after `RunSignal`, a plug change and a network change |
| 6 triggers | `StatusTriggersTest.aJournalWriteAProgressUpdateAndAPassStateChangeEnqueueNoJobAndChangeNoStamp` |
| 7 one count | `WorkLeftTest.theCardTheDialogAndTheBatteryNoticeCountTheSame`; `StatusResolverTest.thirteenReadsTheNotificationsCount` |
| 8 future | `StatusResolverTest.nextLookIsOnlyAFutureTimeOfAnEnqueuedPeriodicJob` (past, absent, running, 59 seconds ahead gives "in about 1 minute") |
| 9, 10, 11 journal | `RunJournalTest.aRowForEachEndingOfTheWorker` (permission missing, queued only, handed over with each `StopReason`, thrown) and `...OfTheService` (each `LoopEnd`, thrown, time limit); `RunJournalTest.theHundredAndFirstRowRemovesTheOldest`; `RunJournalTest.aFailingWriteLeavesTheRunsResultAsItWas`; `RunJournalTest.noRowHoldsATitleOrAUri` (songs with recognisable names, the table searched); `RunJournalTest.aRunKilledBeforeItsEndLeavesNoRow`; `RunJournalTest.deleteUndoDataLeavesTheJournal` |
| 13 hearing | `AlignmentProgressTest.hearingPublishesItsKind`; `SyncDialogTest.theRunningLineNamesHearing` |
| 14 details | `StatusDetailsTest.everyStateOfTheFourJobsIsNamed` |
| 15 texts | `GermanStatusTextsTest.everyStringHasBothLanguagesAndTheUmlauts` (the table above, plurals one and other) |
| Compose and native graphics | the card in every state in English and German, at font scale 2.0, long titles and a long service name; the card above a notice; the bar with and without a value; the details view whole |
| F1, F2, F5, F6 | their own tables of the ways to end (written, put back, stopped, killed) in their tasks; `ManualSyncTest.withTheSwitchOffTheFollowUpWaitsForAnUnmeteredNetwork` and `...OnItMayUseAny` |

- **Background work in tests** (CLAUDE.md): every test that starts a run, the service, a pass or a view model's first build waits for its end (`GrantWork.idle`, the worker's result, no sleeping); the receivers and the once-a-minute tick run on the test's clock; a CI failure that goes away on the next run is read in its report first.
- **A fake of the system behaves as the system was seen to** (CLAUDE.md "Test inputs"): the WorkManager fake gives `ENQUEUED`, `RUNNING`, `BLOCKED`, absent and a throw; the connectivity fake gives null; the grant fake gives the answers of "Reads that decide".
- **Reads that decide:** the card only shows; nothing is deleted, restored or forgotten on the word of a read here, and so the tests above list the answers (empty, partly filled, throws), not more.
- **On the phone:** see Success Criteria; the screenshots are read before the owner is told.

## Boundaries

- **Always:** a line is shown only while its fact is known to be true; the card and the dialog count the same songs; a bar without a value when the total is not known.
- **Ask first:** an estimate of how long the work takes; a new notification; a new permission; anything the card does without a tap.
- **Never:** a card that starts, retries or changes work; a title, a URI or a raw error text in the journal; "done" on a guess; "0 of 0".

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green.
2. Pixel 9, unplugged, with songs queued: the card says "Waiting for the charger" and the number; plugged in, it says "Working on songs" within a minute and, after the run, "Everything is done" with the time of the last look.
3. Pixel 9 with Wi-Fi off and a job waiting: "Waiting for a network without a data limit"; with Wi-Fi back the card changes without a tap.
4. The progress notification shows from the start of a run on a library whose songs are all "nothing found".
5. With the lyrics models and the genre model, a run shows "Timing lyrics" and then "Listening for the genre" on the card.
6. With notifications switched off the app still works (F4), the card does not say "Paused" and the notice says so; with Network off the card says "Paused" and the notice's fix works; the details view names every state of the library's jobs.
7. The owner can say from the card alone, without logs, whether the app works, waits or is done.
8. With a backlog of several hundred songs (as the 729 of 2026-12-21) the bar runs from 0 to the total across the 5-minute runs without going back, and "x of y songs done" matches the notification.
9. On the Pixel 6 (GrapheneOS, which blocks background writes): with the app closed and a new song, the notification comes; opening the app shows "Getting write access" and then, once the song is written, no card about it; a song the system refuses shows "cannot be written to yet" with "Try again". The list's empty sentence with a missing permission names that permission only.

## Open questions for the owner

1. ~~Always show the card, or hide it (quiet) when everything is done?~~ **Answered:** the owner, 2026-12-18: "Ausblenden, wenn fertig." (hidden in state 10; see rules 1 and 4).
2. ~~Is "in about N minutes" for the next look enough, although a phone on a long check interval may wait a week?~~ **Answered:** the owner, 2026-12-18: "2. ja".
3. ~~F3 (the refused start of the foreground service).~~ F1, F2 and F5 (the follow-ups that are not queued today): the owner, 2026-12-18, "5. ja" (library-36); F4: "3 nur hinweis"; F6: "4. ja, wenn man das explizit aktiviert"; both in scope for release 8 (owner, 2026-12-22). F3: **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** **Yes: F3 is built** with the journal row and the card line "The system did not let the app start the timing.", in pipeline-30. The line shows only for the state that the journal's last row says and the system still refuses.
4. ~~May "Work on songs now" use a network with a data limit (F6)?~~ **Answered:** the owner, 2026-12-18: "4. ja, wenn man das explizit aktiviert" (see F6).
5. ~~Are 100 journal rows and "last 5 in the details" enough?~~ **Answered:** the owner, 2026-12-18: "6. ja" (the journal is not cleared by "Delete undo data", rule 11).
6. ~~Are the English texts right, and the German ones with them?~~ **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** **Yes to both as a block**, with the words of the word list (`docs/wording.md`) and the owner's exception "x of y songs done" (owner, 2026-12-22). He did not read the single sentences; he sees them in screenshots and may change them.
7. ~~Where does the switch "the manual run may use a network with a data limit" live?~~ **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** **In the settings** (owner, 2026-12-22, item h), in the section of "Also look for new songs every" (the other switch about when the app works), **off by default**, named "“Work on songs now” may use mobile data" / „Jetzt bearbeiten“ darf mobile Daten nutzen, with the sub-line "Off: lookups wait for a network without a data limit"; with it off the dialog gets the line "Lookups for lyrics, tags and covers wait for a network without a data limit; songs that wait for timing start at once."; with it on the manual run (and its follow-ups) use any network, nothing else changes (the automatic runs and the model download keep the unmetered rule).
8. ~~The state "songs wait for you to open the app" of SPEC-write-grants: where in the order, and the same count as the notification?~~ **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** **As this draft has it:** W1 is state 12, after 4 and before 9; W2 is state 13, after 8 and before 10; both read the notification's one count; the built card of the list is replaced by 13 and SPEC-write-grants 7's "Place" column is superseded (an edit of that spec comes with app-shell-92). The reasons are in 2h.

## Tasks (in dependency order)

The ids of library-33 to 37b, pipeline-29, 30 and app-shell-80 to 84b were reserved on 2026-12-18 in `tasks/plan-release-7.md`; the numbers between were taken meanwhile by the write grants (library-37 to 43, pipeline-31, 32, app-shell-85 to 99), so the reserved ones are kept and the new ones continue after the highest (app-shell-130, 131; the numbers 100 and 101 of the first draft were taken by `SPEC-standings.md`). All are in scope for release 8, and no task waits for an answer any more (owner, 2026-12-22): they are built in the order of `tasks/plan-release-8.md`, "The build of 2026-12-22" (phase 1 library-33, library-37b, library-34, pipeline-29, library-35; phase 4 the rest). The release's "what is new" entry and the paragraphs of SPEC-app-shell for the card come with the one closing task, app-shell-150.

| Task | Size | What | After |
| --- | --- | --- | --- |
| library-33 | S | `run_journal` table, its store (write, last n, bound 100, no titles), **database version 20** (19 → 20; the undo change record of `SPEC-changes-shown.md` is version 21 and is built after it), tests (9, 10, 11) | |
| library-37b | S | **Rule change (F4), in scope for release 8 (owner, 2026-12-22):** a missing notification permission no longer stops the run, a notice only: `LibraryRun`'s permission check, `PermissionState.complete` (and the list of the blocking requirements, one list for state 1 and 2f); touches SPEC-library and SPEC-app-shell (edit the specs first); tests for the paused states | |
| library-34 | M | `SongQueue.toHandOver`, `RunProgress` (phase, x, y, the stretch), the interface `Progress` with the two numbers, the notification at the start of the hand-over and after every song with a bar and the text "x of y songs done" (`notification_progress_text`, now with x and y), the journal row in the job's `finally` (2a to 2d, 9, 12) | 33 |
| pipeline-29 | S | Hearing kind in `AligningNow`, the service's journal row (`finally` at `AlignmentService.kt:96-108`), no second truth with the notification | 33 |
| library-35 | S | Process-wide holder of `ServiceBreaker` and `LyricsLater` with a "closed until" accessor (`LibraryWorkerFactory` builds them as private fields, `LibraryWorker.kt:152,154`, in the factory that `TiggidyWorkerFactory.kt` adds) | |
| app-shell-130 | S | The pass state of 2g (none yet, going, ended with n), its reset at the app's coming to the front and at `onStop`, tests (replaces the null of `GrantPassOutcome`) | |
| app-shell-131 | S | The empty list's sentence of 2f (B8), German and English; the shared list of the blocking requirements | library-37b |
| app-shell-80 | M | **First slice:** facts (plug, network, WorkManager state, run lock, journal, work-left summary `WorkLeft` shared with the dialog and the notice) and the resolver with states 1, 2 (with its bar), 3, 5, 6, 10, 11, the card, the refresh (5), texts EN and DE of those states; answers the owner's question on the phone (charger, network, working, last run, x of y) | 34, 37b |
| app-shell-81 | M | States 4, 7, 8, 9, the button, the dialog's "running" line for hearing, texts EN and DE | 80, pipeline-29, library-35 |
| app-shell-92 | S | States 12 and 13 (D4: W1, W2) in the resolver, the card replaces `GrantsLeftNotice`; the edit of SPEC-write-grants 7's "Place" column | 80, 130 |
| app-shell-82 | M | Settings: "What the app is doing" (14) | 80, 81, 92 |
| app-shell-84 | S | F4's text (the changed notice) | 37b |
| app-shell-84b | S | F6's switch (off by default) and the dialog line with it off (owner, 2026-12-18; in scope since 2026-12-22); in the settings, in the section of "Also look for new songs every", off by default; the dialog line with it off (question 7, answered) | |
| app-shell-83 | S | Native-graphics tests of the card in every state, German and English at font scale 2.0 (the strings themselves come with the tasks above) | 80 to 82, 92 |
| app-shell-93 | S | German strings and native-graphics tests of 12 and 13 (open in the plan of release 7; the German of this table) | 92 |
| library-36 | S | F1, F5 (follow-ups with a delay), each with its table of ways to end (owner, 2026-12-18, "5. ja"); F2 is pipeline-30 | 33 |
| pipeline-30 | S | F2 (follow-up after the service) and F3 (journal and card line; question 3, answered yes) | 33, app-shell-81 |

Order of the build (plan, 2026-12-22): library-33, library-37b, library-34, pipeline-29, library-35 first; then, after phases 2 and 3 (app-shell-122 is built before app-shell-100 and 101), app-shell-130, 131, 80, 81, 92, 82, 84, 84b, 83, 93, library-36, pipeline-30. The first slice, app-shell-80 after library-33, library-37b and library-34, is releasable by itself; app-shell-92 completes D4 and should ship in the same release.

## Not verified in the code on 2026-12-22

- Whether WorkManager's `WorkInfo` says that a job's constraints are unmet (the card infers "waits for a network" from `ENQUEUED` plus a missing unmetered network, 6 and 2d), and whether `nextScheduleTimeMillis` is filled for the periodic job on the WorkManager version used.
- The cost of `SongsWaitingForTheApp.count()` on 10 000 songs (SPEC-write-grants says "not measured"); and the cost of `SongQueue.toHandOver` after every song (one `COUNT` query; assumed small).
- That a process stays alive between a run and its continuation (2c); if WorkManager often starts the continuation in a new process, the bar restarts at 0 and the stretch must be kept in a table or preferences file (a decision for library-34, to be measured on the phone).
- The text of `list_grants_left_title` (plural) in both languages, which this table repeats from SPEC-write-grants 7 and not from `strings.xml` line 177.
- That the `SetupStep` of notifications (`Requirements.kt`) can be told from the blocking steps without a new field (it has `requirement = POST_NOTIFICATIONS`; the shared list of the blocking ones is new).
- Phone behaviour of 12 (how short the moment is on a cold start with 1000 songs) and of the notification's bar on GrapheneOS: phone steps.
