//! The tempo in BPM (SPEC-tempo, "Changes to shipped modules"): `TBPM` in `ID3v2`, `tmpo` in MP4,
//! the comment `BPM` in FLAC, Ogg Vorbis, Opus and Speex, always a whole number.

use std::borrow::Cow;

use lofty::file::FileType;
use lofty::id3::v2::{Frame, FrameId, TextInformationFrame};
use lofty::io::FileLike;
use lofty::mp4::{Atom, AtomData, AtomIdent, DataType, Mp4File};
use lofty::prelude::*;
use lofty::probe::Probe;

use super::details::read_song_details_from;
use super::guard::{Goes, read_raw_tag, walk};
use super::raw::{BPM_KEY, TMPO, is_bpm_atom};
use super::read::{TagsError, parse_options, probe};
use super::write::{
    check_first_tag_walks, edit_fields, edit_id3v2, read_id3v2, remove_comments, rewind,
};

/// Writes `bpm` into the format's own field in place of every value it has there, a decimal one
/// next to it included (`TXXX:BPM`, MP4's `----:com.apple.iTunes:BPM`, a `BPM` with decimals), so
/// that the tag does not say two things. Every other field, other tags and the audio stay.
///
/// # Errors
///
/// As `write_synced_lyrics_to`; `Unsupported` also for 0 and for a number above 32767, which
/// `tmpo` has no place for.
pub fn write_bpm_to<F: FileLike>(file: &mut F, bpm: u32) -> Result<(), TagsError> {
    let number = i16::try_from(bpm)
        .ok()
        .filter(|number| *number > 0)
        .ok_or_else(|| TagsError::Unsupported(format!("a tempo of {bpm} BPM")))?;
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
            Goes::Bpm,
            |tag, encoding, _| {
                tag.retain(|frame| !is_decimal(frame));
                // `insert` takes the place of every `TBPM` the tag has.
                tag.insert(Frame::Text(TextInformationFrame::new(
                    FrameId::Valid(Cow::Borrowed(TBPM)),
                    encoding,
                    number.to_string(),
                )));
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
            Goes::Bpm,
            |comments| {
                remove_comments(comments, BPM_KEY);
                comments.push(BPM_KEY.to_owned(), number.to_string());
                Ok(())
            },
            |ilst| {
                ilst.retain(|atom| !is_bpm_atom(atom.ident()));
                // Two bytes, as iTunes writes it; lofty's own integer would shrink to one.
                ilst.insert(Atom::new(
                    AtomIdent::Fourcc(TMPO),
                    AtomData::Unknown {
                        code: DataType::BeSignedInteger,
                        data: number.to_be_bytes().to_vec(),
                    },
                ));
                Ok(())
            },
        ),
        Some(other) => Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
}

/// Whether the job may write the song's tempo (SPEC-tempo 2): there is no value, or only 0 or a
/// range ("120-130"), which a whole number replaces. Any other text is a value, also where only the
/// write knows it (a `TXXX` named `bpm` in small letters, another program's MP4 item), and so is
/// anything in a second `ID3v2` tag: only the first is written, and the second's would still be read.
///
/// # Errors
///
/// As `read_song_details_from` and `write_synced_lyrics_to`.
pub fn bpm_is_open_in<F: FileLike>(file: &mut F) -> Result<bool, TagsError> {
    if read_song_details_from(file)?.bpm.is_some() {
        return Ok(false);
    }
    check_first_tag_walks(file)?;
    let tagged = probe(file)?;
    let kind = tagged.file_type();
    let known = tagged.tags().iter().any(|tag| {
        [ItemKey::IntegerBpm, ItemKey::Bpm]
            .into_iter()
            .any(|key| tag.get_strings(key).any(is_value))
    });
    rewind(file)?;
    let beside = match kind {
        FileType::Mpeg | FileType::Aac => {
            let decimal = read_id3v2(file, kind == FileType::Mpeg)?
                .into_iter()
                .any(|frame| {
                    matches!(&frame, Frame::UserText(text)
                        if is_decimal(&frame) && is_value(&text.content))
                });
            rewind(file)?;
            decimal || second_tag_has_bpm(file)
        }
        FileType::Mp4 => Mp4File::read_from(file, parse_options())
            .map_err(|e| TagsError::Unreadable(e.to_string()))?
            .ilst()
            .is_some_and(|ilst| {
                ilst.into_iter()
                    .filter(|atom| is_bpm_atom(atom.ident()))
                    .flat_map(Atom::data)
                    .any(|data| matches!(data, AtomData::UTF8(text) if is_value(text)))
            }),
        _ => false,
    };
    Ok(!known && !beside)
}

/// Whether an `ID3v2` tag right behind the first one has a `TBPM` (`TBP` in v2.2), or may have one
/// because it cannot be walked.
fn second_tag_has_bpm<F: FileLike>(file: &mut F) -> bool {
    let tags = std::iter::from_fn(|| read_raw_tag(file).ok().flatten());
    tags.skip(1).any(|tag| {
        walk(&tag).map_or(true, |frames| {
            frames.iter().any(|f| f.id == TBPM || f.id == "TBP")
        })
    })
}

/// Whether a field's text is a value: neither blank nor 0 nor a range.
fn is_value(text: &str) -> bool {
    let text = text.trim();
    !text.is_empty()
        && !text.parse::<f64>().is_ok_and(|number| number.abs() < 0.5)
        && !is_range(text)
}

/// Whether `text` is two tempos with a dash between them, "BPM" behind them or not.
fn is_range(text: &str) -> bool {
    let lower = text.to_lowercase();
    let numbers = lower.strip_suffix("bpm").unwrap_or(&lower);
    let tempo = |part: &str| part.trim().parse::<f64>().is_ok_and(|number| number >= 0.5);
    numbers
        .split_once(['-', '–', '—'])
        .is_some_and(|(from, to)| tempo(from) && tempo(to))
}

/// `ID3v2`'s frame for the tempo.
const TBPM: &str = "TBPM";

/// Whether `frame` holds a tempo beside `TBPM`: a `TXXX` named `BPM`, in any case.
fn is_decimal(frame: &Frame<'_>) -> bool {
    matches!(frame, Frame::UserText(text) if text.description.eq_ignore_ascii_case(BPM_KEY))
}
