# Spec: folders — a folder counts with everything in it

Status: the drawing `docs/drawings/release13/folders.png` was approved by the owner on 2026-12-30, with both ways ("Ja, mit beiden
Richtungen"); this spec is Claude's working out of it. Delta to `SPEC-leave-out.md` (rules 1, 2 and 8 to 11) and `SPEC-backup.md` (1, 11, 15).
Origin: the owner, 2026-12-30: "Wenn ich den Hauptordner erlaubt habe, brauche ich die Häkchen für die Unterordner nicht."

## Rules (tested)

1. **A folder counts with everything in it.** What the owner says about a folder holds for every folder in it, until he says something
   else about one of those: the nearest folder he decided about wins. A folder is either **left out** or **taken in**; `Music` and
   `Download` are taken in from the start. A song left out by itself stays left out in a folder that is taken in.
2. **Taking in** exists only inside a folder that is left out: `Music` off and `Music/Albums` taken in works on the albums alone.
   Taking in follows SPEC-leave-out 6 (marked to be read in full, queued as new songs, one run), leaving out its rules 2 to 5.
3. **An exception** is a folder about which the owner decided something other than what holds around it. Only exceptions are shown and
   counted. A decision that says the same as what holds around it is kept and not shown.
4. **The switch of `Music` or `Download`** keeps the exceptions: off and on again, the audiobooks that were left out are still left
   out.
5. **A tap on any other folder** settles it with everything in it. Taken in, every decision about a folder in it goes. Left out, every
   folder in it that was taken in goes; one that was left out in it is kept (it may be a backup's open folder, SPEC-backup 11).
6. Leaving a folder out takes only those songs out of the queue that are left out afterwards: those in a folder in it that is taken
   in keep their row and what is remembered for them. The choice and what goes with it are one transaction, for several folders of
   one tap, too.

## The screen

7. **The tile and its page are called "Folders"**; the search finds them by "leave out", too. The tile's line: "Nothing left out", or
   "Left out: 2 folders and 1 song", a switched off `Music` or `Download` counted; folders taken in are not.
8. **"Where the app works"**: `Music` and `Download`, each with a switch and no others. The line says how many songs the app works on
   and how many folders are left out in it; of one that is off, how many folders it takes from it, or the songs left out.
9. **"Exceptions"**: the folders of rule 3, each with its songs and a button that turns it round ("Bring back", "Leave out"), then the
   songs left out by themselves. Below them, when something is left out that holds folders, "Take in a folder", and then "Leave out a
   folder". Each is there only when there is a folder to choose. A folder without songs that is an exception is listed all the same.
10. **Choosing** opens a sheet with the folders that can be chosen, by path, those directly in `Music` and `Download` first; an arrow shows
    those in a folder. Several can be ticked. The folders in a ticked one disappear from the list: they go with it, and its line says so. The button says
    how many folders it is about, and nothing changes before it. Closing the sheet changes nothing.
11. **When the folders cannot be read**, the page says so, claims no number and offers no sheet (SPEC-leave-out 10). The switches and the
    exceptions still work.

## Backup

12. The backup has the folders taken in, too (`folders_in`, optional: `format` stays 1). Release 12 does not know them and leaves the folder
    around them out as a whole: it works on less, never on more.
13. Restoring takes nothing back in that was left out on the phone before: a folder taken in comes only when it was not left out here. One
    that is taken in on the phone goes when the backup leaves out a folder around it, or it, without taking it in. The undo brings back both.

## Who can cause a change

Only the owner: the page, the song's menu, a restore and its undo. No run, no update and no new media index.

## Database

The table `left_out` as it is, with a third `kind`, `folder_in`. No new version: what release 12 kept reads the same. There, a left-out
folder in a left-out one becomes a decision that is kept and not shown (3).

## Steps on the phone (open)

- `Music` off, one folder taken in: only its songs are in the list. `Music` on again: everything is back but the exceptions.
- The sheet with many folders, up and down, and with large letters.
