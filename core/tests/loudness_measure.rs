//! The loudness of a song (SPEC-more-tags 7 and 10), on tones whose loudness is known: a sine near
//! 1 kHz in both channels of a stereo file is as loud in LUFS as its level in dBFS (EBU Tech 3341),
//! and in one channel 3.01 LU less (ITU-R BS.1770).

mod support;

use std::fs::File;
use std::io::{Cursor, Write};
use std::os::fd::AsRawFd;

use tiggidy_core::loudness::{LoudnessError, measure_loudness, measure_loudness_of};
use tiggidy_core::tags::TrackGain;

/// The gain for the support sine (20,000 of 32,768, so -4.29 dBFS) in stereo: -18 + 4.29.
const STEREO_GAIN: i32 = -1371;

/// The support sine's highest sample in millionths of full scale.
const PEAK: u32 = 610_352;

fn measure(bytes: Vec<u8>) -> Result<Option<TrackGain>, LoudnessError> {
    measure_loudness_of(Cursor::new(bytes), None)
}

/// The gain is within a tenth of a decibel of `expected`, the tolerance of EBU Tech 3341.
fn assert_gain(name: &str, found: Option<TrackGain>, expected: i32) {
    assert_near(name, found, expected, 10);
}

fn assert_near(name: &str, found: Option<TrackGain>, expected: i32, off: u32) {
    let found = found.expect(name);
    assert!(
        found.gain.abs_diff(expected) <= off,
        "{name}: {found:?} for {expected}"
    );
    assert!(found.peak.abs_diff(PEAK) <= 200, "{name}: {found:?}");
}

#[test]
fn a_tone_of_known_loudness_gets_its_gain_at_every_rate_and_in_mono() {
    for rate in [22_050, 44_100, 48_000, 96_000] {
        let (stereo, _) = support::flac_sine(997.0, 3.0, rate, 2);
        assert_gain(
            &format!("stereo, {rate}"),
            measure(stereo).expect("measures"),
            STEREO_GAIN,
        );
    }
    let (mono, _) = support::flac_sine(997.0, 3.0, 44_100, 1);
    assert_gain("mono", measure(mono).expect("measures"), STEREO_GAIN + 301);
}

/// The gate leaves quiet parts out: a pause does not make a song quieter.
#[test]
fn a_pause_does_not_change_the_loudness() {
    let (_, tone) = support::flac_sine(997.0, 15.0, 44_100, 2);
    let mut samples = tone.clone();
    samples.extend(std::iter::repeat_n(0_i16, tone.len()));
    let found = measure(support::flac_of(&samples, 44_100, 2)).expect("measures");
    assert_gain("with a pause", found, STEREO_GAIN);
}

#[test]
fn a_song_half_as_loud_gets_six_decibels_more() {
    let music = support::music_like(4, 44_100, 2);
    let half: Vec<i16> = music.iter().map(|sample| sample / 2).collect();
    let gain = |samples: &[i16]| {
        measure(support::flac_of(samples, 44_100, 2))
            .expect("measures")
            .expect("a gain")
            .gain
    };
    let more = gain(&half) - gain(&music);
    assert!((more - 602).abs() <= 3, "{more}");
}

#[test]
fn silence_and_a_song_too_short_have_no_loudness() {
    let silence = support::flac_of(&vec![0; 44_100 * 2 * 2], 44_100, 2);
    assert_eq!(measure(silence), Ok(None));
    let (short, _) = support::flac_sine(997.0, 0.3, 44_100, 2);
    assert_eq!(measure(short), Ok(None));
}

#[test]
fn a_format_without_a_decoder_and_a_file_that_is_no_song_are_told_apart() {
    assert!(matches!(
        measure(support::opus()),
        Err(LoudnessError::Unsupported(_))
    ));
    assert!(measure(b"not a song at all".to_vec()).is_err());
}

#[test]
fn a_damaged_frame_does_not_end_the_measurement() {
    let (bytes, _) = support::flac_sine_damaged(997.0, 4.0, 44_100, 2, 10);
    let found = measure(bytes).expect("measures");
    // The frame's 93 ms are missing or silent in a few of the 0.4 s blocks.
    assert_near("one damaged frame", found, STEREO_GAIN, 25);
}

#[test]
fn a_descriptor_is_measured_and_stays_open() {
    let path = std::env::temp_dir().join(format!("tiggidy-loudness-{}.flac", std::process::id()));
    let (bytes, _) = support::flac_sine(997.0, 1.0, 44_100, 2);
    File::create(&path)
        .and_then(|mut file| file.write_all(&bytes))
        .expect("writes");
    let file = File::open(&path).expect("opens");
    std::fs::remove_file(&path).expect("removes");
    let first = measure_loudness(file.as_raw_fd()).expect("measures");
    assert_gain("descriptor", first, STEREO_GAIN);
    // The descriptor is the caller's: a second measurement gives the same.
    assert_eq!(measure_loudness(file.as_raw_fd()), Ok(first));
    assert!(matches!(
        measure_loudness(-1),
        Err(LoudnessError::Damaged(_))
    ));
}
