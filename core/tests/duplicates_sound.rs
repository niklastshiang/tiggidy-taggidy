//! The sound of two files (SPEC-duplicates rule 1), over sound the tests build.

mod support;

use std::fs::File;
use std::io::Write;
use std::os::fd::AsRawFd;

use tiggidy_core::duplicates::sound::{pack, same, says_something, sound_print, unpack};
use tiggidy_core::quality::check::QualityError;

const RATE: u32 = 11_025;

/// Chords that change every half second, other ones for every `seed`.
fn tune(seed: u32, seconds: u32) -> Vec<i16> {
    let mut state = seed.wrapping_mul(0x9E37_79B9) | 1;
    let mut samples = Vec::new();
    for _ in 0..seconds * 2 {
        let mut notes = Vec::new();
        for _ in 0..4 {
            state ^= state << 13;
            state ^= state >> 17;
            state ^= state << 5;
            notes.push(110.0 * 2_f64.powf(f64::from(state % 48) / 12.0));
        }
        for n in 0..RATE / 2 {
            let at = f64::from(n) / f64::from(RATE);
            let sum: f64 = notes
                .iter()
                .map(|hz| (at * hz * std::f64::consts::TAU).sin())
                .sum();
            samples.push(support::rounded(sum * 4_000.0));
        }
    }
    samples
}

fn print_of(bytes: &[u8]) -> Result<Option<Vec<u8>>, QualityError> {
    let mut file = tempfile();
    file.write_all(bytes).expect("written");
    sound_print(file.as_raw_fd())
}

/// A file that is gone when it is closed.
fn tempfile() -> File {
    use std::sync::atomic::{AtomicU32, Ordering};
    static NEXT: AtomicU32 = AtomicU32::new(0);
    let name = format!(
        "tiggidy-duplicates-{}-{}",
        std::process::id(),
        NEXT.fetch_add(1, Ordering::Relaxed)
    );
    let path = std::env::temp_dir().join(name);
    let file = File::options()
        .read(true)
        .write(true)
        .create_new(true)
        .open(&path)
        .expect("created");
    std::fs::remove_file(path).expect("removed");
    file
}

fn heard(samples: &[i16]) -> Vec<u32> {
    let bytes = print_of(&support::flac_of(samples, RATE, 1))
        .expect("decodes")
        .expect("says something");
    unpack(&bytes).expect("a fingerprint")
}

#[test]
fn a_song_is_known_again_quieter_and_after_a_silence() {
    let samples = tune(1, 30);
    let song = heard(&samples);
    assert!(same(&song, &song));
    let quieter: Vec<i16> = samples.iter().map(|sample| sample / 3).collect();
    assert!(same(&song, &heard(&quieter)));
    let mut later = vec![0; RATE as usize * 3 / 2];
    later.extend(&samples);
    let later = heard(&later);
    assert!(same(&song, &later) && same(&later, &song));
}

#[test]
fn another_song_is_not() {
    assert!(!same(&heard(&tune(1, 30)), &heard(&tune(2, 30))));
}

#[test]
fn silence_a_tone_and_a_jingle_say_nothing() {
    let silence = support::flac_of(&vec![0; RATE as usize * 20], RATE, 1);
    assert_eq!(print_of(&silence), Ok(None));
    let (tone, _) = support::flac_sine(440.0, 20.0, RATE, 1);
    assert_eq!(print_of(&tone), Ok(None));
    let jingle = support::flac_of(&tune(1, 4), RATE, 1);
    assert_eq!(print_of(&jingle), Ok(None));
    let instant = support::flac_of(&tune(1, 1), RATE, 1);
    assert_eq!(print_of(&instant), Ok(None));
}

#[test]
fn what_the_core_cannot_decode_is_unsupported_and_a_bad_descriptor_an_error() {
    for bytes in [support::opus(), b"no sound at all".to_vec(), Vec::new()] {
        assert!(matches!(
            print_of(&bytes),
            Err(QualityError::Unsupported(_))
        ));
    }
    assert!(matches!(sound_print(-1), Err(QualityError::Io(_))));
}

/// Items of which no two are alike, and the same with every `nth` bit turned over.
fn numbers(items: u32) -> Vec<u32> {
    (1..=items).map(|n| n.wrapping_mul(0x9E37_79B9)).collect()
}

/// `print` with `bits` of the 320 bits of every ten items turned over.
fn with_errors(print: &[u32], bits: u32) -> Vec<u32> {
    print
        .iter()
        .enumerate()
        .map(|(at, item)| {
            let at = u32::try_from(at % 10).expect("small");
            let here = bits / 10 + u32::from(at < bits % 10);
            item ^ ((1_u32 << here) - 1)
        })
        .collect()
}

#[test]
fn a_tenth_of_the_bits_may_differ() {
    let print = numbers(200);
    assert!(same(&print, &with_errors(&print, 32)));
    assert!(!same(&print, &with_errors(&print, 33)));
}

#[test]
fn two_seconds_may_lie_before_a_song_and_three_quarters_must_lie_over_each_other() {
    let print = numbers(200);
    let after = |items: usize| [vec![0xAAAA_AAAA; items], print.clone()].concat();
    assert!(same(&print, &after(17)) && same(&after(17), &print));
    assert!(!same(&print, &after(18)) && !same(&after(18), &print));
    // A short piece at the start of a longer one is all there; the lengths are compared elsewhere.
    assert!(same(&print, &print[..60]));
    // Of 40 items 30 must lie over the other's.
    let all = numbers(60);
    assert!(same(&all[10..50], &all[..40]));
    assert!(!same(&all[11..51], &all[..40]));
    assert!(!same(&[], &print) && !same(&print, &[]));
}

#[test]
fn a_fingerprint_is_kept_as_bytes() {
    let print = [1, 0x0102_0304, u32::MAX];
    assert_eq!(pack(&print)[4..8], [4, 3, 2, 1]);
    assert_eq!(unpack(&pack(&print)).as_deref(), Some(&print[..]));
    assert_eq!(unpack(&[]), None);
    assert_eq!(unpack(&[1, 2, 3, 4, 5]), None);
}

#[test]
fn half_of_the_items_must_be_different_ones() {
    assert!(says_something(&numbers(48)));
    assert!(!says_something(&numbers(47)));
    let twice = [numbers(30), numbers(30)].concat();
    assert!(says_something(&twice));
    let more = [numbers(29), numbers(29), numbers(1), numbers(1)].concat();
    assert!(!says_something(&more));
}
