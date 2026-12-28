//! Whether two files sound the same (SPEC-duplicates rule 1): Chromaprint's fingerprint of the
//! first 120 s, compared on the phone. The numbers are those of `spikes/duplicates/RESULTS.md`.

use std::collections::HashSet;

use crate::audio::{AudioError, decode_head};
use crate::identify::fingerprint::{SECONDS, fingerprint_of};
use crate::quality::check::QualityError;
use crate::tags::fd::duplicate;

/// The largest share of bits, in per cent, two fingerprints of one recording differ in. In the spike
/// other encodings of a song differed by 6.8 % at most, the same song 1 % faster by 14.5 % at
/// least, and two different songs by 31 % at least.
const MOST_DIFFERENT_PERCENT: u64 = 10;

/// How far two fingerprints are moved against each other, in items of 0.124 s: the silence one
/// file may have before the song, as far as the lengths may differ.
const MOST_SHIFT: usize = 17;

/// Items looked at before a shift is given up: a tenth of the work for songs that are not alike.
const FIRST_LOOK: usize = 96;
/// The share of differing bits of [`FIRST_LOOK`] at which a shift is given up, in per cent.
const GIVE_UP_PERCENT: u64 = 25;

/// The fewest items of a fingerprint that say something: about 8 s of sound.
const FEWEST_ITEMS: usize = 48;

/// The fingerprint of the song open as `fd`, four bytes an item; `None` when there is nothing in it
/// to compare: too short, or silence or one tone, which all sound alike.
///
/// # Errors
///
/// `Unsupported` for a file the core cannot decode, `Io` when the descriptor cannot be used.
#[uniffi::export]
pub fn sound_print(fd: i32) -> Result<Option<Vec<u8>>, QualityError> {
    let file = duplicate(fd).map_err(|error| QualityError::Io(error.to_string()))?;
    let pcm = match decode_head(file, None, SECONDS) {
        Ok(source) => source.pcm,
        Err(AudioError::Empty) => return Ok(None),
        Err(error) => return Err(QualityError::Unsupported(error.to_string())),
    };
    let print = fingerprint_of(&pcm).unwrap_or_default();
    Ok(says_something(&print).then(|| pack(&print)))
}

/// Whether a fingerprint can tell songs apart: long enough, and not the same item again and again.
/// (Music of the spike had 86 % different items at least, silence and a sine one.)
#[must_use]
pub fn says_something(print: &[u32]) -> bool {
    let different: HashSet<u32> = print.iter().copied().collect();
    print.len() >= FEWEST_ITEMS && different.len() * 2 >= print.len()
}

/// A fingerprint as it is kept.
#[must_use]
pub fn pack(print: &[u32]) -> Vec<u8> {
    print.iter().flat_map(|item| item.to_le_bytes()).collect()
}

/// A kept fingerprint; `None` for bytes that are none.
#[must_use]
pub fn unpack(bytes: &[u8]) -> Option<Vec<u32>> {
    let (items, rest) = bytes.as_chunks::<4>();
    (rest.is_empty() && !items.is_empty())
        .then(|| items.iter().map(|item| u32::from_le_bytes(*item)).collect())
}

/// Whether two fingerprints are of one recording: at some shift the bits that lie over each other
/// differ in no more than [`MOST_DIFFERENT_PERCENT`], over three quarters of the shorter one at
/// least.
#[must_use]
pub fn same(a: &[u32], b: &[u32]) -> bool {
    let needed = (a.len().min(b.len()) * 3).div_ceil(4).max(1);
    (0..=MOST_SHIFT).any(|shift| {
        let after = |x: &[u32], y: &[u32]| x.get(shift..).is_some_and(|x| lie_over(x, y, needed));
        after(a, b) || (shift > 0 && after(b, a))
    })
}

/// Whether the items of `a` and `b` that lie over each other are at least `needed` and alike.
fn lie_over(a: &[u32], b: &[u32], needed: usize) -> bool {
    let items = a.len().min(b.len());
    if items < needed {
        return false;
    }
    let differ = |from: usize, to: usize| -> u64 {
        a[from..to]
            .iter()
            .zip(&b[from..to])
            .map(|(x, y)| u64::from((x ^ y).count_ones()))
            .sum()
    };
    let percent_of = |items: usize, percent: u64| items as u64 * 32 * percent;
    let first = FIRST_LOOK.min(items);
    let begun = differ(0, first);
    begun * 100 <= percent_of(first, GIVE_UP_PERCENT)
        && (begun + differ(first, items)) * 100 <= percent_of(items, MOST_DIFFERENT_PERCENT)
}
