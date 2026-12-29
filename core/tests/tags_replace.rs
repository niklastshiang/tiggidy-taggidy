//! Writing the album, year and track number in place of the ones a song has (SPEC-suggestions 8,
//! task identify-17): the three fields, in every format, each where it stands, and nothing else of
//! the file changes.

mod support;

use std::io::Cursor;

use lofty::config::ParseOptions;
use lofty::flac::FlacFile;
use lofty::mp4::Mp4File;
use lofty::prelude::*;

use tiggidy_core::tags::{
    BasicTags, SongDetails, TagsError, read_song_details_from, replace_basic_tags_to,
    write_basic_tags_to,
};

fn old() -> BasicTags {
    BasicTags {
        title: Some("Song".to_owned()),
        artist: Some("Band".to_owned()),
        album: Some("Old Album".to_owned()),
        year: Some(1999),
        track_number: Some(7),
        album_artist: None,
        disc_number: None,
    }
}

fn new() -> BasicTags {
    BasicTags {
        title: None,
        artist: None,
        album: Some("New Album".to_owned()),
        year: Some(2005),
        track_number: Some(2),
        album_artist: None,
        disc_number: None,
    }
}

fn replace(bytes: Vec<u8>, tags: &BasicTags) -> Result<Vec<u8>, TagsError> {
    let mut cursor = Cursor::new(bytes);
    replace_basic_tags_to(&mut cursor, tags)?;
    Ok(cursor.into_inner())
}

fn filled(bytes: Vec<u8>) -> Vec<u8> {
    let mut cursor = Cursor::new(bytes);
    write_basic_tags_to(&mut cursor, &old()).expect("fills");
    cursor.into_inner()
}

fn details(bytes: &[u8]) -> SongDetails {
    read_song_details_from(&mut Cursor::new(bytes.to_vec())).expect("reads")
}

fn basic(details: &SongDetails) -> BasicTags {
    BasicTags {
        title: details.tags.title.clone(),
        artist: details.tags.artist.clone(),
        album: details.tags.album.clone(),
        year: details.year,
        track_number: details.track_number,
        album_artist: None,
        disc_number: None,
    }
}

fn formats() -> [(&'static str, Vec<u8>); 8] {
    let enc = support::text_body("encoder");
    [
        (
            "mp3 with ID3v2.3",
            support::mp3_with_id3(3, &[("TENC", &enc)], 64),
        ),
        (
            "mp3 with ID3v2.4",
            support::mp3_with_id3(4, &[("TENC", &enc)], 64),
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
fn every_format_gets_the_three_fields_in_place_of_its_own() {
    for (name, bytes) in formats() {
        let before = filled(bytes);
        assert_eq!(basic(&details(&before)), old(), "{name} as filled");
        let written = replace(before, &new()).expect(name);
        assert_eq!(
            basic(&details(&written)),
            BasicTags {
                title: old().title,
                artist: old().artist,
                ..new()
            },
            "{name}"
        );
    }
}

#[test]
fn only_the_given_fields_are_replaced() {
    for (name, bytes) in formats() {
        let year = BasicTags {
            year: Some(2005),
            ..BasicTags::default()
        };
        let written = replace(filled(bytes), &year).expect(name);
        assert_eq!(
            basic(&details(&written)),
            BasicTags {
                year: Some(2005),
                ..old()
            },
            "{name}"
        );
    }
}

#[test]
fn a_track_total_stays_when_the_number_is_replaced() {
    let mp3 = support::mp3_with_id3(3, &[("TRCK", &support::text_body("7/12"))], 64);
    let written = replace(mp3, &new()).expect("writes");
    assert_eq!(details(&written).track_number, Some(2));
    let text = String::from_utf8_lossy(&written).into_owned();
    let flat: String = text.chars().filter(|c| *c != '\0').collect();
    assert!(flat.contains("2/12"), "the total of the track number stays");
}

#[test]
fn a_vorbis_field_is_replaced_under_the_key_it_has_in_whatever_case() {
    let comments = support::vorbis_comments(
        b"v",
        &[
            b"album=Old Album",
            b"YEAR=1999",
            b"tracknumber=7/9",
            b"GENRE=Rock",
        ],
    );
    let flac = support::flac_with_blocks(&[(4, &comments)]);
    let written = replace(flac, &new()).expect("writes");
    let read = details(&written);
    assert_eq!(read.tags.album.as_deref(), Some("New Album"));
    assert_eq!(read.year, Some(2005));
    assert_eq!(read.track_number, Some(2));
    assert_eq!(read.genre.as_deref(), Some("Rock"));
}

#[test]
fn a_file_with_two_values_of_a_field_is_left_alone() {
    // Several values would become one: the guard of the tags refuses what loses a field.
    let comments = support::vorbis_comments(b"v", &[b"ALBUM=One", b"ALBUM=Two", b"DATE=1999"]);
    let flac = support::flac_with_blocks(&[(4, &comments)]);
    assert!(matches!(
        replace(flac, &new()),
        Err(TagsError::Unsupported(_))
    ));
}

#[test]
fn the_title_and_the_artist_are_not_replaced_here() {
    let names = BasicTags {
        title: Some("Other".to_owned()),
        ..new()
    };
    let before = filled(support::flac());
    assert!(matches!(
        replace(before, &names),
        Err(TagsError::Unsupported(_))
    ));
}

#[test]
fn nothing_given_leaves_the_file_as_it_is() {
    let before = filled(support::flac());
    assert_eq!(
        replace(before.clone(), &BasicTags::default()).expect("ok"),
        before
    );
}

#[test]
fn a_field_the_file_has_not_is_filled() {
    let written = replace(support::flac(), &new()).expect("writes");
    assert_eq!(
        basic(&details(&written)),
        BasicTags {
            title: None,
            artist: None,
            ..new()
        }
    );
}

fn year_only() -> BasicTags {
    BasicTags {
        year: Some(2005),
        ..BasicTags::default()
    }
}

fn track_only() -> BasicTags {
    BasicTags {
        track_number: Some(2),
        ..BasicTags::default()
    }
}

#[test]
fn an_mp4_track_total_stays_when_the_number_is_replaced() {
    let mp4 = support::mp4_with_ilst(Some(&[support::ilst_item(
        *b"trkn",
        &[support::data_box(0, 0, &[0, 0, 0, 7, 0, 9, 0, 0])],
    )]));
    let written = replace(mp4, &track_only()).expect("writes");
    let file = Mp4File::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let ilst = file.ilst().expect("ilst");
    assert_eq!(ilst.track(), Some(2));
    assert_eq!(ilst.track_total(), Some(9));
}

#[test]
fn a_vorbis_track_with_a_total_keeps_its_total() {
    let comments = support::vorbis_comments(b"v", &[b"TRACKNUMBER=7/9"]);
    let flac = support::flac_with_blocks(&[(4, &comments)]);
    let written = replace(flac, &track_only()).expect("writes");
    let text = String::from_utf8_lossy(&written).into_owned();
    assert!(text.contains("TRACKNUMBER=2/9"), "2 of 9");
    assert!(!text.contains("7/9"));
}

#[test]
fn an_id3v24_year_with_a_full_date_is_replaced_by_the_year() {
    let date = support::text_body("1999-05-17T10:20");
    let mp3 = support::mp3_with_id3(4, &[("TDRC", &date)], 64);
    let written = replace(mp3, &year_only()).expect("writes");
    assert_eq!(details(&written).year, Some(2005));
    let flat: String = String::from_utf8_lossy(&written)
        .chars()
        .filter(|c| *c != '\0')
        .collect();
    assert!(!flat.contains("1999"), "the old date is gone");
}

#[test]
fn an_id3v23_year_with_its_day_and_time_is_replaced_whole() {
    let mp3 = support::mp3_with_id3(
        3,
        &[
            ("TYER", &support::text_body("1999")),
            ("TDAT", &support::text_body("1705")),
            ("TIME", &support::text_body("1020")),
        ],
        64,
    );
    let written = replace(mp3, &year_only()).expect("writes");
    assert_eq!(details(&written).year, Some(2005));
}

#[test]
fn a_file_with_two_album_or_track_frames_is_left_alone() {
    for frames in [
        vec![
            ("TALB", support::text_body("One")),
            ("TALB", support::text_body("Two")),
        ],
        vec![
            ("TRCK", support::text_body("7")),
            ("TRCK", support::text_body("8")),
        ],
    ] {
        let refs: Vec<(&str, &[u8])> = frames.iter().map(|(i, b)| (*i, b.as_slice())).collect();
        let mp3 = support::mp3_with_id3(4, &refs, 64);
        assert!(matches!(
            replace(mp3, &new()),
            Err(TagsError::Unsupported(_))
        ));
    }
}

/// As built (identify-17 review; owner not asked): a year is replaced by the bare year in the
/// formats that keep a date, as for ID3v2.4 above. The day and month of the old date go with it.
#[test]
fn a_vorbis_date_with_a_full_date_is_replaced_by_the_bare_year() {
    let comments = support::vorbis_comments(b"v", &[b"DATE=2011-05-17"]);
    let flac = support::flac_with_blocks(&[(4, &comments)]);
    let written = replace(flac, &year_only()).expect("writes");
    assert_eq!(details(&written).year, Some(2005));
    let file = FlacFile::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let comments = file.vorbis_comments().expect("comments");
    assert_eq!(
        comments.get("DATE"),
        Some("2005"),
        "the bare year, no month or day"
    );
}

#[test]
fn an_mp4_date_with_a_full_date_is_replaced_by_the_bare_year() {
    let day = support::ilst_item(*b"\xa9day", &[support::data_box(0, 1, b"2011-05-17")]);
    let written = replace(support::mp4_with_ilst(Some(&[day])), &year_only()).expect("writes");
    assert_eq!(details(&written).year, Some(2005));
    let text = String::from_utf8_lossy(&written).into_owned();
    assert!(!text.contains("2011-05-17"), "the old date is gone");
    assert!(
        text.contains("2005") && !text.contains("2005-"),
        "the bare year, no month or day"
    );
}
