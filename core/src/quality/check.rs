//! The check of a song's audio (SPEC-quality-check, rules 2 and 7): where its spectrum ends and
//! how many packets are damaged.
//!
//! Three windows of 20 s at 1/4, 1/2 and 3/4 of the song (the spike's `window_starts`: a window
//! is centred on its point and pushed inside the song; a song of 20 s or less is one window of all
//! of it; windows that start at the same sample count once) are decoded at the song's own rate,
//! mixed to mono and turned into a spectrogram with a Hann window of 2048 and a hop of 1024, as the
//! spike did (`spikes/quality/estimators.py`): magnitudes in dB (a full-scale sine is 0 dB), 120 dB
//! of range as 8 bit, the top row the highest frequency. The song is not resampled: the edge stays
//! where it is. [`estimate_spectral_cutoff`] reads that image.

use std::cell::RefCell;
use std::fmt;
use std::io::{Read, Seek};

use rustfft::FftPlanner;
use rustfft::num_complex::Complex;

use super::DeepCheck;
use super::cutoff::{MAX_PIXELS, estimate_spectral_cutoff, whole};
use crate::audio::{AudioError, Info, decode_planned};
use crate::tags::fd::duplicate;

/// Seconds in a window.
const WINDOW_SECONDS: u64 = 20;
/// The most that is decoded of a song that does not say how long it is (an MP3 without a frame
/// count): a mix of two hours would be 1.3 GB of mono samples (quality-6).
const UNKNOWN_LENGTH_CAP_SECONDS: u32 = 15 * 60;
/// The most mono samples kept of a song that does not say how long it is: 160 MB, fifteen minutes
/// at 44.1 kHz, 3.5 minutes at 192 kHz; a FLAC of 16 minutes at 192 kHz without a length took
/// 727 MB while the buffer doubled under the limit in seconds (quality-7).
const UNKNOWN_LENGTH_CAP_SAMPLES: usize = 40_000_000;

/// Seconds decoded of a file that does not say how long it is, at `rate`: `cap_seconds` at most,
/// and no more than fit in [`UNKNOWN_LENGTH_CAP_SAMPLES`]; one at least, whatever the rate says.
fn unknown_length_seconds(rate: u32, cap_seconds: u32, limit: usize) -> u32 {
    let fit = limit as u64 / u64::from(rate.max(1));
    u32::try_from(fit)
        .unwrap_or(u32::MAX)
        .min(cap_seconds)
        .max(1)
}

/// The points of the song the windows are centred on, in quarters.
const QUARTERS: [u64; 3] = [1, 2, 3];
/// Samples in one Fourier transform.
const FFT_SIZE: usize = 2048;
/// Samples between the starts of two transforms.
const HOP: usize = FFT_SIZE / 2;
/// Frequency bins of the image: those below the Nyquist frequency.
const BINS: usize = FFT_SIZE / 2;
/// The range of the image in dB.
const RANGE_DB: f32 = 120.0;
/// A window shorter than this many transforms is left out (the spike's `NFFT * 4` samples).
const MIN_WINDOW_SAMPLES: usize = FFT_SIZE * 4;

/// Why a song could not be checked.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
pub enum QualityError {
    /// A format the core does not decode (Opus among them): "cannot be checked for this format".
    Unsupported(String),
    /// The descriptor could not be used.
    Io(String),
}

impl fmt::Display for QualityError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Unsupported(what) => write!(f, "cannot be checked for this format: {what}"),
            Self::Io(why) => write!(f, "cannot be read: {why}"),
        }
    }
}

impl std::error::Error for QualityError {}

/// The windows of a song of `total` frames at `rate`, as (first frame, end frame).
fn windows_of(total: u64, rate: u32) -> Vec<(u64, u64)> {
    let length = u64::from(rate) * WINDOW_SECONDS;
    if total <= length {
        return vec![(0, total)];
    }
    let mut windows: Vec<(u64, u64)> = Vec::new();
    for quarter in QUARTERS {
        let centre = total * quarter / 4;
        let start = centre.saturating_sub(length / 2).min(total - length);
        if !windows.iter().any(|(first, _)| *first == start) {
            windows.push((start, start + length));
        }
    }
    windows
}

/// Gathers the mono samples of the windows while the song is decoded.
struct Collector {
    /// Each window's range of frames and the samples gathered of it.
    windows: Vec<(u64, u64, Vec<f32>)>,
    /// The whole song as mono, when its length was not known to plan the windows.
    all: Option<Vec<f32>>,
    /// The frame the next chunk starts at.
    at: u64,
    /// The most samples `all` keeps.
    limit: usize,
}

impl Collector {
    /// A collector for the song `info` describes, and the seconds to decode: up to the end of the
    /// last window when the length is known, the first 15 minutes at most when not.
    fn plan(info: &Info) -> (Self, Option<u32>) {
        Self::plan_capped(info, UNKNOWN_LENGTH_CAP_SECONDS)
    }

    /// As [`Self::plan`], decoding at most `cap_seconds` of a song whose length is not known.
    fn plan_capped(info: &Info, cap_seconds: u32) -> (Self, Option<u32>) {
        Self::plan_limited(info, cap_seconds, UNKNOWN_LENGTH_CAP_SAMPLES)
    }

    /// As [`Self::plan_capped`], with the limit in samples given too.
    fn plan_limited(info: &Info, cap_seconds: u32, limit: usize) -> (Self, Option<u32>) {
        if let Some(total) = info.claimed_frames.filter(|frames| *frames > 0) {
            let windows = windows_of(total, info.rate);
            let end = windows.iter().map(|(_, end)| *end).max().unwrap_or(0);
            // A second more than the end, for the priming a decoder may leave in.
            let seconds = end.div_ceil(u64::from(info.rate)) + 1;
            let windows = windows
                .into_iter()
                .map(|(first, end)| (first, end, Vec::new()))
                .collect();
            (
                Self {
                    windows,
                    all: None,
                    at: 0,
                    limit,
                },
                u32::try_from(seconds).ok(),
            )
        } else {
            let seconds = unknown_length_seconds(info.rate, cap_seconds, limit);
            // Reserved once, a second more than decoded for the last packet's overshoot, and
            // never above the limit, so the buffer does not double (quality-7).
            let reach = (u64::from(seconds) + 1).saturating_mul(u64::from(info.rate));
            let reserve = usize::try_from(reach).unwrap_or(usize::MAX).min(limit);
            (
                Self {
                    windows: Vec::new(),
                    all: Some(Vec::with_capacity(reserve)),
                    at: 0,
                    limit,
                },
                Some(seconds),
            )
        }
    }

    /// Takes the next chunk of interleaved samples.
    fn push(&mut self, chunk: &[f32], channels: u16) {
        let width = usize::from(channels.max(1));
        let divisor = f32::from(channels.max(1));
        for frame in chunk.chunks_exact(width) {
            let mono = frame.iter().sum::<f32>() / divisor;
            if let Some(all) = &mut self.all {
                if all.len() >= self.limit {
                    return;
                }
                all.push(mono);
            }
            for (first, end, samples) in &mut self.windows {
                if (*first..*end).contains(&self.at) {
                    samples.push(mono);
                }
            }
            self.at += 1;
        }
    }

    /// The mono samples of every window.
    fn finish(self, rate: u32) -> Vec<Vec<f32>> {
        match self.all {
            None => self.windows.into_iter().map(|(_, _, s)| s).collect(),
            Some(all) => windows_of(self.at, rate)
                .into_iter()
                .map(|(first, end)| {
                    let first = usize::try_from(first).unwrap_or(usize::MAX).min(all.len());
                    let end = usize::try_from(end).unwrap_or(usize::MAX).min(all.len());
                    all[first..end].to_vec()
                })
                .collect(),
        }
    }
}

/// The 8-bit image of the spectrogram of `windows` (row 0 the highest frequency), its width in
/// frames and its height. Frames are skipped at an even stride when the image would be larger than
/// the estimator takes (a very high sample rate).
fn spectrogram(windows: &[Vec<f32>]) -> (Vec<u8>, usize) {
    let counts: Vec<usize> = windows
        .iter()
        .map(|w| {
            if w.len() < MIN_WINDOW_SAMPLES {
                0
            } else {
                (w.len() - FFT_SIZE) / HOP + 1
            }
        })
        .collect();
    let total: usize = counts.iter().sum();
    let stride = total.div_ceil(MAX_PIXELS / BINS).max(1);
    let hann: Vec<f32> = (0..FFT_SIZE)
        .map(|n| {
            let phase = std::f32::consts::TAU * f32::from(u16::try_from(n).unwrap_or(0))
                / f32::from(u16::try_from(FFT_SIZE).unwrap_or(1));
            0.5 - 0.5 * phase.cos()
        })
        .collect();
    let scale = hann.iter().sum::<f32>() / 2.0;
    let fft = FftPlanner::<f32>::new().plan_fft_forward(FFT_SIZE);
    let mut buffer = vec![Complex::new(0.0, 0.0); FFT_SIZE];
    // One column of BINS bytes per frame kept, lowest frequency first.
    let mut columns: Vec<u8> = Vec::new();
    let mut index = 0_usize;
    for (samples, count) in windows.iter().zip(&counts) {
        for frame in 0..*count {
            index += 1;
            if !(index - 1).is_multiple_of(stride) {
                continue;
            }
            let from = frame * HOP;
            for ((slot, sample), weight) in buffer.iter_mut().zip(&samples[from..]).zip(&hann) {
                *slot = Complex::new(sample * weight, 0.0);
            }
            fft.process(&mut buffer);
            columns.extend(buffer[..BINS].iter().map(|bin| level(bin.norm() / scale)));
        }
    }
    let width = columns.len() / BINS;
    let mut image = vec![0_u8; width * BINS];
    for (column, bins) in columns.as_chunks::<BINS>().0.iter().enumerate() {
        for (bin, value) in bins.iter().enumerate() {
            image[(BINS - 1 - bin) * width + column] = *value;
        }
    }
    (image, width)
}

/// The 8-bit intensity of a magnitude: 0 dB is 255, 120 dB below is 0.
fn level(magnitude: f32) -> u8 {
    let db = 20.0 * magnitude.max(1e-6).log10();
    let scaled = ((db + RANGE_DB) / RANGE_DB * 255.0).round_ties_even();
    u8::try_from(whole(f64::from(scaled.clamp(0.0, 255.0)))).unwrap_or(u8::MAX)
}

/// Where the spectrum of the song with these windows ends, in Hz.
fn cutoff_of(windows: &[Vec<f32>], rate: u32) -> Option<u32> {
    let (image, width) = spectrogram(windows);
    let hz = estimate_spectral_cutoff(&image, width, BINS, f64::from(rate) / 2.0).ok()??;
    u32::try_from(whole(hz.round())).ok()
}

/// Whether the file starts as a RIFF/WAVE one; the reader is put back at the start.
fn is_wav<R: Read + Seek>(reader: &mut R) -> std::io::Result<bool> {
    let mut head = [0_u8; 12];
    let mut got = 0;
    while got < head.len() {
        match reader.read(&mut head[got..])? {
            0 => break,
            n => got += n,
        }
    }
    reader.rewind()?;
    Ok(got == head.len() && &head[..4] == b"RIFF" && &head[8..] == b"WAVE")
}

/// Checks the song in `reader` as [`check_audio`] does.
///
/// # Errors
///
/// `Unsupported` for a format without a decoder (a WAV is recognised by its header).
pub fn check_audio_of<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
) -> Result<DeepCheck, QualityError> {
    let mut reader = reader;
    // The core's Symphonia has no WAV reader, so its probe fails on one as it does on garbage and
    // the decoder calls both `Unreadable`. The file's own first bytes tell them apart here.
    if is_wav(&mut reader).map_err(|error| QualityError::Io(error.to_string()))? {
        return Err(QualityError::Unsupported("WAV".to_owned()));
    }
    let collector = RefCell::new(None::<Collector>);
    let heard = decode_planned(
        reader,
        hint,
        |info| {
            let (planned, seconds) = Collector::plan(info);
            *collector.borrow_mut() = Some(planned);
            seconds
        },
        |chunk, _, channels| {
            if let Some(collector) = collector.borrow_mut().as_mut() {
                collector.push(chunk, channels);
            }
        },
    );
    match heard {
        Ok(heard) => {
            let windows = collector
                .into_inner()
                .map_or_default(|c| c.finish(heard.info.rate));
            // Vorbis is checked for damage only: the spike did not measure its encoder's edge.
            let cutoff_hz = if heard.info.vorbis {
                None
            } else {
                cutoff_of(&windows, heard.info.rate)
            };
            Ok(DeepCheck::Checked {
                cutoff_hz,
                damaged: heard.skipped_packets,
                unreadable: false,
            })
        }
        Err(AudioError::Unsupported(what)) => Err(QualityError::Unsupported(what)),
        Err(AudioError::Unreadable(_) | AudioError::Empty) => Ok(DeepCheck::Checked {
            cutoff_hz: None,
            damaged: 0,
            unreadable: true,
        }),
    }
}

/// Listens to the song open as `fd`: where its spectrum ends, how many packets are damaged, and
/// whether it cannot be decoded at all.
///
/// # Errors
///
/// `Unsupported` for Opus and any other format the core does not decode, `Io` when the descriptor
/// cannot be used.
#[uniffi::export]
pub fn check_audio(fd: i32) -> Result<DeepCheck, QualityError> {
    let file = duplicate(fd).map_err(|error| QualityError::Io(error.to_string()))?;
    check_audio_of(file, None)
}

#[cfg(test)]
mod tests {
    use super::*;

    const SECOND: u32 = 1000;

    #[test]
    fn a_song_of_twenty_seconds_or_less_is_one_window_of_all_of_it() {
        assert_eq!(windows_of(5 * u64::from(SECOND), SECOND), vec![(0, 5000)]);
        assert_eq!(windows_of(20_000, SECOND), vec![(0, 20_000)]);
        assert_eq!(windows_of(0, SECOND), vec![(0, 0)]);
    }

    #[test]
    fn a_long_song_has_windows_around_a_quarter_a_half_and_three_quarters() {
        // 200 s: centres at 50, 100 and 150 s.
        assert_eq!(
            windows_of(200_000, SECOND),
            vec![(40_000, 60_000), (90_000, 110_000), (140_000, 160_000)]
        );
    }

    #[test]
    fn windows_are_pushed_inside_the_song_and_equal_ones_count_once() {
        // 30 s: centres at 7.5, 15 and 22.5 s; the first is pushed to 0, the third to 10.
        assert_eq!(
            windows_of(30_000, SECOND),
            vec![(0, 20_000), (5_000, 25_000), (10_000, 30_000)]
        );
        // 21 s: the starts 0, 0.5 and 1 s (the last one pushed inside the song).
        assert_eq!(
            windows_of(21_000, SECOND),
            vec![(0, 20_000), (500, 20_500), (1_000, 21_000)]
        );
        // Windows that start at the same frame count once: the first two here both start at 0.
        assert_eq!(windows_of(20_001, SECOND), vec![(0, 20_000), (1, 20_001)]);
    }

    #[test]
    fn a_collector_with_a_known_length_keeps_the_windows_and_stops_after_them() {
        let info = Info {
            rate: 1000,
            channels: 2,
            claimed_frames: Some(200_000),
            vorbis: false,
        };
        let (mut collector, seconds) = Collector::plan(&info);
        assert_eq!(seconds, Some(161));
        // Stereo: left is the frame number, right is minus it, so the mono is 0.
        let chunk: Vec<f32> = (0..2000_u16)
            .flat_map(|n| [f32::from(n), -f32::from(n)])
            .collect();
        collector.push(&chunk, 2);
        assert_eq!(collector.at, 2000);
        assert!(collector.windows.iter().all(|(_, _, s)| s.is_empty()));
    }

    #[test]
    fn a_collector_without_a_length_keeps_all_and_cuts_the_windows_at_the_end() {
        let info = Info {
            rate: 100,
            channels: 1,
            claimed_frames: None,
            vorbis: false,
        };
        let (mut collector, seconds) = Collector::plan(&info);
        assert_eq!(seconds, Some(900));
        // 30 s at 100 Hz, as mono, in two chunks.
        let all: Vec<f32> = (0..3000_u16).map(f32::from).collect();
        collector.push(&all[..1234], 1);
        collector.push(&all[1234..], 1);
        let windows = collector.finish(100);
        assert_eq!(windows.len(), 3);
        assert_eq!(windows[0], all[0..2000]);
        assert_eq!(windows[2], all[1000..3000]);
    }

    #[test]
    fn a_collector_without_a_length_decodes_at_most_the_cap_and_keeps_windows_inside_it() {
        let info = Info {
            rate: 100,
            channels: 1,
            claimed_frames: None,
            vorbis: false,
        };
        let (mut collector, seconds) = Collector::plan_capped(&info, 30);
        assert_eq!(seconds, Some(30));
        // The decoder stops near the cap; the last packet may overshoot a little.
        let all: Vec<f32> = (0..3100_u16).map(f32::from).collect();
        collector.push(&all, 1);
        let windows = collector.finish(100);
        assert!(windows.iter().all(|w| w.len() <= 2000));
        assert_eq!(windows[0], all[0..2000]);
        assert_eq!(windows[2], all[1100..3100]);
    }

    #[test]
    fn the_cap_without_a_length_is_fifteen_minutes() {
        let info = Info {
            rate: 44_100,
            channels: 2,
            claimed_frames: None,
            vorbis: false,
        };
        assert_eq!(Collector::plan(&info).1, Some(900));
    }

    #[test]
    fn the_seconds_decoded_without_a_length_shrink_with_the_sample_rate() {
        let cap = UNKNOWN_LENGTH_CAP_SECONDS;
        assert_eq!(
            unknown_length_seconds(44_100, cap, UNKNOWN_LENGTH_CAP_SAMPLES),
            900
        );
        assert_eq!(
            unknown_length_seconds(48_000, cap, UNKNOWN_LENGTH_CAP_SAMPLES),
            833
        );
        assert_eq!(
            unknown_length_seconds(192_000, cap, UNKNOWN_LENGTH_CAP_SAMPLES),
            208
        );
        assert_eq!(
            unknown_length_seconds(352_800, cap, UNKNOWN_LENGTH_CAP_SAMPLES),
            113
        );
        // Never none, never a division by zero, whatever the rate says.
        assert_eq!(
            unknown_length_seconds(0, cap, UNKNOWN_LENGTH_CAP_SAMPLES),
            900
        );
        assert_eq!(
            unknown_length_seconds(u32::MAX, cap, UNKNOWN_LENGTH_CAP_SAMPLES),
            1
        );
        // A smaller cap in seconds still wins at a low rate.
        assert_eq!(
            unknown_length_seconds(100, 30, UNKNOWN_LENGTH_CAP_SAMPLES),
            30
        );
    }

    #[test]
    fn a_collector_without_a_length_never_holds_more_than_the_limit_of_samples() {
        let info = Info {
            rate: 100,
            channels: 2,
            claimed_frames: None,
            vorbis: false,
        };
        let (mut collector, seconds) = Collector::plan_limited(&info, 900, 1000);
        // Stereo, 2,500 frames pushed in chunks: the right side is the frame number, the left 0.
        let all: Vec<f32> = (0..2500_u16)
            .flat_map(|n| [0.0, 2.0 * f32::from(n)])
            .collect();
        for chunk in all.chunks(700) {
            collector.push(chunk, 2);
        }
        let kept = collector.all.as_ref().expect("keeps all");
        assert_eq!(kept.len(), 1000);
        assert!(kept.capacity() <= 1000, "{}", kept.capacity());
        assert_eq!(kept[999], 999.0);
        // The frames past the limit are not counted, so the windows lie inside what was kept.
        assert_eq!(collector.at, 1000);
        let windows = collector.finish(100);
        // 1,000 frames at 100 Hz are 10 s: one window of all of them.
        assert_eq!(windows.len(), 1);
        assert_eq!(windows[0].len(), 1000);
        assert_eq!(seconds, Some(10));
    }

    #[test]
    fn the_buffer_without_a_length_is_reserved_once_and_never_above_the_limit() {
        let info = Info {
            rate: 1000,
            channels: 1,
            claimed_frames: None,
            vorbis: false,
        };
        // 10 s at 1 kHz is 10,000 samples; the limit of 4,000 is lower.
        let (collector, seconds) = Collector::plan_limited(&info, 900, 4000);
        let capacity = collector.all.as_ref().expect("keeps all").capacity();
        assert_eq!(capacity, 4000);
        assert_eq!(seconds, Some(4));
        // A rate of zero or beyond reason asks for no more than the limit.
        for rate in [0, u32::MAX] {
            let info = Info { rate, ..info };
            let (collector, _) = Collector::plan_limited(&info, 900, 4000);
            assert!(collector.all.as_ref().expect("keeps all").capacity() <= 4000);
        }
    }

    #[test]
    fn a_claim_of_zero_frames_is_no_claim() {
        let info = Info {
            rate: 100,
            channels: 1,
            claimed_frames: Some(0),
            vorbis: false,
        };
        assert!(Collector::plan(&info).0.all.is_some());
    }

    #[test]
    fn the_image_of_a_very_high_sample_rate_stays_within_what_the_estimator_takes() {
        // 3 windows of 20 s at 192 kHz would be 11,250 frames of 1,024 bins: 11.5 Mi pixels.
        let window = vec![0.0_f32; 20 * 192_000];
        let (image, width) = spectrogram(&[window.clone(), window.clone(), window]);
        assert!(image.len() <= MAX_PIXELS, "{}", image.len());
        assert_eq!(image.len(), width * BINS);
        assert!(width > 1000);
    }

    #[test]
    fn a_full_scale_sine_is_the_top_of_the_range_and_silence_the_bottom() {
        assert_eq!(level(1.0), 255);
        assert_eq!(level(0.0), 0);
        assert_eq!(level(1e-6), 0);
        assert_eq!(level(10.0), 255);
        // -60 dB is 127.5 of 255, rounded to the even 128 as numpy's `rint` does.
        assert_eq!(level(0.001), 128);
    }
}
