//! The owner's own lyrics (SPEC-own-lyrics 10): they come in place of every lyrics text the song
//! has, whatever program wrote it, so that the file says them and nothing else.

use lofty::file::FileType;
use lofty::id3::v2::{Frame, UnsynchronizedTextFrame};
use lofty::io::FileLike;
use lofty::mp4::{Atom, AtomData, AtomIdent};
use lofty::probe::Probe;

use super::TimedLine;
use super::guard::Goes;
use super::lrc::{format_lrc, parse_lrc};
use super::raw::{LYR, LYRICS_KEY, UNSYNCED_KEY};
use super::read::{TagsError, parse_options};
use super::write::{LANGUAGE, edit_fields, edit_id3v2, remove_comments, rewind, sylt_frame};

/// Gives the song `lines` as its only lyrics: as `write_synced_lyrics_to`, and every other lyrics
/// text goes (each `USLT` and `SYLT`, `LYRICS`, `UNSYNCEDLYRICS`, `©lyr`). Every other field and the
/// audio stay.
///
/// # Errors
///
/// As `write_synced_lyrics_to`. Nothing is written when an error is returned.
pub fn write_own_synced_lyrics_to<F: FileLike>(
    file: &mut F,
    lines: &[TimedLine],
) -> Result<(), TagsError> {
    let mut timed: Vec<(u32, String)> = lines
        .iter()
        .filter_map(|line| Some((line.start_ms?, line.text.clone())))
        .collect();
    if timed.is_empty() {
        return Err(TagsError::NothingToWrite);
    }
    timed.sort_by_key(|&(start, _)| start);
    write(file, &format_lrc(lines), timed)
}

/// Gives the song `text`, which has no times, as its only lyrics, in the fields
/// `write_own_synced_lyrics_to` names.
///
/// # Errors
///
/// As `write_own_synced_lyrics_to`; `NothingToWrite` for a blank `text` and for one that would be
/// read as synced lyrics.
pub fn write_own_plain_lyrics_to<F: FileLike>(file: &mut F, text: &str) -> Result<(), TagsError> {
    if text.trim().is_empty() || parse_lrc(text).is_some() {
        return Err(TagsError::NothingToWrite);
    }
    write(file, text, Vec::new())
}

/// Writes `text` into the lyrics field, and `timed` (when there are any) as the `SYLT` of an MP3.
fn write<F: FileLike>(
    file: &mut F,
    text: &str,
    timed: Vec<(u32, String)>,
) -> Result<(), TagsError> {
    let file_type = Probe::new(&mut *file)
        .options(parse_options())
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .file_type();
    rewind(file)?;
    match file_type {
        Some(kind @ (FileType::Mpeg | FileType::Aac)) => {
            let mp3 = kind == FileType::Mpeg;
            edit_id3v2(file, mp3, Goes::Lyrics, |tag, encoding, options| {
                tag.retain(|frame| match frame {
                    Frame::UnsynchronizedText(_) => false,
                    Frame::Binary(binary) => binary.id().as_str() != "SYLT",
                    _ => true,
                });
                tag.insert(Frame::UnsynchronizedText(UnsynchronizedTextFrame::new(
                    encoding,
                    LANGUAGE,
                    String::new(),
                    text.to_owned(),
                )));
                if mp3 && !timed.is_empty() {
                    tag.insert(sylt_frame(timed, encoding, options)?);
                }
                Ok(())
            })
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
            Goes::Lyrics,
            |comments| {
                remove_comments(comments, LYRICS_KEY);
                remove_comments(comments, UNSYNCED_KEY);
                comments.push(LYRICS_KEY.to_owned(), text.to_owned());
                Ok(())
            },
            |ilst| {
                // `retain` keeps the order of the other atoms.
                ilst.retain(|atom| *atom.ident() != AtomIdent::Fourcc(LYR));
                ilst.insert(Atom::new(
                    AtomIdent::Fourcc(LYR),
                    AtomData::UTF8(text.to_owned()),
                ));
                Ok(())
            },
        ),
        Some(other) => Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
}
