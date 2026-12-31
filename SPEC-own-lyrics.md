# Spec: lyrics the owner pastes (release 14)

Delta spec for `lyrics`, `tags`, `pipeline`, `library` and `app-shell`. Owner, 2026-12-30, as in `SPEC-lyrics-wider-search.md`. It changes the
"never by hand" of `SPEC-app-shell.md`: a whole text can be pasted; single lines are still not edited in the app.

## The page

1. **Where.** A song without lyrics, for which nothing is still to come, has "Paste lyrics" in the lyrics card. Every other song the app can
   write has "Replace lyrics" in the menu of its view. A text the phone could not time has "Change text" in the card.
2. **The page** has one field, "Paste from clipboard" and "Save and time". The clipboard is read only on that tap. A text pasted before is in the
   field. The field takes at most 20,000 characters.
3. Below the field stands how many lines are sung (neither blank nor the name of a part such as "[Chorus]"), that the text stays on the phone,
   and, for a song that has lyrics, that they are replaced and that this can be undone. Without a sung line nothing can be saved. When the text brings its times along, the button is "Save". Nothing of the
   text is sent anywhere.

## Timing

4. **Kept.** A saved text is a row in `owners_lyrics`, one per song: `waiting`, `misfit`, `cannot` or `kept`. It belongs to the song, not to a stamp
   of its file. With the save, what `pipeline` remembers of the song's lyrics is over
   (a failure and a write the owner took back stay: they are about the file), and so is a suggestion for the lyrics, whatever stamp it was made for. While there is a row, in any state, the app looks up no
   lyrics for the song, times no other text and writes no other lyrics; what a run finds that had the song already is not written: the last look for a text of the owner's comes after every service was asked.
5. **At once.** Saving takes the grant to write the song (the system may ask) and starts the service. Own texts go before all other work of the
   service, also without the charger, while the battery is above 20 %, in both modes, and also when synced lyrics are off the bar. Without the
   models, the grant or the charge the text waits (without the grant it counts among the songs that wait for the app, in both modes: `SPEC-write-grants.md`,
   kind 5; without the models the status card says so: `SPEC-status.md`, state 15): it counts as work left, and the end of the models' download, every run of the job and the
   charger start it again.
6. The text is timed like LRCLIB's plain lyrics, with the usual floor: the owner says it is this song's.
7. **A text with times** (LRC) is written with them, without the models.
8. **Written** as synced lyrics with the `.lrc` beside it, as an owner's change: one undo step, the memories go along, a suggestion for the lyrics
   ends. The row goes. Undone, the song has what it had before, and the app leaves it alone.
9. **It does not fit** (`misfit`: too little agreement), or the phone cannot time it (`cannot`: no words, the song or the text too long (SPEC-lyrics, "Boundaries"), the sound cannot be read, the
   file cannot be written, three attempts that did not end): the card says so and offers "Change text" and "Save without times". Without times it is
   written as plain text, an `.lrc` of the app gets the same text, and the row stays as `kept`: the app never replaces it by itself.
10. The own text is the only one in the file afterwards: other lyrics fields of the file (`USLT`, `SYLT`, `LYRICS`, `UNSYNCEDLYRICS`, `©lyr`) go with
    the same write, so no player shows the old ones. An `.lrc` of another program is left alone.
11. **"Start over"** drops a text that could not be timed, and the app looks for lyrics itself again. One that waits stays, and so does
    one that was kept while the file holds it. Once that write was undone, the file holds other lyrics or none, and the row goes too. Whether it
    does is read from the index, and only from a row of the file as it is now; otherwise the row stays.
12. The song view and the list say what the text is doing ("Your text is waiting for its times", "is being timed now", "does not fit the
    singing"); for a kept one they say what the file has.

## Every way it can end

| What happens | The row | The file |
|---|---|---|
| Written | gone | the own text with times |
| The file changed or is gone meanwhile, or the grant is | `waiting` | as it was |
| No room for the safety copy | `waiting`, the service stops | as it was |
| The write failed and was put back | `cannot` | as it was, the memories go along |
| Cancel, the service's time limit, a model that is broken | `waiting` | as it was |
| The app is killed while timing | `waiting`, one attempt counted | as it was |
| The app is killed after the write, before the row goes | `waiting`, timed and written once more | the own text |
| The owner changes the text while the old one is timed | the new one, `waiting` | the old one is not written |
| The song leaves the library | gone | |

Who changes it: the page, "Save without times", "Start over" and the service. The app's own writes change none, and no write of the app makes a text
wait again.

The text is not part of a backup (`SPEC-backup.md`): what was written is in the songs.

## Open

- [x] On the phone (Pixel 6, 2026-12-30): paste a text for a song without lyrics, unplugged; one of another song; one with times; one without the models; undo.
- [ ] No native speaker has read the texts in the nine languages other than English and German.
