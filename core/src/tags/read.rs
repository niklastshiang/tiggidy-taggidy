//! Reading what a song already has: basic tags, duration and the state of its lyrics.

use std::borrow::Cow;
use std::fmt;
use std::io::{Read, Seek, SeekFrom};

use lofty::aac::AacFile;
use lofty::config::{ParseOptions, ParsingMode};
use lofty::file::{AudioFile, FileType, TaggedFile, TaggedFileExt};
use lofty::id3::v2::{BinaryFrame, Frame, Id3v2Tag, SynchronizedTextFrame, TimestampFormat};
use lofty::mpeg::MpegFile;
use lofty::probe::Probe;
use lofty::tag::{Accessor, ItemKey, Tag, TagType};

use super::TimedLine;
use super::lrc::{as_compared, parse_lrc};

/// What a song already has, read once before the pipeline decides what to do.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SongTags {
    pub title: Option<String>,
    pub artist: Option<String>,
    pub album: Option<String>,
    /// The album artist tag, the first non-blank text; asked at LRCLIB as a second name.
    pub album_artist: Option<String>,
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

/// How far behind an `ID3v2` tag the first audio frame is looked for (SPEC-tags, "Files from
/// elsewhere"); `lofty` gives up after 1,024 bytes by default.
const MAX_JUNK_BYTES: usize = 64 * 1024;

/// How every file is parsed: the audio may start `MAX_JUNK_BYTES` behind the tag.
pub(super) fn parse_options() -> ParseOptions {
    ParseOptions::new().max_junk_bytes(MAX_JUNK_BYTES)
}

/// How an MP3 or AAC file is parsed: as `parse_options`, and a frame `lofty` cannot parse is
/// left out instead of making the file unreadable. Only for `ID3v2`: its write compares the raw
/// tag with what would be written, so a frame left out here is seen there.
pub(super) fn lenient_options() -> ParseOptions {
    parse_options().parsing_mode(ParsingMode::Relaxed)
}

/// Reads the whole file once with `lofty`, guessing its type from the content.
pub(super) fn probe<R: Read + Seek>(reader: &mut R) -> Result<TaggedFile, TagsError> {
    let probe = Probe::new(&mut *reader)
        .options(parse_options())
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?;
    let options = match probe.file_type() {
        Some(FileType::Mpeg | FileType::Aac) => lenient_options(),
        _ => parse_options(),
    };
    probe
        .options(options)
        .read()
        .map_err(|e| TagsError::Unreadable(e.to_string()))
}

/// The basic tags, duration and lyrics of a file `probe` read from `reader`.
pub(super) fn song_tags<R: Read + Seek>(reader: &mut R, file: &TaggedFile) -> SongTags {
    let id3 = id3v2_of(reader, file.file_type());
    song_tags_with(file, id3.as_ref())
}

/// As `song_tags`, with the `ID3v2` tag of an MP3 or AAC file that `id3v2_of` read, so that a
/// caller that needs the tag too reads it once.
pub(super) fn song_tags_with(file: &TaggedFile, id3: Option<&Id3v2Tag>) -> SongTags {
    let (sylt, mut unsynced) = id3.map_or_default(id3v2_lyrics);
    unsynced.splice(0..0, texts_of(file, ItemKey::UnsyncLyrics));
    let lyrics = lyrics_state(sylt, &texts_of(file, ItemKey::Lyrics), &unsynced);

    SongTags {
        title: first_of(file, Accessor::title),
        artist: first_of(file, Accessor::artist),
        album: first_of(file, Accessor::album),
        album_artist: text_of(file, ItemKey::AlbumArtist),
        duration_ms: u64::try_from(file.properties().duration().as_millis()).unwrap_or(u64::MAX),
        lyrics,
    }
}

/// The first non-blank text stored under `key`, asking the primary tag before the others.
pub(super) fn text_of(file: &TaggedFile, key: ItemKey) -> Option<String> {
    first_of(file, |tag| tag.get_string(key).map(Cow::Borrowed))
}

/// Every non-blank text stored under `key`, the primary tag first, a repeated field once per value.
/// The old Lyrics3 tags do not count: players do not show their lyrics, so the song still needs some.
fn texts_of(file: &TaggedFile, key: ItemKey) -> Vec<String> {
    file.primary_tag()
        .into_iter()
        .chain(file.tags())
        .filter(|tag| !matches!(tag.tag_type(), TagType::Lyrics3 | TagType::Lyrics3v2))
        .flat_map(|tag| tag.get_strings(key))
        .filter(|text| !text.trim().is_empty())
        .map(str::to_owned)
        .collect()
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

/// Reads the `ID3v2` tag again as an MP3 or AAC file, because the generic tag drops `SYLT` and
/// keeps only one `USLT`, and knows a genre only by its old meaning. `None` for any other file,
/// one without the tag, and any problem: the file was read fine a moment ago.
pub(super) fn id3v2_of<R: Read + Seek>(reader: &mut R, file_type: FileType) -> Option<Id3v2Tag> {
    if !matches!(file_type, FileType::Mpeg | FileType::Aac) {
        return None;
    }
    reader.seek(SeekFrom::Start(0)).ok()?;
    let options = lenient_options();
    if file_type == FileType::Mpeg {
        MpegFile::read_from(reader, options).ok()?.id3v2().cloned()
    } else {
        AacFile::read_from(reader, options).ok()?.id3v2().cloned()
    }
}

/// The lines of the first `SYLT` frame, and the text of every `USLT` frame.
fn id3v2_lyrics(id3: &Id3v2Tag) -> (Option<Vec<TimedLine>>, Vec<String>) {
    let texts = id3
        .iter()
        .filter_map(|frame| match frame {
            Frame::UnsynchronizedText(uslt) => Some(uslt.content.to_string()),
            _ => None,
        })
        .filter(|text| !text.trim().is_empty())
        .collect();
    (sylt_lines(id3), texts)
}

/// The content of a `SYLT` frame, read as leniently as the tag it is in; `None` when it is damaged.
pub(super) fn parse_sylt(binary: &BinaryFrame<'_>) -> Option<SynchronizedTextFrame<'static>> {
    SynchronizedTextFrame::parse(&binary.data, ParsingMode::Relaxed, binary.flags()).ok()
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
        sylt_to_lines(&parse_sylt(binary)?)
    })
}

/// Maps a `SYLT` frame to lines; `None` for MPEG-frame timestamps or no text.
pub(super) fn sylt_to_lines(sylt: &SynchronizedTextFrame<'_>) -> Option<Vec<TimedLine>> {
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

/// The lines of `sylt` with the lines without a time of the first of `texts` that has the same
/// timed lines (SPEC-untimed-lines 3): a `SYLT` has no place for them, the text beside it has. The
/// times stay the `SYLT`'s, which has milliseconds. Without such a text, `sylt` as it is.
fn with_untimed<'a>(
    sylt: Vec<TimedLine>,
    mut texts: impl Iterator<Item = &'a String>,
) -> Vec<TimedLine> {
    let mut by_time = sylt.clone();
    by_time.sort_by_key(|line| line.start_ms);
    let same = as_compared(&by_time);
    let all = texts.find_map(|text| {
        let lines = parse_lrc(text)?.lines;
        let timed: Vec<TimedLine> = lines
            .iter()
            .filter(|line| line.start_ms.is_some())
            .cloned()
            .collect();
        (timed.len() < lines.len() && as_compared(&timed) == same).then_some(lines)
    });
    let Some(all) = all else {
        return sylt;
    };
    let mut timed = by_time.into_iter();
    all.into_iter()
        .filter_map(|line| match line.start_ms {
            Some(_) => timed.next(),
            None => Some(line),
        })
        .collect()
}

/// Combines a `SYLT` result with the lyrics texts. `SYLT` wins, with the lines without a time of a
/// text that has its timed lines (`with_untimed`), then the first text holding LRC
/// with timestamps (`lyrics` before `unsynced`: `LYRICS` is the field this app writes); header
/// lines alone do not make a text LRC. The first text that is not LRC is the plain lyrics
/// (`unsynced` before `lyrics`), even next to synced ones.
fn lyrics_state(
    sylt: Option<Vec<TimedLine>>,
    lyrics: &[String],
    unsynced: &[String],
) -> LyricsState {
    let parsed = lyrics
        .iter()
        .chain(unsynced)
        .find_map(|text| parse_lrc(text));
    let instrumental = parsed.as_ref().is_some_and(|lrc| lrc.instrumental);
    let plain = unsynced
        .iter()
        .chain(lyrics)
        .find(|text| parse_lrc(text).is_none())
        .cloned();
    LyricsState {
        synced: sylt
            .map(|sylt| with_untimed(sylt, lyrics.iter().chain(unsynced)))
            .or_else(|| parsed.map(|lrc| lrc.lines)),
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
        let owned = |texts: &[&str]| texts.iter().map(|t| (*t).to_owned()).collect::<Vec<_>>();
        let none = lyrics_state(None, &[], &[]);
        assert_eq!(
            (none.synced, none.plain, none.instrumental),
            (None, None, false)
        );
        assert_eq!(lyrics_state(None, &[], &[]).plain, None);
        assert_eq!(
            lyrics_state(None, &owned(&["words"]), &[]).plain.as_deref(),
            Some("words")
        );
        let both = lyrics_state(sylt.clone(), &[], &owned(&["words"]));
        assert_eq!(
            (both.synced.clone(), both.plain.as_deref()),
            (sylt, Some("words"))
        );
        assert!(lyrics_state(None, &owned(&[&instrumental_lrc()]), &[]).instrumental);
        // Header lines alone are plain text; LRC in either field is synced and LYRICS wins.
        let headers = lyrics_state(None, &owned(&["[ti:x]\nwords"]), &[]);
        assert_eq!((headers.synced, headers.plain.is_some()), (None, true));
        let old_lrc = owned(&["[00:09.00]stale"]);
        let new_lrc = owned(&["[00:01.00]fresh"]);
        let result = lyrics_state(None, &new_lrc, &old_lrc);
        assert_eq!(result.synced.expect("synced")[0].text, "fresh");
        assert_eq!(result.plain, None);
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
