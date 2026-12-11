//! The tempo of a song (SPEC-tempo 2, 4 and 11), on click tracks the tests build.

mod support;

use std::fs::File;
use std::io::{Cursor, Write};
use std::os::fd::AsRawFd;

use proptest::prelude::*;
use tiggidy_core::tempo::{TempoError, measure_tempo, measure_tempo_of, tempo_fits};

/// What a click track is built of.
#[derive(Clone, Copy)]
struct Clicks {
    bpm: u32,
    rate: u32,
    channels: u16,
    seconds: u32,
    /// How loud the noise under the clicks is, of 32767.
    noise: i32,
    /// The seconds without clicks.
    pause: (u32, u32),
}

const PLAIN: Clicks = Clicks {
    bpm: 120,
    rate: 44_100,
    channels: 1,
    seconds: 12,
    noise: 0,
    pause: (0, 0),
};

/// A number that looks random, the same for every run.
fn noise(state: &mut u32) -> i32 {
    *state ^= *state << 13;
    *state ^= *state >> 17;
    *state ^= *state << 5;
    i32::from(i16::from_ne_bytes([
        state.to_ne_bytes()[1],
        state.to_ne_bytes()[2],
    ]))
}

/// A FLAC with a burst of noise of 10 ms on every beat.
fn track(clicks: Clicks) -> Vec<u8> {
    let Clicks { bpm, rate, .. } = clicks;
    let mut state = 0x1234_5678;
    let mut samples = Vec::new();
    for frame in 0..u64::from(rate * clicks.seconds) {
        // Beat n starts at n * 60 * rate / bpm: the remainder is the distance to the last one.
        let since = frame * u64::from(bpm) % (60 * u64::from(rate)) / u64::from(bpm);
        let second = u32::try_from(frame / u64::from(rate)).expect("short");
        let paused = (clicks.pause.0..clicks.pause.1).contains(&second);
        let loud = if since < u64::from(rate / 100) && !paused {
            20_000
        } else {
            clicks.noise
        };
        let sample = i16::try_from(noise(&mut state) * loud / 32_768).expect("16 bits");
        samples.extend(std::iter::repeat_n(sample, usize::from(clicks.channels)));
    }
    support::flac_of(&samples, rate, clicks.channels)
}

fn measure(bytes: Vec<u8>) -> Result<Option<f64>, TempoError> {
    measure_tempo_of(Cursor::new(bytes), None)
}

/// The measurement is within 1 BPM of the track's tempo, or of half or double of it.
fn assert_measured(name: &str, clicks: Clicks) {
    let measured = measure(track(clicks)).expect(name).expect(name);
    let bpm = f64::from(clicks.bpm);
    assert!(
        [1.0, 0.5, 2.0]
            .iter()
            .any(|times| (measured - bpm * times).abs() <= 1.0),
        "{name}: {measured} for {bpm}"
    );
}

#[test]
fn click_tracks_are_measured_within_one_bpm() {
    for bpm in [60, 90, 128, 174, 200] {
        assert_measured("clicks", Clicks { bpm, ..PLAIN });
    }
}

#[test]
fn neither_the_rate_nor_the_channels_matter() {
    // Three channels heard as one would give a third of the tempo; two only half, which may pass.
    for (rate, channels) in [(48_000, 1), (44_100, 3), (48_000, 2), (22_050, 1)] {
        let name = format!("{rate} Hz, {channels} channels");
        let clicks = Clicks {
            bpm: 100,
            rate,
            channels,
            ..PLAIN
        };
        assert_measured(&name, clicks);
    }
}

#[test]
fn noise_under_the_clicks_and_a_pause_do_not_matter() {
    let noisy = Clicks {
        bpm: 95,
        noise: 600,
        ..PLAIN
    };
    assert_measured("noise", noisy);
    let paused = Clicks {
        bpm: 110,
        seconds: 32,
        pause: (12, 18),
        ..PLAIN
    };
    assert_measured("a pause", paused);
}

#[test]
fn at_140_it_is_140_and_not_the_143_of_a_grid() {
    let measured = measure(track(Clicks { bpm: 140, ..PLAIN }))
        .expect("decodes")
        .expect("a beat");
    assert!((measured - 140.0).abs() < 0.5, "{measured}");
}

#[test]
fn silence_and_a_moment_of_sound_have_no_tempo() {
    let silence = vec![0_i16; 44_100 * 12];
    assert_eq!(measure(support::flac_of(&silence, 44_100, 1)), Ok(None));
    let short = Clicks {
        seconds: 2,
        ..PLAIN
    };
    assert_eq!(measure(track(short)), Ok(None));
}

#[test]
fn opus_cannot_be_measured_and_damaged_files_say_so() {
    assert!(matches!(
        measure(support::opus()),
        Err(TempoError::Unsupported(_))
    ));
    assert!(matches!(
        measure(b"no audio at all".to_vec()),
        Err(TempoError::Damaged(_))
    ));
}

/// A temp file, removed on drop (also when the test panics).
struct Removed(std::path::PathBuf);

impl Drop for Removed {
    fn drop(&mut self) {
        let _ = std::fs::remove_file(&self.0);
    }
}

#[test]
fn a_song_is_measured_through_its_descriptor() {
    let path =
        Removed(std::env::temp_dir().join(format!("tiggidy-tempo-{}.flac", std::process::id())));
    let mut file = File::create(&path.0).expect("creates");
    file.write_all(&track(PLAIN)).expect("writes");
    let file = File::open(&path.0).expect("opens");
    let measured = measure_tempo(file.as_raw_fd());
    let bpm = measured.expect("decodes").expect("a beat");
    assert!((bpm - 120.0).abs() < 1.0, "{bpm}");
    assert!(matches!(measure_tempo(-1), Err(TempoError::Damaged(_))));
}

#[test]
fn the_errors_say_what_is_wrong() {
    let unsupported = TempoError::Unsupported("Opus".to_owned());
    assert_eq!(unsupported.to_string(), "cannot be measured: Opus");
    let damaged = TempoError::Damaged("cut".to_owned());
    assert_eq!(damaged.to_string(), "cannot be read: cut");
}

#[test]
fn a_value_fits_within_four_percent_of_one_half_and_double() {
    for (file, fits) in [
        (95, false),
        (96, true),
        (100, true),
        (104, true),
        (105, false),
        (47, false),
        (48, true),
        (52, true),
        (53, false),
        (191, false),
        (192, true),
        (208, true),
        (209, false),
        // Three times and a third are deviations (owner).
        (300, false),
        (33, false),
        (0, false),
    ] {
        assert_eq!(tempo_fits(file, 100.0), fits, "{file}");
    }
}

proptest! {
    #[test]
    fn a_value_fits_itself_its_half_and_its_double(bpm in 1_u32..1000) {
        let measured = f64::from(bpm);
        prop_assert!(tempo_fits(bpm, measured));
        prop_assert!(tempo_fits(bpm, measured / 2.0));
        prop_assert!(tempo_fits(bpm, measured * 2.0));
    }
}
