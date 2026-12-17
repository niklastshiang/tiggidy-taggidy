//! Which recording and which release a song is (SPEC-identify rules 2 and 3, task identify-5),
//! over the answers saved by identify-2 and over built ones.

use tiggidy_core::identify::{Choice, CoverRelease, Identity, SongClues, Via, identify_by_text};

fn case(name: &str) -> (SongClues, String) {
    let cases: serde_json::Value =
        serde_json::from_str(include_str!("data/identify/cases.json")).expect("cases.json");
    let case = &cases[name];
    let text = |key: &str| case[key].as_str().map(str::to_owned);
    let clues = SongClues {
        title: text("title"),
        artist: text("artist"),
        album: text("album"),
        duration_ms: case["duration_ms"].as_u64(),
        file_name: format!("{name}.mp3"),
    };
    let path = format!(
        "{}/tests/data/identify/mb_search_{name}.json",
        env!("CARGO_MANIFEST_DIR")
    );
    (clues, std::fs::read_to_string(path).expect("saved answer"))
}

fn identity(name: &str) -> Identity {
    let (clues, body) = case(name);
    match identify_by_text(&clues, &body).expect("the answer parses") {
        Choice::Match { identity } => *identity,
        other => panic!("{name}: expected a match, got {other:?}"),
    }
}

/// Title, year and track number of the chosen release.
fn release_of(name: &str) -> (String, Option<u16>, Option<u32>) {
    let release = identity(name)
        .release
        .unwrap_or_else(|| panic!("{name}: no release"));
    (release.title, release.year, release.track_number)
}

#[test]
fn an_album_track_on_countless_compilations_gets_its_album() {
    assert_eq!(
        release_of("bohemian_rhapsody"),
        ("A Night at the Opera".to_owned(), Some(1975), Some(11))
    );
    let identity = identity("bohemian_rhapsody");
    assert_eq!(identity.title, "Bohemian Rhapsody");
    assert_eq!(identity.artist, "Queen");
    assert_eq!(identity.via, Via::Text);
}

#[test]
fn the_album_tag_and_the_rule_find_the_same_release_group() {
    let without = identity("bohemian_rhapsody").release.expect("a release");
    let with = identity("bohemian_with_album").release.expect("a release");
    assert_eq!(with.group_id, without.group_id);
    assert_eq!(with.title, "A Night at the Opera");
}

#[test]
fn a_featuring_part_in_the_artist_tag_still_matches() {
    assert_eq!(
        release_of("get_lucky_feat"),
        ("Random Access Memories".to_owned(), Some(2013), Some(8))
    );
}

#[test]
fn the_studio_and_the_live_take_are_told_apart_by_length_and_album() {
    assert_eq!(
        release_of("about_a_girl"),
        ("Bleach".to_owned(), Some(1989), Some(3))
    );
    assert_eq!(
        release_of("about_a_girl_live"),
        ("MTV Unplugged in New York".to_owned(), Some(1994), Some(1))
    );
}

#[test]
fn the_original_album_wins_over_remasters_and_reissues() {
    assert_eq!(
        release_of("here_comes_the_sun"),
        ("Abbey Road".to_owned(), Some(1969), Some(7))
    );
    assert_eq!(
        release_of("sound_of_silence"),
        ("Wednesday Morning, 3 A.M.".to_owned(), Some(1964), Some(6))
    );
    assert_eq!(
        release_of("das_model"),
        ("Die Mensch·Maschine".to_owned(), Some(1978), Some(4))
    );
}

#[test]
fn a_song_without_a_known_duration_is_matched_by_its_recordings_with_a_length() {
    assert_eq!(release_of("dragonborn").0, "Sacrifice");
}

#[test]
fn a_one_word_title_is_found_on_the_album_the_tags_name() {
    assert_eq!(
        release_of("radio_sylvan_esso"),
        ("What Now".to_owned(), Some(2017), Some(4))
    );
}

#[test]
fn a_sampler_typed_as_an_album_does_not_count_as_the_artists_album() {
    // The earliest plain album is a Christmas sampler credited to "Various Artists"; the
    // artist's own release is the single of December 1984 (its earliest full date: 15 December).
    let (title, year, track) = release_of("do_they_know");
    assert_eq!(title, "Do They Know It’s Christmas?");
    assert_eq!(year, Some(1984));
    assert_eq!(track, Some(2));
}

#[test]
fn a_song_only_on_samplers_gets_no_release() {
    let identity = identity("ghostbusters");
    assert_eq!(identity.title, "Ghostbusters");
    assert_eq!(identity.artist, "Ray Parker Jr.");
    assert_eq!(identity.release, None);
}

#[test]
fn nothing_found_is_not_found() {
    let (clues, body) = case("nothing");
    assert_eq!(identify_by_text(&clues, &body), Ok(Choice::NotFound));
}

#[test]
fn a_title_that_matches_only_without_its_bracketed_version_is_unsure() {
    let (mut clues, body) = case("get_lucky_radio");
    clues.title = Some("Get Lucky".to_owned());
    assert!(matches!(
        identify_by_text(&clues, &body),
        Ok(Choice::Unsure { .. })
    ));
}

#[test]
fn another_title_by_the_same_artist_is_not_found_not_unsure() {
    let body = |title: &str| answer(&[(title, Some(200_000), &[])]);
    let found = |tag: &str, title: &str| {
        identify_by_text(&clues(tag, None, Some(200_000)), &body(title)).expect("parses")
    };
    assert_eq!(found("Song", "Other"), Choice::NotFound);
    // What follows the brackets is compared too.
    assert_eq!(found("Song (Live) Two", "Song One"), Choice::NotFound);
    assert!(matches!(
        found("Song (Live) Two", "Song Two"),
        Choice::Unsure { .. }
    ));
}

#[test]
fn a_bracketed_version_in_the_tag_matches_the_same_version() {
    let identity = identity("get_lucky_radio");
    assert_eq!(identity.title, "Get Lucky (radio edit)");
}

#[test]
fn an_answer_that_does_not_parse_is_an_error() {
    let (clues, _) = case("das_model");
    assert!(identify_by_text(&clues, "busy").is_err());
}

// Built answers, one rule each.

const A: &str = r#"{"artist":{"id":"a"},"name":"A"}"#;

fn clues(title: &str, album: Option<&str>, duration_ms: Option<u64>) -> SongClues {
    SongClues {
        title: Some(title.to_owned()),
        artist: Some("A".to_owned()),
        album: album.map(str::to_owned),
        duration_ms,
        file_name: "f.mp3".to_owned(),
    }
}

fn release(id: &str, title: &str, date: &str, kind: &str, extra: &str) -> String {
    format!(
        r#"{{"id":"{id}","title":"{title}","date":"{date}","status":"Official",
            "release-group":{{"id":"g-{id}","primary-type":"{kind}"{extra}}},
            "media":[{{"format":"CD","track-offset":0}}]}}"#
    )
}

fn answer(recordings: &[(&str, Option<u64>, &[String])]) -> String {
    let list: Vec<String> = recordings
        .iter()
        .enumerate()
        .map(|(i, (title, length, releases))| {
            let length = length.map_or(String::new(), |ms| format!(r#","length":{ms}"#));
            format!(
                r#"{{"id":"r{i}","title":"{title}","artist-credit":[{A}]{length},"releases":[{}]}}"#,
                releases.join(",")
            )
        })
        .collect();
    format!(r#"{{"recordings":[{}]}}"#, list.join(","))
}

fn chosen(clues: &SongClues, body: &str) -> Option<String> {
    match identify_by_text(clues, body).expect("parses") {
        Choice::Match { identity } => identity.release.map(|release| release.id),
        other => panic!("expected a match, got {other:?}"),
    }
}

#[test]
fn a_recording_more_than_three_seconds_off_does_not_count() {
    let body = answer(&[(
        "Song",
        Some(200_000),
        &[release("x", "LP", "2001", "Album", "")],
    )]);
    assert_eq!(
        identify_by_text(&clues("Song", None, Some(203_001)), &body),
        Ok(Choice::NotFound)
    );
    assert_eq!(
        chosen(&clues("Song", None, Some(203_000)), &body),
        Some("x".to_owned())
    );
}

#[test]
fn a_recording_without_a_length_counts_only_when_the_album_matches() {
    let body = answer(&[("Song", None, &[release("x", "LP", "2001", "Album", "")])]);
    assert_eq!(
        identify_by_text(&clues("Song", None, Some(200_000)), &body),
        Ok(Choice::NotFound)
    );
    assert_eq!(
        chosen(&clues("Song", Some("LP"), Some(200_000)), &body),
        Some("x".to_owned())
    );
}

#[test]
fn another_artist_does_not_count() {
    let body = answer(&[(
        "Song",
        Some(200_000),
        &[release("x", "LP", "2001", "Album", "")],
    )]);
    let mut other = clues("Song", None, Some(200_000));
    other.artist = Some("B".to_owned());
    assert_eq!(identify_by_text(&other, &body), Ok(Choice::NotFound));
}

#[test]
fn the_earliest_plain_album_wins_and_a_live_or_compilation_album_does_not() {
    let body = answer(&[
        (
            "Song",
            Some(200_000),
            &[release(
                "live",
                "Live",
                "1990",
                "Album",
                r#","secondary-types":["Live"]"#,
            )],
        ),
        (
            "Song",
            Some(201_000),
            &[
                release(
                    "best",
                    "Best Of",
                    "1991",
                    "Album",
                    r#","secondary-types":["Compilation"]"#,
                ),
                release("late", "LP", "2005", "Album", ""),
                release("early", "LP", "1995", "Album", ""),
            ],
        ),
    ]);
    assert_eq!(
        chosen(&clues("Song", None, Some(200_000)), &body),
        Some("early".to_owned())
    );
}

#[test]
fn within_a_year_a_full_date_comes_before_the_year_alone() {
    let body = answer(&[(
        "Song",
        Some(200_000),
        &[
            release("year", "LP", "1975", "Album", ""),
            release("day", "LP", "1975-11-21", "Album", ""),
        ],
    )]);
    assert_eq!(
        chosen(&clues("Song", None, Some(200_000)), &body),
        Some("day".to_owned())
    );
}

#[test]
fn without_an_album_an_ep_comes_before_a_single() {
    let body = answer(&[(
        "Song",
        Some(200_000),
        &[
            release("single", "Song", "2000", "Single", ""),
            release("ep", "Song EP", "2001", "EP", ""),
        ],
    )]);
    assert_eq!(
        chosen(&clues("Song", None, Some(200_000)), &body),
        Some("ep".to_owned())
    );
}

#[test]
fn a_release_that_is_no_album_ep_or_single_of_the_artist_is_not_chosen() {
    let odd = [
        release("cast", "Show", "2000", "Broadcast", ""),
        release(
            "live",
            "Song (live)",
            "2001",
            "Single",
            r#","secondary-types":["Live"]"#,
        ),
    ];
    let body = answer(&[("Song", Some(200_000), &odd)]);
    assert_eq!(chosen(&clues("Song", None, Some(200_000)), &body), None);
}

#[test]
fn an_official_release_comes_before_a_bootleg() {
    let bootleg = release("boot", "LP", "1970", "Album", "").replace("Official", "Bootleg");
    let body = answer(&[(
        "Song",
        Some(200_000),
        &[bootleg, release("off", "LP", "1980", "Album", "")],
    )]);
    assert_eq!(
        chosen(&clues("Song", None, Some(200_000)), &body),
        Some("off".to_owned())
    );
}

#[test]
fn the_album_tag_names_the_release_even_when_it_is_a_sampler() {
    let body = answer(&[(
        "Song",
        Some(200_000),
        &[
            release("lp", "LP", "1990", "Album", ""),
            release(
                "hits",
                "Hits 2000",
                "2000",
                "Album",
                r#","secondary-types":["Compilation"]"#,
            ),
        ],
    )]);
    assert_eq!(
        chosen(&clues("Song", Some("Hits 2000"), Some(200_000)), &body),
        Some("hits".to_owned())
    );
}

#[test]
fn an_album_tag_no_release_has_gives_the_song_without_a_release() {
    let releases = [release("lp", "LP", "1990", "Album", "")];
    let body = answer(&[("Song", Some(200_000), &releases)]);
    let clues = clues("Song", Some("Another Album"), Some(200_000));
    let Ok(Choice::Match { identity }) = identify_by_text(&clues, &body) else {
        panic!("a match");
    };
    assert_eq!((identity.title.as_str(), identity.release), ("Song", None));
}

/// The groups of the releases a picture may come from, and which is the same album.
fn cover_releases(clues: &SongClues, body: &str) -> Vec<(String, bool)> {
    let Ok(Choice::Match { identity }) = identify_by_text(clues, body) else {
        panic!("a match");
    };
    assert_eq!(identity.release, None);
    identity
        .cover_releases
        .into_iter()
        .map(|release| (release.group_id, release.same_album))
        .collect()
}

fn found(groups: &[(&str, bool)]) -> Vec<(String, bool)> {
    groups
        .iter()
        .map(|(group, same)| ((*group).to_owned(), *same))
        .collect()
}

const COMPILATION: &str = r#","secondary-types":["Compilation"]"#;

#[test]
fn without_a_release_the_cover_is_the_same_albums_then_the_own_albums_then_a_samplers() {
    let releases = [
        release("hits", "Hits", "1980", "Album", COMPILATION),
        release("first", "First", "1990", "Album", ""),
        release("lp", "LP - Deluxe Edition", "2001", "Album", ""),
        release("lp0", "LP", "2000", "Album", ""),
    ];
    let body = answer(&[("Song", Some(200_000), &releases)]);
    assert_eq!(
        cover_releases(
            &clues("Song", Some("LP (Remastered)"), Some(200_000)),
            &body
        ),
        found(&[("g-lp0", true), ("g-first", false), ("g-hits", false)])
    );
    assert_eq!(
        cover_releases(&clues("Song", Some("Mixtape"), Some(200_000)), &body),
        found(&[("g-first", false), ("g-hits", false)])
    );
}

#[test]
fn a_song_tagged_as_a_single_gets_the_singles_cover() {
    let identity = identity("blinding_lights_single");
    assert_eq!(identity.release, None);
    let first = &identity.cover_releases[0];
    assert_eq!(
        (first.title.as_str(), first.year),
        ("Blinding Lights", Some(2019))
    );
    assert!(first.same_album);
    assert_eq!(identity.cover_releases[1].title, "After Hours");
}

#[test]
fn a_cover_release_carries_its_id_title_and_year() {
    let releases = [release("x", "Song", "2019-11-29", "Single", "")];
    let body = answer(&[("Song", Some(200_000), &releases)]);
    let clues = clues("Song", Some("Song - Single"), Some(200_000));
    let Ok(Choice::Match { identity }) = identify_by_text(&clues, &body) else {
        panic!("a match");
    };
    // The same release group is named once, by its first place in the order.
    assert_eq!(
        identity.cover_releases,
        [CoverRelease {
            id: "x".to_owned(),
            group_id: "g-x".to_owned(),
            title: "Song".to_owned(),
            year: Some(2019),
            same_album: true,
            compilation: false,
        }]
    );
}

#[test]
fn a_song_only_on_samplers_takes_the_artists_best_of_before_an_earlier_sampler() {
    let sampler = release("various", "Party", "1970", "Album", COMPILATION).replacen(
        '{',
        r#"{"artist-credit":[{"artist":{"id":"v"},"name":"Various Artists"}],"#,
        1,
    );
    let best = release("best", "Best Of", "1999", "Album", COMPILATION);
    let song = clues("Song", None, Some(200_000));
    let both = answer(&[("Song", Some(200_000), &[sampler.clone(), best])]);
    assert_eq!(cover_releases(&song, &both), found(&[("g-best", false)]));
    let one = answer(&[("Song", Some(200_000), &[sampler])]);
    assert_eq!(cover_releases(&song, &one), found(&[("g-various", false)]));
}

#[test]
fn a_release_without_a_group_gives_no_cover() {
    let no_group = release("x", "Hits", "1990", "Album", COMPILATION).replace("g-x", "");
    let song = clues("Song", None, Some(200_000));
    let body = answer(&[("Song", Some(200_000), &[no_group])]);
    assert_eq!(cover_releases(&song, &body), found(&[]));
    let ghostbusters = identity("ghostbusters").cover_releases;
    assert_eq!(ghostbusters.len(), 1);
    assert!(ghostbusters[0].compilation);
}

#[test]
fn a_song_with_a_release_names_the_others_its_cover_may_come_from() {
    let releases = [
        release("lp", "LP", "1990", "Album", ""),
        release("deluxe", "LP (Deluxe Edition)", "2010", "Album", ""),
        release("second", "Second", "1995", "Album", ""),
        release("hits", "Hits", "1992", "Album", COMPILATION),
    ];
    let body = answer(&[("Song", Some(200_000), &releases)]);
    for album in [None, Some("LP")] {
        let Ok(Choice::Match { identity }) =
            identify_by_text(&clues("Song", album, Some(200_000)), &body)
        else {
            panic!("a match");
        };
        assert_eq!(identity.release.map(|r| r.id), Some("lp".to_owned()));
        let groups: Vec<_> = identity
            .cover_releases
            .into_iter()
            .map(|r| (r.group_id, r.same_album))
            .collect();
        assert_eq!(
            groups,
            found(&[("g-deluxe", true), ("g-second", false), ("g-hits", false)])
        );
    }
}

#[test]
fn the_other_release_groups_are_listed_for_the_cover_comparison() {
    let identity = identity("bohemian_rhapsody");
    let chosen = identity
        .release
        .as_ref()
        .expect("a release")
        .group_id
        .clone();
    let others = &identity.other_groups;
    assert_eq!(others.len(), 5);
    assert!(others.iter().all(|group| group.id != chosen));
    assert!(others.iter().all(|group| group.compilation));
    let mut ids: Vec<&str> = others.iter().map(|group| group.id.as_str()).collect();
    ids.dedup();
    assert_eq!(ids.len(), 5, "each group once");
}

#[test]
fn compilations_come_first_among_the_other_groups() {
    let body = answer(&[(
        "Song",
        Some(200_000),
        &[
            release("lp", "LP", "1990", "Album", ""),
            release("single", "Song", "1989", "Single", ""),
            release(
                "hits",
                "Hits",
                "2000",
                "Album",
                r#","secondary-types":["Compilation"]"#,
            ),
        ],
    )]);
    let Ok(Choice::Match { identity }) =
        identify_by_text(&clues("Song", None, Some(200_000)), &body)
    else {
        panic!("a match");
    };
    let titles: Vec<&str> = identity
        .other_groups
        .iter()
        .map(|g| g.title.as_str())
        .collect();
    assert_eq!(titles, vec!["Hits", "Song"]);
    assert_eq!(identity.other_groups[0].year, Some(2000));
}

#[test]
fn a_release_group_is_listed_once_and_one_without_an_id_not_at_all() {
    let group = |id: &str, title: &str, group: &str| {
        release(id, title, "2000", "Single", "").replace(&format!("g-{id}"), group)
    };
    let releases = [
        release("lp", "LP", "1990", "Album", ""),
        group("cd", "Song", "g-song"),
        group("vinyl", "Song", "g-song"),
        group("none", "Nameless", ""),
    ];
    let body = answer(&[("Song", Some(200_000), &releases)]);
    let Ok(Choice::Match { identity }) =
        identify_by_text(&clues("Song", None, Some(200_000)), &body)
    else {
        panic!("a match");
    };
    let ids: Vec<&str> = identity
        .other_groups
        .iter()
        .map(|g| g.id.as_str())
        .collect();
    assert_eq!(ids, vec!["g-song"]);
}
