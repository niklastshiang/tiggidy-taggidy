//! A song's tempo (SPEC-tempo): measured with `taktus` over the whole song, the method the spike
//! chose (`spikes/tempo/RESULTS.md`), and compared with the value a file has.

use std::fmt;
use std::io::{Read, Seek};

use taktus::{Ear, tempo_of};

use crate::audio::{AudioError, decode_to};
use crate::tags::fd::duplicate;

/// A measurement outside this range, in BPM, counts as none (rule 2).
const COUNTS: std::ops::RangeInclusive<f64> = 40.0..=250.0;

/// How far a file's value may be from the measurement to fit it (rule 4).
const TOLERANCE: f64 = 0.04;

/// Why a song's tempo could not be measured. Trying again gives the same until the file changes.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
pub enum TempoError {
    /// A format the core does not decode, Opus among them.
    Unsupported(String),
    /// A file that is damaged or is no audio.
    Damaged(String),
}

impl fmt::Display for TempoError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Unsupported(what) => write!(f, "cannot be measured: {what}"),
            Self::Damaged(why) => write!(f, "cannot be read: {why}"),
        }
    }
}

impl std::error::Error for TempoError {}

impl From<AudioError> for TempoError {
    fn from(error: AudioError) -> Self {
        match error {
            AudioError::Unsupported(what) => Self::Unsupported(what),
            other => Self::Damaged(other.to_string()),
        }
    }
}

/// The tempo of the song in `reader` in BPM; `None` for one without a beat that can be found.
/// The song is heard while it is decoded, so a long one needs no more memory than a short one.
///
/// # Errors
///
/// `Unsupported` for a format without a decoder, `Damaged` when nothing can be decoded.
pub fn measure_tempo_of<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
) -> Result<Option<f64>, TempoError> {
    let mut ear = None;
    let mut onsets = Vec::new();
    decode_to(reader, hint, |samples, rate, channels| {
        let ear = ear.get_or_insert_with(|| Ear::new(rate));
        for frame in samples.chunks_exact(usize::from(channels)) {
            let mono = frame.iter().sum::<f32>() / f32::from(channels);
            onsets.extend(ear.hear(mono));
        }
    })?;
    Ok(tempo_of(&onsets)
        .map(|beat| beat.bpm())
        .filter(|bpm| counts(*bpm)))
}

/// Whether a measurement counts (rule 2).
fn counts(bpm: f64) -> bool {
    COUNTS.contains(&bpm)
}

/// The tempo of the song open as `fd`, as [`measure_tempo_of`] measures it.
///
/// # Errors
///
/// As [`measure_tempo_of`]; `Damaged` also when the descriptor cannot be used.
#[uniffi::export]
pub fn measure_tempo(fd: i32) -> Result<Option<f64>, TempoError> {
    let file = duplicate(fd).map_err(|error| TempoError::Damaged(error.to_string()))?;
    measure_tempo_of(file, None)
}

/// Whether the value a file has fits the measurement (rule 4): it is within 4 % of it, of half of
/// it or of double of it.
#[uniffi::export]
#[must_use]
pub fn tempo_fits(file_bpm: u32, measured: f64) -> bool {
    [1.0, 0.5, 2.0].into_iter().any(|times| {
        let level = measured * times;
        (f64::from(file_bpm) - level).abs() <= level * TOLERANCE
    })
}

#[cfg(test)]
mod tests {
    use super::counts;

    #[test]
    fn a_measurement_counts_from_40_to_250() {
        for (bpm, expected) in [
            (39.9, false),
            (40.0, true),
            (120.0, true),
            (250.0, true),
            (250.1, false),
            (f64::NAN, false),
        ] {
            assert_eq!(counts(bpm), expected, "{bpm}");
        }
    }
}
