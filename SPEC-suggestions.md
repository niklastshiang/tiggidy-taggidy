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
   **The genre (genre-mood-11, 2026-12-18):** the genres MusicBrainz gave for the song, as `genre-mood` remembers them for the
   file's stamp (found, source MusicBrainz), differ from the file's when the file has a precise genre (a value that is no top
   category) and none of its values is one of MusicBrainz's, as `genre_mood::names::key` compares them (case, spacing,
   punctuation, "&", "n" and "and" are none). One agreeing value among several is no difference. The suggestion is the whole
   list, which replaces the whole value when ticked (SPEC-genre-mood 2); its source is MusicBrainz, it is never ticked and
   never written by itself. A file with no genre or only top categories gets a fill or a mend, not this. **No request of its
   own:** the genre lookup is made only for a file that misses a precise genre, so this rule judges an answer that was kept
   (today none is kept beside a precise genre, for an outside change drops the memory with the stamp; "Look for suggestions",
   rule 17, is the first that keeps one: app-shell-78, below). As built; owner not asked: (a) a genre the app wrote itself (state written) and a
   genre a model heard (source heard) never differ; (b) a MusicBrainz genre that is narrower or wider than the file's (Techno
   against Hard Techno) differs, for the app has no tree of genres; (c) the whole value is replaced, the file's other genres
   included; (d) no extra lookup is made for a file that has a precise genre.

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
   **A service that did not answer (2026-12-16, SPEC-pipeline, "A service that does not answer"):** what the others found is stored
   as suggestions in that run; what is missing is asked for in a later run, whose finds join the same card. No item is stored
   twice, because an item that waits counts as there. No loop and no request twice: the manual mode asks for what is missing only.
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
   and a change of other parts of the file. Start over (called Retry before release 8) keeps it since release 8 (app-shell-109, SPEC-standings 20; owner, 2026-12-22: before, Retry forgot it); only the owner's tap on that item (library-63, the way back) or the song's real disappearance deletes it. The names kept since release 5 become such noes. Every no that holds has its line in the card "Declined by you", also one for an item the file meets (a year it has, another suggested and declined), one line per no with its value, and its button takes back that no only (SPEC-standings, review fix F9).
   Since release 8 (library-63, SPEC-standings 9 and 15) the owner can take one item's no back: `Declined.takeBackIn(w, uri, item, fileSaid)`
   deletes, inside the caller's transaction, every no of that song and item (whatever its value) that was given while the file said
   `fileSaid`, and says how many rows went (0: gone already, or the view was behind); no other item, song or `file_said` is touched.
   `SongQueue.requeueIn(w, uri)` puts the song back to work in the same transaction, so a kill cannot leave the no gone and the song
   not queued.
10. **The list, "Accept all":** writes the ticked-by-default suggestions (fills, mends) of every song in scope; *differs* never. Without `MANAGE_MEDIA` the tap sends no write request and shows no dialog; the run ends "no write access" with every suggestion left as it was (app-shell-99; owner, 2026-12-21; SPEC-write-grants, "R4").
    The question names the number of songs that will be written, and apart from them the songs with only *differs*. It needs no charger and no network, runs as a job with its progress in the
    list's card, and "Cancel" stops it between two songs. All of it is one run for SPEC-undo 5, so "Take back the last
    run" takes it back. A song that cannot be written is told and keeps its suggestions. While a run or the service is at
    work, it waits for the song in hand, never writes the same song beside it.
11. **After an accepted write** the memories go along as after the job's own write, the remaining suggestions and noes too, and
    the song is not queued again by it; only an accepted name starts the new lookups of SPEC-names 10.
12. **Undo** of an accepted write (owner, 2026-12-18, "2. nein, nicht vorschlagen", to whether an accepted year that the owner takes back is offered again: not offered again; built as identify-19): the file comes back and the song is left alone (SPEC-undo 9). What the write accepted stays gone
    (the job suggests it again only when it is due again, as for any song), and so do the noes the write gave. What the write did not take
    (a *differs* nobody touched, a suggestion that was not on the card) waits on, moved by the undo to the stamp the file has after it, as in
    phase 2. Start over (since release 8 it keeps the noes, SPEC-standings 20) brings the rest anew.
    **Questions for the owner (identify-19 to identify-21, 2026-12-18; each for a one-word answer; none asked yet):** (1) A year you took back stays unoffered only while the file says again what it said before; if the file is changed from outside to another value the app may suggest again: ja or nein? (2) After the undo, another year for the same song (not the one you declined) may still be suggested: ja or nein? (3) A year of 0 beside a real year in the old `ID3v1` tag of an MP3 is left alone, because the app reads the `ID3v1` year: ja or nein? (4) In an old `ID3v1` tag the app also empties a year it cannot write and a track number above 255, as for text with letters outside Latin-1: ja or nein? (5) German text "Nichts Neues vorzuschlagen." after a lookup that finds only what waits: ja or nein?
    **As built (identify-19; Claude's reading, to be confirmed by the owner: "not again" lasts as long as the file says again what it said before the write, so a file changed from outside to another value is judged afresh).**
    Before, the app offered an accepted *differs* (year, album, track, genre, name) once more after the undo: the write consumed its row and left no answer, the undo gave the old value back, and `TagDiffers.sync` judged the file anew. Now the accept's own transaction, the one that consumes the rows and keeps the undo step, also gives the answer *taken back* for every accepted row of the kind *differs*: `Declined` (item, the suggested value, what the file said before the write), `AcceptSuggestions.prepare`. It is the owner's no of rule 9 with the same key (what the file says), so it needs no stamp and no step: while the write stands the file says the new value and the answer holds for nothing; after the undo the file says the old value again and it holds. A fill or a mend that was accepted leaves no answer (the job leaves a taken-back song alone anyway, SPEC-undo 9, and a lookup of such a song says "left alone", `SongLookup`).
    *Who holds the stamp and how a write can end* (CLAUDE.md, "Memories"): the answer is not tied to a stamp, so none of the following can lose it or leave it behind at an old stamp; `TagDiffersAlongTheStampTest` (`aYearTakenBackIsNotOfferedAgainAfterAnyWriteButAChangeFromOutsideIsJudgedAfresh`, over the four paths, both orders of index and follow) and `GenreDiffersAlongTheStampTest` run it:
    | Path that writes the file or moves the stamp | The answer |
    |---|---|
    | the accept itself (written; the step is kept in the same transaction) | made with the write; a write that ends *put back* rolls the transaction back, so no answer is left for a write that did not happen |
    | the undo (taken back; changed from outside = nothing is taken back and the step goes) | stays; holds again because the file says the old value |
    | the job's write, the alignment service's write | stays; holds only while the file says the old value, which these writes do not change |
    | the owner's own change of the item | the file says another value: the answer holds for nothing, the suggestion is judged afresh |
    | the repair at start (an interrupted write put back) | the accept's transaction did not commit, so there is none; a committed one stays |
    | another app or the user (stamp unknown to the app) | another value: judged afresh; the *same* old value again: the answer holds (said the same, so it is the same no) |
    | Start over (was Retry) | **kept** since release 8 (app-shell-109, SPEC-standings 20; before: dropped by `Declined.forget`); the suggestions that wait go and are brought anew, but an item with a no gets none until the owner takes the no back |
    | the song gone from the library (really gone) | dropped (`goneFollow`); a file that only left the scope keeps it |
    *Not asked (owner not asked, built as stated):* (a) a deliberate "Look for suggestions" respects the answer like any no; for a taken-back song it says "left alone" before it looks (`SongLookup`), Retry is the way; (b) a file that goes back from outside to the very value it had before the write keeps the answer; (c) the answer is made for the kind *differs* only; (d) the undo of an automatic fill or mend does not loop: the song's memory is *taken back* (SPEC-undo 9), so the job and the service neither look it up nor write it again until Retry or a change from outside.
13. **When the file changed** (another app, the user) before the tap: the stamp differs, nothing is written, the suggestions
    of that song go, the song is new to the app as always, and the view says so. Who can change the stamp: the app's write,
    its putting back of a copy, its undo, another app, the user; the first three move the suggestions or drop them
    on purpose (12), the last two drop them. When the index does not name the new stamp yet, nothing is deleted on its word.

### What is seen

14. **Automatic mode, quiet:** a song with only *differs* counts as done. A small sign on its row, the filter "With
    suggestions", no card, no notification.
15. **Manual mode:** the row says "<n> suggestions"; above the list a card with the number of all songs that have some, "Look
    through" (the filter) and "Accept all". Since release 8, where fewer songs can be written at once than have suggestions
    the card says both numbers ("12 songs have suggestions: 9 can be accepted at once") and how many only differ and are left
    to the owner (`list_sugg_title_both`, `list_sugg_differs`; one count, `ListState.suggestionSongs` and `writableSongs`, the
    same that the question writes by; with nothing to write the old title stays and only the second line is added; the
    notification keeps its one number). An item whose suggestion fills or mends counts as missing on the bar until it
    is accepted or declined ("8 of 12 · 4 wait for your answer"). In the automatic mode the filter is a chip that is
    there only while a song has suggestions. The filter takes the place of the line of SPEC-names 9, in both modes.
    **Since release 9** the filter is a place of its own in the bar at the bottom, in both modes: the chip and "Look through" on the
    card are gone, and the card is shown there (`SPEC-settings-tiles.md` 12 to 14).
16. **Notification, manual mode only:** at most one in 24 hours, only when a song got suggestions since the last one and
    the app is not open; own channel "Suggestions"; a tap opens the filter. It goes when nothing waits any more.
17. **"Look for suggestions"** in the song view's menu, both modes: one lookup for this song (MusicBrainz, LRCLIB if lyrics
    are missing, the cover), no model; it shows what was found or "Nothing new to suggest". It is the job's own step for one
    song (no second path), asked for by the owner: it asks again what a service did not give before (a song not found, an
    unsure answer, no lyrics, no cover, a genre MusicBrainz had none for), keeps every waiting suggestion and every no, and
    in the automatic mode writes what the job writes and suggests what differs; in the manual mode all of it becomes
    suggestions and nothing is written. Who can start it: the owner's tap, and nothing else; its own writes and rows start
    nothing (see "app-shell-78"). It is the owner's tap for the write grant too (app-shell-99; owner, 2026-12-21): in the automatic mode, without `MANAGE_MEDIA`, its write may send the write request and the system shows its own dialog, as the song view's other writes do (SPEC-write-grants, "R4").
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
  a death between leaves only a file without a row, which `Suggestions.sweep()` removes. `putAll` writes its pictures before it takes the lock, so the lock alone does not keep the
  sweep from a picture whose row is about to come (review of 2026-12-21): the names of such pictures are in an in-memory set, `IN_FLIGHT`, from before
  the file is written until the rows are in or the files are gone, and the sweep leaves them (and their `.tmp`) alone. The sweep decides on two reads
  under the lock: the rows' names (an error ends it with nothing deleted; no rows means every file not in flight goes) and the in-flight names (a
  process that died has none, so its leftovers go); a folder that cannot be listed ends it without deleting; a row whose file is missing is dropped when read.
  Every read and change names a stamp: a row of another stamp is neither returned nor deleted.
- **The names kept (9).** `names_kept` is gone; each row became a no of the item `NAME` with **no value**, which holds
  for every suggestion of the item while the file says the same title and artist (as before: the old table never knew the
  suggested value). A no with a value holds for that value only. `NamesKept` keeps its calls and works over `declined`.
  Its old rule "Retry does not clear it" (SPEC-names 8) was replaced by 9 in release 7 (Retry forgets it, pipeline-28); since release 8 (app-shell-109, SPEC-standings 20) Start over keeps it again, like every no.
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
  `lrclib`, `musicbrainz`, `cover_archive`, `own_cover` (the file's own, made smaller) and `album_cover` (another song of the
  album; both since release 10), `measured`, `heard`, `aligned`, `cleaning`. What the owner declined for this
  file (same value, the file says the same) is not kept again; for a cover the value is the picture's SHA-256. After a plan
  is kept: `Pipeline` answers `DONE` when it carried lyrics, else what the lyrics step said, and tells the extras nothing
  (`written` is for a write); the service's aligned text is done with (`Memory.New`) and the check is over; a heard genre
  stays "found", not "written". That none of this makes the songs due again, and that a later run does not look up, align or
  measure the same again, is pipeline-27.
- **Formats of the main test.** The test (`ManualModeWritesNothingTest`) is over MP3, FLAC, a FLAC with comments, a FLAC
  with audio, M4A, Ogg Vorbis and Opus (`OggAndMp4Files.kt` builds the last three as `core/tests/support` does), with an
  `.lrc` the app owns; every format meets the job, the alignment, the check of LRCLIB's lyrics and the genre hearing, and
  each song's suggestions are asserted (the job: every item; the alignment and the check: lyrics; the hearing: genre). It
  compares SHA-256, length and time of change, and counts requests for write access and files opened for writing (none). Its
  counterpart in the automatic mode, the very same run, changes the file of every song (for the check's song its `.lrc`).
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
| **Start over** (was Retry) | all rows of the song go; the noes stay | **stay** since release 8 (app-shell-109, SPEC-standings 20; it reverses pipeline-28's "noes go", which had reversed release 5's "Retry keeps `names_kept`"); `SongRetryTest` changed with it |

As built, and the readings chosen:
- **One gate, one place per path.** The job's and the service's moving and dropping are in `GatedLibrary`, because both write only through it and
  it sees both the result and the new stamp; the owner's change, the settling and the service's `FollowingLibrary` go through
  `extrasFollow`; undo through `undoFollow`. Moving is idempotent, so a path that passes two of them moves once.
- **No deletion on the word of a stamp that may be behind.** A caller only ever touches rows of the stamp it holds. The index is
  never asked to drop rows: after a write it can name the new stamp before the memories followed, and dropping "rows of an old
  stamp" then would lose what was about to move. For that reason a change from outside does not delete anything by itself.
  The window that was left here (a second holder told `CHANGED` between another holder's write and its follow) is closed: the
  rows move inside the song's claim, before a second holder can get its turn (see "Review of phase 2, races" below).
- A cover's picture file of a dropped row stays until the next `sweep`, which runs at the start of every run and of the service.
- **Retry forgot the noes** (9, 12) in release 7, which reversed the rule of release 5 for names kept. **Since release 8 Start over keeps them** (app-shell-109, SPEC-standings 20, owner 2026-12-22), so the rows go and the noes stay; `SongRetryTest` says so.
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

### Review of phase 2, races (2026-12-15)

What was open in pipeline-28: the rows of a song follow its file from one stamp to the next *after* the write returned, so a second
holder could be told `CHANGED` in between and drop rows that were about to move; a death between the write and the follow left them
behind; and `store` checked the stamp and put the rows in separate steps.

- **The guard's "lock" is the song's claim, not a mutex.** There is no mutex around writes: `ActiveWrites.claimWrite(uri)` (and
  `claimUndo`) is a non-blocking test-and-set under the monitor of `ActiveWrites`. Whoever finds the song claimed is not made to wait:
  a write gets `NO_ROOM` ("tried again in a later run"), an undo `BUSY`. `MediaLibrary.writeOne` holds the claim from before the file is
  opened until after the media index shows the write; the undo holds its claim until `moved` has run. This is why a second holder can
  not reach a stamp that is mid-move.
- **1. The follow runs inside the claim.** `WriteGuard` takes a `moved(uri, before, after)` callback (real wiring:
  `Suggestions.moveRows`), and `MediaLibrary` calls it right after `keepStampOfWrite` and before `guard.release(uri)`, for a write
  that was written and for a copy that went back alike (a copy that could not go back is not followed, see 2). A second holder therefore either fails the claim (a write: `NO_ROOM`, an undo:
  `BUSY`; nothing dropped), or comes after the move and then reads the new stamp: its `CHANGED` drops only rows of its own, old stamp,
  and those have moved. `GatedLibrary`'s own `plans.follow` after the write and `FollowingLibrary`'s `extrasFollow` stay: they are
  the same statement again, an idempotent no-op once the guard moved (they also serve libraries that have no guard, the tests' fakes).
- **The manual mode takes the claim too.** Its gate does not write, but it reads the stamp and then stores or drops. Without the claim it
  could read the new stamp of a write that is still moving its rows, be told `CHANGED` and drop them. `GatedLibrary.store` therefore
  runs the stamp check, the store and the drop inside `ActiveWrites.whileIdle(uri)` (claim, block, release); a song that is claimed
  gets `NO_ROOM` ("tried again in a later run", nothing stored, nothing dropped).
- **Lock order, one direction only.** (a) song claim: a flag in `ActiveWrites`, set under that object's monitor; never waited for
  (no reentrance question: a caller that finds it taken goes away). The monitor itself is held briefly by `claimWrite`/`claimUndo`, and
  longer by `WriteGuard.begin` and the undo's building of the file before, which take the database's write lock (c) inside it: the order
  monitor, then (c), exists and is the only one with the monitor. (b) `Suggestions.LOCK` (one monitor for every instance). (c) the SQLite write lock of the queue's database, taken inside (b) by
  `moveRows` (one statement) and by `putAll` (one transaction). Nothing takes (a) or the monitor while holding (b) or (c), and no callback run under
  (b) or (c) calls back into the guard: the follow takes (b) then (c) and returns; `putAll`'s stamp check reads the media index (a
  query and an opened file, nothing of the guard) while holding (b) and (c); nothing that runs under (b) or (c) takes the monitor or a claim,
  so a thread holding (c) never waits for the monitor that another holds while waiting for (c). `restoreInterrupted` holds its own mutex (`lock`), takes (a) per song, and its
  `settled` callback takes (b) then (c) with (a) held; (a) is never waited for there either (`continue` on a taken song). Hence no cycle.
- **"Accept" (library-30) does not take (b).** `Suggestions.consumeIn`, `Suggestions.endItemsIn` and `Declined.declineIn` run inside the
  transaction that stores the undo step (`UndoSteps.add`), so under (c) and under the undo store's own monitor, never under (b) and never
  with a claim to take: the claim is already held by the write that runs them (the library's, from before the file is opened). A
  `putAll` or `put` of the job that comes between the card's rows being read and that transaction waits for (c) like any writer; the
  transaction deletes a row only when it is still the very row that was read (same item, same stamp, same value), so a row replaced
  meanwhile is simply not found, and the transaction ends with an error (see library-30), which rolls the step back. No cycle: nothing under (c) here
  takes (a) or (b).
- **Threads.** The owner's taps (the song view's choice, the lyrics clean-up, the undo of the list and the song view) run on
  `Dispatchers.IO`, never on the main thread; the job runs in WorkManager's worker, the service in its own loop. The follow is one
  UPDATE statement; the claim is not waited for. Nothing in this change blocks the main thread.
- **2. Death between the write and the follow, and the small row.** The safety row of a write that passed its check used to go in
  `Ticket.done()`, before the new stamp was even known. It now stays until the follow has run: `MediaLibrary` ends the ticket
  (`complete()`: row, copy, registration, and any pending row of the song) after `moved` returned. A process that dies before that leaves
  the row with its copy and the checksum of the file after the edit: the next settling (`restoreInterrupted`, at the start of the job,
  the service and an undo) finds the file byte for byte the one after the write, leaves it alone and runs `settled` with the stamp it has
  now (`settledFollow`: `extrasFollow` moves the suggestion rows and the memories from the row's stamp to the file's). Moving is idempotent.
  The undo needs nothing new: its `moved` runs inside its claim and a death there is settled by the existing "interrupted undo" rule
  (SPEC-undo 7).
  **When the write was good but the follow cannot be done now, the copy is not kept.** That is a follow that threw, a cancel while the new
  stamp is awaited, a descriptor that fails to close, an error that is not an exception, and a media index that still shows the old stamp
  after `STAMP_TRIES` reads (the old reading of "never moved" was wrong: it can only be told from a file that is gone by asking again). The
  same holds for a copy that went back (a failed check, no room for the undo step, a cancel during the edit): the file is as it was, so
  nothing is lost. `Ticket.defer()` turns the row into a small row of state `following` (`SafetyRows.FOLLOWING`; same table, same
  columns, **no new database version**: `uri`, the stamp the rows are still at, `sha_after` = the checksum the file has now, `copy` empty,
  `sha_before` null) and deletes the copy at once. Such a row never leads to a copy-back: nothing reads it as a `writing` row
  (`SafetyRows.writing()` filters by state, so `restoreOne`, the undo's `unsettled` and the orphan sweep do not see it), and there is no copy.
  It does not count against storage: `hasRoomFor` asks the volume, not the table, and the folder holds no file for it. If the checksum is
  not known (it could not be read after the edit, `shaAfter` null), no pending row is made (the `checksum` seam of `WriteGuard` lets a test fail the read): row and copy go and the rows stay where they
  are, inert for any other stamp (a later find costs one more look; a good write is never put at risk, and a file seen later cannot be
  vouched for as the one that was written).
  **A copy that could not be written back is not followed.** `restore` then leaves row and copy as they are, the song is reported as not
  touched (no `after` stamp is handed on), and the later settling (`restoreOne`) puts the copy back and follows from the row's old
  stamp to the final one. No row ends at a middle stamp.
  **Settling a pending row** (`WriteGuard.settleFollowing`, in `restoreInterrupted` per song under the claim, and for the song to be
  written before every write, `settlePending`; it never writes to the file and never waits):

  | the file | the row |
  |---|---|
  | gone, or the row has no checksum | deleted |
  | has the row's stamp | kept: nothing to follow yet; the file is not read (no checksum at every start for a stamp that says nothing happened) |
  | has another stamp, and the checksum is the row's | `settled(row, stamp now)`, then deleted |
  | has another stamp, and another checksum (the owner, another program, an undo changed it) | deleted, nothing told |
  | has another stamp and cannot be read now, or `settled` threw | kept for a later settling |

  A second write of the song, or an undo, while a row waits works: the claim does not look at the row (a pending row is not a `writing`
  one). The write first tries to settle the song's pending rows (`settlePending`): a row whose stamp is not the file's is followed or
  deleted by the table; one at the file's stamp stays, and then its stamp is the one this write starts from (the write only starts when
  the file's stamp is the caller's). The write's own end then covers it: `complete()` deletes the song's pending rows after moving the
  rows from that same stamp; a `defer()` replaces them in one transaction (`SafetyRows.pend`). So two late writes in a row leave one row,
  at the first stamp, with the last checksum, and the rows at the first stamp end at the last one.
  **A row that cannot be settled never stops a write.** The file cannot be read, `settled` throws, the database fails: it is logged and
  the write goes on with its own result. The row is replaced or deleted only when that write ends (`complete()` or `defer()`), and stays
  if the write never began (a caller whose stamp is behind gets `CHANGED`, and the row waits for a later settling). If the write then
  completes, what the old row stood for may stay behind at its old stamp: the suggestion rows, and the stamp-keyed memories of
  `pipeline`, `identify`, `cover`, `tempo`, `quality` and `genre-mood`, the covers the swipe found, and the queue's kept stamp. All of
  those read a row of another stamp as "nothing remembered" and are found again; the noes (`Declined`, keyed by song, item and value,
  not by stamp) are not touched. An undo that comes while a row waits changes the file: the row is then deleted at its next settling
  without a word (or stays if the undo gave back the very stamp); the rows of the old stamp stay inert, as after any change from outside.
  A row at an unchanged stamp stays until the file's stamp changes or a write ends it; it is one small row per song at most.
  **A caller whose stamp is behind does not drop rows that wait for a follow.** The manual gate, told `CHANGED` (at its first look or
  inside the store's transaction), drops the rows of its own stamp (`dropStale`) unless a pending row waits for that song at that stamp
  (`GatedLibrary.followWaits`, real wiring: `SafetyRows.following`): then the rows are about to move to the stamp the file has now and
  are not stale. No collision with a plan stored meanwhile at the new stamp: the suggestions' key is (song, item), the stamp is a column,
  so a plan stored at the new stamp replaces the old row of the same item, and the later move (`UPDATE ... WHERE stamp = old`) only
  touches what is still at the old stamp, items that no plan replaced; a newer row is never replaced by a move. A pending row that can
  never be settled leaves such rows at the old stamp, inert, until a plan for the item replaces them or a sweep removes them.
  Every other way out of a ticket (an error that is not an exception between the row and its end) `abandon()`s it: row and copy stay for
  `restoreOne` to judge, because nothing is known of the file. A settling in this process cannot run before the claim is let go, which is
  after `defer()`/`abandon()`: `restoreInterrupted` takes the claim per song and leaves a claimed one (`continue`).
- **3. `store` is one transaction with the stamp checked inside.** `Suggestions.putAll(items, current)`: the pictures of covers are
  written to their files first, outside the lock and the transaction (a file write is slow, and the stamp is to be read as late as can be;
  they are removed again when the plan keeps nothing). Then, under `LOCK` in one SQLite transaction, its first act is `current()`, which
  reads the file's stamp now (through the gate's `openForReading`; the gate has looked once before, to answer `CHANGED` and drop the rows of
  the caller's stamp, so a manual write reads the file twice). So the stamp is read, and the rows are written, under the lock and the
  transaction; that is the one thing read there (a query and an opened file, nothing of the guard). If the file is not at the stamp of the
  plan (or is gone), nothing is stored. The stamps are three numbers (size, date, generation) with no order we can rely on (a copy put back
  can have any), so the rule is "the stamp the file has now", not "newer wins": a plan for a stamp that is not current stores nothing, and a
  row of the current stamp never loses to a plan of another. A row of an older stamp for the same song and item is replaced by the plan of
  the current one (it was inert). Pictures of replaced rows are removed after the commit. `GatedLibrary` answers `CHANGED` (and drops the
  caller's stamp's rows) or `GONE` for a plan that was not stored for that reason. **A read that fails** with anything but "gone"
  is not taken for a missing file: the song gets `NO_ROOM` and stays for a later run (it used to read as `GONE`, which the caller counts as
  done). Gone is exactly: `MediaLibrary.openForReading`'s `IllegalStateException` (the index shows no row), or a `FileNotFoundException`.
  `MediaStoreFiles.openRead` told a provider that gave no descriptor with the same `IllegalStateException`, so a file that could only not be
  opened for now read as gone (2026-12-16); it is now an `IOException`. The only caller that tells the two apart is `GatedLibrary.storeOne`;
  every other caller of `openForReading` or `openRead` catches `Exception` and treats both as "cannot open now".
- **Tests (no sleeping; latches and fakes).** `WriteFollowTest` (library): the follow runs while the song is held and its safety row is
  still there; a second writer meanwhile gets `NO_ROOM`, an undo `BUSY`, the stale caller after it `CHANGED` and the moved rows stay; the
  state a death leaves is settled by a new start, and again idempotently; a follow that threw (an exception, an error), a descriptor that
  fails to close, a late index and a cancel (while the stamp is awaited, and during the edit) leave one small row and no copy; three late
  writes of three songs leave three rows, no copy, and the next write still gets its room; a late index at the next settling keeps the row
  and does not read or write the file, a later one follows; a file changed by someone else, or gone, is never written to and takes the row
  away; two late writes in a row, and a write after the index caught up, end the rows at the last stamp; a copy that could not go back is
  not followed and a later settling ends the rows at the final stamp; a check that throws an error leaves no registration.
  `UndoWriteTest`: the no-undo-step branch follows inside the claim and, when the follow throws, leaves the small row with the checksum of
  the file as it was. `UndoTakeBackTest`: an undo while a row waits works. `SuggestionStoreRaceTest` (pipeline): the manual gate waits out
  a claimed song, a file that changes between the gate's check and the store stores nothing and leaves the newer rows alone, a plan
  rolls back its earlier rows when a later one fails (a trigger refuses the second insert), the picture is written before the stamp is
  looked at and removed when the plan is not current, and a read that fails for now is `NO_ROOM`, not `GONE`, and rows that a pending follow is about to move are not dropped for a caller whose stamp is behind (a plan at the new stamp and the later move do not replace each other's rows). `WriteFollowTest` also: an unreadable checksum, a row that cannot be settled (settled throws, the file cannot be read) never stops the write.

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
  `forget` and `endItems` delete the row (`dropRows`, which nothing called any more, is gone since 2026-12-31). Nothing else holds a copy that could be behind. A no on the cover (9) is for the
  picture's checksum and has no notes.
- **Schema.** Version 17 is not released and on no phone, so the column is in version 17's `CREATE TABLE` and in the 16 to 17 step; there
  is no version 18.
- **Main test (`SelfWritesTest`).** A result with a cover, `replaced` and two album songs, and one with a stand-in, go through the gate
  in the automatic mode (what the fake library gets carries the notes) and in the manual mode (read back with `plannedOf`); the notes
  and the rebuilt `ExtrasFound.Write` agree. `PipelineExtrasTest` holds that the job's result carries them.

### Release 7, the repair at start (2026-12-16)

The repair is `WriteGuard.restoreInterrupted` (and `restoreOne`, `settleFollowing`), run at the start of the app, the job and the alignment
service and before an undo. A write of the automatic mode, an owner's write or an undo can be interrupted (process killed, battery empty),
and the owner can switch to manual before the next start. Nothing in the repair asks the mode, and nothing may: the promise of the manual
mode is that the app by itself changes no byte of a song, and the repair is not the app's own find but the end of a write that had begun.

**The rule (owner, 2026-12-16).**

1. **Finishing is allowed in the manual mode, adding is not.** The repair puts the song back as it was (a copy over a damaged file) or leaves
   a good write alone (the app's own with its undo step kept, or someone's later one). A write whose undo step was not kept whole is put back too (owner, 2026-12-16): without the step the owner could not take it back. It never adds a find of the app: it starts no write, never makes the
   interrupted edit again, never turns it into a suggestion. The edit is found again by a later run, which in the manual mode stores it as
   a suggestion (7 below).
2. **Write access only for a copy that goes back.** The file is read through a descriptor for reading and judged (the checksums, then the
   decoding, SPEC-library, "A row found when the app or the job starts"). Only a file judged damaged is asked for write access and opened
   for writing, and it is judged again on that descriptor. *Changed 2026-12-18 (SPEC-write-grants, "As built in the second slice"; owner not asked):* "asked" is now `hasWriteGrant`, a question to the system, never a request (the system blocks a request from the background, and the repair runs at the start of the process whoever started it); the open is tried once; the pass of the visible app takes the grants of the files with an unfinished write and then runs the repair. A whole file (the app's own write with its step kept, or as before the write, or someone's later one) gets
   no request, no open for writing and no wait for the media index; its row and copy go, also while no grant is there. The app's own edit without its whole step is judged damaged in this sense. A damaged file
   without a grant stays damaged, with its row and copy, for the next start; nothing else is made of it.
3. **The new stamp of a restored file is the app's own doing.** A file that went back, or a good write left alone, shows a stamp that is
   not the row's: the settling tells `settled(row, stamp now)`; when the media index still shows the row's stamp, nothing is waited for: the copy goes and the small `following` row (checksum of the file now, an undo's row keeps its "before") stays until a later settling sees the new stamp. It tells `settled`, which keeps the stamp for the queue (not a change from outside, the song is
   not queued again), moves the memories of the song and its suggestion rows to it (`extrasFollow`, or `undoFollow` when the row is of an
   undo). A file that is not the app's (another program changed it and it is whole) is not told: the song is new to the app, and the rows
   of the old stamp stay inert (rule 13 of this spec).
4. **What stays as it was:** the noes (not tied to a stamp), the undo steps (a repaired write has none unless its check had passed; an
   interrupted undo keeps its step, and the owner's next tap books it: `restore` finds the file as it was and only books), the `.lrc`
   (the repair never creates, changes or deletes one), the suggestions (they move to the new stamp, none is made or dropped).
5. **A small `following` row** is settled by reading only (SPEC-suggestions, "Review of phase 2, races"): never a write, in any mode.
6. **A stray built file of an undo** (the file before, half built, no row yet) is a copy without a row and is deleted; the song is untouched.
7. **After the repair in the manual mode** the gate still stores plans as suggestions and opens nothing for writing.
8. **A write never begins over an unfinished one** (2026-12-18, as built; owner not asked). Before an accept, "Accept all", a single accept, the owner's change, the job's or the loop's write opens a song for writing, `MediaLibrary.writeOne` settles that song's open `writing` rows first (`WriteGuard.repairFirst`, the repair of this section, with the grant its caller took at the tap). A song whose row is still open afterwards (no grant) is not written and nothing is touched: `REFUSED`; the safety copy stays the file before and is never replaced by a copy of the damaged file. After a repair the edit meant for the old stamp ends `CHANGED`. Found before the change: with a grant, the write copied the damaged file as its safety copy and wrote over the damage (`RepairComesFirstTest`).

**The states** (since 2026-12-18 the column "Write access asked" reads: the grant is *looked at* with `hasWriteGrant`; no request is ever sent by the repair; "refused" means: no grant, so the row and the copy stay until the visible pass has taken it; a process dies in each; the next start is a new set of objects over the same database and files, the mode is manual; the
test builds each state with the real write path up to that point, over a real FLAC and a real MP3, `RepairAtStartInManualModeTest`):

| State at the death | The file after the repair | Write access asked | Row, copy | Undo step | Stamp / memories / suggestions |
|---|---|---|---|---|---|
| Before the edit began (row and copy, file untouched) | as before | no | go | none | stamp unchanged: nothing to tell |
| In the middle of the edit (file cut short, or new start and old end) | as before (copy over it) | yes, once | go | none | told: the queue keeps the new stamp, rows follow |
| After the edit, before the check | **as before** (owner, 2026-12-16: no step, so the copy goes back) | yes, once | go | none | told, rows follow |
| After the check, before the undo step is kept (a part without its row is swept) | as before, as above | yes, once | go | none | told, rows follow |
| A later write died after its edit, an older step of the song is kept | as before that write (the older step does not count) | yes, once | go | the older one stays | told, rows follow |
| The edit is in the file, another program changed it since and it is whole | theirs, left alone | no | go | none | not told |
| The edit without its step, the copy is not whole | as edited, left alone | no | go | none | told, rows follow |
| The edit without its step, no grant | as edited, untouched | asked for, refused | stay for the next start | none | nothing made |
| The same states, the media index still shows the old stamp | as above | as above | the copy goes, one small `following` row stays | as above | told by the next start that sees the new stamp; an undo's row (also after its copy went back in this settling) keeps its "before" in the small row, so that the undo's follow runs |
| After the check, before the stamp is known | as edited | no | go | one, kept | told, rows follow |
| After the stamp, before the follow | as edited | no | go | one, with its stamp | told from the row's stamp, rows follow |
| A small `following` row waits | as edited | no | the small row goes | one | told when the stamp differs and the checksum is the row's |
| During the copy-back, the file emptied or half written | as before (the copy goes over it again) | yes, once | go | none | told, rows follow |
| During the copy-back, all written, row still there | as before, left alone | no | go | none | told, rows follow |
| An undo, its file before half built, no row yet | as the app wrote it | no | the stray file goes | stays | none |
| An undo, row and copy made, file untouched | as the app wrote it (the undo is not finished by the start) | no | go | stays | none |
| An undo, during the copy-back (emptied, half) | as before the write (the undo's file before goes over it) | yes, once | go | stays; the owner's next tap books it | told as an undo (`undoFollow`) |
| An undo, all written, row still there | as before the write, left alone | no | go | stays; the next tap books it | told as an undo |
| Another program changed the file after the death, and it is whole | theirs, left alone | no | go | none | not told; rows stay inert at the old stamp |
| A damaged file, no grant | damaged, untouched | asked for, refused | stay for the next start | none | nothing made |

**An undo's row is never an unkept edit.** The row of an undo leads from the edit to the file before (its "before" is the edit, its "after" is
the original), and its copy is the original. `unkept` leaves it alone when a step of the song leads the other way, and also when the copy's
checksum is not the row's "before" (an edit's copy is), so an undo whose step is gone is not reversed either.

**A narrow case that remains.** "Delete undo data" (`UndoStore.clear`, from the settings) does not settle unfinished writes first. The app
settles them at its start, before the owner can reach the settings, so the case needs a start that could not settle (no read permission, or
no write grant for a damaged file) followed by "Delete undo data" before the next start. A write whose step was kept then reads as unkept at
the next settling and is put back: the song is as before the write, reverted and not lost, and a later run finds the same edit again.

**Tests** (`RepairAtStartInManualModeTest`; no sleeping, the states are built by the real calls and stopped): every row of the table above in
both formats, asserting the bytes of the file, the number of requests for write access and of opens for writing, that no `.lrc` was
touched, that no row, copy or pending row is left, the undo steps, that the suggestions are the same and at the stamp now, that the no
stands, that the stamp is kept; a second start changes nothing; a whole file needs no grant and no wait; a damaged one without a grant is
left and put back at a later start; and after the repair the manual gate stores the edit as a suggestion and opens nothing for writing.

### library-30, Accept for one song (2026-12-16)

The part below the screens (`shell/owner/AcceptSuggestions.kt`; the buttons are app-shell-74). `AcceptSuggestions.accept(song, stamp, saw)`
puts the ticked suggestions of the song at `stamp` into one `SongResult`, together with what the owner changed in the same visit, and writes it
through the real `MediaLibrary`: the guard's copy, the check, **one** undo step, the .lrc, the media index. It is the owner's tap, so it does not go
through the gate and works in both modes; it queues nothing and starts no run (the one exception is the new name, SPEC-names 10, accepted or
the owner's own, which starts the follow-up lookups; spec 11). The work runs on `Dispatchers.IO` by itself and ends whole once begun (`NonCancellable`).

**What the tap is tied to: `Saw`.** The view hands over what the card showed: per shown item the key of its row (`keyOf`: the suggested value; for a
cover the SHA-256 of the picture, never the name of its file), the items ticked, the items **touched** (the owner changed the default tick) and the
owner's own `OwnersChoice`. A row that was not shown (found while the card was open) is left alone: not written, not declined. A shown row whose
value is another, or that is gone, ends the tap as `CardChanged` with nothing written (nothing declined, nothing dropped; the card is read again).
The rows are compared before the claim and again **inside** it, by the transaction that consumes them (see below).

**What is written, declined, kept.** Ticked rows are written; unticked **and touched** rows are declined as noes (`value` = the key, so a cover's no is its
SHA-256; "file said" = what the real index row says for the stamp, else the row's "before"); unticked rows nobody touched stay as suggestions,
whatever their kind (spec 8). Nothing ticked is `NothingTicked` and does nothing; "Decline all" is library-31.

**The owner's own changes of the visit (spec 8).** `Saw.own` carries a cover (not "in file"), half or double tempo, the explicit mark, a name taken with
"Use" (what `OwnersChoice` holds today). They go into the same write and the same step; for the same item the owner's choice beats a suggestion: that
suggestion is **ended** in the step's transaction, not declined (as 5964a71 ends it after an owner's write). His picture is kept as the cover before the app,
the tempo and cover are remembered as his (`OwnersWrite.remembered`), a name starts the lookups. A picture he chose that cannot be had is
`OwnersPictureMissing`, nothing written. With only his changes and nothing ticked the existing way stays responsible: app-shell-74 calls
`OwnersWrite.keep` (`keepOwnersChoice`) then, and `accept` for any tap with something ticked, with `own` set.

**Result type** `Accepted`: `Written(written, declined, waiting, lrc, own)`, `LrcOnly(lrc, declined, waiting, ownNotWritten)`, `NothingWaiting`, `NothingTicked`,
`CardChanged`, `OwnersPictureMissing`, `Behind`, `Changed`, `Gone`, `Refused`, `Busy`, `NoRoom`, `Failed`, `Unclear`, `Unsupported`.

**One write, one undo step, nothing twice.** (1) The song's claim (`ActiveWrites`) is taken by the library for the whole write; a second tap at once finds it
taken and is `Busy`: told by the library itself (`WriteOutcome.claimRefused`), not guessed from a result that also means "no room". (2) The view's
stamp and the file's own are compared inside the claim (`CHANGED` otherwise). (3) The undo step, the consumption of the accepted rows, the ending of the
owner's items, the noes and the "last run" counter are **one SQLite transaction** (`SongResult.alongsideStep`, run by `UndoSteps.add`; for an .lrc
alone `alongsideLrcOnly`, run by `UndoStore.recordLrc`). Each row goes only when it is still the very row that was read (`consumeIn`: same item, stamp and
value); when fewer rows went than were taken the transaction **throws**, the step is rolled back, the file is put back, and the tap says `CardChanged`
(told by a flag the transaction sets, not by the library's "no room"). No new database version. (4) A tap with a stale stamp finds no rows
(consumed, or moved on with the file) and is `NothingWaiting` or `Behind`, never a second write; the library's `CHANGED` for a second tap that came
second is read under the song's claim: no rows left at the view's stamp means the app's own write took them (`NothingWaiting`, or `Behind` when rows wait at
the file's stamp), never "changed by someone else"; only rows still waiting at the view's stamp, with no follow pending and none at the new stamp, are an outside change (`Changed`, the view's rows go).
(5) A follow that is pending for the song (the media index showed a write late) is answered `Behind` before anything is opened.
(6) An error out of the library is not reported as "file as it was": the rows the tap took are looked up; all gone means the step was kept
(told as written, bookkeeping done), else `Unclear` (the repair at the next start settles the file).

**Kinds of file whose tags the core does not write (`TagsError::Unsupported`, e.g. WAV).** Verified in the code: in the automatic mode the library refuses the edit,
leaves the file alone and still places the .lrc (`MediaLibrary.write`: `WRITTEN or UNSUPPORTED`); the job then remembers the song as failed and does not count the lyrics
done. In the manual mode the gate keeps a plan for such a song like for any other (no check of the kind), so these songs do get all suggestions. Accept does what the
automatic mode does: ticked lyrics count as accepted once the .lrc is placed: the lyrics row is consumed and the unticked touched rows are declined **in the
.lrc's own undo step** (one transaction), the result is `LrcOnly`, the other ticked items and everything else untouched still wait, the lyrics are remembered as
done, and `UNDO` follows the existing rule for a .lrc of its own (it takes the .lrc back; nothing else is in the step). A tap with these lyrics again finds the row
gone (`CardChanged` for the old card, `Unsupported` for a fresh one). Without ticked lyrics (or a text to place) nothing is written: `Unsupported`. A foreign .lrc
that is kept leaves everything waiting (`Unsupported`). The owner's own changes cannot be written either and are listed in `ownNotWritten`.

**The instrumental placeholder** is the app's own text, not LRCLIB's: it is never queued for the phone's check of LRCLIB's lyrics. Verified: the manual mode kept
it under the source `lrclib`, so an accepted one would have been queued. Now `Pipeline` keeps it under the source `instrumental` (the same decision as `checkable`),
and Accept checks only a text from `lrclib` that is not `instrumentalLrc()`, which also covers rows kept before the distinction.

**Failure table** (each is a test; nothing is written twice or lost in any):

| Case | Result | File | Waits afterwards |
|---|---|---|---|
| Write access refused | `Refused` | untouched | all suggestions, no noes; the next tap asks again |
| No room for the copy or the step | `NoRoom` | as before | all, no noes |
| A job, the service or an undo holds the song (before or at the claim) | `Busy` | untouched | all, no noes |
| The card is not what waits (a row replaced, added in its place, or gone) | `CardChanged` | untouched | all; nothing declined |
| A row replaced between the look and the claim | `CardChanged` | put back, no step | all, the newer row among them |
| The file changed meanwhile, the rows are not at its stamp and no follow waits | `Changed` | theirs | the view's rows go; the noes stay |
| The view is behind the app's own write, or a follow is pending | `Behind` | untouched | everything; nothing dropped |
| The second tap, the first has taken the rows | `NothingWaiting` (`Behind` if some wait at the new stamp) | the first's | what the first left |
| The file is gone | `Gone` | none | all (the indexer judges) |
| The check failed, the copy went back | `Failed` | as before | all, moved to the new stamp |
| A kind of file the core does not write, lyrics ticked | `LrcOnly` | untouched, .lrc placed | the rest |
| Same, no lyrics ticked, or a foreign .lrc | `Unsupported` | untouched | all |
| The owner's picture cannot be had | `OwnersPictureMissing` | untouched | all |
| An error out of the library, rows gone | `Written` (read from the database) | edited | what the step left |
| An error out of the library, rows still there | `Unclear` | not known | all |
| Nothing ticked | `NothingTicked` | untouched | all, no noes |

**Deaths** (the next start is a new set of objects over the same database and files; `AcceptSuggestionsTest` builds each state from the real
guard's calls and runs `restoreInterrupted` and `sweep`):

| Died | In the file | Waits at the next start |
|---|---|---|
| before the write began | as before | all, no noes, no step |
| in the middle of the edit | put back | all, no noes, no step |
| after the edit, before the check | put back (repair: no step) | all, no noes, no step |
| after the check, before the step | put back | all, no noes, no step |
| in the step (the part stored, the transaction not) | put back | all, no noes, no step |
| after the step (rows consumed, noes given), before the stamp is known | edit stays | only the untouched difference; the noes; one step |
| after the stamp, before the follow | edit stays | as above |
| after the follow, before the row went | edit stays | as above |
| the follow threw, a small `following` row waits | edit stays | as above; the next start settles the row |
| the media index was late, a small `following` row waits | edit stays | as above; the next settling moves what waits to the new stamp |
| after the write ended, before Accept's bookkeeping | edit stays | as above; the memories, the cover's bookkeeping, the owner's remembered choices and the new-name lookups are lost, as after the job's own death at the same point, and found again by a later run; nothing is written twice |

**The undo of an accepted write** gives the file back byte for byte (every format, `UndoTaker`), takes the .lrc back, and leaves the rest as spec 12 says.

**Open questions for the owner.** (1) The first-class "touched" is the card's to report: what the owner changes of a default tick. (2) An item of the owner's own
changes (a cover swipe, half or double tempo, a name) ends its suggestion even when the suggestion was not ticked or not shown. (3) For a file the core does not
write, the other ticked items stay as suggestions although the owner ticked them (they cannot be written); the card should say so. (4) An open or closed write
descriptor with nothing written may or may not change the media index's stamp on the phone; the library opens the file before it compares the stamps, so a tap
that comes second can leave that stamp moved without a write (the app then sees an outside change at the next stamp compare, as for any such write); to be seen on the phone.

**Tests** (`AcceptSuggestionsTest`, `AlongsideTheStepTest`, `PipelineTest`, `LibraryWorkerTest`; no sleeping, everything awaited): every item in MP3, FLAC, M4A, Ogg Vorbis and Opus through the
real core with one write and one step, the undo giving the same bytes; each item alone; partly ticked and touched; the card compared (row added, replaced at the same stamp, replaced inside the claim, gone, a cover by its picture);
both modes; every failure above; the .lrc alone for a real WAV file with and without an index row; the owner's changes merged; the noes by stored value and the real index row's "said"; ten deaths and a late media index in two formats; a second
tap, two taps at once (also refused at the claim itself, not by the look at the song); the thread the work runs on; errors out of the library.

### library-31, the noes (2026-12-16)

Most of the noes existed already (the store, `SettledItems`, the noes `AcceptSuggestions` gives, Retry, the names kept); library-31 added "Decline all"
below the screens, the number for the bar, the settling of a pending follow, and the tests that prove 9 for every kind of item. The buttons and the
texts are app-shell-74 and 75.

**"Decline all"** (`AcceptSuggestions.declineAll(song, stamp, saw)`, the same `Saw` and `keyOf` as `accept`; result `Accepted.AllDeclined(declined, waiting)`).
Every row the card showed becomes a no (value = its key, a cover's SHA-256; "file said" from `said(...)`, the real index row of the stamp, else the row's
"before", as for the unticked rows of `accept`), differences included; a row that was not shown stays and is named in `waiting`. It does not write to the
file, asks for no write access, makes no undo step, queues nothing and does not read the index again on success; the picture files of the declined cover
rows are deleted after the commit (`Suggestions.deletePictures`). One transaction (`Suggestions.declineRows`): each row goes only when it is still the very
row that was read, the noes are given in the same transaction, and fewer rows than were shown roll it back (`CardChanged`, nothing declined, the card is read
again). The rows are compared with the card before the claim and again inside the transaction.

**Who holds the song.** The view's stamp may be behind, so the tap never declines on its word: it takes the song's claim (`ActiveWrites.whileIdle`, never
waited for) and reads the file's own stamp read-only inside it (lock order of "Review of phase 2, races": claim, then the store's lock, then the database).
| Case | Result | Changed |
|---|---|---|
| A job, the service or an undo holds the song | `Busy` | nothing |
| The stamp is the view's | `AllDeclined` | the shown rows are noes, their pictures go |
| The view is behind the app's own write (rows wait at the stamp the file has), or a follow still waits | `Behind` | nothing; the card is read again |
| The file was changed from outside (no row at its stamp, none follows) | `Changed` | the view's rows go, as for `accept`; no no is given |
| The file is gone or cannot be opened | `Gone` | nothing |
| No row waits at the stamp | `NothingWaiting` (`Behind` when rows wait at the file's stamp) | nothing (a second tap) |
| A shown row replaced, or gone | `CardChanged` | nothing |
| The database cannot keep the noes | `NoRoom` | nothing (rolled back) |
`changed` of `accept` and this share `whenStampDiffers`. An own change of the visit (`Saw.own`) is not taken: nothing is written, so nothing of it is kept.

**The small fix of library-30.** A pending `following` row used to be answered `Behind` at every tap, since only a run or the next write settled it. Now
`accept` and `declineAll` first settle it (`pendingFollow`: the guard's `settlePending`, under the song's claim, wired in `acceptSuggestions`, the
settling never writes to the file): `Busy` when the claim is taken, `Behind` only when the row still waits (the media index has not caught up, or the
settling failed), else the tap goes on with the rows at the stamp the file has. A view that is behind still gets `Behind` once, with the rows already moved.

**The pictures of `accept`.** The pictures of the cover rows that `accept` consumed or declined are deleted after its step is kept too (`written`,
`lrcOnly`); before, they stayed until the next `sweep`.

**Bar numbers, in one place** (`shell/BarStanding.kt`; no screen uses them yet). `BarStandings.of(song, view)` gives per item of the bar a `Standing`: `WAITING`
when a suggestion that fills or mends it waits for the song's stamp (also where the file meets the item, a mend); else `MET`; else `DECLINED` when a no
holds (`SettledItems.noHolds`, the job's own question); else `MISSING`. A *differs* is never missing. The name item stands for the bar's title and artist.
`barNumbers` counts every song once: `meeting`, `settledByNo` (done only because of a no), `waiting` ("n wait for your answer"), `missing`; they add up to
`songs`, and `done` is `meeting + settledByNo`.

**Rule 9 over every kind of item** (no new code but `noHolds`): `NoesTest` (all nine items: the same value, a cover by its checksum, is not kept again and another
is; a no ends when that very item changes in the file and not when another does, or when the stamp has no row), `NothingTwiceTest` (every item of three songs
declined: ten runs of the job and the service in both modes ask, measure, align, hear and write nothing, keep nothing, and no list names a song; a change of the
genre makes only that song due, in the genre search of tags and cover), `SongIndexerTest` (rename or move with the same media id, leaving the scope and coming
back keep the noes and the rows; only a file gone from the media index loses them, 10 of the review), `SuggestionsAlongTheStampTest` and `SongRetryTest` (both held
before).

**Limits, for the owner.** (1) What a no remembers of the file is the same text as a suggestion's "before": for the cover its size, for the lyrics their kind
(none, plain, synced). A cover of the same size, or other synced lyrics for synced ones, changed from outside does not end the no. A finer text needs the
index to keep a checksum (a new database version): not done. (2) A `Saw.own` change is not kept by "Decline all". (3) A cover picture of a row that an own
change of the visit ended stays as a file until the next `sweep`. (4) Nothing tells the screens after "Decline all"; app-shell-74 reads the card and the bar again.


### library-32, "Accept all" (2026-12-16)

Below the screens (button, question and card are app-shell-75, the question when switching back to automatic is app-shell-76). Code: `shell/owner/AcceptAll.kt`
(plan, store, starter, run, scheduler, worker), `shell/owner/AcceptAllWiring.kt` (real files, the work's factory, resume at the app's start).

**What is written (rule 10, 1).** The run takes the fills and mends of every song of the index that is in scope and at the stamp the index holds, through
`AcceptSuggestions.accept` (one write, one undo step per song). A *differs* is never written: the run's `Saw` has `withoutDiffers`, and `prepare` refuses
(`CardChanged`) a card that would take one; `Suggestions.consumeIn` also requires the same `kind`, so a difference that came in place of a fill is not
consumed for the fill's sake. An untouched differs stays waiting; a song with only differences is not in the run.

**The numbers (2).** `askAcceptAll(suggestions)` is one query (`Suggestions.waitingInTheIndex`: suggestions joined to `song_index` at an identical stamp and to
the queue) and a stat for each cover's picture file; no music file is opened. `AcceptAllNumbers(toWrite, onlyDiffers)`: songs the run will write, and apart from
them songs with nothing but differences. A song out of scope, gone, or whose file moved on (its rows are inert) is in neither. `toWrite` is also the number rule 7
names for switching to automatic.

**What was confirmed (3).** The plan is the set waiting at the moment of the question, per song and item the SHA-256 of the suggested value. What joins later, or
is replaced by another value, is not written and waits for the owner (`CARD_CHANGED` when none of the song's rows is still what was confirmed). The plan is held in
two files in `filesDir/accept-all/` (no new database version): `plan` (written whole, renamed into place) and `log` (one synced line per song and one for the end).

**The job (4, 9, 10).** An expedited `OneTimeWorkRequest` (quota exhausted: runs as an ordinary one), no constraints (no charger, no network, no new permission),
unique name `accept-all`, `KEEP` for a start (so a second tap and the app's start never make a second run), `APPEND_OR_REPLACE` for the continuation after a
budget of five minutes. `AcceptAllProgress.SHARED` (a `StateFlow<AcceptAllState?>`: run, total, written, not written by reason, song in hand with its title, end)
is for the screens, `AcceptAllStore.state()` for a process that began anew. No notification is shown (it would need texts: a question below).
A run that is begun and has no end in the log is unfinished: the app's start enqueues it again, and the same run goes on with the songs that have no line. Started
twice (also at the same moment) is one run (`AcceptAllStarter`, one lock, one answer `AlreadyRunning`). Switching the mode meanwhile does not stop it: the run
reads neither mode nor scope. The run queues no song; only an accepted name asks for its lookups, and `FollowUpOnce` turns a thousand of them into one follow-up
run at the end.

**Cancel (5).** A marker file; the run looks at it between two songs and ends `CANCELLED`. A write in the middle is never cut. What was written stays. A cancel with
no run at work does nothing; the next run forgets an old marker.

**One run for SPEC-undo 5 (6).** `UndoSteps.reserveRun()` gives the run its number, higher than the counter and every earlier reservation, without moving the
counter; every step of the run carries it (`SongResult.run`). The job's `nextRun()` goes past reserved numbers. `LAST_RUN` is the highest number a step ever
carried. So "Take back the last run" takes back this run, and nothing else, whether it was killed and went on, cancelled, or the job wrote meanwhile (the job
then has the lower number; a job run that begins after the reservation is a later run and is the last one, which is the rule's wording "the latest run"). A song
the job or the owner wrote after the run keeps its newer step, as for any run.

**Beside the job and the service (7, 11).** Nothing is waited for and no lock is held between songs; `Busy` (claim taken) and `Behind` songs are put back and tried in
a later pass of the same run, four passes in all with a pause before each (2 s, 4 s, 6 s), then recorded `BUSY` or `BEHIND` with their suggestions kept. The other
songs go on meanwhile. The job's own songs are never held up: the claim is a test-and-set. The run ends a pass when its budget is over, so the job is not held.

**Killed in the middle (9).** The state of a song is its line in the log, written after the write has ended. A death before the write: the song has no line and is done
again. A death between the write and its line: the song has a step of this run (`UndoSteps.hasStepOfRun`), so it counts as written, not written again (the
confirmed rows are gone, so `accept` would find nothing). A line cut off by the death is ignored. The progress is read from the log.

**How a run can end.**
| End | When | Songs left |
|---|---|---|
| `DONE` | every song of the plan has a line | none |
| `CANCELLED` | the owner tapped Cancel | wait, untouched |
| `NO_WRITE_ACCESS` | no write access to the music files at the start (nothing tried, no request), or after a `Refused` song the general permission (`permitted()`) is gone | wait |
| `NO_ROOM` | three songs in a row without room, and the volume could not take the smallest song left (twice its size) | wait |
| `BATTERY_LOW` | not charging and the charge low, checked before each song | wait |
| budget over | five minutes of this call | the work asks for its continuation (not an end) |
| process killed | any time | the app's start takes the run up again (not an end) |
| `UNREADABLE` | the plan or its header cannot be read (another version, a bad number, an unknown item, a cut line): the run ends at the next start of its work, or at the next tap on start; what it wrote stays and can be taken back; a new run may begin at once | wait |
| `INTERRUPTED` | three starts in a row without a song more done (the record cannot be kept, or a song kills the process): the fourth ends it | wait |
| record cannot say its end | the end line cannot be written: the files of the run are deleted; if that fails too, this process counts the run as over (its state says how it ended) | as the end says |

| Song | Told as | Its suggestions |
|---|---|---|
| written (also an .lrc alone) | `WRITTEN`, `LRC_ONLY` | consumed |
| none that was confirmed waits | `NOTHING_WAITING` | as they are |
| what waits is not what was confirmed | `CARD_CHANGED` | stay |
| the file changed from outside | `FILE_CHANGED` | go (rule 13) |
| gone | `GONE` | go with the song |
| write access refused | `REFUSED` | stay (the run goes on while the permission is there, without a limit) |
| held at every pass / index behind at every pass | `BUSY` / `BEHIND` | stay |
| no room | `NO_ROOM` | stay |
| the edit failed, or any other error for this song (the database, a file) | `FAILED`, `UNCLEAR` | stay (`UNCLEAR` is for the repair) |
| not a kind that is written | `UNSUPPORTED` | stay |

**A run that cannot go on (review of library-32).** Nothing leaves a run `unfinished` for good. `AcceptAllStore.load` throws `UnreadableRun`; the run ends it `UNREADABLE`
and `AcceptAllStarter.start` does the same when it finds such a run, then begins the new one. Everything done for one song is guarded (`CancellationException` passes); the store's own
errors (`record`, `end`, `begin`) end that start as `Ran.Failed` / `Started.Failed`, never as an exception out of `start`. `AcceptAllStore.noteStart` counts starts without progress
(memory of the process, and the file `tries`); the fourth ends the run `INTERRUPTED`. When the end line cannot be written, `endAnyway` deletes the files, and when that fails too the process
counts the run as over (lost with the process: another start then finds the plan and ends it again by the count above). A tap on start while a run is unfinished and WorkManager has
no work of it queued or running asks for the work again (`AcceptAllStarter.workQueued`), and so does the app's start (`KEEP`); `startAcceptAll` asks WorkManager, so call it off the main thread.
A refused song is told for that song; only when `permitted()` is gone after it does the run end. `PlannedSong.stamp` is kept for its size (the volume check above); the run reads the
song's stamp from the index again. A song that only got an .lrc but has no undo step (the .lrc was not changed) is, after a death between its write and its line, counted `NOTHING_WAITING`,
not written: not told apart, since no step of the run says it. `waitingInTheIndex` looks at the cover files after it let go of the store's lock.

**As built (app-shell-74, 2026-12-16; drawing `release7/song-manual.html`; `SongSuggestions.kt`, `SongSuggestionsCard.kt`, `SongController`).**
- *The card* ("Suggestions") stands where the names card stood (before the facts). One line per row of the song's current stamp: kind word ("fills", "repairs") or the
  amber "changes what is there" for a *differs*; "before → after" (before struck through, after bold; a missing before is "empty", "none", or "no cover"); the source in
  words (also "same album" for year and track, and the app's own for tidied names, heard, measured); covers as two pictures with their sizes; lyrics as "none →
  synchronised" with a button "Read n lines" (a dialog lists them). Fills and mends are ticked, differs are not. A line is a toggle (checkbox role, 48 dp or more);
  its TalkBack text reads label, before, after and source. The count above it ("4 of 5 are ticked") and the buttons follow the ticks. At a font scale over 1.3 the two buttons
  stand one above the other.
- *Where the ticks live.* In `SongController` (`SuggestionCard`), so they survive a rotation like the tempo or the chosen cover; a process death drops them (as it drops the
  other unsaved choices; Claude's choice of 2026-12-16, for the owner to overrule). The card is joined, not replaced, when the index or the rows change: a shown line keeps its place and tick when item
  and key are the same; a line whose row was replaced stays in its place with the default tick; a line whose row is gone goes; new items are appended, unticked only if they are
  differs. `Saw` holds only what was shown.
- *How it fits the saving.* The song view keeps its own changes (the cover chosen on the pager, "explicit", the tempo) in the controller and wrote them on `leave()` through
  `keep` (one write, one undo step). That stays for own changes alone. With "Accept" they are put into `Saw.own` and written together with the ticked lines; the `Saw` is built on the calling thread before the write starts; when the result is `Written` the controller forgets only the parts that `Saw` held and only while each is still the same value (a tempo, mark or cover changed during the write stays and is written the usual way on `leave()`). The flag that says a tap runs is cleared in a `finally`, so the card never stays "working". `leave()` during a running tap does not write at once and does not cancel the tap
  (`NonCancellable`); afterwards the own changes are written if the tap did not take them. A tap while another runs is ignored (`AtomicBoolean`). An own choice for an item
  that is also suggested (cover, tempo) is shown on its line ("Your own choice on this page replaces this suggestion"), its tick is locked and it is not in `ticked` or `touched`.
- *"Decline all"* calls `declineAll`; the owner's unsaved changes stay in the controller and are written on leaving.
- *Results*, each a short sentence in both languages, told in the card's note (a live region) with the card, the bar and the list read again: `Written` (plus: own changes
  included, unticked ones declined, others still waiting, the undo where the view offers it), `LrcOnly` (only the lyrics were saved; the rest stays), `AllDeclined`,
  `CardChanged` (read again, ticks kept where the line is the same), `Behind`, `Changed`, `Gone`, `Refused` (with "Allow", the existing way to the permission), `Busy`,
  `NoRoom`, `Failed`, `Unclear`, `NothingWaiting`, `NothingTicked`, `OwnersPictureMissing`, `Unsupported`. An error out of the desk is told as `Unclear`.
- *The bar* says "n of m · k points wait for your answer" in the song view while rows wait (a waiting point counts as fillable, not met); the list's rule 15 is app-shell-75.
- *The name that differs:* the producer is in SPEC-names 8 (`NameDiffers`); the list counts the rows of every kind at the stamp the index holds (rule 15), so the row's number and the card never disagree (the line `WrongNames` of release 5 is gone). The card's line for it is "before → after" with the amber "changes what is there" and the source; the source line tells the reason as in release 5 (title and artist swapped, spelled differently, recognised by its sound), derived from the file's names and the suggested names by the same function that decides it in SPEC-names 6 (`suggestionKind` in the core; a row from `heard` is "recognised by its sound"); no new column. A tidied name (cleaning) has none.
- *Texts speak as the app* ("die App"/"the app"), never as "I"/"ich", in the footnote and the results; the button says "One moment…" while any tap runs. Sizes ("500 × 500 px") use no-break spaces; at font scale over 1.3 the two covers stand one under the other and their captions are centred. The list reads again after the start's `syncAll` (it signals when a row changed).
- *Deviations from the drawing* (cautious way): German "abwählen" for "abhaken" in the footnote, which says "Was du abwählst, schlägt die App nicht noch einmal vor; ein Unterschied, den du nicht anhakst, bleibt stehen" (a no is given to what was ticked by default and unticked; a difference that is not ticked is untouched and stays); the source icons are the app's own (a note for what the app did or heard itself, the globe of the genre card for web services); card colours from the theme
  (`surfaceContainer`, `surface`) rather than the drawing's exact tints.
- *Tests:* `SongSuggestionsTest` / `SongSuggestionsGermanTest` (cases in `SongSuggestionsCases`, over a fake desk); the pictures are drawn by `SongSuggestions*PicturesTest`
  into `app/build/pictures/app-shell-74/`. `SongSuggestionsWriteTest` runs the controller over the real `AcceptSuggestions`, a FLAC file and the real guard and undo (own tempo and "explicit" in the same write and one step, a card partly ticked or changed meanwhile, "Decline all", leaving during the write, a file changed from outside, a name that differs). An own cover is not driven there (the swipe is tested elsewhere).

**Small fixes of library-31.** The early `Behind` and `NothingWaiting` answers of `accept` and `declineAll`, given before the claim, now read the index again for the
song, as the answer inside the claim does (`AcceptSuggestions.readAgain`). `BarStandingTest` holds that `meeting` equals `BarView.meets` when nothing waits and nothing is declined.

**Questions for the owner.** (1) No progress notification (needs texts and a channel); the screens show the progress. (2) The confirmed set is what waited at the question, held as hashes in
files. (3) A cover whose picture file is gone is not counted. (4) Four passes for `Busy`/`Behind`, three in a row (and no room for the smallest song left) to stop for `NoRoom`: change if too few or too many.
(5) A job run that begins after the reservation is "the last run" for the undo. (6) Whether the expedited quota and the per-song write request behave on the phone is not tried (no phone here).

### app-shell-75, the list (2026-12-16)

Drawings: `docs/drawings/release7/list-manual.html`, `list-auto.html`, `accept-all.html`; pictures `app/build/pictures/app-shell-75/` (`ListSuggestionsPictures`).

- *One truth for "done".* The list no longer asks per song. `barStandings(songs, Answers)` (`BarStanding.kt`) takes the answers read once per build (`Suggestions.waitingKinds()`: one query, no values read, a cover only by its file name; `Declined.all()`: one query) and gives every song's `SongStanding` by the same rule as `BarStandings.of`: met, waiting, declined (a no settles the item) or missing; done = every item met or declined. A song done only because of a no counts as done. `SongStanding.shownOn(view)` draws a waiting item as missing and fillable, a declined one as missing and not fillable (dashed, no gap). 3000 songs with about 1700 waiting rows: answers read in about 20 ms and standings in about 12 ms (Robolectric on the PC, `BarStandingBatchTest`; no phone figure).
- *Rows.* `SongRow.suggestions` = rows of any kind at the song's stamp (a cover only if its picture file exists), `countSuggestions` = manual mode. Manual: "<n> suggestions" with the small sign, rose, in place of the row's note. Automatic: only the sign at the row's end (TalkBack says the number); a song with only differs counts as done (rule 14). List and card can differ by such a row: the card drops a row whose value cannot be read or that has no key, while the list counts every row at the stamp without reading any value (one query, no value read, which is what keeps 3000 songs fast). This is accepted because such a row is damage that should not occur, and the effect is only that a number on a row is one too high until the card is opened, where the unreadable row is dropped and the list reads again.
- *Filter and card.* `ListState.offersSuggestions` (manual, a song has some) draws the card above the list: "<n> songs have suggestions" (with the two numbers where they differ, rule 15), the sentence that nothing has been written, "Look through" (sets the filter) and "Accept all" (not offered when only differs wait). `suggestionChip` is the chip "With suggestions": automatic mode while a song has some, manual mode only while the filter is on (the card's "Look through" turns it on; the drawing of the manual list shows no chip). The filter combines with "Only gaps", grouping, order and search (the search says why it finds nothing) and ends by itself when the last suggestion goes. It replaces the line of SPEC-names 9 in both modes.
- *"Accept all".* The tap asks `askAcceptAll` off the main thread and shows the true numbers (songs that are written; apart from them songs with only differs; the sentence where "Take back the last run" is); with nothing to write there is no question, only a note. "Accept all" in the dialog starts the plan that was shown through `startAcceptAll` (which blocks) on the io dispatcher; every answer of `Started` is shown (a run began, one is already at work, nothing to write, could not start). Both numbers have singular and plural, and the zero-differs sentence is left out.
- *Progress and end* in the card's place, both modes: "Song x of y", the song in hand, "Cancel" (stops between two songs; the card says so while it does); the state is the run's live state, else the files' (`acceptAllState`), so a run that went on with the app closed is seen at the next start. The end card says why the run ended (one sentence per `AcceptAllEnd`), how many songs were written and how many not, by `SongEnd` in plain words, how many were not reached, "Take back the last run" where the list offers it, and "OK" (forgets the record). A test enumerates every end in both languages. "Take back" stays blocked while a run is at work. The list reads again on `RunSignal` (the job, the service, every 25 songs and the end of a run) and, new, after "Decline all" in the song view; no read starts a run (Triggers).
- *Taking back from the end card* (review of app-shell-75). The end card offers "Take back the last run" only when this run wrote something AND the undo store's last run is exactly this run's number (`ListState.acceptRunTakeBack`, `UndoSteps.lastRun`); a run that wrote nothing, an older run, or a later run by the job or the service never gets the button, so the button never undoes another run than the card tells about. The check is made again at the tap (the dialog names the songs of that run, `songsOfRun`) and at the confirmation (`takeBackRun` takes only the steps of that run, and only while it is still the last); if another run came in between, nothing is taken back and the card says "This run is not the newest one any more, so nothing was taken back". Only a newer step of the same song in the instant between check and take is tolerated: such a song is skipped as having nothing of this run. The button in the top bar is unchanged.
- *The card and the files.* A read of the run's files that began before the owner dismissed the card is not shown again (`dismissedRuns`, by the run's number). "Cancel" without a run at work sets nothing and asks for nothing. The single-song and the batched standing go through one rule (`standingOf`); a no holds against the row the view is drawn from.
- *Deviations from the drawing* (cautious way): a waiting item is drawn as missing and fillable (red outline, as in the song view) and a declined one dashed; the drawing draws every missing segment dashed grey. The row's suggestion text wins over the lyrics line and the meets/missing note. The question's picture shows the dialog at the top left of the picture (the test window), not centred on a scrim.
- *Tests:* `ListStateBuilderTest`, `ListControllerTest`, `ListAcceptAllTest` (fake desk, every answer, threads), `AcceptAllTest.theListAsksStartsAndShowsTheEndOfARealRunOverBuiltFiles` (the real run over built files), `ListSuggestionsTest`/`ListSuggestionsGermanTest` (both languages, font scale 2.0, 48 dp targets), `BarStandingBatchTest`, `SuggestionsKindsTest`.

### Phone test of 2026-12-16 (evening): the card after a take-back, new finds (inferred), "queued"

Material: the tester's copies of the database and screenshots (kept outside the repository). What was found, and what was changed:

- **The card after "Take back the last run" (defect, fixed).** The end card of "Accept all" was never cleared by a take-back: `ListController.confirmTakeBackRun` and the top bar's `takeBackLastRun`
  only stored the result, so the card said "4 songs were written" for a run that was taken back, and its record (`accept-all/plan`, `log`, `tries`) was still in the app's files at the next start,
  which read it again (`readStored`). Now, when a take-back took at least one song of the card's run (the card's number equals the last run's number read before the take-back, or the run asked about
  in the dialog), the card goes at once and its record is forgotten, as with "OK" (`dropCardOfRunTakenBack`, then `dismissAcceptAll`). *Partly taken back:* the result line says how many went back and how many
  not (as before), the card goes too, because "n songs were written" is no longer true; the songs that did not go back keep their steps, so "Take back the last run" in the top bar still offers them. *Nothing taken
  back* (every song refused): the card stays, it is still true. *Another run is the last one:* the top bar takes that one back and leaves this card alone. *Killed between the take-back and the clearing of the record:*
  the stored run is read through `AcceptAllStore.stateUnlessTakenBack`: a run that ended, wrote at least one song and has no step left in the undo store (`UndoSteps.hasStepOfRun(run)`: a taken-back step is deleted)
  is forgotten and not shown. Side effect, left as it is (Claude's choice): the same holds for a run whose steps are all gone for another reason (every step taken back one by one in the song view, or removed by "Delete undo data"). It is left because such a card would offer nothing (no take-back, and "n songs were written" is no longer a state the files are in), and a rule that tells the two causes apart would need a mark in the record that nothing else needs.
  A run that wrote nothing is never judged by its steps. The undo store is asked outside the record's lock; the record is then forgotten by `AcceptAllStore.forgetRun(run)`, which compares the run's number under the lock, so a run that began meanwhile keeps its own record. The card of the same process (`AcceptAllProgress.now`) goes the same way at the next reading of the list (`dropIfTakenBack`, called by the desk's `stored`), also when the last song was taken back one by one in the song view; a partly taken back run keeps its card and record.
- **Suggestions right after a take-back (inferred from the copies, not observed; no defect found).** The rows that appear are most likely new finds of a later run of the job, not accepted or declined items that came back. Nobody saw the later run find them; this is read from the copies: in the tester's copies no suggestion row of the
  items album, year, track number or cover exists before the take-back and none was ever accepted or declined (the noes are BPM, lyrics and mood of one song and the name of another song); the accepted ones (BPM, lyrics, mood)
  stay gone (rule 12). The log of the test shows `due in a later run, no answer from MusicBrainz: HTTP 503`; the job's run counter moved from 346 to 349 (347 is "Accept all"'s own reserved number) between the copies before and after "Accept all", and
  songs that the first runs left without those items now carry them. If this reading is right, it is "the rest comes later" of rule 5 working; that MusicBrainz answered again after the 503 is inferred (no log of the later run was kept). A song that had all three suggestions accepted showed the two new ones after the take-back (track number and cover).
- **"Songtext: eingereiht" (text defect, fixed; no wasted work).** The line means "the song is in the library's queue and its memory is new", and the song was in the queue for other work (the lookups that got no answer).
  For a song whose lyrics suggestion waits or was declined, `Pipeline` looks nothing up and aligns nothing (`there(... LYRICS)`, SPEC-suggestions 5 and 7; `PipelineMemory.waiting/toAlign` leave it out), so nothing was done twice; only the text was wrong.
  The list (from the standing of the item "synchronised lyrics", WAITING or DECLINED) and the song view (`SongSources.lyricsSettled`, from `ItemsThere`) no longer show the queued line then. The sync dialog counts the songs
  that wait for *alignment* (memory "waiting"), not the songs in the queue, so "no song waits" and a row that says "queued" were two true statements about two different things; the row's wording is what misled.
- **A process killed during "Accept all" (confirmed, as designed).** A write that did not end is put back by `restoreInterruptedWrites` before the run goes on (`AcceptAllWorker.doWork`); the song has then no line and no step of this
  run, so `AcceptAllRun.one` writes it again (its confirmed rows are still there). A song whose write ended with its step but no line counts as written, not written again (`notConfirmed`, `wroteIt`). The count in the end card is
  `ends.values.count { it.written }`, one line per song, so each song counts once: 4. Tests: `aProcessKilledAfterAWriteBeforeItsLineIsKeptCountsThatSongOnceAndWritesItNotAgain`,
  `aProcessKilledAtTheOpeningOfASongLeavesItAsItWasAndTheNextStartWritesIt`. In the tester's copy the four steps of the run carry the same run number, and the gap of 130 s between the second and the third step is probably where the process was killed (inferred from the times; the run's log was not read).
- Tests: `ListAcceptAllTest` (take-back from the card, from the top bar, partly, none, another run), `AcceptAllTest` (the killed window), `ListStateBuilderTest` and `SongControllerTest` (the queued line).


### app-shell-76, the choice of the write mode (2026-12-16)

Drawings: `docs/drawings/release7/setup-mode.html`, `settings-mode.html`; pictures `/home/niklas/.local/share/tiggidy-taggidy-wip/app-shell-76/` (`ModePictures`, light and dark, English and German, font scale 1.0 and 2.0). As built:

- **Setup.** `SetupStep.WRITE_MODE` (`shell/setup/SetupFlow.kt`: `selectMode`, `confirmMode`) between the location and the MANAGE_MEDIA step. The selection lives in the flow (survives rotation); `confirmMode` stores it (`storeMode`, committed synchronously) and only then moves on. No Skip; `advance()` refuses to pass this step unmet. Closed in the middle: nothing is stored, the step shows again with "Just do it" (or the stored value, when there is one). The step is not part of `missingSteps` (list notices) nor of the settings' requirements: an update never saw it.
- **No write before the choice (cautious, not literally in rule 7).** `SettingsStore.writeMode` reads MANUAL while no value is stored and the setup is not finished; an installation with a finished setup and no stored value (an update from release 6) reads AUTOMATIC. Whether the gate reads the store at each write is unchanged.
- **Settings.** `WriteModeChoice` (`shell/parts`) is a `selectableGroup` of two `Role.RadioButton` rows (minimum 64 dp, 96 dp in the setup), shown first in the section "Work", with a sentence above it.
- **Switching to manual.** Committed at once and always, even over a pending question. From the next write on the gate refuses; a write that has begun ends. A run of "Accept all" that is at work goes on (it reads neither mode nor scope) and the note says so (`MANUAL_RUN_GOES_ON`). The job and the alignment service read the mode per write, so they write nothing after the switch.
- **Switching to automatic.** `SettingsController.setWriteMode` asks `askAcceptAll` off the main thread. No song waiting: the mode switches without a question (zero, one and several are covered). Otherwise the question (title, "The app then writes into n songs ...", Cancel / Switch). Cancel leaves manual. Switch starts `startAcceptAll` first and only then stores AUTOMATIC (a kill in between leaves manual, and the run resumes at the next start). `Run` gives the note "n songs are being written", `NothingToWrite` switches without a note, `AlreadyRunning` stays manual with a note (the run at work is told, nothing is started twice), `Failed` or an exception stays manual with a note. A repeated tap while asking or while the question is open is ignored; a newer ticket wins over an older answer (two quick switches).
- **Triggers.** `write_mode` is changed only by the setup's "Continue" and by the tap in the settings. No listener reacts to the key, so the app's own write starts nothing (tests: `SettingsWriteModeTest`, `SetupFlowModeTest`). The list reads the mode when it comes to the front, so it follows the new mode without a restart (`ListControllerTest`).
- **Texts that said the app always writes by itself** are now true in both modes: setup "Write without asking, part 1/2" is "Allow writing, part 1/2"; the MANAGE_MEDIA text; "the app can fill it" in the list marks and the settings' bar lines; the notification title "Tagging songs" is "Working on songs" (German "Songs werden bearbeitet").
- **Deviations and cautious choices (to be confirmed by the owner).** (1) The spec and the drawing have two answers, Cancel and Switch; there is no "leave them" answer, none was built. (2) The question adds a sentence about "Take back the last run" (not in the drawing). (3) The settings sentence differs from the drawing ("Sie ändert deine Musikdateien selbst" would be untrue in manual). (4) The setup note changes with the selected mode. (5) With "Accept all" at work the switch to automatic is refused with a note. (6) English names "Just do it" / "Ask first" are a first wording. (7) The question dialog is drawn at the top of the picture in the pictures test, not inside the shell's Surface.
- **The automatic mode writes what waits (review of app-shell-76; Claude's choice, which follows from rule 4: "automatic: fills and mends are written").** Without it a fill or mend that waits stayed for good in the automatic mode (`isThere` counts it as there, so nobody wrote it, and the list had no card for it): suggestions that came between the count of the question and the switch, songs an "Accept all" run could not write or did not reach (cancelled, refused, behind), and the branch without a question. `AutomaticSweep` (`shell/owner/AutomaticSweep.kt`) is called by `LibraryRun.run` after its charger check and its budget are made (`sweepWhatWaits`, `AcceptAllWiring.kt`), before any song is handed over, in every run that hands songs over, a continuation included (what is written is gone, so a repeat finds nothing). It writes from the stored rows: no new lookup, no second alignment. Per song of `askAcceptAll`'s plan it calls `AcceptSuggestions.accept`, so every check of a write is the same as for "Accept all": the song's claim, the stamp, the guard's copy and check, one undo step, the safety row, the noes (a no is no row), the memories and the index. A *differs* is never written. The steps carry the job's run number (`accept` without a number takes the counter), so "Take back the last run" takes the sweep back with the run.
  - *Mode and permission:* the mode is read before each song and again inside the write's claim (`accept(allowed = ...)`; `Accepted.Busy` and nothing touched when it says no); a switch to manual stops the sweep at that song. In the manual mode the sweep does nothing at all. Without write access in place it tries nothing; a single refusal is the song's, and without the general permission the sweep ends.
  - *Beside "Accept all":* while a run of it is unfinished the sweep writes nothing (checked before each song and inside the claim); the songs wait for a later run. A song is never written twice: the rows are consumed in the transaction of the write's step, so a second writer finds nothing waiting.
  - *Left alone:* a song the owner took back, or that failed (`PipelineMemory.isTakenBack`, `Memory.Failed`), is not written and keeps its suggestions, as in every list of due songs.
  - *Failure:* a song that fails (an error, no room, held by another write, behind, changed) keeps its suggestions, does not stop the sweep and is tried once per sweep; the next run tries it again. A sweep that fails as a whole is logged and does not stop the run's hand-over.
  - *The job's rules:* the sweep runs only where the run may hand songs over (plugged in, or "Synchronise now" with a charge left) and stops between two songs when the charger goes or the work budget is spent; the rest is for the next run.
  - *What triggers a run after the switch:* the switch to "Just do it" asks once for the ordinary run of the job (`requestRun`, the follow-up run as "Retry" asks for it; it needs no network since release 13, only its lookups do, and writes only while plugged in). Without that, the next periodic or trigger run that finds the phone plugged in does it. A sweep that found something is the only thing that triggers anything by its write, and only as every accepted new name does (one follow-up run for the new lookups, SPEC-names 10); a run that finds nothing waiting asks for nothing, so there is no loop. The job's own write (the gate, in the automatic mode) is unchanged and starts nothing.
  - *Killed during a write:* the write that did not end is put back by the repair at the next start; the song then has no step of the run and its suggestions wait, so the next run writes it.
  - Tests: `AcceptAllTest` (the sweep over built files and the real stores: a suggestion between count and switch, a cancelled and a refused run followed by a job run, a *differs*, a no, a song taken back, manual, a switch to manual at a song, `accept(allowed)`, an unfinished run, a failing song, a held song, the run number and the take-back, two runs, no loop, the budget, a kill), `LibraryRunTest` (when the sweep is called).
- **Review of app-shell-76, the rest.** (1) The result of `commit()` counts: `SettingsStore.storeWriteMode` says whether the preferences took the mode. The setup stays on its step and says "The choice could not be saved. Please try again." (`SetupFlow.modeNotSaved`); the step cannot be skipped, so no finished setup without a stored mode comes from this path. In the settings a failed switch to "Ask first" says "The choice could not be saved, so the app keeps working as before." (the mode shown is the stored one, read again); a failed store after the run began says the run goes and the app stays on "Ask first"; a failed store with nothing to write says it could not be saved. (2) Both steps of the switch to "Just do it" (the run's start and the storing of the mode) end together, in a block that leaving the settings does not cancel (still off the main thread); so does the switch to "Ask first". (3) The last tap wins in both directions: a store is made only while its tap is the newest (a ticket under the lock), so a slow older write never lands after a newer tap. (4) The setup's "Continue" stores the choice off the main thread (`SetupFlow`'s `io`); a second press while it stores does nothing. The flow's constructor still reads the stored mode on the main thread: the same preferences file is read there already for the first step's facts (`readSetupFacts`), so nothing new is read, and a lazy read would show the preselection late (a flicker). (5) `SettingsStore`'s `setupFinished` has no default any more: every caller says what it means (the real one reads the setup store; tests say `{ true }` for an installation that finished its setup).
- Tests: `SettingsWriteModeTest`, `SetupFlowModeTest`, `SetupModeStepScreenTest`/`German`, `SettingsModeSwitchTest` (controller, with gated races), `SettingsModeScreenTest`/`German`, `AcceptAllTest.theSwitchBackToAutomatic...` (real stores over built files), `SetupRouteTest`.

### app-shell-77, the notification (2026-12-16)

Drawing: `docs/drawings/release7/notification.html`. Code: `shell/owner/SuggestionNotice.kt` (the rules), `SuggestionNotifier.kt` (the notification), `SuggestionNoticeWiring.kt` (stores, `AppOpen`, `NoticeWork`), `SuggestionTap.kt` (what the tap does), hooks in `LibraryWorker`, `AlignmentService`, `acceptAllRunner` and `MainActivity`. Claude's choices, to be confirmed by the owner, are marked so.

- **What it says.** Title: "n songs have suggestions" (the list card's own text, `list_sugg_title`; "1 song has suggestions"; German "n Songs haben Vorschläge", "1 Song hat Vorschläge"). Text, as drawn: "Look through them and accept what you want. Nothing has been written into your files." / "Sieh sie durch und übernimm, was du willst. In deine Dateien wurde nichts geschrieben." (the English is a translation of the drawing's German). No song name anywhere. Channel `suggestions`, "Suggestions" / "Vorschläge", notification id 7, auto-cancel. **Claude's choice:** low importance (no sound, no pop-up); the drawing does not say, and the owner can raise it in the system's settings, which the app never overrides (the channel is created only when it is not there). The lock-screen visibility is left unset, as the other notices leave it (system default); the text has no song name, so the owner may want it public (question below).
- **The number** is the number the list's card counts: the songs with a suggestion at the stamp the index holds (`Suggestions.waitingKinds()`, the list's own answers). A test compares it with `songsWithSuggestions` (the list's count).
- **"Since the last one" (the rule).** The notice keeps in the preferences file `suggestion_notice` (no table, so no database version) the time of the last announcement and a set of keys. A key is a short digest of the song's URI plus two letters for the item (its first two; "AA" for the album artist, which begins as the album does; stamp and value are not in it). A suggestion is *new* when its key is not in the set. The set holds what was announced and what was *seen*. So: a new song or a new item of a song is new; rows that moved along to a new stamp (the app's own write, the safety rows' settling), came back after an undo or a write that was followed, or were stored again (also with another value for the same item: **Claude's choice**, the quiet reading) are not. The memory lets go of the keys of songs the index no longer has, when it is written; it does not let go of a key because its rows are away for a moment (rows are away while a write is followed).
- **Seen (Claude's choice, the quiet reading).** The app being open at all counts: everything that waits when an activity of the app is started or stopped is marked seen, and so is everything that waits when a run ends while the app is open. The opened list is not looked at. Opening the app does not take the notification away; its number is made true.
- **Within the 24 hours.** At most one *announcement* in 24 hours (a changed number is no announcement). Suggestions that come within the day stay new: at the first run end after the day has passed they are announced if they still wait and were not seen; those dealt with meanwhile are not.
- **Who triggers.** Only the end of a run announces, one call at the end, never per song.

  | Who | Announces | Keeps the number true / takes it away | Marks seen |
  |---|---|---|---|
  | The job (`LibraryWorker`, also a continuation or follow-up run, and a run that ends in an error or is stopped), at its end | yes | yes | only if the app is open |
  | The alignment service, at the end of its loop (also when stopped, on its time limit, or when the loop fails) | yes | yes | only if the app is open |
  | A resumed run of "Accept all" at the end (also the run that carries on after a kill) | no | yes | no |
  | The sweep of the automatic mode (it runs inside the job; manual mode: it does nothing) | no (automatic mode never announces) | the job's end takes the notification away | what waits counts as seen |
  | The app's own writes (Accept in the song view, the owner's taps, undo, the repair at start, `nameDiffers` at start) | no (no run ends) | at the next run end, or when the app is stopped | no |
  | The app coming to the front or going to the back | no | yes | yes |

  A run that ends while the app is open announces nothing, and not later for the same suggestions (they are seen). The suggestions that `nameDiffers` stores at the app's start count as new at the next run end when the app is not open then.
- **An empty read is not always an empty list (review, 2026-12-16).** The notification is taken away on an empty read only when the read is certain: nothing is being written, undone or followed (no write or undo of this process, no held song, no safety row in the state "writing" or "following"), checked before the read and after it. Otherwise it stays for the next refresh (no waiting, no second read); the known keys stay too. A number above zero is trusted at any time.
- **What the memory lets go of (review).** Only the keys whose song is certainly gone: the index is read (the same index the card judges by), is not empty, nothing is being written, and the key is not one of the suggestions that wait now. An empty index or an uncertain moment prunes nothing.
- **The memory and the post (review).** The memory is written first, then the notification posted. A memory that cannot be written announces nothing (the outcome `STORE_FAILED`; the next run end tries again, so there is never a second announcement the same day for want of a stored time). A post that is refused after the write gives the old time and keys back (the day is not used up); if even that fails, it is logged. `canShow` is asked before anything is written, so without the permission the preferences are not touched.
- **The service's ends (review).** The hook sits in the `finally` of the service's coroutine, guarded: an exception in it is logged, never fails a job or keeps the service in the foreground (`finish()` follows in its own `finally`). The time limit (`onTimeout`) stops the service at once; the coroutine's `finally` still runs the hook (it does not suspend, so a cancelled scope does not skip it) unless the process is killed first or the scope is cancelled before the coroutine began (the loop never ran then); in those cases the next end of a run announces. The job's hook is guarded the same way (a cancelled job runs it too).
- **It goes, and its number stays true.** The number is read again at the end of every run (job, service, "Accept all"), and when the app comes to the front and goes to the back. An *update* of a notification that is up is silent (`setSilent`, only-alert-once, the original time kept) and changes only a notification that is up, so one the owner swept away does not come back. It goes (`cancel`) when nothing waits any more (accepted, declined, all taken away by a change of files), and in the automatic mode. **Not covered:** while the app is open a change in the app is not seen by the notification until the app goes to the back (the owner is in the app then); a switch to the automatic mode takes it away at the next of those moments, and the switch's own "Accept all" run takes it away at its end.
- **The clock** (`System.currentTimeMillis`, passed in): a clock set back, so that the last announcement lies in the future, counts the day from the moment it is noticed (so the notice is silent for at most one more day); a clock set forward announces once and waits a day again; a time zone does not matter (epoch milliseconds); a restart of the phone changes nothing (the preferences stay).
- **Without the permission, with the notifications of the app or the channel switched off:** nothing breaks. `announce` answers false, neither the time nor the keys are written (the day is not used up, and the suggestions stay new), and the next run end tries again, so that the notification comes once the permission is given. No new permission (`POST_NOTIFICATIONS` was there).
- **The tap** sends an explicit, immutable intent (`ACTION_OPEN`, new task and single top) to `MainActivity`. From a closed app the activity is created with it, from the background `onNewIntent` receives it, from another screen the stack is reset to the list (a song's view is left properly) and the controller's `lookThrough()` turns the filter on. A run of "Accept all" is not stopped and its card stays. When nothing waits any more the list closes the filter by itself, so the plain list shows. A recreated activity does not open it again; before the setup is finished the tap does nothing. The activity is exported (it is the launcher), so another app can send `ACTION_OPEN` too: that does what the tap does, and nothing more than the owner could do with Back and the filter (a song's view is left with `songs.leave(uri)`, the very call Back makes, so what the view keeps is kept the same way; the list is only shown with a filter). An intent replayed from the recents after a restart (`FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`) is an ordinary start: the filter is not turned on again. Not covered: a tap that comes during the exit animation of a Back.
- **Tests** (all in `app/src/test/.../shell/owner`): `SuggestionNoticeTest` (the rules with a passed clock), `PreferencesNoticeMemoryTest`, `SuggestionNotifierTest` (both languages, channel, silent update, permission, channel off, the intent), `SuggestionNoticeEndsTest` (the real stores: the job's end through `LibraryWorker`, the service's end through `AlignmentService`, the card's number, the app's own write moving rows), `AcceptAllNoticeTest` (the real `acceptAllRunner`), `AppOpenTest`, `SuggestionTapTest` and `SuggestionTapGermanTest` (the real intent through the real activity and list: closed app, background, another screen, running "Accept all", nothing waits, a recreated activity), `SuggestionTapRuleTest`, `NoticeWorkRule` (every test that starts `MainActivity` waits for the notice's work after it). Review tests: the service's ends (loop fails, Cancel, time limit, hook throws), the job's (throws, cancelled, hook throws), a held song and a pending follow keep the notification, nothing pruned on an empty index, memory first and the day given back.
- **The warnings "A resource failed to call SQLiteConnection.close" (review).** They are older than this change: they come from many test classes that open `QueueDatabase.shared` (a process-wide singleton, never closed) or an in-memory database and let the test end (QueueScreenTest, MediaIndexTest, AcceptAllTest, AcceptSuggestionsTest, the settings and setup tests, and more). This change adds `SuggestionTapTest` to them, which uses the shared database like `AcceptAllTest`; the shared database is not closed on purpose. Its other new tests close what they open (`SuggestionNoticeEndsTest` closes its own in-memory database).
- **Questions for the owner.** (1) Low importance (quiet) or the normal one? (2) The lock screen: system default (content hidden on a secure lock screen) or public (the text names no song)? (3) Is "the app was open" enough to count as seen (the quiet reading), or should only the opened list do it? (4) A suggestion stored again for an item that was announced before is not news (a later, better find for the same item stays quiet); is that wanted?

**As built (identify-17, 2026-12-17; `core/src/identify/differs.rs`, `TagDiffers.kt`, `Differs.kt`).** An album, a year or a track number that MusicBrainz knows otherwise than the file is kept as a suggestion of kind DIFFERS (source `musicbrainz`, never ticked, in both modes), by the same road as a name that differs: `Identifier.answered` and the start of the app call `Differs.sync`, which asks the core's `differing(album, year, track, identity)` over what identify remembered, so the job makes no request of its own. Readings chosen: (1) a year or track number is judged only when the file's album is the album MusicBrainz gives for the song; a year that another edition of that album has, a track number that another edition has, and a track on a later disc are not differences (a reissue is not a mistake); (2) an album is suggested only when the song's answer lists no release with the file's album name (additions like "(Deluxe)" and spelling do not count); the answer holds official releases of recordings of a fitting length only, so an album the owner tagged on purpose (a bootleg, a mixtape, an own compilation) is offered too, unticked: the rule cannot tell it from a mistake, and each one is the owner's to take or decline; (3) a compilation or a release of another kind is not "the album". The identity remembered now also holds the song's own album and a short list of editions (`own_album`, `editions`), in the same JSON column; identities remembered before release 7 have neither and give no difference until the song is looked up again (Retry, a new stamp, "Look for suggestions"). A no holds as for every item (`Declined.isDeclined` with the suggested value); a fill or a mend of the item is left in place, and only a DIFFERS row is ever taken away. "Accept all" and the sweep still refuse every DIFFERS row. A ticked one is written in place of the file's value by `replace_basic_tags` (core, `PlannedWrite.replacing`, `songEdit(replacing = …)`), because `write_basic_tags` only fills empty fields; the write guard reads the five fields back as for a fill. Count over the owner's library of 36 files (text search only, no AcoustID): a first rule that compared plain values found 4 songs, the rule above 1 (a track number); the other 3 were a reissue's year.

*Review of identify-17 (2026-12-17).* (1) An album with more than 20 editions in the answer keeps none (the list is not cut, which could lose the file's own edition), so no year or track number is offered for it. (2) A file whose album or track field has several values is refused by the tags' guard (`Unsupported`): a ticked difference then ends as "Writing did not work, and the file is as it was", the rows stay; the card does not say why. (3) Per format (MP3, FLAC, Ogg, Opus, M4A) a ticked album, year and track number go through the app's own write with its check, and the undo gives the file back byte for byte (`ReplaceTagsWriteTest`); an M4A or Vorbis track keeps its total, a v2.3 year goes with its day and time, a v2.4 full date becomes the year. A Vorbis comment date (FLAC, Ogg Vorbis, Opus) and an M4A date become the bare year as well (`DATE=2011-05-17` becomes `2011`; as built; owner not asked). (4) The sync at the start of the app only fills the store and signals the open screens; the notification about suggestions is made only at the end of a run of the job (`LibraryWorker.runEnded`), so a sync cannot make one. A manual-mode song with only a difference does make the end-of-run notification (rule 16 says "suggestions"; rule 14 asks for quiet only in the automatic mode). (5) The song view read its card after it showed the new state of a written file, so for a moment the card still listed the lines just accepted beside the new tags (a tap then ended as "behind", nothing was written twice); the card's rows are now read first and shown together with the state.

*Second review of identify-17 (2026-12-18).* (6) **Nothing remembered is no word to delete on.** `TagDiffers.sync` takes a row of this kind away only when an identity is remembered for the stamp and says nothing differs (found without a difference, not found, unsure). When nothing is remembered for the stamp (`Recalled.New`) it leaves the rows: after a write the index can name the new stamp, and the rows have moved (`moveRows`), before the identity has followed (`IdentityMemory.follow`). A test (`TagDiffersAlongTheStampTest`) puts the judging into that window. `NameDiffers.sync` has the same shape and the same rule (`NameDiffersTest`). A row left that way goes when the song is judged with something remembered for its stamp (an answer of the job, a retry, a new stamp's identification); nothing else takes it away. (7) **The app's own write does not bring a difference back** (table test over the follow functions of the owner's write, the job, the alignment service and the undo, in both orders of the index and the follow; `SongSuggestionsWriteTest` with the real judging in the desk): an accepted item stays gone, a difference that was not accepted is carried once to the new stamp, no row stays at an old stamp. A name that the owner accepted is not offered again because the memory still holds it: a suggestion equal to the file's title and artist is none (`suggestionFor`; SPEC-names 6). (8) A year of 0 is no year (owner, 2026-12-18, "3. ja", to "does a year 0 count as no year?"; built as identify-20; first built as a value, owner not asked): the text is blank, or its leading number is zeros only ("0", "0000", "0000-00-00"). One place decides, `no_year` in `core/src/tags/details.rs`: the reader gives no year (so the bar misses it and no difference is judged against it: it is a fill), the write's check of empty fields counts the field as empty (ID3v2 `TYER`/`TDRC`/`TYE`, Vorbis `DATE`/`YEAR`, MP4 day atom, and the ID3v1 year of "0000"), so the write replaces it; `differing` also ignores a year of 0 it is handed. The index's read version went to 5, so a stored year of 0 is read again (the version is stored per row, so a library read at version 3 or 4 is read once, not twice). A track number of 0 was and stays none. *Counted on 2026-12-18 (review, read only, no file written) over the owner's three music folders, 2,042 files (1,484 MP3, 521 FLAC, 30 M4A, 7 Opus): none has a year of 0 in its `ID3v2`, Vorbis or MP4 tag; 20 MP3s have an `ID3v1` year of four zero bytes (empty, not "0000"). So the change touches no file of this library today.* Run over fixtures made from copies of 158 real files from three sources (year set to "0", "00", " 0 ", "0000", "0000-00-00", "0000-05-03"): every file whose year is the only year was filled with one year frame, audio bytes unchanged, read back the same by the app, mutagen and ffprobe. Two cases found and decided in code, not asked: (i) a Vorbis `YEAR=0` was left beside a new `DATE` (a player reading `YEAR` still saw 0): the fill now puts the year under the key the file has, as the replace does; (ii) an MP3 whose `ID3v2` year is 0 but whose `ID3v1` tag holds a real year counts as having that year (the reader falls back on `ID3v1`, SPEC-tags), so the 0 stays in the `ID3v2` tag untouched. (9) When the song view cannot read the card's rows for a new build, the lines of another file are dropped (the lines of the very same file stay), so the card never stands beside a state it does not go with; the owner's changes of the visit are judged against the new state all the same (`ownChanged()` after every build). (10) `later_disc` from an AcoustID answer is the medium that holds the recording (the first with tracks), `position` > 1; a medium without a position, or none, is not a later disc. As built; owner not asked.


### app-shell-78 (2026-12-18), the quiet sign and "Look for suggestions"

Code: `pipeline/SongLookup.kt` (the lookup), `pipeline/LookupWiring.kt` (its real parts), `ServiceBreaker.failures`, `shell/song/SongController` (`lookForSuggestions`), `SongLookupParts.kt` (menu, note, sign), `SongScreen`; texts `song_look_*`, `song_sugg_sign`.

**What was there before (rule 14).** The row's small sign in the automatic mode, the chip "With suggestions" while a song has some, no card and no notification came with app-shell-75 and -77 (`SuggestionSign`, `ListState.suggestionChip`, `countSuggestions`); a song with only *differs* counts as done. New here: the sign in the song view.

- **The sign in the song view (rule 14).** In the automatic mode the song view's card carries the row's sign beside its title (a screen reader reads "n suggestions" for it); in the manual mode it does not, the card's tick line says it. As built; owner not asked: the card itself stays in the automatic mode, because it is the only way to accept or decline a *differs*; the sign is all that is added, and no words are taken away.
- **The menu (rule 17).** The song view had no menu. As built; owner not asked: a button with three dots lies on the cover, opposite the back button, with a menu of one entry, "Look for suggestions" (a screen reader: "More"; the entry is a 48 dp menu item). It is greyed and says "Looking…" while a lookup runs.
- **The lookup is the job's step for one song.** `SongLookup` runs `Pipeline.process` (cleaning, LRCLIB, `identify`, `cover`, the genre) behind the gate of the app's own writes, so the mode decides (rule 5) and the items on the bar decide what is asked. Not done in it: the tempo, the quality check, any listening for a mood or a genre, and the alignment (a song whose lyrics LRCLIB only has as plain text is remembered as waiting, as for the job, and the service aligns it at the charger). A mood that was heard before and not written is carried as ever.
- **It asks again, nothing else is forgotten.** Before the step: a lyrics memory "not found" becomes new; an identity that is not found, unsure, or found before release 7 (it holds neither `own_album` nor editions) is forgotten, so identify asks again; a cover memory "none found" is forgotten; a genre MusicBrainz was asked for and had none is forgotten (`forgetAskedGenre`). Waiting suggestions, noes, the tempo, the quality, the moods and a found identity stay. (Start over is the other tool: it forgets all of it, the noes excepted since release 8.)
- **The genre beside a precise genre (genre-mood-11).** After the step, when the song is recognised, "Subgenre" is on the bar, the file has a precise genre and nothing is remembered of its genre for this file, the lookup asks MusicBrainz for the genre (one or two requests) and remembers it as found from MusicBrainz, which writes nothing; then `Differs.sync` judges it, so a genre that differs shows as a suggestion, never ticked. A song with a precise genre asks nothing more in the job.
- **Claim.** The lookup runs in the owner's turn (`OwnersWrites.inTurn`) and in the place of a run of the job (`LibraryRun.inPlaceOfARun`); not while the alignment service or "Accept all" is at work. A song the job is on at that moment is therefore never worked on twice; the answer is "The app is at work on other songs. Try again in a moment." (`Busy`), nothing is changed. A song the job left alone (failed, attempts used up, or the owner took its change back) is not looked up either (`LeftAlone`): that is for Retry.
- **A second tap while it runs** is ignored (one flag). **Leaving the screen** cancels the lookup with the view; the claim goes at once, a write that has begun ends first (the pipeline's own rule), nothing is told. What was found stays as suggestions.
- **What it tells at the end** (a line under the bar, read out when it appears): *found n* (n rows are new, "Found 3 suggestions."; in the automatic mode also "The app wrote what it found into the file." when the file changed); *found nothing* ("Nothing to suggest."; owner, 2026-12-18, "5. ja": the text after a lookup that finds only what already waits becomes "Nothing new to suggest.", task app-shell-78b of the plan, not built); *could not ask* ("No network, so nothing was looked up." / "A service did not answer. Try again later." with the service named by `ServiceBreaker.failures`; where something was found too, the found line comes first and "A service did not answer, so the rest may be missing." follows); `Busy`, `LeftAlone`, `NotAllowed` (write access missing: "The app may not change files yet."), `Gone`, `Failed` ("The lookup did not work. Nothing was changed that was not shown.").
- **Triggers (CLAUDE.md).** Who can cause a lookup: only the owner's tap. The state it changes (rows, memories, the file's stamp in the automatic mode) starts nothing: it puts nothing in the job's queue by itself (a cover it writes requeues the album's other songs, as the job's own write does: a queue entry, which starts no lookup), the list reads again on `RunSignal` (which starts no run), the notification's end-of-run hook is not called (so a lookup never announces; the next run end does). A test runs the lookup's own writes and checks that nothing is queued and nothing looks up again.
- **Memories (CLAUDE.md).** A write ends as written, put back, stopped or killed as in the job (the pipeline's own paths: the memories follow the stamp); the lookup deletes nothing on the word of a stamp: it reads the song's row once, forgets memories of that stamp only, and compares rows before and after by item, kind and value, never by position. A row of another stamp is none of it.
- **Readings chosen. As built; owner not asked:** (a) "found n" counts only rows that are new (by item, kind and value), so a lookup that finds only what already waits says "Nothing new to suggest." (owner, 2026-12-18, "5. ja"; the text was "Nothing to suggest." before) although the card shows rows; (b) a lookup in the automatic mode that wrote something says so, without a number; (c) which service did not answer is told by its name (MusicBrainz, MusicBrainz genres, AcoustID, Cover Art Archive, LRCLIB), nothing else of the answer; (d) the identity of a song with no release and no editions is asked again at every lookup (it cannot be told from one remembered before release 7); (e) the genre beside a precise genre is judged only for a recognised song and only once per file (a MusicBrainz answer without a genre is remembered as asked); (f) the owner's lookup uses the job's name tidying too (it is part of the step); (g) in the automatic mode it may write into an existing song (a song of the first scan) although "Existing songs" is off for the job, because the owner asked for this one song; (h) a service that refused this one query (a 4xx) or whose request was cancelled is named as "did not answer" too, for `ServiceBreaker.failures` notes every request that was no answer, whatever the door did with it (it keeps the newest 100; the job's breaker, which nobody reads, would grow otherwise); (i) what was asked again and found missing again is remembered as for the first time (a miss count of 1), so the job's "asked again from day N" starts over for this song.
- **Numbers (rule 15)** need no new code: the row's number, the card, the chip and the bar are the ones of app-shell-75.
- **Questions for the owner.** (1) The menu: three dots on the cover, one entry; or the entry as a button somewhere on the page? (2) The sign in the song view: only beside the card's title in the automatic mode; should the song view say more, or nothing in the automatic mode when only *differs* wait? (3) Is a lookup with "Subgenre" on the bar allowed to ask MusicBrainz for the genre of a song that already has a precise one (one or two requests)? (4) Lyrics that LRCLIB has only as plain text are left for the alignment at the charger, as in the job: right? (5) The lookup does not touch a song the job left alone; Retry is the way. (6) Tempo and the file check are not part of the lookup: wanted? (7) May the lookup write into an existing song when "Existing songs" is off for the job (reading g)?