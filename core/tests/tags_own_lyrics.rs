//! The owner's own lyrics are the only ones in the file afterwards (SPEC-own-lyrics 10).

mod support;

use std::io::Cursor;

use tiggidy_core::tags::{
    LyricsState, SongDetails, TagsError, TimedLine, read_song_details_from,
    write_own_plain_lyrics_to, write_own_synced_lyrics_to,
};

const PLAIN: &str = "eins\nzwei";

fn line(ms: Option<u32>, text: &str) -> TimedLine {
    TimedLine {
        start_ms: ms,
        text: text.to_owned(),
    }
}

fn lines() -> Vec<TimedLine> {
    vec![
        line(Some(1_000), "eins"),
        line(None, "[Refrain]"),
        line(Some(2_000), "zwei"),
    ]
}

/// A WAVE file without a sample.
fn wav() -> Vec<u8> {
    let format = [
        1_u8, 0, 1, 0, 0x44, 0xac, 0, 0, 0x88, 0x58, 1, 0, 2, 0, 16, 0,
    ];
    let body = [
        b"WAVEfmt ",
        [16, 0, 0, 0].as_slice(),
        &format,
        b"data",
        &[0; 4],
    ]
    .concat();
    let size = u32::try_from(body.len()).expect("small").to_le_bytes();
    [b"RIFF", size.as_slice(), &body].concat()
}

fn details(bytes: &[u8]) -> SongDetails {
    read_song_details_from(&mut Cursor::new(bytes.to_vec())).expect("reads")
}

fn uslt(language: &str, text: &str) -> Vec<u8> {
    [&[0], language.as_bytes(), &[0], text.as_bytes()].concat()
}

fn sylt(language: &str, text: &str) -> Vec<u8> {
    let head = [&[0], language.as_bytes(), &[2, 1, 0]].concat();
    [&head, text.as_bytes(), &[0], &500_u32.to_be_bytes()].concat()
}

fn mp3(version: u8) -> Vec<u8> {
    support::mp3_with_id3(
        version,
        &[
            ("TIT2", &support::text_body("Title")),
            ("USLT", &uslt("eng", "[00:01.00] old lrc")),
            ("USLT", &uslt("und", "old plain")),
            ("SYLT", &sylt("eng", "old timed")),
            ("SYLT", &sylt("und", "old timed")),
        ],
        64,
    )
}

fn comments(build: fn(&[&[u8]]) -> Vec<u8>) -> Vec<u8> {
    build(&[
        b"TITLE=Title",
        b"lyrics=[00:01.00] old lrc",
        b"LYRICS=old plain",
        b"UnsyncedLyrics=old other",
        b"MOOD=calm",
    ])
}

fn flac(entries: &[&[u8]]) -> Vec<u8> {
    support::flac_with_blocks(&[(4, &support::vorbis_comments(b"vendor", entries))])
}

/// Every format, full of lyrics of other programs, and each without any.
fn formats() -> Vec<(&'static str, Vec<u8>)> {
    let tagged = mp3(4);
    let tag = &tagged[..tagged.len() - support::mp3().len()];
    vec![
        ("mp3 v2.3", mp3(3)),
        ("mp3 v2.4", mp3(4)),
        ("mp3 without a tag", support::mp3()),
        ("aac", [tag, &support::aac()].concat()),
        ("flac", comments(flac)),
        ("flac without lyrics", flac(&[b"TITLE=Title"])),
        ("ogg", comments(support::ogg_vorbis_with)),
        ("opus", comments(support::opus_with)),
        ("speex", comments(support::speex_with)),
    ]
}

/// What the song is but for its lyrics and what is estimated from the size.
fn others(bytes: &[u8]) -> SongDetails {
    let mut details = details(bytes);
    details.tags.lyrics = LyricsState {
        synced: None,
        plain: None,
        instrumental: false,
    };
    details.tags.duration_ms = 0;
    details.file.audio_bitrate_kbps = None;
    details
}

fn written(
    bytes: &[u8],
    write: impl FnOnce(&mut Cursor<Vec<u8>>) -> Result<(), TagsError>,
) -> Vec<u8> {
    let mut cursor = Cursor::new(bytes.to_vec());
    write(&mut cursor).expect("writes");
    cursor.into_inner()
}

#[test]
fn the_text_without_times_is_the_only_lyrics_of_every_format() {
    for (name, before) in formats() {
        let after = written(&before, |file| write_own_plain_lyrics_to(file, PLAIN));
        let expected = LyricsState {
            synced: None,
            plain: Some(PLAIN.to_owned()),
            instrumental: false,
        };
        assert_eq!(details(&after).tags.lyrics, expected, "{name}");
        assert_eq!(others(&after), others(&before), "{name}");
        assert!(!after.windows(4).any(|w| w == b"old "), "{name}: old text");
    }
}

#[test]
fn the_timed_lines_are_the_only_lyrics_of_every_format() {
    for (name, before) in formats() {
        let after = written(&before, |file| write_own_synced_lyrics_to(file, &lines()));
        let lyrics = details(&after).tags.lyrics;
        assert_eq!(lyrics.synced, Some(lines()), "{name}");
        assert_eq!(lyrics.plain, None, "{name}");
        assert_eq!(others(&after), others(&before), "{name}");
        assert!(!after.windows(4).any(|w| w == b"old "), "{name}: old text");
        // Back to a text without times: no times are left anywhere.
        let plain = written(&after, |file| write_own_plain_lyrics_to(file, PLAIN));
        assert_eq!(details(&plain).tags.lyrics.synced, None, "{name}");
    }
}

#[test]
fn an_m4a_gets_them_in_its_lyrics_atom() {
    let old = [b"[00:01.00] old lrc".as_slice(), b"old plain"].map(|v| support::data_box(0, 1, v));
    let before = support::mp4_with_ilst(Some(&[
        support::ilst_item(*b"\xa9nam", &[support::data_box(0, 1, b"Title")]),
        support::ilst_item(*b"\xa9lyr", &old),
    ]));
    let plain = written(&before, |file| write_own_plain_lyrics_to(file, PLAIN));
    assert_eq!(details(&plain).tags.lyrics.plain.as_deref(), Some(PLAIN));
    assert_eq!(details(&plain).tags.lyrics.synced, None);
    let timed = written(&plain, |file| write_own_synced_lyrics_to(file, &lines()));
    assert_eq!(details(&timed).tags.lyrics.synced, Some(lines()));
    assert_eq!(details(&timed).tags.lyrics.plain, None);
}

#[test]
fn nothing_to_write_or_no_song_changes_nothing() {
    let refused = |bytes: &[u8], text: &str| {
        let mut cursor = Cursor::new(bytes.to_vec());
        let error = write_own_plain_lyrics_to(&mut cursor, text).expect_err("refused");
        assert_eq!(cursor.into_inner(), bytes);
        error
    };
    let song = support::mp3();
    assert_eq!(refused(&song, " \n"), TagsError::NothingToWrite);
    assert_eq!(refused(&song, "[00:01.00] eins"), TagsError::NothingToWrite);
    assert!(matches!(
        refused(b"no song", PLAIN),
        TagsError::Unreadable(_)
    ));
    assert!(matches!(refused(&wav(), PLAIN), TagsError::Unsupported(_)));
    let mut cursor = Cursor::new(song.clone());
    assert_eq!(
        write_own_synced_lyrics_to(&mut cursor, &[line(None, "eins")]),
        Err(TagsError::NothingToWrite)
    );
    assert_eq!(cursor.into_inner(), song);
}
