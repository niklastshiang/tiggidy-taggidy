//! The album, year and track number that differ from what `MusicBrainz` knows (SPEC-suggestions 3,
//! task identify-17), over built answers with invented names.

use tiggidy_core::identify::{Choice, Differing, Identity, SongClues, differing, identify_by_text};

const BAND: &str = r#"{"artist":{"id":"a"},"name":"Band"}"#;

/// One release of the song: its title, date, release group (`group`, type `kind`, secondary types),
/// the song's position (from 1) on the medium (disc) `disc` of a release of two.
struct Rel {
    title: &'static str,
    date: &'static str,
    kind: &'static str,
    secondary: &'static str,
    position: u32,
    /// The medium (disc) the song is on, from 1.
    disc: u32,
}

fn rel(title: &'static str, date: &'static str, position: u32) -> Rel {
    Rel {
        title,
        date,
        kind: "Album",
        secondary: "",
        position,
        disc: 1,
    }
}

fn json(index: usize, rel: &Rel) -> String {
    let secondary = if rel.secondary.is_empty() {
        String::new()
    } else {
        format!(r#","secondary-types":["{}"]"#, rel.secondary)
    };
    let credit = if rel.secondary == "Compilation" {
        r#""artist-credit":[{"artist":{"id":"v"},"name":"Various"}],"#
    } else {
        ""
    };
    format!(
        r#"{{"id":"x{index}","title":"{}","date":"{}","status":"Official",{credit}
            "release-group":{{"id":"g{index}","primary-type":"{}"{secondary}}},
            "track-count":24,
            "media":[{{"format":"CD","position":{},"track-count":12,"track-offset":{}}}]}}"#,
        rel.title,
        rel.date,
        rel.kind,
        rel.disc,
        rel.position - 1
    )
}

fn answer(releases: &[Rel]) -> String {
    let list: Vec<String> = releases
        .iter()
        .enumerate()
        .map(|(i, rel)| json(i, rel))
        .collect();
    format!(
        r#"{{"recordings":[{{"id":"r","title":"Song","artist-credit":[{BAND}],"length":200000,
            "releases":[{}]}}]}}"#,
        list.join(",")
    )
}

fn clues(album: Option<&str>) -> SongClues {
    SongClues {
        title: Some("Song".to_owned()),
        artist: Some("Band".to_owned()),
        album: album.map(str::to_owned),
        duration_ms: Some(200_000),
        file_name: "f.mp3".to_owned(),
    }
}

/// The identity of the song tagged with `album` over `releases`.
fn identity(album: Option<&str>, releases: &[Rel]) -> Identity {
    match identify_by_text(&clues(album), &answer(releases)).expect("parses") {
        Choice::Match { identity } => *identity,
        other => panic!("expected a match, got {other:?}"),
    }
}

fn said(album: Option<&str>, year: Option<u16>, track: Option<u32>, releases: &[Rel]) -> Differing {
    differing(
        album.map(str::to_owned),
        year,
        track,
        &identity(album, releases),
    )
}

fn nothing() -> Differing {
    Differing::default()
}

#[test]
fn a_year_that_is_another_on_the_same_album_differs() {
    let releases = [rel("Prototype Sessions", "2000-10-24", 2)];
    assert_eq!(
        said(Some("Prototype Sessions"), Some(2001), Some(2), &releases),
        Differing {
            year: Some(2000),
            ..nothing()
        }
    );
    assert_eq!(
        said(Some("Prototype Sessions"), Some(2000), Some(2), &releases),
        nothing()
    );
}

#[test]
fn a_track_number_that_is_another_on_the_same_album_differs() {
    let releases = [rel("Prototype Sessions", "2000-10-24", 2)];
    assert_eq!(
        said(Some("Prototype Sessions"), Some(2000), Some(6), &releases),
        Differing {
            track_number: Some(2),
            ..nothing()
        }
    );
}

#[test]
fn only_what_the_file_has_can_differ() {
    // A year or a track number that is missing (or no track at all: 0) is a gap, which fills.
    let releases = [rel("Prototype Sessions", "2000-10-24", 2)];
    assert_eq!(
        said(Some("Prototype Sessions"), None, None, &releases),
        nothing()
    );
    assert_eq!(
        said(Some("Prototype Sessions"), None, Some(0), &releases),
        nothing()
    );
}

#[test]
fn nothing_differs_for_a_song_without_an_album() {
    // Year and track number only on the same album; the album itself is a gap then, which fills.
    let releases = [rel("Prototype Sessions", "2000-10-24", 2)];
    assert_eq!(said(None, Some(1999), Some(7), &releases), nothing());
    assert_eq!(said(Some(" "), Some(1999), Some(7), &releases), nothing());
}

#[test]
fn an_album_that_names_none_of_the_releases_differs_and_brings_no_year_or_track_number() {
    let releases = [rel("Prototype Sessions", "2000-10-24", 2)];
    assert_eq!(
        said(Some("Prototype Sesions"), Some(1999), Some(7), &releases),
        Differing {
            album: Some("Prototype Sessions".to_owned()),
            ..nothing()
        }
    );
}

#[test]
fn mere_spelling_of_the_album_is_none() {
    let releases = [rel("Prototype Sessions", "2000-10-24", 2)];
    assert_eq!(
        said(Some("prototype  SESSIONS!"), Some(2000), Some(2), &releases),
        nothing()
    );
}

#[test]
fn a_reissue_or_deluxe_edition_of_the_album_is_the_same_album() {
    let releases = [rel("Prototype Sessions", "2000-10-24", 2)];
    for tag in [
        "Prototype Sessions (Deluxe Edition)",
        "Prototype Sessions [2011 Remaster]",
        "Prototype Sessions - Expanded",
    ] {
        assert_eq!(
            said(Some(tag), Some(2000), Some(2), &releases),
            nothing(),
            "{tag}"
        );
    }
    // An addition hides no real difference: the album under it is another one.
    assert_eq!(
        said(Some("Prototype Sesions (Deluxe)"), None, None, &releases).album,
        Some("Prototype Sessions".to_owned())
    );
}

#[test]
fn a_song_only_on_compilations_has_no_album_to_suggest() {
    let releases = [Rel {
        secondary: "Compilation",
        ..rel("Hits Vol. 2", "2005", 4)
    }];
    assert_eq!(
        said(Some("My Own Mix"), Some(1999), Some(3), &releases),
        nothing()
    );
}

#[test]
fn an_album_tag_that_names_a_compilation_is_not_the_original_album() {
    // The file has the compilation, which MusicBrainz knows: its year and track number are compared,
    // and the original album is not offered in its place.
    let releases = [
        rel("Prototype Sessions", "2000-10-24", 2),
        Rel {
            secondary: "Compilation",
            ..rel("Hits Vol. 2", "2005", 4)
        },
    ];
    assert_eq!(
        said(Some("Hits Vol. 2"), Some(2005), Some(4), &releases),
        nothing()
    );
    assert_eq!(
        said(Some("Hits Vol. 2"), Some(2000), Some(2), &releases),
        Differing {
            year: Some(2005),
            track_number: Some(4),
            ..nothing()
        }
    );
}

#[test]
fn a_year_of_a_later_edition_of_the_same_album_is_not_another() {
    let releases = [
        rel("Prototype Sessions", "2000-10-24", 2),
        rel("Prototype Sessions", "2011-05-01", 2),
    ];
    assert_eq!(
        said(Some("Prototype Sessions"), Some(2011), Some(2), &releases),
        nothing()
    );
    assert_eq!(
        said(Some("Prototype Sessions"), Some(2005), Some(2), &releases),
        Differing {
            year: Some(2000),
            ..nothing()
        }
    );
}

#[test]
fn a_track_number_of_another_edition_of_the_same_album_is_not_another() {
    let releases = [
        rel("Prototype Sessions", "2000-10-24", 2),
        rel("Prototype Sessions", "2011-05-01", 3),
    ];
    assert_eq!(
        said(Some("Prototype Sessions"), Some(2000), Some(3), &releases),
        nothing()
    );
}

#[test]
fn a_track_number_on_a_later_disc_is_not_judged() {
    // The file may count on from the first disc: 14 for the 2nd track of the 2nd disc.
    let releases = [Rel {
        disc: 2,
        ..rel("Prototype Sessions", "2000-10-24", 2)
    }];
    assert_eq!(
        said(Some("Prototype Sessions"), Some(2000), Some(14), &releases),
        nothing()
    );
}

#[test]
fn a_track_number_on_the_first_disc_is_judged_whatever_follows_it() {
    // The first disc of a set counts as it is printed, so a number that is no edition's differs.
    let releases = [rel("Prototype Sessions", "2000-10-24", 2)];
    assert_eq!(
        said(Some("Prototype Sessions"), Some(2000), Some(6), &releases).track_number,
        Some(2)
    );
}

#[test]
fn a_year_or_track_number_without_an_answer_does_not_differ() {
    let releases = [rel("Prototype Sessions", "", 2)];
    assert_eq!(
        said(Some("Prototype Sessions"), Some(2000), Some(2), &releases),
        nothing()
    );
}

// Real answers (scripts/fetch_identify_fixtures.py --differs), free-licensed songs: the album
// "Dirty Wings" in three editions of 2007 and 2011, and a sampler that holds a song of another album.

fn real(name: &str, album: Option<&str>) -> Identity {
    let cases: serde_json::Value =
        serde_json::from_str(include_str!("data/identify/differs_cases.json"))
            .expect("differs_cases.json");
    let case = &cases[name];
    let clues = SongClues {
        title: case["title"].as_str().map(str::to_owned),
        artist: case["artist"].as_str().map(str::to_owned),
        album: album.map(str::to_owned),
        duration_ms: case["duration_ms"].as_u64(),
        file_name: format!("{name}.mp3"),
    };
    let path = format!(
        "{}/tests/data/identify/mb_search_differs_{name}.json",
        env!("CARGO_MANIFEST_DIR")
    );
    let body = std::fs::read_to_string(path).expect("saved answer");
    match identify_by_text(&clues, &body).expect("parses") {
        Choice::Match { identity } => *identity,
        other => panic!("{name}: expected a match, got {other:?}"),
    }
}

fn said_of(identity: &Identity, album: &str, year: u16, track: u32) -> Differing {
    differing(Some(album.to_owned()), Some(year), Some(track), identity)
}

#[test]
fn over_the_real_answer_the_year_of_any_edition_and_its_track_number_are_the_albums() {
    let identity = real("gravity", Some("Dirty Wings"));
    // The first release is of 2007 and a reissue of 2011: both years are the album's.
    for year in [2007, 2011] {
        assert_eq!(
            said_of(&identity, "Dirty Wings", year, 4),
            nothing(),
            "{year}"
        );
    }
    assert_eq!(
        said_of(&identity, "Dirty Wings", 2005, 9),
        Differing {
            year: Some(2007),
            track_number: Some(4),
            ..nothing()
        }
    );
}

#[test]
fn over_the_real_answer_a_misspelt_album_is_the_one_difference() {
    let identity = real("gravity", Some("Dirty Wing"));
    assert_eq!(
        said_of(&identity, "Dirty Wing", 2005, 9),
        Differing {
            album: Some("Dirty Wings".to_owned()),
            ..nothing()
        }
    );
    // The same album with an addition is the same album.
    let deluxe = real("gravity", Some("Dirty Wings (Deluxe Edition)"));
    assert_eq!(
        said_of(&deluxe, "Dirty Wings (Deluxe Edition)", 2007, 4),
        nothing()
    );
}

#[test]
fn over_the_real_answer_a_sampler_the_file_names_is_its_own_album() {
    let sampler = "Free! Music! Sampler: FreeMixter";
    let identity = real("let_it_in", Some(sampler));
    assert_eq!(said_of(&identity, sampler, 2011, 16), nothing());
    // Its year and number are the sampler's; the song's original album is not offered in its place.
    assert_eq!(
        said_of(&identity, sampler, 2010, 1),
        Differing {
            year: Some(2011),
            track_number: Some(16),
            ..nothing()
        }
    );
    let original = real("let_it_in", Some("Ashes"));
    assert_eq!(said_of(&original, "Ashes", 2010, 1), nothing());
}

#[test]
fn an_album_with_more_editions_than_are_kept_offers_no_year_and_no_track() {
    // 21 editions, each with a year and a track number of its own: more than the identity keeps.
    // Whatever the file says is on one of them, so nothing may be offered (none is lost to a cut).
    const DATES: [&str; 21] = [
        "1990", "1991", "1992", "1993", "1994", "1995", "1996", "1997", "1998", "1999", "2000",
        "2001", "2002", "2003", "2004", "2005", "2006", "2007", "2008", "2009", "2010",
    ];
    let releases: Vec<Rel> = DATES
        .iter()
        .zip(1..)
        .map(|(date, track)| rel("Prototype Sessions", date, track))
        .collect();
    for n in 0..21u16 {
        let said = said(
            Some("Prototype Sessions"),
            Some(1990 + n),
            Some(1 + u32::from(n)),
            &releases,
        );
        assert_eq!(said, nothing(), "edition {n}");
    }
}

/// A year of 0 ("0000") is a value the file has, as the bar and the write's empty check treat it
/// (`tags_basic.rs`), so it differs and is offered; a track number of 0 is a gap (no track), which
/// fills, and so is not judged here.
#[test]
fn a_year_of_zero_differs_but_a_track_of_zero_is_a_gap() {
    let releases = [rel("Prototype Sessions", "2000-10-24", 2)];
    assert_eq!(
        said(Some("Prototype Sessions"), Some(0), Some(0), &releases),
        Differing {
            year: Some(2000),
            ..nothing()
        }
    );
}
