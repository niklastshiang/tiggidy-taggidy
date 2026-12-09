# Delta spec: untimed-lines — every line of the lyrics in the file

Status: proposed on 2026-12-08; approved by the owner on 2026-12-09 ("Ja, freigeben"), with Claude's choices below.
Intent: `docs/intent/release-5.md` (confirmed by the owner on 2026-12-08). Release 5. Builds decision 3a of SPEC-pipeline, which the app has kept only for the `.lrc`.

Changes the shipped module `tags`; `library`'s check follows.

## Today

The aligner gives no time to a line it has no letters for: digits only, or another script (SPEC-lyrics, "Text for MMS"). Such a
line is in the `.lrc` next to the song but not in the file's lyrics, so a player that reads the file skips it.

## What changes

1. `write_synced_lyrics` puts **every** line into the lyrics field (`USLT`, `LYRICS`, `©lyr`): the same text as the `.lrc`, an
   untimed line as plain text after the line before it. Without a single timed line nothing is written, as before.
2. `SYLT` (MP3) keeps the timed lines only: a frame of times has no place for the others.
3. **Reading:** when an MP3's `SYLT` and its lyrics field have the same timed lines, the field is read, because it has the others
   too. When they differ, `SYLT` first, as before. So the song view shows all lines in every format.
   As built (tags-22, 2026-12-09): the lines are the field's and the times of the timed ones stay the `SYLT`'s, which has
   milliseconds where LRC text has hundredths; "the same" is compared as LRC text, without the spaces around a line. A text
   without an untimed line changes nothing.
4. `library`'s check compares all lines of the field, and the timed ones of `SYLT`.
   As built (library-23, 2026-12-09): the check reads the song as the core gives it (3), so a field with a line missing or
   one too many puts the copy back; the timed lines of an MP3 are compared with their milliseconds.
5. The clean-up (SPEC-lyrics-cleanup 13) keeps the untimed lines of both, as it does now.
6. **Songs written before** are not written again for this: few songs have such lines, and their `.lrc` has them.
7. No time is made up for a line.

## Claude's choice, for the owner

- 6: only songs that get their lyrics from release 5 on.

## Testing Strategy

- **Rust:** every format with an untimed line first, in the middle, last and two in a row: written, read back, the same lines;
  property: the field's text is the `.lrc`'s. An MP3 whose `SYLT` and field differ. Both versions of ID3v2.
- **Kotlin:** the check accepts such a song and refuses one with a line missing.
- **Symfonium:** one real file with an untimed line, before the release. When it shows the line badly or loses the timing of the
  rest, that goes to the owner before anything is released.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green.
2. A song with a line of digits has it in its own lyrics after the alignment, and "Take back change" gives the file back byte for byte.
