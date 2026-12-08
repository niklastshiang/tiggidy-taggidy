//! Lyrics without times, replaced where they stand (SPEC-lyrics-cleanup 13): the field, its language
//! and its description stay, only the text is another.

use lofty::TextEncoding;
use lofty::file::FileType;
use lofty::id3::v2::{Frame, Id3v2Tag, UnsynchronizedTextFrame};
use lofty::io::FileLike;
use lofty::mp4::{Atom, AtomData, AtomIdent, Ilst};
use lofty::ogg::tag::VorbisComments;
use lofty::probe::Probe;

use super::guard::Goes;
use super::raw::{LYR, LYRICS_KEY};
use super::read::{TagsError, parse_options, read_tags_from};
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
    let file_type = Probe::new(&mut *file)
        .options(parse_options())
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .file_type();
    rewind(file)?;
    match file_type {
        Some(kind @ (FileType::Mpeg | FileType::Aac)) => {
            let old = plain_of(file)?;
            edit_id3v2(
                file,
                kind == FileType::Mpeg,
                Goes::Nothing,
                |tag, encoding, _| in_id3v2(tag, encoding, &old, text),
            )
        }
        Some(
            kind @ (FileType::Flac
            | FileType::Vorbis
            | FileType::Opus
            | FileType::Speex
            | FileType::Mp4),
        ) => {
            let old = plain_of(file)?;
            edit_fields(
                file,
                kind,
                Goes::Nothing,
                |comments| in_comments(comments, &old, text),
                |ilst| in_ilst(ilst, &old, text),
            )
        }
        Some(other) => Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
}

/// The song's plain lyrics; the file is at its start again afterwards.
fn plain_of<F: FileLike>(file: &mut F) -> Result<String, TagsError> {
    let plain = read_tags_from(file)?.lyrics.plain;
    rewind(file)?;
    plain.ok_or(TagsError::NothingToWrite)
}

/// `Ok` when a field held the old text.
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
    old: &str,
    new: &str,
) -> Result<(), TagsError> {
    let is_lyrics = |frame: &Frame<'_>| matches!(frame, Frame::UnsynchronizedText(_));
    // All of them are put back, so that they keep their order: the first is the one that is read.
    let frames: Vec<Frame<'static>> = tag.iter().filter(|f| is_lyrics(f)).cloned().collect();
    tag.retain(|frame| !is_lyrics(frame));
    let mut any = false;
    for frame in frames {
        match frame {
            Frame::UnsynchronizedText(lyrics) if lyrics.content == old => {
                any = true;
                tag.insert(Frame::UnsynchronizedText(UnsynchronizedTextFrame::new(
                    encoding,
                    lyrics.language,
                    lyrics.description.to_string(),
                    new.to_owned(),
                )));
            }
            other => drop(tag.insert(other)),
        }
    }
    found(any)
}

fn in_comments(comments: &mut VorbisComments, old: &str, new: &str) -> Result<(), TagsError> {
    let mut any = false;
    for key in [LYRICS_KEY, UNSYNCED_KEY] {
        let values: Vec<String> = comments.get_all(key).map(str::to_owned).collect();
        if !values.iter().any(|value| value == old) {
            continue;
        }
        any = true;
        comments.remove(key).for_each(drop);
        for value in values {
            let value = if value == old { new.to_owned() } else { value };
            comments.push(key.to_owned(), value);
        }
    }
    found(any)
}

fn in_ilst(ilst: &mut Ilst, old: &str, new: &str) -> Result<(), TagsError> {
    let ident = AtomIdent::Fourcc(LYR);
    let mut any = false;
    let values: Vec<AtomData> = (&*ilst)
        .into_iter()
        .filter(|atom| *atom.ident() == ident)
        .flat_map(Atom::data)
        .map(|data| match data {
            AtomData::UTF8(text) | AtomData::UTF16(text) if text == old => {
                any = true;
                AtomData::UTF8(new.to_owned())
            }
            other => other.clone(),
        })
        .collect();
    if let Some(atom) = Atom::from_collection(ident.clone(), values) {
        // `retain` keeps the order of the other atoms.
        ilst.retain(|atom| *atom.ident() != ident);
        ilst.insert(atom);
    }
    found(any)
}
