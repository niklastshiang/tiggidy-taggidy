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
    /// How many files were reported to `AcoustID` as this recording; 0 in a search's answer.
    pub sources: u32,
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
    /// The song is on a medium after the first: the file may count on from the media before it.
    pub later_disc: bool,
}

/// One of `AcoustID`'s results: a fingerprint it knows, how close, and the recordings linked to it.
#[derive(Debug, Clone, PartialEq)]
pub struct Heard {
    /// How close the fingerprint is, from 0 to 1.
    pub score: f64,
    /// The recordings linked to it, read as a search answer's.
    pub recordings: Vec<Recording>,
}

/// Reads an `AcoustID` lookup answer (`meta=recordings sources releasegroups releases
/// tracks`).
///
/// # Errors
///
/// `Answer` when the body is not JSON, its status is not `ok` or it has no `results` list.
pub fn parse_acoustid(body: &str) -> Result<Vec<Heard>, IdentifyError> {
    let answer: Value = serde_json::from_str(body)
        .map_err(|error| IdentifyError::Answer(format!("not JSON: {error}")))?;
    if text(&answer, "status").as_deref() != Some("ok") {
        return Err(IdentifyError::Answer("status is not ok".to_owned()));
    }
    let results = answer
        .get("results")
        .and_then(Value::as_array)
        .ok_or_else(|| IdentifyError::Answer("no results list".to_owned()))?;
    Ok(results
        .iter()
        .map(|result| Heard {
            score: result.get("score").and_then(Value::as_f64).unwrap_or(0.0),
            recordings: list(result, "recordings")
                .iter()
                .filter_map(heard_recording)
                .collect(),
        })
        .collect())
}

/// A recording as `AcoustID` gives it, read as the search gives one: its releases from its release
/// groups, each with the group's types and the medium and position of the recording's track.
fn heard_recording(value: &Value) -> Option<Recording> {
    let artists: Vec<Artist> = list(value, "artists")
        .iter()
        .filter_map(|artist| {
            Some(Artist {
                id: text(artist, "id")?,
                name: text(artist, "name").unwrap_or_default(),
            })
        })
        .collect();
    let mut credit = String::new();
    for artist in list(value, "artists") {
        credit.push_str(&text(artist, "name").unwrap_or_default());
        credit.push_str(&text(artist, "joinphrase").unwrap_or_default());
    }
    let own_ids: Vec<String> = artists.iter().map(|artist| artist.id.clone()).collect();
    let releases = list(value, "releasegroups")
        .iter()
        .flat_map(|group| {
            list(group, "releases")
                .iter()
                .filter_map(|release| heard_release(release, group, &own_ids))
                .collect::<Vec<_>>()
        })
        .collect();
    Some(Recording {
        id: text(value, "id")?,
        title: text(value, "title").unwrap_or_default(),
        artists,
        credit,
        length_ms: value
            .get("duration")
            .and_then(Value::as_f64)
            .and_then(milliseconds),
        releases,
        sources: value
            .get("sources")
            .and_then(Value::as_u64)
            .map_or(1, |sources| u32::try_from(sources).unwrap_or(u32::MAX)),
    })
}

/// Seconds as whole milliseconds; `None` for a negative or absurd value.
fn milliseconds(seconds: f64) -> Option<u64> {
    let ms = (seconds * 1000.0).round();
    // Through text: the value is checked by the parse, without a lossy cast.
    (ms.is_finite() && ms >= 0.0)
        .then(|| format!("{ms:.0}").parse().ok())
        .flatten()
}

/// `AcoustID` does not give a release's status: every release it names counts as official.
fn heard_release(
    value: &Value,
    group: &Value,
    recording_artists: &[String],
) -> Option<FoundRelease> {
    let ids = |of: &Value| -> Vec<String> {
        list(of, "artists")
            .iter()
            .filter_map(|artist| text(artist, "id"))
            .collect()
    };
    let artist_ids = [ids(value), ids(group)]
        .into_iter()
        .find(|ids| !ids.is_empty())
        .unwrap_or_else(|| recording_artists.to_vec());
    let medium = list(value, "mediums")
        .iter()
        .find(|medium| !list(medium, "tracks").is_empty());
    let date = value.get("date").and_then(date_text);
    Some(FoundRelease {
        id: text(value, "id")?,
        title: text(value, "title")
            .or_else(|| text(group, "title"))
            .unwrap_or_default(),
        official: true,
        year: date.as_deref().and_then(|date| date.get(..4)?.parse().ok()),
        date,
        group_id: text(group, "id").unwrap_or_default(),
        primary_type: text(group, "type"),
        secondary_types: list(group, "secondarytypes")
            .iter()
            .filter_map(Value::as_str)
            .map(str::to_owned)
            .collect(),
        artist_ids,
        format: medium.and_then(|medium| text(medium, "format")),
        position: medium
            .and_then(|medium| list(medium, "tracks").first())
            .and_then(|track| track.get("position"))
            .and_then(Value::as_u64)
            .and_then(|position| u32::try_from(position).ok()),
        later_disc: medium.is_some_and(is_later),
    })
}

/// Whether a medium (disc) is not the first of its release.
fn is_later(medium: &Value) -> bool {
    medium
        .get("position")
        .and_then(Value::as_u64)
        .is_some_and(|position| position > 1)
}

/// `{"year": 2013, "month": 5, "day": 17}` as `MusicBrainz` writes it: `2013-05-17`, `2013-05` or
/// `2013`; `None` without a year.
fn date_text(date: &Value) -> Option<String> {
    let part = |key: &str| date.get(key).and_then(Value::as_u64);
    let year = part("year")?;
    Some(match (part("month"), part("day")) {
        (Some(month), Some(day)) => format!("{year:04}-{month:02}-{day:02}"),
        (Some(month), None) => format!("{year:04}-{month:02}"),
        _ => format!("{year:04}"),
    })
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
        sources: 0,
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
        later_disc: medium.is_some_and(is_later),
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
