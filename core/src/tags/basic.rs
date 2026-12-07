//! Writing the basic tags `identify` found: title, artist, album, year and track number, each only
//! where the file has no value (SPEC-identify rule 6, its `tags` delta).

use std::borrow::Cow;

use lofty::TextEncoding;
use lofty::file::FileType;
use lofty::id3::v2::{Frame, FrameId, Id3v2Tag, TextInformationFrame, TimestampFrame};
use lofty::io::FileLike;
use lofty::mp4::{AtomData, AtomIdent, Ilst};
use lofty::ogg::tag::VorbisComments;
use lofty::prelude::*;
use lofty::probe::Probe;
use lofty::tag::items::Timestamp;

use super::guard::Goes;
use super::read::{TagsError, parse_options};
use super::write::{edit_fields, edit_id3v2, rewind};

/// The basic tags to write into a song: `None` leaves a field as it is.
#[derive(Debug, Clone, Default, PartialEq, Eq, uniffi::Record)]
pub struct BasicTags {
    /// The title.
    pub title: Option<String>,
    /// The artist.
    pub artist: Option<String>,
    /// The album.
    pub album: Option<String>,
    /// The year.
    pub year: Option<u16>,
    /// The track number.
    pub track_number: Option<u32>,
}

impl BasicTags {
    /// Whether there is nothing to write.
    #[must_use]
    pub const fn is_empty(&self) -> bool {
        self.title.is_none()
            && self.artist.is_none()
            && self.album.is_none()
            && self.year.is_none()
            && self.track_number.is_none()
    }
}

/// Writes the given fields into the file's own tag, each only where the file has no value.
///
/// # Errors
///
/// As `write_synced_lyrics_to`.
pub fn write_basic_tags_to<F: FileLike>(file: &mut F, tags: &BasicTags) -> Result<(), TagsError> {
    if tags.is_empty() {
        return Ok(());
    }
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
            Goes::Nothing,
            |tag, encoding, _| {
                fill_id3v2(tag, encoding, tags);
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
            |comments| {
                fill_vorbis(comments, tags);
                Ok(())
            },
            |ilst| {
                fill_ilst(ilst, tags);
                Ok(())
            },
        ),
        Some(other) => Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
}

/// Whether a text value is missing or blank.
fn blank(value: Option<&str>) -> bool {
    value.is_none_or(|text| text.trim().is_empty())
}

/// A track number field that holds no track: missing, blank or a leading 0 ("0", "0/12").
fn no_track(value: Option<&str>) -> bool {
    value.is_none_or(|text| {
        let number = text.trim().split('/').next().unwrap_or("").trim();
        number.is_empty() || number.parse::<u32>().is_ok_and(|n| n == 0)
    })
}

fn fill_id3v2(tag: &mut Id3v2Tag, encoding: TextEncoding, tags: &BasicTags) {
    let id = |name: &'static str| FrameId::Valid(Cow::Borrowed(name));
    let text = |tag: &Id3v2Tag, name: &'static str| tag.get_text(&id(name)).map(str::to_owned);
    let set = |tag: &mut Id3v2Tag, name: &'static str, value: String| {
        tag.insert(Frame::Text(TextInformationFrame::new(
            id(name),
            encoding,
            value,
        )));
    };
    for (name, value) in [
        ("TIT2", &tags.title),
        ("TPE1", &tags.artist),
        ("TALB", &tags.album),
    ] {
        if let Some(value) = value
            && blank(text(tag, name).as_deref())
        {
            set(tag, name, value.clone());
        }
    }
    // lofty reads a v2.3 `TYER` as `TDRC`; a `TDRC` that is not a date stays a text frame.
    if let Some(year) = tags.year
        && tag.get(&id("TDRC")).is_none()
        && tag.get(&id("TYER")).is_none()
    {
        // A timestamp frame, which lofty writes as `TYER` into a v2.3 tag; a text frame it drops.
        tag.insert(Frame::Timestamp(TimestampFrame::new(
            id("TDRC"),
            encoding,
            year_only(year),
        )));
    }
    if let Some(track) = tags.track_number
        && no_track(text(tag, "TRCK").as_deref())
    {
        let value = match tag.track_total() {
            Some(total) => format!("{track}/{total}"),
            None => track.to_string(),
        };
        set(tag, "TRCK", value);
    }
}

fn fill_vorbis(comments: &mut VorbisComments, tags: &BasicTags) {
    for (key, value) in [
        ("TITLE", &tags.title),
        ("ARTIST", &tags.artist),
        ("ALBUM", &tags.album),
    ] {
        if let Some(value) = value
            && blank(comments.get(key))
        {
            comments.insert(key.to_owned(), value.clone());
        }
    }
    if let Some(year) = tags.year
        && blank(comments.get("DATE"))
        && blank(comments.get("YEAR"))
    {
        comments.insert("DATE".to_owned(), year.to_string());
    }
    if let Some(track) = tags.track_number
        && no_track(comments.get("TRACKNUMBER"))
    {
        comments.insert("TRACKNUMBER".to_owned(), track.to_string());
    }
}

fn fill_ilst(ilst: &mut Ilst, tags: &BasicTags) {
    if let Some(title) = &tags.title
        && blank(ilst.title().as_deref())
    {
        ilst.set_title(title.clone());
    }
    if let Some(artist) = &tags.artist
        && blank(ilst.artist().as_deref())
    {
        ilst.set_artist(artist.clone());
    }
    if let Some(album) = &tags.album
        && blank(ilst.album().as_deref())
    {
        ilst.set_album(album.clone());
    }
    let day = ilst
        .get(&AtomIdent::Fourcc(*b"\xa9day"))
        .and_then(|atom| atom.data().next())
        .and_then(|data| match data {
            AtomData::UTF8(text) => Some(text.clone()),
            _ => None,
        });
    if let Some(year) = tags.year
        && blank(day.as_deref())
    {
        ilst.set_date(year_only(year));
    }
    if let Some(track) = tags.track_number
        && ilst.track().is_none_or(|n| n == 0)
    {
        ilst.set_track(track);
    }
}

const fn year_only(year: u16) -> Timestamp {
    Timestamp {
        year,
        month: None,
        day: None,
        hour: None,
        minute: None,
        second: None,
    }
}
