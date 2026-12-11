//! `check_audio` on files the tests build (SPEC-quality-check, rules 2 and 7).

mod onnx;
mod support;

use std::fs::File;
use std::io::{Cursor, Write};
use std::os::fd::AsRawFd;

use rustfft::FftPlanner;
use rustfft::num_complex::Complex;
use support::Packet::{Damaged, Unsupported, Whole};
use tiggidy_core::quality::check::{QualityError, check_audio, check_audio_of};
use tiggidy_core::quality::{DeepCheck, Light, Reason, quality_verdict};
use tiggidy_core::tags::{Codec, FileFacts};

const RATE: u32 = 44_100;

/// White noise of the length of 2^`power` samples, every bin above `edge_hz` zeroed, as 16-bit.
fn noise_below(edge_hz: f64, power: u32) -> Vec<i16> {
    let n = 1_usize << power;
    let mut state: u32 = 0x1234_5678;
    let mut spectrum: Vec<Complex<f64>> = (0..n)
        .map(|_| {
            state ^= state << 13;
            state ^= state >> 17;
            state ^= state << 5;
            Complex::new(f64::from(state >> 8) / 8_388_608.0 - 1.0, 0.0)
        })
        .collect();
    let mut planner = FftPlanner::<f64>::new();
    planner.plan_fft_forward(n).process(&mut spectrum);
    let bin_hz = f64::from(RATE) / f64::from(u32::try_from(n).expect("fits"));
    for (k, bin) in spectrum.iter_mut().enumerate() {
        let k = u32::try_from(k.min(n - k)).expect("fits");
        if f64::from(k) * bin_hz > edge_hz {
            *bin = Complex::new(0.0, 0.0);
        }
    }
    planner.plan_fft_inverse(n).process(&mut spectrum);
    let n = f64::from(u32::try_from(n).expect("fits"));
    spectrum
        .iter()
        .map(|c| support::rounded((c.re / n * 8_000.0).clamp(-32_000.0, 32_000.0)))
        .collect()
}

fn flac_facts() -> FileFacts {
    FileFacts {
        codec: Codec::Flac,
        audio_bitrate_kbps: Some(900),
        sample_rate_hz: Some(RATE),
        bit_depth: Some(16),
        channels: Some(1),
    }
}

fn check(bytes: Vec<u8>, hint: &str) -> Result<DeepCheck, QualityError> {
    check_audio_of(Cursor::new(bytes), Some(hint))
}

fn parts(deep: &DeepCheck) -> (Option<u32>, u32, bool) {
    match deep {
        DeepCheck::Checked {
            cutoff_hz,
            damaged,
            unreadable,
        } => (*cutoff_hz, *damaged, *unreadable),
        DeepCheck::NotChecked => panic!("expected a check"),
    }
}

#[test]
fn noise_low_passed_at_16_khz_ends_there_and_is_red() {
    let bytes = support::flac_of(&noise_below(16_000.0, 21), RATE, 1);
    let deep = check(bytes, "flac").expect("checks");
    let (cutoff, damaged, unreadable) = parts(&deep);
    let hz = cutoff.expect("an edge");
    assert!(hz.abs_diff(16_000) <= 500, "{hz}");
    assert_eq!((damaged, unreadable), (0, false));
    let verdict = quality_verdict(&flac_facts(), deep);
    assert_eq!(verdict.light, Light::Red);
    assert_eq!(
        verdict.reasons,
        vec![Reason::LowCutoff { hz, like_kbps: 128 }]
    );
}

#[test]
fn noise_low_passed_at_21_khz_is_neither_red_nor_yellow() {
    let bytes = support::flac_of(&noise_below(21_000.0, 21), RATE, 1);
    let deep = check(bytes, "flac").expect("checks");
    let (cutoff, damaged, _) = parts(&deep);
    assert_eq!(damaged, 0);
    assert!(cutoff.is_none_or(|hz| hz > 19_000), "{cutoff:?}");
    assert_eq!(quality_verdict(&flac_facts(), deep).light, Light::Green);
}

#[test]
fn a_short_song_is_checked_over_all_of_it() {
    let samples = noise_below(16_000.0, 18);
    let bytes = support::flac_of(&samples[..5 * RATE as usize], RATE, 1);
    let (cutoff, damaged, unreadable) = parts(&check(bytes, "flac").expect("checks"));
    let hz = cutoff.expect("an edge");
    assert!(hz.abs_diff(16_000) <= 500, "{hz}");
    assert_eq!((damaged, unreadable), (0, false));
}

#[test]
fn a_song_too_short_for_one_spectrum_has_no_cutoff() {
    let bytes = support::flac_of(&noise_below(16_000.0, 12)[..4_000], RATE, 1);
    assert_eq!(
        parts(&check(bytes, "flac").expect("checks")),
        (None, 0, false)
    );
}

#[test]
fn damaged_frames_are_counted() {
    let (bytes, _) = support::flac_sine_damaged_frames(440.0, 30.0, RATE, 2, &[5, 200]);
    let (_, damaged, unreadable) = parts(&check(bytes, "flac").expect("checks"));
    assert_eq!((damaged, unreadable), (2, false));
}

#[test]
fn a_mostly_damaged_file_is_unreadable() {
    let mut kinds = vec![(1024, Whole)];
    kinds.extend((0..5).map(|n| (1024, if n % 2 == 0 { Unsupported } else { Damaged })));
    let deep = check(support::m4a_of_kinds(&kinds), "m4a").expect("checks");
    assert_eq!(parts(&deep), (None, 0, true));
    assert_eq!(quality_verdict(&flac_facts(), deep).light, Light::Red);
}

#[test]
fn a_file_without_audio_is_unreadable() {
    assert_eq!(
        parts(&check(b"not audio at all".to_vec(), "flac").expect("checks")),
        (None, 0, true)
    );
}

#[test]
fn opus_cannot_be_checked() {
    assert!(matches!(
        check(support::opus(), "opus"),
        Err(QualityError::Unsupported(_))
    ));
}

/// A PCM WAV of 16-bit mono samples with a valid RIFF header, written here.
fn wav_of(samples: &[i16], rate: u32) -> Vec<u8> {
    let data_len = u32::try_from(samples.len() * 2).expect("fits");
    let mut wav = Vec::new();
    wav.extend_from_slice(b"RIFF");
    wav.extend_from_slice(&(36 + data_len).to_le_bytes());
    wav.extend_from_slice(b"WAVEfmt ");
    wav.extend_from_slice(&16_u32.to_le_bytes());
    wav.extend_from_slice(&1_u16.to_le_bytes());
    wav.extend_from_slice(&1_u16.to_le_bytes());
    wav.extend_from_slice(&rate.to_le_bytes());
    wav.extend_from_slice(&(rate * 2).to_le_bytes());
    wav.extend_from_slice(&2_u16.to_le_bytes());
    wav.extend_from_slice(&16_u16.to_le_bytes());
    wav.extend_from_slice(b"data");
    wav.extend_from_slice(&data_len.to_le_bytes());
    for sample in samples {
        wav.extend_from_slice(&sample.to_le_bytes());
    }
    wav
}

#[test]
fn a_wav_cannot_be_checked() {
    let wav = wav_of(&noise_below(16_000.0, 16), RATE);
    assert!(matches!(
        check(wav.clone(), "wav"),
        Err(QualityError::Unsupported(_))
    ));
    // The file's own bytes tell, not the extension.
    assert!(matches!(
        check(wav, "flac"),
        Err(QualityError::Unsupported(_))
    ));
}

#[test]
fn random_bytes_are_unreadable_not_unsupported() {
    let mut state: u32 = 0x9E37_79B9;
    let bytes: Vec<u8> = (0..4096)
        .map(|_| {
            state ^= state << 13;
            state ^= state >> 17;
            state ^= state << 5;
            state.to_le_bytes()[0]
        })
        .collect();
    assert_eq!(
        parts(&check(bytes, "mp3").expect("checks")),
        (None, 0, true)
    );
}

#[test]
fn the_verdict_of_a_wav_that_was_not_checked_is_unchanged() {
    let facts = FileFacts {
        codec: Codec::Other,
        audio_bitrate_kbps: Some(705),
        sample_rate_hz: Some(RATE),
        bit_depth: Some(16),
        channels: Some(1),
    };
    let verdict = quality_verdict(&facts, DeepCheck::NotChecked);
    assert!(!verdict.reasons.contains(&Reason::Unreadable));
    assert_ne!(verdict.light, Light::Red);
}

#[test]
fn a_descriptor_that_is_not_open_is_an_error() {
    assert!(matches!(check_audio(-1), Err(QualityError::Io(_))));
}

#[test]
fn the_descriptor_gives_the_same_as_the_bytes() {
    let bytes = support::flac_of(&noise_below(16_000.0, 20), RATE, 1);
    let path = onnx::test_dir("quality-check").join("song.flac");
    File::create(&path)
        .expect("creates")
        .write_all(&bytes)
        .expect("writes");
    let file = File::open(&path).expect("opens");
    assert_eq!(
        check_audio(file.as_raw_fd()).expect("checks"),
        check(bytes, "flac").expect("checks")
    );
}
