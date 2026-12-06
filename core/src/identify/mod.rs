//! Which recording and which release a song is (SPEC-identify). The requests are Kotlin's; this
//! module builds the search, reads the answers and decides.

pub mod answer;
pub mod text;

use std::fmt;

/// Why an answer could not be used.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
pub enum IdentifyError {
    /// The answer is not JSON of the expected shape.
    Answer(String),
}

impl fmt::Display for IdentifyError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Answer(why) => write!(f, "unusable answer: {why}"),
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
    let filled = |tag: &Option<String>| {
        tag.as_deref()
            .map(str::trim)
            .filter(|text| !text.is_empty())
            .map(str::to_owned)
    };
    let (title, artist) =
        if let (Some(title), Some(artist)) = (filled(&clues.title), filled(&clues.artist)) {
            (title, artist)
        } else {
            let (artist, title) = text::split_file_name(&clues.file_name)?;
            (title, artist)
        };
    let mut parts = vec![
        format!("recording:{}", phrase(&title)),
        format!("artist:{}", phrase(&artist)),
    ];
    if let Some(album) = filled(&clues.album) {
        parts.push(format!("release:{}", phrase(&album)));
    }
    if let Some(duration) = clues.duration_ms {
        parts.push(format!(
            "dur:[{} TO {}]",
            duration.saturating_sub(TOLERANCE_MS),
            duration + TOLERANCE_MS
        ));
    }
    Some(parts.join(" AND "))
}

/// How far a recording's length may be from the file's duration, in milliseconds (rule 2).
pub const TOLERANCE_MS: u64 = 3000;

/// A Lucene phrase: the text in quotes, its quotes and backslashes escaped.
fn phrase(text: &str) -> String {
    format!("\"{}\"", text.replace('\\', "\\\\").replace('"', "\\\""))
}
