//! SPEC-identify rule 6: only the empty basic tags are filled (task identify-6).

use tiggidy_core::identify::{BasicTags, Identity, Release, Via, fill_empty};
use tiggidy_core::tags::{Codec, FileFacts, LyricsState, SongDetails, SongTags};

fn details(title: Option<&str>, artist: Option<&str>, album: Option<&str>) -> SongDetails {
    SongDetails {
        tags: SongTags {
            title: title.map(str::to_owned),
            artist: artist.map(str::to_owned),
            album: album.map(str::to_owned),
            album_artist: None,
            duration_ms: 354_000,
            lyrics: LyricsState {
                synced: None,
                plain: None,
                instrumental: false,
            },
        },
        album_artist: None,
        year: None,
        track_number: None,
        genre: None,
        mood: None,
        bpm: None,
        cover: None,
        explicit: false,
        file: FileFacts {
            codec: Codec::Mp3,
            audio_bitrate_kbps: Some(320),
            sample_rate_hz: Some(44_100),
            bit_depth: None,
            channels: Some(2),
        },
    }
}

fn identity(release: bool) -> Identity {
    Identity {
        recording_id: "r".to_owned(),
        title: "Bohemian Rhapsody".to_owned(),
        artist: "Queen".to_owned(),
        release: release.then(|| Release {
            id: "x".to_owned(),
            group_id: "g".to_owned(),
            title: "A Night at the Opera".to_owned(),
            year: Some(1975),
            track_number: Some(11),
        }),
        via: Via::Text,
        other_groups: Vec::new(),
        cover_releases: Vec::new(),
        own_album: None,
        editions: Vec::new(),
    }
}

#[test]
fn every_empty_field_is_filled() {
    assert_eq!(
        fill_empty(&details(None, None, None), &identity(true)),
        BasicTags {
            title: Some("Bohemian Rhapsody".to_owned()),
            artist: Some("Queen".to_owned()),
            album: Some("A Night at the Opera".to_owned()),
            year: Some(1975),
            track_number: Some(11),
        }
    );
}

#[test]
fn a_field_with_a_value_is_never_filled() {
    let mut song = details(
        Some("bohemian rhapsody (live)"),
        Some("QUEEN"),
        Some("Greatest Hits"),
    );
    song.year = Some(1981);
    song.track_number = Some(17);
    assert_eq!(fill_empty(&song, &identity(true)), BasicTags::default());
}

#[test]
fn a_blank_field_counts_as_empty() {
    let filled = fill_empty(
        &details(Some("  "), Some(""), Some("Hits")),
        &identity(true),
    );
    assert_eq!(filled.title.as_deref(), Some("Bohemian Rhapsody"));
    assert_eq!(filled.artist.as_deref(), Some("Queen"));
    assert_eq!(filled.album, None);
}

#[test]
fn a_track_number_of_zero_counts_as_empty() {
    let mut song = details(Some("T"), Some("A"), Some("B"));
    song.year = Some(2000);
    song.track_number = Some(0);
    assert_eq!(fill_empty(&song, &identity(true)).track_number, Some(11));
}

#[test]
fn without_a_release_only_title_and_artist_are_filled() {
    let filled = fill_empty(&details(None, None, None), &identity(false));
    assert_eq!(
        filled,
        BasicTags {
            title: Some("Bohemian Rhapsody".to_owned()),
            artist: Some("Queen".to_owned()),
            ..BasicTags::default()
        }
    );
}

#[test]
fn nothing_to_fill_is_empty() {
    assert!(BasicTags::default().is_empty());
    assert!(!fill_empty(&details(None, Some("Queen"), Some("A")), &identity(true)).is_empty());
}
