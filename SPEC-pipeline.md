# Spec: pipeline — V1

Status: approved by the owner on 2026-11-30 (decisions 1–4: option a; decision 5: the texts as
proposed). Drafted on 2026-11-29 while the owner was away. Built and checked on the Pixel 6 (2026-12-02 and 2026-12-03; `tasks/todo.md`).

Module `pipeline` from `CAPABILITY-MAP.md`. Depends on `tags`, `lyrics`, `library`, `identify`,
`cover` and `tempo` (and on `models` for the files). The rules that decide what happens to a song are pure and live in Rust;
the orchestration (the job, the foreground service, the queue, the notification) is Kotlin, because
those are Android's.

## Objective

`pipeline` is what turns the parts into "a song the owner downloads gets synchronised lyrics without
the owner doing anything". For each song `library` hands over, it decides what is missing, gets the
lyrics (LRCLIB, or its own alignment), has `library` write them, and remembers what it did, so a
song is not worked on twice and a song without lyrics is asked about again later, not at every run.

### What the spikes say

- **Where the heavy work can run** (`spikes/fgs-speed/RESULTS.md`, 2026-11-29): a background job
  runs on the four small cores; aligning a 4-minute song there takes about 23 minutes and cannot
  finish within JobScheduler's 10 minutes per run (the alignment cannot resume inside a song). A
  `mediaProcessing` foreground service started from the job is allowed **only when battery
  optimisation is off for the app**; it then runs on CPUs 0–5, about 12 minutes for a 4-minute song,
  with no 10-minute limit (6 hours per 24 hours for all its services), and shows a notification.
- **Background write works** (`spikes/background-write/RESULTS.md`): tags and `.lrc` are written
  from the background without a dialog.

### What it provides

```kotlin
/** library's SongSink, implemented by pipeline (SPEC-library). */
class Pipeline(…) : SongSink { override suspend fun process(song: Song): SinkResult }
```

```rust
/// The pure decision for one song, given what is known about it (tested in Rust, exported).
pub fn next_step(facts: SongFacts) -> Step;
pub struct SongFacts { done: bool, own_plain: Option<String>, can_ask: bool,
                       lookup: Option<Found>, memory: Memory, today: i64 }
pub enum Memory { New, NoLyrics { misses: u32, last_day: i64 }, Waiting { text: String }, Failed }
pub enum Step { AlreadyDone, Lookup, Write { lines: Vec<TimedLine> }, WriteInstrumental,
                Align { text: String }, NothingFound { ask_again_in_days: Option<u32> },
                Skip { reason: String } }
```

`SongFacts` holds whether `tags`' `lyrics_done` holds for the song's tags, the song's own plain
lyrics, whether title and artist allow a lookup, the LRCLIB answer if one was
asked in this run, what the memory holds for the file as it is now, and today (days since
1970-01-01). Whether the models are ready is not a fact of the song: `Align` is the step either
way, and the job marks the song as waiting (pipeline-1, 2026-11-30).

### Rules

- **Already done:** `tags`' `lyrics_done` (embedded synced lyrics or the instrumental marker) →
  `DONE` without a request for lyrics (tags and cover may still be asked for, SPEC-identify). The `.lrc` next to the song is not read (pipeline-3, 2026-11-30):
  another app's `.lrc` is invisible to this app (library-9), and its own exists only next to tags
  it wrote.
- **Order of sources** (SPEC-lyrics): LRCLIB synced → write (without credits and adverts,
  SPEC-lyrics-cleanup 8); LRCLIB instrumental → write the
  marker; the song's own plain lyrics → align; LRCLIB plain → align. LRCLIB is asked once per song
  and run (one lookup: `/api/get`, `/api/search`, and, from release 7, up to two `/api/search` with one artist name when the whole
  tag brought no synced lyrics, SPEC-lyrics-artist-fallback); its answer is kept with the song for the alignment step. A remembered
  miss (decision 4) is not asked earlier because of that.
- **One item asked again for the way back** (pipeline-52, release 8, SPEC-standings 11): `AskAgain.forItem(uri, stamp, item)` forgets, for that stamp only, what a miss would hold back from the
  next run's suggestion of that one item: an identity not found or unsure (name; for album, year and track number also one from before release 7), "no cover found", "lyrics not found", a genre
  asked for in vain. A found value, a failure, a taken-back song and the memories of other items and stamps stay; mood and tempo have nothing to forget. It runs inside the transaction of the way back.
- **A song without a title or an artist** (pipeline-21; owner, 2026-12-08) is recognised first
  (SPEC-identify), and the lyrics are then looked up with the title, artist and album the same
  write gives the file; lyrics, tags and cover stay one write. Until then the lookup came first,
  could not ask, and counted as "nothing found" for 7 days. What an earlier run remembered as
  nothing found does not hold here: LRCLIB was never asked. A song that is not recognised, or
  whose title or artist is off the bar, stays as it was: nothing found. With both tags in the file
  the order is as before: lyrics, then recognition, then the cover.
- **Writing:** synced lines as `tags`' `write_synced_lyrics` (lyrics field, `SYLT` for MP3) and the
  `.lrc` next to the song, in one `library.write` batch per song; aligned lyrics the same way, lines
  without a timestamp included as plain text (decision 3). As built until release 4, such a line is in the `.lrc` only:
  the lyrics field and `SYLT` leave it out. From release 5 the lyrics field has it too (SPEC-untimed-lines, tags-21, 2026-12-09).
- **Lookups and alignment apart:** a lookup is quick (under a second) and runs in the job for every
  queued song; alignment runs only in the foreground service (decision 1). A song that needs
  alignment goes back to `library` as `SKIPPED` (so it does not stop the run for the songs behind
  it) and is marked in the memory as waiting, with its text.
- **Memory** (a table next to `library`'s queue, keyed by URI and the file's stamp): per song the last
  outcome (`no_lyrics`, `waiting`, `waiting_other` (release 14, SPEC-lyrics-wider-search 6), `check`, `failed`, `trying`, `taken_back`) and its date, and the LRCLIB text when it is
  waiting for alignment. A changed file (new stamp) starts over. The row also holds `later_failures` and `later_day` (release 8,
  SPEC-lyrics-artist-fallback 9): on how many different days, at most one lookup a day, in a row, a lookup ended `TryLater` only
  because a further request failed; the third such day keeps the whole tag's result. A new title or artist of the owner starts it over.
- **Without the battery setting** (decision 2): the job still does the lookups and writes synced
  lyrics; songs that need alignment wait, and the notice "Battery setting needed to align <n>
  songs" says which setting is missing.
- **Nothing found** (`NotFound`, `NoQuery` without own plain text): the song is `SKIPPED` and asked
  again after 7 days, then after 30 days, then not any more (decision 4); it stays open, and
  `app-shell` can offer a manual retry. A song whose memory says nothing is due (the day to ask
  again is not here, or the file failed) stays skipped at the start of the next run and is no work
  for it (SPEC-status F10; before 2026-12-23 it was taken, ended at once and counted). A song that failed, or whose write the owner took back, is left alone even when tags, cover or names are due (SPEC-status F15): the pipeline reads it for the damage check only.
- **No network, or one the lookups may not use** (since release 13, `SPEC-work-offline.md`): it is neither a service that does not answer nor a reason to end the run. The song is worked on without the lookups and waits for them.
- **A service that does not answer** (found on the phone 2026-12-16 in releases 6 and 7; owner: to be
  fixed; replaces what release 3's review and pipeline-15 had: `TryLater` ended the run with nothing of
  the song written, lyrics included, and the song at the front waited out 135 s of MusicBrainz's 503 per
  request, up to 15 minutes for three songs in a row): a passing failure of one outside service (LRCLIB,
  MusicBrainz, AcoustID, the Cover Art Archive: a 503 after its waits, a 429, a timeout, no network) costs a
  song only what depends on that service.
  - **What depends on what:** the cover on `identify` (it is looked for by the release identify found;
    without its answer it is left as it is); the lyrics of a song without a title or an artist on
    `identify` (nothing is asked and nothing is remembered as not found); the genre on MusicBrainz and the
    identity. Lyrics, BPM, mood, the cleaned names, a genre found before and the basic tags are found and
    written in the same run, and so is a cover when only the archive failed. LRCLIB's failure does not
    stop the tags, the cover or the BPM either.
  - **What is missing stays due, nothing is remembered for it:** no "not found" for lyrics, identity or
    cover, so the song is due again in the next run, which asks only for what is missing (its lyrics are
    done, its BPM is measured and written, nothing of that is asked or done twice). The song is
    `SKIPPED` when nothing was written, else as after any write. A song with something still due is not
    worked on again in the run it was in, and its own write does not start a run (SPEC-library, "A done
    song with more to do" is the only way back).
  - **One write, then a second:** what is found goes in the song's one write of this run (SPEC-cover 8)
    with its one undo step; what was missing and is found by a later run is a second write and a second
    undo step of the song. In the manual mode the first finds are kept as suggestions (SPEC-suggestions 5),
    and later finds join them; an item that waits as a suggestion is not asked for again.
  - **The doors (`ServiceBreaker`, 2026-12-16, review of the first fix):** one per service (LRCLIB, MusicBrainz's
    recording search, AcoustID, the Cover Art Archive, and MusicBrainz's genre lookups, a door of their own so
    that a lookup that is tried once does not close `identify`'s; all requests still share MusicBrainz's one per
    second). The job's requests only; what the owner asks for in the song view goes its own way.
    - **Closes at once** for a condition of the service itself: a 429, a 503 that outlasted MusicBrainz's waits,
      a rate limit it names (LRCLIB's `Retry-After`).
    - **Closes after three in a row** for a timeout, a dropped connection, a 408 or another 5xx of that service.
      Any proper answer, "not found" too, sets the count to zero.
    - **Never counted:** an answer that cannot be used for one query (parse error), a 4xx for one query, an
      error of one item (one release at the archive, too many redirects, a redirect to no `https` address), a cancelled job (also as an
      `IOException`: the thread's flag, "interrupted", "canceled"), and no network at all (below).
    - **Half open:** 10 minutes after it closed (longer when the service said so: `Retry-After` up to an hour,
      read from the reason), the next song that needs the service makes ONE probe request, without the long waits
      of a 503; success opens the door, failure closes it for another 10 minutes. A new run (not a
      continuation) lets one probe through at once. Continuations keep the doors as they are. The clock is
      injected (tests move it).
    - **Where it is reset:** `GenreMoodStep.newRun()`, which `LibraryRun` calls at the start of every run
      that is not a continuation (`ServiceBreaker.reset()`: a closed door becomes half open; the counts go);
      `ServiceBreakerTest`, `GenreMoodStepTest` and `LibraryRunTest` run it.
    - **The log names the service and the status** ("MusicBrainz: HTTP 503"), never a key, a URL, a title,
      an artist: the reason is built by `ServiceBreaker.safeReason` from what is known (a status, a
      `Retry-After`, a kind of network failure) and a client's text is never copied (a test feeds URLs, hosts
      and names).
    - **No network at all** (no host found, no route) is not a failure of a service: it opens no door and is
      not counted. The run treats it as before: a song for which nothing could be written is `NOT_READY`
      (it stays queued; the run ends when no song of the run was finished, three in a row after one:
      SPEC-library); a song for which something was written is written as any other and is due again.
    - **AcoustID down:** with the owner's key a song is not searched by text when AcoustID cannot be asked:
      `identify` answers `TryLater` (a wrong name is worse than a late one), and while the door is closed the
      song's fingerprint is not even decoded (`Identifier.wantsFingerprint`, `acoustIdDown`).
  - **Waiting is bounded:** MusicBrainz's refusal (503) is asked again after 5, 10, 20, 40 and 60 s as before
    (owner, 2026-12-08), now within 135 s together and not before its `Retry-After`: one that does not fit
    ends the asking at once (the reason then carries it: "HTTP 503 (Retry-After 600 s)"). A 503 closes the door
    at once, so that costs a night with the service down at most: 135 s for the first request ever (plus
    the connections' timeouts), then one probe (a single request, no waits) per 10 minutes for as long as a run
    goes on and one at the start of each run; per run, at most 135 s once and one probe. LRCLIB and AcoustID
    wait as before (a `Retry-After` of a 429), once.
  - **When the rest comes:** before this change a song with no answer stayed queued; the job always ends in
    success, so WorkManager never retried it, and the only early retry was this: a run that ended unplugged
    with songs queued asked for one run that waits for the charger (SPEC-library). Now such a song is not
    queued, so `workLeft` also counts "a door is closed and songs are due for names or a cover"
    (`LibraryWorkerFactory.failedAndDue`): the same one run for the charger, no sooner and no later than
    before, only while a service failed, and it asks only for what is missing. Songs whose lyrics are due
    because LRCLIB (or the recognition a song without title or artist waits for) did not answer count too,
    door closed or not (`Pipeline` notes them in `LyricsLater`, in memory, emptied at the start of each new
    run and by the song's next pass; no network at all stays the queue's matter); songs due for other reasons
    (lyrics not found, waiting for alignment) are not counted by it. A process that dies loses the note, and
    WorkManager starts a new run anyway. It is no loop: the follow-up is
    enqueued by a run that ends unplugged (it waits for the charger) and, since release 8 (library-36, SPEC-library, "A retry also while
    plugged in"), by a run that ends plugged in while a door is closed or lyrics wait (the same run, 15 minutes later). Otherwise the rest comes at the
    next run: a new song, the interval the owner set (up to a week), or "Synchronise now".
  - **One write, then a second:** how the second write (a later run, finding what the first lacked) can end:

    | Ends as | The song | The memories |
    | --- | --- | --- |
    | written | the second undo step of the song, of that run; "Take back the last run" takes back the newest step of the songs of that run only | move along with the stamp (identify, cover, tempo, quality, genre-mood, suggestions, covers found), as for any write |
    | put back (the write was refused or went back) | as before the write, the first write untouched | stay under the old stamp, what was found waits for the next run |
    | stopped (cancelled, budget) | not written; `SKIPPED` or left queued | nothing is remembered for it |
    | killed (the process died in the write) | settled at the next start like any write (SPEC-library, "A row found when the app or the job starts") | follow the stamp the settlement finds (`settledFollow`) |

    Who can hold the stamp meanwhile: the view, the restore, the swipe, the job; a second write only touches
    rows of the stamp it read, so a changed file is a new song for it.
  - `NOT_READY` remains for a write that is refused (no write access) and for no network at all: the next
    songs would fare no better. Songs that are never ready as before (`NOT_READY` ends a run in which no song
    was finished, three in a row after one; review of release 3, finding 2): the services no longer cause it,
    except for want of any network.
- **The service's loop:** the job starts the service when it is plugged in, songs need alignment,
  the models are ready and the start is allowed; the service takes the songs the memory marks as
  waiting, one at a time, re-reads the plug state between songs, and stops when the queue has none left, the phone is
  unplugged, or after the cancel button in its notification. A text the owner pasted is timed unplugged too, above 20 % battery (`SPEC-own-lyrics.md` 5, release 14). Otherwise it never runs while unplugged, with one exception (owner,
  2026-12-02): a run the user started with "Synchronise now" in the app (SPEC-app-shell) aligns
  unplugged too, until no song waits, Cancel, or the battery falls to 20 % while unplugged; the
  job's own starts keep the rule.
  **When the service ends with work left** (release 8, pipeline-30, SPEC-status F2; owner, 2026-12-18, "5. ja"): it asks the job for one
  run that requires charging, 15 minutes later (`LibraryScheduler.enqueueWhenCharging`, one at a time, kept if one waits), whose step then
  starts the service again. "Work left" is what the job's step counts for the service: songs waiting for alignment or to check while
  lyrics are wanted, or songs to hear for their genre (`serviceWorkLeft`). Its ways to end:

  | The service ends as | Run for the charger |
  | --- | --- |
  | `EMPTY` (nothing waits that was not tried) | none |
  | the owner's Cancel (the button's action; the row says `CANCELLED`) | none: the owner stopped it, the next run of the job asks again; the card says so |
  | the system's time limit (row: `TIME_LIMIT`) | queued, if work is left |
  | `MODEL`, `NOT_READY` | queued, if work is left (the wait bounds a fault that lasts) |
  | `UNPLUGGED`, `BATTERY_LOW` | queued, if work is left: it starts when the charger comes (Claude's choice: no other run waits for it) |
  | the loop threw (`failed`) or the service was destroyed (`cancelled`) | queued, if work is left |
  | killed (the process died) | none: nothing runs; the next trigger or periodic run asks again |
  | the foreground start was refused | none (see below: a row says so) |

  Work that cannot be counted (the read threw) is taken as work left: a wasted run costs less than a lost one. A run for the charger that cannot be
  queued is logged and changes nothing else. The row says `CHARGING` when one was queued. Who can cause a retry: only the end of a service
  that was started by the job or the owner; the retry itself starts the job, which starts a service only if work is left and the rules of
  `AfterRun` hold, so a service that ends at once asks for one run every 15 minutes at the most, only while the phone is charging. **Bounded since the review of
  2026-12-23** (SPEC-status, "Review fix F2"): the job's and the service's retries share one persisted count; the waits grow (15 minutes, 1 hour, 4 hours), there is no
  fourth until a regular run, a manual run, progress, an empty end or the owner's Cancel resets it.
- **Models:** no alignment without the downloaded files; a song that needs them waits. Asking for
  the download is `app-shell`'s (the consent screen).
- **Errors:** `LyricsError::NoText`, `LowConfidence` (owner, 2026-12-02: option a) and
  `LowAgreement` (owner, 2026-12-02) → no lyrics
  (as nothing found: the text is not written, the 7/30-day rule and Retry apply); `Audio` (file unreadable) and `TooLong` →
  `failed`, skipped for good until the file changes (the quality check, which only reads, still runs for it:
  SPEC-quality-check 8); `Model` → the run stops, a notice.
- **One song never stops the others** (review before release 1, 2026-12-03; until then a song
  that threw, or that answered "not ready" every time, crashed the service at every start or
  stayed first in the job's queue for good):
  - Whatever a single song throws (reading, the lookup, the alignment, the write; an error of
    the Rust core that is not one of its own kinds included) is caught for that song. The job
    and the service go on with the next song. Cancelling is not an error.
  - A song that is gone when it is opened for writing is "gone" (as SPEC-library has it for
    reading), not an error.
  - A write that failed is remembered as `failed` under the stamp the file has afterwards
    (`WriteOutcome.after`; SPEC-library, "A copy before every write"): the copy that went back
    changed the stamp, and the app's own doing does not make the song new (second review,
    2026-12-03). Without such a stamp (the file was not touched, or the index did not answer)
    the stamp from reading is used.
  - An attempt is counted in the memory before the step that can fail and cleared when the
    step ends, whatever its result. A song found with three counted attempts (the process died
    three times in its step, or it threw three times) is `failed` until its file changes or
    the user asks for Retry.
  - Three songs in a row with an I/O error in one run, before any song of that run was
    finished, are taken for a fault of the system, not of the songs (a storage that is not
    there, a descriptor the core cannot use): the run ends, and the attempts of those three are
    not counted.
  - A song whose write the owner took back is remembered as `taken back` under the stamp it
    has then and is left alone like a `failed` one, until its file changes or the owner asks
    for Retry (SPEC-undo, 9; owner, 2026-12-03).
  - **Those three are set aside** (owner, 2026-12-03; second review, finding D: three songs
    with a lasting error ended every run at the same place and everything behind them waited
    for ever). The next run starts behind them. The first song a run finishes (the sink's
    `DONE`: the core read the file) shows that the system works: the songs set aside come back
    into the queue, and from then on in that run an I/O error is the song's own, its attempt
    stays counted, the song is skipped and the run goes on, however many come in a row; the
    third counted attempt parks the song as any other. When nothing else is queued, the songs
    set aside are tried again, once per run, so that they are not forgotten when the fault was
    the system's after all. Who can set a song aside: only the run, at that stop or at a `NOT_READY`. Who brings it
    back: only the run, in the two cases above; `requeueSkipped`, Retry and a changed file do
    not touch the mark, and a song that is gone takes it with it. A song set aside still reads
    as queued everywhere else (the list, the counts); since release 8 (library-36, SPEC-status F5) "work left"
    counts it (with the filter of `next`), so an unplugged run that has only such songs left queues the run for the charger (15 minutes' wait for
    its successor, so it is no loop); a plugged-in run asks for none because of them.
  - LRCLIB statuses (also for the further requests of SPEC-lyrics-artist-fallback, whose failure too makes the lookup `TryLater`, but not for good: on the third day with such a failure the whole tag's result is kept, SPEC-lyrics-artist-fallback 9): 200 and 404 as before; 429, 5xx and network errors are `TryLater` (the
    run stops handing over, as before); any other status (400, 414, a redirect) says something
    about this song's request, counts as nothing found, and the run goes on.

- **The long work stands back** (pipeline-62; owner, 2027-01-01: the app opened slowly while a song was timed): while a song is timed or heard for its genre, its thread and every
  thread started from it have Android's background priority (SPEC-quick-open 4).

### Checking LRCLIB's synced lyrics on the phone (owner, 2026-12-02)

Found with the spike's songs: for one of twelve ("Run This Town") LRCLIB's synced lyrics run up
to 5 s late against the owner's file, while the alignment and four Whisper transcriptions agree
with each other (`tasks/todo.md`, lyrics-9). An option in the settings, **off by default**
(SPEC-app-shell, "Settings"), lets the phone check them:

- **Written first, as always:** a song with synced lyrics on LRCLIB gets them at once (criterion
  2), whatever the option says.
- **Then checked, when the option is on:** the song is remembered for a check (outcome `check` in
  the memory, with the file's stamp after the write) and the alignment service aligns the same
  lines' text against the recording, after the songs that wait for their first lyrics, under the
  service's rules (plugged in, or "Synchronise now"; models, battery setting, lyrics on the bar).
- **Replaced only on a clear contradiction:** over the lines that have a time in both, the median
  of the absolute difference between LRCLIB's start and the alignment's is taken. Above 1.5 s the
  alignment's starts are written (the same text, the lines in the same order); otherwise LRCLIB's
  stay. On the spike's songs the eleven good references have 0.0 to 0.7 s, the faulty one 2.9 s.
- **Not replaced when the alignment itself is unsure:** `NoText`, `LowConfidence`,
  `LowAgreement`, an audio error or a file that changed meanwhile leave LRCLIB's lyrics as they
  are. Either way the check is over for this file: the memory row goes, and the song is not
  checked again unless LRCLIB's lyrics are written to it again.
- **Not checked:** lyrics the song already had, lyrics the app aligned itself, songs written
  while the option was off (switching it on later checks only what is written from then on).
- The decision (keep or replace) is a pure function in Rust, tested with the two cases above.

### Release 8 (built 2026-12-22 and 23; the rules are in the delta specs)

- **Cover switches** (pipeline-33, `SPEC-says-what-it-does.md` 19, 24): `TagsAndCover` works on a song's cover only when the matching switch is on, "fill" for a song without a cover and "improve" for one with a cover (`CoverSwitches.wants`); for a song the switches keep it from, nothing is remembered.
- **Hearing and the journal** (pipeline-29 and 30, `SPEC-status.md` 2, 12, F2, F3): `AligningNow` has a kind (`AligningKind.ALIGNING` or `HEARING`), so the card can say "Listening for the genre"; the service writes a row into the run journal when its loop is over, with the refused start of the foreground service as its own outcome, and asks for one follow-up run where it ends plugged in with work left (except after Cancel).
- **Ask again for one item** (pipeline-52, `SPEC-standings.md` 11): `AskAgain.forItem` forgets, for one declined item and one file stamp only, the remembered miss that would hold the suggestion back; a found value, a failure and every other item's memory stay.
- **Start over** keeps the owner's noes (pipeline-28's table, `SPEC-suggestions.md` 9 and 12).
- **Time per song:** the measured 12 minutes for a 4-minute song above are the spike's; every text of the app said "about 10 minutes per song" (owner, 2026-12-22, `docs/wording.md`) and says "about 5 minutes" since release 10 (3 min 58 s for a song of 3:37 on a Pixel 9 Pro XL, 2026-12-29).

### For app-shell (owner, 2026-12-02; SPEC-app-shell)

- **Lyrics dropped from the bar:** when the setting drops "synced lyrics", `Pipeline.process`
  answers `SKIPPED` without a lookup unless a basic tag, the cover, a name to clean, genre or mood (SPEC-genre-mood)
  or, at the charger, the BPM is on the bar (then only those are worked on), and `AfterRun` does not start the service; the memory stays
  as it is, so waiting songs continue when the item is switched on again.
- **New before existing:** the service aligns waiting songs of origin `NEW` before those of origin
  `BACKLOG` (`library`'s queue), and none of origin `BACKLOG` while "Also work on existing songs"
  is off (SPEC-library-existing-songs).
- **Retry:** `PipelineMemory.forget(uri)` drops the song's outcome (`no_lyrics`, `failed`), so the
  next run treats it as new; `identify`'s, `cover`'s, `tempo`'s and, since release 5, `genre_mood`'s memories and "taken back" go with it,
  and since release 6 the quality verdict and the covers found (SPEC-quality-check, SPEC-cover 13). The deep
  quality check is a step of the job at the charger (`QualityStep`, SPEC-quality-check 1).
- **Progress for the app:** the service publishes its current song and `n` of `m` in the process
  (a state the app's list reads while it is open); the notification stays as it is. Since release 8 (pipeline-29,
  SPEC-status 13) the progress carries a kind: `AligningNow.kind` is `ALIGNING` or `HEARING` (a song heard for its genre; it was
  published as nothing before). The service also writes one row to the run journal when its loop is over, whatever came
  of it (SPEC-status 9): `outcome` "ended", "failed" (the loop threw) or "cancelled" (the service was destroyed), `stop` the `LoopEnd`
  name or `TIME_LIMIT` when the system's time limit ended it. A **refused foreground start** (SPEC-status F3; owner, 2026-12-22) launches no loop and
  leaves a row with `outcome` "refused" (no `stop`, no run queued): from `AfterRun` when the system refuses to start the service
  (`ForegroundServiceStartNotAllowedException`) and from the service when it refuses to enter the foreground. The status card says
  "The system did not let the app start the timing." only while that is the last row of the service and the start is still refused; a row
  holds no text of the refusal.
- **The doors for the app (release 8, library-35, SPEC-status 7):** the job's `ServiceBreaker` and `LyricsLater` are the process's one pair
  (`ServiceDoors.shared`), not a pair per factory, so the status card and the details view read what the last run left: which services are
  closed, with the reason (`safeReason` only) and the time until the next probe (`ServiceBreaker.closedForMs`), and how many songs wait for
  LRCLIB. The rules of the doors do not change; a new run still opens each closed door for one probe.

## Tech Stack

Kotlin (WorkManager 2.12.0, a `mediaProcessing` foreground service, SQLite as `library` uses it)
and Rust (`next_step`, UniFFI). No new dependency.

## Testing Strategy

- **Rust:** `next_step` over every combination of facts (table-driven).
- **Kotlin:** `Pipeline.process` with fakes for `Library`, the LRCLIB client and the aligner: every
  path from the rules, the memory across restarts, the "ask again after N days" clock; the service's
  loop with a fake queue and plug state (Robolectric).
- **On the phone:** a real download of a song with LRCLIB synced lyrics and one with only plain
  lyrics, with battery optimisation off: both get lyrics without a tap; the same with optimisation on
  (the synced one gets lyrics from the job, the plain one waits and a notice says why); unplugging
  stops the service between songs.

## Boundaries

- **Always:** never work unplugged, except for "Start now" and a text the owner pasted; never write a song whose stamp changed since reading; one song
  at a time; LRCLIB's rules (SPEC-lyrics).
- **Ask first:** another source; working while unplugged; parallel songs; another retry rule.
- **Never:** touch a song outside `library`'s scope; write lyrics `lyrics` did not agree on.

## Success Criteria

1. `next_step` covers every rule (tests).
2. A downloaded song with synced lyrics on LRCLIB gets them written without a tap (phone).
3. A downloaded song with only plain lyrics gets aligned lyrics in the foreground service while
   plugged in (phone, battery optimisation off), with time, peak memory and heat recorded.
4. A song without lyrics anywhere is asked again only after the set number of days.
5. Unplugging stops the work between songs; the state survives a restart.
6. `scripts/check.sh task` green; coverage ≥ 85 % (95 % when this was built; ADR 0010, 0011) for
   Rust and Kotlin.

## Out of Scope (Deferred)

- The real screens (songs and their state, progress, settings, consent): `app-shell`.
- Running lyrics as progress; publishing to LRCLIB; pauses for heat between songs (measured first in
  criterion 3); resuming an alignment inside a song.

## Decisions (owner, 2026-11-30)

1a, 2a, 3a, 4a; 5: the texts below as proposed. The options as they were put:

1. **Where the alignment runs.** (a, recommended) *A foreground service started by the job*: the
   setup gets one more step, "Battery: Unrestricted" for the app (Settings → Apps → the app →
   Battery, or the system dialog for `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), and a notification
   shows while a song is aligned; about 12 min for a 4-minute song. (b) *Only while the app is open
   or after a tap on a notification* ("3 songs wait for alignment — start"): no battery setting, but
   not "without being asked". (c) *In the job*: no extra step, but a song longer than about 1.5 minutes
   cannot be aligned until the alignment can resume between runs (more work in `lyrics`).
2. **Without the battery setting** (if 1a): (a, recommended) the job still does the LRCLIB lookups
   and writes synced lyrics; songs that need alignment wait, and a notice says which setting is
   missing; (b) the app does nothing until the setting is made.
3. **Lines without a timestamp** in aligned lyrics: (a, recommended) write the lyrics anyway; untimed
   lines go into the `.lrc` and lyrics field as plain text between timed ones (players show them
   without highlighting), and the song counts as done; (b) write only when at least half the lines
   are timed, else leave the song open.
4. **When to ask LRCLIB again** for a song with nothing found: (a, recommended) after 7 days, then
   after 30, then not any more (the song stays open and `app-shell` can offer a manual retry);
   (b) every 7 days without end; (c) never automatically.
5. **Notification texts** (English as a first version, as for `library`): "Aligning lyrics: <title>
   (<n> of <m>)" with a Cancel button while the service runs; "Battery setting needed to align
   <n> songs" when 2a applies. The wording is the owner's (accepted as proposed).

## Decisions (owner, 2026-12-01)

6. **The model notice** (for `Model` in the rules above): title "Alignment stopped", text "The
   lyrics models are missing or broken: <reason>", in the `notices` channel (accepted as proposed).
7. **Emulator checks behind TLS inspection** (the work laptop's network re-signs every HTTPS
   connection with its own CA, which the emulator does not trust): (b) debug builds trust the
   user's CAs (`debug-overrides` in `res/xml/network_security_config.xml`; Android applies them only
   to debuggable builds, so release builds trust the system CAs alone), and the inspection CA is
   installed as a user CA on the emulator only, never on the phone. Turned down: (a) running the
   emulator checks only on a network without inspection. Jobs with a network constraint still need
   a forced run there when the emulator's Wi-Fi stays unvalidated.
