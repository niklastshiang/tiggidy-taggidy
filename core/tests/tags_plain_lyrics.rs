//! Lyrics are replaced where they stand (SPEC-lyrics-cleanup 13, tasks tags-17 and tags-19).

mod support;

use std::io::Cursor;

use tiggidy_core::tags::{
    LyricsState, TagsError, TimedLine, read_song_details_from, read_tags_from,
    replace_synced_lyrics_to, write_plain_lyrics_to, write_synced_lyrics_to,
};

const OLD: &str = "one\ntwo\nWritten by Jane Doe";
const NEW: &str = "one\ntwo ♪";

fn lyrics(bytes: &[u8]) -> LyricsState {
    read_tags_from(&mut Cursor::new(bytes.to_vec()))
        .expect("reads")
        .lyrics
}

fn try_write(bytes: &[u8], text: &str) -> (Result<(), TagsError>, Vec<u8>) {
    let mut cursor = Cursor::new(bytes.to_vec());
    let result = write_plain_lyrics_to(&mut cursor, text);
    (result, cursor.into_inner())
}

fn write(bytes: &[u8], text: &str) -> Vec<u8> {
    let (result, written) = try_write(bytes, text);
    result.expect("writes");
    written
}

fn count(bytes: &[u8], part: &[u8]) -> usize {
    bytes.windows(part.len()).filter(|w| *w == part).count()
}

/// The body of a `USLT` frame in ISO-8859-1.
fn uslt(language: &str, description: &str, text: &str) -> Vec<u8> {
    [
        &[0],
        language.as_bytes(),
        description.as_bytes(),
        &[0],
        text.as_bytes(),
    ]
    .concat()
}

fn mp3(version: u8, frames: &[Vec<u8>]) -> Vec<u8> {
    let title = support::text_body("Title");
    let mut all: Vec<(&str, &[u8])> = vec![("TIT2", &title)];
    all.extend(frames.iter().map(|body| ("USLT", body.as_slice())));
    support::mp3_with_id3(version, &all, 64)
}

/// `mp3`'s tag in front of an AAC stream.
fn aac(frames: &[Vec<u8>]) -> Vec<u8> {
    let tagged = mp3(4, frames);
    let tag = tagged.len() - support::mp3().len();
    [&tagged[..tag], &support::aac()].concat()
}

fn comments(entries: &[(&str, &str)]) -> Vec<Vec<u8>> {
    std::iter::once(("TITLE", "Title"))
        .chain(entries.iter().copied())
        .map(|(key, value)| format!("{key}={value}").into_bytes())
        .collect()
}

fn flac(entries: &[(&str, &str)]) -> Vec<u8> {
    let entries = comments(entries);
    let slices: Vec<&[u8]> = entries.iter().map(Vec::as_slice).collect();
    support::flac_with_blocks(&[(4, &support::vorbis_comments(b"vendor", &slices))])
}

fn m4a(values: &[&str]) -> Vec<u8> {
    let data: Vec<Vec<u8>> = values
        .iter()
        .map(|value| support::data_box(0, 1, value.as_bytes()))
        .collect();
    support::mp4_with_ilst(Some(&[
        support::ilst_item(*b"\xa9nam", &[support::data_box(0, 1, b"Title")]),
        support::ilst_item(*b"\xa9lyr", &data),
    ]))
}

/// Every format with the old text, in the app's field and in one of another program's.
fn formats() -> Vec<(&'static str, Vec<u8>)> {
    let ogg = |build: fn(&[&[u8]]) -> Vec<u8>, key| {
        let entries = comments(&[(key, OLD)]);
        build(&entries.iter().map(Vec::as_slice).collect::<Vec<_>>())
    };
    vec![
        ("mp3 v2.3 und", mp3(3, &[uslt("und", "", OLD)])),
        ("mp3 v2.3 eng", mp3(3, &[uslt("eng", "", OLD)])),
        ("mp3 v2.4 described", mp3(4, &[uslt("deu", "Text", OLD)])),
        ("aac eng", aac(&[uslt("eng", "", OLD)])),
        ("flac LYRICS", flac(&[("LYRICS", OLD)])),
        ("flac UNSYNCEDLYRICS", flac(&[("UNSYNCEDLYRICS", OLD)])),
        ("flac lower case", flac(&[("unsyncedlyrics", OLD)])),
        ("ogg", ogg(support::ogg_vorbis_with, "LYRICS")),
        ("opus", ogg(support::opus_with, "UNSYNCEDLYRICS")),
        ("speex", ogg(support::speex_with, "LYRICS")),
        ("m4a", m4a(&[OLD])),
    ]
}

#[test]
fn every_format_reads_the_new_text_and_nothing_else_changes() {
    for (name, before) in formats() {
        assert_eq!(lyrics(&before).plain.as_deref(), Some(OLD), "{name}");
        let after = write(&before, NEW);
        assert_eq!(
            lyrics(&after),
            LyricsState {
                synced: None,
                plain: Some(NEW.to_owned()),
                instrumental: false,
            },
            "{name}"
        );
        // The old text is nowhere, not beside the new one either.
        assert_eq!(count(&after, b"Jane Doe"), 0, "{name}");
        let details = |bytes: &[u8]| {
            let mut details =
                read_song_details_from(&mut Cursor::new(bytes.to_vec())).expect("reads");
            details.tags.lyrics.plain = None;
            // Estimates from the size: the bitrate of these tiny files, and the length of raw AAC.
            details.file.audio_bitrate_kbps = None;
            if name.starts_with("aac") {
                details.tags.duration_ms = 0;
            }
            details
        };
        assert_eq!(details(&after), details(&before), "{name}");
        let again = write(&after, NEW);
        assert_eq!(lyrics(&again), lyrics(&after), "{name}: again");
    }
}

#[test]
fn an_id3_frame_keeps_its_language_and_description() {
    let after = write(&mp3(4, &[uslt("deu", "Text", OLD)]), NEW);
    assert_eq!(count(&after, b"USLT"), 1);
    assert_eq!(count(&after, b"deuText\0"), 1);
}

#[test]
fn the_vorbis_field_stays_the_one_it_was() {
    let after = write(&flac(&[("UNSYNCEDLYRICS", OLD)]), NEW);
    let field = format!("UNSYNCEDLYRICS={NEW}");
    assert_eq!(count(&after, field.as_bytes()), 1);
    assert_eq!(count(&after, b"LYRICS="), 1);
}

#[test]
fn the_same_text_in_two_fields_is_replaced_in_both() {
    let both = flac(&[("LYRICS", OLD), ("UNSYNCEDLYRICS", OLD)]);
    assert_eq!(count(&write(&both, NEW), b"Jane Doe"), 0);
    let both = mp3(3, &[uslt("und", "", OLD), uslt("eng", "", OLD)]);
    let after = write(&both, NEW);
    assert_eq!(count(&after, b"USLT"), 2);
    assert_eq!(lyrics(&after).plain.as_deref(), Some(NEW));
}

#[test]
fn another_text_next_to_it_stays() {
    let other = "eins\nzwei";
    for (name, before) in [
        (
            "mp3",
            mp3(4, &[uslt("eng", "", OLD), uslt("deu", "", other)]),
        ),
        (
            "flac",
            flac(&[("UNSYNCEDLYRICS", OLD), ("UNSYNCEDLYRICS", other)]),
        ),
        (
            "flac 2",
            flac(&[("UNSYNCEDLYRICS", OLD), ("LYRICS", other)]),
        ),
        ("m4a", m4a(&[OLD, other])),
    ] {
        let read = lyrics(&before).plain.expect("has lyrics");
        let after = write(&before, NEW);
        assert_eq!(lyrics(&after).plain.as_deref(), Some(NEW), "{name}");
        // The one that was not read is there as it was.
        let kept = if read == OLD { other } else { OLD };
        assert_eq!(count(&after, kept.as_bytes()), 1, "{name}");
    }
}

#[test]
fn synced_lyrics_next_to_it_stay() {
    let line = TimedLine {
        start_ms: Some(1000),
        text: "one".to_owned(),
    };
    let mut cursor = Cursor::new(mp3(4, &[uslt("eng", "", OLD)]));
    write_synced_lyrics_to(&mut cursor, std::slice::from_ref(&line)).expect("writes");
    let after = write(&cursor.into_inner(), NEW);
    assert_eq!(lyrics(&after).synced, Some(vec![line]));
    assert_eq!(lyrics(&after).plain.as_deref(), Some(NEW));
}

#[test]
fn without_plain_lyrics_or_a_text_there_is_nothing_to_write() {
    for (bytes, text) in [
        (support::mp3(), NEW),
        (flac(&[]), NEW),
        (flac(&[("LYRICS", "[00:01.00]one")]), NEW),
        (flac(&[("LYRICS", OLD)]), " \n"),
    ] {
        let (result, after) = try_write(&bytes, text);
        assert_eq!(result, Err(TagsError::NothingToWrite));
        assert_eq!(after, bytes);
    }
}

#[test]
fn lyrics_in_a_tag_the_app_does_not_write_are_refused() {
    let tagged = mp3(3, &[uslt("eng", "", OLD)]);
    let tag = tagged.len() - support::mp3().len();
    let before = [&tagged[..tag], &flac(&[])].concat();
    assert_eq!(lyrics(&before).plain.as_deref(), Some(OLD));
    let (result, after) = try_write(&before, NEW);
    assert!(
        matches!(result, Err(TagsError::Unsupported(_))),
        "{result:?}"
    );
    assert_eq!(after, before);
}

#[test]
fn what_is_no_song_is_an_error_and_stays() {
    let bytes = vec![7_u8; 400];
    let (result, after) = try_write(&bytes, NEW);
    assert!(
        matches!(result, Err(TagsError::Unreadable(_))),
        "{result:?}"
    );
    assert_eq!(after, bytes);
    let wav = [
        &b"RIFF\x24\0\0\0WAVEfmt \x10\0\0\0\x01\0\x01\0"[..],
        &[0x44, 0xAC, 0, 0, 0x88, 0x58, 1, 0, 2, 0, 16, 0],
        b"data\0\0\0\0",
    ]
    .concat();
    let (result, after) = try_write(&wav, NEW);
    assert!(
        matches!(result, Err(TagsError::Unsupported(_))),
        "{result:?}"
    );
    assert_eq!(after, wav);
}

/// Synced lyrics of another program: a header, a section name without a time, a credit.
const OLD_LRC: &str =
    "[ar:Someone]\n[00:01.00]one\n[Chorus]\n[00:02.50]two\n[00:04.00]Music: Jane Doe";

fn timed(ms: u32, text: &str) -> TimedLine {
    TimedLine {
        start_ms: Some(ms),
        text: text.to_owned(),
    }
}

fn section() -> TimedLine {
    TimedLine {
        start_ms: None,
        text: "[Chorus]".to_owned(),
    }
}

fn try_replace(bytes: &[u8], lines: &[TimedLine]) -> (Result<(), TagsError>, Vec<u8>) {
    let mut cursor = Cursor::new(bytes.to_vec());
    let result = replace_synced_lyrics_to(&mut cursor, lines);
    (result, cursor.into_inner())
}

fn replace(bytes: &[u8], lines: &[TimedLine]) -> Vec<u8> {
    let (result, written) = try_replace(bytes, lines);
    result.expect("writes");
    written
}

/// The body of a `SYLT` frame in ISO-8859-1 with milliseconds, its content type lyrics.
fn sylt(language: &str, description: &str, lines: &[(u32, &str)]) -> Vec<u8> {
    let mut body = [
        &[0],
        language.as_bytes(),
        &[2, 1],
        description.as_bytes(),
        &[0],
    ]
    .concat();
    for (ms, text) in lines {
        body.extend(text.as_bytes());
        body.push(0);
        body.extend(ms.to_be_bytes());
    }
    body
}

fn mp3_of(frames: &[(&str, &[u8])]) -> Vec<u8> {
    support::mp3_with_id3(4, frames, 64)
}

#[test]
fn synced_lyrics_are_replaced_in_every_format_and_keep_their_lines_without_a_time() {
    let new = [timed(1000, "one"), section(), timed(2500, "two")];
    let ogg = |build: fn(&[&[u8]]) -> Vec<u8>, key| {
        let entries = comments(&[(key, OLD_LRC)]);
        build(&entries.iter().map(Vec::as_slice).collect::<Vec<_>>())
    };
    for (name, before) in [
        ("mp3 eng", mp3(3, &[uslt("eng", "", OLD_LRC)])),
        ("aac", aac(&[uslt("eng", "", OLD_LRC)])),
        ("flac LYRICS", flac(&[("LYRICS", OLD_LRC)])),
        ("flac UNSYNCEDLYRICS", flac(&[("UNSYNCEDLYRICS", OLD_LRC)])),
        (
            "flac both",
            flac(&[("LYRICS", OLD_LRC), ("UNSYNCEDLYRICS", OLD_LRC)]),
        ),
        ("ogg", ogg(support::ogg_vorbis_with, "LYRICS")),
        ("opus", ogg(support::opus_with, "UNSYNCEDLYRICS")),
        ("speex", ogg(support::speex_with, "LYRICS")),
        ("m4a", m4a(&[OLD_LRC])),
    ] {
        let after = replace(&before, &new);
        assert_eq!(lyrics(&after).synced.as_deref(), Some(&new[..]), "{name}");
        assert_eq!(count(&after, b"Jane Doe"), 0, "{name}");
        assert_eq!(count(&after, b"SYLT"), 0, "{name}");
        let title = |bytes: &[u8]| {
            read_tags_from(&mut Cursor::new(bytes.to_vec()))
                .expect("reads")
                .title
        };
        assert_eq!(title(&after), title(&before), "{name}");
    }
}

#[test]
fn what_the_app_wrote_into_an_mp3_is_replaced_in_both_frames() {
    let old = [
        timed(1004, "one"),
        timed(2509, "two"),
        timed(4001, "Music: Jane Doe"),
    ];
    let mut cursor = Cursor::new(support::mp3());
    write_synced_lyrics_to(&mut cursor, &old).expect("writes");
    let after = replace(&cursor.into_inner(), &old[..2]);
    // The `SYLT` keeps its milliseconds; the text has no line of its own left.
    assert_eq!(lyrics(&after).synced.as_deref(), Some(&old[..2]));
    assert_eq!(count(&after, b"Jane Doe"), 0);
    assert_eq!((count(&after, b"SYLT"), count(&after, b"USLT")), (1, 1));
}

#[test]
fn the_lines_without_a_time_stay_in_the_text_of_an_mp3_and_its_sylt_keeps_the_timed_ones() {
    // What the app writes since release 5 (SPEC-untimed-lines 1, 2), and the clean-up of it (5).
    let old = sylt(
        "und",
        "",
        &[(1004, "one"), (2509, "two"), (4001, "Music: Jane Doe")],
    );
    let text = uslt(
        "und",
        "",
        "[00:01.00]one\n12\n[00:02.50]two\n[00:04.00]Music: Jane Doe\n",
    );
    let stray = TimedLine {
        start_ms: None,
        text: "12".to_owned(),
    };
    let new = [timed(1004, "one"), stray, timed(2509, "two")];
    let after = replace(&mp3_of(&[("SYLT", &old), ("USLT", &text)]), &new);
    assert_eq!(lyrics(&after).synced.as_deref(), Some(&new[..]));
    assert_eq!(count(&after, b"Jane Doe"), 0);
    assert_eq!(count(&after, b"[00:01.00]one\n12\n[00:02.50]two\n"), 1);
    assert_eq!(count(&after, b"one\0\0\0\x03\xectwo\0\0\0\x09\xcd"), 1);
}

#[test]
fn a_sylt_of_another_program_keeps_its_language_its_description_and_its_line_breaks() {
    let old = sylt(
        "eng",
        "Desc",
        &[(1004, "\none"), (2500, "\nMusic: Jane Doe")],
    );
    let other = sylt("deu", "", &[(1000, "eins")]);
    let after = replace(
        &mp3_of(&[("SYLT", &old), ("SYLT", &other)]),
        &[timed(1004, "one")],
    );
    assert_eq!(lyrics(&after).synced, Some(vec![timed(1004, "one")]));
    assert_eq!(count(&after, b"eng\x02\x01Desc\0\none\0"), 1);
    assert_eq!(count(&after, b"Jane Doe"), 0);
    assert_eq!(count(&after, &other), 1);
}

#[test]
fn a_sylt_by_words_keeps_its_lines() {
    // A line break begins a line, and the words behind it have none.
    let old = sylt(
        "eng",
        "",
        &[
            (1000, "\nI "),
            (1200, "love "),
            (1400, "you"),
            (2000, "\nso12Embed"),
            (3000, "\nMusic: Jane Doe"),
        ],
    );
    let new = [
        timed(1000, "I "),
        timed(1200, "love "),
        timed(1400, "you"),
        timed(2000, "so"),
    ];
    let after = replace(&mp3_of(&[("SYLT", &old)]), &new);
    let words = [
        (1000, "\nI "),
        (1200, "love "),
        (1400, "you"),
        (2000, "\nso"),
    ];
    let text: Vec<u8> = sylt("eng", "", &words)[7..].to_vec();
    assert_eq!(count(&after, &text), 1);
    assert_eq!(count(&after, b"Jane Doe"), 0);
}

#[test]
fn a_line_the_sylt_did_not_have_is_written_as_it_is() {
    let old = sylt("eng", "", &[(1000, "one"), (2000, "two")]);
    let new = [timed(1000, "one"), timed(1500, "more"), timed(2000, "two")];
    let after = replace(&mp3_of(&[("SYLT", &old)]), &new);
    assert_eq!(lyrics(&after).synced.as_deref(), Some(&new[..]));
}

#[test]
fn a_space_before_a_line_does_not_keep_the_old_text_beside_the_sylt() {
    let old = sylt(
        "eng",
        "",
        &[(1000, "one"), (2000, " two"), (3000, "Music: Jane Doe")],
    );
    let text = uslt(
        "eng",
        "",
        "[00:01.00]one\n[00:02.00] two\n[00:03.00]Music: Jane Doe\n",
    );
    let after = replace(
        &mp3_of(&[("SYLT", &old), ("USLT", &text)]),
        &[timed(1000, "one"), timed(2000, " two")],
    );
    assert_eq!(count(&after, b"Jane Doe"), 0);
    assert_eq!((count(&after, b"SYLT"), count(&after, b"USLT")), (1, 1));
}

#[test]
fn plain_and_other_synced_lyrics_next_to_the_replaced_ones_stay() {
    let other = "[00:01.00]eins";
    let before = flac(&[
        ("LYRICS", OLD_LRC),
        ("UNSYNCEDLYRICS", OLD),
        ("UNSYNCEDLYRICS", other),
    ]);
    let after = replace(&before, &[timed(1000, "one")]);
    assert_eq!(lyrics(&after).synced, Some(vec![timed(1000, "one")]));
    assert_eq!(lyrics(&after).plain.as_deref(), Some(OLD));
    assert_eq!(count(&after, other.as_bytes()), 1);
}

#[test]
fn without_synced_lyrics_or_a_time_there_is_nothing_to_replace() {
    for (bytes, lines) in [
        (flac(&[("LYRICS", OLD)]), vec![timed(1000, "one")]),
        (flac(&[("LYRICS", OLD_LRC)]), vec![section()]),
        (flac(&[("LYRICS", OLD_LRC)]), Vec::new()),
    ] {
        let (result, after) = try_replace(&bytes, &lines);
        assert_eq!(result, Err(TagsError::NothingToWrite));
        assert_eq!(after, bytes);
    }
}
