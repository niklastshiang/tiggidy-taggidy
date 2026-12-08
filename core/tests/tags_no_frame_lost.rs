//! No frame is lost by the write (SPEC-tags): a v2.3 tag that holds a v2.4-only frame is written
//! as v2.4, and a write that would still lose a frame is refused before anything is saved.
//!
//! The v2.3 files are assembled byte by byte (`support::mp3_with_id3`): `lofty` refuses to write
//! the v2.4-only frames into a v2.3 tag, which is the very fault under test.

mod support;

use std::io::Cursor;

use proptest::prelude::*;
use tiggidy_core::tags::{TagsError, TimedLine, read_tags_from, write_synced_lyrics_to};

fn lines() -> Vec<TimedLine> {
    vec![TimedLine {
        start_ms: Some(1000),
        text: "one".to_owned(),
    }]
}

fn write(bytes: Vec<u8>) -> Result<Vec<u8>, (TagsError, Vec<u8>)> {
    let mut cursor = Cursor::new(bytes);
    match write_synced_lyrics_to(&mut cursor, &lines()) {
        Ok(()) => Ok(cursor.into_inner()),
        Err(e) => Err((e, cursor.into_inner())),
    }
}

/// The frame ids of the tag at the start of the file, read plainly (v2.3 or v2.4).
fn ids(bytes: &[u8]) -> Vec<String> {
    let version = bytes[3];
    let size = bytes[6..10]
        .iter()
        .fold(0_usize, |acc, &b| (acc << 7) | usize::from(b));
    let body = &bytes[10..10 + size];
    let mut ids = Vec::new();
    let mut at = 0;
    while at + 10 <= body.len() && body[at] != 0 {
        ids.push(String::from_utf8_lossy(&body[at..at + 4]).into_owned());
        let raw = &body[at + 4..at + 8];
        let len = if version == 4 {
            raw.iter()
                .fold(0_usize, |acc, &b| (acc << 7) | usize::from(b))
        } else {
            raw.iter()
                .fold(0_usize, |acc, &b| (acc << 8) | usize::from(b))
        };
        at += 10 + len;
    }
    ids
}

fn v23_with(extra: &[(&str, Vec<u8>)]) -> Vec<u8> {
    let title = support::text_body("Title");
    let mut frames: Vec<(&str, &[u8])> = vec![("TIT2", &title)];
    frames.extend(extra.iter().map(|(id, data)| (*id, data.as_slice())));
    support::mp3_with_id3(3, &frames, 64)
}

#[test]
fn a_v23_tag_with_sort_names_and_a_mood_keeps_every_frame() {
    let text = support::text_body("x");
    let bytes = v23_with(&[
        ("TSOP", text.clone()),
        ("TSOA", text.clone()),
        ("TSOT", text.clone()),
        ("TMOO", text),
    ]);
    assert_eq!(bytes[3], 3);

    let after = write(bytes).expect("writes");

    let after_ids = ids(&after);
    for id in ["TIT2", "TSOP", "TSOA", "TSOT", "TMOO", "USLT", "SYLT"] {
        assert!(after_ids.iter().any(|f| f == id), "{id} in {after_ids:?}");
    }
    assert_eq!(after[3], 4, "written as v2.4");
    let tags = read_tags_from(&mut Cursor::new(after)).expect("reads");
    assert_eq!(tags.title.as_deref(), Some("Title"));
    assert!(tags.lyrics.synced.is_some());
}

#[test]
fn every_text_frame_that_v23_lacks_moves_the_tag_to_v24() {
    for id in ["TSOA", "TSOP", "TSOT", "TMOO", "TSST", "TPRO"] {
        let after = write(v23_with(&[(id, support::text_body("x"))])).expect(id);
        assert_eq!(after[3], 4, "{id}");
        assert!(ids(&after).iter().any(|f| f == id), "{id}");
    }
}

#[test]
fn the_timestamp_frames_that_v23_lacks_move_the_tag_to_v24() {
    for id in ["TDRL", "TDEN", "TDTG"] {
        let after = write(v23_with(&[(id, support::text_body("2020-05-04"))])).expect(id);
        assert_eq!(after[3], 4, "{id}");
        assert!(ids(&after).iter().any(|f| f == id), "{id}");
    }
}

#[test]
fn a_v23_tag_without_them_stays_v23() {
    let after = write(v23_with(&[("TPE1", support::text_body("Artist"))])).expect("writes");
    assert_eq!(after[3], 3);
    let after_ids = ids(&after);
    assert!(after_ids.iter().any(|f| f == "TPE1"));
}

#[test]
fn a_frame_lofty_skips_in_a_v23_tag_stops_the_write_and_leaves_the_file_alone() {
    // A text frame without a body is not read by lofty, so a write would drop it; in a v2.3
    // tag it is not put back (SPEC-tags, "Files from elsewhere").
    let title = support::text_body("Title");
    let bytes = support::mp3_with_id3(3, &[("TIT2", &title), ("TIT3", &[])], 16);
    let (error, after) = write(bytes.clone()).expect_err("refused");
    assert!(
        matches!(&error, TagsError::Unsupported(m) if m.contains("TIT3")),
        "{error:?}"
    );
    assert_eq!(after, bytes);
}

#[test]
fn a_frame_lofty_skips_in_a_v24_tag_is_put_back_as_it_was() {
    let title = support::text_body("Title");
    let bytes = support::mp3_with_id3(4, &[("TIT2", &title), ("TIT3", &[])], 16);
    let after = write(bytes).expect("writes");
    assert_eq!(after[3], 4);
    assert_eq!(ids(&after).iter().filter(|id| *id == "TIT3").count(), 1);
    let empty_frame: &[u8] = b"TIT3\0\0\0\0\0\0";
    assert!(after.windows(empty_frame.len()).any(|w| w == empty_frame));
}

#[test]
fn a_frame_with_flags_that_lofty_skips_stops_the_write() {
    // The same year frame as in a real file, but with a flag set (grouping identity): its body
    // is not its plain content, so it is not put back, and the write is refused.
    let title = support::text_body("Title");
    let mut bytes = support::mp3_with_id3(
        4,
        &[("TIT2", &title), ("TDRC", b"\x00\x002011\x002011\x00")],
        16,
    );
    let flags = bytes.windows(4).position(|w| w == b"TDRC").expect("TDRC") + 9;
    bytes[flags] = 0x40;
    let (error, after) = write(bytes.clone()).expect_err("refused");
    assert!(matches!(&error, TagsError::Unsupported(_)), "{error:?}");
    assert_eq!(after, bytes);
}

#[test]
fn a_v23_release_date_in_three_frames_stays_v23_with_all_three() {
    let year = support::text_body("2020");
    let date = support::text_body("0405");
    let time = support::text_body("1230");
    let after = write(v23_with(&[("TYER", year), ("TDAT", date), ("TIME", time)])).expect("writes");
    assert_eq!(after[3], 3);
    let after_ids = ids(&after);
    for id in ["TYER", "TDAT", "TIME"] {
        assert!(after_ids.iter().any(|f| f == id), "{id}");
    }
}

#[test]
fn the_v23_only_frames_survive_a_write_as_v24() {
    // TSOP forces v2.4; TYER, TRDA and TSIZ have no v2.4 frame of their own.
    let after = write(v23_with(&[
        ("TSOP", support::text_body("x")),
        ("TYER", support::text_body("2020")),
        ("TRDA", support::text_body("x")),
        ("TSIZ", support::text_body("1")),
    ]))
    .expect("writes");
    assert_eq!(after[3], 4);
    let after_ids = ids(&after);
    for id in ["TSOP", "TDRC", "TRDA", "TSIZ"] {
        assert!(after_ids.iter().any(|f| f == id), "{id} in {after_ids:?}");
    }
}

#[test]
fn a_v22_frame_without_a_v24_name_stops_the_write() {
    // `ZZZ` has no v2.4 name: it cannot be carried over.
    let mut tag = b"ID3\x02\x00\x00".to_vec();
    let frame = [b"ZZZ".as_slice(), &[0, 0, 2], &[0, b'x']].concat();
    tag.extend_from_slice(&[0, 0, 0, u8::try_from(frame.len()).expect("small")]);
    tag.extend_from_slice(&frame);
    tag.extend_from_slice(&support::mp3());
    let (error, after) = write(tag.clone()).expect_err("refused");
    assert!(matches!(error, TagsError::Unsupported(_)), "{error:?}");
    assert_eq!(after, tag);
}

#[test]
fn a_v22_tag_is_upgraded_without_losing_a_frame() {
    let mut tag = b"ID3\x02\x00\x00".to_vec();
    let frame = [b"TT2".as_slice(), &[0, 0, 2], &[0, b'x']].concat();
    tag.extend_from_slice(&[0, 0, 0, u8::try_from(frame.len()).expect("small")]);
    tag.extend_from_slice(&frame);
    tag.extend_from_slice(&support::mp3());
    let after = write(tag).expect("writes");
    assert_eq!(after[3], 4);
    assert!(ids(&after).iter().any(|f| f == "TIT2"));
}

#[test]
fn a_tag_that_cannot_be_walked_stops_the_write() {
    let title = support::text_body("Title");
    let good = support::mp3_with_id3(4, &[("TIT2", &title)], 0);
    let mut cases: Vec<(&str, Vec<u8>)> = Vec::new();

    let mut size_past_the_end = good.clone();
    size_past_the_end[17] = 0x7F; // the frame's size claims more than the tag holds
    cases.push(("frame past the end", size_past_the_end));

    let mut bad_size = good.clone();
    bad_size[14] = 0x80; // not a synchsafe byte
    cases.push(("size not synchsafe", bad_size));

    let mut unsynchronised = good.clone();
    unsynchronised[5] = 0x80;
    cases.push(("unsynchronisation", unsynchronised));

    let mut bad_id = good.clone();
    bad_id[10] = b'!';
    cases.push(("garbage frame id", bad_id));

    let mut bad_tag_size = good.clone();
    bad_tag_size[6] = 0x80;
    cases.push(("tag size not synchsafe", bad_tag_size));

    let mut unknown_version = good;
    unknown_version[3] = 9;
    cases.push(("unknown version", unknown_version));

    for (name, bytes) in cases {
        let (error, after) = write(bytes.clone()).expect_err(name);
        assert!(
            matches!(error, TagsError::Unsupported(_)),
            "{name}: {error:?}"
        );
        assert_eq!(after, bytes, "{name}");
    }
}

#[test]
fn an_extended_header_is_skipped_by_the_walk() {
    let title = support::text_body("Title");
    // v2.4 extended header: synchsafe size 6, one flag byte count 1, flags 0.
    let mut bytes = support::mp3_with_id3(4, &[("TIT2", &title)], 0);
    let ext = [0, 0, 0, 6, 1, 0];
    bytes.splice(10..10, ext);
    bytes[5] = 0x40;
    let size = bytes[6..10]
        .iter()
        .fold(0_usize, |acc, &b| (acc << 7) | usize::from(b))
        + 6;
    bytes[6..10].copy_from_slice(&[
        u8::try_from((size >> 21) & 0x7F).expect("7 bits"),
        u8::try_from((size >> 14) & 0x7F).expect("7 bits"),
        u8::try_from((size >> 7) & 0x7F).expect("7 bits"),
        u8::try_from(size & 0x7F).expect("7 bits"),
    ]);
    let after = write(bytes).expect("writes");
    assert!(ids(&after).iter().any(|f| f == "TIT2"));
}

proptest! {
    /// Whatever the bytes after an `ID3` header are, the walk and the write return, never panic.
    #[test]
    fn random_tags_never_panic(
        version in 0_u8..6,
        flags in any::<u8>(),
        body in proptest::collection::vec(any::<u8>(), 0..200),
        declared in 0_usize..300,
    ) {
        let mut bytes = vec![b'I', b'D', b'3', version, 0, flags, 0, 0, u8::try_from(declared >> 7).expect("small"), u8::try_from(declared & 0x7F).expect("7 bits")];
        bytes.extend_from_slice(&body);
        bytes.extend_from_slice(&support::mp3());
        let _ = write(bytes);
    }

    /// The same, with frame-shaped bodies, so that the loop over frames is reached.
    #[test]
    fn random_frames_never_panic(
        version in 2_u8..5,
        frames in proptest::collection::vec(
            (proptest::collection::vec(any::<u8>(), 4), any::<u32>(), proptest::collection::vec(any::<u8>(), 0..20)),
            0..6,
        ),
    ) {
        let mut body = Vec::new();
        for (id, size, data) in &frames {
            body.extend_from_slice(if version == 2 { &id[..3] } else { id });
            let size = size % 40;
            let raw = size.to_be_bytes();
            body.extend_from_slice(if version == 2 { &raw[1..] } else { &raw });
            if version != 2 {
                body.extend_from_slice(&[0, 0]);
            }
            body.extend_from_slice(data);
        }
        let mut bytes = vec![b'I', b'D', b'3', version, 0, 0, 0, 0, u8::try_from((body.len() >> 7) & 0x7F).expect("7 bits"), u8::try_from(body.len() & 0x7F).expect("7 bits")];
        bytes.extend_from_slice(&body);
        bytes.extend_from_slice(&support::mp3());
        let _ = write(bytes);
    }
}

/// The app compares codec, duration, sample rate and channels before and after a write
/// (SPEC-library, "A copy before every write, a check after it"): a write must not move them,
/// except the duration of a raw AAC (ADTS) file, which `lofty` estimates from the file's size.
#[test]
fn a_write_leaves_the_audio_facts_as_they_were() {
    use tiggidy_core::tags::read_song_details_from;
    let files = [
        ("mp3", support::mp3()),
        (
            "mp3 with a v2.3 tag",
            v23_with(&[("TPE1", support::text_body("A"))]),
        ),
        ("flac", support::flac()),
        ("aac", support::aac()),
        ("mp4", support::mp4()),
        ("ogg", support::ogg_vorbis()),
        ("opus", support::opus()),
    ];
    for (name, bytes) in files {
        let facts = |bytes: &[u8]| {
            let details = read_song_details_from(&mut Cursor::new(bytes.to_vec())).expect("reads");
            (details.file, details.tags.duration_ms)
        };
        let before = facts(&bytes);
        match write(bytes) {
            Ok(after) => {
                let after = facts(&after);
                // The bitrate is derived from the file's size and is not compared.
                assert_eq!(after.0.codec, before.0.codec, "{name}");
                assert_eq!(after.0.sample_rate_hz, before.0.sample_rate_hz, "{name}");
                assert_eq!(after.0.channels, before.0.channels, "{name}");
                if name == "aac" {
                    // An ADTS file has no duration of its own: `lofty` estimates it from the
                    // file's size, tag included, so a bigger tag reads as a longer song.
                    assert!(after.1 > before.1 && after.1 < before.1 + before.1 / 10);
                } else {
                    assert_eq!(after.1, before.1, "{name}: duration");
                }
            }
            // Some stub files cannot be written to; the guard of the app never sees those.
            Err((error, _)) => eprintln!("{name}: {error}"),
        }
    }
}

/// The body of the first frame with `id` in the tag at the start of the file (v2.3 or v2.4).
fn body_of(bytes: &[u8], id: &str) -> Option<Vec<u8>> {
    let version = bytes[3];
    let size = bytes[6..10]
        .iter()
        .fold(0_usize, |acc, &b| (acc << 7) | usize::from(b));
    let body = &bytes[10..10 + size];
    let mut at = 0;
    while at + 10 <= body.len() && body[at] != 0 {
        let shift = if version == 4 { 7 } else { 8 };
        let len = body[at + 4..at + 8]
            .iter()
            .fold(0_usize, |acc, &b| (acc << shift) | usize::from(b));
        if &body[at..at + 4] == id.as_bytes() {
            return Some(body[at + 10..at + 10 + len].to_vec());
        }
        at += 10 + len;
    }
    None
}

/// As a song from the web had it: Latin-1, three zero bytes as the language, a description.
const COMMENT_WITHOUT_LANGUAGE: &[u8] = b"\x00\x00\x00\x00http\x00//www.example.org";

#[test]
fn a_comment_whose_language_is_zero_bytes_is_written_as_unknown_and_keeps_its_text() {
    for version in [3, 4] {
        let title = support::text_body("Title");
        let file = support::mp3_with_id3(
            version,
            &[("COMM", COMMENT_WITHOUT_LANGUAGE), ("TIT2", &title)],
            64,
        );
        let written = write(file).unwrap_or_else(|(e, _)| panic!("v2.{version}: {e:?}"));
        assert_eq!(
            body_of(&written, "COMM").as_deref(),
            Some(b"\x00XXXhttp\x00//www.example.org".as_slice()),
            "v2.{version}"
        );
        assert_eq!(body_of(&written, "TIT2"), Some(title.clone()));
        let tags = read_tags_from(&mut Cursor::new(written)).expect("reads");
        assert_eq!(tags.lyrics.synced, Some(lines()), "v2.{version}");
    }
}

#[test]
fn foreign_lyrics_whose_language_is_not_letters_are_written_as_unknown_and_stay() {
    let foreign = b"\x00\x20\x20\x20other\x00words of another tool";
    let file = support::mp3_with_id3(3, &[("USLT", foreign.as_slice())], 64);
    let written = write(file).unwrap_or_else(|(e, _)| panic!("{e:?}"));
    let bodies: Vec<String> = ids(&written);
    assert_eq!(bodies.iter().filter(|id| *id == "USLT").count(), 2);
    assert_eq!(
        body_of(&written, "USLT").as_deref(),
        Some(b"\x00XXXother\x00words of another tool".as_slice())
    );
}

#[test]
fn a_comment_with_a_language_keeps_it() {
    let comment = b"\x00engnote\x00text";
    let file = support::mp3_with_id3(3, &[("COMM", comment.as_slice())], 64);
    let written = write(file).unwrap_or_else(|(e, _)| panic!("{e:?}"));
    assert_eq!(
        body_of(&written, "COMM").as_deref(),
        Some(comment.as_slice())
    );
}

#[test]
fn a_frame_lofty_skips_in_a_v23_tag_that_must_become_v24_is_not_put_back() {
    // TSOP forces v2.4, TIT3 is skipped by lofty: put back into a v2.3 tag's frames it would be
    // written in the other version's layout, so the write is refused instead.
    let title = support::text_body("Title");
    let bytes = support::mp3_with_id3(
        3,
        &[
            ("TIT2", &title),
            ("TSOP", &support::text_body("x")),
            ("TIT3", &[]),
        ],
        16,
    );
    let (error, after) = write(bytes.clone()).expect_err("refused");
    assert!(
        matches!(&error, TagsError::Unsupported(m) if m.contains("TIT3")),
        "{error:?}"
    );
    assert_eq!(after, bytes);
}

#[test]
fn a_lyrics_frame_of_ours_from_an_earlier_write_is_replaced_not_doubled() {
    // Latin-1, language "und", empty description, text.
    let old = [&[0_u8][..], b"und", &[0], b"old text"].concat();
    let bytes = support::mp3_with_id3(4, &[("USLT", &old)], 16);
    let after = write(bytes).expect("writes");
    assert_eq!(ids(&after).iter().filter(|id| *id == "USLT").count(), 1);
    let tags = read_tags_from(&mut Cursor::new(after)).expect("reads");
    assert!(tags.lyrics.synced.is_some());
    assert_eq!(tags.lyrics.plain, None);
}

/// A `SYLT` body as the app writes it: UTF-8, language `und`, milliseconds, lyrics, an empty
/// description, then one line at `start_ms`.
fn our_sylt(text: &str, start_ms: u32) -> Vec<u8> {
    [
        &[3_u8][..],
        b"und",
        &[2, 1, 0],
        text.as_bytes(),
        &[0],
        &start_ms.to_be_bytes(),
    ]
    .concat()
}

#[test]
fn two_sylt_frames_of_ours_are_replaced_by_one() {
    // The guard must tell the app's own `SYLT` apart, whose description follows the timestamp
    // format and content type: counted as foreign, the two would be "lost" by the write.
    let first = our_sylt("old", 500);
    let second = our_sylt("older", 700);
    let bytes = support::mp3_with_id3(4, &[("SYLT", &first), ("SYLT", &second)], 16);
    let after = write(bytes).expect("writes");
    assert_eq!(ids(&after).iter().filter(|id| *id == "SYLT").count(), 1);
}

#[test]
fn a_foreign_sylt_stays_next_to_ours() {
    let foreign = [
        &[3_u8][..],
        b"eng",
        &[2, 1],
        b"karaoke\0",
        b"la\0",
        &[0, 0, 1, 0],
    ]
    .concat();
    let bytes = support::mp3_with_id3(4, &[("SYLT", &foreign)], 16);
    let after = write(bytes).expect("writes");
    assert_eq!(ids(&after).iter().filter(|id| *id == "SYLT").count(), 2);
}

/// An AAC (ADTS) file behind an `ID3v2.4` tag of `frames`.
fn aac_with_id3(frames: &[(&str, &[u8])]) -> Vec<u8> {
    let with_mp3 = support::mp3_with_id3(4, frames, 0);
    let tag = &with_mp3[..with_mp3.len() - support::mp3().len()];
    [tag, &support::aac()].concat()
}

/// Finding E of the second review said that a raw AAC whose tag gets smaller by the write reads
/// shorter afterwards and fails the app's check, which lets the duration only grow. It does not:
/// `lofty` estimates the duration from the file's size less the body of the tag in front, so
/// only the 10 bytes of a tag's header count as audio, and those come only with a first tag.
#[test]
fn a_raw_aac_whose_tag_gets_smaller_keeps_its_duration() {
    use tiggidy_core::tags::read_song_details_from;
    let duration = |bytes: &[u8]| {
        read_song_details_from(&mut Cursor::new(bytes.to_vec()))
            .expect("reads")
            .tags
            .duration_ms
    };
    let long = [
        &[3_u8][..],
        b"und",
        &[0],
        "[00:01.00]la\n".repeat(400).as_bytes(),
    ]
    .concat();
    let bytes = aac_with_id3(&[("USLT", &long)]);
    let written = write(bytes.clone()).expect("writes");
    assert!(written.len() < bytes.len());
    assert_eq!(duration(&written), duration(&bytes));
}

/// A link frame (`WXXX`) as other programs write it: description in UTF-16, address in Latin-1
/// (ID3v2.3 4.3.2: "The URL is always encoded with ISO-8859-1").
fn link(description: &str, address: &str) -> Vec<u8> {
    let mut body = vec![1, 0xFF, 0xFE];
    body.extend(description.encode_utf16().flat_map(u16::to_le_bytes));
    body.extend([0, 0]);
    body.extend(address.as_bytes());
    body
}

#[test]
fn the_address_of_a_link_with_a_utf16_description_stays_readable() {
    // Found on 2026-12-08 in one of 150 real MP3 files: lofty wrote the address in UTF-16 too,
    // and other programs read "ÿþh".
    let links = [
        link("", "https://example.org/shop"),
        link("Кино", "https://example.org/film"),
        link("日本", "https://example.org/tape"),
    ];
    let title = support::text_body("Title");
    for version in [3, 4] {
        let mut frames: Vec<(&str, &[u8])> = vec![("TIT2", &title)];
        frames.extend(links.iter().map(|body| ("WXXX", body.as_slice())));
        let written = write(support::mp3_with_id3(version, &frames, 64)).expect("writes");
        for body in &links {
            assert!(
                written.windows(body.len()).any(|part| part == body),
                "v2.{version}: {body:?} is not in the file as it was"
            );
        }
        let count = ids(&written).iter().filter(|id| *id == "WXXX").count();
        assert_eq!(count, links.len(), "v2.{version}");
    }
}
