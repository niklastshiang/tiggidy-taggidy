//! The names LRCLIB is asked with besides the whole artist tag, and what a further answer
//! changes (SPEC-lyrics-artist-fallback, lyrics-15).

use tiggidy_core::lyrics::lrclib::{
    Found, choose_lrclib_further, lrclib_extra_artists, merge_lrclib_extra,
};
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
        "Duo A (UK)",
        "Sunn O)))",
        "(Sandy) Alex G",
        "A (Featured B)",
        "A (ftp B)",
        "A (feather)",
        "Aftershock",
        "Soft ft",
    ] {
        assert_eq!(names(artist, None), Vec::<String>::new(), "{artist}");
    }
}

#[test]
fn a_bracketed_feature_part_cuts_the_artist_tag() {
    for artist in [
        "A (feat. B)",
        "A [ft. B]",
        "A (Featuring B)",
        "A (FEAT B)",
        "A ( ft B)",
        "A[feat.B]",
        "A   (Ft. B)",
        "A (feat. B) [UK]",
    ] {
        assert_eq!(names(artist, None), vec!["A"], "{artist}");
    }
    assert_eq!(
        names("A (feat. B)", Some("Album Artist")),
        vec!["Album Artist", "A"]
    );
    assert_eq!(names("(feat. B)", None), Vec::<String>::new());
    assert_eq!(names("A, B (feat. C)", None), vec!["A"]);
    assert_eq!(names("A (feat. B), C", None), vec!["A"]);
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

/// A record as LRCLIB documents it (id, name, trackName, artistName, albumName, duration,
/// instrumental, plainLyrics, syncedLyrics).
fn record(track: &str, artist: &str, seconds: f64, kind: &str) -> String {
    let (instrumental, plain, synced) = match kind {
        "synced" => ("false", r#""la""#, r#""[00:01.00] la""#),
        "plain" => ("false", r#""la""#, "null"),
        _ => ("true", "null", "null"),
    };
    format!(
        r#"{{"id":1,"name":"{track}","trackName":"{track}","artistName":"{artist}","albumName":"Sonder","duration":{seconds},"instrumental":{instrumental},"plainLyrics":{plain},"syncedLyrics":{synced}}}"#
    )
}

fn further(records: &[String]) -> Found {
    choose_lrclib_further(
        &format!("[{}]", records.join(",")),
        185_977,
        "Go Nuts!",
        &["Matstubs".to_owned(), "Matstubs, Chain$aw Huey".to_owned()],
    )
}

#[test]
fn the_record_of_go_nuts_by_matstubs_is_taken() {
    let found = further(&[record("Go Nuts!", "Matstubs", 186.0, "synced")]);
    assert!(matches!(found, Found::Synced { .. }), "{found:?}");
}

#[test]
fn a_record_of_another_artist_within_two_seconds_is_not_taken() {
    for kind in ["synced", "plain", "instrumental"] {
        assert_eq!(
            further(&[record("Go Nuts!", "Somebody Else", 186.0, kind)]),
            Found::NotFound,
            "{kind}"
        );
    }
}

#[test]
fn a_record_with_another_title_is_not_taken() {
    for kind in ["synced", "plain", "instrumental"] {
        assert_eq!(
            further(&[record("Go Nuts Again", "Matstubs", 186.0, kind)]),
            Found::NotFound,
            "{kind}"
        );
    }
}

#[test]
fn case_and_spacing_still_match() {
    let found = further(&[record("  go   NUTS! ", "MATSTUBS ", 186.0, "synced")]);
    assert!(matches!(found, Found::Synced { .. }), "{found:?}");
}

#[test]
fn the_whole_artist_tag_matches_too() {
    let found = further(&[record(
        "Go Nuts!",
        "Matstubs, Chain$aw Huey",
        186.0,
        "plain",
    )]);
    assert!(matches!(found, Found::Plain { .. }), "{found:?}");
}

#[test]
fn a_record_without_a_title_or_an_artist_is_not_taken() {
    let body = r#"[{"duration":186,"instrumental":false,"plainLyrics":"la","syncedLyrics":null}]"#;
    assert_eq!(
        choose_lrclib_further(body, 185_977, "Go Nuts!", &["Matstubs".to_owned()]),
        Found::NotFound
    );
}

#[test]
fn the_records_that_count_compete_as_before_and_the_others_do_not_block() {
    let found = further(&[
        record("Go Nuts!", "Somebody Else", 186.0, "synced"),
        record("Go Nuts!", "Matstubs", 186.0, "plain"),
        record("Go Nuts!", "Matstubs", 185.0, "synced"),
        record("Go Nuts!", "Matstubs", 200.0, "synced"),
    ]);
    assert!(matches!(found, Found::Synced { .. }), "{found:?}");
    // A sung record of another artist does not hide the instrumental one of this artist.
    assert_eq!(
        further(&[
            record("Go Nuts!", "Somebody Else", 186.0, "plain"),
            record("Go Nuts!", "Matstubs", 186.0, "instrumental"),
        ]),
        Found::Instrumental
    );
}
