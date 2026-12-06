//! Reading `MusicBrainz`'s recording search answer (SPEC-identify rules 2 and 3).

use serde_json::Value;

use super::IdentifyError;

/// A credited artist.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Artist {
    /// The `MusicBrainz` id.
    pub id: String,
    /// The name as credited.
    pub name: String,
}

/// A recording as the search answers it.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Recording {
    /// The `MusicBrainz` id.
    pub id: String,
    /// The title.
    pub title: String,
    /// The credited artists.
    pub artists: Vec<Artist>,
    /// The whole credit as it reads, join phrases included.
    pub credit: String,
    /// The length in milliseconds.
    pub length_ms: Option<u64>,
    /// The releases it is on.
    pub releases: Vec<FoundRelease>,
}

/// A release a recording is on, with the recording's track on it.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct FoundRelease {
    /// The `MusicBrainz` id.
    pub id: String,
    /// The title.
    pub title: String,
    /// Whether its status is `Official`.
    pub official: bool,
    /// The year of its date.
    pub year: Option<u16>,
    /// Its date as `MusicBrainz` gives it (`1975`, `1975-11`, `1975-11-21`).
    pub date: Option<String>,
    /// Its release group's id.
    pub group_id: String,
    /// Its release group's primary type (`Album`, `Single`, `EP`, …).
    pub primary_type: Option<String>,
    /// Its release group's secondary types (`Compilation`, `Live`, …).
    pub secondary_types: Vec<String>,
    /// The ids of its credited artists; the recording's when the answer gives none.
    pub artist_ids: Vec<String>,
    /// The format of the medium the track is on.
    pub format: Option<String>,
    /// The track's position on its medium, from 1.
    pub position: Option<u32>,
}

/// Reads a recording search answer.
///
/// # Errors
///
/// `Answer` when the body is not JSON or has no `recordings` list.
pub fn parse_recordings(body: &str) -> Result<Vec<Recording>, IdentifyError> {
    let answer: Value = serde_json::from_str(body)
        .map_err(|error| IdentifyError::Answer(format!("not JSON: {error}")))?;
    let list = answer
        .get("recordings")
        .and_then(Value::as_array)
        .ok_or_else(|| IdentifyError::Answer("no recordings list".to_owned()))?;
    Ok(list.iter().filter_map(recording).collect())
}

/// Records are read loosely: a field that is missing or of the wrong type is absent; a recording
/// without an id is skipped.
fn recording(value: &Value) -> Option<Recording> {
    let artists = credit(value);
    let mut credit_text = String::new();
    for c in list(value, "artist-credit") {
        credit_text.push_str(&text(c, "name").unwrap_or_default());
        credit_text.push_str(&text(c, "joinphrase").unwrap_or_default());
    }
    let own_ids: Vec<String> = artists.iter().map(|artist| artist.id.clone()).collect();
    let releases = list(value, "releases")
        .iter()
        .filter_map(|r| release(r, &own_ids))
        .collect();
    Some(Recording {
        id: text(value, "id")?,
        title: text(value, "title").unwrap_or_default(),
        artists,
        credit: credit_text,
        length_ms: value.get("length").and_then(Value::as_u64),
        releases,
    })
}

fn credit(value: &Value) -> Vec<Artist> {
    list(value, "artist-credit")
        .iter()
        .filter_map(|c| {
            let artist = c.get("artist")?;
            Some(Artist {
                id: text(artist, "id")?,
                name: text(c, "name")
                    .or_else(|| text(artist, "name"))
                    .unwrap_or_default(),
            })
        })
        .collect()
}

fn release(value: &Value, recording_artists: &[String]) -> Option<FoundRelease> {
    let no_group = Value::Null;
    let group = value.get("release-group").unwrap_or(&no_group);
    let medium = list(value, "media").first();
    let own_credit: Vec<String> = credit(value).into_iter().map(|artist| artist.id).collect();
    Some(FoundRelease {
        id: text(value, "id")?,
        title: text(value, "title").unwrap_or_default(),
        official: text(value, "status").as_deref() == Some("Official"),
        year: text(value, "date").and_then(|date| date.get(..4)?.parse().ok()),
        date: text(value, "date").filter(|date| !date.is_empty()),
        group_id: text(group, "id").unwrap_or_default(),
        primary_type: text(group, "primary-type"),
        secondary_types: list(group, "secondary-types")
            .iter()
            .filter_map(Value::as_str)
            .map(str::to_owned)
            .collect(),
        artist_ids: if own_credit.is_empty() {
            recording_artists.to_vec()
        } else {
            own_credit
        },
        format: medium.and_then(|m| text(m, "format")),
        position: medium
            .and_then(|m| m.get("track-offset"))
            .and_then(Value::as_u64)
            .and_then(|offset| u32::try_from(offset + 1).ok()),
    })
}

/// The list under `key`, empty when there is none.
fn list<'a>(value: &'a Value, key: &str) -> &'a [Value] {
    value
        .get(key)
        .and_then(Value::as_array)
        .map_or(&[], Vec::as_slice)
}

fn text(value: &Value, key: &str) -> Option<String> {
    value.get(key).and_then(Value::as_str).map(str::to_owned)
}
