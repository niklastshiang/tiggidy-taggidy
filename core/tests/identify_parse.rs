//! Reading `MusicBrainz`'s recording search answers (SPEC-identify, task identify-4), over the
//! answers saved by identify-2.

use tiggidy_core::identify::IdentifyError;
use tiggidy_core::identify::answer::{FoundRelease, Recording, parse_recordings};

const VARIOUS_ARTISTS: &str = "89ad4ac3-39f7-470e-963a-56509c546377";

fn saved(name: &str) -> Vec<Recording> {
    let path = format!(
        "{}/tests/data/identify/mb_search_{name}.json",
        env!("CARGO_MANIFEST_DIR")
    );
    let body = std::fs::read_to_string(&path).expect("saved answer");
    parse_recordings(&body).expect("the saved answer parses")
}

fn release<'a>(recordings: &'a [Recording], title: &str) -> (&'a Recording, &'a FoundRelease) {
    recordings
        .iter()
        .flat_map(|recording| {
            recording
                .releases
                .iter()
                .map(move |release| (recording, release))
        })
        .find(|(_, release)| release.title == title)
        .expect("a release of that title")
}

#[test]
fn every_saved_answer_parses_with_all_its_recordings() {
    for (name, count) in [
        ("bohemian_rhapsody", 25),
        ("das_model", 7),
        ("radio_sylvan_esso", 5),
        ("full_do_they_know", 18),
        ("nothing", 0),
    ] {
        assert_eq!(saved(name).len(), count, "{name}");
    }
}

#[test]
fn a_recording_carries_its_title_credit_and_length() {
    let recordings = saved("radio_sylvan_esso");
    let radio = &recordings[0];
    assert_eq!(radio.title, "Radio");
    assert_eq!(radio.credit, "Sylvan Esso");
    assert_eq!(radio.artists.len(), 1);
    assert_eq!(radio.artists[0].name, "Sylvan Esso");
    assert_eq!(radio.length_ms, Some(212_333));
    assert_eq!(radio.releases.len(), 7);
}

#[test]
fn the_credit_keeps_its_join_phrases() {
    let recordings = saved("get_lucky_feat");
    assert!(
        recordings
            .iter()
            .any(|r| r.credit == "Daft Punk feat. Pharrell Williams"),
        "credits: {:?}",
        recordings.iter().map(|r| &r.credit).collect::<Vec<_>>()
    );
}

#[test]
fn a_release_carries_its_group_year_track_and_medium() {
    let recordings = saved("das_model");
    let (_, album) = release(&recordings, "Die Mensch·Maschine");
    assert_eq!(album.primary_type.as_deref(), Some("Album"));
    assert_eq!(album.secondary_types.len(), 0);
    assert_ne!(album.group_id, "");
    assert!(album.official);
    assert!(album.year.is_some_and(|year| (1978..2030).contains(&year)));
    assert!(album.position.is_some_and(|position| position >= 1));
}

#[test]
fn the_position_is_the_offset_plus_one_not_the_printed_number() {
    // The UK vinyl of 1975 prints the track as "B4"; it is the eleventh track of the album.
    let recordings = saved("bohemian_rhapsody");
    let by_id = |prefix: &str| {
        recordings
            .iter()
            .flat_map(|recording| recording.releases.iter())
            .find(|release| release.id.starts_with(prefix))
            .expect("a release with that id")
            .clone()
    };
    let vinyl = by_id("492511c2");
    assert_eq!(vinyl.position, Some(11));
    assert_eq!(vinyl.format.as_deref(), Some("12\" Vinyl"));
    assert_eq!(vinyl.year, Some(1975));
    let live = by_id("85fe5953");
    assert_eq!(live.position, Some(6));
    assert_eq!(live.secondary_types, vec!["Live".to_owned()]);
    assert_eq!(live.year, None);
}

#[test]
fn a_release_without_its_own_credit_has_the_recordings_artists() {
    let recordings = saved("radio_sylvan_esso");
    let (radio, album) = release(&recordings, "What Now");
    assert_eq!(album.artist_ids, vec![radio.artists[0].id.clone()]);
}

#[test]
fn a_samplers_credit_names_various_artists() {
    let recordings = saved("do_they_know");
    let (_, sampler) = release(&recordings, "Les Plus Grands Succès de Noël");
    assert_eq!(sampler.artist_ids, vec![VARIOUS_ARTISTS.to_owned()]);
    assert_eq!(sampler.primary_type.as_deref(), Some("Album"));
}

#[test]
fn a_release_without_a_date_has_no_year() {
    let recordings = saved("bohemian_rhapsody");
    assert!(
        recordings
            .iter()
            .flat_map(|recording| recording.releases.iter())
            .any(|release| release.year.is_none())
    );
}

#[test]
fn an_answer_that_is_not_json_is_an_error() {
    assert!(matches!(
        parse_recordings("<html>503</html>"),
        Err(IdentifyError::Answer(_))
    ));
}

#[test]
fn an_answer_without_recordings_is_an_error() {
    assert!(matches!(
        parse_recordings(r#"{"error":"busy"}"#),
        Err(IdentifyError::Answer(_))
    ));
}

#[test]
fn odd_fields_are_taken_as_absent() {
    let body = r#"{"recordings":[
        {"id":"r1","title":"T","length":"long","artist-credit":[{"name":"A","artist":{"id":"a1"}}],
         "releases":[{"id":"x1","title":"X","date":"19xx","status":"Bootleg",
                      "release-group":{"id":"g1","secondary-types":"Live"},
                      "media":[{"track-offset":-1}]}]},
        {"title":"no id"},
        {"id":"r2","title":"U"}
    ]}"#;
    let recordings = parse_recordings(body).expect("parses");
    assert_eq!(recordings.len(), 2, "a recording without an id is skipped");
    let r1 = &recordings[0];
    assert_eq!(r1.length_ms, None);
    let x1 = &r1.releases[0];
    assert_eq!(x1.year, None);
    assert!(!x1.official);
    assert_eq!(x1.secondary_types.len(), 0);
    assert_eq!(x1.position, None);
    assert_eq!(x1.primary_type, None);
    assert_eq!(x1.artist_ids, vec!["a1".to_owned()]);
    assert_eq!(recordings[1].releases.len(), 0);
    assert_eq!(recordings[1].artists.len(), 0);
}

#[test]
fn an_error_says_what_failed_and_why() {
    assert_eq!(
        IdentifyError::Answer("no recordings list".to_owned()).to_string(),
        "unusable answer: no recordings list"
    );
    assert_eq!(
        IdentifyError::Audio("Opus".to_owned()).to_string(),
        "no fingerprint: Opus"
    );
}

/// SPEC-more-tags 3: the credit as it reads, "Various Artists" for that artist, the recording's
/// artist without a credit of the release's own.
#[test]
fn a_release_carries_its_album_artist_and_disc() {
    let sampler = saved("do_they_know");
    let (_, sampler) = release(&sampler, "Les Plus Grands Succès de Noël");
    assert_eq!(sampler.album_artist.as_deref(), Some("Various Artists"));
    let radio = saved("radio_sylvan_esso");
    let (_, album) = release(&radio, "What Now");
    assert_eq!(album.album_artist.as_deref(), Some("Sylvan Esso"));
    assert_eq!(album.disc, Some(1));
}

/// What the saved answers say of every release: a disc from 1, later exactly when it is above 1.
#[test]
fn every_saved_release_has_a_disc() {
    let mut later = 0;
    for name in ["bohemian_rhapsody", "do_they_know", "ghostbusters"] {
        for release in saved(name).iter().flat_map(|recording| &recording.releases) {
            let disc = release.disc.expect("a disc");
            assert_eq!(release.later_disc, disc > 1, "{}", release.id);
            later += usize::from(disc > 1);
        }
    }
    assert!(later > 0, "the answers name songs on later discs");
}

fn one_release(recording_credit: &str, release: &str) -> FoundRelease {
    let body = format!(
        r#"{{"recordings":[{{"id":"r","title":"T","artist-credit":[{recording_credit}],
            "releases":[{{"id":"x","title":"A"{release}}}]}}]}}"#
    );
    parse_recordings(&body).expect("parses")[0].releases[0].clone()
}

#[test]
fn the_album_artist_is_the_credit_and_a_guest_is_none() {
    let one = r#"{"name":"Queen","artist":{"id":"q","name":"Queen"}}"#;
    let two = r#"{"name":"Queen","joinphrase":" feat. ","artist":{"id":"q","name":"Queen"}},
        {"name":"Guest","artist":{"id":"g","name":"Guest"}}"#;
    let hits = format!(
        r#","artist-credit":[{{"name":"Summer Hits","artist":{{"id":"{VARIOUS_ARTISTS}","name":"Various Artists"}}}}]"#
    );
    let own = format!(r#","artist-credit":[{two}]"#);
    for (recording, release, expected) in [
        (one, "", Some("Queen")),
        (two, "", None),
        (one, own.as_str(), Some("Queen feat. Guest")),
        (one, hits.as_str(), Some("Various Artists")),
        ("", "", None),
    ] {
        let found = one_release(recording, release);
        assert_eq!(found.album_artist.as_deref(), expected, "{release}");
    }
}

#[test]
fn a_medium_without_a_position_has_no_disc() {
    let one = r#"{"name":"Queen","artist":{"id":"q","name":"Queen"}}"#;
    for (media, disc) in [
        ("", None),
        (r#","media":[{"track-offset":3}]"#, None),
        (r#","media":[{"position":0,"track-offset":3}]"#, None),
        (r#","media":[{"position":3,"track-offset":3}]"#, Some(3)),
    ] {
        assert_eq!(one_release(one, media).disc, disc, "{media}");
    }
}
