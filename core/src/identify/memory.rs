//! What `IdentityMemory` keeps (SPEC-identify rule 8): when a song not found is searched again,
//! and an identity as text for its row.

use serde_json::{Value, json};

use super::{CoverRelease, Edition, Identity, OtherGroup, Release, Via};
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
        "release": identity.release.as_ref().map(release_json),
        "own_album": identity.own_album.as_ref().map(release_json),
        "editions": identity.editions.iter().map(|edition| json!({
            "year": edition.year,
            "track_number": edition.track_number,
            "later_disc": edition.later_disc,
        })).collect::<Vec<_>>(),
        "knows_discs": identity.knows_discs,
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

fn release_json(release: &Release) -> Value {
    json!({
        "id": release.id,
        "group_id": release.group_id,
        "title": release.title,
        "year": release.year,
        "track_number": release.track_number,
        "album_artist": release.album_artist,
        "disc_number": release.disc_number,
    })
}

/// The release under `key`; `None` when it is null or missing, `Err` when it is not a release.
fn release_of(value: &Value, key: &str) -> Result<Option<Release>, ()> {
    match value.get(key) {
        None | Some(Value::Null) => Ok(None),
        Some(release) => Ok(Some(Release {
            id: string(release, "id").ok_or(())?,
            group_id: string(release, "group_id").ok_or(())?,
            title: string(release, "title").ok_or(())?,
            year: number(release, "year").and_then(|year| u16::try_from(year).ok()),
            track_number: number(release, "track_number").and_then(|n| u32::try_from(n).ok()),
            // Release 9 kept neither of these two.
            album_artist: string(release, "album_artist"),
            disc_number: number(release, "disc_number").and_then(|n| u32::try_from(n).ok()),
        })),
    }
}

/// The identity a row holds; `None` for text that is not one.
#[uniffi::export]
#[must_use]
pub fn identity_from_json(text: &str) -> Option<Identity> {
    let value: Value = serde_json::from_str(text).ok()?;
    value.get("release")?;
    let release = release_of(&value, "release").ok()?;
    // Release 6 kept neither of these two.
    let own_album = release_of(&value, "own_album").ok()?;
    let editions = value
        .get("editions")
        .and_then(Value::as_array)
        .map_or(&[][..], Vec::as_slice)
        .iter()
        .map(|edition| {
            Some(Edition {
                year: number(edition, "year").and_then(|year| u16::try_from(year).ok()),
                track_number: number(edition, "track_number").and_then(|n| u32::try_from(n).ok()),
                later_disc: edition.get("later_disc")?.as_bool()?,
            })
        })
        .collect::<Option<Vec<_>>>()?;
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
        own_album,
        editions,
        knows_discs: value
            .get("knows_discs")
            .and_then(Value::as_bool)
            .unwrap_or(false),
    })
}

fn string(value: &Value, key: &str) -> Option<String> {
    value.get(key)?.as_str().map(str::to_owned)
}

fn number(value: &Value, key: &str) -> Option<u64> {
    value.get(key)?.as_u64()
}
