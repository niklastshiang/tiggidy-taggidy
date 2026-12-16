//! A title and an artist to suggest for a song that seems to carry the wrong ones (SPEC-names 6, 7).

use super::answer::{self, Recording};
use super::text::{artist_names, credit_names, normalise};
use super::{IdentifyError, Identity, SongClues, TOLERANCE_MS, Via, phrase};

/// Why a name is suggested.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum SuggestionKind {
    /// The song has this artist as its title and this title as its artist.
    Swapped,
    /// The song's title, artist or both are a letter or two off.
    Misspelt,
    /// The song was recognised by its sound alone, under another name than its tags.
    Heard,
}

/// A title and an artist a service knows, for the owner to use or not.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Suggestion {
    /// The title as the service writes it.
    pub title: String,
    /// The artist credit as the service writes it.
    pub artist: String,
    /// Why it is suggested.
    pub kind: SuggestionKind,
}

/// The most letters a name may be off by.
const MAX_LETTERS: usize = 2;

/// A name may be off by one letter in this many.
const LETTERS_PER_MISTAKE: usize = 5;

/// The song's title and artist tags, trimmed; `None` unless both are filled.
fn tags(clues: &SongClues) -> Option<(&str, &str)> {
    Some((
        filled(clues.title.as_deref())?,
        filled(clues.artist.as_deref())?,
    ))
}

fn filled(tag: Option<&str>) -> Option<&str> {
    tag.map(str::trim).filter(|text| !text.is_empty())
}

/// The one more `MusicBrainz` search for a song the first did not find (rule 7): recordings of the
/// song's length whose title and artist have the tags' words, each up to two letters off, or the
/// tags swapped. `None` without a title, an artist and a length, or when one has no word.
#[uniffi::export]
#[must_use]
pub fn suggestion_query(clues: &SongClues) -> Option<String> {
    let (title, artist) = tags(clues)?;
    let duration = clues.duration_ms?;
    // `MusicBrainz` does not index "&", which is compared as "and".
    let words = |name: &str| -> Option<String> {
        let name = normalise(name);
        let words: Vec<String> = name
            .split(' ')
            .filter(|word| !word.is_empty() && *word != "and")
            .map(|word| format!("+{word}~"))
            .collect();
        (!words.is_empty()).then(|| words.join(" "))
    };
    Some(format!(
        "((recording:({}) AND artist:({})) OR (recording:{} AND artist:{})) AND dur:[{} TO {}]",
        words(title)?,
        words(artist)?,
        phrase(artist),
        phrase(title),
        duration.saturating_sub(TOLERANCE_MS),
        duration + TOLERANCE_MS
    ))
}

/// The suggestion from `MusicBrainz`'s answer to [`suggestion_query`].
///
/// # Errors
///
/// `Answer` when the body is not a search answer.
#[uniffi::export]
pub fn suggest_by_text(
    clues: &SongClues,
    search_body: &str,
) -> Result<Option<Suggestion>, IdentifyError> {
    Ok(suggest(clues, &answer::parse_recordings(search_body)?))
}

/// The suggestion from the recordings the search of [`suggestion_query`] found: the one name,
/// among the recordings within 3 s of the song's length, that is the song's swapped or misspelt.
/// `None` when there is none, when several names fit, or when a recording has the song's own
/// name as `identify` compares it: then the name is not wrong.
#[must_use]
pub fn suggest(clues: &SongClues, recordings: &[Recording]) -> Option<Suggestion> {
    let (title, artist) = tags(clues)?;
    let duration = clues.duration_ms?;
    let title = normalise(title);
    let artists = artist_names(artist);
    let mut found: Option<(Suggestion, (String, String))> = None;
    for recording in recordings {
        if recording
            .length_ms
            .is_none_or(|length| length.abs_diff(duration) > TOLERANCE_MS)
        {
            continue;
        }
        let is = normalise(&recording.title);
        let credited = credited(recording);
        let kind = match reason(&title, &artists, &is, &credited) {
            Reason::Swapped => SuggestionKind::Swapped,
            Reason::Misspelt => SuggestionKind::Misspelt,
            // The song's own name is known: nothing is wrong with it.
            Reason::Same => return None,
            Reason::Unrelated => continue,
        };
        let name = (is, normalise(&recording.credit));
        match &found {
            Some((_, other)) if *other != name => return None,
            Some(_) => {}
            None => {
                let suggestion = Suggestion {
                    title: recording.title.clone(),
                    artist: recording.credit.clone(),
                    kind,
                };
                found = Some((suggestion, name));
            }
        }
    }
    found.map(|(suggestion, _)| suggestion)
}

/// How a recording's name stands to the song's tags.
enum Reason {
    Swapped,
    Misspelt,
    /// The same names as `identify` compares them.
    Same,
    Unrelated,
}

/// The one judgement of [`suggest`] and [`suggestion_kind`]; all names normalised.
fn reason(title: &str, artists: &[String], is: &str, credited: &[String]) -> Reason {
    if is_swapped(title, artists, is, credited) {
        return Reason::Swapped;
    }
    let artist_off = artists
        .iter()
        .flat_map(|name| credited.iter().filter_map(|c| letters_off(name, c)))
        .min();
    match (letters_off(title, is), artist_off) {
        (Some(0), Some(0)) => Reason::Same,
        (Some(_), Some(_)) => Reason::Misspelt,
        _ => Reason::Unrelated,
    }
}

/// Why [`new_title`] by [`new_artist`] is suggested for a song tagged [`title`] by [`artist`]
/// (SPEC-names 6): the names are swapped, or else misspelt, judged as [`suggest`] does but from
/// the credit's text alone (the whole credit and every part between its joiners). `None` when the
/// names do not say: an artist whose own name holds a joiner next to another, say. A name
/// recognised by the song's sound alone ([`SuggestionKind::Heard`]) is told by where it came
/// from, not from the names.
#[uniffi::export]
#[must_use]
pub fn suggestion_kind(
    title: &str,
    artist: &str,
    new_title: &str,
    new_artist: &str,
) -> Option<SuggestionKind> {
    match reason(
        &normalise(title),
        &artist_names(artist),
        &normalise(new_title),
        &credit_names(new_artist),
    ) {
        Reason::Swapped => Some(SuggestionKind::Swapped),
        Reason::Misspelt => Some(SuggestionKind::Misspelt),
        Reason::Same | Reason::Unrelated => None,
    }
}

/// Whether a recording called `is`, credited to `credited`, is the song's tags swapped: its title
/// is the tags' artist and the tags' title is among its artists.
fn is_swapped(title: &str, artists: &[String], is: &str, credited: &[String]) -> bool {
    artists.first().is_some_and(|first| is == first) && credited.iter().any(|name| name == title)
}

/// The names a recording's artist is compared by: each credited artist and the whole credit.
fn credited(recording: &Recording) -> Vec<String> {
    recording
        .artists
        .iter()
        .map(|artist| normalise(&artist.name))
        .chain(std::iter::once(normalise(&recording.credit)))
        .collect()
}

/// How many letters `other` is off `name`; `None` when more than a misspelling allows: two
/// letters, and a fifth of `name`'s length.
fn letters_off(name: &str, other: &str) -> Option<usize> {
    let name: Vec<char> = name.chars().collect();
    let other: Vec<char> = other.chars().collect();
    let allowed = MAX_LETTERS.min(name.len() / LETTERS_PER_MISTAKE);
    let off = distance(&name, &other);
    (off <= allowed).then_some(off)
}

/// The Levenshtein distance: the letters to add, drop or change.
fn distance(a: &[char], b: &[char]) -> usize {
    let mut row: Vec<usize> = (0..=b.len()).collect();
    for (i, x) in a.iter().enumerate() {
        let mut diagonal = row[0];
        row[0] = i + 1;
        for (j, y) in b.iter().enumerate() {
            let change = diagonal + usize::from(x != y);
            diagonal = row[j + 1];
            row[j + 1] = change.min(row[j] + 1).min(diagonal + 1);
        }
    }
    row[b.len()]
}

/// The suggestion for a song recognised as `identity`: its name there, when the song was
/// recognised by its sound alone (within 3 s of its length, SPEC-identify 4) and its tags, both
/// filled, name it otherwise as `identify` compares.
#[uniffi::export]
#[must_use]
pub fn suggest_heard(clues: &SongClues, identity: &Identity) -> Option<Suggestion> {
    let (title, artist) = tags(clues)?;
    if identity.via != Via::Fingerprint {
        return None;
    }
    let known = artist_names(&identity.artist);
    let same = normalise(title) == normalise(&identity.title)
        && artist_names(artist).iter().any(|name| known.contains(name));
    (!same).then(|| Suggestion {
        title: identity.title.clone(),
        artist: identity.artist.clone(),
        kind: SuggestionKind::Heard,
    })
}
