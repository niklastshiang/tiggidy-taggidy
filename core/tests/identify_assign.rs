//! What the owner can choose from for a song they assign (SPEC-assign 2 and 3), over the answers
//! saved from `MusicBrainz` and over built ones.

use serde_json::{Value, json};
use tiggidy_core::identify::{AssignMatch, Via, assign_matches, assign_query, assign_start};

fn saved(name: &str) -> String {
    let path = format!(
        "{}/tests/data/identify/mb_search_{name}.json",
        env!("CARGO_MANIFEST_DIR")
    );
    std::fs::read_to_string(path).expect("saved answer")
}

fn release(title: &str, date: &str, kind: &str, secondary: &[&str]) -> Value {
    json!({
        "id": format!("release {title}"),
        "title": title,
        "status": "Official",
        "date": date,
        "release-group": {
            "id": format!("group {title}"),
            "primary-type": kind,
            "secondary-types": secondary,
        },
        "media": [{"position": 1, "track-offset": 2}],
    })
}

fn recording(id: &str, title: &str, length: Option<u64>, releases: &[Value]) -> Value {
    json!({
        "id": id,
        "title": title,
        "length": length,
        "artist-credit": [{"name": "Lina Falter", "artist": {"id": "lina", "name": "Lina Falter"}}],
        "releases": releases,
    })
}

fn matches(recordings: &[Value], duration_ms: Option<u64>) -> Vec<AssignMatch> {
    let body = json!({ "recordings": recordings }).to_string();
    assign_matches(&body, duration_ms).expect("the answer parses")
}

fn ids(matches: &[AssignMatch]) -> Vec<&str> {
    matches
        .iter()
        .map(|found| found.identity.recording_id.as_str())
        .collect()
}

#[test]
fn the_words_are_searched_up_to_two_letters_off_and_without_the_length() {
    assert_eq!(
        assign_query(" Papierboote (Live) ", "Falter & Tal").as_deref(),
        Some("recording:(+papierboote~ +live~) AND artist:(+falter~ +tal~)")
    );
}

#[test]
fn a_title_is_enough_and_an_artist_alone_is_not() {
    assert_eq!(
        assign_query("Papierboote", "  ").as_deref(),
        Some("recording:(+papierboote~)")
    );
    assert_eq!(assign_query(" ", "Lina Falter"), None);
}

#[test]
fn a_name_without_a_word_is_searched_as_it_is() {
    assert_eq!(
        assign_query("\"?\"", "!!!").as_deref(),
        Some("recording:\"\\\"?\\\"\" AND artist:\"!!!\"")
    );
}

#[test]
fn a_saved_answer_offers_the_song_on_its_album_first() {
    let found = assign_matches(&saved("bohemian_rhapsody"), Some(355_000)).expect("parses");
    let first = &found[0].identity;
    assert_eq!(first.title, "Bohemian Rhapsody");
    assert_eq!(first.artist, "Queen");
    assert_eq!(first.via, Via::Text);
    assert!(first.release.is_some());
    assert!((2..=10).contains(&found.len()), "{}", found.len());
}

#[test]
fn those_of_the_files_length_come_first_the_rest_keeps_its_order() {
    let found = matches(
        &[
            recording("no length", "A", None, &[]),
            recording("live", "B", Some(255_000), &[]),
            recording("fits", "C", Some(224_900), &[]),
            recording("just off", "D", Some(225_001), &[]),
        ],
        Some(222_000),
    );
    assert_eq!(ids(&found), ["fits", "no length", "live", "just off"]);
    assert_eq!(found[0].length_ms, Some(224_900));
}

#[test]
fn without_the_files_length_the_order_is_the_services() {
    let found = matches(
        &[
            recording("one", "A", Some(1), &[]),
            recording("two", "B", None, &[]),
        ],
        None,
    );
    assert_eq!(ids(&found), ["one", "two"]);
}

#[test]
fn the_release_is_the_artists_album_before_a_live_album_or_a_sampler() {
    let live = release("Live im Hafen", "2015", "Album", &["Live"]);
    let sampler = release("Sampler", "2010", "Album", &["Compilation"]);
    let album = release("Randnotizen", "2019", "Album", &[]);
    let title = |releases: &[Value]| {
        matches(&[recording("one", "A", None, releases)], None)[0]
            .identity
            .release
            .clone()
            .map(|release| (release.title, release.year, release.track_number))
    };
    assert_eq!(
        title(&[live.clone(), sampler, album]),
        Some(("Randnotizen".to_owned(), Some(2019), Some(3)))
    );
    // Identify would name no release here; the owner sees the album and chooses it.
    assert_eq!(
        title(&[live]),
        Some(("Live im Hafen".to_owned(), Some(2015), Some(3)))
    );
    assert_eq!(title(&[]), None);
}

#[test]
fn a_release_of_the_artists_goes_before_an_earlier_one_of_others() {
    let mut others = release("Weihnachten", "2001", "Album", &[]);
    others["artist-credit"] = json!([{"artist": {"id": "various", "name": "Various Artists"}}]);
    let live = release("Live im Hafen", "2015", "Album", &["Live"]);
    let found = matches(
        &[recording("one", "A", None, &[others.clone(), live])],
        None,
    );
    let album = |found: &[AssignMatch]| {
        let release = found[0].identity.release.as_ref();
        release.map(|release| release.title.clone())
    };
    assert_eq!(album(&found).as_deref(), Some("Live im Hafen"));
    let found = matches(&[recording("one", "A", None, &[others])], None);
    assert_eq!(album(&found).as_deref(), Some("Weihnachten"));
}

#[test]
fn recordings_that_would_write_the_same_are_one() {
    let album = || release("Randnotizen", "2019", "Album", &[]);
    let found = matches(
        &[
            recording("one", "Papierboote", Some(222_000), &[album()]),
            recording("alike", "papierboote", Some(222_999), &[album()]),
            recording("longer", "Papierboote", Some(223_000), &[album()]),
            recording("single", "Papierboote", Some(222_000), &[]),
            recording("no length", "Papierboote", None, &[album()]),
        ],
        Some(222_000),
    );
    assert_eq!(ids(&found), ["one", "longer", "single", "no length"]);
}

#[test]
fn at_most_ten_are_offered_and_one_without_a_title_is_not() {
    let mut recordings = vec![recording("none", " ", None, &[])];
    for n in 0..12 {
        recordings.push(recording(&format!("{n}"), &format!("Song {n}"), None, &[]));
    }
    let found = matches(&recordings, None);
    assert_eq!(found.len(), 10);
    assert_eq!(found[0].identity.recording_id, "0");
}

#[test]
fn an_answer_that_is_none_is_an_error() {
    assert!(assign_matches("<html>", None).is_err());
}

#[test]
fn the_page_starts_with_the_tags_and_what_is_missing_comes_from_the_files_name() {
    let start = |title: Option<&str>, artist: Option<&str>, file: &str| {
        let names = assign_start(title.map(str::to_owned), artist.map(str::to_owned), file);
        (names.title, names.artist)
    };
    let said = |title: &str, artist: &str| (title.to_owned(), artist.to_owned());
    let file = "07 Lina Falter - Papierboote.mp3";
    assert_eq!(start(Some("A"), Some("B"), file), said("A", "B"));
    assert_eq!(
        start(Some(" "), None, file),
        said("Papierboote", "Lina Falter")
    );
    assert_eq!(start(Some("A"), None, file), said("A", "Lina Falter"));
    assert_eq!(
        start(None, None, "track07_final.mp3"),
        said("track07_final", "")
    );
}
