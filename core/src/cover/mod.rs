//! A good, right cover for every song (SPEC-cover): when a picture is good, better, too large or
//! the same as another. Fetching, decoding and shrinking are Kotlin's.

use std::fmt;

use crate::identify::text::normalise;
use crate::tags::cover_ok;

mod listing;
mod plan;

pub use listing::{ArchiveImage, parse_listing};
pub use plan::{
    AlbumCover, Comparison, CoverFacts, CoverStep, Fetched, OtherCover, ReleaseRef, StandIn, plan,
};

/// Why an answer of the archive could not be used.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
pub enum CoverError {
    /// The answer is not of the expected shape.
    Answer(String),
}

impl fmt::Display for CoverError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Answer(why) => write!(f, "unusable answer: {why}"),
        }
    }
}

impl std::error::Error for CoverError {}

/// A cover's size: its pixels and its bytes.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct Picture {
    /// Width in pixels.
    pub width: u32,
    /// Height in pixels.
    pub height: u32,
    /// Size of the encoded picture in bytes.
    pub bytes: u64,
}

/// Whether the cover meets the bar at the owner's step (rule 1).
#[uniffi::export]
#[must_use]
pub fn is_good(picture: &Picture, min_side: u32) -> bool {
    cover_ok(Some(picture.width), Some(picture.height), min_side)
}

/// Whether `new` is better than `old` (rule 2).
#[uniffi::export]
#[must_use]
pub fn is_better(new: &Picture, old: &Picture) -> bool {
    rank(new) > rank(old)
}

/// Square first, then the shorter side.
fn rank(picture: &Picture) -> (bool, u32) {
    (
        cover_ok(Some(picture.width), Some(picture.height), 0),
        picture.width.min(picture.height),
    )
}

/// Whether the cover is made smaller before it is kept (rule 6).
#[uniffi::export]
#[must_use]
pub fn is_too_large(picture: &Picture) -> bool {
    picture.width.max(picture.height) > MAX_SIDE || picture.bytes > MAX_BYTES
}

/// The longer side a kept cover may have, in pixels (rule 6).
pub const MAX_SIDE: u32 = 1200;

/// The size a kept cover may have, in bytes (rule 6): 1 MB, decimal.
pub const MAX_BYTES: u64 = 1_000_000;

/// How many bits two hashes of the same picture may differ in (rule 5).
const SAME_PICTURE_BITS: u32 = 10;

/// The difference hash of a picture from its 9 × 8 grey version (rule 5).
#[uniffi::export]
#[must_use]
pub fn picture_hash(grey_9x8: Vec<u8>) -> Option<u64> {
    if grey_9x8.len() != 72 {
        return None;
    }
    let mut hash = 0;
    let mut left = 0;
    for (index, value) in grey_9x8.into_iter().enumerate() {
        if index % 9 != 0 {
            hash = (hash << 1) | u64::from(value > left);
        }
        left = value;
    }
    Some(hash)
}

/// Whether two hashes are of the same picture (rule 5).
#[uniffi::export]
#[must_use]
pub const fn same_picture(a: u64, b: u64) -> bool {
    (a ^ b).count_ones() <= SAME_PICTURE_BITS
}

/// The album a song belongs to, for finding its album's other songs (rule 4): the album and the
/// album artist (else the artist), normalised as `identify` compares titles. `None` without an
/// album or without either artist.
#[uniffi::export]
#[must_use]
pub fn album_key(
    album: Option<String>,
    album_artist: Option<String>,
    artist: Option<String>,
) -> Option<String> {
    let filled = |text: Option<String>| {
        text.map(|text| normalise(&text))
            .filter(|text| !text.is_empty())
    };
    let album = filled(album)?;
    let artist = filled(album_artist).or_else(|| filled(artist))?;
    Some(format!("{album}\u{1f}{artist}"))
}

/// Whether a song for which no cover was found `misses` times, the last time on `last_day`, is
/// worked on again `today` (days since 1970-01-01): after 30 days, then never (rule 4).
#[uniffi::export]
#[must_use]
pub const fn fetch_again(misses: u32, last_day: i64, today: i64) -> bool {
    match misses {
        0 => true,
        1 => today >= last_day + FETCH_AGAIN_DAYS,
        _ => false,
    }
}

/// Days after which a song without a cover found is worked on once more.
const FETCH_AGAIN_DAYS: i64 = 30;
