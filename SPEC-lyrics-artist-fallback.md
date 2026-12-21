# Delta spec: lyrics-artist-fallback — LRCLIB is also asked with one artist name

Status: built in release 7, except rule 9, which the owner decided on 2026-12-19 and which is built in release 8 (task `lyrics-16`). Decided by the owner on 2026-12-19 for release 7 ("ask additionally with the album artist or the first name when
the whole tag brings nothing or only text without timestamps"); the design below is Claude's, the points the owner was not
asked about are listed at the end. Task `lyrics-15` (`tasks/plan-release-7.md`, phase 8).

Changes the shipped module `lyrics` (SPEC-lyrics, *Lookup*); `pipeline` passes one more tag (SPEC-pipeline, *Order of sources*).

## Why (seen on 2026-12-19)

A FLAC, title "Go Nuts!", artist tag "Matstubs, Chain$aw Huey", album "Sonder", album artist tag "Matstubs", 185977 ms.
The app asks `GET /api/get` with `track_name`, the whole artist tag, `album_name` and `duration=186`, and, on nothing usable,
`GET /api/search` with `track_name` and the whole artist tag. With the whole tag LRCLIB returns plain lyrics only (184 s; the
search adds records of 182, 189, 183, 180 and 186.88 s, all plain). Asked with the artist "Matstubs" alone, LRCLIB has a
record with **synced** lyrics (186 s, album Sonder). The app never reaches it: it aligns the plain text on the phone, about
12 minutes of work for lyrics that exist ready made.

Seen by the owner on his Pixel 9 Pro XL on 2026-12-19: the song's view says it is asked again on 2026-12-26, that is a first remembered miss dated 2026-12-19 (the 7-day rule; the stored row itself could not be read on the release build). Until release 8 the way to ask earlier is "Retry" on the song (SPEC-pipeline, "Retry": `SongRetry.retry` calls `PipelineMemory.forget` and the other memories, queues the song and starts a run; the screen offers it only where `SongState.canRetry`) and, from release 7, "Look for suggestions" in the song's menu (`SongLookup.askAgain` turns a remembered "no lyrics" back into new before it looks the song up again; it is read from the code, not tried on the phone).

## Today

One lookup is at most two requests, both with the artist tag as it is: `/api/get`, then `/api/search` (SPEC-lyrics, *Lookup*).

## What changes

1. **When.** Only after the requests with the whole artist tag brought no synced lyrics: nothing (`NotFound`) or plain lyrics
   only. Not when they brought synced lyrics, not when they brought the instrumental marker, not after a failure that says
   "try later" (that stays `TryLater`, the song stays open, no further request is made).
2. **Which names, in this order.** Each only when it is not empty and differs from the whole artist tag; "differs" is judged after
   trimming, folding runs of white space to one space and lower-casing, and not after `identify`'s `normalise` (which drops a
   featuring part and would make "A feat. B" equal to "A", so the one case this exists for would never be asked).
   - (a) the **album artist** tag, unless it is a various-artists value: "Various Artists", "Various", "VA", "V.A.", "V/A",
     "Verschiedene Interpreten", "Verschiedene Künstler", "Diverse", "Diverse Interpreten", "Разные исполнители" (compared
     as above). The code and the specs had no such list (cover and identify treat "Various Artists" only through
     MusicBrainz' own id); this list is new and is the one place that names them.
   - (b) the **first name of the artist tag**: the text before the first of "," ";" " feat. " " ft. " " featuring " (the words
     in any case) and, since the owner's answer of 2026-12-19, of an opening round or square bracket that is directly followed (after
     optional spaces) by feat., feat, ft., ft or featuring as a whole word, in any case ("A (feat. B)", "A [ft. B]", "A (Featuring B)"
     give "A"), trimmed. A bracket that holds anything else does not cut ("A (UK)", "Sunn O)))", "(Sandy) Alex G"). A tag that starts with
     such a bracket has an empty first name, which is not asked. Not cut at "&", " x ", " and " or "/": those are parts of real names (Simon & Garfunkel, AC/DC,
     "Tom and Jerry"). The same various-artists exclusion applies.
   - When (a) and (b) are the same name (as compared above), it is asked once. So at most two further requests.
3. **How.** The kind of request the fallback already uses: `GET /api/search` with `track_name` and the one `artist_name`
   (not `/api/get`: it would have to match the album too). Records within 2 s of the song's duration compete and the choice among them is
   as today (synced before plain, the smallest difference, LRCLIB's order; `choose_lrclib` with no `get` body), but **only records of
   the song and the artist count** (changed after review, 2026-12-19): a record competes only when its `trackName` equals the song's
   title and its `artistName` equals the name that was asked or the whole artist tag, compared as in rule 2 (trimmed, spaces folded,
   lower-cased); any other record is treated as not there (`choose_lrclib_further`). Reason: a bare first name ("Tyler" of "Tyler,
   The Creator", "Earth" of "Earth, Wind & Fire") with a common title would otherwise take another artist's record within 2 s and
   write its text into the file. **Open point:** the whole-tag search has the same weakness (`best_of_search` compares only the
   duration; there was never a title or artist matching, an earlier sentence of this spec that said so was wrong); it is left
   unchanged on purpose in this change. The politeness is the client's, unchanged:
   one request at a time, at least 500 ms apart, the User-Agent, a 429's `Retry-After` and the door that stays closed after it.
   Nothing else is sent: the same fields as before, `artist_name` now possibly one name out of the artist tag or the album
   artist tag. The album artist tag is sent to LRCLIB only in this place.
4. **What wins.** (Records of the further requests only, as in rule 3.) Synced lyrics of a further request win over plain lyrics of the whole tag (SPEC-lyrics order of sources: LRCLIB's
   synced lyrics come before aligning plain text). Plain lyrics of a further request are used only when the whole tag brought nothing.
   An instrumental flag of a further request is ignored when anything else was found, and taken only when nothing else was found
   and every further request that was due has answered without a failure (after review: a failed request has not "brought
   nothing"; with a failure the lookup is `TryLater`, rule 5). Order of preference over all answers: synced, plain,
   instrumental; among equals the earlier request. The first synced answer ends the asking.
5. **A failure of a further request** (changed after review, 2026-12-19): a 429, a 5xx, a timeout or a network failure of a further
   request ends the lookup as `TryLater`, whatever the whole tag brought (nothing, or plain lyrics), and no more further requests
   are made. Nothing is lost by it: what the whole tag found is found again at the next lookup. Reason: kept plain lyrics send the
   song to the alignment, and a song waiting for alignment is never asked again, so the synced record that the failed request
   might have found would be lost for good. **Bounded by rule 9** (release 8): a song whose further request fails at every run
   is not `TryLater` for good. The first synced answer comes before any failure (it ends the asking), so a
   lookup with synced lyrics is never `TryLater`. A 404 or any other status (400, 414, redirects) of a further request is not a
   failure: it says something about that request only and counts as nothing; the plain lyrics stay. The failure is a failure of
   the lookup for the doors (`ServiceBreaker`) and for `LyricsLater`, as any `TryLater`. A 429 closes the client's own door.
   **When such a song is asked again:** it is not remembered (no `NoLyrics`, no `Waiting`), so it is due in the next run (a new
   song, the owner's interval, "Synchronise now"), and a run that ended unplugged asks for one follow-up run at the charger
   (SPEC-pipeline, "When the rest comes"; `LyricsLater`). No loop: the doors close after a 429 or three failures in a row and
   half-open after 10 minutes; the client waits 500 ms between requests and holds its own door after a 429.
   A 400 or 414 answer of `/api/get` counts as nothing (the request is not repeated as a search); the further requests then follow.
6. **Unchanged on purpose** (SPEC-pipeline decision 4): a remembered miss (`Memory.NoLyrics`, 7 days, then 30, then never) is not
   asked earlier because of this. A song that already has a remembered miss profits only when its wait ends; a song that waits for
   alignment (`Memory.Waiting`) is not asked again at all (so one that was written off as plain before this release keeps its
   alignment). Asking again earlier, or a "look again" by hand, goes to release 8 (`tasks/todo.md`).
7. **Where it lives.** Rust: `lrclib_extra_artists(artist, album_artist)` (the names, rule 2) and `merge_lrclib_extra(have, extra)`
   (rule 4), both next to `choose_lrclib`. Kotlin: `LrclibClient.lookup` makes the requests (rules 1, 3, 5); `SongTags` gets
   `album_artist` (read as the album artist tag, the first non-blank text, as `title`), and `Lookup` gets one more argument.
8. Other places that say "once" or list the requests are brought in line: SPEC-lyrics (*Lookup*, *Being a good client*, *Testing
   Strategy*), SPEC-pipeline (*Order of sources*), the header of `Pipeline.kt` and of `LrclibClient.kt`. The README's table of what
   is sent says "title, artist or album artist, album, length" (owner, 2026-12-19).
9. **A further request that fails at every run** (owner, 2026-12-19, "wie du gesagt hast"; built in release 8, task `lyrics-16`).
   After three runs in which the lookup of a song ended `TryLater` only because a further request failed, the whole tag's result
   is kept instead, at the next such failure: plain lyrics go on to the alignment (`Memory.Waiting`), nothing found becomes the
   usual remembered miss (`Memory.NoLyrics`), the instrumental flag is taken (the marker `.lrc` is written). The further requests
   are still made at that run; only their failure no longer decides. A failure of the whole tag's request is never counted and stays
   `TryLater` as before (rule 1). The whole tag's result travels in `LookupResult.TryLater.whole` (null for any other failure).
   - **The count** is one number per song and file: the column `pipeline.later_failures` (`QueueDatabase` version 18), on the song's row
     in `pipeline`, under the file's stamp, like `attempts` (SPEC-pipeline, "One song never stops the others"). A song with no outcome
     keeps it on a row of outcome `trying`, which reads as `Memory.New` and which `endAttempt` no longer deletes while the count is
     above 0. `PipelineMemory.countFurtherFailure(uri, stamp)` adds one and says how many were counted before, in one transaction and
     only for a row of the caller's stamp (no row of that stamp: nothing is written, 0); `resetFurtherFailures(uri, stamp)` sets it to 0.
   - **Who can hold the file's stamp, and what each path does with the count.** Moves along with the stamp: the job's write of tags or
     cover without lyrics (`follow`), the alignment service's write (`follow`), the owner's own change (`OwnersWrite`, `follow`), the
     settling of a write that did not end (`settledFollow`), a safety copy put back over the file (`follow`, Pipeline's write). Dropped
     on purpose: a changed
     file (another stamp starts over; a row of an older stamp is not touched by a caller with the new stamp, and is replaced by its
     `beginAttempt`), Retry (`forget`), the song leaving the library, every outcome that replaces the row (`remember` of
     `NoLyrics`, `Waiting`, `Failed` or `New`, `rememberCheck`, `rememberTakenBack`, which is also what the owner's undo does: the song has an outcome now, the count
     is of no use; "Look for suggestions" turns a remembered `NoLyrics` into `New` the same way), `settle` (the song is done), and any lookup that is answered (`resetFurtherFailures`, so the count is of runs in a
     row). Kept: `endAttempt` (the end of a step), `takeBackAttempt` (an attempt taken back is not a lookup that failed).
   - **How a write can end, for the count:** written (lyrics written: `remember(New)` drops the row; tags only: `follow`), put back
     or changed (a new stamp: `follow` for the app's own, else starts over), stopped (the attempt ends, the count stays), killed (the
     count was written before; the attempt counts, `attempts` as before).
   - **What the song's view shows:** nothing new. A song counting toward the bound reads as before (`TryLater` leaves it new and due).

## The table of outcomes

The whole tag (the requests of today) against the further requests. "—" is a request that is not made. "Nothing" includes a 404
and any status that is no failure.

| whole tag \ further request | nothing | plain | synced | instrumental | try later |
|---|---|---|---|---|---|
| **nothing** | nothing | plain (further) | synced (further) | instrumental (further) | TryLater |
| **plain** | plain (whole) | plain (whole) | synced (further) | plain (whole) | TryLater |
| **synced** | synced (whole), — | — | — | — | — |
| **instrumental** | instrumental, — | — | — | — | — |
| **try later** | TryLater, — | — | — | — | — |

With two further requests the answers are folded in order by rule 4, and the asking stops at the first synced answer and at the
first failure; **a failure anywhere before a synced answer makes the lookup `TryLater`**, whatever the other request answered.
Rule 9 changes the last column only at the fourth failing run of a song: "plain (whole)" and "nothing (whole)" and "instrumental
(whole)" then take the place of "TryLater" in the rows "nothing" and "plain", the whole tag's answer being what it was.
Examples: nothing, then (plain, try later) → TryLater; nothing, then (instrumental, try later) → TryLater, and (try later) alone
the same, in either order; nothing, then (nothing, nothing) → nothing; nothing, then (instrumental, plain) → plain; plain, then
(nothing, synced) → synced; plain, then (nothing, try later) → TryLater.

## Claude's choices, for the owner (not asked)

- **Answered by the owner, 2026-12-19 ("wie du gesagt hast"), the separators.** Not cut at "&", " x ", " and ", "/": "A & B" and "A x B"
  as tags are asked as they are, and only the album artist helps there. A bracketed feature part ("A (feat. B)") is cut after all: built
  in the change `lyrics-feat-bracket` (rule 2b).
- **Answered by the owner, 2026-12-19 ("wie du gesagt hast"), the instrumental flag** of a further request: ignored next to anything found, taken alone and only when no further request failed (rule 4): stays. A song
  that the whole tag found nothing for and a further name calls instrumental is written as instrumental (a marker `.lrc`).
- **Changed after review (2026-12-19), built, the owner not asked:** plain lyrics of the whole tag and a failed further request end the
  lookup as `TryLater` (rule 5) instead of keeping the plain lyrics for the alignment, which would never have asked again.
  Also built after review, not asked: an instrumental flag of a further request counts only when no further request failed
  (rule 4); and the records of a further request must be of the song and the artist (rule 3). The whole-tag search is left as
  it is (open point of rule 3).
- **Answered by the owner, 2026-12-19 ("wie du gesagt hast"):** the various-artists list (rule 2a) stays as built, "VA" and "Diverse" included.
- **Answered by the owner, 2026-12-19 ("wie du gesagt hast"):** a transient failure of a further request ends the lookup as `TryLater` (rule 5): stays.
- **Answered by the owner, 2026-12-19 ("wie du gesagt hast"), built in release 8 (`lyrics-16`, rule 9):** a bound that ends a further request which
  fails at every run: after three runs the whole tag's result is kept. The count per file is built as CLAUDE.md, "Memories", asks.
  The design choices of the build, **Claude's choice, owner not asked**:
  - **Which run decides.** "After three runs" is read literally: three lookups ended `TryLater` because of a further request, and the
    fourth lookup that fails so keeps the whole tag's result (not the third). If a further request of that run answers, its answer
    is used as it is. The alternative, the third failure decides, would cost one run less.
  - **A run is a lookup.** The count goes up once per lookup of the song that ended in a failure of a further request. The job looks a
    song up once per pass, so a follow-up run for the charger or "Synchronise now" counts as a run as well.
  - **Runs in a row.** An answered lookup (no failure of a further request, whatever it found) sets the count to 0; so a song that
    fails now and then never reaches the bound.
  - **Where the count lives.** A column of `pipeline` (database version 18), not a table of its own: the row already moves with the
    stamp in every path that writes the file (`follow`) and goes with Retry and the removal of the song.
  - **Only a change from outside the app starts the count over.** A song whose file another app (or anything but the app itself)
    changes has another stamp and starts at 0. The app's own writes keep the count, the owner's change in the song view included
    (`OwnersWrite` calls `follow`), also when he changes the title or the artist or takes a cleaned name with "Use", although the
    next lookup then asks LRCLIB with other names: `NewName.written` forgets the row only for `NoLyrics`. Known; whether a new name
    should start the count over is a question for the owner (see "Open questions").
  - **Retry and "Look for suggestions"** (`SongLookup`): Retry forgets the count (`forget`). "Look for suggestions" runs the job's step
    (`Pipeline`), so a lookup of it that ends in a failure of a further request counts as a run, and one that is answered resets the
    count. Counting the owner's own tap as a run is a consequence of reusing the step, not something the owner chose.
  - **What is kept is decided by the same rules as an answer:** the cleaning of credits (SPEC-lyrics-cleanup 8) applies to the plain text kept.
  - **No notice and no change in the song's view** when the bound is reached; the log line says it.
  - **A closed door** (`ServiceBreaker`, or the client's own after a 429) at a lookup that never reached a request counts as no failure of a
    further request: only a `TryLater` that carries the whole tag's result counts.
- Comparison of names without `normalise` (rule 2), see there.
- The further requests are asked also when the song has plain lyrics of its own (SPEC-lyrics order: LRCLIB's synced before the song's
  own plain text); only the cost is a request or two more for such a song.
- No setting: it is always on.

## Open questions for the owner (not decided; built as stated, release 8)

- **(a) What a run is.** A run is one lookup of the song. Runs start at every change of the media index (`LibraryScheduler`'s content
  trigger), at "Synchronise now", at follow-up runs and at the owner's "Look for suggestions". An LRCLIB outage that lasts a few
  downloads can therefore reach the fourth failure within minutes, and the plain lyrics then go to the alignment although a later
  lookup might have found the synced record. A way out: count at most one failing run per day (the row has `last_day`).
- **(b) Which run keeps the result.** "After three runs" is built as: the fourth failing lookup keeps it. The other reading: the
  third failing run keeps it.
- **(c) A `trying` row with a count after the job left the lookup.** A kept or declined lyrics suggestion makes the job skip the
  lookup, so a count of earlier runs stays on the row. The row reads as `New` and goes with `settle`, Retry or the song's removal;
  a lookup that is made later goes on from that count. (A write that does not end `WRITTEN`, and an instrumental stored only as a
  suggestion, reset the count at the answer and leave no count behind.)
- **(d) An I/O error after the count was raised.** The count is raised in the lookup, before the write; an I/O error of the step
  (`attemptFailed`, or an attempt taken back for a fault of the system) leaves it, and the song is looked up again in the next
  run, which counts again. A run can therefore count early by one.
- **(e) A new name.** The owner's change of title or artist, and "Use" of a cleaned name, keep the count (see above) although the next
  lookup asks with other names.

## Testing Strategy

- **Rust** (`core/tests/lyrics_ffi.rs` or its own file): `lrclib_extra_artists` for the case above, each separator, "&", "x", "and"
  and "/" not cut, the same name asked once, case and space only, empty and various-artists values, the order and the bound of
  two; `merge_lrclib_extra` over every cell of the table.
- **Kotlin** (`LrclibClientTest`, a fake connection): the requests and their order for the case above; none after synced, instrumental
  or a failure of the whole tag; none without a different name; at most two; failures of a further request in each row of the table;
  the 500 ms gap, the User-Agent and a 429's wait for them.
- **Rule 9** (release 8): `PipelineMemoryTest` (the count per stamp, `follow`, every path that drops it, `endAttempt` and
  `takeBackAttempt` keep it, a row of another stamp is not touched), `QueueDatabaseUpgradeTest` (version 18 and the step from 17),
  `LrclibArtistFallbackTest` (`whole` set for a failure of a further request only), `LyricsGuardKeepsWholeTest` (the door's guard keeps it, and makes none for a closed door),
  `PipelineTest` (three runs `TryLater`, the fourth keeps plain, nothing and instrumental; no count for a whole-tag failure; an
  answer in between resets) and one end to end with the real `LrclibClient` and a fake that fails the further requests.
- **End to end** (`PipelineTest` or its neighbour, a fake LRCLIB that answers as it did on 2026-12-19): "Go Nuts!" ends with synced lyrics
  written, not waiting for alignment; a remembered miss is not asked earlier.
