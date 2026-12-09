//! Sample-rate conversion with rubato's FFT resampler (SPEC-audio, *Resampling*).

use rubato::audioadapter_buffers::direct::InterleavedSlice;
use rubato::{Fft, FixedSync, Resampler, WindowFunction};

use super::{AudioError, Pcm};

/// The number of frames `frames` input frames become at `to_rate`, rounded to the nearest.
pub(crate) fn output_frames(frames: u64, from_rate: u32, to_rate: u32) -> u64 {
    let from = u64::from(from_rate.max(1));
    (u128::from(frames) * u128::from(to_rate) + u128::from(from) / 2)
        .saturating_div(u128::from(from))
        .try_into()
        .unwrap_or(u64::MAX)
}

/// Input frames per resampler chunk, processed as one FFT block. The anti-aliasing filter's cutoff
/// rises with the block size: rubato's default (`Fft::new`, sub-blocks of about 256 frames, 160
/// output frames for 44.1 → 16 kHz) cuts at about 7.3 kHz; one block of 8192 input frames (about
/// 3000 output frames) cuts at about 7.96 kHz, as ffmpeg's resampler keeps the band to 8 kHz
/// (lyrics-4: the lost band changed the alignment of a hard-dance song). The longer delay is
/// removed as before.
pub(crate) const CHUNK_FRAMES: usize = 8192;

/// One FFT block per chunk (see `CHUNK_FRAMES`).
const SUB_CHUNKS: usize = 1;

/// The resampler from `rate` to `to_rate` for `channels` channels, which takes `CHUNK_FRAMES` frames
/// at a time: the one every conversion of the core uses.
pub(crate) fn planned(rate: u32, to_rate: u32, channels: usize) -> Result<Fft<f32>, AudioError> {
    let fail = |why: &dyn std::fmt::Display| AudioError::Unreadable(format!("resampling: {why}"));
    Fft::<f32>::new_custom(
        usize::try_from(rate).map_err(|e| fail(&e))?,
        usize::try_from(to_rate).map_err(|e| fail(&e))?,
        CHUNK_FRAMES,
        SUB_CHUNKS,
        channels,
        WindowFunction::BlackmanHarris2,
        FixedSync::Input,
    )
    .map_err(|e| fail(&e))
}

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
        let mut resampler = planned(pcm.rate, to_rate, channels)?;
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

    /// RMS of the middle half of a mono signal: away from both edges.
    fn middle_rms(samples: &[f32]) -> f32 {
        let middle = &samples[samples.len() / 4..samples.len() * 3 / 4];
        let sum: f32 = middle.iter().map(|x| x * x).sum();
        let mut count = 0.0_f32;
        for _ in middle {
            count += 1.0;
        }
        (sum / count).sqrt()
    }

    /// A 2 s sine of `freq` Hz at `rate` with amplitude 1 (RMS 1/√2).
    fn sine(freq: f32, rate: u32) -> Pcm {
        let mut t = 0.0_f32;
        let step = 1.0 / f32::from(u16::try_from(rate / 10).expect("small rate")) / 10.0;
        let samples = (0..rate * 2)
            .map(|_| {
                let v = (std::f32::consts::TAU * freq * t).sin();
                t += step;
                v
            })
            .collect();
        Pcm {
            samples,
            rate,
            channels: 1,
        }
    }

    #[test]
    fn the_band_up_to_7_8_khz_survives_the_way_to_16_khz() {
        // MMS was trained on audio with the whole band up to 8 kHz; a cut at about 7.3 kHz changed
        // the alignment of a hard-dance song (lyrics-4). A 7.8 kHz tone keeps nearly all its level.
        for rate in [44_100, 48_000] {
            let out = resample(sine(7_800.0, rate), 16_000).expect("resamples");
            let rms = middle_rms(&out.samples);
            assert!(
                rms > 0.9 * std::f32::consts::FRAC_1_SQRT_2,
                "{rate} Hz: RMS {rms}"
            );
        }
    }

    #[test]
    fn a_tone_above_the_new_nyquist_is_removed() {
        let out = resample(sine(9_000.0, 44_100), 16_000).expect("resamples");
        assert!(middle_rms(&out.samples) < 0.01);
    }
}
