//! A genre that `MusicBrainz` gave and the file does not have (SPEC-suggestions 3, task
//! genre-mood-11): the saved answers of `tests/data/genre_mood` (see `genre_mood_known.rs`), read and
//! chosen as the app does, set against the genre of a file.

use tiggidy_core::genre_mood::differs::differing_genres;
use tiggidy_core::genre_mood::known::{known_genres, read_genres};

fn saved(name: &str) -> String {
    let path = format!(
        "{}/tests/data/genre_mood/mb_genres_{name}.json",
        env!("CARGO_MANIFEST_DIR")
    );
    std::fs::read_to_string(&path).expect("saved answer")
}

/// What `MusicBrainz` knows of the song of a saved recording answer and its saved group answer.
fn known(recording: &str, group: &str) -> Vec<String> {
    known_genres(
        &read_genres(&saved(recording)).expect("the recording's answer reads"),
        &read_genres(&saved(group)).expect("the group's answer reads"),
    )
}

fn names(of: &[&str]) -> Vec<String> {
    of.iter().map(|name| (*name).to_owned()).collect()
}

fn differing(file: &str, musicbrainz: &[String]) -> Vec<String> {
    differing_genres(Some(file.to_owned()), musicbrainz.to_vec())
}

#[test]
fn a_precise_genre_that_is_none_of_the_real_answers_is_a_difference() {
    let found = known("recording_several", "group_several");
    assert!(!found.is_empty(), "the real answer has genres");
    assert_eq!(differing("Shoegaze", &found), found);
    assert_eq!(differing("Shoegaze; Dream Pop", &found), found);
}

#[test]
fn a_file_that_has_one_of_the_real_answers_genres_is_no_difference() {
    let found = known("recording_several", "group_several");
    for value in &found {
        assert_eq!(differing(value, &found), Vec::<String>::new(), "{value}");
    }
    // One agreeing value among several of the file's.
    let both = format!("Shoegaze; {}", found[0]);
    assert_eq!(differing(&both, &found), Vec::<String>::new());
}

#[test]
fn spelling_is_no_difference() {
    let found = names(&["Drum and Bass", "Hip Hop"]);
    for file in [
        "drum n bass",
        "Drum & Bass",
        "DRUM AND BASS",
        "hip-hop",
        "  Hip   Hop ",
        "jungle; drum and bass",
    ] {
        assert_eq!(differing(file, &found), Vec::<String>::new(), "{file}");
    }
}

#[test]
fn a_file_with_no_precise_genre_has_a_gap_not_a_difference() {
    let found = names(&["Hardstyle"]);
    assert_eq!(differing_genres(None, found.clone()), Vec::<String>::new());
    for file in [
        "",
        "  ",
        "Electronic",
        "Electronic; Rock",
        "Hip-Hop/Rap",
        "Rock, Pop",
    ] {
        assert_eq!(differing(file, &found), Vec::<String>::new(), "{file:?}");
    }
}

#[test]
fn a_precise_value_beside_a_top_category_counts() {
    let found = names(&["Hardstyle"]);
    assert_eq!(differing("Electronic; Gabber", &found), found);
    assert_eq!(differing("Rock/Shoegaze", &found), found);
}

#[test]
fn nothing_known_is_nothing_to_suggest() {
    assert_eq!(differing("Shoegaze", &[]), Vec::<String>::new());
    assert_eq!(
        differing_genres(Some("Shoegaze".to_owned()), Vec::new()),
        Vec::<String>::new()
    );
}
