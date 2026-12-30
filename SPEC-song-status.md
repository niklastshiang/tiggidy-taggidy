# Delta spec: a song's standing at a glance

Status: two ideas of the owner of 2026-12-29 for release 13.0: a song that is done is shown by a sign instead of the words "Meets the bar", and a song whose
quality is not measured yet has no colour, or grey, until it is. He saw the drawing the same day and chose "Ja, so bauen". Details marked *Claude's choice* are for his eyes
on the phone. Changes `app-shell` only; nothing new is stored, no dependency is added. Drawings: `docs/drawings/release13/song-status-list.png` and `song-status-quality.png`.

## A song that meets the bar

1. **Rows and cards** show the cookie with a tick that the cards of new songs have since release 3 (`SPEC-expressive-look.md` 12), and no words for it. What else there is to say
   stays ("1 declined"), without a dot before it. A screen reader hears "Meets the bar" from the mark.
2. **The header of a group that is done** says the number of songs and has the mark beside the arrow. A screen reader hears "12 songs · all meet the bar". (This replaces "no check mark"
   of 2026-12-07, `SPEC-long-list.md` 6.)
3. **The song view** has the mark beside the line under the strip; the line says "9 of 9" and what else there is. A screen reader hears the whole line with "meets the bar".

## A quality that is not measured yet

4. **When it is open:** the memory of the check has nothing for the file as it is (`Examined.NotYet`), the core can decode the format, and the file's own facts do not already make the light red. The check can only
   lower a light, so a red one (an MP3 at 96 kbit/s) is red at once. Opus, ALAC and WAV are never measured (`SPEC-quality-check.md` 7) and have the light of their facts from the
   start, and so has a file that turned out not to be checkable.
5. **The mark `NOT_MEASURED`** of the item "quality": not met, and no gap. In the strip and in "What the marks mean" it is a thin grey line where the others are pills, in the song view a ring with an
   hourglass. A song with nothing else open has the empty grey cookie with an hourglass and the words "Sound quality not measured yet". A song with gaps says its gaps.
   Shape and sign tell the marks apart, not the colour alone.
6. **Counting:** such a song does not count as meeting the bar, its group does not fold, and "Only gaps" does not list it, since nothing is missing that anyone could add. When the
   measurement finds it clean, it becomes done in the list like any other (`SPEC-expressive-look.md` 12); when not, it reads "low" or "damaged".
7. **The quality card** is grey, says "Not measured yet" with the hourglass, the format on a line of its own, and "Happens as soon as the phone is charging." The details unfold as before.
8. **Songs that are there twice:** the page says "Not measured yet" instead of the light's word. The open quality counts as an item the file has, so a file does not lose against one that
   was measured (*Claude's choice*); which file is recommended is worked out as before.

## Who changes the state

| What happens | The memory of the check | The song |
| --- | --- | --- |
| The job measures at the charger | written | gets its light |
| The app writes the file (job, alignment service, the owner's change, undo) | moves along with the stamp | keeps its light |
| Another app changes the file | belongs to the old stamp | is open again until the next measurement |
| "Start over" | forgotten on purpose | is open again |
| The check fails or never ends | "cannot be checked" | has the light of its facts |
| "Quality" is off in the bar | any | has no mark for it and can be done without a measurement |

The app's own writes do not turn a song grey: that is the rule of `QualityMemory` and its tests, unchanged here. With "existing songs" off in the settings, older songs nobody measured
stay grey; that is meant, since nothing is known of them.

## Tests

`BarViewsTest` and `QualityWordsTest` (when it is open, over the table of verdicts, and that every place says the same), `ListStateBuilderTest` (counts, folding, "Only gaps", becoming done),
`RowLineTest` and `RowNoteLayoutTest` (the line, English and German, two font scales), `MarkPicturesTest` (the thin line, from the pixels), `ListScreenTest`, `ListFoldTest` and `ListMotionTest`
(the mark and what a screen reader hears), `SongCheckTest`, `SongTextsTest`, `SongStateBuilderTest` (card, line, state), `DuplicatesPagesTest`.

## On the phone

- [ ] After the update, away from the charger: which songs are grey, and whether the list still reads well.
- [ ] A new FLAC: grey hourglass, then at the charger the tick, with the list open.
- [ ] An MP3 at 96 kbit/s is red at once; an Opus file has its colour at once.
- [ ] TalkBack in the list, on a folded group and in the song view.
- [ ] Font scale 2, light and dark: mark and words in a row, the grey card.
