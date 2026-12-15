# Delta spec: suggestions — a manual mode, and what the app would change

Status: approved by the owner on 2026-12-15 ("prima", with the drawings), with Claude's choices below. Intent: `docs/intent/release-7.md`
(confirmed by the owner on 2026-12-15). Release 7.

Changes the shipped modules `pipeline` (what it does with what it found), `library` (the table, the write of what was
accepted), `identify` and `genre-mood` (a difference is kept, not dropped) and `app-shell` (setup, settings, song view,
list, notification). What does not change: what is looked up, heard, aligned and checked; the copy before every write, the
check after it, the undo step; the scope; the charger and battery rules.

## What changes

### What a suggestion is

1. **One per song and item:** what the file says now, what it would say, where that comes from, whether it **fills** (the
   item is missing), **mends** (what the automatic mode changes by itself today) or **differs** (something is there and the
   app knows another), and the stamp of the file it was found for. The items: name (title and artist together, because a swap
   is one change), album, year, track number, cover, lyrics, genre, mood, BPM. The `.lrc` belongs to the lyrics.
2. **Mends** are today's unasked changes of something that is there: junk in a name (SPEC-names 1 to 3), a cover that is too
   small, too large or wrong (SPEC-cover), a genre that is only a top category (SPEC-genre-mood), LRCLIB's lyrics
   contradicted by the phone (SPEC-pipeline), lyrics without times that get them.
3. **Differs** comes only from an answer that was needed anyway: another album, year or track number in the recognised
   release, another genre at MusicBrainz, and the names of SPEC-names 6. Only when the recognition is sure. Mere spelling is
   none, as `identify` compares. Year and track number only when the album is the same, else a compilation's year would be
   offered for the original's. A genre or mood a model heard never differs from one that is there: it is a guess.

### The two modes

4. | | fills | mends | differs |
   |---|---|---|---|
   | Automatic (default) | written | written | suggested, not ticked |
   | Manual | suggested, ticked | suggested, ticked | suggested, not ticked |
5. **Where the mode is asked:** at the one place where a song's write begins, in the job and in the alignment service, read
   at that moment and not at the start of the run. In the manual mode the plan of the write is stored as suggestions instead,
   beside those it has already. **Per item, not per song:** an item with a waiting suggestion or a no counts as there for every
   question "what is still to do" (the job, the service, the lists of songs that are due), so it is worked on once, while the
   BPM, the mood or an alignment that comes at the charger later joins the same card. An alignment is stored the same way,
   so its minutes are not spent twice. It ends when the file changes or with Retry.
6. **The owner's own taps write in both modes:** the cover swipe, half and double BPM, the explicit mark, the lyrics clean-up,
   undo. They are consent.
7. **Switching to manual** holds from the next write on; a write that has begun ends. **Switching to automatic** asks first
   when suggestions that fill or mend are waiting ("The app then writes into <n> songs."), and then writes them as 10 does.
   The number counts the
   songs with a suggestion that fills or mends. Cancel leaves the mode manual.

### Accepting and declining

8. **Song view:** a card "Suggestions" with a line per item, "before → after", the source, and a tick as in 4; covers are
   shown as two pictures, lyrics as their number of lines with a button to read them. A *differs* carries the mark "changes
   what is there". "Accept" writes the ticked ones at once, with
   everything else changed in that visit, as one write and one undo step. What is not ticked is declined, except that
   a *differs* nobody touched stays as it is. "Decline all" declines every line. It takes the place of the card of SPEC-names 8.
9. **A no** is kept per song, item and suggested value, with what the file said then. The same value is not suggested again and
   the item counts as settled for the bar, as long as the file says the same there. It survives the app's own writes, an undo
   and a change of other parts of the file; Retry forgets it. The names kept since release 5 become such noes.
10. **The list, "Accept all":** writes the ticked-by-default suggestions (fills, mends) of every song in scope; *differs* never.
    The question names the number of songs that will be written, and apart from them the songs with only *differs*. It needs no charger and no network, runs as a job with its progress in the
    list's card, and "Cancel" stops it between two songs. All of it is one run for SPEC-undo 5, so "Take back the last
    run" takes it back. A song that cannot be written is told and keeps its suggestions. While a run or the service is at
    work, it waits for the song in hand, never writes the same song beside it.
11. **After an accepted write** the memories go along as after the job's own write, the remaining suggestions and noes too, and
    the song is not queued again by it; only an accepted name starts the new lookups of SPEC-names 10.
12. **Undo** of an accepted write: the file comes back, the song is left alone (SPEC-undo 9) and its suggestions are gone.
    Retry brings them anew.
13. **When the file changed** (another app, the user) before the tap: the stamp differs, nothing is written, the suggestions
    of that song go, the song is new to the app as always, and the view says so. Who can change the stamp: the app's write,
    its putting back of a copy, its undo, another app, the user; the first three move the suggestions or drop them
    on purpose (12), the last two drop them. When the index does not name the new stamp yet, nothing is deleted on its word.

### What is seen

14. **Automatic mode, quiet:** a song with only *differs* counts as done. A small sign on its row, the filter "With
    suggestions", no card, no notification.
15. **Manual mode:** the row says "<n> suggestions"; above the list a card with the number of all songs that have some, "Look
    through" (the filter) and "Accept all". An item whose suggestion fills or mends counts as missing on the bar until it
    is accepted or declined ("8 of 12 · 4 wait for your answer"). In the automatic mode the filter is a chip that is
    there only while a song has suggestions. The filter takes the place of the line of SPEC-names 9, in both modes.
16. **Notification, manual mode only:** at most one in 24 hours, only when a song got suggestions since the last one and
    the app is not open; own channel "Suggestions"; a tap opens the filter. It goes when nothing waits any more.
17. **"Look for suggestions"** in the song view's menu, both modes: one lookup for this song (MusicBrainz, LRCLIB if lyrics
    are missing, the cover), no model; it shows what was found or "Nothing to suggest".
18. **Setup:** one step, before any file can be written: "Shall I just do it, or ask first?", "Just do it" preselected, and
    in plain words that the app changes the music files. An update skips it and stays automatic. **Settings,** "Work":
    the same choice.
19. All texts in English and German. Setup step, card, list and notification are drawn for the owner first.

## Claude's choices, for the owner

- Title and artist are one item (1). Models never contradict what is there (3). Year and track only with the same album (3).
- What is left unticked in "Accept" is a no, but a *differs* that was never touched is not (8).
- A no ends when somebody changes that very item in the file (9).
- "Accept all" works without the charger (10): it only writes.
- The app does not limit the room for covers that wait; they go when they are accepted or declined.

## Testing Strategy

- **The main test:** every path that can write (job, service, names, lyrics check, start-up repair) in manual mode over
  built files of each format: SHA-256 of every song and `.lrc` unchanged, nothing new beside them. A test lists all callers
  of `library.write`, so that a new one has to say which side of 6 it is on.
- **Table:** item × fills/mends/differs × mode → written, ticked, not ticked.
- **The life of a suggestion:** accepted, declined, partly accepted, put back after a failed check, stopped, killed between
  write and bookkeeping, undone, changed outside, Retry, mode switched meanwhile; over all who hold a stamp (song
  view, "Accept all", job, service, undo).
- **Triggers:** accepting, declining and "Accept all" queue no song, but for the name (11).
- **Automatic mode:** the files come out as in release 6, byte for byte, and no more requests are sent.
- Robolectric for the screens, native graphics for long names, both languages, font scale 2.0.
- **Pixel 6:** a night on the charger in manual mode, checksums before and after; "Accept", undo, checksums again.

## Boundaries

- **Always:** in manual mode no byte of a music file or `.lrc` without a tap.
- **Ask first:** another kind of *differs*; a second notification; an extra lookup for finished songs.
- **Never:** tick a *differs* for the owner; let "Accept all" take one.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green.
2. Pixel 6, manual mode: after a night suggestions are there and every checksum is the one before. After "Accept" the file
   holds what was ticked and nothing else; undo gives the checksum before.
3. Pixel 6, automatic mode: new songs are finished without a tap, as in release 6.

## Out of Scope (Deferred)

Typing a value; the mode per song or item; searching finished songs for differences; a switch to overwrite existing tags.

## As built

Notes of the work (2026-12-15, Phase 2 of `tasks/plan-release-7.md`), where a reading had to be chosen. The safest reading
was taken: never write without consent, never lose the owner's no.

- **library-29, the store** (`library/Suggestions.kt`, `QueueDatabase` 17). `suggestions` has one row per song and item
  (primary key song and item), each with its own stamp, kind, before, after, source and tick; `declined` has song, item,
  value and what the file said. The cover's picture is a file `<uuid>.pic` in `filesDir/suggestions/`, its row's `after`
  is the file's name. A picture's file is written (as `.tmp`, then renamed) before its row, a row goes before its file, so
  a death between leaves only a file without a row, which `Suggestions.sweep()` removes (it holds the same lock as every
  change, so it cannot take a picture whose row is about to come); a row whose file is missing is dropped when read.
  Every read and change names a stamp: a row of another stamp is neither returned nor deleted.
- **The names kept (9).** `names_kept` is gone; each row became a no of the item `NAME` with **no value**, which holds
  for every suggestion of the item while the file says the same title and artist (as before: the old table never knew the
  suggested value). A no with a value holds for that value only. `NamesKept` keeps its calls and works over `declined`.
  Its old rule "Retry does not clear it" (SPEC-names 8) is replaced by 9: Retry forgets it (pipeline-28).
- **pipeline-26, the gate** (`pipeline/SelfWrites.kt`, `SuggestionPlans.kt`; `library/WriteMode.kt`). The mode lives in
  `SettingsStore.writeMode` (preferences "settings", key `write_mode`): nothing stored (every update from release 6)
  reads as automatic; **a value this build does not know reads as manual**, so that damage or a later release's mode can
  never make the app write unasked. The job's `Pipeline` and the service's `AlignmentLoop` are given a `SelfLibrary`
  (read, and write through the gate), not a `Library`: `GatedLibrary` is the only implementation, it is built in one place
  (`selfLibrary()` of `ExtrasWiring.kt`) around the real stack (`IndexingLibrary`, `FollowingLibrary`, `MediaLibrary`),
  and no `Library` is a `SelfLibrary`. The four writes are `Pipeline.writeToItsEnd` and `AlignmentLoop.writeHeard`,
  `writeAligned`, `writeReplaced`. `LibraryCallersTest` lists every file that names `Library`, `MediaLibrary` or their
  wrappers and says on which side of 6 it is; a new one fails it until classified. The names reading `Library` in
  `Pipeline.kt` and `AlignmentLoop.kt` fail it too.
- **In the manual mode** the gate reads the mode at the moment of each write, opens the file read-only for its stamp (no
  request for write access, no copy, no undo step, no `.lrc`), and when the stamp is the one the plan was made for keeps the
  plan item by item; a changed or vanished file is told `CHANGED`/`GONE` as the library would, a plan that cannot be kept
  (database error) `NO_ROOM` (tried again in a later run, nothing remembered). The owner's taps (the explicit mark, the
  lyrics clean-up) never come through the gate; a result that carries one is refused with an exception, as a bug.
- **What a kept plan holds, and what the callers do.** `after` is machine-readable (JSON for the name, the lyrics with their
  lines and `.lrc` text, the genres and moods; plain text for album, year, track and BPM; for the cover the file's name);
  `SuggestionPlans.plannedOf` puts a song's suggestions together again, which is what "Accept" (library-30) will take, and a
  test holds that nothing a write carries is lost on the way. The name is one item with the cleaning's `names` and the basic
  tags' title and artist. `before` comes from the song's index row **when it is for the same stamp**, else it is empty and
  the item reads as *fills*; fills and mends are both ticked, so this only matters to the later texts. `source` is one of
  `lrclib`, `musicbrainz`, `cover_archive`, `measured`, `heard`, `aligned`, `cleaning`. What the owner declined for this
  file (same value, the file says the same) is not kept again; for a cover the value is the picture's SHA-256. After a plan
  is kept: `Pipeline` answers `DONE` when it carried lyrics, else what the lyrics step said, and tells the extras nothing
  (`written` is for a write); the service's aligned text is done with (`Memory.New`) and the check is over; a heard genre
  stays "found", not "written". That none of this makes the songs due again, and that a later run does not look up, align or
  measure the same again, is pipeline-27.
- **Formats of the main test.** The test (`ManualModeWritesNothingTest`) is over MP3, FLAC, a FLAC with comments and a FLAC
  with audio, which the Kotlin fixtures can build, with an `.lrc` the app owns; M4A, Ogg and Opus fixtures exist only in the
  Rust tests (`core/tests/support`), and the gate does not look at the format, so they were not added on the Kotlin side.
  Phone step: the same with the owner's real files.

### pipeline-27 (2026-12-15)

- **One question, `ItemsThere`.** `SettledItems.isThere(uri, stamp, item)` is true when a suggestion waits for that item for
  *this* stamp, or a no holds. A suggestion of another stamp does not count. It is asked, per item, by: the cover's, identify's
  and genre-search "due" in `TagsAndCover` (title/artist as NAME, album, year, track number, cover, genre), `TempoDue` and
  `TempoStep` (BPM: nothing measured, nothing put in the write), `GenreMoodDue` (`genreDue`, `moodDue`, `hearable`,
  `toHear`) and `GenreMoodStep`, `NamesDue`, `Pipeline` (no cleaning when NAME is there, no lookup and no waiting row when
  LYRICS is there), and `PipelineMemory.waiting/checks/toAlign` (SQL: a row with a LYRICS suggestion for its stamp, or with a
  holding no, is not offered to the service). Release 6 behaviour is the default (`NOTHING_THERE`); the wiring is
  `itemsThere(context, database)`.
- **A no holds** while the file still says what it said when the no was given (`SuggestionPlans.said`, the same text as a
  suggestion's "before"; a file that says nothing is the empty string). **Safest reading, not in the first text:** when no row of
  the index is for the stamp, the file's value is not known, and every no for the item holds (a view that may be behind never
  loses the owner's no); `Declined.isDeclined` and `Declined.holds` take a null "what the file says" for that. A no for one
  *value* also settles the item (`holds` does not look at the value), because the lookups give the same value again and
  again; the value-wise check stays at the store, where a different value would still be kept.
- **Later finds join.** Each item is a row of its own, so a find that comes later (the tempo at the charger, a genre heard by
  the service) is put beside what waits; nothing that waits is asked for again.
- **Main test.** `NothingTwiceTest` runs the job (every song handed over) and the service ten times over three songs in the
  manual mode with counting fakes for LRCLIB, MusicBrainz (search and genre), the cover archive, the aligner, the tempo
  measure and the genre hearing: the counts of the first run are those of the tenth, no write reached the library, and no due
  list names a song. A second test lets the tempo come last and sees it join. `SettledItemsTest` holds the rules above.

### pipeline-28 (2026-12-15)

The table of who holds a file's stamp and what each does to the rows (`SuggestionsAlongTheStampTest`, `SongRetryTest`):

| Holder / path | Suggestions | Noes |
|---|---|---|
| Job or service, write **written** or **put back** (gate, automatic mode) | rows of the caller's stamp go along to the new stamp (`Suggestions.moveRows`, one statement) | stay (not tied to a stamp) |
| Job or service, write told **CHANGED** (both modes) | rows of the **caller's stamp** go; no other stamp's | stay |
| Job or service, file **gone** at the write | nothing (the open may fail for a moment); the indexer's `goneFollow` removes it for good | removed by `goneFollow` |
| Owner's change, settling of an interrupted write that was not an undo, the service's `FollowingLibrary` | rows go along (`extrasFollow`) | stay |
| **Undo** (and the settling of an interrupted undo) | rows of the stamp the undone write left **go**, on purpose (12) | stay |
| Change from outside | rows of the old stamp are **inert**: every question asks for the stamp of the file as it is. They go with the caller's CHANGED, are replaced by the next put of the same item, or go with Retry or the song | stay while the file says what it said then |
| Song gone from the library | all rows and noes of the song go | go |
| **Retry** | all rows and noes of the song go | go (reverses release 5: Retry kept `names_kept`; `SongRetryTest` changed with it) |

As built, and the readings chosen:
- **One gate, one place per path.** The job's and the service's moving and dropping are in `GatedLibrary`, because both write only through it and
  it sees both the result and the new stamp; the owner's change, the settling and the service's `FollowingLibrary` go through
  `extrasFollow`; undo through `undoFollow`. Moving is idempotent, so a path that passes two of them moves once.
- **No deletion on the word of a stamp that may be behind.** A caller only ever touches rows of the stamp it holds. The index is
  never asked to drop rows: after a write it can name the new stamp before the memories followed, and dropping "rows of an old
  stamp" then would lose what was about to move. For that reason a change from outside does not delete anything by itself.
  A narrow window stays: a second holder that gets `CHANGED` for the stamp `s` in the milliseconds between another holder's
  write and its follow drops rows still at `s`. The write guard serialises the writes (one mutex), but the follow runs after it is released, so the window is real if
  rare; it loses suggestions and never a no, and Retry brings them anew. Closing it needs the follow inside the guard's lock,
  which is a change to `library` left for the owner to decide.
- A cover's picture file of a dropped row stays until the next `sweep`, which runs at the start of every run and of the service.
- **Retry forgets the noes** (9, 12), which reverses the rule of release 5 for names kept; the old test now says the new rule.
- Not seen red, tests written after the code: `aWriteThatCouldNotBeBegunLeavesTheRowsAlone`; the rest were seen red by switching
  off the move, the drop, `goneFollow` and the Retry lines, and the two that guard against deleting too much by making the drop
  delete the whole song.

### Review of phase 2, findings 1, 4, 9, 10 (2026-12-15)

- **Undo (finding 1).** Undo no longer drops rows: it moves every row of the undone stamp to the restored one, like every other
  path. A step does not record which items it wrote, and does not need to: an item the taken-back step wrote has no row (a write
  consumes its row), and every other row is still true of the file. This replaces the "dropped on purpose" of the table above
  and of 12 for suggestions that are not about the undone write; the table's undo row now reads "move along". The test that
  pinned the drop (`anUndoTakes...`) was replaced by `anUndoMovesEveryWaitingRowAlongAndLosesNone`, seen red against the old drop.
  Difference from the review's wording ("drops only the items the undone step wrote"): that would need a new column in `undo`
  for nothing, as such items have no rows.
- **A name the owner kept (finding 4), a deliberate difference from release 6.** The owner's no holds in both modes: a name he
  kept is not cleaned by the job in the automatic mode either (release 6 did not clean it either only for the names kept, so
  this changes nothing for them, and keeps one rule for noes). It stops only the cleaning: a no holds only while the file says
  exactly what it said then, so a song whose title or artist is empty now says something else, the no does not hold and the
  item is filled as in release 6; the lookups for tags and cover are not touched by a name's no. `Declined.nameSaid` takes a
  missing and an empty or blank part alike (a song without a title was "kept" for the card and "not kept" for the list).
  `DeclinedTest` pinned the old distinction and changed with it.
- **Quality check (finding 9).** See SPEC-quality-check 8: beginnings are counted per stamp in `counters` and the song is settled
  after the third without an end; no schema change.
- **Noes when a song leaves the index (finding 10).** `SongIndexer.onGone` tells whether the file is really gone from the media
  index (no stamp); only then do the song's suggestions and noes go. A file that only left the scope keeps both.
- **Speed of "is it there" (finding 5).** `SettledItems.isThere` asks the suggestions and then whether the item has a no at all, and
  reads the song's index row (lyrics and all) only when it has one. Measured on the JVM with 5000 songs of 120 lyric lines and
  7 items each (`SettledItemsSpeedTest`): 2260 ms before, 671 ms after (the test allows 1500 ms). Left open: one query per
  list instead of two small ones per song and item.
- **`LibraryCallersTest` (finding 7)** now reads the sources: the primitives of a write (`openWrite`, `createWriteRequest`,
  `requestWriteAccess`, `createLrc`, `updateLrc`, `SafetyCopies`, `resolver.insert`) may appear only in the files of `library/`
  that make a write; the holders of `WriteGuard` and `UndoTaker` are pinned; no wiring file of the job, the service or the gate calls
  `.write(`; and the files that call a write are pinned. A stray `openWrite` in `pipeline/` was seen to fail it.
- **The owner's change ends a waiting suggestion for that item (finding 2).** `OwnersWrite` and `LyricsCleanUp` tell
  `ownersItemsEnd` after a write that was written: the cover swipe ends COVER, half or double BPM ends BPM, a name taken
  with "Use" ends NAME, the lyrics clean-up ends LYRICS; the other rows of the song had moved along already
  (`memoriesFollow`). The explicit mark is no item and ends nothing; a failed write ends nothing (the owner's choice is not in the
  file). One test per tap (`OwnersChangeEndsSuggestionTest`, `LyricsCleanUpTest`), seen red with the call switched off.
  "Text chosen" of the review is not a path of its own in the code: the lyrics are chosen only through the clean-up. Not done:
  an owner's change that happens while the song view shows a card (library-30 must also redraw it).

### Review of phase 2, the bookkeeping of a cover (2026-12-15)

The automatic write does more for a cover than put its picture into the file: `ExtrasFound.Write.replaced` (the release of a wrong
cover that was replaced), `standIn` (the release of a cover that is not the song's album's) and `album` (the album's other songs) go
to `extras.written`, which remembers `CoverRecalled.Done(replaced)` or `StandIn` for the new stamp and queues the other songs of the
album again. A plan kept as suggestions had lost all three, so a later "Accept" could not have done what the automatic write does.

- **Kept with the cover item, nowhere else.** `SongResult` has an optional `coverNotes` (`CoverNotes(replaced, standIn, album)`, null
  when there is no cover or the write is not the job's), which `Pipeline.writeToItsEnd` fills from the found write. The cover's
  suggestion row keeps it in a nullable column `cover_notes` (JSON: `replaced`, `standIn`, `album` as a list of URIs; null for every
  other item). `Suggestion.coverNotes` is the same, read back.
- **Back out again.** `PlannedWrite.coverNotes` is what `plannedOf` reads from the cover row, and `PlannedWrite.extrasFound()` builds the
  `ExtrasFound.Write` the automatic write of the same plan would hand to `extras.written` (basic, cover, replaced, album, tempo,
  stand-in, genres, moods), so "Accept" can call `extras.written` with it. A plan without a cover gives none of the three.
- **The row's paths.** The notes belong to the row, so they live and die with it: `moveRows` changes only the stamp columns and the notes
  stay; a later `put()` of the cover replaces the whole row, notes included (a new plan has its own, even none); `remove`, `removeAll`,
  `forget`, `dropRows` and `endItems` delete the row. Nothing else holds a copy that could be behind. A no on the cover (9) is for the
  picture's checksum and has no notes.
- **Schema.** Version 17 is not released and on no phone, so the column is in version 17's `CREATE TABLE` and in the 16 to 17 step; there
  is no version 18.
- **Main test (`SelfWritesTest`).** A result with a cover, `replaced` and two album songs, and one with a stand-in, go through the gate
  in the automatic mode (what the fake library gets carries the notes) and in the manual mode (read back with `plannedOf`); the notes
  and the rebuilt `ExtrasFound.Write` agree. `PipelineExtrasTest` holds that the job's result carries them.
