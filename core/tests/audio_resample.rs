//! `resample` and `decode` on generated signals: length, timing, frequency, aliasing, channels.

mod support;

use std::f64::consts::TAU;
use std::io::Cursor;

use tiggidy_core::audio::{AudioError, Pcm, Target, decode, resample};

/// An index or count as a float, without a lossy cast.
fn f(n: usize) -> f64 {
    f64::from(u32::try_from(n).expect("test signals are short"))
}

/// A float rounded to the nearest whole index.
fn index_of(x: f64) -> usize {
    format!("{x:.0}")
        .parse()
        .expect("a small non-negative number")
}

fn f32_of(x: f64) -> f32 {
    format!("{x:.9}").parse().expect("a float")
}

/// `frames` frames at `rate` where every sample is `value(t)`, `t` in seconds.
fn signal(rate: u32, frames: usize, value: impl Fn(f64) -> f64) -> Pcm {
    Pcm {
        samples: (0..frames)
            .map(|i| f32_of(value(f(i) / f64::from(rate))))
            .collect(),
        rate,
        channels: 1,
    }
}

fn sine(freq: f64, rate: u32, frames: usize) -> Pcm {
    signal(rate, frames, |t| 0.5 * (TAU * freq * t).sin())
}

fn rms(samples: &[f32]) -> f64 {
    let sum: f64 = samples.iter().map(|&s| f64::from(s).powi(2)).sum();
    (sum / f(samples.len())).sqrt()
}

fn zero_crossings(samples: &[f32]) -> usize {
    samples
        .windows(2)
        .filter(|w| (w[0] < 0.0) != (w[1] < 0.0))
        .count()
}

fn out_frames(pcm: &Pcm) -> usize {
    pcm.samples.len() / usize::from(pcm.channels)
}

#[test]
fn lengths_are_exact_and_rounded() {
    for (rate, frames, to, expected) in [
        (44_100, 44_100, 16_000, 16_000),
        (48_000, 48_000, 16_000, 16_000),
        (48_000, 48_000, 44_100, 44_100),
        (44_100, 12_345, 16_000, 4_479),
        (48_000, 12_345, 16_000, 4_115),
        (22_050, 22_050, 44_100, 44_100),
        (16_000, 100, 44_100, 276),
    ] {
        let out = resample(sine(440.0, rate, frames), to).expect("resamples");
        assert_eq!(
            out_frames(&out),
            expected,
            "{rate} -> {to}, {frames} frames"
        );
        assert_eq!((out.rate, out.channels), (to, 1));
    }
}

#[test]
fn the_same_rate_keeps_every_sample() {
    let pcm = sine(440.0, 44_100, 44_100);
    let at = pcm.samples.as_ptr();
    assert_eq!(resample(pcm.clone(), 44_100).expect("passes"), pcm);
    assert_eq!(resample(pcm, 44_100).expect("passes").samples.as_ptr(), at);
}

#[test]
fn a_sine_burst_keeps_its_start() {
    let rate = 44_100;
    let start = rate as usize / 4; // 0.25 s of silence
    let pcm = signal(rate, rate as usize, |t| {
        if t < 0.25 {
            0.0
        } else {
            0.5 * (TAU * 440.0 * (t - 0.25)).sin()
        }
    });
    let first = |p: &Pcm| p.samples.iter().position(|s| s.abs() > 0.1).expect("burst");
    let out = resample(pcm.clone(), 16_000).expect("resamples");
    let (before, after) = (first(&pcm), first(&out));
    let shift = f(after) / 16_000.0 - f(before) / 44_100.0;
    eprintln!(
        "burst: input start {start}, first above 0.1 at {before} -> {after}, shift {shift:e} s = {:.3} output samples",
        shift * 16_000.0
    );
    assert!((shift * 16_000.0).abs() <= 1.0);
}

#[test]
fn a_click_lands_where_it_belongs() {
    for (rate, to, at) in [
        (44_100, 16_000, 20_000),
        (48_000, 16_000, 24_000),
        (48_000, 44_100, 10_000),
    ] {
        let mut pcm = signal(rate, 48_000, |_| 0.0);
        pcm.samples[at] = 1.0;
        let out = resample(pcm, to).expect("resamples");
        let peak = out
            .samples
            .iter()
            .enumerate()
            .max_by(|a, b| a.1.abs().total_cmp(&b.1.abs()))
            .map(|(i, _)| i)
            .expect("not empty");
        let expected = index_of(f(at) * f64::from(to) / f64::from(rate));
        eprintln!("click {rate}->{to}: expected {expected}, peak at {peak}");
        assert!(peak.abs_diff(expected) <= 1);
    }
}

#[test]
fn one_kilohertz_keeps_frequency_and_amplitude() {
    let input = sine(1000.0, 44_100, 44_100);
    let out = resample(input.clone(), 16_000).expect("resamples");
    let crossings = zero_crossings(&out.samples);
    let ratio = rms(&out.samples[2000..14_000]) / rms(&input.samples[5000..39_000]);
    eprintln!("1 kHz: {crossings} zero crossings, RMS ratio {ratio:.5}");
    assert!(crossings.abs_diff(2000) <= 2);
    assert!((ratio - 1.0).abs() < 0.02);
}

#[test]
fn a_tone_above_nyquist_is_filtered_out() {
    let input = sine(10_000.0, 44_100, 44_100);
    let out = resample(input.clone(), 16_000).expect("resamples");
    let ratio = rms(&out.samples) / rms(&input.samples);
    eprintln!("10 kHz at 16 kHz: RMS ratio {ratio:.6}");
    assert!(ratio < 0.05);
}

#[test]
fn stereo_keeps_both_channels() {
    let (left, right) = (sine(440.0, 44_100, 44_100), sine(1000.0, 44_100, 44_100));
    let pcm = Pcm {
        samples: left
            .samples
            .iter()
            .zip(&right.samples)
            .flat_map(|(&l, &r)| [l, r])
            .collect(),
        rate: 44_100,
        channels: 2,
    };
    let out = resample(pcm.clone(), 16_000).expect("resamples");
    assert_eq!(
        (out.rate, out.channels, out_frames(&out)),
        (16_000, 2, 16_000)
    );
    let l: Vec<f32> = out.samples.iter().step_by(2).copied().collect();
    let r: Vec<f32> = out.samples.iter().skip(1).step_by(2).copied().collect();
    assert!(zero_crossings(&l).abs_diff(880) <= 2);
    assert!(zero_crossings(&r).abs_diff(2000) <= 2);
    assert!((rms(&l[2000..14_000]) / rms(&left.samples[5000..39_000]) - 1.0).abs() < 0.02);
    assert!((rms(&r[2000..14_000]) / rms(&right.samples[5000..39_000]) - 1.0).abs() < 0.02);
}

#[test]
fn empty_input_gives_empty_output() {
    let empty = Pcm {
        samples: Vec::new(),
        rate: 44_100,
        channels: 2,
    };
    let out = resample(empty, 16_000).expect("resamples");
    assert_eq!((out.samples.len(), out.rate, out.channels), (0, 16_000, 2));
}

#[test]
fn a_rate_or_channel_count_of_zero_is_refused_whichever_it_is() {
    for (rate, to_rate, channels) in [(0, 16_000, 1), (44_100, 0, 1), (44_100, 16_000, 0)] {
        let pcm = Pcm {
            samples: vec![0.0; 100],
            rate,
            channels,
        };
        let result = resample(pcm, to_rate);
        assert!(
            matches!(&result, Err(AudioError::Unreadable(why)) if why.contains("is 0")),
            "{rate} to {to_rate} with {channels} channels: {result:?}"
        );
    }
}

#[test]
fn decode_converts_a_stereo_flac_to_speech() {
    let (bytes, _) = support::flac_sine(440.0, 1.0, 44_100, 2);
    let decoded = decode(Cursor::new(bytes), Some("flac"), Target::Speech).expect("decodes");
    assert_eq!((decoded.pcm.rate, decoded.pcm.channels), (16_000, 1));
    assert_eq!(decoded.pcm.samples.len(), 16_000);
    assert_eq!((decoded.source_rate, decoded.source_channels), (44_100, 2));
    assert_eq!((decoded.skipped_packets, decoded.leading_offset_ms), (0, 0));
    assert!(rms(&decoded.pcm.samples[2000..14_000]) > 0.1);
}

#[test]
fn decode_keeps_a_stereo_flac_for_separation() {
    let (bytes, expected) = support::flac_sine(440.0, 1.0, 44_100, 2);
    let decoded = decode(Cursor::new(bytes), Some("flac"), Target::Separation).expect("decodes");
    assert_eq!((decoded.pcm.rate, decoded.pcm.channels), (44_100, 2));
    assert_eq!(decoded.pcm.samples.len(), 2 * 44_100);
    assert_eq!((decoded.source_rate, decoded.source_channels), (44_100, 2));
    let as_f32: Vec<f32> = expected.iter().map(|&s| f32::from(s) / 32768.0).collect();
    assert_eq!(decoded.pcm.samples, as_f32);
}

#[test]
fn decode_upmixes_and_resamples_a_mono_flac_for_separation() {
    let (bytes, _) = support::flac_sine(440.0, 1.0, 22_050, 1);
    let decoded = decode(Cursor::new(bytes), Some("flac"), Target::Separation).expect("decodes");
    assert_eq!((decoded.pcm.rate, decoded.pcm.channels), (44_100, 2));
    assert_eq!(decoded.pcm.samples.len(), 2 * 44_100);
    assert_eq!((decoded.source_rate, decoded.source_channels), (22_050, 1));
}

#[test]
fn decode_passes_unsupported_through() {
    for target in [Target::Speech, Target::Separation] {
        assert_eq!(
            decode(Cursor::new(support::opus()), Some("opus"), target).unwrap_err(),
            AudioError::Unsupported("Opus".to_owned())
        );
    }
}
