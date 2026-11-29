//! Writing synchronised lyrics into an MP3 as an `ID3v2` `SYLT` frame.

use std::borrow::Cow;
use std::io::SeekFrom;

use lofty::TextEncoding;
use lofty::config::{ParseOptions, WriteOptions};
use lofty::file::FileType;
use lofty::id3::v2::{
    BinaryFrame, Frame, FrameId, Id3v2Tag, Id3v2Version, SyncTextContentType,
    SynchronizedTextFrame, TimestampFormat,
};
use lofty::io::FileLike;
use lofty::mpeg::MpegFile;
use lofty::prelude::*;
use lofty::probe::Probe;

use super::TimedLine;
use super::read::TagsError;

/// The language `SYLT` is written in: "undetermined".
const LANGUAGE: [u8; 3] = *b"und";

/// Writes the timed lines into the MP3 as one `SYLT` frame (milliseconds, lyrics, language `und`,
/// empty description) and leaves every other frame and the audio untouched. An existing `SYLT`
/// with the same language and description is replaced. The file keeps its `ID3v2` version
/// (UTF-16 text for v2.3, UTF-8 for v2.4); a file without a tag gets v2.4. Lines without a
/// start are left out.
///
/// Nothing is written when an error is returned.
///
/// # Errors
///
/// `TagsError::NothingToWrite` when no line has a start, `TagsError::Unsupported` for a file that
/// is not an MP3, `TagsError::Unreadable` when `lofty` cannot read the file, `TagsError::Io` when
/// reading or writing fails.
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

    let mut tag = read_id3v2(file)?;
    let v23 = tag.original_version() == Id3v2Version::V3;
    let options = WriteOptions::new().use_id3v23(v23);

    tag.retain(|frame| !is_ours(frame));
    tag.insert(sylt_frame(content, v23, options)?);
    // lofty looks for the old tag at the current position, which reading moved away from the start.
    rewind(file)?;
    tag.save_to(file, options)
        .map_err(|e| TagsError::Io(e.to_string()))
}

/// The file's `ID3v2` tag, empty when it has none.
fn read_id3v2<F: FileLike>(file: &mut F) -> Result<Id3v2Tag, TagsError> {
    let file_type = Probe::new(&mut *file)
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .file_type();
    match file_type {
        Some(FileType::Mpeg) => {}
        Some(other) => return Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => return Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
    rewind(file)?;
    let mpeg = MpegFile::read_from(&mut *file, ParseOptions::new())
        .map_err(|e| TagsError::Unreadable(e.to_string()))?;
    Ok(mpeg.id3v2().cloned().unwrap_or_default())
}

/// Moves to the start of the file.
fn rewind<F: FileLike>(file: &mut F) -> Result<(), TagsError> {
    file.seek(SeekFrom::Start(0))
        .map(drop)
        .map_err(|e| TagsError::Io(e.to_string()))
}

/// Whether the frame is a `SYLT` with the language and description this module writes.
fn is_ours(frame: &Frame<'_>) -> bool {
    let Frame::Binary(binary) = frame else {
        return false;
    };
    binary.id().as_str() == "SYLT"
        && SynchronizedTextFrame::parse(&binary.data, binary.flags()).is_ok_and(|sylt| {
            sylt.language == LANGUAGE && sylt.description.as_deref().unwrap_or("").is_empty()
        })
}

/// The frame as `lofty` stores a `SYLT`: binary data it does not interpret when reading.
fn sylt_frame(
    content: Vec<(u32, String)>,
    v23: bool,
    options: WriteOptions,
) -> Result<Frame<'static>, TagsError> {
    let encoding = if v23 {
        TextEncoding::UTF16
    } else {
        TextEncoding::UTF8
    };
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
