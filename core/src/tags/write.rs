//! Writing synchronised lyrics: the LRC text in the lyrics field of every format, plus a `SYLT`
//! frame in an MP3.

use std::borrow::Cow;
use std::io::SeekFrom;

use lofty::TextEncoding;
use lofty::aac::AacFile;
use lofty::config::{ParseOptions, WriteOptions};
use lofty::file::FileType;
use lofty::id3::v2::{
    BinaryFrame, Frame, FrameId, Id3v2Tag, Id3v2Version, SyncTextContentType,
    SynchronizedTextFrame, TimestampFormat, UnsynchronizedTextFrame,
};
use lofty::io::FileLike;
use lofty::mpeg::MpegFile;
use lofty::prelude::*;
use lofty::probe::Probe;
use lofty::tag::{ItemKey, Tag};

use super::TimedLine;
use super::lrc::format_lrc;
use super::read::TagsError;

/// The language `SYLT` is written in: "undetermined".
const LANGUAGE: [u8; 3] = *b"und";

/// Writes the timed lines as LRC text into the lyrics field of the file and, for an MP3, also as
/// one `SYLT` frame (milliseconds, lyrics, language `und`, empty description).
///
/// The lyrics field is `USLT` (MP3, AAC; language `und`, empty description), `LYRICS` (FLAC, Ogg
/// Vorbis, Opus) or `©lyr` (MP4). Only an existing value of exactly that field is replaced (for
/// `ID3v2`: a `USLT` or `SYLT` with the same language and description); every other field keeps its
/// value, although `lofty` rewrites the tag. The audio is untouched. An `ID3v2` file keeps its
/// version (UTF-16 text for v2.3, UTF-8 for v2.4); a file without a tag gets v2.4. Lines without a
/// start are left out.
///
/// Nothing is written when an error is returned.
///
/// # Errors
///
/// `TagsError::NothingToWrite` when no line has a start, `TagsError::Unsupported` for a kind of
/// file whose lyrics this module does not write (named in the message), `TagsError::Unreadable`
/// when `lofty` cannot read the file, `TagsError::Io` when reading or writing fails.
pub fn write_synced_lyrics_to<F: FileLike>(
    file: &mut F,
    lines: &[TimedLine],
) -> Result<(), TagsError> {
    let mut content: Vec<(u32, String)> = lines
        .iter()
        .filter_map(|line| Some((line.start_ms?, line.text.clone())))
        .collect();
    if content.is_empty() {
        return Err(TagsError::NothingToWrite);
    }
    content.sort_by_key(|&(start, _)| start);

    let file_type = Probe::new(&mut *file)
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .file_type();
    rewind(file)?;
    match file_type {
        Some(FileType::Mpeg | FileType::Aac) => write_id3v2(file, file_type, content),
        Some(
            FileType::Flac | FileType::Vorbis | FileType::Opus | FileType::Speex | FileType::Mp4,
        ) => write_lyrics_field(file, &content),
        Some(other) => Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
}

/// The LRC text of the lines.
fn lrc_text(content: &[(u32, String)]) -> String {
    let lines: Vec<TimedLine> = content
        .iter()
        .map(|(start, text)| TimedLine {
            start_ms: Some(*start),
            text: text.clone(),
        })
        .collect();
    format_lrc(&lines)
}

/// MP3 and AAC: a `USLT` frame, and for an MP3 a `SYLT` frame, in the file's `ID3v2` tag.
fn write_id3v2<F: FileLike>(
    file: &mut F,
    file_type: Option<FileType>,
    content: Vec<(u32, String)>,
) -> Result<(), TagsError> {
    let mp3 = file_type == Some(FileType::Mpeg);
    let mut tag = read_id3v2(file, mp3)?;
    let v23 = tag.original_version() == Id3v2Version::V3;
    let options = WriteOptions::new().use_id3v23(v23);
    let encoding = if v23 {
        TextEncoding::UTF16
    } else {
        TextEncoding::UTF8
    };

    tag.retain(|frame| !is_ours(frame, mp3));
    tag.insert(Frame::UnsynchronizedText(UnsynchronizedTextFrame::new(
        encoding,
        LANGUAGE,
        String::new(),
        lrc_text(&content),
    )));
    if mp3 {
        tag.insert(sylt_frame(content, encoding, options)?);
    }
    // lofty looks for the old tag at the current position, which reading moved away from the start.
    rewind(file)?;
    tag.save_to(file, options)
        .map_err(|e| TagsError::Io(e.to_string()))
}

/// FLAC, Ogg Vorbis, Opus, Speex and MP4: the LRC text as the `LYRICS` or `©lyr` value, replacing
/// the old one.
fn write_lyrics_field<F: FileLike>(
    file: &mut F,
    content: &[(u32, String)],
) -> Result<(), TagsError> {
    let tagged = Probe::new(&mut *file)
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .read()
        .map_err(|e| TagsError::Unreadable(e.to_string()))?;
    let mut tag = tagged
        .primary_tag()
        .cloned()
        .unwrap_or_else(|| Tag::new(tagged.file_type().primary_tag_type()));
    tag.insert_text(ItemKey::Lyrics, lrc_text(content));
    rewind(file)?;
    tag.save_to(file, WriteOptions::new())
        .map_err(|e| TagsError::Io(e.to_string()))
}

/// The file's `ID3v2` tag, empty when it has none.
fn read_id3v2<F: FileLike>(file: &mut F, mp3: bool) -> Result<Id3v2Tag, TagsError> {
    let options = ParseOptions::new();
    let id3 = if mp3 {
        MpegFile::read_from(&mut *file, options)
            .map(|f| f.id3v2().cloned())
            .map_err(|e| TagsError::Unreadable(e.to_string()))?
    } else {
        AacFile::read_from(&mut *file, options)
            .map(|f| f.id3v2().cloned())
            .map_err(|e| TagsError::Unreadable(e.to_string()))?
    };
    Ok(id3.unwrap_or_default())
}

/// Moves to the start of the file.
fn rewind<F: FileLike>(file: &mut F) -> Result<(), TagsError> {
    file.seek(SeekFrom::Start(0))
        .map(drop)
        .map_err(|e| TagsError::Io(e.to_string()))
}

/// Whether the frame is one this module writes: a `USLT` or (MP3 only) a `SYLT` with language
/// `und` and an empty description.
fn is_ours(frame: &Frame<'_>, mp3: bool) -> bool {
    match frame {
        Frame::UnsynchronizedText(uslt) => uslt.language == LANGUAGE && uslt.description.is_empty(),
        Frame::Binary(binary) => {
            mp3 && binary.id().as_str() == "SYLT"
                && SynchronizedTextFrame::parse(&binary.data, binary.flags()).is_ok_and(|sylt| {
                    sylt.language == LANGUAGE
                        && sylt.description.as_deref().unwrap_or("").is_empty()
                })
        }
        _ => false,
    }
}

/// The frame as `lofty` stores a `SYLT`: binary data it does not interpret when reading.
fn sylt_frame(
    content: Vec<(u32, String)>,
    encoding: TextEncoding,
    options: WriteOptions,
) -> Result<Frame<'static>, TagsError> {
    let data = SynchronizedTextFrame::new(
        encoding,
        LANGUAGE,
        TimestampFormat::MS,
        SyncTextContentType::Lyrics,
        None,
        content,
    )
    .as_bytes(options)
    .map_err(|e| TagsError::Io(e.to_string()))?;
    Ok(Frame::Binary(BinaryFrame::new(
        FrameId::Valid(Cow::Borrowed("SYLT")),
        data,
    )))
}
