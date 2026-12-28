# Spec: assign — the owner says which song it is

Status: the drawing `docs/drawings/release9/assign-and-leave-out.png` was approved by the owner on 2026-12-28 ("Beides so
bauen"); this spec is Claude's working out of it. Delta to `SPEC-identify.md`, `SPEC-names.md` (rule 10) and `SPEC-app-shell.md` (the
song view). Intent: `docs/intent/release-9.md`. Origin: D3 of `docs/user-view-release-8.md`.

## Rules (tested)

1. **Where:** a song whose recognition says "Not recognised" or "Not recognised for sure" has the button "Assign song" on that card,
   when its file is of a kind the app writes. It opens a page of its own.
2. **The search:** title and artist, filled with the file's tags, else with what the file name says (SPEC-identify 1). Nothing is
   asked before the owner taps "Search" (or the keyboard's search key): one search at MusicBrainz per tap, repeated only when it refuses for a moment (503), through the same pacer as
   every other (one a second). A title is needed, the artist may stay empty. The words are searched
   each up to two letters off. The length is **not** part of the search: it is shown instead. Sent are the title and the artist as typed, nothing else.
3. **The matches** (`matches`, Rust): MusicBrainz's order, those within 3 s of the file's length first; recordings that would write the
   same title, artist, album and year and differ in length by less than a second are one; at most ten. Each carries the identity the app would remember. Its release is the one of SPEC-identify 3 without an album tag;
   when there is none (only live albums, samplers), the earliest one, because here the owner sees and chooses the album.
4. **A match shows** its cover (250 px, from the Cover Art Archive, asked one after the other while the page is open; one that is
   missing leaves the plain tile, and an archive that does not answer ends the asking), title, artist, album and year, its length and how it differs from the file's.
5. **What is written:** picking a match lists title, artist, album, year, track number and cover, each before and after. What the file
   has already is not listed. Title and artist are ticked, and what fills a gap; what would replace something else is listed without a
   tick. A cover is listed only once its small picture has arrived. Nothing ticked: "Use" is off.
6. **Only the name:** below the matches, and after a search without any or one that failed, "Use only the name" writes the title and the artist as typed.
   Both are needed for it. The spaces around them go.
7. **The write** is the owner's write (SPEC-cover 13): one write with one undo step through the library with its copy and check, only when the
   file is still the one the page was opened for; the cover as the 1200 px front, the replaced one kept as the cover before the app. A
   cover that cannot be had does not hold back the rest. What became of it is said in the list's line, as for every owner's change.
8. **What is remembered after it,** for the stamp after the write:
   - a match: its identity as found (by text), so that the app does not search again and the genre and the covers of the swipe come from the
     recording he chose; the cover, when written, as the owner's.
   - only the name: whatever `identify` remembered is forgotten, so that the song is searched under its new name.
   - both: the lyrics' memory is forgotten whatever it says, and "nothing found" of the cover and the genre (SPEC-names 10); waiting
     suggestions for the items written end; the song is queued and a run asked for, all in one transaction but the run: lyrics, subgenre
     and mood come with the new name.
   - **what he took the tick from** although the file has nothing there (album, year, track number, cover): that is his no, kept as
     one of SPEC-suggestions 9 in the same transaction, or the next run would fill it from the match. The song shows it under "Declined
     by you", with "Suggest it after all"; for the cover the no is for whatever is found. A line that would have replaced something was
     never ticked by itself: it is no answer, and nothing is kept for it.
   - **while a run or the alignment service has the song:** at its end it drops what it learned for the old file and, with it, everything
     remembered (review fix F3), and it may have written over the match before. So his last word (the stamp, the match or none, whether
     the cover is his) is held in the process and put back in the transaction that drops the rest. It goes along with every write that
     gives the file a new stamp (the job, the service, his own change, a settled write), with an undo but for the cover, and
     "Start over" drops it. A turn ends with the process, so it is not stored.

   A write that did not happen remembers nothing.
9. **When it does not work:** no network or no usable answer says so and keeps what was typed; nothing is remembered. No match says
   so and offers rule 6. A file that changed meanwhile, is gone or refused is said in the list's line; nothing was written.
10. After "Use" the page closes, the song view under it shows the new state once the write is done. Back leaves the page without a trace; from
    a picked match it leads to the matches first.
