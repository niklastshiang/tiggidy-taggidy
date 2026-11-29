//! Sample-rate conversion with rubato's FFT resampler (SPEC-audio, *Resampling*).

use rubato::audioadapter_buffers::direct::InterleavedSlice;
use rubato::{Fft, FixedSync, Resampler};

use super::{AudioError, Pcm};

/// The number of frames `frames` input frames become at `to_rate`, rounded to the nearest.
pub(crate) fn output_frames(frames: u64, from_rate: u32, to_rate: u32) -> u64 {
    let from = u64::from(from_rate.max(1));
    (u128::from(frames) * u128::from(to_rate) + u128::from(from) / 2)
        .saturating_div(u128::from(from))
        .try_into()
        .unwrap_or(u64::MAX)
}

/// Input frames per resampler chunk.
const CHUNK_FRAMES: usize = 1024;

/// Converts the audio to `to_rate`.
///
/// Takes the audio by value. The same rate is returned as it is (same buffer, no copy). Otherwise rubato's FFT resampler (fixed input chunk) runs
/// over the whole signal; `process_all` feeds it chunk by chunk, flushes the tail with silence,
/// drops the first `output_delay()` frames and returns `ceil(frames * ratio)` frames, which are
/// cut to `round(frames * to_rate / rate)`. Sample 0 of the output is sample 0 of the input.
/// An incomplete last frame is dropped. Empty input gives empty output at the new rate.
///
/// # Errors
///
/// `Unreadable` when the rate or the channel count is 0, or the resampler cannot be set up.
pub fn resample(pcm: Pcm, to_rate: u32) -> Result<Pcm, AudioError> {
    if pcm.rate == to_rate {
        return Ok(pcm);
    }
    let fail = |why: &dyn std::fmt::Display| AudioError::Unreadable(format!("resampling: {why}"));
    if pcm.rate == 0 || to_rate == 0 || pcm.channels == 0 {
        return Err(fail(&"rate or channel count is 0"));
    }
    let channels = usize::from(pcm.channels);
    let frames = pcm.samples.len() / channels;
    let wanted = usize::try_from(output_frames(
        u64::try_from(frames).unwrap_or(u64::MAX),
        pcm.rate,
        to_rate,
    ))
    .map_err(|e| fail(&e))?;
    let mut samples = if frames == 0 {
        Vec::new()
    } else {
        let mut resampler = Fft::<f32>::new(
            usize::try_from(pcm.rate).map_err(|e| fail(&e))?,
            usize::try_from(to_rate).map_err(|e| fail(&e))?,
            CHUNK_FRAMES,
            channels,
            FixedSync::Input,
        )
        .map_err(|e| fail(&e))?;
        let input = InterleavedSlice::new(&pcm.samples[..frames * channels], channels, frames)
            .map_err(|e| fail(&e))?;
        resampler
            .process_all(&input, frames, None)
            .map_err(|e| fail(&e))?
            .take_data()
    };
    samples.truncate(wanted * channels);
    let channels = pcm.channels;
    drop(pcm);
    Ok(Pcm {
        samples,
        rate: to_rate,
        channels,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn output_length_is_rounded_to_the_nearest_frame() {
        assert_eq!(output_frames(44_100, 44_100, 16_000), 16_000);
        assert_eq!(output_frames(48_000, 48_000, 16_000), 16_000);
        assert_eq!(output_frames(12_345, 44_100, 16_000), 4_479); // 4478.97
        assert_eq!(output_frames(3, 48_000, 16_000), 1);
        assert_eq!(output_frames(1, 44_100, 16_000), 0);
        assert_eq!(output_frames(2, 44_100, 16_000), 1); // 0.7256
        assert_eq!(output_frames(0, 44_100, 16_000), 0);
        assert_eq!(output_frames(10, 0, 16_000), 160_000);
        assert_eq!(output_frames(u64::MAX, 1, u32::MAX), u64::MAX);
    }

    #[test]
    fn the_same_rate_is_returned_unchanged() {
        let pcm = Pcm {
            samples: vec![0.1, -0.2, 0.3, 0.4],
            rate: 44_100,
            channels: 2,
        };
        let at = pcm.samples.as_ptr();
        let out = resample(pcm.clone(), 44_100).expect("passes");
        assert_eq!(out, pcm);
        let moved = resample(pcm, 44_100).expect("passes");
        assert_eq!(moved.samples.as_ptr(), at);
    }

    #[test]
    fn a_zero_rate_or_zero_channels_is_an_error_not_a_panic() {
        let pcm = Pcm {
            samples: vec![0.0; 8],
            rate: 44_100,
            channels: 1,
        };
        assert!(resample(pcm.clone(), 0).is_err());
        let broken = Pcm {
            channels: 0,
            ..pcm.clone()
        };
        assert!(resample(broken, 16_000).is_err());
        let no_rate = Pcm { rate: 0, ..pcm };
        assert!(resample(no_rate, 16_000).is_err());
    }

    #[test]
    fn empty_input_gives_empty_output_at_the_new_rate() {
        let empty = Pcm {
            samples: Vec::new(),
            rate: 48_000,
            channels: 2,
        };
        let out = resample(empty, 16_000).expect("resamples");
        assert_eq!((out.samples.len(), out.rate, out.channels), (0, 16_000, 2));
    }

    #[test]
    fn an_incomplete_last_frame_is_dropped() {
        let pcm = Pcm {
            samples: vec![0.0; 3 * 48 + 1],
            rate: 48_000,
            channels: 3,
        };
        let out = resample(pcm, 16_000).expect("resamples");
        assert_eq!(out.samples.len(), 3 * 16);
    }
}
