//! What `IdentityMemory` keeps (SPEC-identify rule 8, task identify-8): when a song not found is
//! searched again, and an identity as text and back.

use tiggidy_core::identify::{
    CoverRelease, Edition, Identity, OtherGroup, Release, Via, identity_from_json,
    identity_to_json, search_again,
};

#[test]
fn a_song_not_found_is_searched_again_after_seven_then_thirty_days_then_never() {
    assert!(search_again(0, 0, 0));
    assert!(!search_again(1, 100, 106));
    assert!(search_again(1, 100, 107));
    assert!(!search_again(2, 100, 129));
    assert!(search_again(2, 100, 130));
    assert!(!search_again(3, 100, 10_000));
}

fn full() -> Identity {
    Identity {
        recording_id: "r".to_owned(),
        title: "Bohemian Rhapsody".to_owned(),
        artist: "Queen".to_owned(),
        release: Some(Release {
            id: "x".to_owned(),
            group_id: "g".to_owned(),
            title: "A Night at the Opera".to_owned(),
            year: Some(1975),
            track_number: Some(11),
            album_artist: Some("Queen".to_owned()),
            disc_number: Some(1),
        }),
        via: Via::Both,
        other_groups: vec![OtherGroup {
            id: "h".to_owned(),
            title: "Greatest Hits".to_owned(),
            year: None,
            compilation: true,
        }],
        cover_releases: Vec::new(),
        own_album: None,
        editions: vec![
            Edition {
                year: Some(1975),
                track_number: Some(11),
                later_disc: false,
            },
            Edition {
                year: None,
                track_number: None,
                later_disc: true,
            },
        ],
        knows_discs: true,
    }
}

#[test]
fn an_identity_comes_back_as_it_went_in() {
    let identity = full();
    assert_eq!(
        identity_from_json(&identity_to_json(&identity)),
        Some(identity)
    );
}

#[test]
fn an_identity_without_a_release_comes_back_too() {
    let identity = Identity {
        release: None,
        via: Via::Text,
        other_groups: Vec::new(),
        cover_releases: vec![CoverRelease {
            id: "y".to_owned(),
            group_id: "h".to_owned(),
            title: "Hits".to_owned(),
            year: Some(1999),
            same_album: true,
            compilation: true,
        }],
        ..full()
    };
    assert_eq!(
        identity_from_json(&identity_to_json(&identity)),
        Some(identity)
    );
    let fingerprint = Identity {
        via: Via::Fingerprint,
        ..full()
    };
    assert_eq!(
        identity_from_json(&identity_to_json(&fingerprint)),
        Some(fingerprint)
    );
}

#[test]
fn an_identity_kept_by_release_3_is_read_without_cover_releases() {
    let text = identity_to_json(&full()).replace(r#""cover_releases":[],"#, "");
    assert!(!text.contains("cover_releases"));
    assert_eq!(identity_from_json(&text), Some(full()));
}

#[test]
fn the_album_a_song_would_have_comes_back_too() {
    let identity = Identity {
        release: None,
        own_album: Some(Release {
            id: "z".to_owned(),
            group_id: "k".to_owned(),
            title: "Prototype Sessions".to_owned(),
            year: Some(2000),
            track_number: Some(2),
            album_artist: None,
            disc_number: None,
        }),
        editions: Vec::new(),
        ..full()
    };
    assert_eq!(
        identity_from_json(&identity_to_json(&identity)),
        Some(identity)
    );
}

#[test]
fn an_identity_kept_before_release_7_is_read_without_editions_and_album() {
    let mut value: serde_json::Value =
        serde_json::from_str(&identity_to_json(&full())).expect("json");
    let object = value.as_object_mut().expect("an object");
    assert!(object.remove("editions").is_some());
    assert!(object.remove("own_album").is_some());
    let read = identity_from_json(&value.to_string()).expect("an identity");
    assert_eq!(read.editions, Vec::new());
    assert_eq!(read.own_album, None);
    assert_eq!(read.release, full().release);
}

#[test]
fn text_that_is_not_an_identity_is_none() {
    assert_eq!(identity_from_json("not json"), None);
    assert_eq!(identity_from_json("{}"), None);
    assert_eq!(
        identity_from_json(r#"{"recording_id":"r","title":"t"}"#),
        None
    );
}

/// SPEC-more-tags 5: such an identity is searched once more, so it must say that it knows neither.
#[test]
fn an_identity_kept_before_release_10_knows_no_discs() {
    let text = identity_to_json(&full())
        .replace(r#""knows_discs":true,"#, "")
        .replace(r#""album_artist":"Queen","#, "")
        .replace(r#""disc_number":1,"#, "");
    for key in ["knows_discs", "album_artist", "disc_number"] {
        assert!(!text.contains(key), "{key}");
    }
    let old = identity_from_json(&text).expect("reads");
    assert!(!old.knows_discs);
    let release = old.release.expect("a release");
    assert_eq!((release.album_artist, release.disc_number), (None, None));
    assert_eq!(release.track_number, Some(11));
}
