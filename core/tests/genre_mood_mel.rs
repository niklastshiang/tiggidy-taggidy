//! The 96 mel bands the genre and mood models take (SPEC-genre-mood, "First" 2), against the
//! values Essentia gives for the same signals (`scripts/build_mel_fixtures.py`, which builds the
//! signals of this file from the same whole numbers).

use tiggidy_core::genre_mood::mel::{BANDS, MelBands, Rows, rows_of};

/// How far a band may be from Essentia's, in the bands' own unit (`log10(1 + 10000 * energy)`).
/// The saved values are rounded to five decimals; both sides count in 32 bits.
const CLOSE: f32 = 0.001;

/// One sample: `number / of`, both exact in 32 bits.
fn sample(number: i32, of: f32) -> f32 {
    f32::from(i16::try_from(number).expect("a sample fits 16 bits")) / of
}

/// A sawtooth of 440 Hz, half as loud as can be.
fn saw() -> Vec<f32> {
    (0..4096_i64)
        .map(|n| {
            let turn = i32::try_from(n * 440 * 65_536 / 16_000 % 65_536).unwrap();
            sample(turn - 32_768, 65_536.0)
        })
        .collect()
}

/// A triangle wave that rises from 49 Hz to 7.8 kHz.
fn sweep() -> Vec<f32> {
    let mut phase = 0;
    (0..8192)
        .map(|n| {
            phase = (phase + 200 + n * 31_800 / 8192) % 65_536;
            let height = if phase < 32_768 {
                phase - 16_384
            } else {
                49_152 - phase
            };
            sample(height, 32_768.0)
        })
        .collect()
}

/// Quiet noise of 1,000 samples, which ends inside a frame.
fn noise() -> Vec<f32> {
    let mut state = 1_u32;
    (0..1000)
        .map(|_| {
            state = state.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
            let high = i32::from(u16::try_from(state >> 16).unwrap());
            sample(high - 32_768, 327_680.0)
        })
        .collect()
}

/// One sample as loud as can be in silence.
fn click() -> Vec<f32> {
    (0..600)
        .map(|n| sample(if n == 300 { 32_767 } else { 0 }, 32_767.0))
        .collect()
}

/// Essentia's rows for the signal of that name.
fn essentia(name: &str) -> Vec<Vec<f64>> {
    let saved: serde_json::Value =
        serde_json::from_str(include_str!("data/genre_mood/mel.json")).unwrap();
    saved[name]
        .as_array()
        .unwrap()
        .iter()
        .map(|row| {
            row.as_array()
                .unwrap()
                .iter()
                .map(|v| v.as_f64().unwrap())
                .collect()
        })
        .collect()
}

/// The largest distance between the core's rows and Essentia's; panics when their shapes differ.
fn distance(name: &str, samples: &[f32]) -> f64 {
    let ours = MelBands::new().rows(samples);
    let theirs = essentia(name);
    assert_eq!(ours.len(), theirs.len(), "{name}: rows");
    let mut worst = 0.0_f64;
    for (row, saved) in ours.iter().zip(&theirs) {
        assert_eq!(saved.len(), BANDS, "{name}: bands");
        for (band, value) in row.iter().zip(saved) {
            worst = worst.max((f64::from(*band) - value).abs());
        }
    }
    worst
}

#[test]
fn a_sawtooth_gives_essentias_bands() {
    let worst = distance("saw", &saw());
    assert!(worst < f64::from(CLOSE), "off by {worst}");
}

#[test]
fn a_sweep_through_every_band_gives_essentias_bands() {
    let worst = distance("sweep", &sweep());
    assert!(worst < f64::from(CLOSE), "off by {worst}");
}

#[test]
fn noise_that_ends_inside_a_frame_gives_essentias_bands() {
    let worst = distance("noise", &noise());
    assert!(worst < f64::from(CLOSE), "off by {worst}");
}

#[test]
fn a_click_gives_essentias_bands() {
    let worst = distance("click", &click());
    assert!(worst < f64::from(CLOSE), "off by {worst}");
}

#[test]
fn the_saved_values_are_not_all_alike() {
    // A guard for the tests above: the signals reach from silence to loud bands.
    let all: Vec<f64> = ["saw", "sweep", "noise", "click"]
        .iter()
        .flat_map(|name| essentia(name))
        .flatten()
        .collect();
    assert_eq!(all.len(), (15 + 31 + 3 + 2) * BANDS);
    assert!(all.iter().any(|v| *v > 3.0) && all.iter().any(|v| *v < 0.01));
}

#[test]
fn a_row_starts_every_256_samples_and_the_last_one_reaches_the_end() {
    let rows = |samples: usize| MelBands::new().rows(&vec![0.25; samples]).len();
    assert_eq!(
        [0, 1, 512, 513, 768, 769, 1000, 1024, 1025].map(rows),
        [0, 1, 1, 2, 2, 3, 3, 3, 4]
    );
}

#[test]
fn silence_is_zero_in_every_band() {
    let rows = MelBands::new().rows(&[0.0; 2048]);
    assert_eq!(rows.len(), 7);
    assert!(rows.iter().flatten().all(|band| *band == 0.0));
}

#[test]
fn the_same_ear_hears_a_second_signal_as_a_fresh_one_does() {
    let mut ear = MelBands::new();
    ear.rows(&saw());
    assert_eq!(ear.rows(&noise()), MelBands::new().rows(&noise()));
}

/// The rows of `samples` when they come in pieces of `piece`.
fn in_pieces(samples: &[f32], piece: usize) -> Vec<[f32; BANDS]> {
    let mut rows = Rows::new();
    let mut out = Vec::new();
    for part in samples.chunks(piece) {
        rows.hear(part, |row| out.push(*row));
        assert!(rows.held() <= 512, "more than a frame is kept");
    }
    rows.finish(|row| out.push(*row));
    assert_eq!(rows.held(), 0);
    out
}

#[test]
fn audio_in_pieces_gives_the_rows_of_the_whole() {
    let whole = MelBands::new().rows(&sweep());
    assert_eq!(in_pieces(&sweep(), 100), whole);
    assert_eq!(in_pieces(&sweep(), 5000), whole);
    // Pieces that end where a frame ends: the last frame is still the last row only once.
    assert_eq!(in_pieces(&sweep(), 256), whole);
    assert_eq!(in_pieces(&noise(), 512), MelBands::new().rows(&noise()));
}

#[test]
fn no_audio_in_pieces_gives_no_row() {
    assert_eq!(in_pieces(&[], 100), [] as [[f32; BANDS]; 0]);
}

#[test]
fn the_count_of_rows_is_known_from_the_count_of_samples() {
    for samples in [0_u16, 1, 511, 512, 513, 768, 769, 1000, 1024, 1025, 8192] {
        let rows = MelBands::new().rows(&vec![0.5; usize::from(samples)]).len();
        assert_eq!(
            rows_of(u64::from(samples)),
            u64::try_from(rows).unwrap(),
            "{samples}"
        );
    }
}
