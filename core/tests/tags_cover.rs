//! Writing a song's cover (SPEC-cover rule 7, its `tags` delta, task tags-15): the chosen picture
//! is replaced or a front cover added, every other picture stays, JPEG and PNG only.

mod support;

use std::io::Cursor;

use lofty::config::WriteOptions;
use lofty::file::FileType;
use lofty::picture::{MimeType, Picture, PictureType};
use lofty::prelude::*;
use lofty::tag::Tag;
use tiggidy_core::tags::{
    TagsError, read_cover_from, read_cover_to_replace_from, read_song_details_from, write_cover_to,
};

/// The start of a PNG: signature and an `IHDR` chunk with the given size.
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

fn picture(kind: PictureType, data: Vec<u8>) -> Picture {
    Picture::unchecked(data)
        .pic_type(kind)
        .mime_type(MimeType::Png)
        .build()
}

/// The file with the given pictures written by lofty into its primary tag.
fn with_pictures(bytes: Vec<u8>, file_type: FileType, pictures: Vec<Picture>) -> Vec<u8> {
    let mut cursor = Cursor::new(bytes);
    let mut tag = Tag::new(file_type.primary_tag_type());
    for picture in pictures {
        tag.push_picture(picture);
    }
    tag.save_to(&mut cursor, WriteOptions::default())
        .expect("lofty writes the tag");
    cursor.into_inner()
}

fn write(bytes: Vec<u8>, cover: &[u8]) -> Vec<u8> {
    let mut cursor = Cursor::new(bytes);
    write_cover_to(&mut cursor, cover.to_vec()).expect("writes");
    cursor.into_inner()
}

/// Every picture of the file, in order: type, description, bytes.
fn pictures(bytes: &[u8]) -> Vec<(PictureType, Option<String>, Vec<u8>)> {
    let file = lofty::probe::Probe::new(Cursor::new(bytes.to_vec()))
        .guess_file_type()
        .expect("guesses")
        .read()
        .expect("reads");
    file.tags()
        .iter()
        .flat_map(Tag::pictures)
        .map(|picture| {
            (
                picture.pic_type(),
                picture.description().map(str::to_owned),
                picture.data().to_vec(),
            )
        })
        .collect()
}

fn cover(bytes: &[u8]) -> Option<Vec<u8>> {
    read_cover_from(&mut Cursor::new(bytes.to_vec())).expect("reads")
}

/// A format whose pictures have types, with its builder.
type Typed = (&'static str, fn() -> Vec<u8>, FileType);

const TYPED: [Typed; 4] = [
    ("mp3", support::mp3, FileType::Mpeg),
    ("flac", support::flac, FileType::Flac),
    ("ogg vorbis", support::ogg_vorbis, FileType::Vorbis),
    ("opus", support::opus, FileType::Opus),
];

#[test]
fn every_format_gets_a_front_cover_when_it_has_none() {
    let enc = support::text_body("encoder");
    let builders: [(&str, Vec<u8>); 8] = [
        ("mp3 without a tag", support::mp3()),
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
    ];
    for (name, bytes) in builders {
        let written = write(bytes, &jpeg(1200, 1200));
        assert_eq!(cover(&written), Some(jpeg(1200, 1200)), "{name}");
        let details = read_song_details_from(&mut Cursor::new(written)).expect("reads");
        let info = details.cover.expect("a cover");
        assert_eq!(info.mime.as_deref(), Some("image/jpeg"), "{name}");
        assert_eq!(info.width, Some(1200), "{name}");
    }
}

#[test]
fn the_front_cover_is_replaced_and_the_others_stay() {
    for (name, build, file_type) in TYPED {
        let bytes = with_pictures(
            build(),
            file_type,
            vec![
                picture(PictureType::Artist, png(300, 300)),
                picture(PictureType::CoverFront, png(500, 500)),
                picture(PictureType::CoverBack, png(400, 400)),
            ],
        );
        let written = write(bytes, &jpeg(1200, 1200));
        let after = pictures(&written);
        assert_eq!(after.len(), 3, "{name}");
        assert!(
            after.contains(&(PictureType::Artist, None, png(300, 300))),
            "{name}"
        );
        assert!(
            after.contains(&(PictureType::CoverBack, None, png(400, 400))),
            "{name}"
        );
        assert!(
            after.contains(&(PictureType::CoverFront, None, jpeg(1200, 1200))),
            "{name}"
        );
        assert_eq!(cover(&written), Some(jpeg(1200, 1200)), "{name}");
    }
}

#[test]
fn without_a_front_cover_an_untyped_first_picture_is_replaced() {
    for (name, build, file_type) in TYPED {
        let bytes = with_pictures(
            build(),
            file_type,
            vec![
                picture(PictureType::Other, png(300, 300)),
                picture(PictureType::CoverBack, png(400, 400)),
            ],
        );
        let written = write(bytes, &png(1000, 1000));
        let after = pictures(&written);
        assert_eq!(after.len(), 2, "{name}");
        assert!(
            after.contains(&(PictureType::Other, None, png(1000, 1000))),
            "{name}"
        );
        assert!(
            after.contains(&(PictureType::CoverBack, None, png(400, 400))),
            "{name}"
        );
        assert_eq!(cover(&written), Some(png(1000, 1000)), "{name}");
    }
}

#[test]
fn a_typed_picture_that_is_not_the_front_stays_and_a_front_is_added() {
    for (name, build, file_type) in TYPED {
        let bytes = with_pictures(
            build(),
            file_type,
            vec![picture(PictureType::CoverBack, png(400, 400))],
        );
        let written = write(bytes, &jpeg(800, 800));
        let after = pictures(&written);
        assert_eq!(after.len(), 2, "{name}");
        assert!(
            after.contains(&(PictureType::CoverBack, None, png(400, 400))),
            "{name}"
        );
        assert_eq!(cover(&written), Some(jpeg(800, 800)), "{name}");
    }
}

#[test]
fn the_replaced_picture_keeps_its_description() {
    for (name, build, file_type) in TYPED {
        let mut front = picture(PictureType::CoverFront, png(500, 500));
        front.set_description(Some("scan".to_owned()));
        let bytes = with_pictures(build(), file_type, vec![front]);
        let after = pictures(&write(bytes, &jpeg(1200, 1200)));
        assert_eq!(
            after,
            vec![(
                PictureType::CoverFront,
                Some("scan".to_owned()),
                jpeg(1200, 1200)
            )],
            "{name}"
        );
    }
}

#[test]
fn an_mp4_replaces_its_first_picture_and_keeps_the_second() {
    let bytes = with_pictures(
        support::mp4(),
        FileType::Mp4,
        vec![
            picture(PictureType::Other, png(300, 300)),
            picture(PictureType::Other, png(400, 400)),
        ],
    );
    let written = write(bytes, &jpeg(1200, 1200));
    let data: Vec<Vec<u8>> = pictures(&written).into_iter().map(|(_, _, d)| d).collect();
    assert_eq!(data, vec![jpeg(1200, 1200), png(400, 400)]);
}

#[test]
fn an_id3v23_tag_stays_v23_and_keeps_its_frames() {
    let enc = support::text_body("encoder");
    let written = write(
        support::mp3_with_id3(3, &[("TENC", &enc)], 64),
        &jpeg(1200, 1200),
    );
    assert_eq!(&written[..4], b"ID3\x03");
    let file = lofty::mpeg::MpegFile::read_from(
        &mut Cursor::new(written.clone()),
        lofty::config::ParseOptions::new(),
    )
    .expect("reads");
    let tag = file.id3v2().expect("a tag");
    assert!(
        tag.get_text(&lofty::id3::v2::FrameId::Valid("TENC".into()))
            .is_some()
    );
    assert_eq!(cover(&written), Some(jpeg(1200, 1200)));
}

#[test]
fn a_picture_that_is_neither_jpeg_nor_png_is_not_written() {
    let gif = b"GIF89a\x01\x00\x01\x00\x00\x00\x00;".to_vec();
    for bytes in [support::mp3(), support::flac(), support::mp4()] {
        let mut cursor = Cursor::new(bytes.clone());
        assert!(matches!(
            write_cover_to(&mut cursor, gif.clone()),
            Err(TagsError::Unsupported(_))
        ));
        assert_eq!(cursor.into_inner(), bytes);
    }
}

#[test]
fn a_file_that_is_not_a_song_is_an_error() {
    let mut cursor = Cursor::new(b"not a song at all".to_vec());
    assert!(write_cover_to(&mut cursor, jpeg(10, 10)).is_err());
}

/// Review of release 3, finding 5: a back cover alone was taken for the song's cover and, made
/// smaller, written as its front cover.
#[test]
fn the_cover_to_replace_is_the_one_the_write_replaces() {
    let to_replace =
        |bytes: &[u8]| read_cover_to_replace_from(&mut Cursor::new(bytes.to_vec())).expect("reads");
    for (name, build, file_type) in TYPED {
        let with = |kinds: &[(PictureType, u32)]| {
            let pictures = kinds
                .iter()
                .map(|(kind, side)| picture(*kind, png(*side, *side)));
            with_pictures(build(), file_type, pictures.collect())
        };
        let back = with(&[(PictureType::CoverBack, 700)]);
        assert_eq!(to_replace(&back), None, "{name}: a back cover alone");
        assert_eq!(
            cover(&back),
            Some(png(700, 700)),
            "{name}: the bar reads it"
        );
        let both = with(&[
            (PictureType::CoverBack, 700),
            (PictureType::CoverFront, 800),
        ]);
        assert_eq!(
            to_replace(&both),
            Some(png(800, 800)),
            "{name}: a front cover"
        );
        let untyped = with(&[(PictureType::Other, 900)]);
        assert_eq!(
            to_replace(&untyped),
            Some(png(900, 900)),
            "{name}: an untyped one"
        );
        assert_eq!(to_replace(&build()), None, "{name}: none");
    }
    let m4a = with_pictures(
        support::mp4(),
        FileType::Mp4,
        vec![picture(PictureType::Other, png(600, 600))],
    );
    assert_eq!(to_replace(&m4a), Some(png(600, 600)));
}
