# Spec: leave out — folders and songs the app does not touch

Status: the drawing `docs/drawings/release9/assign-and-leave-out.png` was approved by the owner on 2026-12-28 ("Beides so
bauen"); this spec is Claude's working out of it. Delta to `SPEC-library.md` (scope rules), `SPEC-app-shell.md` (the index, the song
view's menu) and `SPEC-settings-tiles.md` (a twelfth tile). Intent: `docs/intent/release-9.md`. Origin: C4 of
`docs/user-view-release-8.md`: audiobooks, voice memos and podcasts stay in the list as gaps for ever.

Changed in release 13 by `SPEC-folders.md`: a folder can be taken in inside a left-out one, and the page has a switch only for `Music` and
`Download` and lists the exceptions. It replaces rules 8 to 11 here and adds to 1 and 2.

## Rules (tested)

1. **What can be left out:** a folder, by its path below the storage (`Music/Hörbücher/`), with every folder in it; and a single
   song, by its URI. A folder's path holds on every volume: the same path on a card is left out, too. Letters compare exactly.
2. **What it means:** the song is out of the app's scope, exactly like a file outside `Music/` and `Download/` (SPEC-library, scope
   rules): it is in no list, no count, no run and no notification. Leaving out, its rows in the queue and in `pipeline`'s memory go in the **same
   transaction** that keeps the choice, and a song is queued only when, in the transaction that queues it, nothing leaves it out.
   So no refresh that runs at the same time can bring it back.
3. **What stays:** the file, its undo data and log entries, its suggestions and the owner's noes, and what `identify`, `cover`,
   `tempo` and `genre-mood` remember for its stamp. What goes with a song that leaves the scope goes here, too (SPEC-library: its
   index row and thumbnail, the covers found, the quality verdict).
4. **A write that is on its way:** a run, the alignment service or "Accept all" may hold the song at the moment of the tap. The
   library asks once more under the song's claim, right before it opens the file for writing: a song left out by then is not written
   and reported as changed. A write that has begun by then ends as any write, with its undo step. The index
   does not take the song up again after it.
5. **Taking back stays possible:** the undo of the last run also takes back a song that was left out since. It is the owner's tap, and it only
   restores the file. The queue does not know the song any more, so it is taken from the media index, and only a song that is left out
   is; the run's page and the log name it by its file and do not call it gone. The log opens nothing for it, as it has no view.
6. **Back in:** the choice goes and every volume the app knows is marked to be read in full, in one transaction. Then the media index is
   read in full, and each song in scope that the queue does not know is queued **as a new song** and read into the index; known songs stay as they
   are. The mark goes in the transaction that queues, and only when no other tap marked the volume meanwhile; until then, the next
   refresh reads in full, so a death, an error or a card that is not mounted loses nothing. Neither does an answer that says nothing: without the permission the media index gives no row and no error, and one
   that is being built anew has none yet; both leave the mark. Afterwards one run is asked for,
   as for "Start over".
7. **Moved files:** a song moved into a left-out folder leaves the scope, one moved out of it is a new song. A song left out
   by itself stays left out wherever it moves.

## The screen

8. **The tile** "Leave out" is wide and lies between "Work" and "Genre, mood". Its line: "Nothing left out", or the folders and songs
   left out ("2 folders and 1 song"). Its picture: a folder, and beside it a dashed one as soon as something is left out.
9. **The page** says in two sentences what leaving out means. Below, under "Folders", `Music`, `Download` and the folders directly in
   them that hold songs, at any depth; a folder that has folders with songs opens and closes them with a tap on its row. Each has the
   number of its songs (those in its folders included, those in a left-out folder in it not; a left-out one keeps its number) and a switch, on: the app works on it. A folder in a left-out one is off, too, says so and cannot be
   switched. A left-out folder without songs is listed all the same, so that it can come back. The list is lazy: a library can have hundreds of folders.
10. **When the folders cannot be read** (no permission, no cursor, an error), the page says so and lists `Music`, `Download` and the left-out folders,
    without numbers: never "no folders", never "0 songs".
11. **Under "Single songs"**, each song left out by itself, with the title and artist it had then, and "Bring back".
12. **The song's menu** has "Leave out this song". The tap leaves it out and goes back to where the song was opened. It asks nothing: no file is changed and
    the page brings it back. What he changed in this visit (a swiped cover, the mark) is not written.
12a. **A tap shows at once.** The page shows the choice as soon as it is kept and takes the next tap. What follows (the index rows of hundreds of
    songs) goes on behind it, in the order of the taps.
13. A tap whose database write fails changes nothing, and the page then shows what is kept.

## Who can cause a change (CLAUDE.md, "Triggers")

Only the owner's taps on the page and in the song's menu change what is left out. The app's own writes, a run, an update and a new
media index do not. (A media store built anew gives every file a new URI: a song left out by itself is then a new song, as for everything
else the app remembers by URI. Folders are not affected.)

## Database

Version 23: the table `left_out` (`kind`: `folder` or `song`; `key`: the path or the URI; `title`, `artist` for a song) and the column
`generations.reread`, how many times the volume was marked since it was last read in full.
