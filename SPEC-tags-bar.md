# Delta spec: tags — the bar's facts

Status: approved by the owner on 2026-12-02, with SPEC-app-shell (decisions 3a, 4a, 5a). Built
since release 1. Since release 10 `SongDetails` also holds the disc number and the track gain, and the
bar has three more items (`SPEC-more-tags.md`).

Changes the shipped module `tags` (`SPEC-tags.md`). Reason: `app-shell` shows every song against
the owner's whole bar (`docs/intent/app-shell.md`), and `CAPABILITY-MAP.md` gives "decide whether
a song meets the bar" to `tags`. Reading only: the write path, the LRC rules and the descriptor
handling of SPEC-tags stay as they are.

## What changes

```rust
pub struct SongDetails {
    pub tags: SongTags,                       // as today: title, artist, album, album artist (release 7), duration, lyrics
    pub album_artist: Option<String>,
    pub year: Option<u16>,
    pub track_number: Option<u32>,
    pub genre: Option<String>,
    pub mood: Option<String>,
    pub bpm: Option<u32>,
    pub explicit: bool,                       // since release 4 (SPEC-explicit)
    pub cover: Option<CoverInfo>,             // the chosen picture, see "Rules"
    pub file: FileFacts,                      // what `quality` judges (SPEC-quality)
}
pub struct FileFacts {
    pub codec: Codec,                         // Mp3, Aac, Vorbis, Opus, Flac, Alac, Other
    pub audio_bitrate_kbps: Option<u32>,
    pub sample_rate_hz: Option<u32>,
    pub bit_depth: Option<u8>,
    pub channels: Option<u8>,
}
pub struct CoverInfo { pub width: Option<u32>, pub height: Option<u32>, pub mime: Option<String> }
pub enum BarItem { Title, Artist, Album, Year, TrackNumber, Cover, Subgenre, Mood, Bpm,
                   SyncedLyrics, Quality }
pub enum ItemState { Met, Missing }
pub struct BarResult { pub items: Vec<ItemCheck>, pub meets: bool }
pub struct ItemCheck { pub item: BarItem, pub state: ItemState }

fn read_song_details(fd: i32) -> Result<SongDetails, TagsError>;   // one read for the index
fn read_cover(fd: i32) -> Result<Option<Vec<u8>>, TagsError>;  // the chosen picture's bytes
fn check_bar(details: &SongDetails, quality_met: bool, items: &[BarItem], cover_min_px: u32) -> BarResult;
fn fillable_items() -> Vec<BarItem>;                           // SyncedLyrics; since release 3 also Title,
                                                               // Artist, Album, Year, TrackNumber, Cover;
                                                               // since release 4 also Bpm
```

`read_tags` stays for `pipeline`. `FileFacts` is defined here because `tags` reads it; `quality`
takes it as its input (`quality` depends on `tags`, as in `CAPABILITY-MAP.md`, not the other way
round; `check_bar` gets the quality result as a plain `bool`).

## Rules (tested)

- **Fields** (`lofty` 0.25.5, read on 2026-12-02 at docs.rs): album artist `ItemKey::AlbumArtist`;
  year from `ItemKey::Year`, else the first four digits of `RecordingDate`, else of
  `ReleaseDate`; track number `TrackNumber`; genre `Genre`; mood `Mood`; BPM `IntegerBpm`, else
  `Bpm` rounded (in MP4 `tmpo` first); the primary tag first, then the others, as `read_tags` does.
- **File facts:** `FileProperties` (`audio_bitrate`, `sample_rate`, `bit_depth`, `channels`); the
  codec from `lofty`'s file type (MPEG → MP3, FLAC, Vorbis, Opus, AAC) and, for MP4, from its
  properties' codec (AAC or ALAC; the exact API is checked against the docs when built; anything
  else → `Other`).
- **The chosen cover:** the picture of type `CoverFront`, else the first picture. Its size from
  `PictureInformation::from_picture` (PNG and JPEG); for other formats the size is `None`.
- **Each item** (decisions 3a, 4a, 5a):
  - Title, artist, album: non-empty after trimming.
  - Year: a four-digit year as above. Track number: a number ≥ 1; the total is not required.
  - Cover: the shorter side ≥ the minimum the caller passes (owner, 2026-12-02: a setting; 500,
    800 or 1000 px since release 10, 800 by default, `SPEC-cover-steps.md`; 500, 600 or 800 px since
    2026-12-03; a fixed 1000 px before) and the sides differ by at most 2 %
    of the longer one; an unknown size does not meet it.
  - Subgenre: at least one value of the genre field (split at `;`, `/`, `,` only where the value is
    not itself one of the names below, and at `\0` for ID3v2.4 lists) that is not a top category.
    Top categories, compared without case: the 15 of Essentia's Discogs400 taxonomy (read on
    2026-12-02 from <https://essentia.upf.edu/models.html>; Discogs' own pages refuse automated
    reading): Blues, Brass & Military, Children's, Classical, Electronic, Folk, World, & Country,
    Funk / Soul, Hip Hop, Jazz, Latin, Non-Music, Pop, Reggae, Rock, Stage & Screen; plus Dance,
    Electronica, Rap, R&B, Metal, Alternative, Indie.
    From release 5 (SPEC-genre-mood; owner, 2026-12-10, with the name table of genre-mood-1) also: EDM,
    Hip-Hop, Rap/Hip Hop, Folk, Country, Soul, Funk; and the categories' names in German and Russian,
    which closes the gap the owner left on 2026-12-02 ("Электронная музыка" counted as a subgenre):
    Elektronisch, Elektronische Musik, Klassik, Klassische Musik, Volksmusik und Country, Электронная
    музыка, Электроника, Рок, Поп, Поп-музыка, Хип-хоп, Рэп, Классика, Классическая музыка, Джаз, Блюз,
    Метал, Регги, Танцевальная музыка, Фолк, Кантри, Соул, Фанк, Альтернатива, Инди. 54 names in all.
    "Without case" holds for every script, not only for Latin letters. Of the owner's 1,744 songs on the
    PC, 1,441 met "Subgenre" before; 10 of them turn to missing (`spikes/genre-mood/NAMES.md`). The names
    are only read, never written: a genre in another language that is precise stays a subgenre.
  - Mood: non-empty. BPM: > 0.
  - Synced lyrics: `lyrics_done` for the embedded lyrics (the `.lrc` is not read, as in
    SPEC-pipeline).
  - Quality: `quality_met` (SPEC-quality: green or yellow).
- **The result:** one state per chosen item, in the order given; `meets` when every chosen item is
  met. Items not chosen are left out.

## Testing Strategy

- `check_bar` per item at its edges: blank strings, "2019-05-03" as a date, track "0", a 999 px and
  a 1000 × 1021 cover, a JPEG and a WebP cover, "Electronic" alone, "Electronic; Hardstyle",
  "Folk, World, & Country" (not split at its commas), BPM 0.
- `read_song_details` and `read_cover` on generated files of all seven MIME types with every field set
  and with none (the existing builders, extended with a picture and the new fields).
- Coverage: Rust lines ≥ 85 % (95 % when this was built; ADR 0010, 0011).

## Success Criteria

1. Every rule above passes its tests; `scripts/check.sh task` green.
2. On the Pixel 6 the index reads the owner's songs with these facts (SPEC-app-shell criterion 3),
   and a few songs checked by hand show the same fields as another tag editor.

## Boundaries

Unchanged from SPEC-tags; in addition, **ask first** before changing the list of top categories.
