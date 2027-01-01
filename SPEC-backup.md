# Spec: backup — take what the owner decided to another phone

Status: the drawing `docs/drawings/release12/backup.png` was approved by the owner on 2026-12-28 ("So bauen"), pictures 7 and 8 (the
key and its password) follow his addition of the same day and he has not seen them yet. Intent: `docs/intent/backup.md`. Delta to
`SPEC-app-shell.md` (*First start*), `SPEC-settings-tiles.md` (a thirteenth tile), `SPEC-leave-out.md` and `SPEC-suggestions.md` (18).

## The file

1. **What is in it:**
   - every setting: the bar with the cover's switches, the cover's step and limit, colours, the thickness of the texts, grouping, existing songs, the check of
     LRCLIB's times, mobile data (for "Work on songs now", and since release 13 for every lookup and for the models), the interval, the news, and "Just do it" or "Ask first";
   - the folders left out, and since release 13 those taken in inside them (`SPEC-folders.md` 12 and 13), by path;
   - per song that has any of them: that it is left out by itself, what it was recognised as (also what the owner assigned: the
     memory does not tell the two apart, so all go), that the cover is the owner's, the tempo the owner chose, the owner's noes,
     and which songs he keeps both of (`SPEC-duplicates.md`, 13; decided by Claude on 2026-12-28 when the parts of release 12 came
     together, for the owner to change). The two songs of a pair have the same number in `pairs`;
   - whether AcoustID was connected, and the key itself only by rule 5.
2. **What is not:** the music, `.lrc` files, undo data, log, models, permissions, what waits as a suggestion, counts and memories of
   failed searches. The app's own AcoustID key is never in it.
3. **A song is described** by folder, file name, size in bytes and length, as the media index has them at saving, with title and artist
   for a song left out by itself. What is remembered for an older state of a file is not written. A song that is not on the phone at
   that moment (a card that is out) is not in the backup.
4. **The form:** one JSON object: `app` (always `tiggidy-taggidy-backup`), `format` (1), `version` (the release, a text `<major>.<minor>`, ADR 0014), `created`
   (milliseconds), `sha256` of the text in `content`, and `content`: the contents as JSON text, or, encrypted, that text's cipher in
   Base64 beside `encryption` (`salt`, `iv`, `iterations`). File name: `tiggidy-taggidy-<date>.json`. Saved where the owner says, through Android's file
   picker; the app needs no permission for it and sends nothing anywhere. After writing, the file is read back and compared; one that
   did not arrive whole is deleted and the page says so.
5. **With the AcoustID key** (owner, 2026-12-28): a switch, off each time, shown only while a key is connected. On, it asks for a password of at least eight
   characters, twice, and the **whole** content is encrypted: AES-256-GCM, the key from PBKDF2 with HMAC-SHA-256, 600,000 rounds and a
   random salt of 16 bytes. The password is kept nowhere. Without it that backup cannot be opened; the page says so before saving. Without the
   switch the file is readable by whoever has it: it holds names of songs and folders, no secret.

## Reading a file

6. **In this order:** larger than 64 MB, no JSON object or without the app's name in it: "not a backup" (a text that has the name but is cut off:
   "damaged"). A `format` above the app's: "newer than your app", with both releases named and a link to the releases (a phone without a browser stays on the page, app-shell-300). The checksum does not fit, a
   field is missing or of the wrong kind: "damaged". Encrypted: the password is asked for; a wrong one says so and may be tried again. None
   of these changes anything.
7. **Other releases:** every release reads all formats before its own. A new field or setting does not raise `format`; an app that does not
   know it leaves it out and the preview counts it. `format` goes up only when an older app would misread the file. A file
   of format 1 lies in the tests, written once and never again, and stays readable.
8. **Nothing is believed:** an unknown setting or value leaves the phone's; a folder must be `Music/…` or `Download/…`, end with `/` and have no `..`; a tempo is
   1 to 999; an identity must be one the core reads; rounds outside 100,000 to 5,000,000 are "damaged".

## Finding the songs again

9. **A song of the backup is the phone's file** when, in this order,
   1. name and size are the same and the length differs by a second at most;
   2. folder and name are the same and the length differs by a second at most (the file was written since);
   3. size and length are the same (it was renamed).
   In every step the same folder wins; beyond that a pair counts only when exactly one song and one file are left for it. Anything else is not
   found: a wrong song would get wrong tags.
10. **A song that is not there** is kept as waiting. When the queue takes a file up, and in the same transaction, a waiting song that is that file by
    rule 9 is applied to it, before the file is queued: one left out by itself never enters the queue. Waiting songs stay until they came, the next restore or
    the undo.
11. **A folder that has no songs here** is left out all the same. If the backup says "Just do it", the app works as "Ask first" while such a folder is
    open: its songs may lie under another name, and the app must not write into them. A folder is settled when songs turn up in it, when the owner chooses
    the folder it is now (that one is left out instead), or when he says that it is gone. With the last one settled "Just do it" comes back, unless the
    owner tapped a mode himself meanwhile: then his tap stands.

## Restoring

12. **First the preview:** when and by which release the file was saved, that the settings replace the phone's (and which of the two modes comes), each folder and whether it
    is there, the songs found and not found, the settings this version does not know. Nothing changes before "Restore". It needs the
    permission to read music; without it the preview says so.
13. **Then, in one transaction:** the folders and songs left out, what is said about the songs, the waiting ones, and the state before each of them (rule 15). What the
    backup says about a song replaces what the phone remembered of it; noes are added. A pair the owner keeps both of is
    kept when both songs were found; when one is still waiting, once it arrives. A song whose recognition changed is queued, counted like the owner's
    own tap, so a run that holds it does not end it for the old one, and finds the restored word again (SPEC-assign 8). After the
    transaction the settings, the mode last, and the key when there is one and the phone has none. A process that dies in between finishes the settings at the next start.
    Then the volumes are read again and a run asked for, once the setup is over.
14. **No music file is touched** by restoring. What the app does afterwards it does as always.
15. **Undo:** the page offers it until the next restore. It takes back what the restore did and what has not changed since: a
    setting the owner turned afterwards, a folder he took back in, a song recognised anew stay as they are. Waiting songs are forgotten. A file written since is the business of the
    song's own undo.

## The screens

16. **The tile** "Backup", wide, between "Look" and "Undo". Its line: "Not saved yet", the day of the last one, or that a folder is open.
17. **The page:** save, restore, what is in it and what is not; after a restore, on top, what is still missing (AcoustID when it was connected and is not here, open
    folders, waiting songs) and the undo.
18. **The first start** begins with "Been here before?": open a backup or begin without. Opening one asks for the music first. After a restore the setup goes on
    with the permissions and leaves out the questions the backup has answered (the mode and the bar).

## Decided while building

19. **To be seen by the owner** (Claude, 2026-12-28):
    - Folders and songs already left out on the phone stay so: a backup adds, it takes nothing back in.
    - That a cover is the owner's comes only to a file of the same size: a file written since may hold another cover.
    - A song with several candidates is "not found" and does not wait either: the next file would be no better guess.
    - A song on a card that was out while the backup was restored, and that the queue knows, is not compared when the card comes back. Restoring
      once more finds it.
    - An open folder the owner takes back in on the page "Leave out" is not open any more.
    - The undo takes the key away only when it is still the restored one, compared by its checksum.
    - A restored key gives songs that were not found by their sound a new chance, as connecting does (SPEC-identify, rule 8).
    - "Ask first" that only holds for an open folder, tapped by the owner, becomes his choice and stays.
    - An answer of the file picker after the app's process died writes nothing: whether a password was wanted is not known any more. The empty
      file is deleted and the page says that nothing was saved.
    - When the songs of the phone cannot be read, nothing is saved either, and the page says that it is for the access to the music and not for the place (2027-01-01).
    - A typed password is not in the state the system keeps of a screen; turning the phone empties the fields.

## Who can cause a change (CLAUDE.md, "Triggers")

The owner's taps, and a file that arrives (rule 10) or a folder that gets songs (rule 11). The app's own writes match no waiting song: they reach the queue under
a URI it knows, and only a file the queue does not know is compared.

## Database

Version 26: `restore_waiting` (`id`, `name`, `size`, `song`: the song as in the file) and `restore_step` (`id`, `kind`, `key`, `before`, `after`): what the last
restore did, for the undo, and the folders that are open.

## Phone steps

- [ ] Save on the Pixel 9 Pro XL, open on another phone with the same songs in other folders.
- [ ] Save into a cloud's folder in the file picker (Nextcloud, Drive): written whole, opened again.
- [ ] The time the password takes on the oldest phone (Pixel 6).
- [ ] The first start with a backup, on a fresh install.
- [ ] An open folder: "Ask first" until it is chosen, "Just do it" after it.
