//! Lyrics replaced where they stand (SPEC-lyrics-cleanup 13): the field, its language and its
//! description stay, only the text is another.

use std::borrow::Cow;

use lofty::TextEncoding;
use lofty::config::WriteOptions;
use lofty::file::FileType;
use lofty::id3::v2::{
    BinaryFrame, Frame, FrameId, Id3v2Tag, SynchronizedTextFrame, UnsynchronizedTextFrame,
};
use lofty::io::FileLike;
use lofty::mp4::{Atom, AtomData, AtomIdent, Ilst};
use lofty::ogg::tag::VorbisComments;
use lofty::probe::Probe;

use super::TimedLine;
use super::guard::Goes;
use super::lrc::{format_lrc, parse_lrc};
use super::raw::{LYR, LYRICS_KEY};
use super::read::{
    LyricsState, TagsError, parse_options, parse_sylt, read_tags_from, sylt_to_lines,
};
use super::write::{edit_fields, edit_id3v2, remove_comments, rewind};

/// The other lyrics field of Vorbis comments; the app writes `LYRICS`.
const UNSYNCED_KEY: &str = "UNSYNCEDLYRICS";

/// Replaces the song's plain lyrics, as `read_tags_from` gives them, by `text`: in every `USLT`
/// (MP3, AAC), `LYRICS` or `UNSYNCEDLYRICS` (FLAC, Ogg Vorbis, Opus, Speex) or `©lyr` (MP4) that
/// holds them. Lyrics with another text, every other field and the audio stay.
///
/// # Errors
///
/// As `write_synced_lyrics_to`; `NothingToWrite` for a blank `text` or a song without plain lyrics,
/// `Unsupported` also when they stand only in a tag the app does not write (an APE tag, an `ID3v2`
/// tag in front of a FLAC stream). Nothing is written when an error is returned.
pub fn write_plain_lyrics_to<F: FileLike>(file: &mut F, text: &str) -> Result<(), TagsError> {
    if text.trim().is_empty() {
        return Err(TagsError::NothingToWrite);
    }
    replace(file, |lyrics| {
        let old = lyrics.plain?;
        Some(Replacement::Plain { old, new: text })
    })
}

/// Replaces the song's synced lyrics, as `read_tags_from` gives them, by `lines`: in every LRC text
/// of the fields `write_plain_lyrics_to` names, and in every `SYLT` of an MP3, that holds them.
/// Other than `write_synced_lyrics_to`, which gives a song its lyrics, this keeps the lines without
/// a start in an LRC text and leaves no old text beside the new one.
///
/// # Errors
///
/// As `write_plain_lyrics_to`; `NothingToWrite` when no line of `lines` has a start or the song has
/// no synced lyrics.
pub fn replace_synced_lyrics_to<F: FileLike>(
    file: &mut F,
    lines: &[TimedLine],
) -> Result<(), TagsError> {
    if lines.iter().all(|line| line.start_ms.is_none()) {
        return Err(TagsError::NothingToWrite);
    }
    replace(file, |lyrics| {
        let old = lyrics.synced?;
        Some(Replacement::Synced { old, new: lines })
    })
}

/// The old lyrics and what comes in their place.
enum Replacement<'a> {
    Plain {
        old: String,
        new: &'a str,
    },
    Synced {
        old: Vec<TimedLine>,
        new: &'a [TimedLine],
    },
}

impl Replacement<'_> {
    /// The new text for a lyrics value that holds the old lyrics, `None` for any other.
    fn text(&self, value: &str) -> Option<String> {
        match self {
            Self::Plain { old, new } => (value == old).then(|| (*new).to_owned()),
            Self::Synced { old, new } => parse_lrc(value)
                .filter(|lrc| as_compared(&lrc.lines) == as_compared(old))
                .map(|_| format_lrc(new)),
        }
    }

    /// The new content for a `SYLT` that holds the old lyrics, `None` for any other. A line break
    /// before or behind a text stays: some programs start every line with one, and in lyrics by
    /// words it is what says where a line begins.
    fn timed(&self, sylt: &SynchronizedTextFrame<'_>) -> Option<Vec<(u32, String)>> {
        let Self::Synced { old, new } = self else {
            return None;
        };
        if sylt_to_lines(sylt).as_ref() != Some(old) {
            return None;
        }
        let mut before = sylt.content.iter();
        let entry = |line: &TimedLine| {
            let start = line.start_ms?;
            // The clean-up's lines are old ones in their order, at most cut at their end.
            let kept = before.clone().position(|(ms, text)| {
                *ms == start && text.trim_start_matches('\n').starts_with(&line.text)
            });
            let Some((_, text)) = kept.and_then(|at| before.nth(at)) else {
                return Some((start, line.text.clone()));
            };
            let inner = text.trim_start_matches('\n');
            let first = &text[..text.len() - inner.len()];
            let last = &inner[inner.trim_end_matches('\n').len()..];
            Some((start, format!("{first}{}{last}", line.text)))
        };
        Some(new.iter().filter_map(entry).collect())
    }
}

/// `lines` as they are compared: as LRC, because a `SYLT` has milliseconds and the same lyrics as
/// text do not, and without the spaces around a line, one of which reading LRC takes away.
fn as_compared(lines: &[TimedLine]) -> String {
    let trimmed: Vec<TimedLine> = lines
        .iter()
        .map(|line| TimedLine {
            start_ms: line.start_ms,
            text: line.text.trim().to_owned(),
        })
        .collect();
    format_lrc(&trimmed)
}

/// Replaces the lyrics of the file by what `with` makes of those it has (`None`: it has none).
fn replace<'a, F: FileLike>(
    file: &mut F,
    with: impl FnOnce(LyricsState) -> Option<Replacement<'a>>,
) -> Result<(), TagsError> {
    let file_type = Probe::new(&mut *file)
        .options(parse_options())
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .file_type();
    rewind(file)?;
    let writes_fields = match file_type {
        Some(FileType::Mpeg | FileType::Aac) => false,
        Some(
            FileType::Flac | FileType::Vorbis | FileType::Opus | FileType::Speex | FileType::Mp4,
        ) => true,
        Some(other) => return Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => return Err(TagsError::Unreadable("unknown file type".to_owned())),
    };
    let lyrics = read_tags_from(file)?.lyrics;
    rewind(file)?;
    let new = with(lyrics).ok_or(TagsError::NothingToWrite)?;
    match file_type {
        Some(kind) if writes_fields => edit_fields(
            file,
            kind,
            Goes::Nothing,
            |comments| in_comments(comments, &new),
            |ilst| in_ilst(ilst, &new),
        ),
        kind => edit_id3v2(
            file,
            kind == Some(FileType::Mpeg),
            Goes::Nothing,
            |tag, encoding, options| in_id3v2(tag, encoding, options, &new),
        ),
    }
}

/// `Ok` when a field held the old lyrics.
fn found(any: bool) -> Result<(), TagsError> {
    if any {
        Ok(())
    } else {
        Err(TagsError::Unsupported(
            "the lyrics stand in a tag that is not written".to_owned(),
        ))
    }
}

fn in_id3v2(
    tag: &mut Id3v2Tag,
    encoding: TextEncoding,
    options: WriteOptions,
    new: &Replacement<'_>,
) -> Result<(), TagsError> {
    let is_lyrics = |frame: &Frame<'_>| match frame {
        Frame::UnsynchronizedText(_) => true,
        Frame::Binary(binary) => binary.id().as_str() == "SYLT",
        _ => false,
    };
    // All of them are put back, so that they keep their order: the first is the one that is read.
    let frames: Vec<Frame<'static>> = tag.iter().filter(|f| is_lyrics(f)).cloned().collect();
    tag.retain(|frame| !is_lyrics(frame));
    let mut any = false;
    for frame in frames {
        let replaced = match &frame {
            Frame::UnsynchronizedText(lyrics) => new.text(&lyrics.content).map(|text| {
                Frame::UnsynchronizedText(UnsynchronizedTextFrame::new(
                    encoding,
                    lyrics.language,
                    lyrics.description.to_string(),
                    text,
                ))
            }),
            Frame::Binary(binary) => in_sylt(binary, encoding, options, new)?,
            _ => None,
        };
        any |= replaced.is_some();
        tag.insert(replaced.unwrap_or(frame));
    }
    found(any)
}

/// The `SYLT` frame `binary` with the new content, when it holds the old.
fn in_sylt(
    binary: &BinaryFrame<'_>,
    encoding: TextEncoding,
    options: WriteOptions,
    new: &Replacement<'_>,
) -> Result<Option<Frame<'static>>, TagsError> {
    let Some(old) = parse_sylt(binary) else {
        return Ok(None);
    };
    let Some(content) = new.timed(&old) else {
        return Ok(None);
    };
    let data = SynchronizedTextFrame::new(
        encoding,
        old.language,
        old.timestamp_format,
        old.content_type,
        old.description,
        content,
    )
    .as_bytes(options)
    .map_err(|e| TagsError::Io(e.to_string()))?;
    Ok(Some(Frame::Binary(BinaryFrame::new(
        FrameId::Valid(Cow::Borrowed("SYLT")),
        data,
    ))))
}

fn in_comments(comments: &mut VorbisComments, new: &Replacement<'_>) -> Result<(), TagsError> {
    let mut any = false;
    for key in [LYRICS_KEY, UNSYNCED_KEY] {
        let values: Vec<String> = comments.get_all(key).map(str::to_owned).collect();
        if !values.iter().any(|value| new.text(value).is_some()) {
            continue;
        }
        any = true;
        remove_comments(comments, key);
        for value in values {
            comments.push(key.to_owned(), new.text(&value).unwrap_or(value));
        }
    }
    found(any)
}

fn in_ilst(ilst: &mut Ilst, new: &Replacement<'_>) -> Result<(), TagsError> {
    let ident = AtomIdent::Fourcc(LYR);
    let mut any = false;
    let values: Vec<AtomData> = (&*ilst)
        .into_iter()
        .filter(|atom| *atom.ident() == ident)
        .flat_map(Atom::data)
        .map(|data| {
            let text = match data {
                AtomData::UTF8(text) | AtomData::UTF16(text) => new.text(text),
                _ => None,
            };
            any |= text.is_some();
            text.map_or_else(|| data.clone(), AtomData::UTF8)
        })
        .collect();
    if let Some(atom) = Atom::from_collection(ident.clone(), values) {
        // `retain` keeps the order of the other atoms.
        ilst.retain(|atom| *atom.ident() != ident);
        ilst.insert(atom);
    }
    found(any)
}
