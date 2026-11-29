//! `write_synced_lyrics_to` on generated files: round trip, replacement, untouched frames and audio,
//! `ID3v2` version, text encodings and files it must refuse.

mod support;

use std::borrow::Cow;
use std::io::Cursor;

use lofty::TextEncoding;
use lofty::config::{ParseOptions, WriteOptions};
use lofty::id3::v2::{
    BinaryFrame, Frame, FrameId, Id3v2Tag, Id3v2Version, SyncTextContentType,
    SynchronizedTextFrame, TextInformationFrame, TimestampFormat, UnsynchronizedTextFrame,
};
use lofty::mpeg::MpegFile;
use lofty::prelude::*;
use tiggidy_core::tags::{TagsError, TimedLine, read_tags_from, write_synced_lyrics_to};

fn timed(ms: u32, text: &str) -> TimedLine {
    TimedLine {
        start_ms: Some(ms),
        text: text.to_owned(),
    }
}

fn untimed(text: &str) -> TimedLine {
    TimedLine {
        start_ms: None,
        text: text.to_owned(),
    }
}

fn two_lines() -> Vec<TimedLine> {
    vec![timed(1000, "one"), timed(2500, "two")]
}

fn write(bytes: Vec<u8>, lines: &[TimedLine]) -> (Result<(), TagsError>, Vec<u8>) {
    let mut cursor = Cursor::new(bytes);
    let result = write_synced_lyrics_to(&mut cursor, lines);
    (result, cursor.into_inner())
}

fn written(bytes: Vec<u8>, lines: &[TimedLine]) -> Vec<u8> {
    let (result, bytes) = write(bytes, lines);
    result.expect("writes");
    bytes
}

fn synced(bytes: Vec<u8>) -> Option<Vec<TimedLine>> {
    read_tags_from(&mut Cursor::new(bytes))
        .expect("reads")
        .lyrics
        .synced
}

fn id3v2(bytes: &[u8]) -> Id3v2Tag {
    MpegFile::read_from(&mut Cursor::new(bytes), ParseOptions::new())
        .expect("an MP3")
        .id3v2()
        .cloned()
        .expect("has an ID3v2 tag")
}

fn sylt_frames(bytes: &[u8]) -> Vec<SynchronizedTextFrame<'static>> {
    id3v2(bytes)
        .iter()
        .filter_map(|frame| match frame {
            Frame::Binary(binary) if binary.id().as_str() == "SYLT" => {
                Some(SynchronizedTextFrame::parse(&binary.data, binary.flags()).expect("parses"))
            }
            _ => None,
        })
        .collect()
}

fn sylt_binary(language: [u8; 3], text: &str) -> Frame<'static> {
    let frame = SynchronizedTextFrame::new(
        TextEncoding::UTF8,
        language,
        TimestampFormat::MS,
        SyncTextContentType::Lyrics,
        None,
        vec![(7, text.to_owned())],
    );
    Frame::Binary(BinaryFrame::new(
        FrameId::Valid(Cow::Borrowed("SYLT")),
        frame.as_bytes(WriteOptions::default()).expect("encodes"),
    ))
}

fn text(id: &'static str, value: &str) -> Frame<'static> {
    Frame::Text(TextInformationFrame::new(
        FrameId::Valid(Cow::Borrowed(id)),
        TextEncoding::UTF16,
        value.to_owned(),
    ))
}

/// An MP3 whose `ID3v2` tag has the frames, in v2.3 or v2.4.
fn tagged(frames: Vec<Frame<'static>>, v23: bool) -> Vec<u8> {
    let mut tag = Id3v2Tag::new();
    for frame in frames {
        tag.insert(frame);
    }
    let mut cursor = Cursor::new(support::mp3());
    tag.save_to(&mut cursor, WriteOptions::new().use_id3v23(v23))
        .expect("lofty writes the tag");
    cursor.into_inner()
}

/// The bytes after the `ID3v2` tag (header size is syncsafe, header is 10 bytes).
fn audio(bytes: &[u8]) -> &[u8] {
    if &bytes[..3] != b"ID3" {
        return bytes;
    }
    let size = bytes[6..10]
        .iter()
        .fold(0_usize, |acc, &b| (acc << 7) | usize::from(b));
    &bytes[10 + size..]
}

#[test]
fn round_trip_into_an_untagged_mp3() {
    let bytes = written(support::mp3(), &two_lines());
    let duration = read_tags_from(&mut Cursor::new(bytes.clone()))
        .expect("reads")
        .duration_ms;
    assert!(
        duration.abs_diff(support::SECONDS * 1000) < 100,
        "{duration}"
    );
    assert_eq!(synced(bytes), Some(two_lines()));
}

#[test]
fn untagged_file_gets_id3v24_and_a_utf8_und_ms_lyrics_frame() {
    let bytes = written(support::mp3(), &two_lines());
    assert_eq!(bytes[3], 4);
    let frames = sylt_frames(&bytes);
    assert_eq!(frames.len(), 1);
    let frame = &frames[0];
    assert_eq!(frame.encoding, TextEncoding::UTF8);
    assert_eq!(&frame.language, b"und");
    assert_eq!(frame.timestamp_format, TimestampFormat::MS);
    assert_eq!(frame.content_type, SyncTextContentType::Lyrics);
    assert_eq!(frame.description.as_deref().unwrap_or(""), "");
}

#[test]
fn writing_again_replaces_the_frame() {
    let first = written(support::mp3(), &two_lines());
    let again = vec![timed(10, "new"), timed(20, "lines"), timed(30, "here")];
    let bytes = written(first, &again);
    assert_eq!(sylt_frames(&bytes).len(), 1);
    assert_eq!(synced(bytes), Some(again));
}

#[test]
fn other_frames_stay_and_a_sylt_in_another_language_too() {
    let uslt = Frame::UnsynchronizedText(UnsynchronizedTextFrame::new(
        TextEncoding::UTF8,
        *b"eng",
        String::new(),
        "plain words".to_owned(),
    ));
    let before = tagged(
        vec![
            text("TIT2", "Title"),
            text("TPE1", "Artist"),
            uslt,
            sylt_binary(*b"eng", "english"),
        ],
        false,
    );
    let frames_before: Vec<_> = id3v2(&before).iter().cloned().collect();
    let after = written(before, &two_lines());
    let frames_after: Vec<_> = id3v2(&after).iter().cloned().collect();
    assert_eq!(frames_after.len(), frames_before.len() + 1);
    for frame in &frames_before {
        assert!(frames_after.contains(frame), "lost {frame:?}");
    }
    let languages: Vec<_> = sylt_frames(&after).iter().map(|f| f.language).collect();
    assert_eq!(languages.len(), 2);
    assert!(languages.contains(b"eng") && languages.contains(b"und"));
}

#[test]
fn only_the_sylt_with_the_same_language_is_replaced() {
    let before = tagged(
        vec![sylt_binary(*b"und", "old"), sylt_binary(*b"eng", "english")],
        false,
    );
    let after = written(before, &two_lines());
    let frames = sylt_frames(&after);
    assert_eq!(frames.len(), 2);
    let english = frames.iter().find(|f| &f.language == b"eng").expect("eng");
    assert_eq!(english.content, vec![(7, "english".to_owned())]);
    let ours = frames.iter().find(|f| &f.language == b"und").expect("und");
    assert_eq!(
        ours.content,
        vec![(1000, "one".to_owned()), (2500, "two".to_owned())]
    );
}

#[test]
fn the_audio_bytes_stay_the_same() {
    let plain = written(support::mp3(), &two_lines());
    assert_eq!(audio(&plain), support::mp3().as_slice());

    let before = tagged(vec![text("TIT2", "Title")], false);
    let original_audio = audio(&before).to_vec();
    assert_eq!(original_audio, support::mp3());
    let after = written(before, &two_lines());
    assert_eq!(audio(&after), original_audio.as_slice());
}

#[test]
fn a_v23_file_stays_v23_and_its_sylt_reads_back() {
    let before = tagged(vec![text("TIT2", "Title")], true);
    assert_eq!(before[3], 3);
    let after = written(before, &two_lines());
    assert_eq!(after[3], 3);
    assert_eq!(id3v2(&after).original_version(), Id3v2Version::V3);
    assert_eq!(sylt_frames(&after)[0].encoding, TextEncoding::UTF16);
    assert_eq!(synced(after), Some(two_lines()));
}

#[test]
fn a_v24_file_stays_v24() {
    let after = written(tagged(vec![text("TIT2", "Title")], false), &two_lines());
    assert_eq!(after[3], 4);
}

#[test]
fn lines_without_a_time_are_left_out() {
    let lines = vec![
        untimed("skipped"),
        timed(5, "kept"),
        untimed("also skipped"),
    ];
    assert_eq!(
        synced(written(support::mp3(), &lines)),
        Some(vec![timed(5, "kept")])
    );
}

#[test]
fn lines_are_stored_in_time_order() {
    let lines = vec![timed(30, "c"), timed(10, "a"), timed(20, "b")];
    assert_eq!(
        synced(written(support::mp3(), &lines)),
        Some(vec![timed(10, "a"), timed(20, "b"), timed(30, "c")])
    );
}

#[test]
fn no_timed_line_is_nothing_to_write_and_changes_nothing() {
    for lines in [vec![], vec![untimed("x")]] {
        let (result, bytes) = write(support::mp3(), &lines);
        assert_eq!(result, Err(TagsError::NothingToWrite));
        assert_eq!(bytes, support::mp3());
    }
}

#[test]
fn other_formats_are_unsupported_and_unchanged() {
    for build in [
        support::flac,
        support::ogg_vorbis,
        support::opus,
        support::mp4,
        support::aac,
    ] {
        let (result, bytes) = write(build(), &two_lines());
        assert!(
            matches!(result, Err(TagsError::Unsupported(_))),
            "{result:?}"
        );
        assert_eq!(bytes, build());
    }
}

#[test]
fn random_bytes_are_an_error_and_unchanged() {
    let junk: Vec<u8> = (0..2000_u32).map(|i| (i * 7919 % 251) as u8).collect();
    let (result, bytes) = write(junk.clone(), &two_lines());
    assert!(result.is_err(), "{result:?}");
    assert_eq!(bytes, junk);
}

#[test]
fn an_empty_file_is_an_error() {
    let (result, bytes) = write(Vec::new(), &two_lines());
    assert!(result.is_err());
    assert_eq!(bytes.len(), 0);
}

#[test]
fn unicode_survives_in_v24_and_v23() {
    let lines = vec![timed(1, "Zwölf Boxkämpfer ♪"), timed(2, "日本語 🦆")];
    let v24 = written(support::mp3(), &lines);
    assert_eq!(synced(v24), Some(lines.clone()));
    let v23 = written(tagged(vec![text("TIT2", "T")], true), &lines);
    assert_eq!(v23[3], 3);
    assert_eq!(synced(v23), Some(lines));
}

#[test]
fn a_tag_with_an_unparsable_sylt_keeps_it() {
    let broken = Frame::Binary(BinaryFrame::new(
        FrameId::Valid(Cow::Borrowed("SYLT")),
        vec![0_u8, 1],
    ));
    let after = written(tagged(vec![broken.clone()], false), &two_lines());
    let frames: Vec<_> = id3v2(&after).into_iter().collect();
    assert!(frames.contains(&broken));
    assert_eq!(synced(after), Some(two_lines()));
}
