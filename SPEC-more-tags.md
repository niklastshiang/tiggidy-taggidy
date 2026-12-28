# Delta spec: more tags — album artist, disc number, loudness

Status: the three tags chosen by the owner on 2026-12-28 (decision card "Welche neuen Tags soll v10 anbieten?": "Albumkünstler,
CD-Nummer, Lautstärke"; "Drei neue Einträge in „Deine Leiste“, alle anfangs aus. Ich zeichne sie, schreibe die Spezifikation und
baue sie dann."). Details marked *Claude's choice* are for his eyes. Release 10. Origin: "More tags as optional items of the bar"
(owner, 2026-12-02, `tasks/todo.md`). Drawing: `docs/drawings/release10/`.

Changes `tags`, `identify`, `pipeline`, `library` (database version 24) and `app-shell`. New module `loudness`.

## What the sources say (read on 2026-12-28)

- **Symfonium** reads `TPE2`/`ALBUMARTIST` and `TPOS`/`DISCNUMBER`
  (<https://docs.symfonium.app/wiki/other/symfonium-custom-tag-parser/>) and `REPLAYGAIN_TRACK_GAIN`, `REPLAYGAIN_ALBUM_GAIN`,
  `R128_TRACK_GAIN`, `R128_ALBUM_GAIN` in any case (<https://docs.symfonium.app/wiki/other/replay-gain-support/>). It does not
  scan a library itself.
- **MusicBrainz:** in the 19 saved searches of `core/tests/data/identify/` every release names the medium's position and most name
  their own artist credit, so neither tag needs another request. MusicBrainz itself could not be reached from the cloud container.
- **`ebur128` 0.1.11** (MIT, <https://docs.rs/crate/ebur128/latest>): a Rust port of libebur128; integrated loudness and peaks.
- **Not taken:** the key (the best methods compared in <https://arxiv.org/pdf/1706.02921> are right for 68 to 77 %), label and
  composer (requests of their own), ISRC (one recording has several), MusicBrainz ids (Symfonium can split an album whose songs
  have them only in part, <https://docs.symfonium.app/faq/albums-are-not-merged-or-split-as-expected/>). The language of the
  lyrics was offered and not chosen.

## The bar

1. **Three items:** `AlbumArtist` (after the album), `DiscNumber` (after the track number), `Loudness` (after the BPM). They are met
   by a text that is not blank, a number of at least 1, and a track gain that can be read.
2. **Off at first**, for everybody: an item of this spec without a stored switch is off; every older one stays on. The setup's bar
   step shows them switched off. Nothing is asked, measured, shown as missing or suggested for an item that is off.

## Album artist and disc number

3. **From the release** that rule 3 of SPEC-identify chooses, and only from it; without a release neither is filled.
   - Album artist: the release's credit as it reads, join phrases included; "Various Artists" for MusicBrainz' artist of that name
     (`89ad4ac3-39f7-470e-963a-56509c546377`), whatever name the release credits it under. A release without a credit of its own
     takes the recording's when that names one artist, else none (*Claude's choice*: a guest is no album artist).
   - Disc number: the position of the medium the song is on, 1 on a single disc too.
4. **Only into an empty field**, with the other basic tags and by their rules. The disc number is filled only where the track
   number the file has is the release's, or where it is empty too: another number means another edition (*Claude's choice*).
   Fields: `TPE2`, `ALBUMARTIST`, `aART`; `TPOS` (a total stays), `DISCNUMBER`, `disk`. A value under another spelling
   (`ALBUM ARTIST`, `DISC`) is a value and stays; the app reads none from a `DISC`.
5. **Songs recognised before this release** know neither. While one of the two is on the bar and missing, such a song with a
   release is searched once more. The old identity stays, whoever said so (the owner's own choice too): an answer that names the
   same album gives it the album artist, and the disc when the track number is the same; every other answer changes nothing.
   Either way it is not asked for again. No answer: the old identity serves the other items, and the song stays due.
   A song recognised while an item was off is filled from what is remembered once it is on, without a request. A field whose
   value the app cannot read is never filled: what is remembered for it is dropped, so that the song is not due in every run.
   A song the job leaves alone (failed, or taken back by the owner) is not due for either.
6. No difference is suggested for either (SPEC-suggestions 3): only gaps are filled.

## Loudness

7. **What is written:** `REPLAYGAIN_TRACK_GAIN` ("-6.52 dB") and `REPLAYGAIN_TRACK_PEAK` ("0.988553"): the gain that brings the
   song's integrated loudness (EBU R128) to −18 LUFS, and its highest sample. In an `ID3v2` tag as `TXXX`, in Vorbis comments under
   these names, in MP4 as freeform `com.apple.iTunes` items in small letters, as `lofty` maps them. **The audio is not changed**;
   a player that knows ReplayGain turns the song up or down, when that is switched on there.
8. **Only into an empty field:** any text there is left alone, one that is no number too. Album gain is neither written nor changed
   (*Claude's choice*: it needs the whole album). In an Opus file `R128_TRACK_GAIN` counts as a value.
9. **When:** as the BPM (SPEC-tempo 7, 12): in the job, while the phone is plugged in, once per song, new songs first. Songs that
   wait for the charger count as work left, and so does a song that was measured but not written (no room, the run stopped).
   Whether the field can be written at all is asked before the measurement: an `ID3v2` tag the write would refuse costs the song its
   loudness only.
10. **Songs that cannot be measured:** a format without a decoder (Opus), a damaged file, a song without anything louder than the
    gate of −70 LUFS. They keep their gap, are not measured again until the file changes or "Start over", and their mark says that the app
    cannot fill it.
11. **The memory** `loudness`, per song and stamp: gain and peak, or why there is none. It goes along with every write of the app:
    the job's, the service's, the owner's, an undo, a write settled after the process died. It is dropped by "Start over" and by a
    restart. A row counts only for its own stamp. The app's own write starts no measurement.

## The app

12. The song view lists the album artist, the disc number and the loudness when their item is on the bar or the file has a value.
    The manual mode suggests each of them like every fill; a no, "ask again", the undo card and the log know them.
13. The album artist was read before (SPEC-changes-shown, open question 6): from now on the app writes it, so the card shows it.

## Testing Strategy

- Rust: each format, empty and filled, spellings, totals; the release's credit over the saved answers; the disc rule of 4; identities of
  older releases; gain and peak of tones of known loudness, silence, a short file, a damaged one, Opus.
- Kotlin: off at first and on after the owner's tap; the one more search of 5 with each answer; the memory over every path of 11; a
  measured song is not measured again; a song that arrives without the charger is work left; an index row of the version before
  is read again; the database's upgrade.

## Open phone steps

- Time and heat of the measurement on the phone; whether it should share the decoding with the BPM.
- One song per format in Symfonium: the album artist, two discs of one album, the loudness with ReplayGain on.
