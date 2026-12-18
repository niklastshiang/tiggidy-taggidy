//! The genres `MusicBrainz` gave for a song, beside the genre the file has (SPEC-suggestions 3,
//! task genre-mood-11).

use super::names::key;
use crate::tags::{genre_values, is_top_category};

/// The genres to suggest in place of the file's: `musicbrainz` (as `known_genres` gave them) when
/// the file has a precise genre and none of its values is one of them; else none.
///
/// A file with no genre, or only top categories, has a gap, which fills or mends and is no
/// business of this. Spelling is none (`names::key`: case, spacing, punctuation, "&", "n" and
/// "and"), and one value that agrees among several is no difference. The app has no tree of
/// genres, so a narrower or wider one differs.
#[uniffi::export]
#[must_use]
pub fn differing_genres(file_genre: Option<String>, musicbrainz: Vec<String>) -> Vec<String> {
    let Some(file_genre) = file_genre else {
        return Vec::new();
    };
    let values: Vec<String> = genre_values(&file_genre)
        .into_iter()
        .filter(|value| !is_top_category(value))
        .map(|value| key(&value))
        .collect();
    if values.is_empty() || musicbrainz.iter().any(|name| values.contains(&key(name))) {
        return Vec::new();
    }
    musicbrainz
}
