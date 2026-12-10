//! The name table (SPEC-genre-mood 5, task genre-mood-7) as the owner approved it on 2026-12-10
//! (`spikes/genre-mood/NAMES.md`), and the naming of what MAEST heard (rule 4). The numbers are
//! NAMES.md's: 400 styles, of which 348 become a genre, 9 are a top category and 43 are none; the
//! 348 give 328 names; 69 genres of the owner's music are added.

use std::collections::{BTreeMap, BTreeSet};

use tiggidy_core::genre_mood::hear::GenreError;
use tiggidy_core::genre_mood::names::{Kind, added, is_never, key, name_styles, never, styles};
use tiggidy_core::tags::{is_top_category, top_categories};

/// What the table writes for a style, `None` for a top category and for none.
fn written(style: &str) -> Option<&'static str> {
    let row = styles()
        .iter()
        .find(|row| row.style == style)
        .unwrap_or_else(|| panic!("{style} is a style of the model"));
    match row.kind {
        Kind::Genre(name) => Some(name),
        Kind::Top(_) | Kind::None => None,
    }
}

/// Scores of 0 for every style, and these for the styles named.
fn scores(given: &[(&str, f32)]) -> Vec<f32> {
    let mut scores = vec![0.0; styles().len()];
    for (style, score) in given {
        let place = styles()
            .iter()
            .position(|row| row.style == *style)
            .unwrap_or_else(|| panic!("{style} is a style of the model"));
        scores[place] = *score;
    }
    scores
}

fn named(given: &[(&str, f32)]) -> Vec<String> {
    name_styles(&scores(given)).expect("named")
}

/// Every name the table writes: the genres of the styles and the added ones.
fn all_names() -> BTreeSet<&'static str> {
    let mut names: BTreeSet<&'static str> = added().iter().copied().collect();
    for row in styles() {
        if let Kind::Genre(name) = row.kind {
            names.insert(name);
        }
    }
    names
}

// ---- the table ----

#[test]
fn the_table_has_the_400_styles_of_the_model_in_its_order() {
    assert_eq!(styles().len(), 400);
    assert_eq!(styles()[0].style, "Blues---Boogie Woogie");
    assert_eq!(styles()[399].style, "Stage & Screen---Theme");
    let distinct: BTreeSet<&str> = styles().iter().map(|row| row.style).collect();
    assert_eq!(distinct.len(), 400, "no style twice");
    assert!(styles().iter().all(|row| row.style.contains("---")));
}

#[test]
fn the_counts_are_those_of_the_approved_proposal() {
    let count = |wanted: fn(&Kind) -> bool| styles().iter().filter(|row| wanted(&row.kind)).count();
    assert_eq!(count(|kind| matches!(kind, Kind::Genre(_))), 348);
    assert_eq!(count(|kind| matches!(kind, Kind::Top(_))), 9);
    assert_eq!(count(|kind| matches!(kind, Kind::None)), 43);
    let from_the_model: BTreeSet<&str> = styles()
        .iter()
        .filter_map(|row| match row.kind {
            Kind::Genre(name) => Some(name),
            _ => None,
        })
        .collect();
    assert_eq!(from_the_model.len(), 328);
    assert_eq!(added().len(), 69);
    assert_eq!(
        all_names().len(),
        328 + 69,
        "no added name is one of the model's"
    );
}

#[test]
fn a_genre_has_one_spelling() {
    let mut by_key: BTreeMap<String, BTreeSet<&str>> = BTreeMap::new();
    for name in all_names() {
        by_key.entry(key(name)).or_default().insert(name);
    }
    let twice: Vec<_> = by_key.values().filter(|names| names.len() > 1).collect();
    assert!(twice.is_empty(), "spelt in two ways: {twice:?}");
}

#[test]
fn the_key_ignores_case_hyphens_spaces_and_and() {
    assert_eq!(key("Drum n Bass"), key("drum and bass"));
    assert_eq!(key("Hip-Hop"), key("hip hop"));
    assert_eq!(key("R&B"), key("r and b"));
    assert_eq!(key("Bossa  Nova"), key("bossa nova"));
    assert_ne!(key("Hardcore Punk"), key("Hardcore Techno"));
}

#[test]
fn every_top_row_is_a_top_category_and_no_written_name_is_one() {
    for row in styles() {
        if let Kind::Top(name) = row.kind {
            assert!(
                is_top_category(name),
                "{} is marked top as {name}",
                row.style
            );
        }
    }
    for name in all_names() {
        assert!(
            !is_top_category(name),
            "{name} is written and is a top category"
        );
        assert!(
            !top_categories().iter().any(|top| key(top) == key(name)),
            "{name} is written and is a top category by its key"
        );
    }
}

#[test]
fn no_written_name_is_one_that_is_never_taken() {
    assert!(never().len() > 30);
    for name in [
        "Electro",
        "Experimental",
        "Instrumental",
        "Spoken Word",
        "K-pop",
        "Hip Hop",
    ] {
        assert!(never().contains(&name), "{name} is never taken");
    }
    let never_keys: BTreeSet<String> = never().iter().map(|name| key(name)).collect();
    for name in all_names() {
        assert!(
            !never_keys.contains(&key(name)),
            "{name} is written and never taken"
        );
    }
}

/// The name of a style: what stands after its group.
fn name_of(style: &str) -> &str {
    style.split_once("---").expect("a style has a group").1
}

#[test]
fn the_name_of_every_style_that_is_none_is_never_taken_but_two() {
    // NAMES.md has these two in both places: they are styles of "Not a genre" and also among
    // the 69 genres added from the owner's music. By the owner's decision of 2026-12-10
    // MusicBrainz's are taken; this test fails when the table changes.
    let taken: BTreeSet<&str> = styles()
        .iter()
        .filter(|row| row.kind == Kind::None)
        .map(|row| name_of(row.style))
        .filter(|name| !is_never(name))
        .collect();
    assert_eq!(taken, BTreeSet::from(["Musical", "Poetry"]));
    for row in styles().iter().filter(|row| row.kind == Kind::None) {
        let name = name_of(row.style);
        assert!(
            is_never(name) || taken.contains(name),
            "{}: {name} is none and may be taken",
            row.style
        );
    }
}

#[test]
fn no_name_of_the_table_is_empty() {
    for row in styles() {
        match row.kind {
            Kind::Genre(name) | Kind::Top(name) => {
                assert!(!name.trim().is_empty(), "{}: an empty name", row.style);
            }
            Kind::None => {}
        }
    }
    assert!(added().iter().all(|name| !name.trim().is_empty()));
    assert!(never().iter().all(|name| !name.trim().is_empty()));
}

#[test]
fn rows_of_the_proposal_spelt_out() {
    let kind = |style: &str| {
        styles()
            .iter()
            .find(|row| row.style == style)
            .map(|row| row.kind)
    };
    assert_eq!(written("Electronic---Drum n Bass"), Some("Drum and Bass"));
    assert_eq!(written("Hip Hop---Thug Rap"), Some("Gangsta Rap"));
    assert_eq!(written("Hip Hop---Gangsta"), Some("Gangsta Rap"));
    assert_eq!(written("Rock---Hardcore"), Some("Hardcore Punk"));
    assert_eq!(written("Electronic---Hardcore"), Some("Hardcore Techno"));
    assert_eq!(written("Funk / Soul---Swingbeat"), Some("New Jack Swing"));
    assert_eq!(written("Hip Hop---RnB/Swing"), Some("New Jack Swing"));
    assert_eq!(written("Rock---Thrash"), Some("Thrash Metal"));
    assert_eq!(kind("Pop---K-pop"), Some(Kind::None));
    assert_eq!(kind("Non-Music---Spoken Word"), Some(Kind::None));
    assert!(matches!(kind("Funk / Soul---Soul"), Some(Kind::Top(_))));
    assert!(matches!(
        kind("Funk / Soul---Rhythm & Blues"),
        Some(Kind::Top(_))
    ));
    assert!(matches!(kind("Electronic---Latin"), Some(Kind::Top(_))));
    assert_eq!(written("Electronic---Disco"), Some("Disco"));
    assert_eq!(written("Funk / Soul---Disco"), Some("Disco"));
    assert!(added().contains(&"Frenchcore"));
    assert!(added().contains(&"Symphonic Metal"));
    assert_eq!(written("Hip Hop---Pop Rap"), Some("Pop Rap"));
}

// ---- naming what was heard ----

#[test]
fn the_best_style_is_written_however_unsure() {
    assert_eq!(
        named(&[("Rock---Punk", 0.02), ("Rock---Grunge", 0.01)]),
        ["Punk"]
    );
}

#[test]
fn a_second_and_third_name_need_035_and_six_tenths_of_the_first() {
    let (a, b, c) = ("Rock---Punk", "Rock---Grunge", "Rock---Emo");
    assert_eq!(named(&[(a, 0.5), (b, 0.35)]), ["Punk", "Grunge"]);
    assert_eq!(named(&[(a, 0.5), (b, 0.3499)]), ["Punk"]);
    assert_eq!(
        named(&[(a, 0.9), (b, 0.54), (c, 0.5399)]),
        ["Punk", "Grunge"]
    );
    assert_eq!(
        named(&[(a, 0.9), (b, 0.7), (c, 0.6)]),
        ["Punk", "Grunge", "Emo"]
    );
    assert_eq!(
        named(&[(a, 0.9), (b, 0.8), (c, 0.7), ("Rock---Shoegaze", 0.7)]).len(),
        3,
        "never more than three"
    );
}

#[test]
fn styles_that_stand_for_one_name_give_it_once_by_the_best_of_them() {
    // Summed, the two would make 0.95 and the third name (0.4) fall under six tenths of it.
    let two = [("Hip Hop---Gangsta", 0.5), ("Hip Hop---Thug Rap", 0.45)];
    let with_third = [two[0], two[1], ("Rock---Punk", 0.4)];
    assert_eq!(named(&with_third), ["Gangsta Rap", "Punk"]);
    assert_eq!(
        named(&[("Hip Hop---Gangsta", 0.5), ("Hip Hop---Thug Rap", 0.5)]),
        ["Gangsta Rap"]
    );
    // The order of the styles in the model does not matter, the score does.
    assert_eq!(
        named(&[("Hip Hop---Gangsta", 0.2), ("Hip Hop---Thug Rap", 0.8)]),
        ["Gangsta Rap"]
    );
}

#[test]
fn every_name_that_stands_for_several_styles_is_given_once() {
    let mut styles_of: BTreeMap<&str, Vec<&str>> = BTreeMap::new();
    for row in styles() {
        if let Kind::Genre(name) = row.kind {
            styles_of.entry(name).or_default().push(row.style);
        }
    }
    let joined: Vec<_> = styles_of.iter().filter(|(_, own)| own.len() > 1).collect();
    assert!(
        joined.len() >= 15,
        "{} names with several styles",
        joined.len()
    );
    for (name, own) in joined {
        let all: Vec<(&str, f32)> = own.iter().map(|style| (*style, 0.9)).collect();
        assert_eq!(named(&all), [*name], "{own:?}");
    }
}

#[test]
fn a_best_style_that_is_none_or_a_top_category_gives_the_next() {
    assert_eq!(
        named(&[("Pop---K-pop", 0.9), ("Rock---Punk", 0.3)]),
        ["Punk"]
    );
    assert_eq!(
        named(&[("Funk / Soul---Soul", 0.9), ("Funk / Soul---Disco", 0.2)]),
        ["Disco"]
    );
    // The next one is subject to the rules as ever: the top one is not counted in the first's part.
    assert_eq!(
        named(&[
            ("Pop---K-pop", 0.9),
            ("Rock---Punk", 0.5),
            ("Rock---Grunge", 0.36),
            ("Rock---Emo", 0.34)
        ]),
        ["Punk", "Grunge"]
    );
    assert_eq!(
        named(&[
            ("Pop---K-pop", 0.9),
            ("Funk / Soul---Soul", 0.8),
            ("Rock---Punk", 0.5)
        ]),
        ["Punk"]
    );
}

#[test]
fn whatever_is_heard_a_top_category_is_never_written_and_something_always_is() {
    for (place, heard) in styles().iter().enumerate() {
        let mut scores = vec![0.0; 400];
        scores[place] = 0.9;
        let names = name_styles(&scores).expect("named");
        assert!(!names.is_empty(), "{}: nothing written", heard.style);
        assert!(names.len() <= 3, "{}: {names:?}", heard.style);
        for name in &names {
            assert!(!is_top_category(name), "{}: wrote {name}", heard.style);
            assert!(
                !never().iter().any(|never| key(never) == key(name)),
                "{}: wrote {name}, which is never taken",
                heard.style
            );
        }
        if let Kind::Genre(name) = heard.kind {
            assert_eq!(names[0], name, "{}", heard.style);
        }
    }
}

#[test]
fn another_number_of_scores_than_styles_is_a_model_error() {
    for count in [0, 96, 399, 401, 521] {
        let heard = name_styles(&vec![0.5; count]);
        assert!(
            matches!(heard, Err(GenreError::Model(_))),
            "{count}: {heard:?}"
        );
    }
}
