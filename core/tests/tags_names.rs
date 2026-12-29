//! `write_names_to` (SPEC-names rule 12, task tags-23): a title and an artist in place of the
//! song's own, in every format; nothing else of the file changes.

mod support;

use std::io::Cursor;

use tiggidy_core::tags::{
    BasicTags, SongDetails, TagsError, read_song_details_from, write_basic_tags_to, write_names_to,
};

fn try_write(
    bytes: &[u8],
    title: Option<&str>,
    artist: Option<&str>,
) -> (Result<(), TagsError>, Vec<u8>) {
    let mut cursor = Cursor::new(bytes.to_vec());
    let result = write_names_to(&mut cursor, title, artist);
    (result, cursor.into_inner())
}

fn write(bytes: &[u8], title: Option<&str>, artist: Option<&str>) -> Vec<u8> {
    let (result, written) = try_write(bytes, title, artist);
    result.expect("writes");
    written
}

fn details(bytes: &[u8]) -> SongDetails {
    read_song_details_from(&mut Cursor::new(bytes.to_vec())).expect("reads")
}

fn names(bytes: &[u8]) -> (Option<String>, Option<String>) {
    let tags = details(bytes).tags;
    (tags.title, tags.artist)
}

fn some(title: &str, artist: &str) -> (Option<String>, Option<String>) {
    (Some(title.to_owned()), Some(artist.to_owned()))
}

fn count(bytes: &[u8], part: &[u8]) -> usize {
    bytes.windows(part.len()).filter(|w| *w == part).count()
}

/// The untagged file with the names of a download and the rest of its basic tags.
fn named(bytes: Vec<u8>) -> Vec<u8> {
    let mut cursor = Cursor::new(bytes);
    let tags = BasicTags {
        title: Some("Some Band - Song (Official Video)".to_owned()),
        artist: Some("Some Band - Topic".to_owned()),
        album: Some("The Album".to_owned()),
        year: Some(1999),
        track_number: Some(3),
        album_artist: None,
        disc_number: None,
    };
    write_basic_tags_to(&mut cursor, &tags).expect("writes");
    cursor.into_inner()
}

fn formats() -> Vec<(&'static str, Vec<u8>)> {
    let enc = support::text_body("encoder");
    vec![
        ("mp3", support::mp3()),
        (
            "mp3 with ID3v2.3",
            support::mp3_with_id3(3, &[("TENC", &enc)], 64),
        ),
        ("flac", support::flac()),
        ("ogg vorbis", support::ogg_vorbis()),
        ("opus", support::opus()),
        ("speex", support::speex()),
        ("m4a", support::mp4()),
        ("aac", support::aac()),
    ]
}

#[test]
fn every_format_gets_the_new_names_in_place_of_its_own_and_keeps_the_rest() {
    for (name, bytes) in formats() {
        let before = named(bytes);
        let after = write(&before, Some("Song"), Some("Some Band"));
        assert_eq!(names(&after), some("Song", "Some Band"), "{name}");
        assert_eq!(count(&after, b"Official"), 0, "{name}");
        assert_eq!(count(&after, b"Topic"), 0, "{name}");
        let (was, is) = (details(&before), details(&after));
        assert_eq!(is.tags.album, was.tags.album, "{name}");
        assert_eq!(
            (is.year, is.track_number),
            (was.year, was.track_number),
            "{name}"
        );
        assert_eq!(is.file.codec, was.file.codec, "{name}");
        assert!(
            is.tags.duration_ms.abs_diff(was.tags.duration_ms) < 100,
            "{name}"
        );
    }
}

#[test]
fn a_name_that_is_not_given_stays() {
    for (name, bytes) in formats() {
        let before = named(bytes);
        let title_only = write(&before, Some("Song"), None);
        assert_eq!(
            names(&title_only),
            some("Song", "Some Band - Topic"),
            "{name}"
        );
        let artist_only = write(&before, None, Some("Some Band"));
        assert_eq!(
            names(&artist_only),
            some("Some Band - Song (Official Video)", "Some Band"),
            "{name}"
        );
    }
}

#[test]
fn a_song_without_names_gets_them() {
    for (name, bytes) in formats() {
        let after = write(&bytes, Some("Song"), Some("Some Band"));
        assert_eq!(names(&after), some("Song", "Some Band"), "{name}");
    }
}

#[test]
fn the_sort_names_and_the_album_artist_of_an_mp3_stay() {
    for version in [3, 4] {
        let frames = [
            ("TIT2", support::text_body("Old Song")),
            ("TPE1", support::text_body("Old Band")),
            ("TPE2", support::text_body("The Album Artist")),
            ("TSOP", support::text_body("Band, Old")),
            ("TSOT", support::text_body("Song, Old")),
        ];
        let frames: Vec<(&str, &[u8])> = frames
            .iter()
            .map(|(id, body)| (*id, body.as_slice()))
            .collect();
        let before = support::mp3_with_id3(version, &frames, 64);
        let after = write(&before, Some("Song"), Some("Some Band"));
        assert_eq!(names(&after), some("Song", "Some Band"), "v2.{version}");
        // v2.3 has no place for the sort names: such a tag is written as v2.4 (SPEC-tags).
        assert_eq!(after[3], 4, "v2.{version}");
        for kept in [&b"The Album Artist"[..], b"Band, Old", b"Song, Old"] {
            assert_eq!(count(&after, kept), 1, "v2.{version}");
        }
        assert_eq!(count(&after, b"Old Song"), 0, "v2.{version}");
        assert_eq!(count(&after, b"Old Band"), 0, "v2.{version}");
    }
}

#[test]
fn an_mp3_keeps_its_version() {
    for version in [3, 4] {
        let frames = [
            ("TIT2", support::text_body("Old Song")),
            ("TPE2", support::text_body("The Album Artist")),
        ];
        let frames: Vec<(&str, &[u8])> = frames
            .iter()
            .map(|(id, body)| (*id, body.as_slice()))
            .collect();
        let after = write(
            &support::mp3_with_id3(version, &frames, 64),
            Some("Song"),
            None,
        );
        assert_eq!(after[3], version, "v2.{version}");
        assert_eq!(count(&after, b"The Album Artist"), 1, "v2.{version}");
    }
}

#[test]
fn several_artists_and_keys_in_small_letters_of_a_flac_give_way_to_the_one_name() {
    let entries: [&[u8]; 5] = [
        b"title=Old Song",
        b"Artist=Old Band",
        b"ARTIST=Another Old Band",
        b"ALBUMARTIST=The Album Artist",
        b"ARTISTSORT=Band, Old",
    ];
    let before = support::flac_with_blocks(&[(4, &support::vorbis_comments(b"vendor", &entries))]);
    let after = write(&before, Some("Song"), Some("Some Band"));
    assert_eq!(names(&after), some("Song", "Some Band"));
    for gone in [&b"Old Song"[..], b"=Old Band", b"Another Old Band"] {
        assert_eq!(count(&after, gone), 0);
    }
    assert_eq!(count(&after, b"The Album Artist"), 1);
    assert_eq!(count(&after, b"Band, Old"), 1);
    // The title alone leaves both artists where they are.
    let title_only = write(&before, Some("Song"), None);
    assert_eq!(count(&title_only, b"=Old Band"), 1);
    assert_eq!(count(&title_only, b"Another Old Band"), 1);
}

#[test]
fn nothing_given_or_a_blank_name_is_nothing_to_write_and_changes_nothing() {
    for (name, bytes) in formats() {
        let before = named(bytes);
        for (title, artist) in [
            (None, None),
            (Some(""), Some("Some Band")),
            (Some("Song"), Some("  ")),
            (Some(" \n"), None),
        ] {
            let (result, after) = try_write(&before, title, artist);
            assert_eq!(result, Err(TagsError::NothingToWrite), "{name}");
            assert_eq!(after, before, "{name}");
        }
    }
}

#[test]
fn a_format_that_is_not_written_is_unsupported_and_unchanged() {
    let mut wave = b"RIFF\x24\0\0\0WAVEfmt ".to_vec();
    wave.resize(64, 0);
    let (result, after) = try_write(&wave, Some("Song"), None);
    assert!(
        matches!(result, Err(TagsError::Unsupported(_))),
        "{result:?}"
    );
    assert_eq!(after, wave);
}

#[test]
fn writing_the_same_names_again_changes_no_byte() {
    for (name, bytes) in formats() {
        let once = write(&named(bytes), Some("Song"), Some("Some Band"));
        assert_eq!(
            write(&once, Some("Song"), Some("Some Band")),
            once,
            "{name}"
        );
    }
}

/// Seen in one of 1,281 real MP3s (2026-12-09): a second tag behind the first. The core reads both,
/// and the second one's names win, so a write into the first would not be read back.
#[test]
fn an_mp3_with_a_second_tag_behind_the_first_is_refused_and_unchanged() {
    let first = support::mp3_with_id3(4, &[("TIT2", &support::text_body("Old Song"))], 64);
    let first_tag = &first[..first.len() - support::mp3().len()];
    let second = support::mp3_with_id3(4, &[("TIT2", &support::text_body("Older Song"))], 64);
    let before = [first_tag, &second].concat();
    assert_eq!(names(&before).0.as_deref(), Some("Older Song"));
    let (result, after) = try_write(&before, Some("Song"), None);
    assert!(
        matches!(result, Err(TagsError::Unsupported(_))),
        "{result:?}"
    );
    assert_eq!(after, before);
}

/// SPEC-names 12: a field with several values gets the one. The read hands the cleaning the
/// first value only, so the clean-up of "Foo - Topic" leaves "Foo" alone in the file.
#[test]
fn a_clean_up_of_the_first_of_two_artists_leaves_the_one_cleaned_name() {
    let entries: [&[u8]; 2] = [b"ARTIST=Foo - Topic", b"ARTIST=Bar"];
    let before = support::flac_with_blocks(&[(4, &support::vorbis_comments(b"vendor", &entries))]);
    assert_eq!(names(&before).1.as_deref(), Some("Foo - Topic"));
    let after = write(&before, None, Some("Foo"));
    assert_eq!(names(&after).1.as_deref(), Some("Foo"));
    assert_eq!(count(&after, b"Bar"), 0);
}
