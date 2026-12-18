# Delta spec: status — what the app is doing, and what it waits for

Status: DRAFT of 2026-12-18, not yet confirmed by the owner. Intent: the owner's wish, quoted as he said it: "Woher sehe ich, wie weit die App mit der
Analyse ist? ... Es sollte irgendwo eine sinnvolle Info geben, wie der Zustand ist. Ob sie wartet oder irgendwas" (owner, 2026-12-18, after installing on a Pixel 9). Release 7 (or later: the owner decides, see the faults below). Since "Release 7 fix" (owner, 2026-12-18) this spec is for release 8 and stays an unconfirmed DRAFT (Claude's reading); the owner answered several of its open questions on 2026-12-18 (marked below, quotes are his).

The setup step for the bar (which items the app checks) is `SPEC-setup-bar.md` and not part of this spec.

Changes the shipped modules `app-shell` (list, settings), `library` (a journal of runs, the progress notification) and `pipeline` (the hearing's progress, the
service's journal row). What does not change: what is looked up, heard, aligned and checked; the charger, network and battery rules; the scope; every write.
This spec only shows and records; it starts no work and writes no file. The faults it found (below) are separate and the owner decides on each.

## What changes

### The status card

1. **One card at the top of the list** (above the notices' fixes, below the top bar), present whenever the index holds at least one song, in every state **except 10, "Done"**, where it is hidden (owner, 2026-12-18, to open question 1: "Ausblenden, wenn fertig."; rule 4 keeps it hidden only when "done" is known). It has a title, one sentence, and at most one button. The first matching state of the table below wins.
2. **The states** (the first match wins, evaluated in the order 1, 2, 3, 4, 9, 5, 6, 7, 8, 10, 11; the numbers are names; `%1$s` and `%2$d` are filled in; the German strings follow with the English ones, as for all texts):

   | # | State, and when it holds | Title / sentence (English) | Button | Source of truth | New? |
   | --- | --- | --- | --- | --- | --- |
   | 1 | **Paused:** a notice with a requirement is shown (the five permissions, Network included: they stop every run, `LibraryRun.kt:88-89`, `PermissionState.complete`) | "Paused" / "Until everything above is allowed, the app does no work at all, not even looking for new songs." | none (the notices have theirs) | `ListState.notices` with `step.requirement != null` (as `ListStateBuilder.emptyReason`) | no |
   | 2 | **Working:** a run of the job holds the lock | "Working on songs" / "Looking up lyrics, tags and covers: %1$d done, %2$d left." | none | `LibraryRun.isRunning()`; counts from the run's progress | flow and counts new |
   | 3 | **Aligning:** the service has a song | "Aligning lyrics" / "Song %1$d of %2$d: %3$s." | Cancel (as today) | `AlignmentProgress.now` | no |
   | 4 | **Listening:** the service hears a song for its genre | "Listening for the genre" / "Song %1$d of %2$d: %3$s." | Cancel | `AlignmentProgress.now` with a kind (today `PublishingNotice.hearing` sets null, `AlignmentProgress.kt:45`) | kind new |
   | 5 | **Waiting for the charger:** unplugged, work is left, nothing runs | "Waiting for the charger" / "%1$d songs wait. Lookups, alignment, BPM and the quality check are done only while the phone charges." | "Synchronise now" (opens today's dialog) | `readPluggedIn` (`Power.kt:13`); work left: a summary of `PipelineMemory.toAlign`, `tempoDue`, `qualityDue`, `genreMoodDue`, `SongQueue.queuedCount` minus set-aside, as `LibraryWorkerFactory.workLeft` counts | summary new |
   | 6 | **Waiting for a network without a data limit:** a job of the library is `ENQUEUED` and no unmetered network is there (alone, or with 5: "Waiting for the charger and a network without a data limit") | "Waiting for a network without a data limit" / "%1$d songs wait. The app goes on when Wi-Fi is there." | none | `WorkManager.getWorkInfosForUniqueWork` of `library-trigger`, `library-follow-up`, `library-charging`, `library-periodic`; `ConnectivityManager` (`NET_CAPABILITY_NOT_METERED`) | both new |
   | 7 | **A service did not answer:** a door is closed, or songs wait for LRCLIB, and songs are due for it | "%1$s did not answer" / "%2$d songs wait for it. The app asks again at its next look, %3$s." (%3$s: "in about 12 minutes" when the periodic job's next time is known, "when the phone charges" when unplugged, else "when a new song comes or you tap Synchronise now") | "Synchronise now" | `ServiceBreaker.reasonClosed`, `LyricsLater`; a closed door's reason is only what `safeReason` built | holder and accessor new |
   | 8 | **Waiting for the owner:** manual mode, songs have suggestions | "Waiting for your answer" / "%1$d songs have suggestions." | "Look through" (as today) | `ListState.offersSuggestions`, `suggestionSongs` | no (the card of suggestions stays; this line is its summary when nothing is running) |
   | 9 | **Stopped at low battery:** the last service run ended `BATTERY_LOW`, the phone is still unplugged and the charge still at or under 20 % | "Stopped at %1$d %% battery" / "%2$d songs still wait. Plug the phone in or start again." | "Synchronise now" | the journal's last service row; `readLowWithoutCharger` (`Battery.kt:41`) | journal new |
   | 10 | **Done:** nothing above holds, the work-left summary was read and is zero, no run is going | "Everything is done" / "Last looked at 14:05. Next look in about 11 minutes." | none | the journal's last job row (time); `WorkInfo.nextScheduleTimeMillis` of `library-periodic` | journal new |
   | 11 | **Cannot be read:** a fact the table needs cannot be read (see 4) | "Cannot tell what the app is doing" / "Look at What the app is doing in the settings." | none | the resolver | new |

   Text of 10 without a journal row: "The app has not looked yet." Without a known next time the second sentence is left out; "Last looked" is never replaced by a guess.
3. **Order matters and is tested:** 1 before everything (a paused app does nothing, whatever else is true); 2, 3, 4 before the waits (what happens now beats what waits);
   9 before 5 (an unplugged phone at the floor would else show 5 and never 9); 5 and 6 before 7; 7 before 8; 8 before 10. States 2 to 4 are shown only while they are true now, never from a journal row.
4. **The card is hidden in state 10 only when "done" is known** (owner, 2026-12-18, "Ausblenden, wenn fertig."): with unknown facts state 11 still shows, and the details view in the settings still says when the app last looked (14). **The card never claims work that is not happening.** Every fact is read as known or unknown (`Known<T>`: the battery status is missing, the WorkManager query
   throws, the connectivity service answers null). A state whose condition needs an unknown fact does not hold; if none holds because of unknown facts, state 11
   shows, never 10. "Everything is done" needs: no notice with a requirement, no run, work-left summary read and zero, no closed door with songs due.
   "Working" and "Aligning" are shown only while the lock or the service's progress says so; a run killed by the system leaves no row, and the card falls back by the
   next reading (the lock is gone with the process).
5. **When it is read:** when the list is built (as today), after `RunSignal`, when the plug state or the connectivity changes (a receiver and a network callback
   that live while the list is open), and once a minute while the list is open and at the front (for "in about N minutes"). It is read-only: building the card
   starts no job, enqueues nothing, posts no notification, writes no file and no row.
6. **Triggers** (CLAUDE.md): who can change what the card shows, and what it does about it.
   - The owner: plugs or unplugs, switches Wi-Fi, grants a permission, taps Synchronise now, Cancel, changes the check interval, the mode, the bar. The card follows by 5.
   - The system: Doze, a killed process, a network that goes, a job that is delayed. The card follows by 5 and never by a guess.
   - The app itself: a run ends and writes the journal row (7), the service starts or ends. These change the card, and nothing else: the journal write is not a
     change of the media index (it is a table of the queue database), so it starts no trigger job; its test shows that after a journal write no job is enqueued.
7. **The numbers are the card's, not a second truth:** "%1$d songs wait" in 5 and 6 are the same count as the Synchronise-now dialog's and the battery notice's
   (one function, `WorkLeft`), so the three cannot disagree.
8. **What the card may say about the future:** only what a source says. "In about N minutes" is the periodic job's next time (`library-periodic`, `ENQUEUED`) rounded
   up to whole minutes; with the job `RUNNING`, absent or the time in the past nothing is said. The card never says when the charger "will" come.

### The run journal

9. **A table `run_journal`** in the queue database (a version step; no existing table changes). One row for each run of the job and each run of the service, written in
   the `finally` of `LibraryWorker.doWork` (`LibraryWorker.kt:72-84`) and of the service's launch (`AlignmentService.kt:96-107`): `kind` (job, service), `started` and
   `ended` (wall-clock milliseconds), `manual`, `outcome` (`RunOutcome` name, or "failed" when the run threw), `stop` (`StopReason` or `LoopEnd` name), `done`, counts of
   songs left (queued, waiting for alignment, to check, tempo, quality, genre and mood due, set aside), `followUp` (none, follow-up, charging) and `whyNot` when none was queued
   (plugged, nothing left, manual, permission missing, run failed), the services whose door was closed at the end (names only).
10. **No song, title, artist, URI or text** goes into a row, nor a reason beyond `safeReason` (the rule of the breaker's log). Only the last 100 rows are kept; the
   write that adds one deletes the older ones in one transaction. A journal that cannot be written is logged and never fails or delays a run; the card then shows
   "Last looked" from the rows it has, and a failure to read the journal is an unknown fact (4).
11. **The journal is no memory of a file** (CLAUDE.md "Memories"): it is kept per run, not per stamp, and nothing is moved along by any write path. It is dropped on
   purpose only by the limit of 100 (and by uninstalling), not by "Delete undo data". A killed process leaves no row for its run.

### A running job is seen from its start

12. **The progress notification** (`ProgressNotifier`, id 1) and state 2 appear when the run has passed the permission check and may hand songs over
   (`LibraryRun.kt:96-99`), with "0 done, N left"; today the first `update` comes only after a finished song (`LibraryRun.kt:103-106`, `:160-163`), so a run that
   ends every song as `SKIPPED` shows nothing. It is cleared as today in the `finally` (`:108-110`). An unplugged run that only updates the queue shows nothing (it
   is short and hands nothing over).
13. **The hearing has a card:** `AligningNow` gets a kind (aligning, hearing); the list's card and the dialog's "running" line (`SyncDialog.kt:39,61-62`) use it.

### The details view

14. **Settings, a section "What the app is doing"** (read-only; read when it opens and every second while open, as the models' rows are): the phone (plugged in or
   not; charge; battery setting "Unrestricted" yes or no; network: none, with a data limit, without; GrapheneOS Network permission), the four library jobs
   (`library-trigger`, `library-periodic` with its interval and next time, `library-follow-up`, `library-charging`) each with its WorkManager state and, for the
   two one-time ones, whether it is waiting for the charger or the network (from the same facts as 6; "unknown" when not readable), the service (running or not), the last
   5 journal rows (time, job or service, what it ended with, counts, follow-up or why none), the counts of the work-left summary, the services' doors (`Service.label`:
   open, probing, or closed with the reason), and the models' states.
### What the texts are

15. **English and German** in string resources, with the plain style of `notice_*` and `sync_*`; the English strings above are the draft, the German strings follow
   when the owner has confirmed these. No jargon: not "job", "service", "door", "constraint" or "WorkManager" on the card; the details view may say "service" (a
   named outside service) but not the library's internals; no ids, no URIs.

## Faults found while writing this

The status does not mend these; each shows up on the card as it is. The owner decides which go into release 7 (proposed mend in one line each; sizes in the tasks).

| # | Fault | Where | Proposed mend |
| --- | --- | --- | --- |
| F1 | A run that ends plugged in while a service did not answer queues no follow-up; the retry waits for the next trigger or periodic run (up to a week) | `LibraryWorker.kt:92` | queue the charging job with its 15 minutes' delay also when plugged in and a door is closed with songs due (bounded: only while a door is closed) |
| F2 | The service ends plugged in with work left (Cancel, time limit, model problem, no write access) and queues nothing | `AlignmentService.kt:96-107`, `:180-184` | enqueue a follow-up with a delay, except after Cancel, which stays until the next run (to say on the card) |
| F3 | A refused start of the foreground service is only logged | `AfterRun.kt:37-39`, `AlignmentService.kt:71-76` | write it into the journal and give the card the line "The system did not let the app start the alignment." |
| F4 | Notifications off stops every run, but its notice says only "The app cannot tell you what it is doing" | `Permissions.kt` (`PermissionState.missing`), `LibraryRun.kt:88-89`, `notice_notifications_text` | **Decided (owner, 2026-12-18, "3 nur hinweis"):** a missing notification permission no longer stops the run; a notice only. This is a **change of a rule of the library** (`LibraryRun`'s permission check, `PermissionState.complete`), with its own task (library-37b below) and the specs it touches: SPEC-library (the permission check and the paused state) and SPEC-app-shell (the notice for the permission, state 1 of the card, which then lists four permissions, not five). Not built now. |
| F5 | Set-aside songs read "queued", are not in `workLeft` and cause no follow-up | `SongQueue.kt:156-170`, `LibraryWorker.kt:281-286` | count them in `workLeft` (the successor delay bounds it) and in the card |
| F6 | "Synchronise now" on a network with a data limit: the lookups wait for one without, the alignment starts at once; the dialog does not say | `LibraryScheduler.kt:48`, `ManualSync.kt:65-67`, `SyncDialog.kt` | **Decided (owner, 2026-12-18, "4. ja, wenn man das explizit aktiviert"):** the manual run may use a network with a data limit only when the owner has switched that on explicitly (a setting, off by default; where the switch lives and its text are a new open question, 7). With it off, the dialog says that the look-ups wait for a network without a data limit. |

## Claude's choices, for the owner

Precedence as in 3 (the card is hidden when done: owner, 2026-12-18); the card says only what a source says (8), so there is no "next look" for a trigger-only phone; the journal keeps 100 rows
and no titles; "Synchronise now" is the one button of 5, 7 and 9.

## Testing Strategy

- **State (no Compose)** for the resolver: one row per state of the table with its facts; the order (each pair of 3: both true, the earlier wins); every fact unknown in turn
  (the card is 11, never 10); unplugged and plugged; the charge exactly 20 and 21 %; a closed door and an open one; the periodic time in the past, absent, and 59 seconds ahead
  ("in about 1 minute"); the same count in the card, the dialog and the battery notice.
- **Journal:** a row for each ending of the worker (permission missing, queued only, handed over with each `StopReason`, thrown) and of the service (each `LoopEnd`, thrown, time
  limit); the 101st row removes the oldest; a failing write leaves the run's result as it was; no row holds a title or a URI (a test feeds songs with recognisable names and searches
  the table); a run killed before its end leaves no row.
- **Triggers:** building the card, reading the details and writing the journal enqueue no job, post no notification, change no media stamp.
- **Library:** the notification comes at the start of a run whose songs all end `SKIPPED`; none for an unplugged run that only queues.
- **Background work in tests** (CLAUDE.md): every test that starts a run, the service or a view model's first build waits for its end (no sleeping); the receivers and the
  once-a-minute tick run on the test's clock.
- **Compose and native graphics:** the card in every state in English and German, at font scale 2.0, long titles and a long service name; the card above a notice; the details view whole.
- **On the phone:** see below; the screenshots are read before the owner is told.

## Boundaries

- **Always:** a line is shown only while its fact is known to be true; the card and the dialog count the same songs.
- **Ask first:** an estimate of how long the work takes; a new notification; a new permission; anything the card does without a tap.
- **Never:** a card that starts, retries or changes work; a title, a URI or a raw error text in the journal; "done" on a guess.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green.
2. Pixel 9, unplugged, with songs queued: the card says "Waiting for the charger" and the number; plugged in, it says "Working on songs" within a minute and, after the run, "Everything is done" with the time of the last look.
3. Pixel 9 with Wi-Fi off and a job waiting: "Waiting for a network without a data limit"; with Wi-Fi back the card changes without a tap.
4. The progress notification shows from the start of a run on a library whose songs are all "nothing found".
5. With the lyrics models and the genre model, a run shows "Aligning lyrics" and then "Listening for the genre" on the card.
6. With notifications switched off the card says "Paused" and the notice's fix works; the details view names every state of the library's jobs.
7. The owner can say from the card alone, without logs, whether the app works, waits or is done.

## Open questions for the owner

1. ~~Always show the card, or hide it (quiet) when everything is done?~~ **Answered:** the owner, 2026-12-18: "Ausblenden, wenn fertig." (hidden in state 10; see rules 1 and 4).
2. ~~Is "in about N minutes" for the next look enough, although a phone on a long check interval may wait a week?~~ **Answered:** the owner, 2026-12-18: "2. ja".
3. ~~Which of F1 to F6 go into release 7, and may F4 stop notifications from gating the run?~~ **Answered in two halves.** F1, F2 and F5 (the follow-ups that are not queued today): the owner, 2026-12-18: "5. ja" (Claude proposes: early in release 8). F4: the owner, 2026-12-18: "3 nur hinweis" (a notice only; a rule change of the library, see F4). F3 stays open.
4. ~~May "Synchronise now" use a network with a data limit (F6)?~~ **Answered:** the owner, 2026-12-18: "4. ja, wenn man das explizit aktiviert" (see F6).
5. ~~Are 100 journal rows and "last 5 in the details" enough?~~ **Answered:** the owner, 2026-12-18: "6. ja" (the journal is not cleared by "Delete undo data", rule 11).
6. Are the English texts right; German follows. **Open.**
7. **New, open:** where does the switch "the manual run may use a network with a data limit" live (settings section, text, default off), and what does the dialog say with it off?
8. **New, open:** the state "songs wait for you to open the app" of SPEC-write-grants (W1, W2 and the count of `SongsWaitingForTheApp`) is not in the table of rule 2 yet: where in the order does it go, and does it show the same count as the notification?

## Tasks (in dependency order; numbers continue release 7's: app-shell-79, library-32, pipeline-28 were the last)

| Task | Size | What | After |
| --- | --- | --- | --- |
| library-33 | S | `run_journal` table, its store (write, last n, bound 100, no titles), version step, tests (9, 10, 11) | |
| library-34 | S | Journal row in the job's `finally`, progress notification at run start, and the run's progress (done, left) as a flow for state 2 (12, 9 for the job) | 33 |
| app-shell-80 | M | **First slice:** facts (plug, network, WorkManager state, run lock, journal, work-left summary `WorkLeft` shared with the dialog and the notice) and the resolver with states 1, 2, 3, 5, 6, 10, 11, the card, the refresh (5), texts EN; answers the owner's question on the phone (charger, network, working, last run) | 34 |
| pipeline-29 | S | Hearing kind in `AligningNow`, the service's journal row (`finally` at `AlignmentService.kt:96-107`), no second truth with the notification | 33 |
| library-35 | S | Process-wide holder of `ServiceBreaker` and `LyricsLater` with a "closed until" accessor (the factory is built in `TiggidyApp.kt:23` and the fields are private) | |
| app-shell-81 | M | States 4, 7, 8, 9, the button, the dialog's "running" line for hearing, texts EN | 80, pipeline-29, library-35 |
| app-shell-82 | M | Settings: "What the app is doing" (14) | 80, 81 |
| app-shell-83 | S | German strings for all of it (15), native-graphics tests | 80 to 82, owner's texts |
| app-shell-84 | S | F4's text and F6's dialog line (only if the owner says so) | |
| library-36 | S | F1, F5 (follow-ups with a delay), each with its table of ways to end (owner, 2026-12-18, "5. ja"; early in release 8) | 33 |
| library-37b | S | **Rule change (F4):** a missing notification permission no longer stops the run, a notice only: `LibraryRun`'s permission check, `PermissionState.complete`; touches SPEC-library and SPEC-app-shell; tests for the paused states. Not built. | |
| app-shell-84b | S | F6's switch (off by default) and the dialog line with it off (owner, 2026-12-18); place and text are open question 7 | |
| pipeline-30 | S | F2, F3 (follow-up after the service, journal and card line) | 33, app-shell-81 |

The first slice, app-shell-80 after library-33 and library-34, is releasable by itself; the rest can follow in release 7 or 8 as the owner decides.
