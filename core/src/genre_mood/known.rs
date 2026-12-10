//! The genres `MusicBrainz` knows for a song (SPEC-genre-mood 3 and 5): the votes read out of a
//! lookup answer (`inc=genres`, of a recording or of a release group), and the one to three names
//! chosen from the recording's and the group's.

use std::collections::HashSet;

use serde_json::Value;

use super::hear::GenreError;
use super::names::{is_never, key, spelling_of};
use crate::tags::is_top_category;

/// At most this many genres are given.
const MOST: usize = 3;
/// Words that stay in lower case inside a name that `MusicBrainz` writes in lower case, unless
/// they begin it (`spikes/genre-mood/names.py`).
const SMALL: [&str; 12] = [
    "and", "of", "the", "in", "de", "del", "la", "y", "n", "'n'", "n'", "à",
];
/// Words, and parts of words between "-" or "/", that are written as they are here.
const SPECIAL: [(&str, &str); 20] = [
    ("uk", "UK"),
    ("us", "US"),
    ("edm", "EDM"),
    ("idm", "IDM"),
    ("ebm", "EBM"),
    ("r&b", "R&B"),
    ("dj", "DJ"),
    ("mpb", "MPB"),
    ("aor", "AOR"),
    ("nwobhm", "NWOBHM"),
    ("hi-nrg", "Hi-NRG"),
    ("nrg", "NRG"),
    ("oi!", "Oi!"),
    ("rnb", "RnB"),
    ("nyc", "NYC"),
    ("2-step", "2-Step"),
    ("k-pop", "K-Pop"),
    ("j-pop", "J-Pop"),
    ("c-pop", "C-Pop"),
    ("lo-fi", "Lo-Fi"),
];

/// A genre of an answer and how many voted for it.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Votes {
    /// The genre's name as `MusicBrainz` writes it, in lower case.
    pub name: String,
    pub votes: u32,
}

/// Reads the genres of a `MusicBrainz` lookup answer made with `inc=genres`, a recording's or a
/// release group's, in the order the answer has them.
///
/// The caller checks the HTTP status first: the body of an error (`{"error": ...}`) has no list of
/// genres and is a `BadAnswer`. A count below 0 is read as 0 votes.
///
/// # Errors
///
/// `BadAnswer` when the text is not JSON, is no object with a list `genres`, or a genre in it has
/// no name or a count that is no whole number (or too big).
#[uniffi::export]
pub fn read_genres(answer: &str) -> Result<Vec<Votes>, GenreError> {
    let bad = |why: &str| GenreError::BadAnswer(why.to_owned());
    let answer: Value = serde_json::from_str(answer)
        .map_err(|error| GenreError::BadAnswer(format!("not JSON: {error}")))?;
    let list = answer
        .get("genres")
        .and_then(Value::as_array)
        .ok_or_else(|| bad("no list of genres"))?;
    list.iter()
        .map(|genre| {
            let name = genre.get("name").and_then(Value::as_str);
            let votes = genre
                .get("count")
                .and_then(Value::as_i64)
                .and_then(|count| u32::try_from(count.max(0)).ok());
            match (name, votes) {
                (Some(name), Some(votes)) => Ok(Votes {
                    name: name.to_owned(),
                    votes,
                }),
                _ => Err(bad("a genre without a name or a number of votes")),
            }
        })
        .collect()
}

/// A genre as the table sees it.
enum Class {
    /// A top category or a name that is never taken.
    Left,
    /// A genre of the table, in its spelling.
    Table(String),
    /// Any other genre of `MusicBrainz`, in title case.
    Other(String),
}

impl Class {
    /// The name that is written, empty for none.
    fn written(&self) -> &str {
        match self {
            Self::Left => "",
            Self::Table(name) | Self::Other(name) => name,
        }
    }
}

fn classify(name: &str) -> Class {
    if is_top_category(name) || is_never(name) {
        Class::Left
    } else if let Some(spelt) = spelling_of(name) {
        Class::Table(spelt.to_owned())
    } else {
        Class::Other(title_case(name))
    }
}

/// `MusicBrainz` writes its genres in lower case, the table in title case.
fn title_case(name: &str) -> String {
    let big = |part: &str| {
        let mut chars = part.chars();
        chars
            .next()
            .map_or_default(|first| first.to_uppercase().chain(chars).collect::<String>())
    };
    let special = |word: &str| {
        SPECIAL
            .iter()
            .find(|(plain, _)| *plain == word)
            .map(|(_, spelt)| (*spelt).to_owned())
    };
    name.split_whitespace()
        .enumerate()
        .map(|(place, word)| {
            if let Some(spelt) = special(word) {
                spelt
            } else if place > 0 && SMALL.contains(&word) {
                word.to_owned()
            } else {
                word.split('/')
                    .map(|part| {
                        part.split('-')
                            .map(|piece| special(piece).unwrap_or_else(|| big(piece)))
                            .collect::<Vec<_>>()
                            .join("-")
                    })
                    .collect::<Vec<_>>()
                    .join("/")
            }
        })
        .collect::<Vec<_>>()
        .join(" ")
}

/// The genres of one list that are precise, by votes (the most first, equal votes by name), each
/// name once: those of the table, and the others.
fn precise(list: &[Votes]) -> (Vec<String>, Vec<String>) {
    let mut voted: Vec<(u32, Class)> = list
        .iter()
        .filter(|genre| genre.votes > 0)
        .map(|genre| (genre.votes, classify(&genre.name)))
        .collect();
    voted.sort_by(|(a, first), (b, second)| {
        b.cmp(a).then_with(|| first.written().cmp(second.written()))
    });
    let (mut table, mut other) = (Vec::new(), Vec::new());
    let mut seen = HashSet::new();
    for (_, class) in voted {
        let (Class::Table(name) | Class::Other(name)) = &class else {
            continue;
        };
        if !seen.insert(key(name)) {
            continue;
        }
        match class {
            Class::Table(name) => table.push(name),
            Class::Other(name) => other.push(name),
            Class::Left => {}
        }
    }
    (table, other)
}

/// Whether `list` has a genre of the table that was voted for (rule 3: the group is asked only when
/// the recording has none).
#[uniffi::export]
#[must_use]
pub fn has_table_genre(list: &[Votes]) -> bool {
    !precise(list).0.is_empty()
}

/// The 0 to 3 names of a song by what `MusicBrainz` knows (rules 3 and 5), the most voted first.
/// The first of these lists that is not empty is used: the recording's genres of the table (its
/// styles and the owner's, in the table's spelling); else the group's genres of the table; else
/// the recording's other genres, in title case; else the group's other ones. So a genre outside
/// the table never stands beside one of the table. Top categories and the names that are never
/// taken are not given, and neither is a genre nobody voted for.
#[uniffi::export]
#[must_use]
pub fn known_genres(recording: &[Votes], group: &[Votes]) -> Vec<String> {
    let (recording_table, recording_other) = precise(recording);
    let (group_table, group_other) = precise(group);
    [recording_table, group_table, recording_other, group_other]
        .into_iter()
        .find(|names| !names.is_empty())
        .unwrap_or_default()
        .into_iter()
        .take(MOST)
        .collect()
}
