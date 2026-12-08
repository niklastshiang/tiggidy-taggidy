//! What `IdentityMemory` keeps (SPEC-identify rule 8): when a song not found is searched again,
//! and an identity as text for its row.

use serde_json::{Value, json};

use super::{CoverRelease, Identity, OtherGroup, Release, Via};
use crate::pipeline::wait_after;

/// Whether a song not found `misses` times, the last time on `last_day`, is searched again
/// `today` (days since 1970-01-01): after 7 days, then 30, then never, as LRCLIB is asked again.
#[uniffi::export]
#[must_use]
pub fn search_again(misses: u32, last_day: i64, today: i64) -> bool {
    wait_after(misses).is_some_and(|days| today >= last_day + i64::from(days))
}

/// The identity as JSON text, for the memory's row.
#[uniffi::export]
#[must_use]
pub fn identity_to_json(identity: &Identity) -> String {
    json!({
        "recording_id": identity.recording_id,
        "title": identity.title,
        "artist": identity.artist,
        "release": identity.release.as_ref().map(|release| json!({
            "id": release.id,
            "group_id": release.group_id,
            "title": release.title,
            "year": release.year,
            "track_number": release.track_number,
        })),
        "via": match identity.via {
            Via::Text => "text",
            Via::Fingerprint => "fingerprint",
            Via::Both => "both",
        },
        "other_groups": identity.other_groups.iter().map(|group| json!({
            "id": group.id,
            "title": group.title,
            "year": group.year,
            "compilation": group.compilation,
        })).collect::<Vec<_>>(),
        "cover_releases": identity.cover_releases.iter().map(|release| json!({
            "id": release.id,
            "group_id": release.group_id,
            "title": release.title,
            "year": release.year,
            "same_album": release.same_album,
            "compilation": release.compilation,
        })).collect::<Vec<_>>(),
    })
    .to_string()
}

/// The identity a row holds; `None` for text that is not one.
#[uniffi::export]
#[must_use]
pub fn identity_from_json(text: &str) -> Option<Identity> {
    let value: Value = serde_json::from_str(text).ok()?;
    let release = match value.get("release")? {
        Value::Null => None,
        release => Some(Release {
            id: string(release, "id")?,
            group_id: string(release, "group_id")?,
            title: string(release, "title")?,
            year: number(release, "year").and_then(|year| u16::try_from(year).ok()),
            track_number: number(release, "track_number").and_then(|n| u32::try_from(n).ok()),
        }),
    };
    let via = match value.get("via")?.as_str()? {
        "text" => Via::Text,
        "fingerprint" => Via::Fingerprint,
        "both" => Via::Both,
        _ => return None,
    };
    let other_groups = value
        .get("other_groups")?
        .as_array()?
        .iter()
        .map(|group| {
            Some(OtherGroup {
                id: string(group, "id")?,
                title: string(group, "title")?,
                year: number(group, "year").and_then(|year| u16::try_from(year).ok()),
                compilation: group.get("compilation")?.as_bool()?,
            })
        })
        .collect::<Option<Vec<_>>>()?;
    // Release 3 kept none.
    let cover_releases = value
        .get("cover_releases")
        .and_then(Value::as_array)
        .map_or(&[][..], Vec::as_slice)
        .iter()
        .map(|release| {
            Some(CoverRelease {
                id: string(release, "id")?,
                group_id: string(release, "group_id")?,
                title: string(release, "title")?,
                year: number(release, "year").and_then(|year| u16::try_from(year).ok()),
                same_album: release.get("same_album")?.as_bool()?,
                compilation: release.get("compilation")?.as_bool()?,
            })
        })
        .collect::<Option<Vec<_>>>()?;
    Some(Identity {
        recording_id: string(&value, "recording_id")?,
        title: string(&value, "title")?,
        artist: string(&value, "artist")?,
        release,
        via,
        other_groups,
        cover_releases,
    })
}

fn string(value: &Value, key: &str) -> Option<String> {
    value.get(key)?.as_str().map(str::to_owned)
}

fn number(value: &Value, key: &str) -> Option<u64> {
    value.get(key)?.as_u64()
}
