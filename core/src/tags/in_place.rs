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
use super::read::{LyricsState, TagsError, parse_options, read_tags_from, sylt_to_lines};
use super::write::{edit_fields, edit_id3v2, rewind};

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
            // Compared as LRC: a `SYLT` has milliseconds, the same lyrics as text do not.
            Self::Synced { old, new } => parse_lrc(value)
                .filter(|lrc| format_lrc(&lrc.lines) == format_lrc(old))
                .map(|_| format_lrc(new)),
        }
    }

    /// The new lines for a `SYLT` that holds the old lyrics, `None` for any other.
    fn timed(&self, sylt: &SynchronizedTextFrame<'_>) -> Option<Vec<(u32, &str)>> {
        match self {
            Self::Synced { old, new } if sylt_to_lines(sylt).as_ref() == Some(old) => Some(
                new.iter()
                    .filter_map(|line| Some((line.start_ms?, line.text.as_str())))
                    .collect(),
            ),
            _ => None,
        }
    }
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
    let Ok(old) = SynchronizedTextFrame::parse(&binary.data, binary.flags()) else {
        return Ok(None);
    };
    let Some(lines) = new.timed(&old) else {
        return Ok(None);
    };
    // Some programs start every line with a line break, and their players count on it.
    let start = if old.content.iter().any(|(_, text)| text.starts_with('\n')) {
        "\n"
    } else {
        ""
    };
    let content = lines
        .into_iter()
        .map(|(ms, text)| (ms, format!("{start}{text}")))
        .collect();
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
        comments.remove(key).for_each(drop);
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
