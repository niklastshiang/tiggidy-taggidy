//! A song's loudness (SPEC-more-tags 7): the integrated loudness of EBU R128 over the whole song and
//! its highest sample, as the `ReplayGain` a player turns it by.

use std::fmt;
use std::io::{Read, Seek};

use ebur128::{EbuR128, Mode};

use crate::audio::{AudioError, decode_to};
use crate::tags::TrackGain;
use crate::tags::fd::duplicate;

/// The loudness every song is brought to, in LUFS: `ReplayGain` 2.0's.
const REFERENCE: f64 = -18.0;

/// Why a song's loudness could not be measured. Trying again gives the same until the file changes.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
pub enum LoudnessError {
    /// A format the core does not decode, Opus among them, or a rate or number of channels the
    /// measurement does not take.
    Unsupported(String),
    /// A file that is damaged or is no audio.
    Damaged(String),
}

impl fmt::Display for LoudnessError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Unsupported(what) => write!(f, "cannot be measured: {what}"),
            Self::Damaged(why) => write!(f, "cannot be read: {why}"),
        }
    }
}

impl std::error::Error for LoudnessError {}

impl From<AudioError> for LoudnessError {
    fn from(error: AudioError) -> Self {
        match error {
            AudioError::Unsupported(what) => Self::Unsupported(what),
            other => Self::Damaged(other.to_string()),
        }
    }
}

/// A measurement the library refused.
fn refused(error: ebur128::Error) -> LoudnessError {
    LoudnessError::Unsupported(format!("the loudness: {error:?}"))
}

/// The gain and peak of the song in `reader`; `None` for one that is never louder than the gate of
/// -70 LUFS, or shorter than the 0.4 s the measurement needs. The song is heard while it is decoded:
/// what is kept is one number for every tenth of a second.
///
/// # Errors
///
/// `Unsupported` for a format without a decoder, `Damaged` when nothing can be decoded.
pub fn measure_loudness_of<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
) -> Result<Option<TrackGain>, LoudnessError> {
    let mut meter: Option<EbuR128> = None;
    let mut failed = None;
    decode_to(reader, hint, |samples, rate, channels| {
        if failed.is_some() {
            return;
        }
        let heard = match &mut meter {
            Some(meter) => meter.add_frames_f32(samples),
            None => EbuR128::new(u32::from(channels), rate, Mode::I | Mode::SAMPLE_PEAK)
                .and_then(|new| meter.insert(new).add_frames_f32(samples)),
        };
        failed = heard.err();
    })?;
    if let Some(error) = failed {
        return Err(refused(error));
    }
    let Some(meter) = meter else {
        return Ok(None);
    };
    let loudness = meter.loudness_global().map_err(refused)?;
    let mut peak = 0.0_f64;
    for channel in 0..meter.channels() {
        peak = peak.max(meter.sample_peak(channel).map_err(refused)?);
    }
    Ok(gain_for(loudness, peak))
}

/// The gain that brings `loudness` (LUFS) to the reference, with the `peak`; `None` for silence, which
/// is minus infinity.
fn gain_for(loudness: f64, peak: f64) -> Option<TrackGain> {
    if !loudness.is_finite() || !peak.is_finite() {
        return None;
    }
    // Through text: the parse checks the range, without a lossy cast.
    Some(TrackGain {
        gain: format!("{:.0}", (REFERENCE - loudness) * 100.0)
            .parse()
            .ok()?,
        peak: format!("{:.0}", peak * 1_000_000.0).parse().ok()?,
    })
}

/// The gain and peak of the song open as `fd`, as [`measure_loudness_of`] measures them.
///
/// # Errors
///
/// As [`measure_loudness_of`]; `Damaged` also when the descriptor cannot be used.
#[uniffi::export]
pub fn measure_loudness(fd: i32) -> Result<Option<TrackGain>, LoudnessError> {
    let file = duplicate(fd).map_err(|error| LoudnessError::Damaged(error.to_string()))?;
    measure_loudness_of(file, None)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_gain_leads_to_minus_18_and_silence_has_none() {
        let gain = |loudness| gain_for(loudness, 0.5).map(|gain| gain.gain);
        assert_eq!(gain(-18.0), Some(0));
        assert_eq!(gain(-9.5), Some(-850));
        assert_eq!(gain(-23.004), Some(500));
        assert_eq!(gain(f64::NEG_INFINITY), None);
        assert_eq!(gain_for(-9.0, f64::NAN), None);
        assert_eq!(
            gain_for(-9.0, 0.988_553).map(|gain| gain.peak),
            Some(988_553)
        );
    }
}
