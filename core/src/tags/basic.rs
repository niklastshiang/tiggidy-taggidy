//! Writing the basic tags `identify` found: title, artist, album, year, track number and, since
//! release 10 (SPEC-more-tags), album artist and disc number, each only where the file has no value
//! (SPEC-identify rule 6, its `tags` delta).

use std::borrow::Cow;

use lofty::TextEncoding;
use lofty::file::FileType;
use lofty::flac::FlacFile;
use lofty::id3::v2::{Frame, FrameId, Id3v2Tag, TextInformationFrame, TimestampFrame};
use lofty::io::FileLike;
use lofty::mp4::{Atom, AtomData, AtomIdent, Ilst, Mp4File};
use lofty::ogg::tag::VorbisComments;
use lofty::ogg::{OpusFile, SpeexFile, VorbisFile};
use lofty::prelude::*;
use lofty::probe::Probe;
use lofty::tag::items::Timestamp;

use super::bar::BarItem;
use super::details::no_year;
use super::guard::{self, Goes};
use super::id3v1;
use super::names::set_comment;
use super::read::{TagsError, parse_options};
use super::write::{edit_fields, edit_id3v2, read_id3v2, rewind};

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
    /// The album's artist.
    #[uniffi(default = None)]
    pub album_artist: Option<String>,
    /// The number of the disc the song is on.
    #[uniffi(default = None)]
    pub disc_number: Option<u32>,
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
            && self.album_artist.is_none()
            && self.disc_number.is_none()
    }

    /// The fields that are among `items`; the others are left out.
    fn only(&self, items: &[BarItem]) -> Self {
        let has = |item| items.contains(&item);
        Self {
            title: self.title.clone().filter(|_| has(BarItem::Title)),
            artist: self.artist.clone().filter(|_| has(BarItem::Artist)),
            album: self.album.clone().filter(|_| has(BarItem::Album)),
            year: self.year.filter(|_| has(BarItem::Year)),
            track_number: self.track_number.filter(|_| has(BarItem::TrackNumber)),
            album_artist: self
                .album_artist
                .clone()
                .filter(|_| has(BarItem::AlbumArtist)),
            disc_number: self.disc_number.filter(|_| has(BarItem::DiscNumber)),
        }
    }
}

/// The basic fields the file has no value in: what [`write_basic_tags_to`] fills. A value that is
/// no number or no date (a record's "A1", "02.05.1999") is a value all the same. A kind of file
/// whose tags this module does not write has none.
///
/// # Errors
///
/// As `write_synced_lyrics_to`.
pub fn empty_basic_fields_of<F: FileLike>(file: &mut F) -> Result<Vec<BarItem>, TagsError> {
    let kind = kind_of(file)?.ok_or_else(|| TagsError::Unreadable("unknown file type".into()))?;
    empty_fields(file, kind)
}

/// The kind of the file, read from its start; the file is back at its start.
pub(super) fn kind_of<F: FileLike>(file: &mut F) -> Result<Option<FileType>, TagsError> {
    rewind(file)?;
    let kind = Probe::new(&mut *file)
        .options(parse_options())
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .file_type();
    rewind(file)?;
    Ok(kind)
}

fn empty_fields<F: FileLike>(file: &mut F, kind: FileType) -> Result<Vec<BarItem>, TagsError> {
    let options = parse_options().implicit_conversions(false);
    let unreadable = |e: lofty::error::FileParseError| TagsError::Unreadable(e.to_string());
    let comments = match kind {
        FileType::Mpeg | FileType::Aac => {
            let raw = guard::read_raw_tag(file)?;
            rewind(file)?;
            let dated = raw.as_deref().map_or(Ok(false), has_date)?;
            let tag = read_id3v2(file, kind == FileType::Mpeg)?;
            let mut empty = empty_id3v2(&tag, dated);
            if kind == FileType::Mpeg {
                // The reader falls back on the `ID3v1` tag: what it holds is a value.
                let held = id3v1::held(file)?;
                rewind(file)?;
                empty.retain(|item| !held.contains(item));
            }
            return Ok(empty);
        }
        FileType::Mp4 => {
            let parsed = Mp4File::read_from(file, options).map_err(unreadable)?;
            return Ok(empty_ilst(&parsed.ilst().cloned().unwrap_or_default()));
        }
        FileType::Flac => FlacFile::read_from(file, options)
            .map_err(unreadable)?
            .vorbis_comments()
            .cloned()
            .unwrap_or_default(),
        FileType::Vorbis => VorbisFile::read_from(file, options)
            .map_err(unreadable)?
            .vorbis_comments()
            .clone(),
        FileType::Opus => OpusFile::read_from(file, options)
            .map_err(unreadable)?
            .vorbis_comments()
            .clone(),
        FileType::Speex => SpeexFile::read_from(file, options)
            .map_err(unreadable)?
            .vorbis_comments()
            .clone(),
        _ => return Ok(Vec::new()),
    };
    Ok(empty_vorbis(&comments))
}

/// The items whose field is empty, from one answer per field, in the order of `BasicTags`.
fn items(empty: [bool; 7]) -> Vec<BarItem> {
    const FIELDS: [BarItem; 7] = [
        BarItem::Title,
        BarItem::Artist,
        BarItem::Album,
        BarItem::Year,
        BarItem::TrackNumber,
        BarItem::AlbumArtist,
        BarItem::DiscNumber,
    ];
    FIELDS
        .into_iter()
        .zip(empty)
        .filter_map(|(item, empty)| empty.then_some(item))
        .collect()
}

/// Whether the raw `ID3v2` tag has a date frame with a value. `lofty` drops a v2.3 `TYER` it
/// cannot read as a year, so the tag it gives does not tell. In a v2.4 tag an empty frame counts
/// too: the write keeps it, and a second one next to it would not be read.
fn has_date(raw: &[u8]) -> Result<bool, TagsError> {
    let v24 = raw.get(3) == Some(&4);
    Ok(guard::walk(raw)?.iter().any(|frame| {
        let date = matches!(frame.id.as_str(), "TYER" | "TDRC" | "TYE");
        let text = frame.body.get(1..).unwrap_or_default();
        let kept: Vec<u8> = text
            .iter()
            .copied()
            .filter(|byte| !matches!(byte, 0 | b' ' | 0xFE | 0xFF))
            .collect();
        // A blank frame of a v2.4 tag counts (the write keeps it); a year of 0 is no year.
        date && if kept.is_empty() {
            v24
        } else {
            !no_year(&String::from_utf8_lossy(&kept))
        }
    }))
}

/// Writes the given fields into the file's own tag, each only where the file has no value.
///
/// # Errors
///
/// As `write_synced_lyrics_to`.
pub fn write_basic_tags_to<F: FileLike>(file: &mut F, tags: &BasicTags) -> Result<(), TagsError> {
    write_basic(file, tags, false)
}

/// The fields `replace_basic_tags_to` may replace.
const REPLACEABLE: [BarItem; 3] = [BarItem::Album, BarItem::Year, BarItem::TrackNumber];

fn write_basic<F: FileLike>(
    file: &mut F,
    tags: &BasicTags,
    replacing: bool,
) -> Result<(), TagsError> {
    if tags.is_empty() {
        return Ok(());
    }
    let file_type = kind_of(file)?;
    let empty = if replacing {
        REPLACEABLE.to_vec()
    } else {
        file_type.map_or_else(|| Ok(Vec::new()), |kind| empty_fields(file, kind))?
    };
    rewind(file)?;
    let tags = &tags.only(&empty);
    match file_type {
        // Every field given has a value: the file stays as it is.
        Some(
            FileType::Mpeg
            | FileType::Aac
            | FileType::Flac
            | FileType::Vorbis
            | FileType::Opus
            | FileType::Speex
            | FileType::Mp4,
        ) if tags.is_empty() => Ok(()),
        Some(kind @ (FileType::Mpeg | FileType::Aac)) => {
            edit_id3v2(
                file,
                kind == FileType::Mpeg,
                Goes::Nothing,
                |tag, encoding, _| {
                    fill_id3v2(tag, encoding, tags);
                    Ok(())
                },
            )?;
            if kind == FileType::Mpeg {
                id3v1::follow(file, tags)?;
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
            Goes::Nothing,
            |comments| {
                if replacing {
                    replace_vorbis(comments, tags);
                } else {
                    fill_vorbis(comments, tags);
                }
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

/// Writes the album, year and track number given in place of the file's own, each where it stands
/// (SPEC-suggestions 8: what the owner accepted of a difference). A track total stays. The title
/// and the artist are replaced by `write_names_to`, never here. The tags' guard refuses a file
/// whose field has several values, which one value would replace.
///
/// # Errors
///
/// As `write_basic_tags_to`; `Unsupported` when a title, an artist, an album artist or a disc
/// number is given.
pub fn replace_basic_tags_to<F: FileLike>(file: &mut F, tags: &BasicTags) -> Result<(), TagsError> {
    if tags.title.is_some() || tags.artist.is_some() {
        return Err(TagsError::Unsupported(
            "the title and the artist are replaced by write_names".to_owned(),
        ));
    }
    if tags.album_artist.is_some() || tags.disc_number.is_some() {
        return Err(TagsError::Unsupported(
            "the album artist and the disc number are only filled".to_owned(),
        ));
    }
    write_basic(file, tags, true)
}

/// Whether a text value is missing or blank.
fn blank(value: Option<&str>) -> bool {
    value.is_none_or(|text| text.trim().is_empty())
}

/// A date field that holds no year: missing, blank or zeros ([`no_year`]).
fn no_year_field(value: Option<&str>) -> bool {
    value.is_none_or(no_year)
}

/// A track number field that holds no track: missing, blank or a leading 0 ("0", "0/12").
fn no_track(value: Option<&str>) -> bool {
    value.is_none_or(|text| {
        let number = text.trim().split('/').next().unwrap_or("").trim();
        number.is_empty() || number.parse::<u32>().is_ok_and(|n| n == 0)
    })
}

fn id3_text(tag: &Id3v2Tag, name: &'static str) -> Option<String> {
    tag.get_text(&FrameId::Valid(Cow::Borrowed(name)))
        .map(str::to_owned)
}

fn empty_id3v2(tag: &Id3v2Tag, dated: bool) -> Vec<BarItem> {
    let none = |name| blank(id3_text(tag, name).as_deref());
    // A `TXXX` under a name other programs give the field: `lofty` reads it as the field.
    let beside = |names: &[&str]| {
        tag.into_iter().any(|frame| {
            matches!(frame, Frame::UserText(text)
                if names.iter().any(|name| text.description.eq_ignore_ascii_case(name))
                    && !blank(Some(&text.content)))
        })
    };
    items([
        none("TIT2"),
        none("TPE1"),
        none("TALB"),
        !dated,
        no_track(id3_text(tag, "TRCK").as_deref()),
        none("TPE2") && !beside(&["ALBUMARTIST", "ALBUM ARTIST"]),
        no_track(id3_text(tag, "TPOS").as_deref()),
    ])
}

fn empty_vorbis(comments: &VorbisComments) -> Vec<BarItem> {
    items([
        blank(comments.get("TITLE")),
        blank(comments.get("ARTIST")),
        blank(comments.get("ALBUM")),
        no_year_field(comments.get("DATE")) && no_year_field(comments.get("YEAR")),
        no_track(comments.get("TRACKNUMBER")),
        blank(comments.get("ALBUMARTIST")) && blank(comments.get("ALBUM ARTIST")),
        no_track(comments.get("DISCNUMBER")) && no_track(comments.get("DISC")),
    ])
}

/// The MP4 atom of the album's artist.
const AART: [u8; 4] = *b"aART";

/// The first value of the atom `name`, when it is a text.
fn ilst_text(ilst: &Ilst, name: [u8; 4]) -> Option<String> {
    ilst.get(&AtomIdent::Fourcc(name))
        .and_then(|atom| atom.data().next())
        .and_then(|data| match data {
            AtomData::UTF8(text) => Some(text.clone()),
            _ => None,
        })
}

fn empty_ilst(ilst: &Ilst) -> Vec<BarItem> {
    let day = ilst_text(ilst, *b"\xa9day");
    items([
        blank(ilst.title().as_deref()),
        blank(ilst.artist().as_deref()),
        blank(ilst.album().as_deref()),
        no_year_field(day.as_deref()),
        ilst.track().is_none_or(|n| n == 0),
        blank(ilst_text(ilst, AART).as_deref()),
        ilst.disk().is_none_or(|n| n == 0),
    ])
}

/// Sets the fields given, all of them empty in `tag`.
fn fill_id3v2(tag: &mut Id3v2Tag, encoding: TextEncoding, tags: &BasicTags) {
    let id = |name: &'static str| FrameId::Valid(Cow::Borrowed(name));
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
        ("TPE2", &tags.album_artist),
    ] {
        if let Some(value) = value {
            set(tag, name, value.clone());
        }
    }
    if let Some(year) = tags.year {
        // The year goes where the file keeps it: a v2.3 tag may hold it as `TYER` (with `TDAT` and
        // `TIME`), which a new `TDRC` would not replace.
        for old in ["TDRC", "TYER", "TDAT", "TIME"] {
            tag.remove(&id(old)).for_each(drop);
        }
        // A timestamp frame, which lofty writes as `TYER` into a v2.3 tag; a text frame it drops.
        tag.insert(Frame::Timestamp(TimestampFrame::new(
            id("TDRC"),
            encoding,
            year_only(year),
        )));
    }
    if let Some(track) = tags.track_number {
        let value = match tag.track_total() {
            Some(total) => format!("{track}/{total}"),
            None => track.to_string(),
        };
        set(tag, "TRCK", value);
    }
    if let Some(disc) = tags.disc_number {
        let value = match tag.disk_total() {
            Some(total) => format!("{disc}/{total}"),
            None => disc.to_string(),
        };
        set(tag, "TPOS", value);
    }
}

/// Sets the fields given, all of them empty in `comments`.
fn fill_vorbis(comments: &mut VorbisComments, tags: &BasicTags) {
    for (key, value) in [
        ("TITLE", tags.title.clone()),
        ("ARTIST", tags.artist.clone()),
        ("ALBUM", tags.album.clone()),
        ("TRACKNUMBER", tags.track_number.map(|n| n.to_string())),
        ("ALBUMARTIST", tags.album_artist.clone()),
        ("DISCNUMBER", tags.disc_number.map(|n| n.to_string())),
    ] {
        if let Some(value) = value {
            comments.insert(key.to_owned(), value);
        }
    }
    if let Some(year) = tags.year {
        // Under the key the file keeps it: a `YEAR` of 0 beside a new `DATE` would stay a year of 0.
        set_year(comments, year);
    }
}

/// Puts `year` under `DATE` and `YEAR` as far as the file has them, else under `DATE`.
fn set_year(comments: &mut VorbisComments, year: u16) {
    let has = |comments: &VorbisComments, key: &str| {
        comments
            .items()
            .any(|(name, _)| name.eq_ignore_ascii_case(key))
    };
    let keys: Vec<&str> = ["DATE", "YEAR"]
        .into_iter()
        .filter(|key| has(comments, key))
        .collect();
    for key in if keys.is_empty() { vec!["DATE"] } else { keys } {
        set_comment(comments, key, Some(&year.to_string()));
    }
}

/// Puts the fields given in the place of the ones `comments` has, each under the key it has, in
/// whatever case (the year under both `DATE` and `YEAR` when it has both, else `DATE`); a track total
/// after a slash stays.
fn replace_vorbis(comments: &mut VorbisComments, tags: &BasicTags) {
    if let Some(album) = &tags.album {
        set_comment(comments, "ALBUM", Some(album));
    }
    if let Some(year) = tags.year {
        set_year(comments, year);
    }
    if let Some(track) = tags.track_number {
        let total = comments
            .items()
            .find(|(name, _)| name.eq_ignore_ascii_case("TRACKNUMBER"))
            .and_then(|(_, value)| {
                value
                    .split_once('/')
                    .map(|(_, total)| total.trim().to_owned())
            });
        let value = total.map_or_else(|| track.to_string(), |total| format!("{track}/{total}"));
        set_comment(comments, "TRACKNUMBER", Some(&value));
    }
}

/// Sets the fields given, all of them empty in `ilst`.
fn fill_ilst(ilst: &mut Ilst, tags: &BasicTags) {
    if let Some(title) = &tags.title {
        ilst.set_title(title.clone());
    }
    if let Some(artist) = &tags.artist {
        ilst.set_artist(artist.clone());
    }
    if let Some(album) = &tags.album {
        ilst.set_album(album.clone());
    }
    if let Some(year) = tags.year {
        ilst.set_date(year_only(year));
    }
    if let Some(track) = tags.track_number {
        ilst.set_track(track);
    }
    if let Some(artist) = &tags.album_artist {
        ilst.retain(|atom| *atom.ident() != AtomIdent::Fourcc(AART));
        ilst.insert(Atom::new(
            AtomIdent::Fourcc(AART),
            AtomData::UTF8(artist.clone()),
        ));
    }
    if let Some(disc) = tags.disc_number {
        ilst.set_disk(disc);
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
