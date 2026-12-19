//! `read_song_details_from` and `read_cover_from` on generated files of every format: the bar's
//! fields, the chosen cover and its size, the file's facts (SPEC-tags-bar).

mod support;

use std::io::Cursor;

use lofty::config::WriteOptions;
use lofty::file::FileType;
use lofty::picture::{MimeType, Picture, PictureType};
use lofty::prelude::*;
use lofty::tag::{ItemKey, Tag};
use tiggidy_core::tags::{
    Codec, CoverInfo, SongDetails, TagsError, read_cover_from, read_song_details_from,
};

fn read(bytes: Vec<u8>) -> Result<SongDetails, TagsError> {
    read_song_details_from(&mut Cursor::new(bytes))
}

/// Writes a generic tag of the file's primary type into the file.
fn tagged(bytes: Vec<u8>, file_type: FileType, fill: impl FnOnce(&mut Tag)) -> Vec<u8> {
    let mut cursor = Cursor::new(bytes);
    let mut tag = Tag::new(file_type.primary_tag_type());
    fill(&mut tag);
    tag.save_to(&mut cursor, WriteOptions::default())
        .expect("lofty writes the tag");
    cursor.into_inner()
}

/// The start of a PNG: signature and an `IHDR` chunk with the given size (no image data; lofty
/// reads only the header).
fn png(width: u32, height: u32) -> Vec<u8> {
    let mut bytes = vec![0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A];
    bytes.extend_from_slice(&13_u32.to_be_bytes());
    bytes.extend_from_slice(b"IHDR");
    bytes.extend_from_slice(&width.to_be_bytes());
    bytes.extend_from_slice(&height.to_be_bytes());
    bytes.extend_from_slice(&[8, 2, 0, 0, 0, 0, 0, 0, 0]);
    bytes
}

/// The start of a JPEG: `SOI`, an `APP0` segment, a baseline `SOF0` with the given size, `EOI`.
fn jpeg(width: u16, height: u16) -> Vec<u8> {
    let mut bytes = vec![0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10];
    bytes.extend_from_slice(b"JFIF\0");
    bytes.extend_from_slice(&[1, 1, 0, 0, 1, 0, 1, 0, 0]);
    bytes.extend_from_slice(&[0xFF, 0xC0, 0x00, 0x11, 8]);
    bytes.extend_from_slice(&height.to_be_bytes());
    bytes.extend_from_slice(&width.to_be_bytes());
    bytes.extend_from_slice(&[3, 1, 0x22, 0, 2, 0x11, 1, 3, 0x11, 1, 0xFF, 0xD9]);
    bytes
}

fn picture(kind: PictureType, mime: MimeType, data: Vec<u8>) -> Picture {
    Picture::unchecked(data)
        .pic_type(kind)
        .mime_type(mime)
        .build()
}

struct Case {
    name: &'static str,
    build: fn() -> Vec<u8>,
    file_type: FileType,
    codec: Codec,
}

const CASES: [Case; 6] = [
    Case {
        name: "mp3",
        build: support::mp3,
        file_type: FileType::Mpeg,
        codec: Codec::Mp3,
    },
    Case {
        name: "flac",
        build: support::flac,
        file_type: FileType::Flac,
        codec: Codec::Flac,
    },
    Case {
        name: "ogg",
        build: support::ogg_vorbis,
        file_type: FileType::Vorbis,
        codec: Codec::Vorbis,
    },
    Case {
        name: "opus",
        build: support::opus,
        file_type: FileType::Opus,
        codec: Codec::Opus,
    },
    Case {
        name: "mp4",
        build: support::mp4,
        file_type: FileType::Mp4,
        codec: Codec::Aac,
    },
    Case {
        name: "aac",
        build: support::aac,
        file_type: FileType::Aac,
        codec: Codec::Aac,
    },
];

#[test]
fn the_bar_fields_of_every_format() {
    for case in CASES {
        let bytes = tagged((case.build)(), case.file_type, |tag| {
            tag.set_title("Title".to_owned());
            tag.insert_text(ItemKey::AlbumArtist, "Various".to_owned());
            tag.insert_text(ItemKey::RecordingDate, "2019-05-03".to_owned());
            tag.set_track(7);
            tag.set_genre("Hardstyle".to_owned());
            tag.insert_text(ItemKey::Mood, "Energetic".to_owned());
            // ID3v2 and MP4 keep only the integer BPM, Vorbis comments only the other one; a tag
            // drops the key its format has no field for.
            tag.insert_text(ItemKey::IntegerBpm, "150".to_owned());
            tag.insert_text(ItemKey::Bpm, "150".to_owned());
        });
        let details = read(bytes).unwrap_or_else(|e| panic!("{}: {e}", case.name));
        assert_eq!(
            details.tags.title.as_deref(),
            Some("Title"),
            "{}",
            case.name
        );
        assert_eq!(
            details.album_artist.as_deref(),
            Some("Various"),
            "{}",
            case.name
        );
        assert_eq!(
            details.tags.album_artist.as_deref(),
            Some("Various"),
            "{}",
            case.name
        );
        assert_eq!(details.year, Some(2019), "{}", case.name);
        assert_eq!(details.track_number, Some(7), "{}", case.name);
        assert_eq!(details.genre.as_deref(), Some("Hardstyle"), "{}", case.name);
        assert_eq!(details.mood.as_deref(), Some("Energetic"), "{}", case.name);
        assert_eq!(details.bpm, Some(150), "{}", case.name);
    }
}

#[test]
fn untagged_files_have_no_bar_fields_but_their_facts() {
    for case in CASES {
        let details = read((case.build)()).unwrap_or_else(|e| panic!("{}: {e}", case.name));
        assert_eq!(details.album_artist, None, "{}", case.name);
        assert_eq!(details.year, None, "{}", case.name);
        assert_eq!(details.track_number, None, "{}", case.name);
        assert_eq!(details.genre, None, "{}", case.name);
        assert_eq!(details.mood, None, "{}", case.name);
        assert_eq!(details.bpm, None, "{}", case.name);
        assert_eq!(details.cover, None, "{}", case.name);
        assert_eq!(details.file.codec, case.codec, "{}", case.name);
        assert!(details.file.sample_rate_hz.is_some(), "{}", case.name);
        assert!(details.file.channels.is_some(), "{}", case.name);
    }
}

#[test]
fn the_mp3_builder_reports_its_bitrate_and_rate() {
    let details = read(support::mp3()).expect("readable");
    assert_eq!(details.file.audio_bitrate_kbps, Some(128));
    assert_eq!(details.file.sample_rate_hz, Some(44_100));
    assert_eq!(details.file.channels, Some(2));
}

#[test]
fn the_cover_and_its_size_in_every_format() {
    for case in CASES {
        let bytes = tagged((case.build)(), case.file_type, |tag| {
            tag.push_picture(picture(
                PictureType::CoverFront,
                MimeType::Png,
                png(1200, 1200),
            ));
        });
        let details = read(bytes.clone()).unwrap_or_else(|e| panic!("{}: {e}", case.name));
        assert_eq!(
            details.cover,
            Some(CoverInfo {
                width: Some(1200),
                height: Some(1200),
                mime: Some("image/png".to_owned()),
            }),
            "{}",
            case.name
        );
        let data = read_cover_from(&mut Cursor::new(bytes)).expect("readable");
        assert_eq!(data, Some(png(1200, 1200)), "{}", case.name);
    }
}

#[test]
fn a_jpeg_cover_is_measured() {
    let bytes = tagged(support::flac(), FileType::Flac, |tag| {
        tag.push_picture(picture(
            PictureType::CoverFront,
            MimeType::Jpeg,
            jpeg(1000, 990),
        ));
    });
    let cover = read(bytes).expect("readable").cover.expect("a cover");
    assert_eq!((cover.width, cover.height), (Some(1000), Some(990)));
    assert_eq!(cover.mime.as_deref(), Some("image/jpeg"));
}

#[test]
fn a_cover_is_measured_only_when_both_sides_are_known() {
    for (width, height, expected) in [
        (0, 5, (None, None)),
        (5, 0, (None, None)),
        (0, 0, (None, None)),
        (1, 1, (Some(1), Some(1))),
        (1, 7, (Some(1), Some(7))),
    ] {
        let bytes = tagged(support::flac(), FileType::Flac, |tag| {
            tag.push_picture(picture(
                PictureType::CoverFront,
                MimeType::Png,
                png(width, height),
            ));
        });
        let cover = read(bytes).expect("readable").cover.expect("a cover");
        assert_eq!((cover.width, cover.height), expected, "{width}x{height}");
        assert_eq!(cover.mime.as_deref(), Some("image/png"));
    }
}

#[test]
fn the_front_cover_wins_over_an_earlier_picture() {
    let bytes = tagged(support::flac(), FileType::Flac, |tag| {
        tag.push_picture(picture(PictureType::Artist, MimeType::Png, png(300, 300)));
        tag.push_picture(picture(
            PictureType::CoverFront,
            MimeType::Png,
            png(1400, 1400),
        ));
    });
    let cover = read(bytes).expect("readable").cover.expect("a cover");
    assert_eq!(cover.width, Some(1400));
}

#[test]
fn without_a_front_cover_the_first_picture_counts() {
    let bytes = tagged(support::flac(), FileType::Flac, |tag| {
        tag.push_picture(picture(PictureType::Other, MimeType::Png, png(640, 640)));
    });
    let cover = read(bytes).expect("readable").cover.expect("a cover");
    assert_eq!(cover.width, Some(640));
}

#[test]
fn the_year_field_wins_and_a_decimal_bpm_is_rounded() {
    let bytes = tagged(support::flac(), FileType::Flac, |tag| {
        tag.insert_text(ItemKey::Year, "2001".to_owned());
        tag.insert_text(ItemKey::RecordingDate, "1999-01-01".to_owned());
        tag.insert_text(ItemKey::Bpm, "127.6".to_owned());
    });
    let details = read(bytes).expect("readable");
    assert_eq!(details.year, Some(2001));
    assert_eq!(details.bpm, Some(128));
}

#[test]
fn a_release_date_is_the_last_resort_for_the_year() {
    let bytes = tagged(support::flac(), FileType::Flac, |tag| {
        tag.insert_text(ItemKey::ReleaseDate, "2020-02-02".to_owned());
    });
    assert_eq!(read(bytes).expect("readable").year, Some(2020));
}

#[test]
fn broken_files_are_unreadable() {
    assert!(matches!(read(Vec::new()), Err(TagsError::Unreadable(_))));
    assert!(matches!(
        read_cover_from(&mut Cursor::new(Vec::new())),
        Err(TagsError::Unreadable(_))
    ));
}
