//! Writing a song's cover (SPEC-cover rule 7, its `tags` delta).

use std::borrow::Cow;

use lofty::file::FileType;
use lofty::id3::v2::{AttachedPictureFrame, Frame};
use lofty::io::FileLike;
use lofty::mp4::Ilst;
use lofty::ogg::OggPictureStorage;
use lofty::ogg::tag::VorbisComments;
use lofty::picture::{MimeType, Picture, PictureInformation, PictureType};
use lofty::probe::Probe;

use super::guard::Goes;
use super::read::{TagsError, parse_options};
use super::write::{edit_fields, edit_id3v2, rewind};

/// Writes `cover` as the song's chosen picture: the front cover is replaced, else an untyped
/// first picture (the one the bar reads without a front cover); with neither, a front cover is
/// added. The replaced picture keeps its type and description; every other picture stays.
///
/// # Errors
///
/// `Unsupported` for a picture that is neither JPEG nor PNG, else as `write_synced_lyrics_to`.
pub fn write_cover_to<F: FileLike>(file: &mut F, cover: Vec<u8>) -> Result<(), TagsError> {
    let mime = mime_of(&cover)
        .ok_or_else(|| TagsError::Unsupported("the picture is neither JPEG nor PNG".to_owned()))?;
    let file_type = Probe::new(&mut *file)
        .options(parse_options())
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .file_type();
    rewind(file)?;
    let cover = Picture::unchecked(cover).mime_type(mime).build();
    let new = |old: Option<&Picture>| replacement(old, &cover);
    match file_type {
        Some(kind @ (FileType::Mpeg | FileType::Aac)) => edit_id3v2(
            file,
            kind == FileType::Mpeg,
            Goes::Nothing,
            |tag, encoding, _| {
                let mut types = Vec::new();
                tag.retain(|frame| {
                    if let Frame::Picture(apic) = frame {
                        types.push(apic.picture.pic_type());
                    }
                    true
                });
                match chosen(&types) {
                    Some(index) => {
                        let mut at = 0;
                        tag.retain_mut(|frame| {
                            if let Frame::Picture(apic) = frame {
                                if at == index {
                                    apic.picture = Cow::Owned(new(Some(&apic.picture)));
                                }
                                at += 1;
                            }
                            true
                        });
                    }
                    None => {
                        tag.insert(Frame::Picture(AttachedPictureFrame::new(
                            encoding,
                            new(None),
                        )));
                    }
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
        ) => edit_fields(
            file,
            kind,
            Goes::Nothing,
            |comments| set_vorbis(comments, &new),
            |ilst| {
                set_ilst(ilst, &new);
                Ok(())
            },
        ),
        Some(other) => Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
}

fn set_vorbis(
    comments: &mut VorbisComments,
    new: &impl Fn(Option<&Picture>) -> Picture,
) -> Result<(), TagsError> {
    let types: Vec<PictureType> = comments
        .pictures()
        .iter()
        .map(|(picture, _)| picture.pic_type())
        .collect();
    let index = chosen(&types);
    let picture = new(index.map(|index| &comments.pictures()[index].0));
    let info = PictureInformation::from_picture(&picture)
        .map_err(|e| TagsError::Unsupported(e.to_string()))?;
    match index {
        Some(index) => comments.set_picture(index, picture, info),
        None => {
            comments
                .insert_picture(picture, Some(info))
                .map_err(|e| TagsError::Unsupported(e.to_string()))?;
        }
    }
    Ok(())
}

/// MP4 pictures have no type: the first is replaced.
fn set_ilst(ilst: &mut Ilst, new: &impl Fn(Option<&Picture>) -> Picture) {
    let mut pictures: Vec<Picture> = ilst.pictures().into_iter().flatten().cloned().collect();
    match pictures.first_mut() {
        Some(first) => *first = new(Some(first)),
        None => pictures.push(new(None)),
    }
    ilst.remove_pictures();
    for picture in pictures {
        ilst.insert_picture(picture);
    }
}

/// Which picture is replaced: the front cover, else an untyped first picture; `None` adds one.
fn chosen(types: &[PictureType]) -> Option<usize> {
    types
        .iter()
        .position(|kind| *kind == PictureType::CoverFront)
        .or_else(|| (types.first() == Some(&PictureType::Other)).then_some(0))
}

/// The new picture, with the type and description of the one it replaces (a front cover when it
/// replaces none).
fn replacement(old: Option<&Picture>, cover: &Picture) -> Picture {
    let mut picture = cover.clone();
    picture.set_pic_type(old.map_or(PictureType::CoverFront, Picture::pic_type));
    picture.set_description(old.and_then(Picture::description).map(str::to_owned));
    picture
}

/// JPEG or PNG, from the picture's first bytes.
fn mime_of(bytes: &[u8]) -> Option<MimeType> {
    if bytes.starts_with(&[0xFF, 0xD8, 0xFF]) {
        Some(MimeType::Jpeg)
    } else if bytes.starts_with(&[0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A]) {
        Some(MimeType::Png)
    } else {
        None
    }
}
