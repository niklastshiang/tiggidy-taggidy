//! What `IdentityMemory` keeps (SPEC-identify rule 8, task identify-8): when a song not found is
//! searched again, and an identity as text and back.

use tiggidy_core::identify::{
    Identity, OtherGroup, Release, Via, identity_from_json, identity_to_json, search_again,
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
        }),
        via: Via::Both,
        other_groups: vec![OtherGroup {
            id: "h".to_owned(),
            title: "Greatest Hits".to_owned(),
            year: None,
            compilation: true,
        }],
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
fn text_that_is_not_an_identity_is_none() {
    assert_eq!(identity_from_json("not json"), None);
    assert_eq!(identity_from_json("{}"), None);
    assert_eq!(
        identity_from_json(r#"{"recording_id":"r","title":"t"}"#),
        None
    );
}
