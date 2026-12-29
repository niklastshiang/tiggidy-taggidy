//! What the owner's bar asks of a song beyond `SongTags` (SPEC-tags-bar): the other fields, the
//! cover and the file's facts, read together in one pass over the file.

use std::io::{Read, Seek, SeekFrom};

use lofty::config::ParseOptions;
use lofty::file::{AudioFile, FileType, TaggedFile, TaggedFileExt};
use lofty::mp4::{AtomData, AtomIdent, Mp4Codec, Mp4File};
use lofty::picture::{Picture, PictureInformation, PictureType};
use lofty::tag::{Accessor, ItemKey};

use super::explicit::explicit_of;
use super::genre_mood::{genre_in_text, mood_in_text};
use super::loudness::track_gain_of;
use super::raw::TMPO;
use super::read::{first_of, id3v2_of, probe, song_tags_with, text_of};
use super::{SongTags, TagsError};

/// Everything the index keeps about a song, read once.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SongDetails {
    /// Title, artist, album, duration and lyrics, as `read_tags` returns them.
    pub tags: SongTags,
    pub album_artist: Option<String>,
    /// A four-digit year from the year or date fields.
    pub year: Option<u16>,
    pub track_number: Option<u32>,
    pub genre: Option<String>,
    pub mood: Option<String>,
    /// Beats per minute, rounded; `None` when missing or not above zero.
    pub bpm: Option<u32>,
    /// The chosen cover: the front cover, else the first picture.
    pub cover: Option<CoverInfo>,
    /// Whether the file is marked as explicit (SPEC-explicit 1).
    pub explicit: bool,
    /// What `quality` judges.
    pub file: FileFacts,
    /// The disc the song is on; `None` when missing (SPEC-more-tags).
    #[uniffi(default = None)]
    pub disc_number: Option<u32>,
    /// The track gain in hundredths of a decibel, for a loudness of -18 LUFS (SPEC-more-tags 7).
    #[uniffi(default = None)]
    pub track_gain: Option<i32>,
}

/// The size and type of the chosen cover.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct CoverInfo {
    /// Pixels; `None` when the picture is not a PNG or JPEG `lofty` can measure.
    pub width: Option<u32>,
    pub height: Option<u32>,
    /// The picture's MIME type as the tag declares it.
    pub mime: Option<String>,
}

/// The audio codec of a song, as far as the quality check cares.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum Codec {
    Mp3,
    Aac,
    Vorbis,
    Opus,
    Flac,
    Alac,
    Other,
}

/// What the file says about its audio.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FileFacts {
    pub codec: Codec,
    /// The audio bitrate in kbit/s (the average for VBR).
    pub audio_bitrate_kbps: Option<u32>,
    pub sample_rate_hz: Option<u32>,
    pub bit_depth: Option<u8>,
    pub channels: Option<u8>,
}

/// Reads a song's details from any seekable source.
///
/// # Errors
///
/// `TagsError::Unreadable` when `lofty` cannot read the content, `TagsError::Io` when the source
/// fails.
pub fn read_song_details_from<R: Read + Seek>(reader: &mut R) -> Result<SongDetails, TagsError> {
    let file = probe(reader)?;
    // One read of the `ID3v2` tag for the lyrics, the genre and the mood.
    let id3 = id3v2_of(reader, file.file_type());
    let tags = song_tags_with(&file, id3.as_ref());
    let mp4 = (file.file_type() == FileType::Mp4)
        .then(|| mp4_again(reader))
        .flatten();
    let codec = codec_of(&file, mp4.as_ref());
    let explicit = explicit_of(reader, &file);
    let track_gain = track_gain_of(reader, &file);
    let properties = file.properties();
    Ok(SongDetails {
        tags,
        album_artist: text_of(&file, ItemKey::AlbumArtist),
        year: year_of_tags(&file),
        track_number: file
            .primary_tag()
            .into_iter()
            .chain(file.tags())
            .find_map(Accessor::track),
        // The tag's own text, except an old reference, which has the generic tag's meaning.
        genre: id3
            .as_ref()
            .and_then(genre_in_text)
            .or_else(|| first_of(&file, Accessor::genre)),
        mood: text_of(&file, ItemKey::Mood).or_else(|| id3.as_ref().and_then(mood_in_text)),
        // The first tag that has a tempo decides, the format's own before the others: a value
        // written there is the one read back, whatever a tag in front says.
        bpm: mp4.as_ref().and_then(tmpo_of).or_else(|| {
            file.primary_tag()
                .into_iter()
                .chain(file.tags())
                .find_map(|tag| {
                    bpm_of(
                        tag.get_string(ItemKey::IntegerBpm),
                        tag.get_string(ItemKey::Bpm),
                    )
                })
        }),
        cover: chosen_cover(&file).map(cover_info),
        explicit,
        file: FileFacts {
            codec,
            audio_bitrate_kbps: properties.audio_bitrate(),
            sample_rate_hz: properties.sample_rate(),
            bit_depth: properties.bit_depth(),
            channels: properties.channels(),
        },
        disc_number: file
            .primary_tag()
            .into_iter()
            .chain(file.tags())
            .find_map(Accessor::disk),
        track_gain,
    })
}

/// The bytes of the chosen cover, for the song view and the thumbnail; `None` without a picture.
///
/// # Errors
///
/// As `read_song_details_from`.
pub fn read_cover_from<R: Read + Seek>(reader: &mut R) -> Result<Option<Vec<u8>>, TagsError> {
    let file = probe(reader)?;
    Ok(chosen_cover(&file).map(|picture| picture.data().to_vec()))
}

/// The bytes of the cover that `write_cover_to` would replace: the front cover, else an untyped
/// first picture; `None` when it would add one. A back cover alone is what the bar shows
/// (`read_cover_from`), but it is not the song's cover to work on (SPEC-cover rule 7).
///
/// # Errors
///
/// As `read_song_details_from`.
pub fn read_cover_to_replace_from<R: Read + Seek>(
    reader: &mut R,
) -> Result<Option<Vec<u8>>, TagsError> {
    let file = probe(reader)?;
    let untyped = file.file_type() == FileType::Mp4;
    Ok(chosen_cover(&file)
        .filter(|picture| {
            untyped
                || matches!(
                    picture.pic_type(),
                    PictureType::CoverFront | PictureType::Other
                )
        })
        .map(|picture| picture.data().to_vec()))
}

/// The year of the first tag that has one, the primary tag (for an MP3 the `ID3v2` tag) before the
/// others (`ID3v1`, `APEv2`), each tag asked for its year, its recording date and its release date
/// in this order. The tag comes first, not the key: lofty gives the `ID3v1` year as `Year` and the
/// `ID3v2` year (`TDRC`) as `RecordingDate`, so asking for `Year` in every tag first put the
/// `ID3v1` year in front of the `ID3v2` one.
fn year_of_tags(file: &TaggedFile) -> Option<u16> {
    file.primary_tag()
        .into_iter()
        .chain(file.tags())
        .find_map(|tag| {
            [ItemKey::Year, ItemKey::RecordingDate, ItemKey::ReleaseDate]
                .into_iter()
                .find_map(|key| tag.get_string(key).and_then(year_of))
        })
}

/// A year or date text that holds no year (owner, 2026-12-18, "3. ja"): blank, or a number made of
/// zeros only ("0", "0000", "0000-00-00"), as a track number of 0 is none. The one place that decides
/// it: the reader (so the bar and the differences) and the write's check for empty fields ask it.
pub(super) fn no_year(text: &str) -> bool {
    let text = text.trim();
    let number = text
        .split(|c: char| !c.is_ascii_digit())
        .next()
        .unwrap_or("");
    text.is_empty() || (!number.is_empty() && number.bytes().all(|b| b == b'0'))
}

/// The first four digits of a year or date text, when they start it ("2019", "2019-05-03"); none
/// for a text that holds no year ([`no_year`]).
fn year_of(text: &str) -> Option<u16> {
    if no_year(text) {
        return None;
    }
    let digits = text.trim().get(..4)?;
    if digits.bytes().all(|b| b.is_ascii_digit()) {
        digits.parse().ok()
    } else {
        None
    }
}

/// The integer BPM, else the decimal one rounded; only values above zero count.
fn bpm_of(integer: Option<&str>, decimal: Option<&str>) -> Option<u32> {
    let from_integer = integer.and_then(|t| t.trim().parse::<u32>().ok());
    let from_decimal = || {
        decimal
            .and_then(|t| t.trim().parse::<f64>().ok())
            .filter(|bpm| bpm.is_finite() && *bpm >= 0.5 && *bpm < f64::from(u32::MAX))
            .map(|bpm| {
                // The filter keeps the value inside u32's range.
                let rounded = bpm.round();
                let whole = format!("{rounded:.0}");
                whole.parse::<u32>().unwrap_or(0)
            })
    };
    from_integer
        .filter(|bpm| *bpm > 0)
        .or_else(from_decimal)
        .filter(|bpm| *bpm > 0)
}

/// The front cover of the first tag that has one, else the first picture of any tag.
fn chosen_cover(file: &TaggedFile) -> Option<&Picture> {
    let tags = || file.primary_tag().into_iter().chain(file.tags());
    tags()
        .find_map(|tag| tag.get_picture_type(PictureType::CoverFront))
        .or_else(|| tags().find_map(|tag| tag.pictures().first()))
}

/// The size `lofty` can measure (PNG and JPEG) and the declared MIME type.
fn cover_info(picture: &Picture) -> CoverInfo {
    let info = PictureInformation::from_picture(picture).unwrap_or_default();
    let measured = info.width > 0 && info.height > 0;
    CoverInfo {
        width: measured.then_some(info.width),
        height: measured.then_some(info.height),
        mime: picture.mime_type().map(|mime| mime.as_str().to_owned()),
    }
}

/// The codec from the file type; for MP4 from the container's audio description ([`mp4_again`]).
fn codec_of(file: &TaggedFile, mp4: Option<&Mp4File>) -> Codec {
    match file.file_type() {
        FileType::Mpeg => Codec::Mp3,
        FileType::Aac => Codec::Aac,
        FileType::Vorbis => Codec::Vorbis,
        FileType::Opus => Codec::Opus,
        FileType::Flac => Codec::Flac,
        FileType::Mp4 => mp4_codec(mp4),
        _ => Codec::Other,
    }
}

/// Reads the MP4 again for what the generic properties and tags leave out: its codec, and `tmpo`,
/// because `lofty` takes over no atom that holds a number. Any problem means "nothing": the file
/// was read fine a moment ago.
fn mp4_again<R: Read + Seek>(reader: &mut R) -> Option<Mp4File> {
    reader.seek(SeekFrom::Start(0)).ok()?;
    Mp4File::read_from(reader, ParseOptions::new()).ok()
}

/// The tempo in `tmpo`, whatever kind of number it is declared as; only a value above zero counts.
fn tmpo_of(mp4: &Mp4File) -> Option<u32> {
    let atom = mp4.ilst()?.get(&AtomIdent::Fourcc(TMPO))?;
    atom.data()
        .find_map(|data| match data {
            AtomData::SignedInteger(number) => u32::try_from(*number).ok(),
            AtomData::UnsignedInteger(number) => Some(*number),
            AtomData::Unknown { data, .. } if data.len() <= 4 => {
                Some(data.iter().fold(0, |n, &byte| n << 8 | u32::from(byte)))
            }
            _ => None,
        })
        .filter(|bpm| *bpm > 0)
}

fn mp4_codec(mp4: Option<&Mp4File>) -> Codec {
    match mp4.and_then(|mp4| mp4.properties().codec()) {
        Some(Mp4Codec::AAC) => Codec::Aac,
        Some(Mp4Codec::ALAC) => Codec::Alac,
        Some(Mp4Codec::MP3) => Codec::Mp3,
        Some(Mp4Codec::FLAC) => Codec::Flac,
        // `Mp4Codec` is non-exhaustive: a codec added later is "other" until it is mapped.
        Some(_) | None => Codec::Other,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    #[test]
    fn year_from_years_and_dates() {
        assert_eq!(year_of("2019"), Some(2019));
        assert_eq!(year_of(" 2019-05-03T10:00 "), Some(2019));
        assert_eq!(year_of("19"), None);
        assert_eq!(year_of("May 2019"), None);
        assert_eq!(year_of(""), None);
        for none in ["0", "00", "0000", " 0000 ", "0000-00-00", "0000-05-03"] {
            assert_eq!(year_of(none), None, "{none}");
            assert!(no_year(none), "{none}");
        }
        assert_eq!(year_of("0999"), Some(999));
        assert!(!no_year("02.05.1999") && !no_year("A1"));
        assert_eq!(year_of("20ä9"), None);
    }

    #[test]
    fn bpm_prefers_the_integer_and_rounds_the_decimal() {
        assert_eq!(bpm_of(Some("150"), Some("149.6")), Some(150));
        assert_eq!(bpm_of(None, Some("149.6")), Some(150));
        assert_eq!(bpm_of(Some("0"), Some("128.2")), Some(128));
        assert_eq!(bpm_of(Some("abc"), None), None);
        assert_eq!(bpm_of(None, Some("0.2")), None);
        assert_eq!(bpm_of(None, Some("-5")), None);
        assert_eq!(bpm_of(None, Some("NaN")), None);
        assert_eq!(bpm_of(None, Some("1e12")), None);
        assert_eq!(bpm_of(None, None), None);
    }

    #[test]
    fn bpm_bounds_are_exact() {
        assert_eq!(bpm_of(None, Some("0.5")), Some(1));
        assert_eq!(bpm_of(None, Some("0.49")), None);
        assert_eq!(bpm_of(Some("1"), None), Some(1));
        assert_eq!(bpm_of(Some("4294967295"), None), Some(u32::MAX));
        assert_eq!(bpm_of(None, Some("4294967294.0")), Some(4_294_967_294));
        assert_eq!(bpm_of(None, Some("4294967295.0")), None);
        assert_eq!(bpm_of(None, Some("inf")), None);
        assert_eq!(bpm_of(Some(" 90 "), Some("100")), Some(90));
    }

    proptest! {
        /// A positive integer BPM always wins; else a decimal in range is rounded; else nothing.
        #[test]
        fn bpm_follows_its_rule(
            integer in proptest::option::of(0_u32..=u32::MAX),
            decimal in proptest::option::of(-10.0_f64..5.0e9),
        ) {
            let integer_text = integer.map(|n| n.to_string());
            let decimal_text = decimal.map(|d| format!("{d}"));
            let got = bpm_of(integer_text.as_deref(), decimal_text.as_deref());
            let from_decimal = decimal
                .filter(|d| *d >= 0.5 && *d < f64::from(u32::MAX))
                .map(|d| format!("{:.0}", d.round()).parse::<u32>().expect("in range"));
            let expected = match integer {
                Some(n) if n > 0 => Some(n),
                _ => from_decimal,
            };
            prop_assert_eq!(got, expected);
        }
    }

    #[test]
    fn a_picture_without_a_known_format_has_no_size() {
        let picture = Picture::unchecked(vec![0_u8; 16]).build();
        assert_eq!(
            cover_info(&picture),
            CoverInfo {
                width: None,
                height: None,
                mime: None
            }
        );
    }
}
