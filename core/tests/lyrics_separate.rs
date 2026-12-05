//! The Demucs STFT, its inverse and the overlap-add of windows, with fake networks (SPEC-lyrics).

use std::cell::Cell;

use tiggidy_core::audio::Pcm;
use tiggidy_core::lyrics::separate::{
    BINS, FRAMES, MAG_LEN, Network, NetworkOutput, SEGMENT, SPEC_LEN, STRIDE, SeparateError, Stft,
    WAVE_LEN, network_output, separate, window_count,
};
use tiggidy_core::models::ModelError;
use tiggidy_core::models::Output;
use tiggidy_core::models::networks::DemucsOut;

/// Where the spectral branch of a window is exact: the frames the network does not see leave the
/// first `PAD` samples and the last 1452 without their overlapping frames (as in Demucs itself).
const EXACT_FROM: usize = 1536;
const EXACT_TO: usize = SEGMENT - 1452;

fn noise(n: usize, seed: u32) -> Vec<f32> {
    let mut state = seed;
    (0..n)
        .map(|_| {
            state = state.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
            f32::from(u16::try_from(state >> 16).unwrap_or(0)) / 32_768.0 - 1.0
        })
        .collect()
}

/// A sine of exactly `bin` cycles per 4096 samples.
fn sine(n: usize, bin: usize, amplitude: f32) -> Vec<f32> {
    (0..n)
        .map(|k| {
            let m = u16::try_from(k * bin % 4096).expect("below 4096");
            amplitude * (f32::from(m) * std::f32::consts::TAU / 4096.0).sin()
        })
        .collect()
}

/// A band-limited signal (the network never sees the Nyquist bin, so only such a signal comes
/// back exactly): four sines on bins up to 1900, shifted in phase by `seed`.
fn tonal(n: usize, seed: usize) -> Vec<f32> {
    let mut out = vec![0.0; n];
    for (bin, amplitude) in [(37, 0.3), (411, 0.2), (1203, 0.2), (1900, 0.1)] {
        let wave = sine(n + seed * 131, bin, amplitude);
        for (o, w) in out.iter_mut().zip(&wave[seed * 131..]) {
            *o += w;
        }
    }
    out
}

fn max_diff(a: &[f32], b: &[f32]) -> f32 {
    a.iter()
        .zip(b)
        .map(|(x, y)| (x - y).abs())
        .fold(0.0, f32::max)
}

#[test]
fn round_trip_returns_the_interior_of_a_window() {
    let x = tonal(SEGMENT, 7);
    let mut stft = Stft::new();
    let mut mag = vec![0.0; MAG_LEN];
    stft.analyse(&x, &mut mag, 0);
    // Channels 0 and 1 hold the first pair; the second pair is untouched.
    let mut out = vec![0.0; SEGMENT];
    stft.synthesise(&mag, 0, &mut out);
    let diff = max_diff(&x[EXACT_FROM..EXACT_TO], &out[EXACT_FROM..EXACT_TO]);
    assert!(diff < 1e-4, "round trip differs by {diff}");
    // The second pair on its own signal works the same.
    let y = tonal(SEGMENT, 9);
    stft.analyse(&y, &mut mag, 1);
    stft.synthesise(&mag, 1, &mut out);
    assert!(max_diff(&y[EXACT_FROM..EXACT_TO], &out[EXACT_FROM..EXACT_TO]) < 1e-4);
}

#[test]
fn a_sine_lands_in_its_bin_and_channel() {
    let left = sine(SEGMENT, 100, 1.0);
    let right = sine(SEGMENT, 300, 0.5);
    let mut stft = Stft::new();
    let mut mag = vec![0.0; MAG_LEN];
    stft.analyse(&left, &mut mag, 0);
    stft.analyse(&right, &mut mag, 1);
    let plane = BINS * FRAMES;
    let at = |ch: usize, bin: usize, t: usize| mag[ch * plane + bin * FRAMES + t];
    let t = 150;
    // A sine of amplitude A on a bin has magnitude A * 2048 / 2 / 64 with the periodic Hann.
    let left_peak = at(0, 100, t).hypot(at(1, 100, t));
    let right_peak = at(2, 300, t).hypot(at(3, 300, t));
    assert!((left_peak - 16.0).abs() < 0.01, "left peak {left_peak}");
    assert!((right_peak - 8.0).abs() < 0.01, "right peak {right_peak}");
    // Nothing of the left sine in the right channel's bin and the other way round.
    assert!(at(2, 100, t).hypot(at(3, 100, t)) < 0.01);
    assert!(at(0, 300, t).hypot(at(1, 300, t)) < 0.01);
    // Far from its bin the left sine is silent.
    assert!(at(0, 500, t).hypot(at(1, 500, t)) < 0.01);
}

#[test]
fn an_impulse_lands_in_the_frame_that_centres_on_it() {
    let mut x = vec![0.0; SEGMENT];
    x[97 * 1024 + 512] = 1.0;
    let mut stft = Stft::new();
    let mut mag = vec![0.0; MAG_LEN];
    stft.analyse(&x, &mut mag, 0);
    let energy = |t: usize| -> f32 {
        (0..BINS)
            .map(|b| {
                let re = mag[b * FRAMES + t];
                let im = mag[BINS * FRAMES + b * FRAMES + t];
                re * re + im * im
            })
            .sum()
    };
    let best = (0..FRAMES).max_by(|&a, &b| energy(a).total_cmp(&energy(b)));
    assert_eq!(best, Some(97));
}

/// A network that hands back its input as the vocals through one branch.
struct Echo {
    through_time: bool,
    calls: Cell<usize>,
}

impl Echo {
    fn new(through_time: bool) -> Self {
        Self {
            through_time,
            calls: Cell::new(0),
        }
    }
}

impl Network for Echo {
    fn run(&mut self, mix: &[f32], mag: &[f32]) -> Result<NetworkOutput, SeparateError> {
        self.calls.set(self.calls.get() + 1);
        let mut spec = vec![0.0; SPEC_LEN];
        let mut wave = vec![0.0; WAVE_LEN];
        if self.through_time {
            wave[6 * SEGMENT..].copy_from_slice(mix);
        } else {
            spec[3 * MAG_LEN..].copy_from_slice(mag);
        }
        Ok(NetworkOutput { spec, wave })
    }
}

fn stereo(frames: usize, seed: u32) -> Pcm {
    Pcm {
        samples: noise(frames * 2, seed),
        rate: 44_100,
        channels: 2,
    }
}

fn never() -> bool {
    false
}

fn ignore(_: u32, _: u32) {}

#[test]
fn the_time_branch_rebuilds_every_length_exactly() {
    for frames in [1, 50_000, SEGMENT, 2 * SEGMENT + 30_000] {
        let pcm = stereo(frames, 3);
        let mut net = Echo::new(true);
        let out = separate(&pcm, &mut net, &ignore, &never).expect("separates");
        assert_eq!((out.rate, out.channels), (44_100, 2));
        assert_eq!(out.samples.len(), pcm.samples.len());
        let diff = max_diff(&pcm.samples, &out.samples);
        assert!(diff < 1e-4, "{frames} frames differ by {diff}");
        assert_eq!(net.calls.get(), window_count(frames));
    }
}

#[test]
fn the_spectral_branch_rebuilds_where_every_window_is_exact() {
    for frames in [40_000, SEGMENT, 700_000] {
        let pcm = Pcm {
            samples: tonal(frames * 2, 5),
            rate: 44_100,
            channels: 2,
        };
        let mut net = Echo::new(false);
        let out = separate(&pcm, &mut net, &ignore, &never).expect("separates");
        let mut checked = 0;
        for i in 0..frames {
            // A short last window ends in a jump to zero, broadband like a click: keep 4096 samples
            // away from it.
            let exact = (0..frames).step_by(STRIDE).all(|o| {
                let valid = SEGMENT.min(frames - o);
                let to = if valid < SEGMENT {
                    EXACT_TO.min(valid.saturating_sub(4096))
                } else {
                    EXACT_TO
                };
                i < o || i - o >= SEGMENT || (EXACT_FROM..to).contains(&(i - o))
            });
            if exact {
                checked += 1;
                for c in 0..2 {
                    let d = (pcm.samples[i * 2 + c] - out.samples[i * 2 + c]).abs();
                    assert!(d < 1e-4, "frame {i} channel {c} differs by {d}");
                }
            }
        }
        assert!(checked > frames / 2, "only {checked} of {frames} checked");
    }
}

#[test]
fn progress_counts_windows_and_cancel_stops_between_them() {
    let frames = 2 * SEGMENT;
    assert_eq!(window_count(frames), 3);
    assert_eq!(window_count(0), 0);
    let pcm = stereo(frames, 1);
    let seen = std::cell::RefCell::new(Vec::new());
    let mut net = Echo::new(true);
    separate(
        &pcm,
        &mut net,
        &|d, t| seen.borrow_mut().push((d, t)),
        &never,
    )
    .expect("separates");
    assert_eq!(*seen.borrow(), vec![(1, 3), (2, 3), (3, 3)]);

    let mut net = Echo::new(true);
    let asked = Cell::new(0);
    let result = separate(&pcm, &mut net, &ignore, &|| {
        asked.set(asked.get() + 1);
        asked.get() > 1
    });
    assert_eq!(result, Err(SeparateError::Cancelled));
    assert_eq!(net.calls.get(), 1);
}

#[test]
fn empty_and_wrong_audio() {
    let mut net = Echo::new(true);
    let empty = Pcm {
        samples: Vec::new(),
        rate: 44_100,
        channels: 2,
    };
    let out = separate(&empty, &mut net, &ignore, &never).expect("nothing to do");
    assert_eq!(out.samples.len(), 0);
    assert_eq!(net.calls.get(), 0);
    for (rate, channels) in [(16_000, 2), (44_100, 1)] {
        let pcm = Pcm {
            samples: vec![0.0; 10],
            rate,
            channels,
        };
        let err = separate(&pcm, &mut net, &ignore, &never).expect_err("rejected");
        assert!(matches!(err, SeparateError::Input(_)));
        assert!(err.to_string().contains("44100"));
    }
}

struct Broken(Result<NetworkOutput, SeparateError>);

impl Network for Broken {
    fn run(&mut self, _: &[f32], _: &[f32]) -> Result<NetworkOutput, SeparateError> {
        self.0.clone()
    }
}

#[test]
fn network_failures_pass_through() {
    let pcm = stereo(1000, 2);
    let failed = SeparateError::from(ModelError::Run("boom".into()));
    let mut net = Broken(Err(failed.clone()));
    assert_eq!(
        separate(&pcm, &mut net, &ignore, &never),
        Err(failed.clone())
    );
    assert!(failed.to_string().contains("boom"));
    let mut net = Broken(Ok(NetworkOutput {
        spec: vec![0.0; 3],
        wave: vec![0.0; 3],
    }));
    let err = separate(&pcm, &mut net, &ignore, &never).expect_err("wrong size");
    assert!(matches!(err, SeparateError::Output(_)));
    assert!(err.to_string().contains("unexpected"));
    assert!(SeparateError::Cancelled.to_string().contains("cancelled"));
}

fn tensor(shape: &[usize], len: usize) -> Output {
    Output {
        name: "t".into(),
        shape: shape.to_vec(),
        data: vec![0.0; len],
    }
}

#[test]
fn outputs_are_told_apart_by_rank() {
    let spec = || tensor(&[1, 4, 4, BINS, FRAMES], SPEC_LEN);
    let wave = || tensor(&[1, 4, 2, SEGMENT], WAVE_LEN);
    for (first, second) in [(spec(), wave()), (wave(), spec())] {
        let out = network_output(DemucsOut { first, second }).expect("both orders work");
        assert_eq!((out.spec.len(), out.wave.len()), (SPEC_LEN, WAVE_LEN));
    }
    let err = network_output(DemucsOut {
        first: wave(),
        second: wave(),
    })
    .expect_err("two rank-4 tensors");
    assert!(matches!(err, SeparateError::Output(_)));
    let err = network_output(DemucsOut {
        first: tensor(&[1, 4, 4, BINS, FRAMES], 5),
        second: wave(),
    })
    .expect_err("short data");
    assert!(matches!(err, SeparateError::Output(_)));
}

/// The spectrogram value (re, im) of one bin of one network frame, computed straight from the
/// definition: the window's samples from `t * HOP - 1536` (reflected at both ends), a periodic
/// Hann window, a DFT of 4096 points, scaled by 1/64.
fn reference_bin(x: &[f32], t: usize, bin: usize) -> (f64, f64) {
    let last = i64::try_from(x.len() - 1).expect("fits");
    let (mut re, mut im) = (0.0_f64, 0.0_f64);
    for k in 0..4096_usize {
        let mut at = i64::try_from(t * 1024 + k).expect("fits") - 1536;
        if at < 0 {
            at = -at;
        }
        if at > last {
            at = 2 * last - at;
        }
        let sample = f64::from(x[usize::try_from(at).expect("inside")]);
        let phase = std::f64::consts::TAU * f64::from(u32::try_from(k).expect("fits")) / 4096.0;
        let window = 0.5 - 0.5 * phase.cos();
        let angle = phase * f64::from(u32::try_from(bin).expect("fits"));
        re += sample * window * angle.cos();
        im -= sample * window * angle.sin();
    }
    (re / 64.0, im / 64.0)
}

#[test]
fn every_frame_is_the_windowed_transform_of_the_reflected_signal() {
    let x = noise(SEGMENT, 11);
    let mut stft = Stft::new();
    let mut mag = vec![0.0; MAG_LEN];
    stft.analyse(&x, &mut mag, 0);
    // The first frames and the last ones reach past the window and see its reflection.
    for t in [0, 1, 2, 167, 333, 334, 335] {
        for bin in [0, 1, 37, 1000, 2047] {
            let (re, im) = reference_bin(&x, t, bin);
            let got_re = f64::from(mag[bin * FRAMES + t]);
            let got_im = f64::from(mag[BINS * FRAMES + bin * FRAMES + t]);
            assert!(
                (got_re - re).abs() < 2e-3,
                "re t={t} bin={bin}: {got_re} vs {re}"
            );
            assert!(
                (got_im - im).abs() < 2e-3,
                "im t={t} bin={bin}: {got_im} vs {im}"
            );
        }
    }
}

fn as_f64(n: usize) -> f64 {
    f64::from(u32::try_from(n).expect("fits"))
}

/// A network whose vocals are, in the time branch, a constant per window: 1 for the first call,
/// 3 for the second.
struct Steps(usize);

impl Network for Steps {
    fn run(&mut self, _: &[f32], _: &[f32]) -> Result<NetworkOutput, SeparateError> {
        self.0 += 1;
        let mut wave = vec![0.0; WAVE_LEN];
        let value = if self.0 == 1 { 1.0 } else { 3.0 };
        wave[6 * SEGMENT..].fill(value);
        Ok(NetworkOutput {
            spec: vec![0.0; SPEC_LEN],
            wave,
        })
    }
}

#[test]
fn overlapping_windows_are_blended_with_triangular_weights() {
    let frames = STRIDE + 100_000;
    let pcm = stereo(frames, 4);
    let out = separate(&pcm, &mut Steps(0), &ignore, &never).expect("separates");
    let at = |f: usize| out.samples[f * 2];
    // Only the first window: its value; only the second: its value.
    for f in [0, 1, 100_000, STRIDE - 1] {
        assert!((at(f) - 1.0).abs() < 1e-4, "frame {f}: {}", at(f));
    }
    for f in [SEGMENT, SEGMENT + 5, frames - 1] {
        assert!((at(f) - 3.0).abs() < 1e-4, "frame {f}: {}", at(f));
    }
    // In the overlap the first window's weight falls (SEGMENT - f) while the second's rises
    // (f - STRIDE + 1); the common divisor cancels.
    for f in [STRIDE, STRIDE + 1, STRIDE + 1000, 300_000, SEGMENT - 1] {
        let falling = as_f64(SEGMENT - f);
        let rising = as_f64(f - STRIDE + 1);
        let expected = (falling + 3.0 * rising) / (falling + rising);
        for c in 0..2 {
            let got = f64::from(out.samples[f * 2 + c]);
            assert!(
                (got - expected).abs() < 1e-4,
                "frame {f}: {got} vs {expected}"
            );
        }
    }
}

#[test]
fn a_network_is_refused_when_either_output_has_the_wrong_length() {
    let pcm = stereo(1000, 2);
    for (spec, wave) in [(SPEC_LEN, 3), (3, WAVE_LEN)] {
        let mut net = Broken(Ok(NetworkOutput {
            spec: vec![0.0; spec],
            wave: vec![0.0; wave],
        }));
        let err = separate(&pcm, &mut net, &ignore, &never).expect_err("wrong size");
        assert!(matches!(err, SeparateError::Output(_)), "{spec} {wave}");
    }
}
