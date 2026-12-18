//! Writing a title and an artist in place of the ones a song has (SPEC-names rule 12).

use std::borrow::Cow;
use std::io::Read;

use lofty::file::FileType;
use lofty::id3::v2::{Frame, FrameId, TextInformationFrame};
use lofty::io::FileLike;
use lofty::mp4::AtomIdent;
use lofty::ogg::tag::VorbisComments;
use lofty::prelude::*;

use super::basic::{BasicTags, kind_of};
use super::guard::{self, Goes};
use super::id3v1;
use super::read::TagsError;
use super::write::{edit_fields, edit_id3v2, remove_comments, rewind};

/// The `ilst` atoms of the title and the artist.
pub(super) const NAM: [u8; 4] = *b"\xa9nam";
pub(super) const ART: [u8; 4] = *b"\xa9ART";

/// The Vorbis comments of the title and the artist.
pub(super) const TITLE_KEY: &str = "TITLE";
pub(super) const ARTIST_KEY: &str = "ARTIST";

/// Writes `title` and `artist` in place of the song's own, in the tag the format reads first
/// (`TIT2` and `TPE1`, `TITLE` and `ARTIST`, `©nam` and `©ART`); `None` leaves a field as it
/// is. A field with several values gets the one. Every other field stays, the sort names and the
/// album artist too.
///
/// # Errors
///
/// As `write_synced_lyrics_to`; `NothingToWrite` when neither is given or one is blank.
pub fn write_names_to<F: FileLike>(
    file: &mut F,
    title: Option<&str>,
    artist: Option<&str>,
) -> Result<(), TagsError> {
    let blank = |name: Option<&str>| name.is_some_and(|name| name.trim().is_empty());
    if (title.is_none() && artist.is_none()) || blank(title) || blank(artist) {
        return Err(TagsError::NothingToWrite);
    }
    let goes = Goes::Names {
        title: title.is_some(),
        artist: artist.is_some(),
    };
    let kind = kind_of(file)?;
    if matches!(kind, Some(FileType::Mpeg | FileType::Aac)) && has_second_tag(file)? {
        return Err(TagsError::Unsupported(
            "a second ID3v2 tag behind the first".to_owned(),
        ));
    }
    match kind {
        Some(kind @ (FileType::Mpeg | FileType::Aac)) => {
            edit_id3v2(
                file,
                kind == FileType::Mpeg,
                Goes::Nothing,
                |tag, encoding, _| {
                    for (id, name) in [("TIT2", title), ("TPE1", artist)] {
                        if let Some(name) = name {
                            tag.insert(Frame::Text(TextInformationFrame::new(
                                FrameId::Valid(Cow::Borrowed(id)),
                                encoding,
                                name.to_owned(),
                            )));
                        }
                    }
                    Ok(())
                },
            )?;
            if kind == FileType::Mpeg {
                id3v1::follow(
                    file,
                    &BasicTags {
                        title: title.map(str::to_owned),
                        artist: artist.map(str::to_owned),
                        ..BasicTags::default()
                    },
                )?;
            }
            Ok(())
        }
        Some(
            kind @ (FileType::Flac
            | FileType::Vorbis
            | FileType::Opus
            | FileType::Speex
            | FileType::Mp4),
        ) => edit_fields(
            file,
            kind,
            goes,
            |comments| {
                set_comment(comments, TITLE_KEY, title);
                set_comment(comments, ARTIST_KEY, artist);
                Ok(())
            },
            |ilst| {
                if let Some(title) = title {
                    ilst.set_title(title.to_owned());
                }
                if let Some(artist) = artist {
                    ilst.set_artist(artist.to_owned());
                }
                Ok(())
            },
        ),
        Some(other) => Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
}

/// Whether another `ID3v2` tag follows the one at the start of the file. `lofty` reads both and
/// lets the second one's frames win, so names written into the first would not be read back. The
/// file is back at its start.
pub(super) fn has_second_tag<F: FileLike>(file: &mut F) -> Result<bool, TagsError> {
    rewind(file)?;
    let mut next = Vec::new();
    if guard::read_raw_tag(file)?.is_some() {
        file.take(3)
            .read_to_end(&mut next)
            .map_err(|e| TagsError::Io(e.to_string()))?;
    }
    rewind(file)?;
    Ok(next == b"ID3")
}

/// Puts `name`, when given, in the place of every comment named `key`, in whatever case.
pub(super) fn set_comment(comments: &mut VorbisComments, key: &str, name: Option<&str>) {
    if let Some(name) = name {
        remove_comments(comments, key);
        comments.push(key.to_owned(), name.to_owned());
    }
}

/// The keys a write of names may leave with fewer values than the file had, as `raw::field_counts`
/// names them.
pub(super) fn keys_that_go(title: bool, artist: bool) -> Vec<String> {
    let mut keys = Vec::new();
    for (given, key, atom) in [(title, TITLE_KEY, NAM), (artist, ARTIST_KEY, ART)] {
        if given {
            keys.push(key.to_owned());
            keys.push(super::raw::atom_key(&AtomIdent::Fourcc(atom)));
        }
    }
    keys
}
