//! Files as other programs leave them, each rebuilt from one the core refused on 2026-12-03
//! (SPEC-tags, "Files from elsewhere"): zero bytes between the `ID3v2` tag and the audio, an
//! `ID3v2` tag in front of a FLAC stream, and a year frame that holds two values.

mod support;

use std::io::Cursor;

use tiggidy_core::tags::{
    TagsError, TimedLine, read_song_details_from, read_tags_from, write_genre_to, write_mood_to,
    write_synced_lyrics_to,
};

fn lines() -> Vec<TimedLine> {
    vec![TimedLine {
        start_ms: Some(1000),
        text: "one".to_owned(),
    }]
}

fn write(bytes: Vec<u8>) -> Result<Vec<u8>, TagsError> {
    let mut cursor = Cursor::new(bytes);
    write_synced_lyrics_to(&mut cursor, &lines()).map(|()| cursor.into_inner())
}

/// The length of the `ID3v2` tag at the start of `bytes`, header included.
fn tag_len(bytes: &[u8]) -> usize {
    10 + bytes[6..10]
        .iter()
        .fold(0_usize, |acc, &b| (acc << 7) | usize::from(b))
}

/// An MP3 with a title and `junk` zero bytes between the tag and the first audio frame.
fn mp3_with_junk(junk: usize) -> Vec<u8> {
    let title = support::text_body("Title");
    let mut bytes = support::mp3_with_id3(4, &[("TIT2", &title)], 0);
    let at = tag_len(&bytes);
    bytes.splice(at..at, std::iter::repeat_n(0_u8, junk));
    bytes
}

/// A FLAC with an `ID3v2` tag (a title) in front of the stream.
fn flac_behind_id3() -> (Vec<u8>, usize) {
    let title = support::text_body("Title");
    let mp3 = support::mp3_with_id3(3, &[("TIT2", &title)], 32);
    let len = tag_len(&mp3);
    let mut bytes = mp3[..len].to_vec();
    bytes.extend(support::flac());
    (bytes, len)
}

#[test]
fn an_mp3_with_a_thousand_zero_bytes_behind_its_tag_is_read() {
    let tags = read_tags_from(&mut Cursor::new(mp3_with_junk(1044))).expect("read");
    assert_eq!(tags.title.as_deref(), Some("Title"));
}

#[test]
fn an_mp3_with_sixty_thousand_zero_bytes_behind_its_tag_is_read() {
    let tags = read_tags_from(&mut Cursor::new(mp3_with_junk(60_000))).expect("read");
    assert_eq!(tags.title.as_deref(), Some("Title"));
}

#[test]
fn an_mp3_with_zero_bytes_behind_its_tag_is_written_and_what_follows_the_tag_stays() {
    let before = mp3_with_junk(1044);
    let rest = before[tag_len(&before)..].to_vec();
    let after = write(before).expect("write");
    assert_eq!(&after[tag_len(&after)..], rest.as_slice());
    let tags = read_tags_from(&mut Cursor::new(after)).expect("read back");
    assert_eq!(tags.title.as_deref(), Some("Title"));
    assert_eq!(tags.lyrics.synced, Some(lines()));
}

#[test]
fn a_file_that_is_only_zero_bytes_behind_a_tag_is_still_no_song() {
    let mut bytes = mp3_with_junk(0);
    bytes.truncate(tag_len(&bytes));
    bytes.extend(std::iter::repeat_n(0_u8, 3 * 1024 * 1024));
    assert!(read_tags_from(&mut Cursor::new(bytes)).is_err());
}

#[test]
fn a_flac_behind_an_id3_tag_is_written_and_the_tag_in_front_stays_as_it_is() {
    let (before, len) = flac_behind_id3();
    let after = write(before.clone()).expect("write");
    assert_eq!(&after[..len], &before[..len]);
    assert_eq!(&after[len..len + 4], b"fLaC");
    let tags = read_tags_from(&mut Cursor::new(after)).expect("read back");
    assert_eq!(tags.lyrics.synced, Some(lines()));
}

#[test]
fn a_year_frame_with_two_values_does_not_make_the_file_unreadable() {
    let title = support::text_body("Title");
    let bytes = support::mp3_with_id3(
        4,
        &[("TIT2", &title), ("TDRC", b"\x002011\x002011\x00")],
        16,
    );
    let tags = read_tags_from(&mut Cursor::new(bytes)).expect("read");
    assert_eq!(tags.title.as_deref(), Some("Title"));
}

#[test]
fn a_year_frame_with_two_values_is_still_there_byte_for_byte_after_a_write() {
    let title = support::text_body("Title");
    let year: &[u8] = b"\x002011\x002011\x00";
    let bytes = support::mp3_with_id3(4, &[("TIT2", &title), ("TDRC", year)], 16);
    let after = write(bytes).expect("write");
    let tag = &after[..tag_len(&after)];
    assert!(tag.windows(year.len()).any(|w| w == year));
}

#[test]
fn a_damaged_aac_whose_frame_says_it_is_empty_does_not_hold_the_reader_for_ever() {
    // The header of a frame of 0 bytes, right before the next one: `lofty` 0.25.5 found it again and
    // again.
    let mut bytes = support::aac();
    let mut empty = bytes[..7].to_vec();
    empty[4] = 0;
    empty[5] &= 0x1F;
    let second = usize::from(bytes[4]) << 3 | usize::from(bytes[5] >> 5);
    bytes.splice(second..second, empty);
    let (done, read) = std::sync::mpsc::channel();
    std::thread::spawn(move || done.send(read_tags_from(&mut Cursor::new(bytes)).is_ok()));
    let read = read.recv_timeout(std::time::Duration::from_secs(20));
    assert_eq!(read, Ok(true));
}

#[test]
fn lyrics_in_a_lyrics3_tag_are_not_the_songs_lyrics() {
    // `lofty` reads these tags since 0.26.0; players do not, so the song still needs its lyrics.
    let line = "[00:00]First line";
    let fields = format!("LYRICSBEGININD0000220LYR{:05}{line}", line.len());
    let tags = [
        format!("LYRICSBEGIN{line}LYRICSEND"),
        format!("{fields}{:06}LYRICS200", fields.len()),
    ];
    let mut id3v1 = [0; 128];
    id3v1[..8].copy_from_slice(b"TAGTitle");
    for tag in tags {
        let mut bytes = support::mp3();
        bytes.extend(tag.as_bytes());
        bytes.extend(id3v1);
        let tags = read_tags_from(&mut Cursor::new(bytes)).expect("reads");
        assert_eq!(tags.title.as_deref(), Some("Title"), "{tag}");
        assert_eq!(
            (tags.lyrics.synced, tags.lyrics.plain),
            (None, None),
            "{tag}"
        );
    }
}

#[test]
fn a_second_id3v2_tag_does_not_overwrite_the_first_and_stays_as_it_is() {
    // An old tag of `ffmpeg` behind the one a tag editor put in front; `lofty` reads both as one, the
    // values of the second over those of the first.
    let (long, short) = (
        support::text_body("Song (ft. B)"),
        support::text_body("Song"),
    );
    let genre = support::text_body("House");
    let coder = support::text_body("Lavf52");
    let front = support::mp3_with_id3(4, &[("TIT2", &long), ("TCON", &genre)], 0);
    let behind = support::mp3_with_id3(4, &[("TIT2", &short), ("TENC", &coder)], 0);
    let front = &front[..tag_len(&front)];
    for audio in [support::mp3(), support::aac()] {
        let second = &behind[..tag_len(&behind)];
        let written = write([front, second, &audio].concat()).expect("writes");
        let end = tag_len(&written);
        let has = |text: &[u8]| written[..end].windows(text.len()).any(|w| w == text);
        assert!(has(b"Song (ft. B)") && has(b"House") && has(b"USLT"));
        assert!(
            !has(b"TENC"),
            "a frame of the second tag went into the first"
        );
        assert!(written[end..] == [second, &audio].concat());
    }
}

/// The file after a genre and a mood, and the genre and the mood it reads back.
type Written = (Vec<u8>, Option<String>, Option<String>);

/// The genre and the mood written into `bytes`, and what the file reads back.
fn genre_and_mood(bytes: Vec<u8>) -> Result<Written, TagsError> {
    let values = |a: &str, b: &str| vec![a.to_owned(), b.to_owned()];
    // One cursor for each write, as one descriptor for each in the app.
    let mut cursor = Cursor::new(bytes);
    write_genre_to(&mut cursor, &values("Electronic", "Hardstyle"))?;
    let mut cursor = Cursor::new(cursor.into_inner());
    write_mood_to(&mut cursor, &values("Energetic", "Dark"))?;
    let bytes = cursor.into_inner();
    let details = read_song_details_from(&mut Cursor::new(bytes.clone()))?;
    Ok((bytes, details.genre, details.mood))
}

const GENRE: &str = "Electronic; Hardstyle";
const MOOD: &str = "Energetic; Dark";

#[test]
fn an_mp3_with_zero_bytes_behind_its_tag_gets_a_genre_and_a_mood_and_what_follows_the_tag_stays() {
    for junk in [1000, 60_000] {
        let before = mp3_with_junk(junk);
        let (after, genre, mood) = genre_and_mood(before.clone()).expect("writes");
        assert_eq!(
            (genre.as_deref(), mood.as_deref()),
            (Some(GENRE), Some(MOOD))
        );
        assert!(after.ends_with(&before[tag_len(&before)..]));
    }
}

#[test]
fn a_flac_behind_an_id3_tag_gets_a_genre_and_a_mood_and_the_tag_in_front_stays_as_it_is() {
    let (before, len) = flac_behind_id3();
    let (after, genre, mood) = genre_and_mood(before.clone()).expect("writes");
    assert_eq!(&after[..len], &before[..len]);
    assert_eq!(&after[len..len + 4], b"fLaC");
    assert_eq!(
        (genre.as_deref(), mood.as_deref()),
        (Some(GENRE), Some(MOOD))
    );
}

#[test]
fn a_year_frame_with_two_values_is_still_there_byte_for_byte_after_a_genre_and_a_mood() {
    let title = support::text_body("Title");
    let year: &[u8] = b"\x002011\x002011\x00";
    let bytes = support::mp3_with_id3(4, &[("TIT2", &title), ("TDRC", year)], 16);
    let (after, genre, mood) = genre_and_mood(bytes).expect("writes");
    assert_eq!(
        (genre.as_deref(), mood.as_deref()),
        (Some(GENRE), Some(MOOD))
    );
    let tag = &after[..tag_len(&after)];
    assert!(tag.windows(year.len()).any(|w| w == year));
}

#[test]
fn a_second_id3v2_tag_behind_the_first_stops_a_genre_and_a_mood_and_stays_as_it_is() {
    // `lofty` reads both tags as one, the second one's values over the first's.
    let (front, behind) = (
        support::mp3_with_id3(4, &[("TCON", &support::text_body("House"))], 0),
        support::mp3_with_id3(4, &[("TCON", &support::text_body("Techno"))], 0),
    );
    let bytes = [&front[..tag_len(&front)], &behind[..]].concat();
    let error = genre_and_mood(bytes).expect_err("refused");
    assert!(matches!(error, TagsError::Unsupported(_)), "{error:?}");
}
