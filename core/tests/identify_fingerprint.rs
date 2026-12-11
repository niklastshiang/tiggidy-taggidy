//! The fingerprint of a song (SPEC-identify rule 4, identify-9): `audio`'s decoder, the first
//! 120 s, Chromaprint's default algorithm, compressed and encoded as `fpcalc` prints it.

mod support;

use std::fs::File;
use std::io::Cursor;
use std::os::fd::AsRawFd;
use std::path::PathBuf;

use serde_json::Value;
use tiggidy_core::audio::{AudioError, decode_head};
use tiggidy_core::identify::IdentifyError;
use tiggidy_core::identify::fingerprint::{compress, fingerprint, raw_fingerprint};

/// `fpcalc` 1.5.1's raw and compressed fingerprint of `music_like(30, 44_100, 2)` as a FLAC
/// (`the_probe_is_the_file_fpcalc_was_given` below; README.md in the folder says how it was made).
fn fpcalc_probe() -> (Vec<u32>, String) {
    let text = std::fs::read_to_string(concat!(
        env!("CARGO_MANIFEST_DIR"),
        "/tests/data/identify/fpcalc_probe.json"
    ))
    .expect("the probe's fingerprint is there");
    let probe: Value = serde_json::from_str(&text).expect("JSON");
    let raw = probe["raw"]
        .as_array()
        .expect("raw")
        .iter()
        .map(|item| u32::try_from(item.as_u64().expect("a number")).expect("32 bits"))
        .collect();
    (
        raw,
        probe["compressed"].as_str().expect("compressed").to_owned(),
    )
}

fn probe_flac() -> Vec<u8> {
    support::flac_of(&support::music_like(30, 44_100, 2), 44_100, 2)
}

/// The share of bits that differ between two fingerprints of the same length.
fn bit_error(a: &[u32], b: &[u32]) -> f64 {
    let differing: u32 = a.iter().zip(b).map(|(x, y)| (x ^ y).count_ones()).sum();
    f64::from(differing) / (32.0 * f64::from(u32::try_from(a.len()).expect("short")))
}

#[test]
fn the_head_of_a_song_is_its_first_seconds() {
    let samples = support::music_like(3, 8_000, 2);
    let head = decode_head(
        Cursor::new(support::flac_of(&samples, 8_000, 2)),
        Some("flac"),
        1,
    )
    .expect("decodes");
    let expected: Vec<f32> = samples[..16_000]
        .iter()
        .map(|&s| f32::from(s) / 32768.0)
        .collect();
    assert_eq!(head.pcm.samples, expected);
}

#[test]
fn a_song_shorter_than_the_head_decodes_whole() {
    let samples = support::music_like(1, 8_000, 1);
    let head = decode_head(
        Cursor::new(support::flac_of(&samples, 8_000, 1)),
        Some("flac"),
        5,
    )
    .expect("decodes");
    assert_eq!(head.pcm.samples.len(), samples.len());
}

#[test]
fn the_fingerprint_is_close_to_fpcalcs_of_the_same_file() {
    let (theirs, _) = fpcalc_probe();
    let ours = raw_fingerprint(Cursor::new(probe_flac()), Some("flac")).expect("fingerprints");
    assert_eq!(ours.len(), theirs.len());
    // identify-1 saw 0.3 % to 2.0 % on real songs, and the same AcoustID answer for every one.
    let error = bit_error(&ours, &theirs);
    assert!(error < 0.03, "bit error {error}");
}

#[test]
fn the_compression_is_fpcalcs_to_the_byte() {
    let (raw, compressed) = fpcalc_probe();
    assert_eq!(compress(&raw), compressed);
}

#[test]
fn only_the_first_120_seconds_count() {
    let long = support::music_like(125, 11_025, 1);
    let head = &long[..120 * 11_025];
    let of = |samples: &[i16]| {
        raw_fingerprint(
            Cursor::new(support::flac_of(samples, 11_025, 1)),
            Some("flac"),
        )
        .expect("fingerprints")
    };
    assert_eq!(of(&long), of(head));
}

#[test]
fn opus_has_no_fingerprint() {
    assert_eq!(
        raw_fingerprint(Cursor::new(support::opus()), Some("opus")),
        Err(IdentifyError::Audio(format!(
            "{}",
            AudioError::Unsupported("Opus".to_owned())
        ))),
    );
}

/// A temp file, removed on drop (also when the test panics).
struct Removed(PathBuf);

impl Drop for Removed {
    fn drop(&mut self) {
        let _ = std::fs::remove_file(&self.0);
    }
}

#[test]
fn a_song_is_fingerprinted_through_its_descriptor() {
    let path = Removed(
        std::env::temp_dir().join(format!("tiggidy-fingerprint-{}.flac", std::process::id())),
    );
    std::fs::write(&path.0, probe_flac()).expect("writes");
    let file = File::open(&path.0).expect("opens");
    let through_fd = fingerprint(file.as_raw_fd());
    let raw = raw_fingerprint(Cursor::new(probe_flac()), Some("flac")).expect("fingerprints");
    assert_eq!(through_fd, Ok(compress(&raw)));
}

/// FNV-1a over the bytes, 64 bits.
fn fnv1a(bytes: &[u8]) -> u64 {
    bytes.iter().fold(0xcbf2_9ce4_8422_2325, |hash, &b| {
        (hash ^ u64::from(b)).wrapping_mul(0x0100_0000_01b3)
    })
}

/// The probe built now is the file `fpcalc` was given; when the builder changed, the new probe is
/// written to the temp folder for `fpcalc` (README.md in `tests/data/identify/`).
#[test]
fn the_probe_is_the_file_fpcalc_was_given() {
    let text = std::fs::read_to_string(concat!(
        env!("CARGO_MANIFEST_DIR"),
        "/tests/data/identify/fpcalc_probe.json"
    ))
    .expect("the probe's fingerprint is there");
    let probe: Value = serde_json::from_str(&text).expect("JSON");
    let bytes = probe_flac();
    let hash = format!("{:016x}", fnv1a(&bytes));
    if probe["flac_fnv1a64"].as_str() != Some(hash.as_str()) {
        let path = std::env::temp_dir().join("tiggidy-fpcalc-probe.flac");
        std::fs::write(&path, &bytes).expect("writes");
        panic!(
            "the probe changed ({hash}); fingerprint {} with fpcalc again",
            path.display()
        );
    }
}

/// Review of release 3, finding 2: `AcoustID` refuses the empty fingerprint of a sound of one or
/// two seconds, so there is none to ask with.
#[test]
fn a_sound_too_short_for_a_fingerprint_has_none() {
    for seconds in [1, 2] {
        let flac = support::flac_of(&support::music_like(seconds, 44_100, 2), 44_100, 2);
        let result = raw_fingerprint(Cursor::new(flac), None);
        assert!(
            matches!(result, Err(IdentifyError::Audio(_))),
            "{seconds} s: {result:?}"
        );
    }
}
