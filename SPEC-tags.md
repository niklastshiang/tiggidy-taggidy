# Spec: tags — V1

Status: approved by the owner on 2026-11-29 with the answers to the open questions (1 C, 2 A);
built, checked on the owner's Pixel 6 and accepted by the owner on 2026-11-29.

Module `tags` from `CAPABILITY-MAP.md`. Rust, in `core/`, called from Kotlin through UniFFI
(ADR 0002). Depends on no other module; `pipeline` uses it, `library` hands it the open file.

## Objective

`tags` reads what a song already has and writes what V1 adds: synchronised lyrics. It also
decides the lyrics part of the owner's bar ("a song is done when synchronised lyrics are
embedded or sit next to it as an `.lrc` file; an instrumental is marked as one",
`docs/intent/tiggidy-taggidy.md`). The rest of the bar (mood, genre, basic tags, cover, quality)
belongs to later modules. Since release 3 the module also writes the empty basic tags and the cover
(`write_basic_tags`, `write_cover`); their rules are in `SPEC-identify.md` and `SPEC-cover.md`. Since
release 4 it writes the BPM (`write_bpm`, `SPEC-tempo.md`), the explicit mark (`write_explicit`,
`SPEC-explicit.md`) and lyrics without their credits (`write_plain_lyrics`, `replace_synced_lyrics`,
`SPEC-lyrics-cleanup.md`).

What V1 writes (owner, 2026-11-29, amending assumption 3 of `CAPABILITY-MAP.md`): an `.lrc` file
next to every song (written by `library`, text made here); **the LRC text in the file's lyrics
field in every format** — `USLT` (MP3, AAC), `LYRICS` (FLAC, Ogg Vorbis, Opus), `©lyr` (MP4) —
because the owner's player (Booming) and many others read synced lyrics only from there, not from
`SYLT` (checked on the phone 2026-11-29); and, for MP3, a `SYLT` frame as well. The other fields
keep their values; `lofty` rewrites the tag to do so (frame order, string terminators and padding
may change; owner, 2026-11-29).

### What it provides

```rust
/// What a song already has, read once before the pipeline decides what to do.
pub struct SongTags {
    pub title: Option<String>, pub artist: Option<String>, pub album: Option<String>,
    pub duration_ms: u64,
    pub lyrics: LyricsState,
}
pub struct LyricsState {
    pub synced: Option<Vec<TimedLine>>,  // SYLT (MP3), or LRC text in LYRICS / ©lyr / USLT
    pub plain: Option<String>,           // USLT (MP3), LYRICS (Vorbis), ©lyr (MP4) without timestamps
    pub instrumental: bool,              // the `.lrc` marker line, see "Rules"
}
pub struct TimedLine { pub start_ms: Option<u32>, pub text: String } // None: a line without a timestamp

fn read_tags(fd: i32) -> Result<SongTags, TagsError>;             // read-only descriptor
fn write_synced_lyrics(fd: i32, lines: Vec<TimedLine>) -> Result<(), TagsError>; // every format, "rw"
fn format_lrc(lines: Vec<TimedLine>) -> String;
fn parse_lrc(text: String) -> Option<Lrc>;                       // None: not LRC; lines, instrumental
fn lyrics_done(lyrics: LyricsState, lrc_next_to_it: Option<String>) -> bool;
```

The functions are exported through UniFFI. **Kotlin keeps the descriptor** (`ParcelFileDescriptor.fd`)
open during the call and closes it afterwards. Rust borrows the descriptor number for the call
and takes its own duplicate (`dup`, close-on-exec), which it owns, rewinds to the start and closes
when done (owner, 2026-12-01, decision 1 below; ADR 0002's "Rust owns the descriptor" holds for
the duplicate). Borrowing a raw descriptor number is the project's one `unsafe` call; it lives in
the crate `core/fd` alone (CONSTRAINTS.md, exception E1), and `tiggidy-core` stays at
`unsafe_code = forbid`. The duplicate shares the file offset with Kotlin's descriptor, which
Kotlin does not use after the call. `write_synced_lyrics` is what `library`'s `SongResult.edit`
calls for every song; it writes the lyrics field (and `SYLT` for MP3); the descriptor must allow
writing.

### Rules (tested)

- **Formats read:** the seven MIME types of `library` (MP3, FLAC, Ogg Vorbis, Opus, MP4/M4A,
  AAC) through `lofty`. A file `lofty` cannot read gives `TagsError::Unreadable`; the song is
  skipped, never written.
- **Synced lyrics found** when: an ID3v2 `SYLT` frame with millisecond timestamps (MP3), or a
  `LYRICS` Vorbis comment (FLAC, Ogg, Opus), `©lyr` (MP4) or `USLT` (MP3) whose text parses as
  LRC with at least one timestamped line. Several sources: `SYLT` first (from release 5 with the
  lines without a timestamp of a lyrics field that has the same timed lines, SPEC-untimed-lines 3), then any lyrics field
  with timestamps, `LYRICS` before `UNSYNCEDLYRICS` and every `USLT` frame looked at (found on the
  phone, 2026-12-02: a FLAC with plain text in `UNSYNCEDLYRICS` hid the LRC written to `LYRICS`
  and was aligned again at every run). Header lines alone (`[ti:…]`) are not timestamps.
- **LRC:** `[mm:ss.xx]text` lines, also `[mm:ss.xxx]` and `[mm:ss]` when parsing; header tags
  (`[ar:…]`, `[ti:…]`, `[offset:…]`) are read (offset applied) and not written; several
  timestamps on one line give several lines; a name the format does not know counts as a header only
  in small letters ("[id: …]"): "[Chorus: <name>]" is a section name and stays a line (2026-12-08, review
  of release 4: the clean-up dropped it, against SPEC-lyrics-cleanup 5); `format_lrc` writes `[mm:ss.xx]` sorted by time,
  and a line without a timestamp as plain text (players show it, `lyrics` decides when that
  happens). Round trip: `parse_lrc(format_lrc(x)) == x` for timestamped lines (tested with
  property tests over generated input).
- **SYLT written** as: ID3v2.4 when the file has ID3v2.4, else the file's version; encoding
  UTF-8 for v2.4 and UTF-16 for v2.3; language `und`; timestamp format milliseconds; content
  type lyrics; description empty. An existing `SYLT` with the same language and description is
  replaced; other frames stay untouched. Lines without a timestamp are left out of `SYLT`;
  the lyrics field has them from release 5 on (SPEC-untimed-lines 1).
- **No frame is lost by the write** (owner, 2026-12-03; found by the review before release 1:
  lofty writes a v2.3 tag without the frames that belong to v2.4 only, `TSOA`, `TSOP`, `TSOT`,
  `TMOO`, `TSST`, `RVA2`, `TDRL`, `TDEN`, `TDTG`, `TPRO`, `ASPI`, `EQU2`, `SEEK`, `SIGN`, and
  only logs it; sort names and the mood are common in v2.3 files):
  - A v2.3 tag that holds one of those frames is written as v2.4, so every frame stays. A v2.3
    tag without them stays v2.3. (Not chosen: writing only the `.lrc` for such files; always
    writing v2.4.)
  - Before anything is saved, the frames the write would produce are compared, by frame id and
    count, with the frames the file has (read raw, the app's own `USLT` with empty description
    and `SYLT` apart). If one would be missing (a v2.2 frame without a v2.4 name, a frame lofty
    cannot parse), the tag is not touched: the outcome is `Unsupported`, nothing is written
    into the file, and the `.lrc` next to the song is still written. This last rule is Claude's
    cautious choice, for the owner to confirm.
  - The same comparison holds for the other formats (Vorbis comments by key and count, MP4
    atoms by identifier and their values' count): a write that would lose a field is not made.
    The file's side is read raw here too (second review, finding G, 2026-12-05): the entries
    of every `VORBIS_COMMENT` block and the `PICTURE` blocks of a FLAC, the comment header of
    Ogg Vorbis, Opus and Speex, the `ilst` items `lofty` reads in an MP4 (values without
    content left out). So a field `lofty` drops while reading stops the write: an entry
    without `=`, a key or a value it refuses, a picture that does not decode, a second comment
    block, an MP4 value of an unknown type or a second value of a flag. Pictures are counted
    together, wherever the file keeps them. For the write, `lofty` reads without its
    conversions, so a track number "3/12" and an old `gnre` next to `©gen` are written back
    as they were. A file whose fields cannot be read raw is not written either. Measured on
    2026-12-05: a write in memory over the owner's 1,797 local files went through for every
    one, as before.
- **A language that is not one** (owner, 2026-12-03; found on the phone before release 1: a
  song with a `COMM` frame whose language was three zero bytes was aligned for minutes and then
  could not be written, because lofty refuses to write such a frame): a `COMM` or `USLT` frame
  of the file whose language is not three ASCII letters is written with the language `XXX`,
  which ID3v2 gives for "unknown"; its encoding, description and text stay. This is the one
  place where the write changes a frame it does not own on purpose; what `lofty` evens out is in
  the next point. (Not chosen: shipping it as known;
  checking before the alignment and leaving such songs without lyrics.)
- **Lyrics3 tags do not count** (2026-12-08; `lofty` reads them since 0.26.0): the lyrics of such an old
  tag at the end of an MP3 are not the song's lyrics, because players do not show them. The tag
  stays in the file. (Claude's choice: it is what the app did before.)
- **What `lofty` evens out** when it writes a tag back (2026-12-08, the basic tags filled in copies
  of 323 of the owner's files, every field compared with another library, mutagen): an empty value
  of a field the app does not own goes (`copyright=` in a FLAC, an empty `USLT`), `image/jpg`
  becomes `image/jpeg`, a comment loses a second, empty text. No value was lost and the audio
  was the same in every file. One fault was found there and is fixed: the address of a link
  frame (`WXXX`) with a UTF-16 description was written in UTF-16 too and read as "ÿþh" elsewhere;
  ID3v2 has it in Latin-1 always. Releases 1 and 2 had it as well; a link they broke is not mended.
  Since `lofty` 0.26.0 (2026-12-08) the library writes it right by itself.
- **Files from elsewhere** (owner, 2026-12-03: "Vor Undo beheben"; a lyrics write in memory
  over the owner's 1,797 local files refused 38). Each kind is rebuilt in
  `core/tests/tags_files_from_elsewhere.rs`:
  - *Bytes between the `ID3v2` tag and the audio* (20 MP3: about 1 kB of zero bytes that the
    tag's size does not count; lofty looks 1,024 bytes far by default): the first audio frame
    is looked for up to 64 kB behind the tag, in reading and in writing. Those bytes stay
    where they are. (64 kB is Claude's choice: far above what was seen, and a file that is no
    song is still given up quickly.)
  - *An `ID3v2` tag in front of a FLAC stream* (17 FLAC): the lyrics go into the Vorbis
    comments as for any FLAC, and the tag in front stays byte for byte. It is read only for
    what the Vorbis comments do not have, and written into only when the owner switches "Explicit"
    off (SPEC-explicit 6).
  - *Two `ID3v2` tags in front* (4 MP3, 2026-12-08: an old one of `ffmpeg` behind the one a tag editor
    wrote): the first is edited and written as it stands alone, the second stays byte for byte.
    Before, the second's values were written over the first's; one song would have lost a longer
    title and its genre. Reading still takes both as one tag, the second's values first, so a field the
    app writes and the second has too fails the check after the write, and the file is put back.
  - *A frame lofty cannot parse* (1 MP3: a `TDRC` holding two years): an MP3 or AAC file is
    read leniently, so one such frame no longer makes the file unreadable; the frame's value
    is then not there for the app. In the write, a frame of the file that the lenient reading
    left out is put back with the bytes it had, when the tag is v2.4, stays v2.4 and the frame
    has no flags; in any other case the comparison above finds the frame missing and the write
    is not made. The other formats are still read as before; their write is compared with the
    fields read raw (above).
  - *An `ID3v1` tag behind the `ID3v2` tag* (found 2026-12-18 over copies of real files: 8 of 21 MP3s; in
    the owner's two music folders 1229 of 1289 MP3s, about 95 in 100, carry both) **and an `APEv2` tag**
    (As built; owner not asked, owner decided on 2026-12-18 only that the fault is mended in release 7).
    The fault: the year was read key first across all tags, and lofty gives the `ID3v1` year as `Year`
    and the `ID3v2` year (`TDRC`, `TYER`) as `RecordingDate` (lofty 0.26 `ItemKey::Year`: "Since ID3v1 only supports
    years ... this key will have priority over `ItemKey::RecordingDate`"; `Tag::date` asks `RecordingDate`
    first), so after a year was written into the `ID3v2` tag the old `ID3v1` year was read back; the write's
    check read the old year, found it not the one written, and the write ended as "did not work" with the
    file put back. The rules now: (1) **Reading** takes the primary tag first (for an MP3 the `ID3v2` tag),
    then `ID3v1`, then `APEv2`, each field from the first tag that has a value (the year per tag: year,
    recording date, release date). A field the `ID3v2` tag lacks is still read from the others, as before.
    (2) **Writing** the title, artist, album, year and track number (the basic tags, the replaced ones, the
    names) into the `ID3v2` tag brings the same field along in an `ID3v1` tag the file has, patching its
    bytes in place (the audio, the other fields, the comment and the genre byte stay as they are; a file
    without the tag does not get one; the tag is never removed). What `ID3v1` cannot hold is not cut into
    something false: a text of more than 30 bytes is cut to its first 30 (the format's nature; the owner was
    told so with the question below and did not object: recorded as told, not as decided), a text with a
    letter outside Latin-1 (or a zero byte) is written **empty** (30 zero bytes; owner, 2026-12-18, "B, leer",
    to the question below, replacing the first build, which left the field as it was: "nothing false
    rather than something stale"). *Claude's reading of the owner's B; owner not asked:* the same for a year
    that cannot be written (above 9999: four zero bytes) and for a track number above 255 in a v1.1 tag
    (track byte 0 = none); a track in a v1.0 tag (a comment of 30 bytes) has no field, so nothing is written
    and nothing can be emptied. The reader reads the `ID3v2` value first, so an emptied field costs the bar
    nothing where `ID3v2` holds the value (`held` does not count a field of zero bytes, `an_id3v1_tag_that_was_emptied_does_not_hide_the_value_of_the_id3v2_tag`); where
    `ID3v2` lacks it, the emptied field is missing, which is true. The undo still gives the whole file back. (3) **Filling**
    counts a value of the `ID3v1` tag as a value (the reader falls back on it), so a field it holds is not
    filled. (4) The undo gives the whole file back byte for byte (the safety copy is the whole file), the
    write's check reads back what the player will most likely show. (5) The `APEv2` tag is read after the
    other two and never written; one that disagrees stays as it is. (6) The genre byte and the comment of
    `ID3v1` are not touched: the genre (a number of the old list) cannot hold a subgenre, and the reader
    reads the `ID3v2` genre first. (7) The tag is what the last 128 bytes say, as for the reader (`lofty`):
    bytes at the end of a file that start with `TAG` are taken for the tag, and a file whose audio ends so by
    chance would have 125 of its last bytes patched; the write's check (audio facts: codec, rate, channels,
    duration) does not compare audio bytes and would not see it. Seen over 64 real MP3s: no such file; the
    chance is about 1 in 16 million per file (reviewed 2026-12-18, as built; owner not asked). The index's
    read version went to 4, because the year read for a file with both tags changed. Tests: `core/tests/tags_id3v1.rs`, `ReplaceTagsWriteTest` (the write,
    its check and the undo with an `ID3v1` tag). **Question for the owner, answered 2026-12-18 ("B, leer"):**
    for a file with an old `ID3v1` tag, when a new value has characters outside Latin-1, (A) keep the old
    value there or (B) empty the field; values that are too long are cut to 30 characters as every tagger
    does. (German, as asked: "Bei Dateien mit altem ID3v1-Tag: Wenn ein neuer Wert Zeichen außerhalb von Latin-1 enthält, soll dort (A) der alte Wert bleiben oder (B) das Feld leer werden? Zu lange Werte werden wie bei jedem Tagger auf 30 Zeichen gekürzt.") B is built (commit of identify-21 below; the tests that pinned "left as it was",
    `a_value_id3v1_cannot_spell_leaves_its_field_as_it_was`, now say "is written empty there").
    **Known limit (reviewed 2026-12-18):** the write's "audio unchanged" check compares facts (codec, rate,
    channels, duration), not bytes, so it cannot catch a patch into a false `ID3v1` tag, i.e. audio whose
    last 128 bytes happen to start with `TAG`; the odds are about 1 in 16 million per file, and the library reads such bytes as a tag as well.
- **Instrumental marker** (owner, 2026-11-29): an `.lrc` holding exactly the line
  `[00:00.00]♪ Instrumental ♪` (`instrumental_lrc()` makes it; `parse_lrc` reports it as
  instrumental). As built, the line goes into the file's lyrics field too (and `SYLT` in an MP3),
  as any synced line. Where the decision comes from is `lyrics`' (LRCLIB's
  `instrumental` flag, or the alignment finding no vocals).
- **Done** (`lyrics_done`): synced lyrics embedded, or an `.lrc` next to it that parses as LRC,
  or the instrumental marker.

## Tech Stack

Rust 1.100.1 (edition 2024), `lofty` =0.26.0 (MIT OR Apache-2.0, named in ADR 0002; read on
2026-12-08: released 2026-12-05, MSRV 1.89, `SynchronizedTextFrame` reads and writes `SYLT`,
`AudioFile::read_from` / `save_to` work on any Read + Write + Seek + Truncate + Length type),
UniFFI 0.33.0. A property-test crate for the LRC round trip (`proptest`, dev-dependency;
version checked when added). Versions go into ADR 0003's table.

## Commands

```sh
scripts/check.sh fast        # after every change (clippy, fmt, floor)
scripts/check.sh task        # before every commit (cargo llvm-cov as CONSTRAINTS.md says, Kotlin tests)
```

## Project Structure

```
core/src/tags/mod.rs      the module and its public types
core/src/tags/read.rs     read_tags, lyrics_done
core/src/tags/write.rs    write_synced_lyrics
core/src/tags/basic.rs    write_basic_tags
core/src/tags/cover.rs    write_cover
core/src/tags/bpm.rs      write_bpm, bpm_is_open (SPEC-tempo)
core/src/tags/names.rs    write_names (SPEC-names 12)
core/src/tags/explicit.rs write_explicit (SPEC-explicit)
core/src/tags/in_place.rs lyrics that are there, changed where they stand (SPEC-lyrics-cleanup)
core/src/tags/bar.rs      the bar (SPEC-tags-bar)
core/src/tags/details.rs  read_song_details, FileFacts
core/src/tags/guard.rs    no frame lost: the raw ID3v2 tag walked and compared
core/src/tags/raw.rs      no field lost: Vorbis comments and MP4 atoms read raw
core/src/tags/ffi.rs      the UniFFI exports
core/src/tags/lrc.rs      parse_lrc, format_lrc
core/src/tags/fd.rs       the song file behind Kotlin's descriptor: a rewound duplicate
core/fd/                  tiggidy-fd: duplicate a borrowed descriptor number (the one `unsafe`, E1)
core/tests/tags_*.rs      round trips on generated files
app/…/library/            SongResult.edit calls write_synced_lyrics for every format (one call site)
```

## Code Style

Plain functions on values; `lofty` and the descriptor stay at the edges. Errors as one
`TagsError` enum exported through UniFFI, no panics across the boundary.

## Testing Strategy

- **Unit tests** for LRC parsing and formatting, the `SYLT` mapping, the "synced found" rules and
  `lyrics_done`; property tests for the LRC round trip.
- **Round trips on real file structures:** test files are built in code at test time (an MP3 of
  a few silent frames, a FLAC with STREAMINFO, Ogg and Opus pages with their headers, a minimal
  MP4), because audio files stay out of git (CONSTRAINTS.md, floor). Each: write, read back,
  check the lyrics and that the audio bytes after the tag are unchanged.
- **Coverage:** Rust lines ≥ 85 % (95 % when this was built; ADR 0010, 0011) (CONSTRAINTS.md). The
  duplicate is covered on the host: a test opens a file, passes its raw descriptor number
  (`AsRawFd`, safe), reads and writes through the duplicate from the start, and uses the original
  after the duplicate is closed.
- **Kotlin:** one Robolectric/JVM test calls `read_tags` through UniFFI on a generated file
  (the host library is built as for `MainActivityTest`).
- **On the owner's phone:** the debug sink (SPEC-library) writes a real `SYLT` with two lines
  into a `tiggidy-test-*.mp3` from the background; read back by the app and by a player.

## Boundaries

- **Always:** leave the audio data untouched; write only the lyrics field and `SYLT` (MP3), and what
  SPEC-identify, SPEC-cover, SPEC-tempo, SPEC-explicit and SPEC-lyrics-cleanup allow; keep
  every other field's value; skip a file `lofty` cannot read; round-trip tests before any change
  to the write path. "Every other field" means the format's native tag is edited, never
  `lofty`'s generic `Tag` (a lossy copy: on 2026-12-02 a FLAC written on the phone lost
  `ESSENTIA_MOOD`, `ESSENTIA_GENRE`, `RELEASESTATUS`, `TOTALTRACKS`, `TOTALDISCS`,
  `ORIGINALYEAR` and `ORGANIZATION`); `core/tests/tags_keep_fields.rs` holds every format to
  it with unknown fields, both spellings of totals, multi-valued fields and a picture.
  `UNSYNCEDLYRICS` is the user's field; only the clean-up the owner starts and a text the owner pastes (`SPEC-own-lyrics.md` 10) change it
  (SPEC-lyrics-cleanup 13).
- **Ask first:** writing anything else into files (other frames, other formats); a new dependency; changing the LRC format written.
- **Never:** re-encode or repair audio; write a file that failed to read; panic across UniFFI.

## Success Criteria

1. `read_tags` returns title, artist, album and duration for generated files of all seven MIME
   types, and `Unreadable` for a broken one.
2. Synced lyrics are found in `SYLT`, in LRC text in `USLT`, `LYRICS` and `©lyr`; plain lyrics
   are reported as plain.
3. `write_synced_lyrics` writes the LRC text into the lyrics field of every format and adds or
   replaces one `SYLT` in an MP3; a second read returns the same lines; every other field keeps its
   value and the audio bytes are unchanged.
4. `format_lrc` / `parse_lrc` round-trip; the offset header and multi-timestamp lines are handled.
5. `lyrics_done` is true for embedded synced lyrics, a parsing `.lrc`, or the instrumental
   marker, and false otherwise.
6. On the owner's phone, the debug sink writes the lyrics into a test file from the background, and
   the owner's player shows the synced lines.
7. `scripts/check.sh task` green; Rust line coverage ≥ 85 % (95 % when this was built; ADR 0010,
   0011).

## Out of Scope (Deferred)

- Mood, genre, quality (other modules).
- Byte-exact preservation of the rest of the tag (owner, 2026-11-29: values are kept, the tag may
  be rewritten).

## Decisions (owner, 2026-11-29)

1. **How Rust gets the file:** option A since 2026-12-01: Rust duplicates the descriptor Kotlin
   keeps open, one `unsafe` call in its own crate `core/fd`, registered as exception E1 in
   CONSTRAINTS.md; Kotlin keeps and closes its descriptor as before. Until then option C (reopen
   `/proc/self/fd/<n>` by path, no `unsafe`), which worked on the owner's phone (spike `tags-1`)
   but is refused on stock Android 17 for every file (`EACCES`, spike `proc-fd`); B (a callback
   interface) and GrapheneOS-only were turned down.
2. **Instrumental marker:** option A, the `.lrc` line `[00:00.00]♪ Instrumental ♪`; no tag.
3. Where the instrumental decision comes from is the `lyrics` spec's.
4. **Embedded LRC in every format** (2026-11-29, after the phone check: Booming reads lyrics only
   from the lyrics field and the `.lrc`, not from `SYLT`): the LRC text goes into `USLT`, `LYRICS`
   or `©lyr` as well; `SYLT` stays for MP3. Amends assumption 3 of `CAPABILITY-MAP.md`.
5. **The tag may be rewritten** (2026-11-29): `lofty` keeps every value but may change frame order,
   string terminators and padding; byte-exact preservation is not required.
