//! The names LRCLIB is asked with besides the whole artist tag, and what a further answer
//! changes (SPEC-lyrics-artist-fallback, lyrics-15).

use tiggidy_core::lyrics::lrclib::{Found, lrclib_extra_artists, merge_lrclib_extra};
use tiggidy_core::tags::TimedLine;

fn names(artist: &str, album_artist: Option<&str>) -> Vec<String> {
    lrclib_extra_artists(artist, album_artist.map(str::to_owned))
}

fn synced(text: &str) -> Found {
    Found::Synced {
        lines: vec![TimedLine {
            start_ms: Some(1000),
            text: text.to_owned(),
        }],
    }
}

fn plain(text: &str) -> Found {
    Found::Plain {
        text: text.to_owned(),
    }
}

#[test]
fn the_case_of_go_nuts_asks_with_matstubs_once() {
    assert_eq!(
        names("Matstubs, Chain$aw Huey", Some("Matstubs")),
        vec!["Matstubs"]
    );
}

#[test]
fn without_an_album_artist_the_first_name_is_asked() {
    assert_eq!(names("Matstubs, Chain$aw Huey", None), vec!["Matstubs"]);
    assert_eq!(
        names("Matstubs, Chain$aw Huey", Some("  ")),
        vec!["Matstubs"]
    );
}

#[test]
fn the_album_artist_comes_before_the_first_name() {
    assert_eq!(
        names("Duo A, Guest", Some("The Label Act")),
        vec!["The Label Act", "Duo A"]
    );
}

#[test]
fn every_separator_cuts_and_the_first_cut_counts() {
    for artist in [
        "Duo A, Guest",
        "Duo A; Guest",
        "Duo A feat. Guest",
        "Duo A FEAT. Guest",
        "Duo A ft. Guest",
        "Duo A Ft. Guest",
        "Duo A featuring Guest",
        "Duo A FeaTuring Guest",
        "Duo A ft. Guest, Other; More",
        "Duo A, Guest feat. Other",
    ] {
        assert_eq!(names(artist, None), vec!["Duo A"], "{artist}");
    }
}

#[test]
fn parts_of_real_names_are_not_cut() {
    for artist in [
        "Simon & Garfunkel",
        "AC/DC",
        "Tom and Jerry",
        "Mahmut x Someone",
        "Duo A (feat. Guest)",
        "Aftershock",
        "Soft ft",
    ] {
        assert_eq!(names(artist, None), Vec::<String>::new(), "{artist}");
    }
}

#[test]
fn a_name_equal_to_the_whole_tag_is_not_asked_again() {
    assert_eq!(names("Matstubs", Some("Matstubs")), Vec::<String>::new());
    assert_eq!(names("Matstubs", Some("  matstubs ")), Vec::<String>::new());
    assert_eq!(names("Mat  Stubs", Some("mat stubs")), Vec::<String>::new());
    assert_eq!(
        names("Matstubs, Guest", Some("MATSTUBS, GUEST")),
        vec!["Matstubs"]
    );
}

#[test]
fn the_first_name_equal_to_the_album_artist_is_asked_once() {
    assert_eq!(names("Duo A, Guest", Some("duo a")), vec!["duo a"]);
    assert_eq!(names("Duo A, Guest", Some(" Duo  A ")), vec!["Duo  A"]);
}

#[test]
fn a_first_name_that_the_cut_leaves_empty_is_not_asked() {
    assert_eq!(names(", Guest", None), Vec::<String>::new());
    assert_eq!(names(" ; Guest", None), Vec::<String>::new());
}

#[test]
fn various_artists_values_are_not_asked() {
    for value in [
        "Various Artists",
        "various artists",
        "Various",
        "VA",
        "V.A.",
        "V/A",
        "Verschiedene Interpreten",
        "Verschiedene Künstler",
        "Diverse",
        "Diverse Interpreten",
        "Разные исполнители",
        "  Various   Artists ",
    ] {
        assert_eq!(
            names("Duo A feat. Guest", Some(value)),
            vec!["Duo A"],
            "{value}"
        );
    }
    assert_eq!(
        names("Various Artists, Guest", Some("Various Artists")),
        Vec::<String>::new()
    );
}

#[test]
fn at_most_two_names_are_asked() {
    for (artist, album_artist) in [
        ("A, B, C, D", Some("E")),
        ("A feat. B feat. C", Some("D")),
        ("A; B", None),
    ] {
        assert!(names(artist, album_artist).len() <= 2, "{artist}");
    }
    assert_eq!(names("A, B, C, D", Some("E")), vec!["E", "A"]);
}

/// The table of SPEC-lyrics-artist-fallback, the cells where a further request answered.
#[test]
fn merge_over_every_cell_of_the_table() {
    let cases = [
        // (have, extra, result)
        (Found::NotFound, Found::NotFound, Found::NotFound),
        (Found::NotFound, plain("f"), plain("f")),
        (Found::NotFound, synced("f"), synced("f")),
        (Found::NotFound, Found::Instrumental, Found::Instrumental),
        (plain("w"), Found::NotFound, plain("w")),
        (plain("w"), plain("f"), plain("w")),
        (plain("w"), synced("f"), synced("f")),
        (plain("w"), Found::Instrumental, plain("w")),
        // The whole tag's own synced lyrics are never replaced (and never asked for more).
        (synced("w"), synced("f"), synced("w")),
    ];
    for (have, extra, want) in cases {
        assert_eq!(
            merge_lrclib_extra(have.clone(), extra.clone()),
            want,
            "{have:?} then {extra:?}"
        );
    }
}

#[test]
fn merge_folds_two_further_answers_by_preference() {
    let fold = |have: Found, a: Found, b: Found| merge_lrclib_extra(merge_lrclib_extra(have, a), b);
    assert_eq!(
        fold(Found::NotFound, Found::Instrumental, plain("b")),
        plain("b")
    );
    assert_eq!(
        fold(Found::NotFound, Found::Instrumental, synced("b")),
        synced("b")
    );
    assert_eq!(fold(Found::NotFound, plain("a"), plain("b")), plain("a"));
    assert_eq!(fold(plain("w"), Found::NotFound, synced("b")), synced("b"));
    assert_eq!(
        fold(plain("w"), plain("a"), Found::Instrumental),
        plain("w")
    );
}
