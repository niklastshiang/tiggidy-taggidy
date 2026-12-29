//! The names that are only suggested (SPEC-names 6 and 7, task identify-15): swapped, misspelt,
//! another song by its sound; over built recordings and over saved answers.

use tiggidy_core::identify::answer::{Artist, Recording};
use tiggidy_core::identify::suggest::{
    suggest, suggest_by_text, suggest_heard, suggestion_kind, suggestion_query,
};
use tiggidy_core::identify::{
    Choice, Identity, SongClues, Suggestion, SuggestionKind, Via, identify_by_fingerprint,
};

const LENGTH: u64 = 200_000;

fn clues(title: &str, artist: &str) -> SongClues {
    SongClues {
        title: Some(title.to_owned()),
        artist: Some(artist.to_owned()),
        album: None,
        duration_ms: Some(LENGTH),
        file_name: "Track 01.mp3".to_owned(),
    }
}

fn recording(id: &str, title: &str, artist: &str) -> Recording {
    Recording {
        id: id.to_owned(),
        title: title.to_owned(),
        artists: vec![Artist {
            id: format!("artist of {artist}"),
            name: artist.to_owned(),
        }],
        credit: artist.to_owned(),
        length_ms: Some(LENGTH + 1_000),
        releases: Vec::new(),
        sources: 0,
    }
}

fn suggested(
    title: &str,
    artist: &str,
    found: &[Recording],
) -> Option<(String, String, SuggestionKind)> {
    suggest(&clues(title, artist), found).map(|s| (s.title, s.artist, s.kind))
}

fn name(title: &str, artist: &str, kind: SuggestionKind) -> (String, String, SuggestionKind) {
    (title.to_owned(), artist.to_owned(), kind)
}

// ---- the search -----------------------------------------------------------------------------

#[test]
fn the_search_asks_for_the_words_a_letter_or_two_off_or_the_names_swapped() {
    assert_eq!(
        suggestion_query(&clues("Bohemain Rhapsody", "Quen")).as_deref(),
        Some(
            "((recording:(+bohemain~ +rhapsody~) AND artist:(+quen~)) \
             OR (recording:\"Quen\" AND artist:\"Bohemain Rhapsody\")) \
             AND dur:[197000 TO 203000]"
        )
    );
}

#[test]
fn the_search_words_are_the_compared_ones_without_and_and_without_a_featuring_part() {
    let query = suggestion_query(&clues(
        "It's Over (feat. Someone) [Live]",
        "Simon & Garfunkel",
    ))
    .expect("a query");
    assert!(
        query.starts_with("((recording:(+its~ +over~ +live~) AND artist:(+simon~ +garfunkel~))"),
        "{query}"
    );
    // Quotes and backslashes of the swapped phrases are escaped.
    let quoted = suggestion_query(&clues("Say \"Yes\"", "AC\\DC")).expect("a query");
    assert!(
        quoted.contains(r#"recording:"AC\\DC" AND artist:"Say \"Yes\"""#),
        "{quoted}"
    );
}

#[test]
fn there_is_no_search_without_a_title_an_artist_and_a_length() {
    for clues in [
        SongClues {
            title: None,
            ..clues("Song", "Band")
        },
        SongClues {
            artist: Some("  ".to_owned()),
            ..clues("Song", "Band")
        },
        SongClues {
            duration_ms: None,
            ..clues("Song", "Band")
        },
        // Nothing of it is a letter or a digit.
        clues("!!!", "Band"),
        clues("Song", "&"),
    ] {
        assert_eq!(suggestion_query(&clues), None, "{clues:?}");
    }
}

// ---- swapped --------------------------------------------------------------------------------

#[test]
fn a_song_with_its_artist_as_title_and_its_title_as_artist_is_swapped() {
    let found = [recording("1", "Bohemian Rhapsody", "Queen")];
    assert_eq!(
        suggested("Queen", "Bohemian Rhapsody", &found),
        Some(name("Bohemian Rhapsody", "Queen", SuggestionKind::Swapped))
    );
    // Compared as `identify` compares: case, apostrophes, "&".
    let found = [recording("1", "It's Over", "Simon & Garfunkel")];
    assert_eq!(
        suggested("simon and garfunkel", "ITS OVER", &found),
        Some(name(
            "It's Over",
            "Simon & Garfunkel",
            SuggestionKind::Swapped
        ))
    );
}

#[test]
fn swapped_is_exactly_swapped() {
    let found = [recording("1", "Bohemian Rhapsody", "Queen")];
    for (title, artist) in [
        ("Queen", "Bohemian Rhapsodies"),
        ("Quen", "Bohemian Rhapsody"),
        ("Queen", "Other"),
    ] {
        assert_eq!(
            suggested(title, artist, &found),
            None,
            "{title} by {artist}"
        );
    }
}

// ---- misspelt -------------------------------------------------------------------------------

#[test]
fn a_title_an_artist_or_both_a_letter_or_two_off_are_misspelt() {
    let found = [recording(
        "1",
        "Bohemian Rhapsody",
        "Freddie and the Dreamers",
    )];
    for (title, artist) in [
        ("Bohemain Rhapsody", "Freddie and the Dreamers"),
        ("Bohemian Rapsody", "Freddie and the Dreamers"),
        ("Bohemian Rhapsody", "Fredie and the Dreamers"),
        ("Bohemian Rhapsody", "Fredie and the Dreemers"),
        ("Bohemian Rapsody", "Fredie & the Dreamers"),
        ("Bohemian Rhapsodyy", "Freddie and the Dreamerz"),
    ] {
        assert_eq!(
            suggested(title, artist, &found),
            Some(name(
                "Bohemian Rhapsody",
                "Freddie and the Dreamers",
                SuggestionKind::Misspelt
            )),
            "{title} by {artist}"
        );
    }
}

#[test]
fn more_than_two_letters_or_more_than_a_fifth_of_a_name_is_another_name() {
    let found = [recording(
        "1",
        "Bohemian Rhapsody",
        "Freddie and the Dreamers",
    )];
    for (title, artist) in [
        ("Bohemain Rapsody", "Freddie and the Dreamers"),
        ("Bohemian Rhapsody", "Fredy and the Dremers"),
        ("Bavarian Rhapsody", "Freddie and the Dreamers"),
    ] {
        assert_eq!(
            suggested(title, artist, &found),
            None,
            "{title} by {artist}"
        );
    }
    // A fifth of its length: none of four letters, one of five to nine, two from ten.
    let found = [recording("1", "Songs", "Queen")];
    assert_eq!(suggested("Song", "Queen", &found), None);
    assert_eq!(suggested("Songs", "Quen", &found), None);
    assert_eq!(
        suggested("Sangs", "Queen", &found),
        Some(name("Songs", "Queen", SuggestionKind::Misspelt))
    );
    assert_eq!(suggested("Sangz", "Queen", &found), None);
    let found = [recording("1", "Evergreens", "Queen")];
    assert_eq!(
        suggested("Evergrains", "Queen", &found),
        Some(name("Evergreens", "Queen", SuggestionKind::Misspelt))
    );
}

#[test]
fn the_first_artist_of_several_in_the_tag_is_compared_too() {
    let found = [recording("1", "Bohemian Rhapsody", "Freddie Mercury")];
    assert_eq!(
        suggested("Bohemian Rapsody", "Freddie Mercury, Brian May", &found),
        Some(name(
            "Bohemian Rhapsody",
            "Freddie Mercury",
            SuggestionKind::Misspelt
        ))
    );
}

#[test]
fn names_that_are_equal_as_compared_are_mere_spelling() {
    for (title, artist) in [
        ("bohemian rhapsody", "QUEEN"),
        ("Bohemian Rhapsody!", "Queen"),
        ("Bohemian Rhapsody (feat. Someone)", "Queen"),
    ] {
        let found = [recording("1", "Bohemian Rhapsody", "Queen")];
        assert_eq!(
            suggested(title, artist, &found),
            None,
            "{title} by {artist}"
        );
    }
}

#[test]
fn a_recording_under_the_songs_own_name_means_no_other_is_suggested() {
    let found = [
        recording("1", "Bohemian Rhapsodie", "Freddie Mercury"),
        recording("2", "Bohemian Rhapsody", "Freddie Mercury"),
    ];
    assert_eq!(
        suggested("Bohemian Rhapsodie", "Freddie Mercury", &found),
        None
    );
}

// ---- the length, and several that fit ---------------------------------------------------------

#[test]
fn the_length_is_within_three_seconds_and_must_be_known() {
    let mut found = [recording("1", "Bohemian Rhapsody", "Queen")];
    for (length, fits) in [
        (Some(LENGTH + 3_000), true),
        (Some(LENGTH - 3_000), true),
        (Some(LENGTH + 3_001), false),
        (Some(LENGTH - 3_001), false),
        (None, false),
    ] {
        found[0].length_ms = length;
        for (title, artist) in [
            ("Queen", "Bohemian Rhapsody"),
            ("Bohemian Rapsody", "Queen"),
        ] {
            assert_eq!(
                suggested(title, artist, &found).is_some(),
                fits,
                "{length:?} {title}"
            );
        }
    }
    found[0].length_ms = Some(LENGTH);
    let unknown = SongClues {
        duration_ms: None,
        ..clues("Queen", "Bohemian Rhapsody")
    };
    assert_eq!(suggest(&unknown, &found), None);
}

#[test]
fn several_recordings_under_one_name_are_one_suggestion() {
    let found = [
        recording("1", "Bohemian Rhapsody", "Freddie Mercury"),
        recording("2", "Bohemian Rhapsody", "Freddie Mercury"),
        recording("3", "bohemian rhapsody", "Freddie  Mercury"),
        recording("4", "Something Else", "Someone"),
    ];
    assert_eq!(
        suggested("Bohemian Rapsody", "Freddie Mercury", &found),
        Some(name(
            "Bohemian Rhapsody",
            "Freddie Mercury",
            SuggestionKind::Misspelt
        ))
    );
}

#[test]
fn several_names_that_fit_alike_give_no_suggestion() {
    let found = [
        recording("1", "Bohemian Rhapsody", "Freddie Mercury"),
        recording("2", "Bohemian Rhapsode", "Freddie Mercury"),
    ];
    assert_eq!(
        suggested("Bohemian Rhapsodi", "Freddie Mercury", &found),
        None
    );
    // Swapped one way and misspelt the other.
    let found = [
        recording("1", "Duran", "Durans"),
        recording("2", "Durans", "Durans"),
    ];
    assert_eq!(suggested("Durans", "Duran", &found), None);
}

#[test]
fn a_song_without_a_title_or_an_artist_gets_no_suggestion() {
    let found = [recording("1", "Bohemian Rhapsody", "Queen")];
    for clues in [
        SongClues {
            title: None,
            ..clues("x", "Queen")
        },
        SongClues {
            artist: None,
            ..clues("Bohemian Rapsody", "x")
        },
        clues(" ", "Queen"),
    ] {
        assert_eq!(suggest(&clues, &found), None, "{clues:?}");
    }
    assert_eq!(suggest(&clues("Bohemian Rapsody", "Queen"), &[]), None);
}

// ---- another song by its sound ------------------------------------------------------------------

fn identity(title: &str, artist: &str, via: Via) -> Identity {
    Identity {
        recording_id: "r".to_owned(),
        title: title.to_owned(),
        artist: artist.to_owned(),
        release: None,
        via,
        other_groups: Vec::new(),
        cover_releases: Vec::new(),
        own_album: None,
        editions: Vec::new(),
        knows_discs: false,
    }
}

#[test]
fn a_song_recognised_by_its_sound_alone_under_another_name_is_suggested() {
    let heard = identity(
        "Get Lucky",
        "Daft Punk feat. Pharrell Williams",
        Via::Fingerprint,
    );
    assert_eq!(
        suggest_heard(&clues("Track 7", "Various"), &heard),
        Some(Suggestion {
            title: "Get Lucky".to_owned(),
            artist: "Daft Punk feat. Pharrell Williams".to_owned(),
            kind: SuggestionKind::Heard,
        })
    );
    // One of the two is right: the other is still another name.
    assert!(suggest_heard(&clues("Get Lucky", "Various"), &heard).is_some());
    assert!(suggest_heard(&clues("Track 7", "Daft Punk"), &heard).is_some());
}

#[test]
fn a_song_heard_under_its_own_name_or_found_by_its_tags_gets_no_suggestion() {
    let heard = identity(
        "Get Lucky",
        "Daft Punk feat. Pharrell Williams",
        Via::Fingerprint,
    );
    for (title, artist) in [
        ("Get Lucky", "Daft Punk feat. Pharrell Williams"),
        ("get lucky", "DAFT PUNK"),
        (
            "Get Lucky (feat. Pharrell Williams)",
            "Daft Punk, Pharrell Williams",
        ),
    ] {
        assert_eq!(
            suggest_heard(&clues(title, artist), &heard),
            None,
            "{title} by {artist}"
        );
    }
    for via in [Via::Text, Via::Both] {
        let found = identity("Get Lucky", "Daft Punk", via);
        assert_eq!(
            suggest_heard(&clues("Track 7", "Various"), &found),
            None,
            "{via:?}"
        );
    }
    // A song without names gets them filled (SPEC-identify 6): nothing to suggest.
    let bare = SongClues {
        title: None,
        artist: None,
        ..clues("x", "y")
    };
    assert_eq!(suggest_heard(&bare, &heard), None);
}

// ---- saved answers ------------------------------------------------------------------------------

/// A case of `scripts/fetch_identify_fixtures.py --suggest`: its tags, the query it was fetched
/// with and `MusicBrainz`'s answer.
fn saved(name: &str) -> (SongClues, String, String) {
    let cases: serde_json::Value =
        serde_json::from_str(include_str!("data/identify/suggest_cases.json")).expect("cases");
    let case = &cases[name];
    let text = |key: &str| case[key].as_str().expect(key).to_owned();
    let clues = SongClues {
        duration_ms: case["duration_ms"].as_u64(),
        ..clues(&text("title"), &text("artist"))
    };
    let path = format!(
        "{}/tests/data/identify/suggest_{name}.json",
        env!("CARGO_MANIFEST_DIR")
    );
    let body = std::fs::read_to_string(path).expect("saved answer");
    (clues, text("query"), body)
}

#[test]
fn the_saved_answers_were_fetched_with_the_cores_query() {
    for name in ["misspelt", "swapped", "nothing"] {
        let (clues, query, _) = saved(name);
        assert_eq!(suggestion_query(&clues), Some(query), "{name}");
    }
}

#[test]
fn the_three_kinds_over_saved_answers() {
    let queen = |kind| {
        Some(Suggestion {
            title: "Bohemian Rhapsody".to_owned(),
            artist: "Queen".to_owned(),
            kind,
        })
    };
    let (tags, _, body) = saved("misspelt");
    assert_eq!(
        suggest_by_text(&tags, &body),
        Ok(queen(SuggestionKind::Misspelt))
    );
    let (tags, _, body) = saved("swapped");
    assert_eq!(
        suggest_by_text(&tags, &body),
        Ok(queen(SuggestionKind::Swapped))
    );
    let (tags, _, body) = saved("nothing");
    assert_eq!(suggest_by_text(&tags, &body), Ok(None));

    // By its sound: AcoustID's saved answer for a file whose tags name something else.
    let tagged = SongClues {
        duration_ms: Some(369_000),
        ..clues("Track 7", "Various")
    };
    let acoustid = std::fs::read_to_string(format!(
        "{}/tests/data/identify/acoustid_get_lucky.json",
        env!("CARGO_MANIFEST_DIR")
    ))
    .expect("saved answer");
    let Ok(Choice::Match { identity }) = identify_by_fingerprint(&tagged, &acoustid, None) else {
        panic!("not recognised by its sound");
    };
    let suggestion = suggest_heard(&tagged, &identity).expect("a suggestion");
    assert_eq!(suggestion.kind, SuggestionKind::Heard);
    assert_eq!(suggestion.title, "Get Lucky");
    assert!(
        suggestion.artist.starts_with("Daft Punk"),
        "{}",
        suggestion.artist
    );
}

#[test]
fn an_answer_that_is_no_search_answer_is_an_error() {
    assert!(suggest_by_text(&clues("Song", "Band"), "<html>").is_err());
}

// ---- why a name is suggested, from the names alone ------------------------------------------

#[test]
fn the_reason_is_told_from_the_names_the_way_the_suggestion_decides_it() {
    // Swapped: this artist as the title and this title as the artist, as the search compares.
    assert_eq!(
        suggestion_kind("Queen", "Bohemian Rhapsody", "Bohemian Rhapsody", "Queen"),
        Some(SuggestionKind::Swapped)
    );
    // A credit with more artists: the first tag artist is the title, and the title is among them.
    assert_eq!(
        suggestion_kind(
            "QUEEN",
            "bohemian rhapsody",
            "Bohemian Rhapsody",
            "Queen & David Bowie"
        ),
        Some(SuggestionKind::Swapped)
    );
    // Misspelt: a letter or two off, in either name.
    assert_eq!(
        suggestion_kind("Bohemain Rhapsody", "Queen", "Bohemian Rhapsody", "Queen"),
        Some(SuggestionKind::Misspelt)
    );
    assert_eq!(
        suggestion_kind("Bohemian Rhapsody", "Quuen", "Bohemian Rhapsody", "Queen"),
        Some(SuggestionKind::Misspelt)
    );
}

#[test]
fn whatever_suggest_decides_the_reason_from_the_names_agrees_with_it() {
    for (title, artist, found) in [
        (
            "Rhapsody",
            "Queen",
            vec![recording("r1", "Queen", "Rhapsody")],
        ),
        (
            "Bohemain Rhapsody",
            "Queen",
            vec![recording("r2", "Bohemian Rhapsody", "Queen")],
        ),
    ] {
        let s = suggest(&clues(title, artist), &found).expect("a suggestion");
        assert_eq!(
            suggestion_kind(title, artist, &s.title, &s.artist),
            Some(s.kind)
        );
    }
}

// ---- the reason and the suggestion agree over the credit's own parts -------------------------

fn credited_to(id: &str, title: &str, artists: &[&str], credit: &str) -> Recording {
    Recording {
        artists: artists
            .iter()
            .map(|name| Artist {
                id: format!("artist of {name}"),
                name: (*name).to_owned(),
            })
            .collect(),
        credit: credit.to_owned(),
        ..recording(id, title, credit)
    }
}

#[test]
fn the_reason_agrees_with_the_suggestion_for_every_part_of_a_credit() {
    // (tag title, tag artist, recording title, its separate artists, its credit)
    let cases = [
        (
            "David Bowie",
            "Under Pressure",
            "Under Pressure",
            vec!["Queen", "David Bowie"],
            "Queen & David Bowie",
        ),
        (
            "Queen",
            "Under Pressure",
            "Under Pressure",
            vec!["Queen", "David Bowie"],
            "Queen & David Bowie",
        ),
        (
            "David Bowie",
            "Under Pressure",
            "Under Pressure",
            vec!["Queen", "David Bowie"],
            "Queen, David Bowie",
        ),
        (
            "David Bowie",
            "Under Pressure",
            "Under Pressure",
            vec!["Queen", "David Bowie"],
            "Queen x David Bowie",
        ),
        (
            "David Bowie",
            "Under Pressure",
            "Under Pressure",
            vec!["Queen", "David Bowie"],
            "Queen feat. David Bowie",
        ),
        (
            "David Bowie",
            "Under Pressure",
            "Under Pressure",
            vec!["Queen", "David Bowie"],
            "Queen and David Bowie",
        ),
        (
            "Under Pressure",
            "Quuen",
            "Under Pressure",
            vec!["Queen", "David Bowie"],
            "Queen & David Bowie",
        ),
    ];
    for (title, artist, new_title, artists, credit) in cases {
        let found = [credited_to("r", new_title, &artists, credit)];
        let s = suggest(&clues(title, artist), &found).expect("a suggestion");
        assert_eq!(
            suggestion_kind(title, artist, &s.title, &s.artist),
            Some(s.kind),
            "{title} / {artist} -> {credit}"
        );
    }
}

#[test]
fn a_reason_the_credits_text_cannot_tell_is_none_not_a_wrong_one() {
    // The recording knows two artists, one of them called "Tyler, The Creator"; its credit's text
    // cuts at the comma, so the whole name is never one of its parts.
    let found = [credited_to(
        "r",
        "Under Pressure",
        &["Tyler, The Creator", "Kali Uchis"],
        "Tyler, The Creator & Kali Uchis",
    )];
    let s = suggest(&clues("Tyler, The Creator", "Under Pressure"), &found).expect("a suggestion");
    assert_eq!(s.kind, SuggestionKind::Swapped);
    assert_eq!(
        suggestion_kind("Tyler, The Creator", "Under Pressure", &s.title, &s.artist),
        None
    );
    // The same names, and names that have nothing to do with each other, give no reason either.
    assert_eq!(suggestion_kind("Song", "Band", "Song", "Band"), None);
    // "Quen" is too short to be a misspelling of anything: `suggest` finds nothing for it either.
    assert_eq!(
        suggestion_kind("Bohemian Rhapsody", "Quen", "Bohemian Rhapsody", "Queen"),
        None
    );
    assert_eq!(suggestion_kind("Song", "Band", "Other", "Someone"), None);
}
