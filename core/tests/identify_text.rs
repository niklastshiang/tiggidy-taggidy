//! SPEC-identify rules 1 and 2: what a song is searched by, and how titles and artists compare.

use tiggidy_core::identify::text::{artist_names, normalise, split_file_name, without_addition};
use tiggidy_core::identify::{SongClues, search_query};

fn clues(title: Option<&str>, artist: Option<&str>, file_name: &str) -> SongClues {
    SongClues {
        title: title.map(str::to_owned),
        artist: artist.map(str::to_owned),
        album: None,
        duration_ms: None,
        file_name: file_name.to_owned(),
    }
}

#[test]
fn normalising_ignores_case_punctuation_and_spacing() {
    assert_eq!(normalise("  Bohemian   RHAPSODY! "), "bohemian rhapsody");
    assert_eq!(
        normalise("Do They Know It’s Christmas?"),
        "do they know its christmas"
    );
    assert_eq!(
        normalise("Do They Know It's Christmas"),
        "do they know its christmas"
    );
    assert_eq!(normalise("Die Mensch·Maschine"), "die mensch maschine");
    assert_eq!(normalise("Die Mensch-Maschine"), "die mensch maschine");
}

#[test]
fn normalising_reads_an_ampersand_as_and() {
    assert_eq!(normalise("Simon & Garfunkel"), "simon and garfunkel");
    assert_eq!(normalise("Simon and Garfunkel"), "simon and garfunkel");
}

#[test]
fn normalising_keeps_letters_of_other_alphabets() {
    assert_eq!(normalise("Für Elise"), "für elise");
    assert_eq!(normalise("Ёлка"), "ёлка");
}

#[test]
fn normalising_drops_a_featuring_part() {
    assert_eq!(
        normalise("Get Lucky (feat. Pharrell Williams)"),
        "get lucky"
    );
    assert_eq!(
        normalise("Get Lucky [feat. Pharrell Williams]"),
        "get lucky"
    );
    assert_eq!(normalise("Get Lucky (ft. Pharrell)"), "get lucky");
    assert_eq!(normalise("Daft Punk feat. Pharrell Williams"), "daft punk");
    assert_eq!(normalise("Daft Punk ft. Pharrell Williams"), "daft punk");
    assert_eq!(
        normalise("Daft Punk featuring Pharrell Williams"),
        "daft punk"
    );
    assert_eq!(normalise("Daft Punk Feat Pharrell"), "daft punk");
}

#[test]
fn normalising_keeps_a_bracketed_version() {
    assert_eq!(normalise("Get Lucky (Radio Edit)"), "get lucky radio edit");
    assert_eq!(normalise("About a Girl [Live]"), "about a girl live");
}

#[test]
fn a_word_that_only_starts_like_feat_stays() {
    assert_eq!(normalise("Feature Presentation"), "feature presentation");
    assert_eq!(normalise("The Feat"), "the feat");
}

#[test]
fn the_artist_tag_names_the_whole_credit_and_its_first_artist() {
    assert_eq!(
        artist_names("Daft Punk feat. Pharrell Williams"),
        vec!["daft punk".to_owned()]
    );
    assert_eq!(
        artist_names("Simon & Garfunkel"),
        vec!["simon and garfunkel".to_owned(), "simon".to_owned()]
    );
    assert_eq!(
        artist_names("Skrillex, Diplo"),
        vec!["skrillex diplo".to_owned(), "skrillex".to_owned()]
    );
    assert_eq!(
        artist_names("Fred again.. x Skrillex"),
        vec!["fred again x skrillex".to_owned(), "fred again".to_owned()]
    );
    assert_eq!(artist_names("Queen"), vec!["queen".to_owned()]);
}

#[test]
fn an_artist_tag_never_gives_an_empty_name_or_one_twice() {
    // An empty name would match a recording whose credit has no letters.
    assert_eq!(artist_names(", Diplo"), vec!["diplo".to_owned()]);
    assert_eq!(artist_names("Diplo,"), vec!["diplo".to_owned()]);
}

#[test]
fn a_file_name_is_split_into_artist_and_title() {
    assert_eq!(
        split_file_name("Kraftwerk - Das Model.mp3"),
        Some(("Kraftwerk".to_owned(), "Das Model".to_owned()))
    );
    assert_eq!(
        split_file_name("03. Kraftwerk - Das Model.flac"),
        Some(("Kraftwerk".to_owned(), "Das Model".to_owned()))
    );
    assert_eq!(
        split_file_name("03 Kraftwerk – Das Model.m4a"),
        Some(("Kraftwerk".to_owned(), "Das Model".to_owned()))
    );
    assert_eq!(
        split_file_name("Space Jesus - Trillionaire Club - Extended.opus"),
        Some((
            "Space Jesus".to_owned(),
            "Trillionaire Club - Extended".to_owned()
        ))
    );
}

#[test]
fn a_file_name_without_a_separator_gives_nothing() {
    assert_eq!(split_file_name("Das Model.mp3"), None);
    assert_eq!(split_file_name("track01.mp3"), None);
    assert_eq!(split_file_name(" - Das Model.mp3"), None);
    assert_eq!(split_file_name("Kraftwerk - .mp3"), None);
}

#[test]
fn a_number_that_is_part_of_the_artist_stays() {
    assert_eq!(
        split_file_name("2Pac - Changes.mp3"),
        Some(("2Pac".to_owned(), "Changes".to_owned()))
    );
    assert_eq!(
        split_file_name("50 Cent - In Da Club.mp3"),
        Some(("50 Cent".to_owned(), "In Da Club".to_owned()))
    );
}

#[test]
fn a_track_number_has_up_to_three_digits() {
    assert_eq!(
        split_file_name("101. Kraftwerk - Das Model.mp3"),
        Some(("Kraftwerk".to_owned(), "Das Model".to_owned()))
    );
    // Four digits are a name, and so is a sign without digits before it.
    assert_eq!(
        split_file_name("1349 - Hellfire.mp3"),
        Some(("1349".to_owned(), "Hellfire".to_owned()))
    );
    assert_eq!(
        split_file_name("-M- - Machistador.mp3"),
        Some(("-M-".to_owned(), "Machistador".to_owned()))
    );
}

#[test]
fn only_a_short_word_after_the_last_dot_is_an_extension() {
    assert_eq!(
        split_file_name("Dr. Dre - Still"),
        Some(("Dr. Dre".to_owned(), "Still".to_owned()))
    );
    assert_eq!(
        split_file_name("Moby - Ambient Vol. 2"),
        Some(("Moby".to_owned(), "Ambient Vol. 2".to_owned()))
    );
    assert_eq!(
        split_file_name("Moby - Porcelain.Remastered"),
        Some(("Moby".to_owned(), "Porcelain.Remastered".to_owned()))
    );
}

#[test]
fn the_tags_are_searched_by_when_both_are_there() {
    let query = search_query(&clues(Some("Das Model"), Some("Kraftwerk"), "x - y.mp3"));
    assert_eq!(
        query.as_deref(),
        Some(r#"recording:"Das Model" AND artist:"Kraftwerk""#)
    );
}

#[test]
fn the_file_name_is_searched_by_when_a_tag_is_empty() {
    for (title, artist) in [
        (None, Some("Kraftwerk")),
        (Some("Das Model"), None),
        (Some(" "), Some("Kraftwerk")),
    ] {
        let query = search_query(&clues(title, artist, "Kraftwerk - Das Model.mp3"));
        assert_eq!(
            query.as_deref(),
            Some(r#"recording:"Das Model" AND artist:"Kraftwerk""#)
        );
    }
}

#[test]
fn nothing_to_search_by_gives_no_query() {
    assert_eq!(search_query(&clues(None, None, "track01.mp3")), None);
    assert_eq!(
        search_query(&clues(Some("Das Model"), None, "track01.mp3")),
        None
    );
}

#[test]
fn quotes_and_backslashes_are_escaped() {
    let query = search_query(&clues(Some(r#"Say "Hi" \o/"#), Some("A"), "f.mp3"));
    assert_eq!(
        query.as_deref(),
        Some(r#"recording:"Say \"Hi\" \\o/" AND artist:"A""#)
    );
}

#[test]
fn a_duration_near_zero_does_not_go_below_zero() {
    let mut c = clues(Some("Intro"), Some("A"), "f.mp3");
    c.duration_ms = Some(1000);
    assert_eq!(
        search_query(&c).as_deref(),
        Some(r#"recording:"Intro" AND artist:"A" AND dur:[0 TO 4000]"#)
    );
}

#[test]
fn the_album_tag_ranks_the_answer_with_and_without_its_addition() {
    let query = |album: &str| {
        let mut c = clues(Some("Song"), Some("A"), "f.mp3");
        c.album = Some(album.to_owned());
        c.duration_ms = Some(200_000);
        search_query(&c).expect("a query")
    };
    let required = r#"+recording:"Song" +artist:"A" +dur:[197000 TO 203000]"#;
    assert_eq!(query("LP"), format!(r#"{required} release:"LP""#));
    assert_eq!(
        query("LP (Deluxe)"),
        format!(r#"{required} release:"LP (Deluxe)" release:"LP""#)
    );
}

#[test]
fn an_albums_addition_is_dropped_and_another_albums_name_is_not() {
    for (album, name) in [
        ("Blinding Lights - Single", "Blinding Lights"),
        ("Night Moves – EP", "Night Moves"),
        ("Song [Single]", "Song"),
        ("After Hours (Deluxe)", "After Hours"),
        ("After Hours - Deluxe Edition", "After Hours"),
        ("Abbey Road (Remastered)", "Abbey Road"),
        ("LP (Deluxe Edition) [2011 Remaster]", "LP"),
        ("LP (Deluxe (2011) Edition)", "LP"),
        ("Album", "Album"),
        ("Live at Home (Live)", "Live at Home (Live)"),
        ("Greatest Hits (Volume 2)", "Greatest Hits (Volume 2)"),
        ("Red (Taylor's Version)", "Red (Taylor's Version)"),
        ("Solo - Piano", "Solo - Piano"),
        ("Single", "Single"),
        ("(Deluxe)", "(Deluxe)"),
        ("Odd Deluxe)", "Odd Deluxe)"),
        ("", ""),
    ] {
        assert_eq!(without_addition(album), name, "{album}");
    }
}

#[test]
fn the_queries_of_the_saved_answers_are_the_ones_the_app_asks() {
    let cases: serde_json::Value =
        serde_json::from_str(include_str!("data/identify/cases.json")).expect("cases.json parses");
    let cases = cases.as_object().expect("an object");
    assert_eq!(cases.len(), 16);
    for (name, case) in cases {
        let text = |key: &str| case[key].as_str().map(str::to_owned);
        let c = SongClues {
            title: text("title"),
            artist: text("artist"),
            album: text("album"),
            duration_ms: case["duration_ms"].as_u64(),
            file_name: format!("{name}.mp3"),
        };
        assert_eq!(search_query(&c), text("query"), "case {name}");
    }
}
