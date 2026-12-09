//! SPEC-names rules 1 to 4: what goes from a title and an artist unasked, and, longer, what stays.

use proptest::prelude::*;
use tiggidy_core::identify::{Names, clean_names};

const ARTIST: &str = "Some Band";

fn title(title: &str) -> String {
    clean_names(title, ARTIST).title
}

fn names(title: &str, artist: &str) -> (String, String) {
    let Names { title, artist } = clean_names(title, artist);
    (title, artist)
}

#[test]
fn a_bracketed_part_of_junk_words_with_a_strong_one_goes() {
    for (before, after) in [
        ("Song (Official Video)", "Song"),
        ("Song (Official Music Video)", "Song"),
        ("Song (Official Lyric Video)", "Song"),
        ("Song (Official Audio)", "Song"),
        ("Song [Official Video]", "Song"),
        ("Song (Offizielles Musikvideo)", "Song"),
        ("Song (Videoclip)", "Song"),
        ("Song (Audio)", "Song"),
        ("Song (Lyrics)", "Song"),
        ("Song (Lyric Video)", "Song"),
        ("Song (With Lyrics)", "Song"),
        ("Song (mit Lyrics)", "Song"),
        ("Song (Lyrics on Screen)", "Song"),
        ("Song (Visualizer)", "Song"),
        ("Song (Official Visualiser)", "Song"),
        ("Song [HD]", "Song"),
        ("Song [HQ]", "Song"),
        ("Song (HQ Audio)", "Song"),
        ("Song [4K]", "Song"),
        ("Song (1080p)", "Song"),
        ("Song [720p HD]", "Song"),
        ("Song (Full Video)", "Song"),
        ("Song (Official Video Clip)", "Song"),
        ("Song (OFFICIAL VIDEO)", "Song"),
        ("Song (official video)", "Song"),
        ("Song (Official Video - Out Now)", "Song"),
        ("Song (Official Audio / Free Download)", "Song"),
        ("Song (Official Video) [HD]", "Song"),
        ("Song (Official Video HD)", "Song"),
    ] {
        assert_eq!(title(before), after, "{before}");
    }
}

#[test]
fn a_junk_part_goes_from_the_middle_and_what_belongs_to_the_song_stays() {
    for (before, after) in [
        ("Song (Official Video) (Remix)", "Song (Remix)"),
        ("Song (Remix) (Official Video)", "Song (Remix)"),
        ("Song (Official Video) feat. Someone", "Song feat. Someone"),
        (
            "Song (feat. Someone) [Official Video]",
            "Song (feat. Someone)",
        ),
        ("(Official Video) Song", "Song"),
        ("Song (Live) [HD]", "Song (Live)"),
    ] {
        assert_eq!(title(before), after, "{before}");
    }
}

#[test]
fn a_last_part_of_junk_after_a_bar_or_a_dash_goes() {
    for (before, after) in [
        ("Song | Official Video", "Song"),
        ("Song - Official Music Video", "Song"),
        ("Song - Lyrics", "Song"),
        ("Song | Official Video | HD", "Song"),
        ("Song - Part 2 | Official Audio", "Song - Part 2"),
        ("Song (Remix) - Official Video", "Song (Remix)"),
    ] {
        assert_eq!(title(before), after, "{before}");
    }
}

#[test]
fn the_artist_at_the_front_of_the_title_goes() {
    for (before, artist, after) in [
        ("Some Band - Song", "Some Band", "Song"),
        ("Some Band – Song", "Some Band", "Song"),
        ("Some Band — Song", "Some Band", "Song"),
        ("SOME BAND - Song", "Some Band", "Song"),
        ("Some Band - Song - Live", "Some Band", "Song - Live"),
        ("Simon and Garfunkel - Song", "Simon & Garfunkel", "Song"),
        // The first name of several.
        ("Some Band - Song", "Some Band, Another One", "Song"),
        ("Some Band - Song", "Some Band & Another One", "Song"),
        ("Some Band - Song", "Some Band feat. Another One", "Song"),
        ("Some Band - Song (Official Video)", "Some Band", "Song"),
        (
            "Some Band - Song | Official Video [HD]",
            "Some Band",
            "Song",
        ),
    ] {
        assert_eq!(names(before, artist).0, after, "{before} by {artist}");
    }
}

#[test]
fn a_last_topic_goes_from_the_artist_and_the_title_is_cleaned_by_the_clean_artist() {
    assert_eq!(
        names("Song", "Some Band - Topic"),
        ("Song".to_owned(), "Some Band".to_owned())
    );
    assert_eq!(
        names("Some Band - Song (Official Audio)", "Some Band - Topic"),
        ("Song".to_owned(), "Some Band".to_owned())
    );
}

/// Titles that are good as they are: the first duty is to leave them alone.
const GOOD_TITLES: [&str; 56] = [
    "Song",
    "Song (Official Anthem)",
    "Song (Official Dominator Anthem)",
    "Song (Official Remix)",
    "Song (Video Edit)",
    "Song (Video Version)",
    "Song (Lyric Version)",
    "Song (Audio Commentary)",
    "Song (Remix)",
    "Song (Live)",
    "Song (Live Video)",
    "Song (feat. Someone)",
    "Song (Radio Edit)",
    "Song (Extended Mix)",
    "Song (Original Mix)",
    "Song (Acoustic)",
    "Song (2011 Remaster)",
    "Song [Explicit]",
    "Song (Free Download)",
    "Song (Out Now)",
    "Song (Official)",
    "Song (Music)",
    "Song (Full)",
    "Song (Clip)",
    "Song (With Someone)",
    "Song (mit Jemand)",
    "Song (On Screen)",
    "Song (Full Clip)",
    "Song (Official Music)",
    "Song (Part 2)",
    "Song (1999)",
    "Song ()",
    "Song []",
    "Song (Instrumental)",
    "Song (Demo)",
    "Song (Bonus Track)",
    "Song (Video Game Mix)",
    "Song (HD Remaster)",
    "Song - Live",
    "Song - Part 2",
    "Song - Remix",
    "Song - Official",
    "Song - Free Download",
    "Song | Live",
    "Song-Video",
    "Song -Video",
    "Song- Video",
    "Song|Video",
    "Video",
    "Audio",
    "HD",
    "Lyrics",
    "Video Killed the Radio Star",
    "Official Video",
    "(Official Video)",
    "Song (Official Video",
];

#[test]
fn good_titles_stay_as_they_are() {
    for good in GOOD_TITLES {
        assert_eq!(title(good), good);
    }
    // Spaces and case are nobody's to mend (rule 4).
    for good in ["  Song  ", "song  (remix)", "SONG & DANCE", "Song  –  Live"] {
        assert_eq!(title(good), good);
    }
}

#[test]
fn another_artist_at_the_front_stays() {
    for (title, artist) in [
        ("Another One - Song", "Some Band"),
        ("Some - Song", "Some Band"),
        ("Some Band-Song", "Some Band"),
        ("Some Band: Song", "Some Band"),
        ("Some Band - Song", ""),
        ("Some Band - Song", "Another One, Some Band"),
        ("Song - Some Band", "Some Band"),
    ] {
        assert_eq!(names(title, artist).0, title, "{title} by {artist}");
    }
}

#[test]
fn an_artist_stays_unless_its_last_part_is_topic() {
    for artist in [
        "Some Band",
        "Topic",
        "Hot Topic",
        "Some Band - Topics",
        "Some Band - topic",
        "Some Band -Topic",
        "Topic - Some Band",
        "Some Band (Official)",
        "Some Band - Official Video",
        "SomeBandVEVO",
    ] {
        assert_eq!(names("Song", artist).1, artist);
    }
}

#[test]
fn a_title_or_an_artist_never_becomes_empty() {
    assert_eq!(title("(Official Video)"), "(Official Video)");
    // One of two junk parts is left, so that there is a title.
    assert_eq!(title("[HD] (Lyrics)"), "(Lyrics)");
    assert_eq!(names("Some Band - ", "Some Band").0, "Some Band - ");
    assert_eq!(
        names("Some Band - (Official Video)", "Some Band").0,
        "Some Band"
    );
    assert_eq!(names("Song", " - Topic").1, " - Topic");
    assert_eq!(names("", ""), (String::new(), String::new()));
}

#[test]
fn what_goes_twice_goes_in_one_cleaning() {
    assert_eq!(names("Some Band - Some Band - Song", "Some Band").0, "Song");
    assert_eq!(names("Song", "Some Band - Topic - Topic").1, "Some Band");
    assert_eq!(title("Song - Official Video - HD"), "Song");
}

fn part() -> impl Strategy<Value = String> {
    prop_oneof![
        Just("Song".to_owned()),
        Just("Some Band".to_owned()),
        Just("Official".to_owned()),
        Just("Video".to_owned()),
        Just("HD".to_owned()),
        Just("Lyrics".to_owned()),
        Just("Free Download".to_owned()),
        Just("Remix".to_owned()),
        Just("Topic".to_owned()),
        Just(" - ".to_owned()),
        Just(" | ".to_owned()),
        Just(" – ".to_owned()),
        Just(" ".to_owned()),
        Just("(".to_owned()),
        Just(")".to_owned()),
        Just("[".to_owned()),
        Just("]".to_owned()),
        "[a-zäß日 ]{0,6}",
    ]
}

fn name() -> impl Strategy<Value = String> {
    proptest::collection::vec(part(), 0..10).prop_map(|parts| parts.concat())
}

proptest! {
    #[test]
    fn cleaning_twice_is_cleaning_once(title in name(), artist in name()) {
        let once = clean_names(&title, &artist);
        prop_assert_eq!(clean_names(&once.title, &once.artist), once);
    }

    #[test]
    fn nothing_becomes_empty_and_nothing_is_added(title in name(), artist in name()) {
        let cleaned = clean_names(&title, &artist);
        prop_assert_eq!(cleaned.title.trim().is_empty(), title.trim().is_empty());
        prop_assert_eq!(cleaned.artist.trim().is_empty(), artist.trim().is_empty());
        // What is left are the name's own letters in their order.
        for (after, before) in [(&cleaned.title, &title), (&cleaned.artist, &artist)] {
            let mut rest = before.chars();
            prop_assert!(after.chars().all(|c| rest.any(|b| b == c)), "{after:?} from {before:?}");
            prop_assert!(after.len() <= before.len());
        }
    }
}
