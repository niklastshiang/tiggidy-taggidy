//! What `AcoustID` heard, and how it goes with the text search (SPEC-identify rules 4 and 5,
//! identify-9), over the answers `scripts/fetch_identify_fixtures.py --acoustid` saved.

use tiggidy_core::identify::answer::parse_acoustid;
use tiggidy_core::identify::{Choice, Identity, SongClues, Via, identify_by_fingerprint};

fn saved(name: &str) -> String {
    let path = format!(
        "{}/tests/data/identify/{name}.json",
        env!("CARGO_MANIFEST_DIR")
    );
    std::fs::read_to_string(path).expect("saved answer")
}

fn acoustid(name: &str) -> String {
    saved(&format!("acoustid_{name}"))
}

/// A song with nothing in its tags, `duration_ms` long.
fn bare(duration_ms: u64) -> SongClues {
    SongClues {
        title: None,
        artist: None,
        album: None,
        duration_ms: Some(duration_ms),
        file_name: "Track 01.mp3".to_owned(),
    }
}

fn tagged(title: &str, artist: &str, duration_ms: u64) -> SongClues {
    SongClues {
        title: Some(title.to_owned()),
        artist: Some(artist.to_owned()),
        album: None,
        duration_ms: Some(duration_ms),
        file_name: "Track 01.mp3".to_owned(),
    }
}

fn matched(choice: Choice) -> Identity {
    match choice {
        Choice::Match { identity } => *identity,
        other => panic!("expected a match, got {other:?}"),
    }
}

fn heard(clues: &SongClues, name: &str) -> Identity {
    matched(identify_by_fingerprint(clues, &acoustid(name), None).expect("parses"))
}

/// Title, year and track number of the chosen release.
fn release(identity: &Identity) -> (String, Option<u16>, Option<u32>) {
    let release = identity.release.as_ref().expect("a release");
    (release.title.clone(), release.year, release.track_number)
}

// ---- parse_acoustid ------------------------------------------------------------------------

/// An answer of one recording, "Song" by "Band", whose releases are `releases` (each the JSON of one
/// release of the release group "Album"), in the shape `acoustid_*.json` has.
fn heard_answer(releases: &[&str]) -> String {
    format!(
        r#"{{"status":"ok","results":[{{"id":"x","score":1.0,"recordings":[{{
            "id":"r","title":"Song","duration":200.0,"sources":3,
            "artists":[{{"id":"a","name":"Band"}}],
            "releasegroups":[{{"id":"g","type":"Album","title":"Album",
                "artists":[{{"id":"a","name":"Band"}}],"releases":[{}]}}]}}]}}]}}"#,
        releases.join(",")
    )
}

/// One release of the group, `mediums` being the JSON list under "mediums" (none: no key at all).
fn heard_release_json(id: &str, mediums: Option<&str>) -> String {
    let mediums = mediums.map_or_else(String::new, |list| format!(r#","mediums":{list}"#));
    format!(
        r#"{{"id":"{id}","title":"Album","date":{{"year":2001}},"artists":[{{"id":"a","name":"Band"}}]{mediums}}}"#
    )
}

fn medium(position: u32, track_position: u32) -> String {
    format!(
        r#"{{"format":"CD","position":{position},"tracks":[{{"id":"t","position":{track_position}}}]}}"#
    )
}

fn parsed_release(body: &str, id: &str) -> tiggidy_core::identify::answer::FoundRelease {
    let results = parse_acoustid(body).expect("parses");
    results[0].recordings[0]
        .releases
        .iter()
        .find(|release| release.id == id)
        .cloned()
        .expect("the release")
}

#[test]
fn a_recording_on_the_second_disc_of_a_release_is_on_a_later_disc() {
    let body = heard_answer(&[&heard_release_json(
        "two",
        Some(&format!("[{}]", medium(2, 5))),
    )]);
    let release = parsed_release(&body, "two");
    assert!(release.later_disc);
    assert_eq!(release.position, Some(5));
}

#[test]
fn a_recording_on_the_first_disc_is_not_on_a_later_one() {
    let body = heard_answer(&[&heard_release_json(
        "one",
        Some(&format!("[{}]", medium(1, 5))),
    )]);
    let release = parsed_release(&body, "one");
    assert!(!release.later_disc);
    assert_eq!(release.position, Some(5));
}

#[test]
fn the_disc_is_the_one_that_has_the_recording_not_the_first_of_the_release() {
    // The first medium lists no track of the recording; the second does.
    let list = format!(
        r#"[{{"format":"CD","position":1,"tracks":[]}},{}]"#,
        medium(2, 3)
    );
    let body = heard_answer(&[&heard_release_json("later", Some(&list))]);
    let release = parsed_release(&body, "later");
    assert!(release.later_disc);
    assert_eq!(release.disc, Some(2));
    assert_eq!(release.album_artist.as_deref(), Some("Band"));
    assert_eq!(release.position, Some(3));
}

#[test]
fn a_medium_without_a_position_is_not_a_later_disc() {
    let list = r#"[{"format":"CD","tracks":[{"id":"t","position":4}]}]"#;
    let body = heard_answer(&[&heard_release_json("bare", Some(list))]);
    let release = parsed_release(&body, "bare");
    assert!(!release.later_disc);
    assert_eq!(release.disc, None);
    assert_eq!(release.position, Some(4));
}

#[test]
fn a_release_without_mediums_is_on_no_later_disc_and_has_no_position() {
    let body = heard_answer(&[
        &heard_release_json("none", None),
        &heard_release_json("empty", Some("[]")),
    ]);
    for id in ["none", "empty"] {
        let release = parsed_release(&body, id);
        assert!(!release.later_disc, "{id}");
        assert_eq!(release.position, None, "{id}");
        assert_eq!(release.format, None, "{id}");
    }
}

#[test]
fn every_saved_acoustid_answer_parses() {
    for name in [
        "get_lucky",
        "full_get_lucky",
        "bohemian_rhapsody",
        "about_a_girl",
        "das_model",
        "ghostbusters",
    ] {
        let results = parse_acoustid(&acoustid(name)).expect("parses");
        assert!(
            results.iter().any(|result| !result.recordings.is_empty()),
            "{name}"
        );
    }
}

#[test]
fn a_heard_recording_carries_its_score_title_credit_and_length() {
    let results = parse_acoustid(&acoustid("get_lucky")).expect("parses");
    assert_eq!(results.len(), 1);
    assert!((results[0].score - 1.0).abs() < f64::EPSILON);
    let recording = &results[0].recordings[0];
    assert_eq!(recording.id, "833f00e1-781f-4edd-90e4-e52712618862");
    assert_eq!(recording.title, "Get Lucky");
    assert_eq!(
        recording.credit,
        "Daft Punk feat. Pharrell Williams & Nile Rodgers"
    );
    assert_eq!(recording.length_ms, Some(369_000));
    assert_eq!(recording.releases.len(), 32);
}

#[test]
fn a_heard_release_carries_its_group_date_track_and_medium() {
    let results = parse_acoustid(&acoustid("get_lucky")).expect("parses");
    let release = results[0].recordings[0]
        .releases
        .iter()
        .find(|release| release.id == "bbfc83ad-826f-4957-893d-a808105c828b")
        .expect("the CD of 17 May 2013");
    assert_eq!(release.date.as_deref(), Some("2013-05-17"));
    assert_eq!(release.title, "Random Access Memories");
    assert_eq!(release.year, Some(2013));
    assert_eq!(release.primary_type.as_deref(), Some("Album"));
    assert_eq!(release.secondary_types, Vec::<String>::new());
    assert_eq!(release.position, Some(8));
    assert_eq!(release.format.as_deref(), Some("CD"));
}

#[test]
fn a_heard_samplers_credit_is_its_own() {
    let results = parse_acoustid(&acoustid("get_lucky")).expect("parses");
    let sampler = results[0].recordings[0]
        .releases
        .iter()
        .find(|release| release.title == "Triple J: Hottest 100 of 2013")
        .expect("the sampler");
    assert_eq!(
        sampler.artist_ids,
        vec!["89ad4ac3-39f7-470e-963a-56509c546377".to_owned()]
    );
    assert_eq!(sampler.album_artist.as_deref(), Some("Various Artists"));
    assert_eq!(sampler.secondary_types, vec!["Compilation".to_owned()]);
}

#[test]
fn the_whole_answer_reads_as_the_stripped_one() {
    assert_eq!(
        parse_acoustid(&acoustid("full_get_lucky")).expect("parses"),
        parse_acoustid(&acoustid("get_lucky")).expect("parses"),
    );
}

#[test]
fn an_error_answer_is_an_error() {
    let refused = r#"{"status":"error","error":{"code":4,"message":"invalid API key"}}"#;
    assert!(parse_acoustid(refused).is_err());
    assert!(parse_acoustid("<html>").is_err());
    assert!(parse_acoustid(r#"{"status":"ok"}"#).is_err());
}

#[test]
fn a_result_without_recordings_has_none() {
    let results =
        parse_acoustid(r#"{"status":"ok","results":[{"id":"x","score":0.97}]}"#).expect("parses");
    assert_eq!(results.len(), 1);
    assert_eq!(results[0].recordings, vec![]);
}

/// An answer with the recordings `(id, releases)`, each 200 s long and by artist `a`.
fn built(recordings: &[(&str, &str)]) -> String {
    let list: Vec<String> = recordings
        .iter()
        .map(|(id, groups)| {
            format!(
                r#"{{"id":"{id}","title":"{id}","duration":200,
                    "artists":[{{"id":"a","name":"A"}}],"releasegroups":[{groups}]}}"#
            )
        })
        .collect();
    format!(
        r#"{{"status":"ok","results":[{{"id":"x","score":1.0,"recordings":[{}]}}]}}"#,
        list.join(",")
    )
}

#[test]
fn a_heard_date_is_as_full_as_the_answer_gives_it() {
    let dated = |date: &str| {
        let group = format!(
            r#"{{"id":"g","title":"LP","type":"Album","releases":[{{"id":"x","date":{date}}}]}}"#
        );
        let results = parse_acoustid(&built(&[("r", &group)])).expect("parses");
        results[0].recordings[0].releases[0].date.clone()
    };
    assert_eq!(
        dated(r#"{"year":2013,"month":5,"day":7}"#).as_deref(),
        Some("2013-05-07")
    );
    assert_eq!(
        dated(r#"{"year":2013,"month":5}"#).as_deref(),
        Some("2013-05")
    );
    assert_eq!(dated(r#"{"year":2013}"#).as_deref(), Some("2013"));
    assert_eq!(dated(r#"{"month":5}"#), None);
}

// ---- by the fingerprint alone (rule 4) ----------------------------------------------------

#[test]
fn a_song_with_empty_tags_gets_its_album_by_its_sound() {
    let identity = heard(&bare(369_000), "get_lucky");
    assert_eq!(identity.via, Via::Fingerprint);
    assert_eq!(identity.title, "Get Lucky");
    assert_eq!(
        identity.artist,
        "Daft Punk feat. Pharrell Williams & Nile Rodgers"
    );
    assert_eq!(
        release(&identity),
        ("Random Access Memories".to_owned(), Some(2013), Some(8))
    );
}

#[test]
fn rule_3_holds_for_what_was_heard() {
    assert_eq!(
        release(&heard(&bare(168_000), "about_a_girl")),
        ("Bleach".to_owned(), Some(1989), Some(3))
    );
    assert_eq!(
        release(&heard(&bare(220_000), "das_model")),
        ("Die Mensch·Maschine".to_owned(), Some(1978), Some(4))
    );
    assert_eq!(
        release(&heard(&bare(355_000), "bohemian_rhapsody")),
        ("A Night at the Opera".to_owned(), Some(1975), Some(11))
    );
}

#[test]
fn of_several_recordings_heard_only_the_one_of_the_files_length_counts() {
    // AcoustID's answer holds takes of 226, 238, 245 and 246 s.
    let at_239 = heard(&bare(239_000), "ghostbusters");
    assert_eq!(at_239.recording_id, "ef0f234d-f392-40e7-a141-ec365efee438");
    // Found only on samplers: title and artist, no release (rule 3).
    assert_eq!(at_239.release, None);
    let at_245 = heard(&bare(245_000), "ghostbusters");
    assert_eq!(at_245.recording_id, "f1c3589e-a4c9-4f1a-97d5-6cd38f9197f6");
}

#[test]
fn every_recording_heard_counts_for_the_release() {
    // The first is on no release; the album is the second's.
    let group = r#"{"id":"g","title":"LP","type":"Album","releases":[{"id":"x"}]}"#;
    let answer = reported(&[("first", "Song", 9, ""), ("second", "Song", 1, group)]);
    let identity = matched(identify_by_fingerprint(&bare(200_000), &answer, None).expect("parses"));
    assert_eq!(identity.recording_id, "second");
    assert_eq!(identity.release.expect("a release").title, "LP");
}

/// An answer with the recordings `(id, title, sources, releases)`, each 200 s long and by artist `a`.
fn reported(recordings: &[(&str, &str, u32, &str)]) -> String {
    let list: Vec<String> = recordings
        .iter()
        .map(|(id, title, sources, groups)| {
            format!(
                r#"{{"id":"{id}","title":"{title}","duration":200,"sources":{sources},
                    "artists":[{{"id":"a","name":"A"}}],"releasegroups":[{groups}]}}"#
            )
        })
        .collect();
    format!(
        r#"{{"status":"ok","results":[{{"id":"x","score":1.0,"recordings":[{}]}}]}}"#,
        list.join(",")
    )
}

const EARLY: &str = r#"{"id":"g","title":"Early LP","type":"Album",
    "releases":[{"id":"x","date":{"year":2002}}]}"#;
const LATE: &str = r#"{"id":"h","title":"Late LP","type":"Album",
    "releases":[{"id":"y","date":{"year":2005}}]}"#;

#[test]
fn a_title_hardly_anyone_reported_does_not_win_by_its_earlier_album() {
    // Found on the phone: one wrong report among 1600 gave a song another one's title and album.
    let answer = reported(&[("wrong", "Other", 1, EARLY), ("right", "Song", 1568, LATE)]);
    let identity = matched(identify_by_fingerprint(&bare(200_000), &answer, None).expect("parses"));
    assert_eq!(identity.title, "Song");
    assert_eq!(identity.release.expect("a release").title, "Late LP");
}

#[test]
fn the_reports_of_one_title_are_added_up_however_it_is_written() {
    let answer = reported(&[
        ("wrong", "Other", 5, EARLY),
        ("a", "The Song", 3, ""),
        ("b", "the song!", 3, LATE),
    ]);
    let identity = matched(identify_by_fingerprint(&bare(200_000), &answer, None).expect("parses"));
    assert_eq!(identity.recording_id, "b");
}

#[test]
fn the_reports_of_every_result_count() {
    let answer = reported(&[("wrong", "Other", 5, EARLY), ("right", "Song", 3, LATE)]);
    let more = reported(&[("right", "Song", 3, LATE)]);
    let result = |body: &str| {
        let list = body.split_once("\"results\":[").expect("results").1;
        list.strip_suffix("]}").expect("the end").to_owned()
    };
    let both = format!(
        r#"{{"status":"ok","results":[{},{}]}}"#,
        result(&answer),
        result(&more)
    );
    let identity = matched(identify_by_fingerprint(&bare(200_000), &both, None).expect("parses"));
    assert_eq!(identity.title, "Song");
}

#[test]
fn another_artists_song_of_the_same_title_does_not_win_by_its_earlier_album() {
    let answer = reported(&[("wrong", "Song", 1, EARLY), ("right", "Song", 90, LATE)]).replacen(
        r#"{"id":"a","name":"A"}"#,
        r#"{"id":"b","name":"B"}"#,
        1,
    );
    let identity = matched(identify_by_fingerprint(&bare(200_000), &answer, None).expect("parses"));
    assert_eq!(identity.artist, "A");
    assert_eq!(identity.release.expect("a release").title, "Late LP");
}

#[test]
fn two_titles_reported_alike_are_unsure() {
    let answer = reported(&[("one", "Other", 4, EARLY), ("two", "Song", 4, LATE)]);
    let choice = identify_by_fingerprint(&bare(200_000), &answer, None).expect("parses");
    assert!(matches!(choice, Choice::Unsure { .. }), "{choice:?}");
}

#[test]
fn a_recording_without_a_count_was_reported_once() {
    let answer = reported(&[("one", "Other", 1, EARLY), ("two", "Song", 2, LATE)])
        .replace("\"sources\":1,", "");
    let identity = matched(identify_by_fingerprint(&bare(200_000), &answer, None).expect("parses"));
    assert_eq!(identity.title, "Song");
}

#[test]
fn a_recording_heard_at_another_length_does_not_count() {
    let choice =
        identify_by_fingerprint(&bare(380_000), &acoustid("get_lucky"), None).expect("parses");
    assert_eq!(choice, Choice::NotFound);
}

#[test]
fn a_score_under_0_9_does_not_count() {
    let unsure = acoustid("get_lucky").replace("\"score\":1.0", "\"score\":0.89");
    assert_ne!(unsure, acoustid("get_lucky"));
    let choice = identify_by_fingerprint(&bare(369_000), &unsure, None).expect("parses");
    assert_eq!(choice, Choice::NotFound);
}

#[test]
fn a_score_of_0_9_counts() {
    let enough = acoustid("get_lucky").replace("\"score\":1.0", "\"score\":0.9");
    let choice = identify_by_fingerprint(&bare(369_000), &enough, None).expect("parses");
    assert_eq!(matched(choice).via, Via::Fingerprint);
}

#[test]
fn an_unusable_acoustid_answer_is_an_error() {
    assert!(identify_by_fingerprint(&bare(369_000), "{}", None).is_err());
}

// ---- with the text search (rule 5) ---------------------------------------------------------

#[test]
fn the_tags_and_the_sound_naming_the_same_recording_is_both() {
    let clues = tagged("Get Lucky", "Daft Punk feat. Pharrell Williams", 369_000);
    let identity = matched(
        identify_by_fingerprint(
            &clues,
            &acoustid("get_lucky"),
            Some(saved("mb_search_get_lucky_feat")),
        )
        .expect("parses"),
    );
    assert_eq!(identity.via, Via::Both);
    assert_eq!(
        identity.recording_id,
        "833f00e1-781f-4edd-90e4-e52712618862"
    );
    assert_eq!(
        release(&identity),
        ("Random Access Memories".to_owned(), Some(2013), Some(8))
    );
}

#[test]
fn the_tags_and_the_sound_naming_different_recordings_is_unsure() {
    // The tags say Nirvana's "About a Girl"; the sound is "Get Lucky".
    let clues = tagged("About a Girl", "Nirvana", 168_000);
    let choice = identify_by_fingerprint(
        &clues,
        &acoustid("get_lucky").replace("\"duration\":369.0", "\"duration\":168.0"),
        Some(saved("mb_search_about_a_girl")),
    )
    .expect("parses");
    assert!(matches!(choice, Choice::Unsure { .. }), "{choice:?}");
}

#[test]
fn the_sound_decides_when_the_text_search_finds_nothing() {
    let clues = tagged("Zqxj Vorpal Wobble Nine", "Nobody In Particular", 369_000);
    let identity = matched(
        identify_by_fingerprint(
            &clues,
            &acoustid("get_lucky"),
            Some(saved("mb_search_nothing")),
        )
        .expect("parses"),
    );
    assert_eq!(identity.via, Via::Fingerprint);
    assert_eq!(identity.title, "Get Lucky");
}

#[test]
fn the_text_search_decides_when_nothing_was_heard() {
    let clues = tagged("Get Lucky", "Daft Punk feat. Pharrell Williams", 369_000);
    let silence = r#"{"status":"ok","results":[]}"#;
    let identity = matched(
        identify_by_fingerprint(&clues, silence, Some(saved("mb_search_get_lucky_feat")))
            .expect("parses"),
    );
    assert_eq!(identity.via, Via::Text);
}

// ---- one title by several artists (review of release 3, finding 6) ---------------------------

/// `AcoustID`'s answer with recordings of one title, each `(id, artist, reports)`.
fn one_title(recordings: &[(&str, &str, u32)]) -> String {
    let recordings: Vec<serde_json::Value> = recordings
        .iter()
        .map(|(id, artist, sources)| {
            serde_json::json!({
                "id": id, "title": "Intro", "duration": 200, "sources": sources,
                "artists": artist.split('+').map(|name| serde_json::json!({
                    "id": name, "name": name
                })).collect::<Vec<_>>(),
            })
        })
        .collect();
    serde_json::json!({
        "status": "ok",
        "results": [{"id": "t", "score": 0.99, "recordings": recordings}]
    })
    .to_string()
}

fn choice_of(recordings: &[(&str, &str, u32)]) -> Choice {
    identify_by_fingerprint(&bare(200_000), &one_title(recordings), None).expect("parses")
}

#[test]
fn the_reports_of_an_artist_are_added_up() {
    let choice = choice_of(&[
        ("1", "Right", 40),
        ("2", "Right", 40),
        ("3", "Wrong", 50),
        ("4", "Right", 40),
    ]);
    assert_eq!(matched(choice).artist, "Right");
}

#[test]
fn two_artists_reported_alike_are_unsure_in_any_order() {
    for recordings in [
        [("1", "One", 5), ("2", "Other", 5)],
        [("2", "Other", 5), ("1", "One", 5)],
    ] {
        assert!(matches!(choice_of(&recordings), Choice::Unsure { .. }));
    }
}

#[test]
fn two_artists_always_named_together_are_one_credit() {
    let choice = choice_of(&[("1", "One+Other", 5), ("2", "Third", 2)]);
    assert_eq!(matched(choice).recording_id, "1");
}

#[test]
fn a_duet_does_not_join_the_reports_of_its_two_artists() {
    let choice = choice_of(&[("1", "One", 50), ("2", "Other", 45), ("3", "One+Other", 1)]);
    assert_eq!(matched(choice).recording_id, "1");
}
