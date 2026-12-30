# Delta spec: the settings as tiles, a bar at the bottom, the log

Status: the drawing and its content approved by the owner on 2026-12-28 (his choice "Kacheln und Leiste bauen"; the log is his
idea of the same day). Details marked *Claude's choice* are for his eyes on the phone. Intent: `docs/intent/release-9.md`.
Drawings: `docs/drawings/release9/`. Release 9. Changes `app-shell` only: nothing new is stored, no dependency is added.

## The settings

1. **A page of tiles** in place of the one scroll. Order: Your bar, Cover, Lyrics, Work, Folders (until release 12 "Leave out"; `SPEC-leave-out.md`, `SPEC-folders.md`), Genre, mood,
   AcoustID, Look, Backup (since release 12, `SPEC-backup.md`), Undo, What is running, Setup, About. Your bar, Work, Folders, Look and Backup are wide, the others share a row in pairs; with large
   letters (font scale above 1.3) every tile has a row of its own, and so has each button of a choice on the pages, so that no word is cut. In a build without the app's AcoustID
   key that tile is left out and its neighbour is wide.
2. **Each tile** shows its name, one line and a picture that say how it is set now, and is one button for a screen reader (name
   and line; the picture is silent). The picture of Backup, two phones, looks the same whatever is set (it moves like the others, `SPEC-lively-look.md` 4); its line says the day. The line comes from the same `SettingsState` as the pages, that of "What is running" from `StatusDetails`.
3. **A tap opens the tile's page:** the way back, the name, the picture larger at its head, and the settings of that subject.
   The picture follows every change at once. The page is a destination of its own; back leads to the tiles, where they stood.
4. **Every setting of release 8 is on exactly one page,** none is added, none dropped, and each works as before (texts, dialogs,
   what it writes). "Improve existing covers" is on Cover beside the quality it governs; "Check LRCLIB's times" is on Lyrics.
5. **Reads:** the tiles and "What is running" read what the app is doing when they come to the front and once a second while
   they are on top, as the section did; the other pages do not. The tiles do not count the songs left, which only the page
   shows; the open page counts them when it comes to the front and then every 15 seconds. Counting asks the database several
   times per song, and once a second it kept a core of the phone busy (seen on the Pixel 9 Pro XL, 2026-12-28, 2,867 files). The download of models and a waiting AcoustID key are followed
   as before.

## The bar

6. **Four places:** Songs, Suggestions, Log, Settings. The bar floats at the bottom of these four screens only: not in a song, an
   opened tile, the clean-up, the licences, the setup, and not while the search is open. The place shown is a pill with its name;
   the others are icons that a screen reader names. A name that does not fit (font scale 2) is left out, never cut.
7. **The badge** on Suggestions is the number of songs that have some (`ListState.suggestionSongs`); none at 0 and none while the place itself is shown, "99+" above 99. It
   shows in both modes. Since release 10 Songs has one too, for the new songs (`SPEC-new-songs-badge.md`).
8. **"Work on songs now"** is a button beside the bar on Songs and Suggestions, with the same dialog as before. It and the
   settings leave the top of the list; "Undo the last run" and the search stay there.
9. **Back** from Suggestions, Log and Settings leads to Songs; from Songs it leaves the app. Changing places never piles screens up.
10. The last row of every list can be scrolled clear of the bar; the letters of A–Z end above it.
11. When the system removes animations the pill does not move. (Release 12: how tiles, pictures and the pill move is in `SPEC-lively-look.md`.)

## Suggestions as a place

12. The filter "With suggestions" of SPEC-suggestions 15 becomes the place Suggestions: every song that has a suggestion, newest
    first, without groups, order or gap filter. The chip goes.
13. The manual mode's card with "Accept all" is there and no longer above Songs, without "Look through", which only led here. A run of
    "Accept all", how it ended and its note show in both places. The status card's "Look through" and the notification's tap
    open the place.
14. When the last suggestion goes the place stays and says that none waits; it no longer turns into the plain list by itself.

## The log

15. **What the app changed, newest first,** by day (Today, Yesterday, the date), each entry with its time, the song's cover,
    title and artist, and each changed item with its value before and after, in the words of the undo card
    (SPEC-changes-shown). A tap opens the song. A song that is no longer on the phone says so and opens nothing.
16. **Source: the undo steps,** as they are (`UndoSteps`). So a change that was undone and everything before "Delete undo data"
    are not in the log; a step from before the change records says "What exactly changed was not kept for this change."
    The app's runs stay on "What is running".
17. The newest 300 changes are shown (*Claude's choice*: each holds two small pictures in the database, which the log does not
    keep). When there are more, the end of the list says so.
18. It is read off the main thread when the place comes to the front and when a run ends while it is there. A read that fails keeps
    what was shown, and the first one shows a sentence instead of an empty log.

## Testing Strategy

- Each setting is found on its page and on no other; the tiles' lines for every state; the tile left out without a key.
- The bar: places, badge (0, 1, 99, 100), what is selected, German at font scale 1 and 2 in native graphics, no name cut.
- The navigator: changing places keeps one screen above the list; saved and restored.
- Suggestions: the builder's list in both modes with the gap filter and the fold on; the empty place.
- The log: days across midnight and in the phone's time zone; steps with a record, without, unreadable; a song that is gone;
  more than the limit; a read that throws; the end of a run reads again; the log's own reading starts nothing.

## Out of scope

A search in the settings (since release 12: `SPEC-settings-search.md`); a filter in the log; keeping changes after an undo.
