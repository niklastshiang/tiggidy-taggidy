//! `write_synced_lyrics_to` on generated files: the LRC text in the lyrics field of every format,
//! `SYLT` for MP3, round trip, replacement, kept fields and audio, `ID3v2` version, text encodings
//! and files it must refuse.

mod support;

use std::borrow::Cow;
use std::io::Cursor;

use lofty::TextEncoding;
use lofty::aac::AacFile;
use lofty::config::{ParseOptions, ParsingMode, WriteOptions};
use lofty::id3::v2::{
    BinaryFrame, Frame, FrameId, Id3v2Tag, Id3v2Version, SyncTextContentType,
    SynchronizedTextFrame, TextInformationFrame, TimestampFormat, UnsynchronizedTextFrame,
};
use lofty::mpeg::MpegFile;
use lofty::picture::{MimeType, Picture, PictureType};
use lofty::prelude::*;
use lofty::probe::Probe;
use lofty::tag::{Tag, TagType};
use proptest::prelude::*;
use tiggidy_core::tags::lrc::format_lrc;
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
            Frame::Binary(binary) if binary.id().as_str() == "SYLT" => Some(
                SynchronizedTextFrame::parse(&binary.data, ParsingMode::Strict, binary.flags())
                    .expect("parses"),
            ),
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
    let uslt = uslt_frames(&bytes);
    assert_eq!(uslt.len(), 1);
    assert_eq!(uslt[0].encoding, TextEncoding::UTF8);
    assert_eq!(&uslt[0].language, b"und");
    assert_eq!(uslt[0].description, "");
    assert_eq!(uslt[0].content, LRC);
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
    assert_eq!(uslt_frames(&bytes).len(), 1);
    assert_eq!(uslt_frames(&bytes)[0].content, format_lrc(&again));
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
    // The SYLT and the USLT this module writes are the two new frames (changed from `+ 1`).
    assert_eq!(frames_after.len(), frames_before.len() + 2);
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
    assert_eq!(uslt_frames(&after)[0].encoding, TextEncoding::UTF16);
    assert_eq!(synced(after), Some(two_lines()));
}

#[test]
fn a_v24_file_stays_v24() {
    let after = written(tagged(vec![text("TIT2", "Title")], false), &two_lines());
    assert_eq!(after[3], 4);
}

#[test]
fn the_sylt_keeps_the_timed_lines_only_in_both_versions() {
    // A frame of times has no place for a line without one (SPEC-untimed-lines 2).
    let lines = vec![
        untimed("12"),
        timed(20, "b"),
        untimed("34"),
        untimed("56"),
        timed(10, "a"),
        untimed("78"),
    ];
    for v23 in [true, false] {
        let bytes = written(tagged(vec![text("TIT2", "Title")], v23), &lines);
        let frames = sylt_frames(&bytes);
        assert_eq!(frames.len(), 1, "v2.3: {v23}");
        assert_eq!(
            frames[0].content,
            vec![(10, "a".to_owned()), (20, "b".to_owned())],
            "v2.3: {v23}"
        );
        assert_eq!(
            lyrics_values(&CASES[0], &bytes),
            vec![format_lrc(&lines)],
            "v2.3: {v23}"
        );
    }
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
    for case in CASES {
        for lines in [vec![], vec![untimed("x")]] {
            let (result, bytes) = write((case.build)(), &lines);
            assert_eq!(result, Err(TagsError::NothingToWrite), "{}", case.name);
            assert_eq!(bytes, (case.build)(), "{}", case.name);
        }
    }
}

#[test]
fn a_format_lofty_cannot_write_here_is_unsupported_and_unchanged() {
    // Replaces `other_formats_are_unsupported_and_unchanged`, which asserted that FLAC, Ogg
    // Vorbis, Opus, MP4 and AAC were refused. They are written now (SPEC-tags decision 4, commit
    // b0587bf); a WAVE file is one that still is refused.
    let mut wave = b"RIFF\x24\0\0\0WAVEfmt ".to_vec();
    wave.resize(64, 0);
    let (result, bytes) = write(wave.clone(), &two_lines());
    assert!(
        matches!(&result, Err(TagsError::Unsupported(what)) if what.contains("Wav")),
        "{result:?}"
    );
    assert_eq!(bytes, wave);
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

// ---- the LRC text in the lyrics field, in every format -------------------------------------

/// `two_lines()` as LRC text.
const LRC: &str = "[00:01.00]one\n[00:02.50]two\n";

const OLD_WORDS: &str = "old words";

/// A format under test: its builder, the tag type its lyrics live in and how many bytes at the
/// end of the untagged file are audio that no tag rewrite may touch (the whole file when the tag
/// goes in front of it).
struct Case {
    name: &'static str,
    build: fn() -> Vec<u8>,
    tag: TagType,
    audio_tail: fn(&[u8]) -> usize,
}

const CASES: [Case; 6] = [
    Case {
        name: "mp3",
        build: support::mp3,
        tag: TagType::Id3v2,
        audio_tail: <[u8]>::len,
    },
    Case {
        name: "aac",
        build: support::aac,
        tag: TagType::Id3v2,
        audio_tail: <[u8]>::len,
    },
    // fLaC, the 4-byte block header and the 34-byte STREAMINFO come first, then the frame.
    Case {
        name: "flac",
        build: support::flac,
        tag: TagType::VorbisComments,
        audio_tail: |bytes| bytes.len() - 42,
    },
    // The audio packet is the last 8 (Vorbis) or 3 (Opus) bytes; the pages around it are renumbered.
    Case {
        name: "ogg",
        build: support::ogg_vorbis,
        tag: TagType::VorbisComments,
        audio_tail: |_| 8,
    },
    Case {
        name: "opus",
        build: support::opus,
        tag: TagType::VorbisComments,
        audio_tail: |_| 3,
    },
    // The `mdat` box (8 bytes header, 16 bytes of data) is last.
    Case {
        name: "m4a",
        build: support::mp4,
        tag: TagType::Mp4Ilst,
        audio_tail: |_| 24,
    },
];

fn cover() -> Picture {
    Picture::unchecked(vec![0x89, b'P', b'N', b'G', 1, 2, 3])
        .pic_type(PictureType::CoverFront)
        .mime_type(MimeType::Png)
        .build()
}

/// The untagged file of `case` with title, artist, a cover and old lyrics. For `ID3v2` the old
/// lyrics are a `USLT` in `und` and one in `eng`.
fn seeded(case: &Case) -> Vec<u8> {
    let mut cursor = Cursor::new((case.build)());
    let options = WriteOptions::new();
    if case.tag == TagType::Id3v2 {
        let uslt = |language, content: &str| {
            Frame::UnsynchronizedText(UnsynchronizedTextFrame::new(
                TextEncoding::UTF8,
                language,
                String::new(),
                content.to_owned(),
            ))
        };
        let mut tag = Id3v2Tag::new();
        tag.insert(text("TIT2", "Title"));
        tag.insert(text("TPE1", "Artist"));
        tag.insert(uslt(*b"und", OLD_WORDS));
        tag.insert(uslt(*b"eng", "english words"));
        tag.insert_picture(cover());
        tag.save_to(&mut cursor, options).expect("writes");
    } else {
        let mut tag = Tag::new(case.tag);
        tag.insert_text(ItemKey::TrackTitle, "Title".to_owned());
        tag.insert_text(ItemKey::TrackArtist, "Artist".to_owned());
        tag.insert_text(ItemKey::Lyrics, OLD_WORDS.to_owned());
        tag.push_picture(cover());
        tag.save_to(&mut cursor, options).expect("writes");
    }
    cursor.into_inner()
}

fn generic_tag(bytes: &[u8]) -> Tag {
    Probe::new(Cursor::new(bytes))
        .guess_file_type()
        .expect("probes")
        .read()
        .expect("reads")
        .primary_tag()
        .cloned()
        .expect("has a tag")
}

fn uslt_frames(bytes: &[u8]) -> Vec<UnsynchronizedTextFrame<'static>> {
    let tag = MpegFile::read_from(&mut Cursor::new(bytes), ParseOptions::new())
        .ok()
        .and_then(|mpeg| mpeg.id3v2().cloned())
        .unwrap_or_else(|| id3v2_of_aac(bytes));
    tag.iter()
        .filter_map(|frame| match frame {
            Frame::UnsynchronizedText(uslt) => Some(uslt.clone()),
            _ => None,
        })
        .collect()
}

fn id3v2_of_aac(bytes: &[u8]) -> Id3v2Tag {
    AacFile::read_from(&mut Cursor::new(bytes), ParseOptions::new())
        .expect("an AAC file")
        .id3v2()
        .cloned()
        .expect("has an ID3v2 tag")
}

/// The values of the lyrics field this module owns: the `und` `USLT` without a description for
/// `ID3v2`, every `LYRICS` / `©lyr` value otherwise.
fn lyrics_values(case: &Case, bytes: &[u8]) -> Vec<String> {
    if case.tag == TagType::Id3v2 {
        let tag = if case.name == "aac" {
            id3v2_of_aac(bytes)
        } else {
            id3v2(bytes)
        };
        tag.iter()
            .filter_map(|frame| match frame {
                Frame::UnsynchronizedText(u)
                    if &u.language == b"und" && u.description.is_empty() =>
                {
                    Some(u.content.to_string())
                }
                _ => None,
            })
            .collect()
    } else {
        generic_tag(bytes)
            .get_strings(ItemKey::Lyrics)
            .map(str::to_owned)
            .collect()
    }
}

fn duration(bytes: &[u8]) -> u64 {
    read_tags_from(&mut Cursor::new(bytes))
        .expect("reads")
        .duration_ms
}

#[test]
fn every_format_round_trips_the_lines_and_keeps_its_audio_and_duration() {
    for case in &CASES {
        let before = (case.build)();
        let tail = before[before.len() - (case.audio_tail)(&before)..].to_vec();
        let bytes = written((case.build)(), &two_lines());
        assert_eq!(synced(bytes.clone()), Some(two_lines()), "{}", case.name);
        assert!(bytes.ends_with(&tail), "{}: audio changed", case.name);
        // The duration of an AAC stream is estimated from the file size, tag included.
        assert!(
            duration(&bytes).abs_diff(duration(&before)) < 100,
            "{}",
            case.name
        );
    }
}

#[test]
fn every_format_holds_the_lrc_text_in_its_lyrics_field() {
    for case in &CASES {
        let bytes = written((case.build)(), &two_lines());
        assert_eq!(
            lyrics_values(case, &bytes),
            vec![LRC.to_owned()],
            "{}",
            case.name
        );
        assert_eq!(LRC, format_lrc(&two_lines()));
    }
}

/// Lyrics with a line without a time first, in the middle, last and two in a row.
fn with_untimed_lines() -> [(&'static str, Vec<TimedLine>); 4] {
    let (a, b) = (timed(1000, "one"), timed(2500, "two"));
    [
        ("first", vec![untimed("12"), a.clone(), b.clone()]),
        ("middle", vec![a.clone(), untimed("12"), b.clone()]),
        ("last", vec![a.clone(), b.clone(), untimed("12")]),
        (
            "two in a row",
            vec![a, untimed("12"), untimed("ひらがな"), b],
        ),
    ]
}

#[test]
fn every_format_holds_the_lines_without_a_time_in_its_lyrics_field() {
    for case in &CASES {
        for (place, lines) in with_untimed_lines() {
            let bytes = written((case.build)(), &lines);
            assert_eq!(
                lyrics_values(case, &bytes),
                vec![format_lrc(&lines)],
                "{}, {place}",
                case.name
            );
        }
    }
}

#[test]
fn a_line_without_a_time_stays_behind_the_line_before_it_when_the_rest_is_sorted() {
    let lines = vec![
        untimed("first"),
        timed(20, "b"),
        untimed("12"),
        timed(10, "a"),
    ];
    for case in &CASES {
        let bytes = written((case.build)(), &lines);
        assert_eq!(
            lyrics_values(case, &bytes),
            vec!["first\n[00:00.01]a\n[00:00.02]b\n12\n".to_owned()],
            "{}",
            case.name
        );
    }
}

#[test]
fn a_format_without_a_sylt_reads_the_lines_without_a_time_back() {
    for case in CASES.iter().filter(|case| case.name != "mp3") {
        for (place, lines) in with_untimed_lines() {
            let bytes = written((case.build)(), &lines);
            assert_eq!(synced(bytes), Some(lines), "{}, {place}", case.name);
        }
    }
}

proptest! {
    #![proptest_config(ProptestConfig::with_cases(32))]

    /// The field's text is the `.lrc`'s (SPEC-untimed-lines 1), and no time is made up (7).
    #[test]
    fn the_lyrics_field_is_the_lrc_text_of_all_lines(
        first in 0u32..6_000_000,
        rest in proptest::collection::vec(
            (proptest::option::of(0u32..6_000_000), "[a-z0-9äß日][a-z0-9 äß日,.!?'-]{0,20}"),
            0..12,
        ),
    ) {
        let mut lines = vec![timed(first, "sung")];
        lines.extend(rest.into_iter().map(|(start_ms, text)| TimedLine { start_ms, text }));
        for case in &CASES {
            let bytes = written((case.build)(), &lines);
            prop_assert_eq!(lyrics_values(case, &bytes), vec![format_lrc(&lines)], "{}", case.name);
            if case.name == "mp3" {
                let times = lines.iter().filter(|line| line.start_ms.is_some()).count();
                prop_assert_eq!(sylt_frames(&bytes)[0].content.len(), times);
            }
        }
    }
}

#[test]
fn a_second_write_replaces_the_lyrics_field_everywhere() {
    let again = vec![timed(10, "new"), timed(20, "lines")];
    for case in &CASES {
        let bytes = written(written((case.build)(), &two_lines()), &again);
        assert_eq!(
            lyrics_values(case, &bytes),
            vec![format_lrc(&again)],
            "{}",
            case.name
        );
        assert_eq!(synced(bytes), Some(again.clone()), "{}", case.name);
    }
}

#[test]
fn old_lyrics_are_replaced_and_every_other_field_keeps_its_value() {
    for case in &CASES {
        let before = seeded(case);
        assert_eq!(lyrics_values(case, &before), vec![OLD_WORDS.to_owned()]);
        let after = written(before.clone(), &two_lines());
        assert_eq!(
            lyrics_values(case, &after),
            vec![LRC.to_owned()],
            "{}",
            case.name
        );

        let tag = generic_tag(&after);
        assert_eq!(tag.title().as_deref(), Some("Title"), "{}", case.name);
        assert_eq!(tag.artist().as_deref(), Some("Artist"), "{}", case.name);
        let pictures = tag.pictures();
        assert_eq!(pictures.len(), 1, "{}", case.name);
        assert_eq!(pictures[0].data(), cover().data(), "{}", case.name);
        if case.tag != TagType::Mp4Ilst {
            // MP4 `covr` atoms carry no picture type.
            assert_eq!(
                pictures[0].pic_type(),
                PictureType::CoverFront,
                "{}",
                case.name
            );
        }

        let audio_before = (case.build)();
        let tail = &audio_before[audio_before.len() - (case.audio_tail)(&audio_before)..];
        assert!(after.ends_with(tail), "{}: audio changed", case.name);
        assert!(
            duration(&after).abs_diff(duration(&before)) < 100,
            "{}",
            case.name
        );
    }
}

#[test]
fn id3v2_formats_keep_a_uslt_in_another_language_and_only_mp3_gets_a_sylt() {
    for case in CASES.iter().filter(|c| c.tag == TagType::Id3v2) {
        let after = written(seeded(case), &two_lines());
        let uslt = uslt_frames(&after);
        assert_eq!(uslt.len(), 2, "{}", case.name);
        let english = uslt
            .iter()
            .find(|u| &u.language == b"eng")
            .expect("eng kept");
        assert_eq!(english.content, "english words", "{}", case.name);
    }
    let aac = written(seeded(&CASES[1]), &two_lines());
    let has_sylt = id3v2_of_aac(&aac)
        .iter()
        .any(|frame| matches!(frame, Frame::Binary(b) if b.id().as_str() == "SYLT"));
    assert!(!has_sylt);
    assert_eq!(
        sylt_frames(&written(seeded(&CASES[0]), &two_lines())).len(),
        1
    );
}

#[test]
fn a_speex_file_gets_its_lyrics_field_and_keeps_its_other_comments() {
    use lofty::ogg::SpeexFile;
    let mut speex = SpeexFile::read_from(&mut Cursor::new(support::speex()), ParseOptions::new())
        .expect("a Speex file");
    speex
        .vorbis_comments_mut()
        .push("ARTIST".to_owned(), "Someone".to_owned());
    speex
        .vorbis_comments_mut()
        .push("LYRICS".to_owned(), "old".to_owned());
    let mut cursor = Cursor::new(support::speex());
    speex
        .save_to(&mut cursor, WriteOptions::default())
        .expect("saves");
    let bytes = written(cursor.into_inner(), &two_lines());
    let file = SpeexFile::read_from(&mut Cursor::new(bytes.clone()), ParseOptions::new())
        .expect("still Speex");
    let comments = file.vorbis_comments();
    assert_eq!(comments.get("LYRICS"), Some(LRC));
    assert_eq!(comments.get("ARTIST"), Some("Someone"));
    assert_eq!(synced(bytes), Some(two_lines()));
}

#[test]
fn several_lyrics_items_in_any_case_are_replaced_by_one() {
    use lofty::ogg::VorbisFile;
    let mut file =
        VorbisFile::read_from(&mut Cursor::new(support::ogg_vorbis()), ParseOptions::new())
            .expect("an Ogg Vorbis file");
    let comments = file.vorbis_comments_mut();
    comments.push("LYRICS".to_owned(), "first".to_owned());
    comments.push("lyrics".to_owned(), "second".to_owned());
    comments.push("TITLE".to_owned(), "Title".to_owned());
    let mut cursor = Cursor::new(support::ogg_vorbis());
    file.save_to(&mut cursor, WriteOptions::default())
        .expect("saves");
    let bytes = written(cursor.into_inner(), &two_lines());
    let file = VorbisFile::read_from(&mut Cursor::new(bytes), ParseOptions::new()).expect("Ogg");
    let lyrics: Vec<&str> = file
        .vorbis_comments()
        .items()
        .filter(|(key, _)| key.eq_ignore_ascii_case("LYRICS"))
        .map(|(_, value)| value)
        .collect();
    assert_eq!(lyrics, vec![LRC]);
    assert_eq!(file.vorbis_comments().get("TITLE"), Some("Title"));
}
