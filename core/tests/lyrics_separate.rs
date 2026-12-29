//! The STFT of `HTD_16k`, its inverse and the chunks, with fake networks (SPEC-lyrics-speed 1 to 3).

use std::cell::{Cell, RefCell};

use tiggidy_core::audio::Pcm;
use tiggidy_core::lyrics::separate::{
    BINS, CHUNK, FRAMES, Network, SPEC_LEN, SeparateError, Stft, chunk_count, separate,
};
use tiggidy_core::models::ModelError;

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

/// Sound below the network's highest bin (only such sound comes back): four sines, shifted in phase
/// by `seed`.
fn tonal(n: usize, seed: usize) -> Vec<f32> {
    let mut out = vec![0.0; n];
    for (bin, amplitude) in [(37, 0.3), (411, 0.2), (1203, 0.2), (1500, 0.1)] {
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
fn htd_inverse_gives_a_low_sound_back() {
    let mut stft = Stft::new();
    let mut spec = vec![0.0; SPEC_LEN];
    let (left, right) = (tonal(CHUNK, 7), tonal(CHUNK, 9));
    stft.analyse(&left, &mut spec, 0);
    stft.analyse(&right, &mut spec, 1);
    let mut out = vec![0.0; CHUNK];
    for (channel, x) in [&left, &right].into_iter().enumerate() {
        stft.synthesise(&spec, channel, &mut out);
        // At the ends the reflected signal has a kink, which reaches above the network's bins.
        let inside = 4096..CHUNK - 4096;
        let diff = max_diff(&x[inside.clone()], &out[inside]);
        assert!(diff < 1e-4, "channel {channel} differs by {diff}");
        let edges = max_diff(x, &out);
        assert!(
            edges < 0.2,
            "channel {channel} differs by {edges} at the ends"
        );
    }
}

#[test]
fn a_sound_above_the_networks_bins_is_gone() {
    let mut stft = Stft::new();
    let mut spec = vec![0.0; SPEC_LEN];
    stft.analyse(&sine(CHUNK, 1800, 0.5), &mut spec, 0);
    let mut out = vec![1.0; CHUNK];
    stft.synthesise(&spec, 0, &mut out);
    let left = max_diff(&out[4096..CHUNK - 4096], &vec![0.0; CHUNK - 8192]);
    assert!(left < 1e-4, "{left} is left");
}

#[test]
fn htd_stft_has_torchs_unscaled_height() {
    let mut stft = Stft::new();
    let mut spec = vec![0.0; SPEC_LEN];
    stft.analyse(&sine(CHUNK, 100, 1.0), &mut spec, 0);
    stft.analyse(&sine(CHUNK, 300, 0.5), &mut spec, 1);
    let at = |plane: usize, bin: usize| spec[(plane * BINS + bin) * FRAMES + 150];
    // A sine of amplitude A on a bin: half of A times the window's sum, 4096 / 2.
    let left = at(0, 100).hypot(at(1, 100));
    let right = at(2, 300).hypot(at(3, 300));
    assert!((left - 1024.0).abs() < 0.5, "left {left}");
    assert!((right - 512.0).abs() < 0.5, "right {right}");
    // Neither is in the other's planes.
    assert!(at(2, 100).hypot(at(3, 100)) < 0.5);
    assert!(at(0, 300).hypot(at(1, 300)) < 0.5);
}

/// The value (re, im) of one bin of one frame, straight from the definition: the window's samples
/// from `t * 1024 - 2048`, reflected at both ends, a periodic Hann window, a DFT of 4096 points.
fn reference_bin(x: &[f32], t: usize, bin: usize) -> (f64, f64) {
    let last = i64::try_from(x.len() - 1).expect("fits");
    let (mut re, mut im) = (0.0_f64, 0.0_f64);
    for k in 0..4096_usize {
        let mut at = i64::try_from(t * 1024 + k).expect("fits") - 2048;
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
    (re, im)
}

#[test]
fn every_frame_is_the_windowed_transform_of_the_reflected_signal() {
    let x = noise(CHUNK, 11);
    let mut stft = Stft::new();
    let mut spec = vec![0.0; SPEC_LEN];
    stft.analyse(&x, &mut spec, 0);
    // The first frames and the last ones reach past the chunk and see its reflection.
    for t in [0, 1, 2, 167, 333, 334, 335] {
        for bin in [0, 1, 37, 1000, 1535] {
            let (re, im) = reference_bin(&x, t, bin);
            let got_re = f64::from(spec[bin * FRAMES + t]);
            let got_im = f64::from(spec[(BINS + bin) * FRAMES + t]);
            assert!(
                (got_re - re).abs() < 0.13,
                "re t={t} bin={bin}: {got_re} vs {re}"
            );
            assert!(
                (got_im - im).abs() < 0.13,
                "im t={t} bin={bin}: {got_im} vs {im}"
            );
        }
    }
}

/// `frames` frames of stereo sound the network's bins can carry, both sides different.
fn low_stereo(frames: usize) -> Pcm {
    let (left, right) = (tonal(frames, 3), tonal(frames, 5));
    stereo(
        left.into_iter()
            .zip(right)
            .flat_map(<[f32; 2]>::from)
            .collect(),
    )
}

/// A network that gives back what `answer` makes of its input.
struct Fake<F> {
    answer: F,
    calls: usize,
}

impl<F: FnMut(&[f32]) -> Result<Vec<f32>, SeparateError>> Network for Fake<F> {
    fn run(&mut self, spec: &[f32]) -> Result<Vec<f32>, SeparateError> {
        self.calls += 1;
        (self.answer)(spec)
    }
}

fn fake<F: FnMut(&[f32]) -> Result<Vec<f32>, SeparateError>>(answer: F) -> Fake<F> {
    Fake { answer, calls: 0 }
}

fn stereo(samples: Vec<f32>) -> Pcm {
    Pcm {
        samples,
        rate: 44_100,
        channels: 2,
    }
}

fn never() -> bool {
    false
}

fn ignore(_: u32, _: u32) {}

#[test]
fn htd_chunks_do_not_overlap_and_the_output_has_the_songs_length() {
    for (frames, chunks) in [(0, 0), (1, 1), (CHUNK, 1), (CHUNK + 1, 2)] {
        assert_eq!(chunk_count(frames), chunks);
        let pcm = low_stereo(frames);
        let mut net = fake(|spec| Ok(spec.to_vec()));
        let out = separate(&pcm, &mut net, &ignore, &never).expect("separates");
        assert_eq!((out.rate, out.channels), (44_100, 2));
        assert_eq!(out.samples.len(), frames * 2);
        assert_eq!(net.calls, chunks, "{frames} frames");
    }
    // Every chunk stands alone: the second one's answer reaches no sample of the first.
    let pcm = low_stereo(CHUNK + 50_000);
    let mut second = false;
    let mut net = fake(|spec| {
        let answer = if second {
            vec![0.0; SPEC_LEN]
        } else {
            spec.to_vec()
        };
        second = true;
        Ok(answer)
    });
    let out = separate(&pcm, &mut net, &ignore, &never).expect("separates");
    let inside = 2 * 4096..2 * (CHUNK - 4096);
    let diff = max_diff(&pcm.samples[inside.clone()], &out.samples[inside]);
    assert!(diff < 1e-3, "the first chunk differs by {diff}");
    assert!(out.samples[2 * CHUNK..].iter().all(|s| *s == 0.0));
    assert!(
        out.samples[2 * (CHUNK - 100)..2 * CHUNK]
            .iter()
            .any(|s| s.abs() > 0.05)
    );
}

#[test]
fn the_last_chunk_is_filled_with_zeros() {
    let pcm = low_stereo(CHUNK + 50_000);
    let seen = RefCell::new(Vec::new());
    let mut net = fake(|spec| {
        seen.borrow_mut().push(spec.to_vec());
        Ok(spec.to_vec())
    });
    separate(&pcm, &mut net, &ignore, &never).expect("separates");
    let seen = seen.borrow();
    // Frame 100 (102,400 samples in) lies after the song's end, frame 10 before it.
    let energy = |t: usize| -> f32 {
        (0..4 * BINS)
            .map(|row| seen[1][row * FRAMES + t].abs())
            .sum()
    };
    assert!(energy(10) > 1.0);
    assert!(energy(100) < 1e-6, "{}", energy(100));
}

#[test]
fn progress_counts_chunks_and_cancel_between_chunks_stops() {
    let pcm = stereo(vec![0.1; 2 * (2 * CHUNK + 5)]);
    let seen = RefCell::new(Vec::new());
    let mut net = fake(|spec| Ok(spec.to_vec()));
    let progress = |done, total| seen.borrow_mut().push((done, total));
    separate(&pcm, &mut net, &progress, &never).expect("separates");
    assert_eq!(*seen.borrow(), vec![(1, 3), (2, 3), (3, 3)]);

    let mut net = fake(|spec| Ok(spec.to_vec()));
    let asked = Cell::new(0);
    let result = separate(&pcm, &mut net, &ignore, &|| {
        asked.set(asked.get() + 1);
        asked.get() > 1
    });
    assert_eq!(result, Err(SeparateError::Cancelled));
    assert_eq!(net.calls, 1);
    assert!(SeparateError::Cancelled.to_string().contains("cancelled"));
}

#[test]
fn audio_that_is_not_44100_stereo_is_refused() {
    for (rate, channels) in [(16_000, 2), (44_100, 1)] {
        let pcm = Pcm {
            samples: vec![0.0; 10],
            rate,
            channels,
        };
        let mut net = fake(|spec| Ok(spec.to_vec()));
        let err = separate(&pcm, &mut net, &ignore, &never).expect_err("rejected");
        assert!(matches!(err, SeparateError::Input(_)));
        assert!(err.to_string().contains("44100"));
        assert_eq!(net.calls, 0);
    }
}

#[test]
fn htd_network_output_of_another_size_is_an_error() {
    let pcm = stereo(vec![0.1; 2000]);
    for len in [0, SPEC_LEN - 1, SPEC_LEN + 1] {
        let mut net = fake(|_| Ok(vec![0.0; len]));
        let err = separate(&pcm, &mut net, &ignore, &never).expect_err("wrong size");
        assert!(matches!(err, SeparateError::Output(_)), "{len}: {err:?}");
        assert!(err.to_string().contains("unexpected"));
    }
}

#[test]
fn a_failing_network_passes_through() {
    let pcm = stereo(vec![0.1; 2000]);
    let failed = SeparateError::from(ModelError::Run("boom".into()));
    let mut net = fake(|_| Err(failed.clone()));
    let got = separate(&pcm, &mut net, &ignore, &never);
    assert_eq!(got, Err(failed.clone()));
    assert!(failed.to_string().contains("boom"));
}
