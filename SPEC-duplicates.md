# Spec: duplicates (release 12)

Delta spec for the core, `library`, `pipeline` and `app-shell`. Intent: `docs/intent/release-12-duplicates.md`; drawing: `docs/drawings/release12/`;
measurements: `spikes/duplicates/RESULTS.md`.

## What is a duplicate

1. **Sound.** Two files whose Chromaprint fingerprints (first 120 s, made and compared on the phone; nothing is sent) differ in at most 10 % of
   their bits at the best shift of up to 2.1 s. Silence, one tone and less than about 8 s of sound cannot be compared.
2. **Length.** At most 2 s apart.
3. **Version.** The words of a version in the title, the file's name or the album (live, acoustic, demo, instrumental, karaoke, remix, radio edit,
   extended, sped up, slowed, remaster, …) are the same in both.
4. **Explicit** and not explicit are two versions.
5. **No sound to compare** (a format the core does not decode, such as Opus): title and artist have to be the same instead, the page says "sound
   not compared", and nothing is recommended. A song nobody listened to yet is in no group.
6. **Two albums.** Files that name different albums are shown under a heading of their own, with no recommendation: taking one away leaves a hole.
7. **Recommended** is the file that is better than every other one: the better quality light, lossless before lossy, more than 10 % more bitrate of
   the same codec, more items of the bar. Two that are as good: none is.
8. Every two files of a group are duplicates of each other; a file is in one group at most.

## Listening

9. The fingerprint is part of the file check (`SPEC-quality-check.md`): at the charger, once per file, right after the check for damage, and kept in
   `sound_print` for the file's stamp. A song is due for the check while either answer is missing, so it counts as work left, is asked for by the
   same runs and has the same way back; the line "Waiting for the quality check" counts both. A file that cannot be checked is not listened to.
   Existing songs are listened to only while the app works on them.
10. A format that cannot be decoded is remembered as such; a read error leaves the song due, except for a song the job leaves alone, which is
    settled, as its check is. The beginnings counted for such a song (rule 8 of the check) cover the listening, too.
11. The memory goes along in every path that writes the file: the job (`QualityStep.written`), the alignment service, the owner's change and the
    clean-up (`extrasFollow`), the undo (`undoFollow`), a settled write, "Look for suggestions"
    (`measuredFollow`: its chain has no file check). "Start over" and a song that left the library drop it.

## Shown

12. The card stands above everything else in Suggestions while there is a group, in both modes, and its groups count in the bar's number.
    Without another suggestion the line below the title is left out, its space is not.
    Its two covers are together as wide as a song's cover and stand at the middle; its text begins where the songs' texts begin.
13. The page has the sections "Twice", "On two albums" and "You keep both". What the owner keeps both of is listed with "Ask again"; the line that
    unfolds the list is a button for a screen reader, too (app-shell-302).
14. The page of one group shows each file with its place, quality, size, lyrics, the items of the bar and when it came (a quality that is not measured yet: `SPEC-song-status.md` 8). The recommended one is
    chosen at first; without one the owner chooses. The page closes when its group is gone.
15. The groups are worked out when Suggestions, the page or a group comes to the front, and at the end of a run while one of them is there.

## To the trash

16. Only the owner's tap takes a file away, after a question that names it. The app asks itself, because Android does not when the app may manage
    media (it does otherwise, a second time). The file goes to Android's trash (`MediaStore.createTrashRequest`), never away for good; a `.lrc` beside
    it stays.
17. Before that, every file of the group, the one that stays included, has to be there and have the stamp it was compared with, and none of those
    that go may be in a write: they are claimed from the question's yes to the system's answer, so none begins meanwhile. Otherwise nothing is done
    and the page says so.
18. What is asked for is kept first (`trashed`, state `asked`), and only the system's own answer about the row makes it `done`: never the dialog's
    result.
19. The log lists the files in the trash with "Bring back" (German "Zurückholen"; "Aufnehmen" is the word for what was left out). Brought back, by the app or another one, a file is read in like a song that was left out:
    queued, not announced as new. Its suggestions, noes and memories are gone; its undo steps stay.
    Its fingerprint is gone, too: the pair is shown again once a run has listened to the file.

### How it can end

| The request | The row then says | What the app does |
|---|---|---|
| Carried out | trashed | the song leaves queue and index, the row is `done`, the log has it |
| Declined, or it failed | there | the row goes; nothing else |
| The process died before the answer | trashed or there | as above, at the next look |
| The system cannot tell (no permission, no cursor, an error, a pending row, a volume that is not mounted) | unknown | nothing; asked again at the next look |
| The file is gone altogether | no row | `done`; the log says that it is no longer in the trash, with no button |
| Brought back | there | the row goes, the volume is read again |

Nothing is deleted from the app's stores because a row is missing, except by `library`'s own rules for gone songs.

### Who causes what

- The app's own write changes a file's stamp, not its sound: the fingerprint goes along, so no write starts a comparison anew.
- Trashing and bringing back change the file's row; the first takes the song out of the queue, the second puts it in. Neither starts the other.
- A run that had the song when it went and ends after it came back does not end it: the song's count of taps went up (`RestartDuringATurnTest`).

## Data

Database version 27: `sound_print` (uri, stamp, print; null: cannot be compared), `kept_duplicates` (two URIs), `trashed` (what the log says, the
time, the state).

## Out of scope

Deleting for good, choosing without the owner, merging the tags of two files.

## Phone steps

- [x] A FLAC and its MP3: found after a run, trashed, seen in the Files app's trash, brought back from the log, byte for byte (Pixel 9 Pro XL, 2026-12-30; the run by a tap,
      the trash read from MediaStore, not looked at in the Files app).
- [x] The same with the permission to manage media taken away: Android's own question comes, and its "no" changes nothing (2026-12-30; its "yes" was not tried).
- [ ] The first run after the update with the owner's library: how long the listening takes, how many groups there are, which of them are wrong.
- [ ] The card with its covers and text aligned (12aaa60d), at font scale 1 and 2.
