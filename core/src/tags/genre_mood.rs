//! The genre and the mood (SPEC-genre-mood 7): several values as one, joined by "; ", in place of
//! every value the file has. The genre is `TCON`, `GENRE` or `©gen`; the mood is `TMOO` (`TXXX:MOOD`
//! in `ID3v2.3`, which has no `TMOO`), `MOOD` or the freeform item `----:com.apple.iTunes:MOOD`. An
//! old `gnre` beside `©gen` goes with the genre, so that the file does not say two things. The
//! comment "Essentia Mood" is no field of either: it is neither read nor changed.

use std::borrow::Cow;

use lofty::TextEncoding;
use lofty::file::FileType;
use lofty::id3::v2::{ExtendedTextFrame, Frame, FrameId, Id3v2Tag, TextInformationFrame};
use lofty::io::FileLike;
use lofty::mp4::{Atom, AtomData, AtomIdent};
use lofty::probe::Probe;

use super::guard::Goes;
use super::names::has_second_tag;
use super::raw::{GEN, GENRE_KEY, MOOD_KEY, is_genre_atom, is_mood_atom};
use super::read::{TagsError, parse_options};
use super::write::{edit_fields, edit_id3v2, remove_comments, rewind};

/// The glue between several values of one field.
const SEPARATOR: &str = "; ";

/// The `ID3v2` frames of the genre and of the mood.
const TCON: &str = "TCON";
const TMOO: &str = "TMOO";

/// The owner of the freeform MP4 item of the mood.
const ITUNES: &str = "com.apple.iTunes";

/// Which of the two fields is written.
#[derive(Clone, Copy, PartialEq, Eq)]
enum Field {
    Genre,
    Mood,
}

/// Writes `genres` as one value, joined by "; ", into the format's genre field in place of every
/// value it has there (`TCON`, `GENRE`, `©gen`; an old `gnre` goes too). Every other field and the
/// audio stay.
///
/// # Errors
///
/// As `write_synced_lyrics_to`; `NothingToWrite` for no genre or a blank one; `Unsupported` also
/// for an MP3 with a second `ID3v2` tag behind the first, whose values `lofty` reads over the
/// first's.
pub fn write_genre_to<F: FileLike>(file: &mut F, genres: &[String]) -> Result<(), TagsError> {
    write_to(file, Field::Genre, genres)
}

/// Writes `moods` as one value, joined by "; ", into the format's mood field in place of every
/// value it has there (`TMOO`, or `TXXX:MOOD` in an `ID3v2.3` tag; `MOOD`;
/// `----:com.apple.iTunes:MOOD`). Every other field, the comment "Essentia Mood" among them, and
/// the audio stay.
///
/// # Errors
///
/// As `write_genre_to`.
pub fn write_mood_to<F: FileLike>(file: &mut F, moods: &[String]) -> Result<(), TagsError> {
    write_to(file, Field::Mood, moods)
}

fn write_to<F: FileLike>(file: &mut F, field: Field, values: &[String]) -> Result<(), TagsError> {
    if values.is_empty() || values.iter().any(|value| value.trim().is_empty()) {
        return Err(TagsError::NothingToWrite);
    }
    let joined = values.join(SEPARATOR);
    let file_type = Probe::new(&mut *file)
        .options(parse_options())
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .file_type();
    rewind(file)?;
    let goes = match field {
        Field::Genre => Goes::Genre,
        Field::Mood => Goes::Mood,
    };
    match file_type {
        Some(kind @ (FileType::Mpeg | FileType::Aac)) => {
            if field == Field::Genre && is_old_reference(&joined) {
                return Err(TagsError::Unsupported(format!(
                    "ID3 reads the genre {joined:?} as an old reference to a list"
                )));
            }
            if has_second_tag(file)? {
                return Err(TagsError::Unsupported(
                    "a second ID3v2 tag behind the first".to_owned(),
                ));
            }
            edit_id3v2(file, kind == FileType::Mpeg, goes, |tag, encoding, _| {
                tag.retain(|frame| !in_id3v2(field, frame));
                tag.insert(id3v2_frame(field, encoding, joined));
                Ok(())
            })
        }
        Some(
            kind @ (FileType::Flac
            | FileType::Vorbis
            | FileType::Opus
            | FileType::Speex
            | FileType::Mp4),
        ) => {
            let (key, joined_in_mp4) = (comment_key(field), joined.clone());
            edit_fields(
                file,
                kind,
                goes,
                |comments| {
                    remove_comments(comments, key);
                    comments.push(key.to_owned(), joined);
                    Ok(())
                },
                |ilst| {
                    // `retain` keeps the order of the other atoms.
                    ilst.retain(|atom| !in_ilst(field, atom.ident()));
                    ilst.insert(Atom::new(atom_ident(field), AtomData::UTF8(joined_in_mp4)));
                    Ok(())
                },
            )
        }
        Some(other) => Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
}

/// The Vorbis comment of the field.
const fn comment_key(field: Field) -> &'static str {
    match field {
        Field::Genre => GENRE_KEY,
        Field::Mood => MOOD_KEY,
    }
}

/// The MP4 atom of the field the app writes.
fn atom_ident(field: Field) -> AtomIdent<'static> {
    match field {
        Field::Genre => AtomIdent::Fourcc(GEN),
        Field::Mood => AtomIdent::Freeform {
            mean: Cow::Borrowed(ITUNES),
            name: Cow::Borrowed(MOOD_KEY),
        },
    }
}

/// Whether an MP4 atom is one the write replaces.
fn in_ilst(field: Field, ident: &AtomIdent<'_>) -> bool {
    match field {
        Field::Genre => is_genre_atom(ident),
        Field::Mood => is_mood_atom(ident),
    }
}

/// Whether `frame` is a `TXXX` named `MOOD`, in any case.
fn is_mood_text(frame: &Frame<'_>) -> bool {
    matches!(frame, Frame::UserText(text) if text.description.eq_ignore_ascii_case(MOOD_KEY))
}

/// Whether an `ID3v2` frame is one the write replaces: of the mood, a `TMOO` and a `TXXX:MOOD`
/// both, whichever version the tag has.
fn in_id3v2(field: Field, frame: &Frame<'_>) -> bool {
    match field {
        Field::Genre => frame.id_str() == TCON,
        Field::Mood => frame.id_str() == TMOO || is_mood_text(frame),
    }
}

/// The frame that holds `joined`. A tag is written as `ID3v2.3` in UTF-16 and as `ID3v2.4` in
/// UTF-8 (`edit_id3v2`), and the encoding says which: v2.3 has no `TMOO`.
fn id3v2_frame(field: Field, encoding: TextEncoding, joined: String) -> Frame<'static> {
    match field {
        Field::Genre => text_frame(TCON, encoding, joined),
        Field::Mood if encoding == TextEncoding::UTF16 => Frame::UserText(ExtendedTextFrame::new(
            encoding,
            MOOD_KEY.to_owned(),
            joined,
        )),
        Field::Mood => text_frame(TMOO, encoding, joined),
    }
}

fn text_frame(id: &'static str, encoding: TextEncoding, text: String) -> Frame<'static> {
    Frame::Text(TextInformationFrame::new(
        FrameId::Valid(Cow::Borrowed(id)),
        encoding,
        text,
    ))
}

/// The first non-blank `TXXX:MOOD` of the file's `ID3v2` tag, for the mood of a tag that has no
/// `TMOO` (`ID3v2.3`): the generic tag leaves every `TXXX` it does not know in the remainder.
pub(super) fn mood_in_text(id3: &Id3v2Tag) -> Option<String> {
    id3.iter().find_map(|frame| match frame {
        Frame::UserText(text)
            if text.description.eq_ignore_ascii_case(MOOD_KEY)
                && !text.content.trim().is_empty() =>
        {
            Some(text.content.to_string())
        }
        _ => None,
    })
}

/// Whether ID3 reads `genre` as an old reference to its list of genres, and a reader shows another
/// word for it: a number ("17"), "RX" or "CR", or digits, "RX" or "CR" in brackets at the start,
/// with or without text behind them ("(17)", "(RX)", "(17)Rock"). The reading and the writing of
/// the genre both ask this.
pub(super) fn is_old_reference(genre: &str) -> bool {
    let name = |inside: &str| {
        (!inside.is_empty() && inside.bytes().all(|byte| byte.is_ascii_digit()))
            || inside == "RX"
            || inside == "CR"
    };
    name(genre)
        || genre
            .strip_prefix('(')
            .and_then(|rest| rest.split_once(')'))
            .is_some_and(|(inside, _)| name(inside))
}

/// The genre of an `ID3v2` tag as the tag holds it: the first value of its `TCON` frame (`lofty`
/// keeps one), except an old reference, which is left to the generic tag's reading so that no
/// file's genre changes. `None` for no frame, a blank value or a reference.
pub(super) fn genre_in_text(id3: &Id3v2Tag) -> Option<String> {
    id3.iter().find_map(|frame| match frame {
        Frame::Text(text) if frame.id_str() == TCON => {
            let first = text.value.split('\0').next().unwrap_or_default();
            (!first.trim().is_empty() && !is_old_reference(first)).then(|| first.to_owned())
        }
        _ => None,
    })
}
