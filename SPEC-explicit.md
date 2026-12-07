# Delta spec: explicit — the "E" next to the title

Status: approved by the owner on 2026-12-07 ("Ja, freigegeben"), with Claude's choices below.
Built: tags-16, library-20, app-shell-48, app-shell-49 (2026-12-07). Intent: `docs/intent/release-4.md`
(confirmed by the owner on 2026-12-07). Release 4.

Changes the shipped modules `tags` (reads and writes the mark), `library` (the write's check) and
`app-shell` (the index, the "E", the switch). It is no item of the bar: a song without the mark
misses nothing.

### What the sources say (read on 2026-12-07)

- **Values:** 0 none, 1 explicit, 2 clean, in MP4's `rtng` (<https://docs.mp3tag.de/mapping/>).
  `lofty` 0.25.5 also reads 4 as explicit, a value Apple used in the past, and writes 1 (its
  `AdvisoryRating`).
- **Fields:** `lofty` maps `ItemKey::ParentalAdvisory` to `rtng` in MP4 and to `ITUNESADVISORY` in
  ID3v2; it has no mapping for Vorbis comments (its `tag/item.rs`). Mp3tag documents the field for
  MP4 only.
- **No online source:** MusicBrainz' pages on recordings, releases, the API, the style of recordings
  and disambiguation comments name no field and no rule for explicit or clean
  (<https://musicbrainz.org/doc/Recording>, <https://musicbrainz.org/doc/Release>,
  <https://musicbrainz.org/doc/MusicBrainz_API>, <https://musicbrainz.org/doc/Style/Recording>,
  <https://musicbrainz.org/doc/Disambiguation_Comment>). Its ticket system was not read. So the
  mark comes from the file or from the owner's hand.

## What changes

1. **Reading:** `SongDetails` gets `explicit: bool`: true for the values 1 and 4 in MP4's `rtng`,
   in ID3v2's `TXXX:ITUNESADVISORY` and in the Vorbis comment `ITUNESADVISORY` (FLAC, Ogg, Opus;
   read from the comments themselves). Every other value, text that is no number, and no field:
   false. The primary tag first, then the others, as for every field.
2. **The index** keeps it in a new column. Its read version goes up, so every song is read once
   again after the update, as with earlier versions.
3. **The "E":** a small box with an "E" behind the title, in the list (rows and large cards) and in
   the song view. A long title is cut before the "E", never the "E" itself. TalkBack reads
   "explicit" after the title.
4. **The switch:** the song view's tags have a row "Explicit" with a switch, for every song in a
   format the app can write. It shows what the file says. The index knows the codec, so these are the
   songs in MP3, AAC, Vorbis, Opus, FLAC and ALAC; a Speex file or an MP4 with another codec has no
   switch.
5. **When it is written:** on leaving the song view, like a cover chosen by hand (SPEC-cover 13), by
   the same rules: a line says "Used when you leave"; switching back cancels it; the app going to
   the background writes nothing. What the owner changed in one visit (the cover, this mark, the
   BPM of SPEC-tempo) is **one write with one undo step**. The list's line names what changed:
   "<title>: cover changed, marked as explicit". When the chosen cover cannot be fetched, the mark is
   written all the same and a second line says what became of the cover.
6. **What is written:** `write_explicit(fd, on)`. On: the value 1 in the format's own field (1).
   Off: the field goes, from every tag of the file that has it. "Clean" (2) is never written; it
   goes only when the owner switches the mark on. Every other field stays, as for every write
   (the guard of SPEC-tags). `rtng` is one byte, as other programs write it: `lofty`'s own setter
   writes four, and a reader that takes the first would see 0. From an ID3v2 tag in front of a FLAC
   stream the field is cut out and the tag keeps its length; when that tag holds the mark and has a
   flag set (unsynchronisation, an extended header), nothing is written. `library`'s check reads the
   mark back.
7. **Only the owner sets it.** The job never writes the mark.
8. **The app's own write does not start work:** who can change the stamp here: the owner's leaving,
   the undo, another app, the user. After the owner's write the memories of `pipeline`, `identify`,
   `cover` and `tempo` go along to the new stamp (`memoriesFollow`); a test shows that the
   next run leaves the song alone. A song whose mark alone was changed does not count as "cover
   chosen by the owner".
9. All texts in English and German; the "E" and the row are drawn for the owner first.

## Claude's choices, for the owner

- Written on leaving, not at the tap (5): one write and one undo step for everything changed in a
  visit, and nothing written after switching on and off again.
- Off removes the field instead of writing 0 or 2 (6): 2 would claim a cleaned version, and no
  field says the same as 0.

## Testing Strategy

- **Rust:** every format with 0, 1, 2, 4, 7, "yes" and no field; a file with two tags that differ;
  writing on and off, on again over 2, every other field and the audio unchanged.
- **Kotlin:** the index's column and the reading after the update; the write on leaving (once; not
  after switching back; not in the background; together with a cover as one step); 8.
- **Compose, native graphics mode:** a long title with the "E" in a row, a large card and the song
  view; both languages.
- **Files from elsewhere:** real files with the mark from a shop's download and from Mp3tag, when
  the owner has some; write, read back, undo byte for byte.

## Boundaries

- **Always:** show only what the file says, or what the owner set.
- **Ask first:** an online source; an item of the bar; a filter by the mark.
- **Never:** guess from the words of the lyrics; write the mark without the owner.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green.
2. On the Pixel 6: a song whose file has the mark shows the "E" in the list and the song view; one
   set by hand shows it after leaving, and another tag editor reads the value 1; "Take back change"
   gives the file back byte for byte.
