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
        disc_number: None,
        track_gain: None,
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
            album_artist: Some("Queen".to_owned()),
            disc_number: Some(1),
        }),
        via: Via::Text,
        other_groups: Vec::new(),
        cover_releases: Vec::new(),
        own_album: None,
        editions: Vec::new(),
        knows_discs: false,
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
            album_artist: Some("Queen".to_owned()),
            disc_number: Some(1),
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
    song.album_artist = Some("Queen & more".to_owned());
    song.disc_number = Some(3);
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

/// SPEC-more-tags 4: a song under another number is on another edition, whose disc is not known.
#[test]
fn the_disc_is_filled_only_beside_the_releases_track_number() {
    for (track, disc, filled) in [
        (None, None, Some(1)),
        (Some(0), Some(0), Some(1)),
        (Some(11), None, Some(1)),
        (Some(4), None, None),
        (Some(11), Some(2), None),
    ] {
        let mut song = details(None, None, None);
        song.track_number = track;
        song.disc_number = disc;
        let found = fill_empty(&song, &identity(true));
        assert_eq!(found.disc_number, filled, "{track:?}, {disc:?}");
        assert_eq!(found.album_artist.as_deref(), Some("Queen"));
    }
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
