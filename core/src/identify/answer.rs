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
    /// The position of the medium the song is on, from 1.
    pub disc: Option<u32>,
    /// The artist of the whole release (SPEC-more-tags 3).
    pub album_artist: Option<String>,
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
    let credit = credit_text(list(value, "artists"));
    let releases = list(value, "releasegroups")
        .iter()
        .flat_map(|group| {
            list(group, "releases")
                .iter()
                .filter_map(|release| heard_release(release, group, &artists))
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

/// `MusicBrainz`' artist of a release by many: it may be credited under any name ("Summer Hits").
const VARIOUS_ARTISTS: (&str, &str) = ("89ad4ac3-39f7-470e-963a-56509c546377", "Various Artists");

/// The artist of a release (SPEC-more-tags 3) from its own `credit` as it reads and that credit's
/// `ids`; without one the recording's, when that names one artist only: a guest is no album artist.
fn album_artist(credit: &str, ids: &[String], recording: &[Artist]) -> Option<String> {
    let name = if ids.iter().any(|id| id == VARIOUS_ARTISTS.0) {
        VARIOUS_ARTISTS.1
    } else if !credit.trim().is_empty() {
        credit.trim()
    } else if let [only] = recording {
        only.name.trim()
    } else {
        ""
    };
    (!name.is_empty()).then(|| name.to_owned())
}

/// The names of a list of credited artists with their join phrases, as the credit reads.
fn credit_text(credits: &[Value]) -> String {
    let mut whole = String::new();
    for credit in credits {
        whole.push_str(&text(credit, "name").unwrap_or_default());
        whole.push_str(&text(credit, "joinphrase").unwrap_or_default());
    }
    whole
}

/// `AcoustID` does not give a release's status: every release it names counts as official.
fn heard_release(
    value: &Value,
    group: &Value,
    recording_artists: &[Artist],
) -> Option<FoundRelease> {
    let ids = |of: &Value| -> Vec<String> {
        list(of, "artists")
            .iter()
            .filter_map(|artist| text(artist, "id"))
            .collect()
    };
    let credited = [value, group].into_iter().find(|of| !ids(of).is_empty());
    let own_ids = credited.map_or_else(Vec::new, ids);
    let own_credit = credited.map_or_else(String::new, |of| credit_text(list(of, "artists")));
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
        album_artist: album_artist(&own_credit, &own_ids, recording_artists),
        artist_ids: or_the_recordings(own_ids, recording_artists),
        format: medium.and_then(|medium| text(medium, "format")),
        position: medium
            .and_then(|medium| list(medium, "tracks").first())
            .and_then(|track| track.get("position"))
            .and_then(Value::as_u64)
            .and_then(|position| u32::try_from(position).ok()),
        later_disc: medium.is_some_and(is_later),
        disc: medium.and_then(disc_of),
    })
}

/// The ids of a release's own artists, or the recording's when it names none.
fn or_the_recordings(own: Vec<String>, recording: &[Artist]) -> Vec<String> {
    if own.is_empty() {
        recording.iter().map(|artist| artist.id.clone()).collect()
    } else {
        own
    }
}

/// The position of a medium (disc) in its release, from 1.
fn disc_of(medium: &Value) -> Option<u32> {
    medium
        .get("position")
        .and_then(Value::as_u64)
        .and_then(|position| u32::try_from(position).ok())
        .filter(|position| *position > 0)
}

/// Whether a medium (disc) is not the first of its release.
fn is_later(medium: &Value) -> bool {
    disc_of(medium).is_some_and(|position| position > 1)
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
    let releases = list(value, "releases")
        .iter()
        .filter_map(|r| release(r, &artists))
        .collect();
    Some(Recording {
        id: text(value, "id")?,
        title: text(value, "title").unwrap_or_default(),
        artists,
        credit: credit_text(list(value, "artist-credit")),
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

fn release(value: &Value, recording_artists: &[Artist]) -> Option<FoundRelease> {
    let no_group = Value::Null;
    let group = value.get("release-group").unwrap_or(&no_group);
    let medium = list(value, "media").first();
    let own_ids: Vec<String> = credit(value).into_iter().map(|artist| artist.id).collect();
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
        album_artist: album_artist(
            &credit_text(list(value, "artist-credit")),
            &own_ids,
            recording_artists,
        ),
        artist_ids: or_the_recordings(own_ids, recording_artists),
        format: medium.and_then(|m| text(m, "format")),
        position: medium
            .and_then(|m| m.get("track-offset"))
            .and_then(Value::as_u64)
            .and_then(|offset| u32::try_from(offset + 1).ok()),
        later_disc: medium.is_some_and(is_later),
        disc: medium.and_then(disc_of),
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
