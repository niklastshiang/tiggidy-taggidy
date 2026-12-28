//! The song's loudness as `ReplayGain` (SPEC-more-tags 7 and 8): `REPLAYGAIN_TRACK_GAIN` and
//! `REPLAYGAIN_TRACK_PEAK` as `TXXX` frames, Vorbis comments or freeform MP4 items.

use std::io::{Read, Seek, SeekFrom};

use lofty::config::ParseOptions;
use lofty::file::{FileType, TaggedFile, TaggedFileExt};
use lofty::id3::v2::{ExtendedTextFrame, Frame};
use lofty::io::FileLike;
use lofty::mp4::{Atom, AtomData, AtomIdent};
use lofty::ogg::OpusFile;
use lofty::prelude::*;

use super::basic::kind_of;
use super::details::read_song_details_from;
use super::guard::Goes;
use super::raw::{GAIN_KEY, PEAK_KEY, is_loudness_atom, is_loudness_key};
use super::read::{TagsError, probe};
use super::write::{check_first_tag_walks, edit_fields, edit_id3v2, remove_comments, rewind};

/// What turns a song to the loudness of all others, in whole numbers so that what is read back can
/// be compared.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct TrackGain {
    /// The gain in hundredths of a decibel.
    pub gain: i32,
    /// The highest sample in millionths of full scale.
    pub peak: u32,
}

/// The largest gain that is taken for one, in hundredths of a decibel.
const MAX_GAIN: i32 = 10_000;

/// The gain field of an Opus file (RFC 7845): 1/256 dB, for a loudness of -23 LUFS.
const R128_KEY: &str = "R128_TRACK_GAIN";

/// What brings a gain for -23 LUFS to one for -18 LUFS, in hundredths of a decibel.
const R128_TO_REPLAY_GAIN: i32 = 500;

/// The company freeform MP4 items are named under.
const MEAN: &str = "com.apple.iTunes";

/// `hundredths` as the field spells it: `-6.52 dB`.
fn gain_text(hundredths: i32) -> String {
    let sign = if hundredths < 0 { "-" } else { "" };
    let size = hundredths.unsigned_abs();
    format!("{sign}{}.{:02} dB", size / 100, size % 100)
}

/// `millionths` as the field spells it: `0.988553`.
fn peak_text(millionths: u32) -> String {
    format!("{}.{:06}", millionths / 1_000_000, millionths % 1_000_000)
}

/// The gain a field's text says, in hundredths of a decibel; `None` when it is no gain.
fn gain_of(text: &str) -> Option<i32> {
    let lower = text.trim().to_ascii_lowercase();
    let number: f64 = lower
        .strip_suffix("db")
        .unwrap_or(&lower)
        .trim()
        .parse()
        .ok()?;
    // Through text: the parse checks the range, without a lossy cast.
    format!("{:.0}", (number * 100.0).round())
        .parse::<i32>()
        .ok()
        .filter(|gain| gain.abs() <= MAX_GAIN)
}

/// The gain `R128_TRACK_GAIN` says, as a `ReplayGain`.
fn gain_of_r128(text: &str) -> Option<i32> {
    let steps = i32::from(text.trim().parse::<i16>().ok()?);
    Some(steps * 100 / 256 + R128_TO_REPLAY_GAIN)
}

/// The track gain of the first tag that has one; for an Opus file also its own field.
pub(super) fn track_gain_of<R: Read + Seek>(reader: &mut R, file: &TaggedFile) -> Option<i32> {
    let written = file
        .primary_tag()
        .into_iter()
        .chain(file.tags())
        .find_map(|tag| {
            tag.get_string(ItemKey::ReplayGainTrackGain)
                .and_then(gain_of)
        });
    if written.is_some() || file.file_type() != FileType::Opus {
        return written;
    }
    // The generic tag has no place for this field, so the comments are read themselves.
    reader.seek(SeekFrom::Start(0)).ok()?;
    let opus = OpusFile::read_from(reader, ParseOptions::new()).ok()?;
    opus.vorbis_comments()
        .items()
        .find(|(name, _)| name.eq_ignore_ascii_case(R128_KEY))
        .and_then(|(_, value)| gain_of_r128(value))
}

/// Whether the job may write the song's loudness (SPEC-more-tags 8): no tag has a text for its track
/// gain, not even one that is no number.
///
/// # Errors
///
/// As `read_song_details_from`; `Unsupported` for an `ID3v2` tag the write would refuse.
pub fn track_gain_is_open_in<F: FileLike>(file: &mut F) -> Result<bool, TagsError> {
    if read_song_details_from(file)?.track_gain.is_some() {
        return Ok(false);
    }
    check_first_tag_walks(file)?;
    let tagged = probe(file)?;
    rewind(file)?;
    Ok(!tagged.tags().iter().any(|tag| {
        tag.get_strings(ItemKey::ReplayGainTrackGain)
            .any(|text| !text.trim().is_empty())
    }))
}

/// Writes the track gain and peak in place of those the format's own tag has. Every other field, the
/// album gain among them, other tags and the audio stay.
///
/// # Errors
///
/// As `write_synced_lyrics_to`; `Unsupported` also for a gain beyond 100 dB.
pub fn write_track_gain_to<F: FileLike>(file: &mut F, gain: TrackGain) -> Result<(), TagsError> {
    if gain.gain.abs() > MAX_GAIN {
        return Err(TagsError::Unsupported(gain_text(gain.gain)));
    }
    let fields = [
        (GAIN_KEY, gain_text(gain.gain)),
        (PEAK_KEY, peak_text(gain.peak)),
    ];
    match kind_of(file)? {
        Some(kind @ (FileType::Mpeg | FileType::Aac)) => edit_id3v2(
            file,
            kind == FileType::Mpeg,
            Goes::Loudness,
            |tag, encoding, _| {
                tag.retain(|frame| {
                    !matches!(frame, Frame::UserText(text) if is_loudness_key(&text.description))
                });
                for (key, value) in fields {
                    tag.insert(Frame::UserText(ExtendedTextFrame::new(
                        encoding,
                        key.to_owned(),
                        value,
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
        ) => edit_fields(
            file,
            kind,
            Goes::Loudness,
            |comments| {
                for (key, value) in &fields {
                    remove_comments(comments, key);
                    comments.push((*key).to_owned(), value.clone());
                }
                Ok(())
            },
            |ilst| {
                ilst.retain(|atom| !is_loudness_atom(atom.ident()));
                for (key, value) in &fields {
                    // Small letters, as other programs write it and `lofty` reads it.
                    ilst.insert(Atom::new(
                        AtomIdent::Freeform {
                            mean: MEAN.into(),
                            name: key.to_ascii_lowercase().into(),
                        },
                        AtomData::UTF8(value.clone()),
                    ));
                }
                Ok(())
            },
        ),
        Some(other) => Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_gain_is_spelt_with_two_decimals_and_reads_back() {
        for (gain, text) in [
            (-652, "-6.52 dB"),
            (-5, "-0.05 dB"),
            (0, "0.00 dB"),
            (120, "1.20 dB"),
        ] {
            assert_eq!(gain_text(gain), text);
            assert_eq!(gain_of(text), Some(gain));
        }
        assert_eq!(peak_text(988_553), "0.988553");
        assert_eq!(peak_text(1_000_001), "1.000001");
    }

    #[test]
    fn other_spellings_are_read_and_other_texts_are_none() {
        for (text, gain) in [
            ("+3.1 DB", Some(310)),
            (" -7.125dB ", Some(-713)),
            ("-8", Some(-800)),
            ("100 dB", Some(10_000)),
            ("100.01 dB", None),
            ("loud", None),
            ("", None),
            ("NaN", None),
            ("inf dB", None),
        ] {
            assert_eq!(gain_of(text), gain, "{text:?}");
        }
    }

    #[test]
    fn an_opus_gain_counts_from_another_loudness() {
        assert_eq!(gain_of_r128("0"), Some(500));
        assert_eq!(gain_of_r128("-2560"), Some(-500));
        assert_eq!(gain_of_r128("40000"), None);
        assert_eq!(gain_of_r128("-6.5 dB"), None);
    }
}
