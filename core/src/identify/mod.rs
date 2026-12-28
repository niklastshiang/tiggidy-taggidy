//! Which recording and which release a song is (SPEC-identify). The requests are Kotlin's; this
//! module builds the search, reads the answers and decides.

pub mod answer;
pub mod assign;
pub mod choose;
pub mod differs;
pub mod fingerprint;
mod memory;
mod names;
pub mod suggest;
pub mod text;

use std::fmt;

pub use crate::tags::BasicTags;
use crate::tags::SongDetails;
pub use assign::{AssignMatch, AssignNames, assign_matches, assign_query, assign_start};
pub use differs::{Differing, differing};
pub use memory::{identity_from_json, identity_to_json, search_again};
pub use names::{Names, clean_names};
pub use suggest::{Suggestion, SuggestionKind, suggest_by_text, suggest_heard, suggestion_query};

/// Why an answer could not be used.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
pub enum IdentifyError {
    /// The answer is not JSON of the expected shape.
    Answer(String),
    /// The song's audio cannot be fingerprinted (not decoded, Opus among them): it is searched
    /// by text only (rule 9).
    Audio(String),
}

impl fmt::Display for IdentifyError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Answer(why) => write!(f, "unusable answer: {why}"),
            Self::Audio(why) => write!(f, "no fingerprint: {why}"),
        }
    }
}

impl std::error::Error for IdentifyError {}

/// What a song tells about itself: its tags and its file name.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SongClues {
    /// The title tag.
    pub title: Option<String>,
    /// The artist tag.
    pub artist: Option<String>,
    /// The album tag.
    pub album: Option<String>,
    /// The file's duration in milliseconds.
    pub duration_ms: Option<u64>,
    /// The file's name with its extension, without folders.
    pub file_name: String,
}

/// The `MusicBrainz` recording search for a song (SPEC-identify rule 1); `None` when there is
/// nothing to search by.
#[uniffi::export]
#[must_use]
pub fn search_query(clues: &SongClues) -> Option<String> {
    let (title, artist) = search_terms(clues)?;
    let mut required = vec![
        format!("recording:{}", phrase(&title)),
        format!("artist:{}", phrase(&artist)),
    ];
    if let Some(duration) = clues.duration_ms {
        required.push(format!(
            "dur:[{} TO {}]",
            duration.saturating_sub(TOLERANCE_MS),
            duration + TOLERANCE_MS
        ));
    }
    let Some(album) = filled(clues.album.as_ref()) else {
        return Some(required.join(" AND "));
    };
    // Optional clauses: the recordings on the album come first, and an album `MusicBrainz` does not
    // know under this name hides none.
    let mut parts: Vec<String> = required.iter().map(|part| format!("+{part}")).collect();
    parts.push(format!("release:{}", phrase(&album)));
    let name = text::without_addition(&album);
    if name != album {
        parts.push(format!("release:{}", phrase(name)));
    }
    Some(parts.join(" "))
}

/// Title and artist a song is searched by: its tags when both are filled, else its file name.
pub(crate) fn search_terms(clues: &SongClues) -> Option<(String, String)> {
    if let (Some(title), Some(artist)) =
        (filled(clues.title.as_ref()), filled(clues.artist.as_ref()))
    {
        return Some((title, artist));
    }
    let (artist, title) = text::split_file_name(&clues.file_name)?;
    Some((title, artist))
}

fn filled(tag: Option<&String>) -> Option<String> {
    tag.map(|text| text.trim())
        .filter(|text| !text.is_empty())
        .map(str::to_owned)
}

/// How far a recording's length may be from the file's duration, in milliseconds (rule 2).
pub const TOLERANCE_MS: u64 = 3000;

/// A Lucene phrase: the text in quotes, its quotes and backslashes escaped.
fn phrase(text: &str) -> String {
    format!("\"{}\"", text.replace('\\', "\\\\").replace('"', "\\\""))
}

/// How a song was recognised.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum Via {
    /// By the text search from its tags or file name.
    Text,
    /// By its fingerprint.
    Fingerprint,
    /// By both, naming the same recording.
    Both,
}

/// The release a song was matched to.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Release {
    /// The `MusicBrainz` release id.
    pub id: String,
    /// Its release group's id.
    pub group_id: String,
    /// Its title, the album.
    pub title: String,
    /// The year of its date.
    pub year: Option<u16>,
    /// The song's position on its medium.
    pub track_number: Option<u32>,
    /// The artist of the whole release (SPEC-more-tags 3).
    #[uniffi(default = None)]
    pub album_artist: Option<String>,
    /// The position of the medium the song is on.
    #[uniffi(default = None)]
    pub disc_number: Option<u32>,
}

/// What a song is.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Identity {
    /// The `MusicBrainz` recording id.
    pub recording_id: String,
    /// The recording's title.
    pub title: String,
    /// The recording's artist credit as it reads.
    pub artist: String,
    /// The release, `None` when the song was found only on samplers and the like (rule 3).
    pub release: Option<Release>,
    /// How it was recognised.
    pub via: Via,
    /// Up to five other release groups the song is on, compilations first: their fronts tell a
    /// cover from another release (SPEC-cover rule 5).
    pub other_groups: Vec<OtherGroup>,
    /// Up to three other releases the cover may come from, the best first (rule 3): without a
    /// release, or when the archive has no cover of it.
    #[uniffi(default = [])]
    pub cover_releases: Vec<CoverRelease>,
    /// The release rule 3 chooses without the album tag (the artist's own earliest album), kept only
    /// when the file's album tag names no release: what the album would be (SPEC-suggestions 3).
    #[uniffi(default = None)]
    pub own_album: Option<Release>,
    /// The releases of the album the tag names, each once: what the year and the track number are
    /// on every edition of it (SPEC-suggestions 3). Empty without a release.
    #[uniffi(default = [])]
    pub editions: Vec<Edition>,
    /// The releases were asked for their artist and disc: false for an identity remembered before
    /// release 10, which is searched once more for them (SPEC-more-tags 5).
    #[uniffi(default = false)]
    pub knows_discs: bool,
}

/// One edition of an album: what its release says of the song.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Edition {
    /// The year of its date.
    pub year: Option<u16>,
    /// The song's position on its medium.
    pub track_number: Option<u32>,
    /// The song is on a medium after the first, so the file may count on from the ones before it.
    pub later_disc: bool,
}

/// A release other than the song's that gives it its cover, and nothing else.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct CoverRelease {
    /// The `MusicBrainz` release id.
    pub id: String,
    /// Its release group's id.
    pub group_id: String,
    /// Its title.
    pub title: String,
    /// The year of its date.
    pub year: Option<u16>,
    /// The album the tag names, but for an addition such as "(Deluxe)".
    pub same_album: bool,
    /// A compilation, as in [`OtherGroup`].
    pub compilation: bool,
}

/// A release group the song is on, other than the chosen one.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct OtherGroup {
    /// Its id.
    pub id: String,
    /// Its title (the title of the first of its releases found).
    pub title: String,
    /// The year of the first of its releases found.
    pub year: Option<u16>,
    /// A compilation (by its type, or by a credit to someone else).
    pub compilation: bool,
}

/// The outcome of recognising a song.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum Choice {
    /// Recognised.
    Match {
        /// What it is (boxed: it is large, and the other two are small).
        identity: Box<Identity>,
    },
    /// Something came close, but not close enough to write anything.
    Unsure {
        /// Why, for the log and the song view.
        reason: String,
    },
    /// Nothing that counts.
    NotFound,
}

/// Recognises a song from `MusicBrainz`'s answer to [`search_query`].
///
/// # Errors
///
/// `Answer` when the body is not a search answer.
#[uniffi::export]
pub fn identify_by_text(clues: &SongClues, search_body: &str) -> Result<Choice, IdentifyError> {
    let recordings = answer::parse_recordings(search_body)?;
    Ok(choose::choose(clues, &recordings))
}

/// Recognises a song from `AcoustID`'s answer to its fingerprint and, when there was one,
/// `MusicBrainz`'s answer to [`search_query`] (rules 4 and 5).
///
/// # Errors
///
/// `Answer` when a body is not the answer it should be.
#[uniffi::export]
pub fn identify_by_fingerprint(
    clues: &SongClues,
    acoustid_body: &str,
    search_body: Option<String>,
) -> Result<Choice, IdentifyError> {
    let heard = answer::parse_acoustid(acoustid_body)?;
    let recordings = search_body
        .map(|body| answer::parse_recordings(&body))
        .transpose()?;
    Ok(choose::choose_heard(clues, &heard, recordings.as_deref()))
}

/// The basic tags a song gets from what it was recognised as (SPEC-identify rule 6).
#[uniffi::export]
#[must_use]
pub fn fill_empty(details: &SongDetails, identity: &Identity) -> BasicTags {
    let empty = |tag: Option<&String>| tag.is_none_or(|text| text.trim().is_empty());
    let release = identity.release.as_ref();
    BasicTags {
        title: empty(details.tags.title.as_ref()).then(|| identity.title.clone()),
        artist: empty(details.tags.artist.as_ref()).then(|| identity.artist.clone()),
        album: release
            .filter(|_| empty(details.tags.album.as_ref()))
            .map(|release| release.title.clone()),
        year: release
            .filter(|_| details.year.is_none())
            .and_then(|release| release.year),
        track_number: release
            .filter(|_| details.track_number.is_none_or(|n| n == 0))
            .and_then(|release| release.track_number),
        album_artist: release
            .filter(|_| empty(details.album_artist.as_ref()))
            .and_then(|release| release.album_artist.clone()),
        // A song under another number is on another edition, whose discs are not known.
        disc_number: release
            .filter(|_| details.disc_number.is_none_or(|n| n == 0))
            .filter(|release| {
                details
                    .track_number
                    .is_none_or(|n| n == 0 || Some(n) == release.track_number)
            })
            .and_then(|release| release.disc_number),
    }
}
