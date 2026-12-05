//! The debug function Kotlin calls through `UniFFI` for the phone check: what a song decodes to and
//! how long it takes (SPEC-audio).

use std::fmt;
use std::time::Instant;

use super::{AudioError, Completeness, Decoded, Target, completeness, decode};
use crate::tags::fd::duplicate;

/// Why a song could not be probed; Kotlin sees it as `AudioException`.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
#[uniffi(name = "AudioError")]
pub enum AudioFfiError {
    /// A format or codec the core does not decode.
    Unsupported(String),
    /// The file could not be opened as audio.
    Unreadable(String),
    /// The file opened but not one packet decoded.
    Empty,
    /// The descriptor could not be duplicated.
    Io(String),
}

impl fmt::Display for AudioFfiError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Unsupported(what) => write!(f, "unsupported audio: {what}"),
            Self::Unreadable(why) => write!(f, "unreadable audio: {why}"),
            Self::Empty => write!(f, "no audio could be decoded"),
            Self::Io(why) => write!(f, "I/O error: {why}"),
        }
    }
}

impl std::error::Error for AudioFfiError {}

impl From<AudioError> for AudioFfiError {
    fn from(error: AudioError) -> Self {
        match error {
            AudioError::Unsupported(what) => Self::Unsupported(what),
            AudioError::Unreadable(why) => Self::Unreadable(why),
            AudioError::Empty => Self::Empty,
        }
    }
}

/// What decoding one song for both targets showed.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct AudioProbe {
    /// The song's own rate.
    pub source_rate: u32,
    /// The song's own channel count.
    pub source_channels: u16,
    /// Length of the song in milliseconds.
    pub duration_ms: u64,
    /// Packets that failed to decode.
    pub skipped_packets: u32,
    /// Encoder priming left at the start, in milliseconds.
    pub leading_offset_ms: u32,
    /// Wall time of decoding for `Target::Speech`, in milliseconds.
    pub speech_ms: u64,
    /// Wall time of decoding for `Target::Separation`, in milliseconds.
    pub separation_ms: u64,
    /// Samples of the Speech result.
    pub speech_samples: u64,
    /// Samples of the Separation result.
    pub separation_samples: u64,
}

/// Decodes the song behind `fd` for `target` through a fresh read-only handle, and times it.
fn timed(fd: i32, target: Target) -> Result<(Decoded, u64), AudioFfiError> {
    let file = duplicate(fd).map_err(|e| AudioFfiError::Io(e.to_string()))?;
    let start = Instant::now();
    let decoded = decode(file, None, target)?;
    let ms = u64::try_from(start.elapsed().as_millis()).unwrap_or(u64::MAX);
    Ok((decoded, ms))
}

/// Decodes the song behind descriptor `fd` to its end and says whether it is whole (SPEC-library,
/// the settling of a write that did not end); the caller keeps the descriptor.
///
/// # Errors
///
/// `Io` when the descriptor cannot be duplicated.
#[uniffi::export]
pub fn audio_completeness(fd: i32) -> Result<Completeness, AudioFfiError> {
    let file = duplicate(fd).map_err(|e| AudioFfiError::Io(e.to_string()))?;
    Ok(completeness(file))
}

/// Decodes the song behind descriptor `fd` for both targets and reports what it found; the caller
/// keeps the descriptor.
///
/// # Errors
///
/// `Io` when the descriptor cannot be duplicated, otherwise what `decode` returns.
#[uniffi::export]
pub fn probe_audio(fd: i32) -> Result<AudioProbe, AudioFfiError> {
    let (speech, speech_ms) = timed(fd, Target::Speech)?;
    let (separation, separation_ms) = timed(fd, Target::Separation)?;
    let speech_samples = speech.pcm.samples.len() as u64;
    Ok(AudioProbe {
        source_rate: speech.source_rate,
        source_channels: speech.source_channels,
        duration_ms: speech_samples * 1000 / u64::from(Target::Speech.rate()),
        skipped_packets: speech.skipped_packets,
        leading_offset_ms: speech.leading_offset_ms,
        speech_ms,
        separation_ms,
        speech_samples,
        separation_samples: separation.pcm.samples.len() as u64,
    })
}
