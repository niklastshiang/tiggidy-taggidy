//! The "explicit" mark (SPEC-explicit 1 and 6): `rtng` in MP4, `TXXX:ITUNESADVISORY` in `ID3v2`,
//! the comment `ITUNESADVISORY` in FLAC, Ogg Vorbis, Opus and Speex.

use std::io::{Read, Seek, SeekFrom};

use lofty::file::{AudioFile, FileType, TaggedFile, TaggedFileExt};
use lofty::flac::FlacFile;
use lofty::id3::v2::{ExtendedTextFrame, Frame};
use lofty::io::FileLike;
use lofty::mp4::{Atom, AtomData, AtomIdent};
use lofty::ogg::tag::VorbisComments;
use lofty::ogg::{OpusFile, SpeexFile, VorbisFile};
use lofty::probe::Probe;
use lofty::tag::{ItemKey, TagType};

use super::guard::{self, Goes};
use super::raw::{ADVISORY_KEY, RTNG};
use super::read::{TagsError, parse_options, probe, text_of};
use super::write::{edit_fields, edit_id3v2, remove_comments, rewind};

/// Whether a file `probe` read from `reader` carries the mark: the format's own tag decides
/// before the others. Only 1 and 4 (a value Apple used in the past) mean explicit.
pub(super) fn explicit_of<R: Read + Seek>(reader: &mut R, file: &TaggedFile) -> bool {
    // lofty's generic tag has no place for the Vorbis comment.
    comment_of(reader, file.file_type())
        .or_else(|| text_of(file, ItemKey::ParentalAdvisory))
        .is_some_and(|value| matches!(value.trim().parse(), Ok(1_u8 | 4)))
}

/// The first non-blank `ITUNESADVISORY` of the file's Vorbis comments, read again for it. Any
/// problem means "none": the file was read fine a moment ago.
fn comment_of<R: Read + Seek>(reader: &mut R, file_type: FileType) -> Option<String> {
    reader.seek(SeekFrom::Start(0)).ok()?;
    let options = parse_options().read_properties(false).read_cover_art(false);
    let value = |comments: &VorbisComments| {
        comments
            .get_all(ADVISORY_KEY)
            .find(|value| !value.trim().is_empty())
            .map(str::to_owned)
    };
    match file_type {
        FileType::Flac => value(
            FlacFile::read_from(reader, options)
                .ok()?
                .vorbis_comments()?,
        ),
        FileType::Vorbis => value(
            VorbisFile::read_from(reader, options)
                .ok()?
                .vorbis_comments(),
        ),
        FileType::Opus => value(OpusFile::read_from(reader, options).ok()?.vorbis_comments()),
        FileType::Speex => value(
            SpeexFile::read_from(reader, options)
                .ok()?
                .vorbis_comments(),
        ),
        _ => None,
    }
}

/// Sets or removes the mark. On writes the value 1 into the format's own field, whatever it held.
/// Off removes the field from every tag that has it, also from an `ID3v2` tag in front of a FLAC
/// stream. Every other field and the audio stay.
///
/// # Errors
///
/// As `write_synced_lyrics_to`; `Unsupported` also when the tag in front of a FLAC stream holds
/// the mark and cannot be edited.
pub fn write_explicit_to<F: FileLike>(file: &mut F, on: bool) -> Result<(), TagsError> {
    let file_type = Probe::new(&mut *file)
        .options(parse_options())
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .file_type();
    rewind(file)?;
    match file_type {
        Some(kind @ (FileType::Mpeg | FileType::Aac)) => edit_id3v2(
            file,
            kind == FileType::Mpeg,
            Goes::Advisory,
            |tag, encoding, _| {
                tag.retain(|frame| !is_advisory(frame));
                if on {
                    tag.insert(Frame::UserText(ExtendedTextFrame::new(
                        encoding,
                        ADVISORY_KEY.to_owned(),
                        "1".to_owned(),
                    )));
                }
                Ok(())
            },
        ),
        Some(
            kind @ (FileType::Flac
            | FileType::Vorbis
            | FileType::Opus
            | FileType::Speex
            | FileType::Mp4),
        ) => {
            let front = if kind == FileType::Flac && !on {
                front_tag_without_mark(file)?
            } else {
                None
            };
            edit_fields(
                file,
                kind,
                Goes::Advisory,
                |comments| {
                    remove_comments(comments, ADVISORY_KEY);
                    if on {
                        comments.push(ADVISORY_KEY.to_owned(), "1".to_owned());
                    }
                    Ok(())
                },
                |ilst| {
                    // `retain` keeps the order of the other atoms.
                    ilst.retain(|atom| *atom.ident() != AtomIdent::Fourcc(RTNG));
                    if on {
                        // One byte, as other programs write it; lofty's own setter writes four, and a
                        // reader that takes the first would see 0.
                        ilst.insert(Atom::new(AtomIdent::Fourcc(RTNG), AtomData::Bool(true)));
                    }
                    Ok(())
                },
            )?;
            // The tag in front keeps its length, so it is still where it was.
            if let Some(front) = front {
                rewind(file)?;
                file.write_all(&front)
                    .map_err(|e| TagsError::Io(e.to_string()))?;
            }
            Ok(())
        }
        Some(other) => Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
}

/// Whether `frame` is the mark's, the case of its name aside.
fn is_advisory(frame: &Frame<'_>) -> bool {
    matches!(frame, Frame::UserText(text) if text.description.eq_ignore_ascii_case(ADVISORY_KEY))
}

/// The `ID3v2` tag in front of a FLAC stream without the mark's frames, as long as it was: what
/// stood behind them moves up and zeros fill the end. `None` when no such tag holds the mark.
fn front_tag_without_mark<F: FileLike>(file: &mut F) -> Result<Option<Vec<u8>>, TagsError> {
    let marked = probe(file)?
        .tag(TagType::Id3v2)
        .is_some_and(|tag| tag.get_string(ItemKey::ParentalAdvisory).is_some());
    rewind(file)?;
    if !marked {
        return Ok(None);
    }
    let raw = guard::read_raw_tag(file)?.unwrap_or_default();
    rewind(file)?;
    guard::without_advisory(&raw).map(Some)
}
