//! Reading what a song already has: basic tags, duration and the state of its lyrics.

use std::borrow::Cow;
use std::fmt;
use std::io::{Read, Seek, SeekFrom};

use lofty::aac::AacFile;
use lofty::config::ParseOptions;
use lofty::file::{AudioFile, FileType, TaggedFile, TaggedFileExt};
use lofty::id3::v2::{Frame, Id3v2Tag, SynchronizedTextFrame, TimestampFormat};
use lofty::mpeg::MpegFile;
use lofty::probe::Probe;
use lofty::tag::{Accessor, ItemKey, Tag};

use super::TimedLine;
use super::lrc::parse_lrc;

/// What a song already has, read once before the pipeline decides what to do.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SongTags {
    pub title: Option<String>,
    pub artist: Option<String>,
    pub album: Option<String>,
    pub duration_ms: u64,
    pub lyrics: LyricsState,
}

/// The lyrics a song carries.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct LyricsState {
    /// `SYLT` (MP3), or LRC text in `LYRICS`, `©lyr` or `USLT`.
    pub synced: Option<Vec<TimedLine>>,
    /// Text without timestamps (`USLT`, `LYRICS`, `©lyr`).
    pub plain: Option<String>,
    /// The lyrics text is the instrumental marker line.
    pub instrumental: bool,
}

/// Why a song could not be read.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
pub enum TagsError {
    /// The content is not a file `lofty` can read.
    Unreadable(String),
    /// Reading or writing the bytes failed.
    Io(String),
    /// The file is a kind of song the tag cannot be written to (the formats whose lyrics field is not written, such as WAVE).
    Unsupported(String),
    /// There is no timed line, so there is nothing to write.
    NothingToWrite,
}

impl fmt::Display for TagsError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Unreadable(message) => write!(f, "unreadable file: {message}"),
            Self::Io(message) => write!(f, "I/O error: {message}"),
            Self::Unsupported(message) => write!(f, "unsupported file: {message}"),
            Self::NothingToWrite => write!(f, "no timed line to write"),
        }
    }
}

impl std::error::Error for TagsError {}

/// Reads the tags of a song from any seekable source.
///
/// # Errors
///
/// `TagsError::Unreadable` when `lofty` cannot read the content, `TagsError::Io` when the source
/// fails.
pub fn read_tags_from<R: Read + Seek>(reader: &mut R) -> Result<SongTags, TagsError> {
    let file = probe(reader)?;
    Ok(song_tags(reader, &file))
}

/// Reads the whole file once with `lofty`, guessing its type from the content.
pub(super) fn probe<R: Read + Seek>(reader: &mut R) -> Result<TaggedFile, TagsError> {
    Probe::new(&mut *reader)
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .read()
        .map_err(|e| TagsError::Unreadable(e.to_string()))
}

/// The basic tags, duration and lyrics of a file `probe` read from `reader`.
pub(super) fn song_tags<R: Read + Seek>(reader: &mut R, file: &TaggedFile) -> SongTags {
    let sylt = match file.file_type() {
        FileType::Mpeg | FileType::Aac => synced_from_sylt(reader, file.file_type()),
        _ => None,
    };
    let lyrics = lyrics_state(
        sylt,
        text_of(file, ItemKey::UnsyncLyrics)
            .or_else(|| text_of(file, ItemKey::Lyrics))
            .as_deref(),
    );

    SongTags {
        title: first_of(file, Accessor::title),
        artist: first_of(file, Accessor::artist),
        album: first_of(file, Accessor::album),
        duration_ms: u64::try_from(file.properties().duration().as_millis()).unwrap_or(u64::MAX),
        lyrics,
    }
}

/// The first non-blank text stored under `key`, asking the primary tag before the others.
pub(super) fn text_of(file: &TaggedFile, key: ItemKey) -> Option<String> {
    first_of(file, |tag| tag.get_string(key).map(Cow::Borrowed))
}

/// The first non-blank value of `get`, asking the primary tag before the others.
pub(super) fn first_of<'a>(
    file: &'a TaggedFile,
    get: impl Fn(&'a Tag) -> Option<Cow<'a, str>>,
) -> Option<String> {
    file.primary_tag()
        .into_iter()
        .chain(file.tags())
        .filter_map(get)
        .find(|value| !value.trim().is_empty())
        .map(Cow::into_owned)
}

/// Reads the `ID3v2` tag again as an MP3 or AAC file, because the generic tag drops `SYLT`.
/// Any problem means "no `SYLT`": the file was read fine a moment ago.
fn synced_from_sylt<R: Read + Seek>(reader: &mut R, file_type: FileType) -> Option<Vec<TimedLine>> {
    reader.seek(SeekFrom::Start(0)).ok()?;
    let options = ParseOptions::new();
    let id3 = if file_type == FileType::Mpeg {
        MpegFile::read_from(reader, options).ok()?.id3v2().cloned()
    } else {
        AacFile::read_from(reader, options).ok()?.id3v2().cloned()
    };
    sylt_lines(&id3?)
}

/// The lines of the first `SYLT` frame that has millisecond timestamps and any text.
fn sylt_lines(tag: &Id3v2Tag) -> Option<Vec<TimedLine>> {
    tag.into_iter().find_map(|frame| {
        let Frame::Binary(binary) = frame else {
            return None;
        };
        if binary.id().as_str() != "SYLT" {
            return None;
        }
        let sylt = SynchronizedTextFrame::parse(&binary.data, binary.flags()).ok()?;
        sylt_to_lines(&sylt)
    })
}

/// Maps a `SYLT` frame to lines; `None` for MPEG-frame timestamps or no text.
fn sylt_to_lines(sylt: &SynchronizedTextFrame<'_>) -> Option<Vec<TimedLine>> {
    if sylt.timestamp_format != TimestampFormat::MS {
        return None;
    }
    let lines: Vec<TimedLine> = sylt
        .content
        .iter()
        .map(|(ms, text)| TimedLine {
            start_ms: Some(*ms),
            text: text.trim_matches('\n').to_owned(),
        })
        .collect();
    (!lines.is_empty()).then_some(lines)
}

/// Combines a `SYLT` result with the lyrics text field. `SYLT` wins; LRC text is synced; any
/// other text is plain.
fn lyrics_state(sylt: Option<Vec<TimedLine>>, text: Option<&str>) -> LyricsState {
    let text = text.filter(|t| !t.trim().is_empty());
    let parsed = text.and_then(parse_lrc);
    let instrumental = parsed.as_ref().is_some_and(|lrc| lrc.instrumental);
    let plain = match (&parsed, text) {
        (None, Some(text)) => Some(text.to_owned()),
        _ => None,
    };
    LyricsState {
        synced: sylt.or_else(|| parsed.map(|lrc| lrc.lines)),
        plain,
        instrumental,
    }
}

/// Whether the lyrics part of the owner's bar is met: synced lyrics embedded, the instrumental
/// marker, or an `.lrc` next to the song that parses as LRC.
#[must_use]
pub fn lyrics_done(lyrics: &LyricsState, lrc_next_to_it: Option<&str>) -> bool {
    lyrics.synced.is_some() || lyrics.instrumental || lrc_next_to_it.and_then(parse_lrc).is_some()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::tags::lrc::instrumental_lrc;
    use lofty::TextEncoding;
    use lofty::id3::v2::SyncTextContentType;
    use std::io;

    fn state(synced: bool, instrumental: bool) -> LyricsState {
        LyricsState {
            synced: synced.then(|| {
                vec![TimedLine {
                    start_ms: Some(0),
                    text: "a".into(),
                }]
            }),
            plain: None,
            instrumental,
        }
    }

    #[test]
    fn done_when_synced_lyrics_are_embedded() {
        assert!(lyrics_done(&state(true, false), None));
    }

    #[test]
    fn done_when_instrumental() {
        assert!(lyrics_done(&state(false, true), None));
    }

    #[test]
    fn done_when_the_lrc_next_to_it_parses() {
        assert!(lyrics_done(&state(false, false), Some("[00:01.00]hi")));
        assert!(lyrics_done(&state(false, false), Some(&instrumental_lrc())));
    }

    #[test]
    fn not_done_without_any_of_them() {
        assert!(!lyrics_done(&state(false, false), None));
        assert!(!lyrics_done(&state(false, false), Some("plain words")));
    }

    fn frame(
        format: TimestampFormat,
        content: Vec<(u32, String)>,
    ) -> SynchronizedTextFrame<'static> {
        SynchronizedTextFrame::new(
            TextEncoding::UTF8,
            *b"und",
            format,
            SyncTextContentType::Lyrics,
            None,
            content,
        )
    }

    #[test]
    fn sylt_in_ms_maps_to_lines_without_the_newlines_players_add() {
        let lines = sylt_to_lines(&frame(TimestampFormat::MS, vec![(5, "\nhey\n".into())]));
        assert_eq!(
            lines,
            Some(vec![TimedLine {
                start_ms: Some(5),
                text: "hey".into()
            }])
        );
    }

    #[test]
    fn sylt_in_mpeg_frames_or_without_text_maps_to_nothing() {
        assert_eq!(
            sylt_to_lines(&frame(TimestampFormat::MPEG, vec![(5, "a".into())])),
            None
        );
        assert_eq!(sylt_to_lines(&frame(TimestampFormat::MS, vec![])), None);
    }

    #[test]
    fn lyrics_state_rules() {
        let sylt = Some(vec![TimedLine {
            start_ms: Some(1),
            text: "s".into(),
        }]);
        let none = lyrics_state(None, None);
        assert_eq!(
            (none.synced, none.plain, none.instrumental),
            (None, None, false)
        );
        assert_eq!(lyrics_state(None, Some("  \n")).plain, None);
        assert_eq!(
            lyrics_state(None, Some("words")).plain.as_deref(),
            Some("words")
        );
        let both = lyrics_state(sylt.clone(), Some("words"));
        assert_eq!(
            (both.synced.clone(), both.plain.as_deref()),
            (sylt, Some("words"))
        );
        assert!(lyrics_state(None, Some(&instrumental_lrc())).instrumental);
    }

    /// A source whose every read fails.
    struct Failing;

    impl Read for Failing {
        fn read(&mut self, _: &mut [u8]) -> io::Result<usize> {
            Err(io::Error::other("boom"))
        }
    }

    impl Seek for Failing {
        fn seek(&mut self, _: SeekFrom) -> io::Result<u64> {
            Ok(0)
        }
    }

    #[test]
    fn a_failing_source_is_an_io_error() {
        let error = read_tags_from(&mut Failing).expect_err("fails");
        assert!(matches!(error, TagsError::Io(_)), "{error}");
    }

    #[test]
    fn errors_display_their_message() {
        assert_eq!(
            TagsError::Unreadable("x".into()).to_string(),
            "unreadable file: x"
        );
        assert_eq!(TagsError::Io("y".into()).to_string(), "I/O error: y");
        assert_eq!(
            TagsError::Unsupported("z".into()).to_string(),
            "unsupported file: z"
        );
        assert_eq!(
            TagsError::NothingToWrite.to_string(),
            "no timed line to write"
        );
    }
}
