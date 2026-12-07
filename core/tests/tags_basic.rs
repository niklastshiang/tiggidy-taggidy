//! Writing the basic tags (SPEC-identify rule 6 and its `tags` delta, task tags-14): only empty
//! fields are filled, in every format, and nothing else of the file changes.

mod support;

use std::io::Cursor;

use lofty::config::ParseOptions;
use lofty::flac::FlacFile;
use lofty::mp4::{AtomIdent, Mp4File};
use lofty::mpeg::MpegFile;
use lofty::prelude::*;
use tiggidy_core::tags::{BasicTags, SongDetails, read_song_details_from, write_basic_tags_to};

fn all() -> BasicTags {
    BasicTags {
        title: Some("Bohemian Rhapsody".to_owned()),
        artist: Some("Queen".to_owned()),
        album: Some("A Night at the Opera".to_owned()),
        year: Some(1975),
        track_number: Some(11),
    }
}

fn write(bytes: Vec<u8>, tags: &BasicTags) -> Vec<u8> {
    let mut cursor = Cursor::new(bytes);
    write_basic_tags_to(&mut cursor, tags).expect("writes");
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
    }
}

fn v23_with(frames: &[(&str, &[u8])]) -> Vec<u8> {
    support::mp3_with_id3(3, frames, 64)
}

#[test]
fn every_format_gets_the_five_fields() {
    let enc = support::text_body("encoder");
    let builders: [(&str, Vec<u8>); 8] = [
        ("mp3 without a tag", support::mp3()),
        ("mp3 with ID3v2.3", v23_with(&[("TENC", &enc)])),
        ("flac", support::flac()),
        ("ogg vorbis", support::ogg_vorbis()),
        ("opus", support::opus()),
        ("speex", support::speex()),
        ("m4a", support::mp4()),
        ("aac", support::aac()),
    ];
    for (name, bytes) in builders {
        let written = write(bytes, &all());
        assert_eq!(basic(&details(&written)), all(), "{name}");
    }
}

#[test]
fn an_id3v23_tag_stays_v23_and_keeps_its_frames() {
    let enc = support::text_body("encoder");
    let written = write(v23_with(&[("TENC", &enc)]), &all());
    assert_eq!(&written[..4], b"ID3\x03");
    let file = MpegFile::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let tag = file.id3v2().expect("a tag");
    assert!(
        tag.get_text(&lofty::id3::v2::FrameId::Valid("TENC".into()))
            .is_some()
    );
}

#[test]
fn a_filled_field_keeps_its_value() {
    let title = support::text_body("Mine");
    let year = support::text_body("1980");
    let mp3 = v23_with(&[("TIT2", &title), ("TYER", &year)]);
    let flac = support::flac_with_blocks(&[(
        4,
        &support::vorbis_comments(b"v", &[b"TITLE=Mine", b"DATE=1980"]),
    )]);
    let mp4 = support::mp4_with_ilst(Some(&[
        support::ilst_item(*b"\xa9nam", &[support::data_box(0, 1, b"Mine")]),
        support::ilst_item(*b"\xa9day", &[support::data_box(0, 1, b"1980")]),
    ]));
    for (name, bytes) in [("mp3", mp3), ("flac", flac), ("m4a", mp4)] {
        let written = basic(&details(&write(bytes, &all())));
        assert_eq!(written.title.as_deref(), Some("Mine"), "{name}");
        assert_eq!(written.year, Some(1980), "{name}");
        assert_eq!(
            written.album.as_deref(),
            Some("A Night at the Opera"),
            "{name}"
        );
    }
}

#[test]
fn a_blank_field_is_filled() {
    let flac = support::flac_with_blocks(&[(4, &support::vorbis_comments(b"v", &[b"TITLE= "]))]);
    let written = details(&write(flac, &all()));
    assert_eq!(written.tags.title.as_deref(), Some("Bohemian Rhapsody"));
}

/// The track number's own text after the write, for an MP3 and a FLAC that had `before`.
fn track_texts(before: &str) -> [(&'static str, Option<String>); 2] {
    // As it stands in the file: lofty otherwise splits "7/12" into a number and a total.
    let options = ParseOptions::new().implicit_conversions(false);
    let mp3 = write(v23_with(&[("TRCK", &support::text_body(before))]), &all());
    let mp3 = MpegFile::read_from(&mut Cursor::new(mp3), options).expect("reads");
    let comment = format!("TRACKNUMBER={before}");
    let comments = support::vorbis_comments(b"v", &[comment.as_bytes()]);
    let flac = write(support::flac_with_blocks(&[(4, &comments)]), &all());
    let flac = FlacFile::read_from(&mut Cursor::new(flac), options).expect("reads");
    [
        (
            "mp3",
            mp3.id3v2()
                .and_then(|tag| tag.get_text(&lofty::id3::v2::FrameId::Valid("TRCK".into())))
                .map(str::to_owned),
        ),
        (
            "flac",
            flac.vorbis_comments()
                .and_then(|tag| tag.get("TRACKNUMBER"))
                .map(str::to_owned),
        ),
    ]
}

#[test]
fn a_track_number_that_is_there_keeps_its_value() {
    // "A1" is a record's side and track: no number, but not empty either.
    for before in ["7", "7/12", "A1"] {
        for (name, after) in track_texts(before) {
            assert_eq!(after.as_deref(), Some(before), "{name}");
        }
    }
}

#[test]
fn a_track_number_of_zero_or_blank_is_filled() {
    for before in ["0", "00", " "] {
        for (name, after) in track_texts(before) {
            assert_eq!(after.as_deref(), Some("11"), "{name}, {before:?}");
        }
    }
    // An MP3 keeps the total that stands in the same field.
    let [(_, mp3), _] = track_texts("0/12");
    assert_eq!(mp3.as_deref(), Some("11/12"));
}

#[test]
fn the_vorbis_keys_are_the_usual_ones() {
    let written = write(support::flac(), &all());
    let file = FlacFile::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let tag = file.vorbis_comments().expect("comments");
    for (key, value) in [
        ("TITLE", "Bohemian Rhapsody"),
        ("ARTIST", "Queen"),
        ("ALBUM", "A Night at the Opera"),
        ("DATE", "1975"),
        ("TRACKNUMBER", "11"),
    ] {
        assert_eq!(tag.get(key), Some(value), "{key}");
    }
}

#[test]
fn a_vorbis_year_field_counts_as_a_year() {
    let flac = support::flac_with_blocks(&[(4, &support::vorbis_comments(b"v", &[b"YEAR=1980"]))]);
    let written = write(flac, &all());
    let file = FlacFile::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let tag = file.vorbis_comments().expect("comments");
    assert_eq!(tag.get("DATE"), None);
    assert_eq!(tag.get("YEAR"), Some("1980"));
}

#[test]
fn an_mp4_track_total_stays_when_the_number_is_filled() {
    let mp4 = support::mp4_with_ilst(Some(&[support::ilst_item(
        *b"trkn",
        &[support::data_box(0, 0, &[0, 0, 0, 0, 0, 12, 0, 0])],
    )]));
    let written = write(mp4, &all());
    let file = Mp4File::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let ilst = file.ilst().expect("ilst");
    assert_eq!(ilst.track(), Some(11));
    assert_eq!(ilst.track_total(), Some(12));
    assert_eq!(
        ilst.get(&AtomIdent::Fourcc(*b"\xa9nam"))
            .map(|atom| atom.data().count()),
        Some(1)
    );
}

#[test]
fn other_fields_stay() {
    let flac = support::flac_with_blocks(&[(
        4,
        &support::vorbis_comments(b"v", &[b"FOO=bar", b"COMMENT=keep"]),
    )]);
    let written = write(flac, &all());
    let file = FlacFile::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let tag = file.vorbis_comments().expect("comments");
    assert_eq!(tag.get("FOO"), Some("bar"));
    assert_eq!(tag.get("COMMENT"), Some("keep"));
}

#[test]
fn only_the_given_fields_are_written() {
    let only_year = BasicTags {
        year: Some(1975),
        ..BasicTags::default()
    };
    let written = basic(&details(&write(support::flac(), &only_year)));
    assert_eq!(written, only_year);
}

#[test]
fn nothing_to_write_leaves_the_file_as_it_is() {
    for bytes in [support::mp3(), support::flac(), support::mp4()] {
        assert_eq!(write(bytes.clone(), &BasicTags::default()), bytes);
    }
}

#[test]
fn a_file_that_is_not_a_song_is_an_error() {
    let mut cursor = Cursor::new(b"not a song at all".to_vec());
    assert!(write_basic_tags_to(&mut cursor, &all()).is_err());
}
