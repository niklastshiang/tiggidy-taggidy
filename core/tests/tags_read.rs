//! `read_tags_from` on generated files of every format: basic tags, duration, lyrics, errors.

mod support;

use std::io::Cursor;

use lofty::TextEncoding;
use lofty::config::WriteOptions;
use lofty::file::FileType;
use lofty::id3::v2::{
    BinaryFrame, Frame, FrameId, Id3v2Tag, SyncTextContentType, SynchronizedTextFrame,
    TimestampFormat,
};
use lofty::prelude::*;
use lofty::tag::{ItemKey, Tag, TagType};
use tiggidy_core::tags::lrc::instrumental_lrc;
use tiggidy_core::tags::{SongTags, TagsError, TimedLine, read_tags_from};

const LRC: &str = "[00:01.00]one\n[00:02.50]two\n";

fn timed(ms: u32, text: &str) -> TimedLine {
    TimedLine {
        start_ms: Some(ms),
        text: text.to_owned(),
    }
}

fn lrc_lines() -> Vec<TimedLine> {
    vec![timed(1000, "one"), timed(2500, "two")]
}

fn read(bytes: Vec<u8>) -> Result<SongTags, TagsError> {
    read_tags_from(&mut Cursor::new(bytes))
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

fn sylt(format: TimestampFormat) -> Frame<'static> {
    let frame = SynchronizedTextFrame::new(
        TextEncoding::UTF8,
        *b"und",
        format,
        SyncTextContentType::Lyrics,
        None,
        vec![(1000, "one".to_owned()), (2500, "two".to_owned())],
    );
    let data = frame.as_bytes(WriteOptions::default()).expect("encodes");
    Frame::Binary(BinaryFrame::new(
        FrameId::Valid(std::borrow::Cow::Borrowed("SYLT")),
        data,
    ))
}

fn mp3_with_sylt(format: TimestampFormat, uslt: Option<&str>) -> Vec<u8> {
    let mut generic = Tag::new(TagType::Id3v2);
    if let Some(text) = uslt {
        generic.insert_text(ItemKey::UnsyncLyrics, text.to_owned());
    }
    let mut id3 = Id3v2Tag::from(generic);
    id3.insert(sylt(format));
    let mut cursor = Cursor::new(support::mp3());
    id3.save_to(&mut cursor, WriteOptions::default())
        .expect("writes");
    cursor.into_inner()
}

struct Case {
    name: &'static str,
    build: fn() -> Vec<u8>,
    file_type: FileType,
    slack_ms: u64,
}

const CASES: [Case; 6] = [
    Case {
        name: "mp3",
        build: support::mp3,
        file_type: FileType::Mpeg,
        slack_ms: 150,
    },
    Case {
        name: "flac",
        build: support::flac,
        file_type: FileType::Flac,
        slack_ms: 50,
    },
    Case {
        name: "ogg",
        build: support::ogg_vorbis,
        file_type: FileType::Vorbis,
        slack_ms: 50,
    },
    Case {
        name: "opus",
        build: support::opus,
        file_type: FileType::Opus,
        slack_ms: 50,
    },
    Case {
        name: "mp4",
        build: support::mp4,
        file_type: FileType::Mp4,
        slack_ms: 50,
    },
    Case {
        name: "aac",
        build: support::aac,
        file_type: FileType::Aac,
        slack_ms: 150,
    },
];

#[test]
fn basic_tags_and_duration_of_every_format() {
    for case in CASES {
        let bytes = tagged((case.build)(), case.file_type, |tag| {
            tag.set_title("Title".to_owned());
            tag.set_artist("Artist".to_owned());
            tag.set_album("Album".to_owned());
        });
        let tags = read(bytes).unwrap_or_else(|e| panic!("{}: {e}", case.name));
        assert_eq!(tags.title.as_deref(), Some("Title"), "{}", case.name);
        assert_eq!(tags.artist.as_deref(), Some("Artist"), "{}", case.name);
        assert_eq!(tags.album.as_deref(), Some("Album"), "{}", case.name);
        let intended = support::SECONDS * 1000;
        assert!(
            tags.duration_ms.abs_diff(intended) <= case.slack_ms,
            "{}: {} ms",
            case.name,
            tags.duration_ms
        );
        assert!(
            tags.lyrics.synced.is_none() && tags.lyrics.plain.is_none(),
            "{}",
            case.name
        );
    }
}

#[test]
fn untagged_files_have_nothing() {
    for case in CASES {
        let tags = read((case.build)()).unwrap_or_else(|e| panic!("{}: {e}", case.name));
        assert_eq!(tags.title, None, "{}", case.name);
        assert_eq!(tags.artist, None, "{}", case.name);
        assert_eq!(tags.album, None, "{}", case.name);
        assert!(tags.duration_ms > 0, "{}", case.name);
        assert!(!tags.lyrics.instrumental, "{}", case.name);
        assert_eq!(tags.lyrics.synced, None, "{}", case.name);
        assert_eq!(tags.lyrics.plain, None, "{}", case.name);
    }
}

#[test]
fn falls_back_to_a_tag_that_is_not_primary() {
    // An MP3 with only an ID3v1 tag has no ID3v2 (the primary tag), yet the title is there.
    let mut bytes = support::mp3();
    let mut v1 = Tag::new(TagType::Id3v1);
    v1.set_title("Old Title".to_owned());
    let mut cursor = Cursor::new(std::mem::take(&mut bytes));
    v1.save_to(&mut cursor, WriteOptions::default())
        .expect("writes");
    let tags = read(cursor.into_inner()).expect("readable");
    assert_eq!(tags.title.as_deref(), Some("Old Title"));
}

#[test]
fn broken_files_are_unreadable() {
    let noise: Vec<u8> = (0..4096_u32)
        .map(|i| (i.wrapping_mul(2_654_435_761) >> 13).to_le_bytes()[0])
        .collect();
    assert!(matches!(read(noise), Err(TagsError::Unreadable(_))));
    assert!(matches!(read(Vec::new()), Err(TagsError::Unreadable(_))));
    let mp3 = support::mp3();
    assert!(matches!(
        read(mp3[..6].to_vec()),
        Err(TagsError::Unreadable(_))
    ));
    let truncated = tagged(support::mp3(), FileType::Mpeg, |t| {
        t.set_title("T".to_owned());
    });
    // Cut inside the ID3v2 header: declared size is longer than the data.
    let cut = truncated[..14].to_vec();
    assert!(matches!(read(cut), Err(TagsError::Unreadable(_))));
}

#[test]
fn sylt_in_milliseconds_is_synced() {
    let tags = read(mp3_with_sylt(TimestampFormat::MS, None)).expect("readable");
    assert_eq!(tags.lyrics.synced, Some(lrc_lines()));
    assert_eq!(tags.lyrics.plain, None);
}

#[test]
fn sylt_in_mpeg_frames_is_not_synced() {
    let tags = read(mp3_with_sylt(TimestampFormat::MPEG, None)).expect("readable");
    assert_eq!(tags.lyrics.synced, None);
}

#[test]
fn sylt_wins_over_uslt_plain_and_plain_is_kept() {
    let tags = read(mp3_with_sylt(TimestampFormat::MS, Some("just words"))).expect("readable");
    assert_eq!(tags.lyrics.synced, Some(lrc_lines()));
    assert_eq!(tags.lyrics.plain.as_deref(), Some("just words"));
}

#[test]
fn sylt_wins_over_uslt_lrc() {
    let other = "[00:09.00]other\n";
    let tags = read(mp3_with_sylt(TimestampFormat::MS, Some(other))).expect("readable");
    assert_eq!(tags.lyrics.synced, Some(lrc_lines()));
}

#[test]
fn mpeg_frame_sylt_falls_back_to_uslt_lrc() {
    let tags = read(mp3_with_sylt(TimestampFormat::MPEG, Some(LRC))).expect("readable");
    assert_eq!(tags.lyrics.synced, Some(lrc_lines()));
}

#[test]
fn lrc_text_is_synced_and_plain_text_is_plain() {
    let cases = [
        (
            "mp3",
            support::mp3 as fn() -> Vec<u8>,
            FileType::Mpeg,
            ItemKey::UnsyncLyrics,
        ),
        ("aac", support::aac, FileType::Aac, ItemKey::UnsyncLyrics),
        ("flac", support::flac, FileType::Flac, ItemKey::Lyrics),
        (
            "ogg",
            support::ogg_vorbis,
            FileType::Vorbis,
            ItemKey::Lyrics,
        ),
        ("opus", support::opus, FileType::Opus, ItemKey::Lyrics),
        ("mp4", support::mp4, FileType::Mp4, ItemKey::Lyrics),
    ];
    for (name, build, file_type, key) in cases {
        let bytes = tagged(build(), file_type, |t| {
            t.insert_text(key, LRC.to_owned());
        });
        let tags = read(bytes).unwrap_or_else(|e| panic!("{name}: {e}"));
        assert_eq!(tags.lyrics.synced, Some(lrc_lines()), "{name}");
        assert!(!tags.lyrics.instrumental, "{name}");

        let bytes = tagged(build(), file_type, |t| {
            t.insert_text(key, "la la la".to_owned());
        });
        let tags = read(bytes).unwrap_or_else(|e| panic!("{name}: {e}"));
        assert_eq!(tags.lyrics.synced, None, "{name}");
        assert_eq!(tags.lyrics.plain.as_deref(), Some("la la la"), "{name}");
    }
}

#[test]
fn the_instrumental_line_marks_an_instrumental() {
    let cases = [
        (
            support::mp3 as fn() -> Vec<u8>,
            FileType::Mpeg,
            ItemKey::UnsyncLyrics,
        ),
        (support::flac, FileType::Flac, ItemKey::Lyrics),
        (support::mp4, FileType::Mp4, ItemKey::Lyrics),
    ];
    for (build, file_type, key) in cases {
        let bytes = tagged(build(), file_type, |t| {
            t.insert_text(key, instrumental_lrc());
        });
        let tags = read(bytes).expect("readable");
        assert!(tags.lyrics.instrumental);
        assert!(tags.lyrics.synced.is_some());
    }
}

/// A raw `USLT` body: Latin-1, English, the description, the text.
fn uslt_body(description: &str, text: &str) -> Vec<u8> {
    let mut body = vec![0];
    body.extend_from_slice(b"eng");
    body.extend_from_slice(description.as_bytes());
    body.push(0);
    body.extend_from_slice(text.as_bytes());
    body
}

#[test]
fn a_file_with_only_a_blank_uslt_frame_has_no_plain_lyrics() {
    let blank = uslt_body("a", "  ");
    let bytes = support::mp3_with_id3(4, &[("USLT", &blank)], 32);
    let tags = read(bytes).expect("readable");
    assert_eq!(tags.lyrics.plain, None);
    assert_eq!(tags.lyrics.synced, None);
}

// ---- an MP3 whose lyrics field has more lines than its `SYLT` (SPEC-untimed-lines 3) --------

fn untimed(text: &str) -> TimedLine {
    TimedLine {
        start_ms: None,
        text: text.to_owned(),
    }
}

/// An MP3 with a `SYLT` of `times` and a `USLT` of `text`.
fn mp3_with_both(times: &[(u32, &str)], text: &str) -> Vec<u8> {
    let frame = SynchronizedTextFrame::new(
        TextEncoding::UTF8,
        *b"und",
        TimestampFormat::MS,
        SyncTextContentType::Lyrics,
        None,
        times.iter().map(|(ms, t)| (*ms, (*t).to_owned())).collect(),
    );
    let data = frame.as_bytes(WriteOptions::default()).expect("encodes");
    let mut generic = Tag::new(TagType::Id3v2);
    generic.insert_text(ItemKey::UnsyncLyrics, text.to_owned());
    let mut id3 = Id3v2Tag::from(generic);
    id3.insert(Frame::Binary(BinaryFrame::new(
        FrameId::Valid(std::borrow::Cow::Borrowed("SYLT")),
        data,
    )));
    let mut cursor = Cursor::new(support::mp3());
    id3.save_to(&mut cursor, WriteOptions::default())
        .expect("writes");
    cursor.into_inner()
}

fn synced(bytes: Vec<u8>) -> Vec<TimedLine> {
    read(bytes).expect("reads").lyrics.synced.expect("synced")
}

#[test]
fn an_mp3_whose_field_has_the_sylts_timed_lines_reads_the_fields_other_lines_too() {
    let times = [(1000, "one"), (2500, "two")];
    for (place, text, lines) in [
        (
            "first",
            "12\n[00:01.00]one\n[00:02.50]two\n",
            vec![untimed("12"), timed(1000, "one"), timed(2500, "two")],
        ),
        (
            "middle",
            "[00:01.00]one\n12\n[00:02.50]two\n",
            vec![timed(1000, "one"), untimed("12"), timed(2500, "two")],
        ),
        (
            "last",
            "[00:01.00]one\n[00:02.50]two\n12\n",
            vec![timed(1000, "one"), timed(2500, "two"), untimed("12")],
        ),
        (
            "two in a row",
            "[00:01.00]one\n12\nひらがな\n[00:02.50]two\n",
            vec![
                timed(1000, "one"),
                untimed("12"),
                untimed("ひらがな"),
                timed(2500, "two"),
            ],
        ),
    ] {
        assert_eq!(synced(mp3_with_both(&times, text)), lines, "{place}");
    }
}

#[test]
fn the_times_stay_the_sylts_which_has_milliseconds() {
    // LRC text has hundredths: the same lines read from the field alone would start at 1000 and 2500.
    let bytes = mp3_with_both(
        &[(2509, "two"), (1004, "one")],
        "[00:01.00]one\n12\n[00:02.50]two\n",
    );
    assert_eq!(
        synced(bytes),
        vec![timed(1004, "one"), untimed("12"), timed(2509, "two")]
    );
}

#[test]
fn an_mp3_whose_field_has_other_timed_lines_is_read_from_its_sylt_as_before() {
    let times = [(1000, "one"), (2500, "two")];
    for text in [
        "[00:01.00]one\n12\n[00:02.50]zwei\n",
        "[00:01.00]one\n12\n",
        "[00:01.00]one\n12\n[00:02.50]two\n[00:03.00]three\n",
        "[00:01.10]one\n12\n[00:02.50]two\n",
    ] {
        assert_eq!(synced(mp3_with_both(&times, text)), lrc_lines(), "{text}");
    }
}
