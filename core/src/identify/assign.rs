//! The owner says which song it is (SPEC-assign): the search for what they typed, and what there is
//! to choose from in its answer.

use super::answer;
use super::choose::chosen_by_owner;
use super::text::{normalise, split_file_name};
use super::{IdentifyError, Identity, TOLERANCE_MS, phrase};

/// The most matches offered.
const MOST: usize = 10;

/// Two recordings alike in everything written are one when their lengths differ by less than this.
const SAME_LENGTH_MS: u64 = 1000;

/// A recording the owner can choose.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct AssignMatch {
    /// What the song is when they choose it.
    pub identity: Identity,
    /// The recording's length in milliseconds.
    pub length_ms: Option<u64>,
}

/// What the owner's search starts with.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct AssignNames {
    /// The title.
    pub title: String,
    /// The artist.
    pub artist: String,
}

/// The title and artist the page starts with (rule 2): each from its tag, else from the file's
/// name, which without an artist in it is the title.
#[uniffi::export]
#[must_use]
pub fn assign_start(title: Option<String>, artist: Option<String>, file_name: &str) -> AssignNames {
    let filled = |tag: Option<String>| tag.filter(|text| !text.trim().is_empty());
    let (from_artist, from_title) = split_file_name(file_name).unwrap_or_else(|| {
        let name = file_name
            .rsplit_once('.')
            .map_or(file_name, |(name, _)| name);
        (String::new(), name.to_owned())
    });
    AssignNames {
        title: filled(title).unwrap_or(from_title),
        artist: filled(artist).unwrap_or(from_artist),
    }
}

/// The `MusicBrainz` recording search for a title and an artist as typed (rule 2): every word up to
/// two letters off. The artist may be empty; `None` without a title.
#[uniffi::export]
#[must_use]
pub fn assign_query(title: &str, artist: &str) -> Option<String> {
    let recording = format!("recording:{}", words(title)?);
    Some(match words(artist) {
        Some(artist) => format!("{recording} AND artist:{artist}"),
        None => recording,
    })
}

/// The words of `name` as a clause, each required and up to two letters off; a name without a word,
/// such as "!!!", as it is. `None` when it is blank.
fn words(name: &str) -> Option<String> {
    let name = name.trim();
    let normal = normalise(name);
    // `MusicBrainz` does not index "&", which is compared as "and".
    let words: Vec<String> = normal
        .split(' ')
        .filter(|word| !word.is_empty() && *word != "and")
        .map(|word| format!("+{word}~"))
        .collect();
    match (words.is_empty(), name.is_empty()) {
        (false, _) => Some(format!("({})", words.join(" "))),
        (true, false) => Some(phrase(name)),
        (true, true) => None,
    }
}

/// The matches in the answer to [`assign_query`] for a file of `duration_ms` (rule 3): those of its
/// length first, else in `MusicBrainz`'s order, alike ones once, at most ten.
///
/// # Errors
///
/// `Answer` when the body is not a search answer.
#[uniffi::export]
pub fn assign_matches(
    search_body: &str,
    duration_ms: Option<u64>,
) -> Result<Vec<AssignMatch>, IdentifyError> {
    let mut all: Vec<AssignMatch> = answer::parse_recordings(search_body)?
        .iter()
        .filter(|recording| !recording.title.trim().is_empty())
        .map(|recording| AssignMatch {
            identity: chosen_by_owner(recording),
            length_ms: recording.length_ms,
        })
        .collect();
    all.sort_by_key(|found| match (found.length_ms, duration_ms) {
        (Some(length), Some(duration)) => length.abs_diff(duration) > TOLERANCE_MS,
        _ => true,
    });
    let mut matches: Vec<AssignMatch> = Vec::new();
    for found in all {
        if matches.len() < MOST && !matches.iter().any(|kept| alike(kept, &found)) {
            matches.push(found);
        }
    }
    Ok(matches)
}

/// Whether two matches look the same to the owner and would write the same.
fn alike(one: &AssignMatch, other: &AssignMatch) -> bool {
    let said = |found: &AssignMatch| {
        let release = found.identity.release.as_ref();
        (
            normalise(&found.identity.title),
            normalise(&found.identity.artist),
            release.map(|release| (normalise(&release.title), release.year)),
        )
    };
    let same_length = match (one.length_ms, other.length_ms) {
        (Some(a), Some(b)) => a.abs_diff(b) < SAME_LENGTH_MS,
        (a, b) => a == b,
    };
    same_length && said(one) == said(other)
}
