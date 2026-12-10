//! The genres `MusicBrainz` knows (SPEC-genre-mood 3 and 5, task genre-mood-7): reading a lookup
//! answer (`inc=genres`) and choosing the one to three names from the recording's genres and its
//! release group's.
//!
//! The saved answers in `tests/data/genre_mood/mb_genres_*.json` are cut from what the spike
//! kept of real lookups (`spikes/genre-mood/work/musicbrainz.jsonl`, 2026-12-08): that file holds
//! each entity's genres as names with their vote counts, not the raw answers, so they are put back
//! into the documented shape of the API, `{"genres": [{"count": 5, "name": "rock"}]}` in the
//! API's order (by name), and nothing else of the answer is kept: no ids, titles or disambiguations.
//! The genre lists are public `MusicBrainz` data; they name no song and no file. The recording's
//! list is the sum over up to three recordings the spike matched, the group's is one release
//! group's. Edge cases the real answers do not have (no votes, a name the table spells otherwise)
//! are written in the tests.

use tiggidy_core::genre_mood::hear::GenreError;
use tiggidy_core::genre_mood::known::{Votes, has_table_genre, known_genres, read_genres};
use tiggidy_core::genre_mood::names::{Kind, added, never, spelling_of, styles};
use tiggidy_core::tags::top_categories;

fn saved(name: &str) -> String {
    let path = format!(
        "{}/tests/data/genre_mood/mb_genres_{name}.json",
        env!("CARGO_MANIFEST_DIR")
    );
    std::fs::read_to_string(&path).expect("saved answer")
}

fn votes(name: &str, count: u32) -> Votes {
    Votes {
        name: name.to_owned(),
        votes: count,
    }
}

fn genres(of: &[(&str, u32)]) -> Vec<Votes> {
    of.iter().map(|(name, count)| votes(name, *count)).collect()
}

fn read(name: &str) -> Vec<Votes> {
    read_genres(&saved(name)).expect("the saved answer reads")
}

/// What is known of a recording and a group with these genres.
fn known(recording: &[(&str, u32)], group: &[(&str, u32)]) -> Vec<String> {
    known_genres(&genres(recording), &genres(group))
}

// ---- reading an answer ----

#[test]
fn an_answer_gives_its_genres_with_their_votes_in_its_order() {
    let found = read("recording_several");
    assert_eq!(found.len(), 14);
    assert_eq!(found[0], votes("alternative metal", 4));
    assert!(found.contains(&votes("rock", 5)));
    assert!(found.contains(&votes("rap metal", 1)));
    let names: Vec<&str> = found.iter().map(|found| found.name.as_str()).collect();
    let mut sorted = names.clone();
    sorted.sort_unstable();
    assert_eq!(
        names, sorted,
        "the saved answer is in the API's order, by name"
    );
}

#[test]
fn an_answer_of_a_release_group_reads_the_same_way() {
    let found = read("group_several");
    assert_eq!(found.len(), 15);
    assert!(found.contains(&votes("hip hop", 9)));
    assert!(found.contains(&votes("east coast hip hop", 3)));
}

#[test]
fn an_answer_without_genres_gives_none() {
    assert_eq!(read("recording_none"), []);
    assert_eq!(read_genres(r#"{"genres":[],"title":"x"}"#), Ok(vec![]));
}

#[test]
fn what_the_answer_says_besides_its_genres_is_left_alone() {
    let answer = r#"{"id":"x","title":"A song","length":201000,"genres":[
        {"count":2,"disambiguation":"","id":"y","name":"punk"}],"disambiguation":""}"#;
    assert_eq!(read_genres(answer), Ok(genres(&[("punk", 2)])));
}

#[test]
fn text_that_is_no_list_of_genres_is_a_bad_answer() {
    for broken in [
        "",
        "not json",
        "[]",
        "null",
        r#"{"error":"Not Found"}"#,
        r#"{"genres":"rock"}"#,
        r#"{"genres":[{"count":1}]}"#,
        r#"{"genres":[{"name":"rock"}]}"#,
        r#"{"genres":[{"name":"rock","count":1.5}]}"#,
        r#"{"genres":[{"name":"rock","count":-1.5}]}"#,
        r#"{"genres":[{"name":"rock","count":"3"}]}"#,
        r#"{"genres":[{"name":7,"count":3}]}"#,
        r#"{"genres":["rock"]}"#,
        r#"{"genres":[{"name":"rock","count":99999999999}]}"#,
        r#"{"genres":[{"name":"rock","count":1}"#,
    ] {
        let read = read_genres(broken);
        assert!(
            matches!(read, Err(GenreError::BadAnswer(_))),
            "{broken}: {read:?}"
        );
    }
}

#[test]
fn a_negative_count_is_no_votes() {
    // Changed on purpose (review of genre-mood-7): it was a bad answer, now it reads as 0 votes.
    let answer = r#"{"genres":[{"name":"rock","count":-1},{"name":"punk","count":2}]}"#;
    assert_eq!(read_genres(answer), Ok(genres(&[("rock", 0), ("punk", 2)])));
    let only = read_genres(r#"{"genres":[{"name":"hardstyle","count":-3}]}"#).expect("reads");
    assert_eq!(known_genres(&only, &[]), [] as [&str; 0]);
    assert_eq!(known_genres(&only, &genres(&[("punk", 1)])), ["Punk"]);
}

#[test]
fn a_bad_answer_says_what_is_wrong() {
    let said = read_genres("not json")
        .expect_err("is no answer")
        .to_string();
    assert!(said.starts_with("not a list of genres: "), "{said}");
}

// ---- the names ----

#[test]
fn the_most_voted_come_first_and_never_more_than_three() {
    let names = known_genres(&read("recording_several"), &[]);
    // Rock (5) is a top category, blues too; the other 12 give three by their votes: ties by name.
    assert_eq!(names, ["Alternative Metal", "Alternative Rock", "Nu Metal"]);
    assert_eq!(
        known(
            &[
                ("punk", 1),
                ("emo", 7),
                ("grunge", 3),
                ("shoegaze", 5),
                ("ska", 2)
            ],
            &[]
        ),
        ["Emo", "Shoegaze", "Grunge"]
    );
}

#[test]
fn equal_votes_are_ordered_by_name() {
    assert_eq!(
        known(
            &[("shoegaze", 2), ("emo", 2), ("grunge", 2), ("punk", 2)],
            &[]
        ),
        ["Emo", "Grunge", "Punk"]
    );
    assert_eq!(
        known(
            &[("punk", 2), ("grunge", 2), ("emo", 2), ("shoegaze", 2)],
            &[]
        ),
        ["Emo", "Grunge", "Punk"]
    );
}

#[test]
fn a_genre_without_votes_is_not_taken() {
    assert_eq!(known(&[("punk", 0), ("emo", 1)], &[]), ["Emo"]);
    assert_eq!(known(&[("punk", 0)], &[("emo", 4)]), ["Emo"]);
    assert_eq!(known(&[("punk", 0)], &[("emo", 0)]), [] as [&str; 0]);
}

#[test]
fn the_recordings_genres_are_taken_and_those_of_the_group_are_not() {
    let group = read("group_several");
    let names = known_genres(&read("recording_several"), &group);
    assert_eq!(names, ["Alternative Metal", "Alternative Rock", "Nu Metal"]);
    // A genre only the group has is left out while the recording has a precise one.
    assert_eq!(known(&[("punk", 1)], &[("emo", 9)]), ["Punk"]);
}

#[test]
fn when_none_of_the_recordings_genres_is_precise_the_groups_are_taken() {
    let group = read("group_several");
    let only_top = read("recording_only_top");
    assert_eq!(
        known_genres(&only_top, &group),
        ["Alternative Metal", "Nu Metal", "East Coast Hip Hop"]
    );
    assert_eq!(known(&[], &[("emo", 9), ("punk", 4)]), ["Emo", "Punk"]);
    assert_eq!(
        known_genres(&read("recording_none"), &group),
        known_genres(&only_top, &group)
    );
}

#[test]
fn nothing_is_known_when_neither_has_a_precise_genre() {
    assert_eq!(known(&[], &[]), [] as [&str; 0]);
    assert_eq!(
        known_genres(&read("recording_only_top"), &[]),
        [] as [&str; 0]
    );
    assert_eq!(
        known(&[("pop", 3)], &[("rock", 4), ("hip hop", 2)]),
        [] as [&str; 0]
    );
}

#[test]
fn a_genre_of_the_table_is_taken_at_once_in_the_tables_spelling() {
    assert_eq!(known(&[("gangsta rap", 3)], &[]), ["Gangsta Rap"]);
    assert_eq!(known(&[("drum n bass", 3)], &[]), ["Drum and Bass"]);
    assert_eq!(known(&[("drum and bass", 3)], &[]), ["Drum and Bass"]);
    assert_eq!(known(&[("hardstyle", 3)], &[]), ["Hardstyle"]);
    assert_eq!(known(&[("Hip-Hop", 9), ("boom bap", 1)], &[]), ["Boom Bap"]);
    // A genre of the owner's music the model has not.
    assert_eq!(known(&[("frenchcore", 3)], &[]), ["Frenchcore"]);
    assert_eq!(known(&[("symphonic metal", 3)], &[]), ["Symphonic Metal"]);
    assert_eq!(known(&[("trap edm", 3)], &[]), ["Trap EDM"]);
    // The table's spelling wins over MusicBrainz's lower case and over the model's name.
    assert_eq!(spelling_of("Drum n Bass"), Some("Drum and Bass"));
    assert_eq!(spelling_of("symphonic metal"), Some("Symphonic Metal"));
    assert_eq!(spelling_of("trance metal"), None);
    assert_eq!(known(&[("boogie woogie", 1)], &[]), ["Boogie-Woogie"]);
}

#[test]
fn two_names_of_one_genre_are_given_once() {
    assert_eq!(
        known(&[("drum n bass", 5), ("drum and bass", 4), ("dub", 1)], &[]),
        ["Drum and Bass", "Dub"]
    );
}

#[test]
fn another_genre_is_taken_only_when_there_is_no_other_precise_one() {
    // The only one: taken, in title case.
    assert_eq!(known(&[("trance metal", 2)], &[]), ["Trance Metal"]);
    assert_eq!(known(&[], &[("trance metal", 2)]), ["Trance Metal"]);
    // Beside a genre of the table, in the same list or in the other: left out.
    assert_eq!(
        known_genres(&read("recording_unknown"), &[]),
        ["Electronicore"]
    );
    assert_eq!(known(&[("trance metal", 9)], &[("emo", 1)]), ["Emo"]);
    assert_eq!(
        known(&[("trance metal", 9), ("emo", 1)], &[("trance metal", 4)]),
        ["Emo"]
    );
    // Beside a top category it is the only precise one: taken.
    assert_eq!(
        known(&[("rock", 9), ("trance metal", 1)], &[]),
        ["Trance Metal"]
    );
    // Both lists have only others: the recording's.
    assert_eq!(
        known(&[("trance metal", 1)], &[("fidget house", 8)]),
        ["Trance Metal"]
    );
    assert_eq!(
        known(&[("trance metal", 1), ("fidget house", 3)], &[]),
        ["Fidget House", "Trance Metal"]
    );
}

#[test]
fn another_genre_is_spelt_in_title_case() {
    let spelt = |name: &str| known(&[(name, 1)], &[]);
    assert_eq!(spelt("post-dubstep"), ["Post-Dubstep"]);
    assert_eq!(spelt("country rap fusion"), ["Country Rap Fusion"]);
    assert_eq!(spelt("music of the world"), ["Music of the World"]);
    assert_eq!(spelt("uk bass fusion"), ["UK Bass Fusion"]);
    assert_eq!(spelt("jazz/funk crossover"), ["Jazz/Funk Crossover"]);
    assert_eq!(spelt("the sound"), ["The Sound"]);
}

#[test]
fn small_words_and_special_words_are_spelt_as_the_python_proposal_does() {
    let spelt = |name: &str| known(&[(name, 1)], &[]);
    assert_eq!(spelt("chanson à texte"), ["Chanson à Texte"]);
    assert_eq!(spelt("puirt à beul"), ["Puirt à Beul"]);
    assert_eq!(spelt("à la mode"), ["À la Mode"]);
    assert_eq!(spelt("de la soul fusion"), ["De la Soul Fusion"]);
    assert_eq!(spelt("flow of the dj"), ["Flow of the DJ"]);
    assert_eq!(spelt("dj mpb fusion"), ["DJ MPB Fusion"]);
    assert_eq!(spelt("lo-fi y k-pop mix"), ["Lo-Fi y K-Pop Mix"]);
    assert_eq!(spelt("us/uk crossover"), ["US/UK Crossover"]);
}

#[test]
fn no_top_category_is_ever_given_in_any_language_of_the_list() {
    assert_eq!(top_categories().len(), 54);
    for top in top_categories() {
        for spelling in [top.to_string(), top.to_uppercase(), format!("  {top} ")] {
            assert_eq!(known(&[(&spelling, 9)], &[]), [] as [&str; 0], "{spelling}");
            assert_eq!(known(&[], &[(&spelling, 9)]), [] as [&str; 0], "{spelling}");
            assert_eq!(
                known(&[(&spelling, 9), ("hardstyle", 1)], &[(&spelling, 9)]),
                ["Hardstyle"],
                "{spelling}"
            );
        }
    }
}

#[test]
fn a_name_that_is_never_taken_is_never_given() {
    for name in never() {
        let lower = name.to_lowercase();
        assert_eq!(known(&[(&lower, 9)], &[]), [] as [&str; 0], "{name}");
        assert_eq!(known(&[], &[(&lower, 9)]), [] as [&str; 0], "{name}");
        assert_eq!(
            known(&[(&lower, 9), ("hardstyle", 1)], &[]),
            ["Hardstyle"],
            "{name}"
        );
    }
    assert_eq!(
        known(
            &[("experimental", 5), ("instrumental", 4), ("electro", 3)],
            &[("spoken word", 2)]
        ),
        [] as [&str; 0]
    );
}

#[test]
fn the_names_of_the_styles_that_are_none_are_not_given() {
    for lone in [
        "interview",
        "soundtrack",
        "story",
        "audiobook",
        "field recording",
        "Interview",
        "Soundtrack",
    ] {
        assert_eq!(known(&[(lone, 3)], &[]), [] as [&str; 0], "{lone}");
        assert_eq!(known(&[], &[(lone, 3)]), [] as [&str; 0], "{lone}");
    }
    // Poetry and Musical are the two that the list of the owner's genres takes (see the names test).
    assert_eq!(known(&[("musical", 2)], &[]), ["Musical"]);
    assert_eq!(known(&[("poetry", 2)], &[]), ["Poetry"]);
}

#[test]
fn every_genre_of_the_table_is_taken_and_none_is_a_top_category() {
    let mut every: Vec<&str> = added().to_vec();
    for row in styles() {
        if let Kind::Genre(name) = row.kind {
            every.push(name);
        }
    }
    for name in every {
        let lower = name.to_lowercase();
        assert_eq!(known(&[(&lower, 1)], &[]), [name], "{name}");
    }
}

// ---- whether a list has a genre of the table ----

#[test]
fn a_list_has_a_table_genre_when_a_voted_name_is_in_the_table() {
    assert!(has_table_genre(&genres(&[("rock", 3), ("hardstyle", 2)])));
    assert!(has_table_genre(&genres(&[("hardstyle", 1)])));
}

#[test]
fn a_list_without_a_table_genre_has_none() {
    assert!(!has_table_genre(&[]));
    // A top category is no genre of the table, nor a name that is never taken, nor one nobody
    // voted for, nor one the table does not know.
    assert!(!has_table_genre(&genres(&[("electronic", 4)])));
    assert!(!has_table_genre(&genres(&[("hardstyle", 0)])));
    assert!(!has_table_genre(&genres(&[("zzz not a genre", 5)])));
}
