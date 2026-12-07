//! The "explicit" mark (SPEC-explicit 1 and 6, task tags-16): read from `rtng`,
//! `TXXX:ITUNESADVISORY` and the Vorbis comment `ITUNESADVISORY`; on writes 1, off removes the
//! field from every tag, and nothing else changes.

mod support;

use std::io::Cursor;

use tiggidy_core::tags::{
    BasicTags, TagsError, TimedLine, read_song_details_from, write_basic_tags_to,
    write_explicit_to, write_synced_lyrics_to,
};

fn explicit(bytes: &[u8]) -> bool {
    read_song_details_from(&mut Cursor::new(bytes.to_vec()))
        .expect("reads")
        .explicit
}

fn title(bytes: &[u8]) -> Option<String> {
    read_song_details_from(&mut Cursor::new(bytes.to_vec()))
        .expect("reads")
        .tags
        .title
}

fn try_write(bytes: &[u8], on: bool) -> (Result<(), TagsError>, Vec<u8>) {
    let mut cursor = Cursor::new(bytes.to_vec());
    let result = write_explicit_to(&mut cursor, on);
    (result, cursor.into_inner())
}

fn write(bytes: &[u8], on: bool) -> Vec<u8> {
    let (result, written) = try_write(bytes, on);
    result.expect("writes");
    written
}

fn contains(bytes: &[u8], part: &[u8]) -> bool {
    bytes.windows(part.len()).any(|window| window == part)
}

/// The body of a `TXXX` frame in ISO-8859-1.
fn txxx(description: &str, value: &str) -> Vec<u8> {
    let mut body = vec![0];
    body.extend_from_slice(description.as_bytes());
    body.push(0);
    body.extend_from_slice(value.as_bytes());
    body
}

/// The body of a `TXXX` frame in UTF-16 with a byte order mark, little or big endian.
fn txxx_utf16(description: &str, value: &str, big: bool) -> Vec<u8> {
    let text = |text: &str| -> Vec<u8> {
        std::iter::once(0xFEFF)
            .chain(text.encode_utf16())
            .flat_map(|unit| {
                if big {
                    unit.to_be_bytes()
                } else {
                    unit.to_le_bytes()
                }
            })
            .collect()
    };
    let mut body = vec![1];
    body.extend(text(description));
    body.extend_from_slice(&[0, 0]);
    body.extend(text(value));
    body
}

/// An MP3 with a title, another `TXXX` and the mark's field, if there is a `value`.
fn mp3(version: u8, value: Option<&str>) -> Vec<u8> {
    let name = support::text_body("Title");
    let other = txxx("MOOD2", "1");
    let mark = value.map(|value| txxx("ITUNESADVISORY", value));
    let mut frames: Vec<(&str, &[u8])> = vec![("TIT2", &name), ("TXXX", &other)];
    if let Some(mark) = &mark {
        frames.push(("TXXX", mark));
    }
    support::mp3_with_id3(version, &frames, 64)
}

/// An AAC file behind the tag of `mp3`.
fn aac(value: Option<&str>) -> Vec<u8> {
    let tagged = mp3(4, value);
    let mut bytes = tagged[..tag_len(&tagged)].to_vec();
    bytes.extend(support::aac());
    bytes
}

/// The length of the `ID3v2` tag at the start of `bytes`, header included.
fn tag_len(bytes: &[u8]) -> usize {
    10 + bytes[6..10]
        .iter()
        .fold(0_usize, |acc, &b| (acc << 7) | usize::from(b))
}

/// Comments with a title, another field and the mark's, if there is a `value`.
fn comments(key: &str, value: Option<&str>) -> Vec<Vec<u8>> {
    let mut entries = vec![b"TITLE=Title".to_vec(), b"SOMETHING=1".to_vec()];
    entries.extend(value.map(|value| format!("{key}={value}").into_bytes()));
    entries
}

fn slices(entries: &[Vec<u8>]) -> Vec<&[u8]> {
    entries.iter().map(Vec::as_slice).collect()
}

fn flac(value: Option<&str>) -> Vec<u8> {
    let entries = comments("ITUNESADVISORY", value);
    let block = support::vorbis_comments(b"vendor", &slices(&entries));
    support::flac_with_blocks(&[(4, &block)])
}

/// `flac` behind an `ID3v2` tag with the title "Title" and the mark's field.
fn flac_behind_id3(comment: Option<&str>, frame: &str) -> Vec<u8> {
    let tagged = mp3(3, Some(frame));
    let mut bytes = tagged[..tag_len(&tagged)].to_vec();
    bytes.extend(flac(comment));
    bytes
}

/// An M4A with a title, another integer and `rtng`, if there is a `value`.
fn m4a(value: Option<u8>) -> Vec<u8> {
    let mut items = vec![
        support::ilst_item(*b"\xa9nam", &[support::data_box(0, 1, b"Title")]),
        support::ilst_item(*b"cpil", &[support::data_box(0, 21, &[1])]),
    ];
    items.extend(
        value.map(|value| support::ilst_item(*b"rtng", &[support::data_box(0, 21, &[value])])),
    );
    support::mp4_with_ilst(Some(&items))
}

/// Every format whose field holds text, with the mark's field set to `value`.
fn text_formats(value: Option<&str>) -> Vec<(&'static str, Vec<u8>)> {
    let entries = comments("ITUNESADVISORY", value);
    vec![
        ("mp3, ID3v2.3", mp3(3, value)),
        ("mp3, ID3v2.4", mp3(4, value)),
        ("aac", aac(value)),
        ("flac", flac(value)),
        ("ogg vorbis", support::ogg_vorbis_with(&slices(&entries))),
        ("opus", support::opus_with(&slices(&entries))),
        ("speex", support::speex_with(&slices(&entries))),
    ]
}

/// Every format with the mark's field set to the number `value`.
fn formats(value: Option<u8>) -> Vec<(&'static str, Vec<u8>)> {
    let text = value.map(|value| value.to_string());
    let mut formats = text_formats(text.as_deref());
    formats.push(("m4a", m4a(value)));
    formats
}

#[test]
fn only_one_and_four_mean_explicit() {
    for (value, expected) in [(0, false), (1, true), (2, false), (4, true), (7, false)] {
        for (name, bytes) in formats(Some(value)) {
            assert_eq!(explicit(&bytes), expected, "{name}: {value}");
        }
    }
    for value in ["yes", "", "11", "1.0", "-1"] {
        for (name, bytes) in text_formats(Some(value)) {
            assert!(!explicit(&bytes), "{name}: {value:?}");
        }
    }
    for (name, bytes) in formats(None) {
        assert!(!explicit(&bytes), "{name}: no field");
    }
}

#[test]
fn spaces_around_the_number_and_the_names_case_do_not_matter() {
    for (name, bytes) in text_formats(Some(" 1 ")) {
        assert!(explicit(&bytes), "{name}");
    }
    let entries = comments("iTunesAdvisory", Some("1"));
    assert!(explicit(&support::opus_with(&slices(&entries))));
    let mark = txxx("iTunesAdvisory", "1");
    assert!(explicit(&support::mp3_with_id3(4, &[("TXXX", &mark)], 0)));
}

#[test]
fn the_formats_own_tag_decides_before_one_in_front() {
    assert!(explicit(&flac_behind_id3(Some("1"), "2")));
    assert!(!explicit(&flac_behind_id3(Some("2"), "1")));
    assert!(explicit(&flac_behind_id3(None, "1")));
    assert!(explicit(&flac_behind_id3(Some(" "), "1")));
}

#[test]
fn on_writes_one_whatever_was_there() {
    for value in [None, Some(0), Some(1), Some(2), Some(4), Some(7)] {
        for (name, bytes) in formats(value) {
            let written = write(&bytes, true);
            assert!(explicit(&written), "{name}: {value:?}");
            assert_eq!(title(&written).as_deref(), Some("Title"), "{name}");
        }
    }
    for (name, bytes) in text_formats(Some("yes")) {
        assert!(explicit(&write(&bytes, true)), "{name}");
    }
}

#[test]
fn what_is_written_is_the_number_one_in_the_formats_field() {
    let written = write(&m4a(Some(4)), true);
    let item = support::ilst_item(*b"rtng", &[support::data_box(0, 21, &[1])]);
    assert!(contains(&written, &item));
    assert!(contains(
        &write(&support::opus(), true),
        b"ITUNESADVISORY=1"
    ));
    let mark = [&[3_u8][..], b"ITUNESADVISORY\0", b"1"].concat();
    assert!(contains(&write(&mp3(4, Some("2")), true), &mark));
    assert!(contains(
        &write(&mp3(3, None), true),
        &txxx_utf16("ITUNESADVISORY", "1", false)
    ));
}

#[test]
fn a_song_without_any_tag_gets_the_mark_and_loses_it_again() {
    for (name, bytes) in [
        ("mp3", support::mp3()),
        ("aac", support::aac()),
        ("flac", support::flac()),
        ("ogg vorbis", support::ogg_vorbis()),
        ("opus", support::opus()),
        ("speex", support::speex()),
        ("m4a", support::mp4()),
    ] {
        assert!(!explicit(&write(&bytes, false)), "{name}");
        let on = write(&bytes, true);
        assert!(explicit(&on), "{name}");
        assert!(!explicit(&write(&on, false)), "{name}");
    }
}

#[test]
fn off_removes_the_field_and_nothing_else() {
    for value in [Some(1), Some(4), Some(2), None] {
        for (name, bytes) in formats(value) {
            let written = write(&bytes, false);
            assert!(!explicit(&written), "{name}: {value:?}");
            assert!(!contains(&written, b"ITUNESADVISORY"), "{name}: {value:?}");
            assert!(!contains(&written, b"rtng"), "{name}: {value:?}");
            assert_eq!(title(&written).as_deref(), Some("Title"), "{name}");
            let other: &[u8] = match name {
                "m4a" => b"cpil",
                "mp3, ID3v2.3" | "mp3, ID3v2.4" | "aac" => b"MOOD2",
                _ => b"SOMETHING=1",
            };
            assert!(contains(&written, other), "{name}: {value:?}");
        }
    }
}

#[test]
fn a_field_that_is_there_twice_becomes_one_or_none() {
    let twice = support::ogg_vorbis_with(&[b"ITUNESADVISORY=2", b"itunesadvisory=1"]);
    assert!(explicit(&write(&twice, true)));
    assert!(!explicit(&write(&twice, false)));

    let (first, second) = (txxx("ITUNESADVISORY", "2"), txxx("ItunesAdvisory", "1"));
    let twice = support::mp3_with_id3(4, &[("TXXX", &first), ("TXXX", &second)], 0);
    assert!(explicit(&write(&twice, true)));
    assert!(!explicit(&write(&twice, false)));

    let two = [1, 4].map(|value| support::data_box(0, 21, &[value]));
    let twice = support::mp4_with_ilst(Some(&[support::ilst_item(*b"rtng", &two)]));
    assert!(explicit(&write(&twice, true)));
    assert!(!explicit(&write(&twice, false)));
}

#[test]
fn the_field_goes_whatever_its_text_is_encoded_in() {
    for big in [false, true] {
        let mark = txxx_utf16("ITUNESADVISORY", "1", big);
        let bytes = support::mp3_with_id3(3, &[("TXXX", &mark)], 0);
        assert!(explicit(&bytes), "big endian: {big}");
        assert!(!explicit(&write(&bytes, false)), "big endian: {big}");
    }
}

#[test]
fn the_audio_stays_as_it_is() {
    let audio = support::mp3();
    for on in [true, false] {
        assert!(write(&mp3(3, Some("1")), on).ends_with(&audio));
    }
    let frames = support::flac()[42..].to_vec();
    for on in [true, false] {
        assert!(write(&flac(Some("1")), on).ends_with(&frames));
    }
}

#[test]
fn off_also_clears_the_tag_in_front_of_a_flac_and_leaves_the_rest_of_it() {
    let before = flac_behind_id3(Some("1"), "1");
    let len = tag_len(&before);
    let written = write(&before, false);
    assert!(!explicit(&written));
    assert!(!contains(&written, b"ITUNESADVISORY"));
    assert_eq!(tag_len(&written), len);
    assert_eq!(&written[len..len + 4], b"fLaC");
    // The frames before it are untouched, and zeros take the room it had.
    let frame = 10 + txxx("ITUNESADVISORY", "1").len();
    let kept = len - 64 - frame;
    assert_eq!(&written[..kept], &before[..kept]);
    assert!(written[kept..len].iter().all(|&byte| byte == 0));
}

#[test]
fn frames_behind_the_removed_one_in_front_of_a_flac_move_up() {
    for version in [3, 4] {
        let (mark, name) = (txxx("ITUNESADVISORY", "1"), support::text_body("In front"));
        let tagged = support::mp3_with_id3(version, &[("TXXX", &mark), ("TIT2", &name)], 5);
        let len = tag_len(&tagged);
        let mut bytes = tagged[..len].to_vec();
        bytes.extend(support::flac());
        let written = write(&bytes, false);
        assert!(!explicit(&written), "v2.{version}");
        assert_eq!(title(&written).as_deref(), Some("In front"), "v2.{version}");
        assert_eq!(tag_len(&written), len, "v2.{version}");
    }
}

#[test]
fn on_leaves_the_tag_in_front_of_a_flac_alone() {
    let before = flac_behind_id3(None, "2");
    let len = tag_len(&before);
    let written = write(&before, true);
    assert!(explicit(&written));
    assert_eq!(&written[..len], &before[..len]);
}

#[test]
fn a_tag_in_front_of_a_flac_that_cannot_be_edited_stops_the_write() {
    let mut bytes = flac_behind_id3(Some("1"), "1");
    // The "experimental" flag: lofty reads the tag, this module does not edit it.
    bytes[5] = 0x20;
    let (result, after) = try_write(&bytes, false);
    assert!(
        matches!(result, Err(TagsError::Unsupported(_))),
        "{result:?}"
    );
    assert_eq!(after, bytes);
}

#[test]
fn a_tag_in_front_of_a_flac_without_the_field_is_not_looked_into() {
    let tagged = support::mp3_with_id3(3, &[("TIT2", &support::text_body("Title"))], 8);
    let mut bytes = tagged[..tag_len(&tagged)].to_vec();
    bytes[5] = 0x20;
    let len = bytes.len();
    bytes.extend(flac(Some("1")));
    let written = write(&bytes, false);
    assert!(!explicit(&written));
    assert_eq!(&written[..len], &bytes[..len]);
}

#[test]
fn another_field_that_would_be_lost_still_stops_the_write() {
    // An entry without "=" is one lofty drops.
    let block = support::opus_with(&[b"ITUNESADVISORY=1", b"no equals sign"]);
    for on in [true, false] {
        let (result, after) = try_write(&block, on);
        assert!(
            matches!(result, Err(TagsError::Unsupported(_))),
            "{result:?}"
        );
        assert_eq!(after, block);
    }
}

#[test]
fn what_is_no_song_or_no_format_of_the_app_is_refused() {
    let (result, _) = try_write(b"not a song at all", true);
    assert!(
        matches!(result, Err(TagsError::Unreadable(_))),
        "{result:?}"
    );
    let mut wav = b"RIFF\x24\0\0\0WAVEfmt \x10\0\0\0\x01\0\x01\0".to_vec();
    wav.extend_from_slice(&[0x44, 0xAC, 0, 0, 0x88, 0x58, 1, 0, 2, 0, 16, 0]);
    wav.extend_from_slice(b"data\0\0\0\0");
    let (result, _) = try_write(&wav, true);
    assert!(
        matches!(result, Err(TagsError::Unsupported(_))),
        "{result:?}"
    );
}

#[test]
fn a_tag_of_version_two_in_front_of_a_flac_is_cleared_too() {
    let frame = |id: &[u8], body: &[u8]| {
        let size = u8::try_from(body.len()).expect("small");
        [id, &[0, 0, size], body].concat()
    };
    let mark = frame(b"TXX", &txxx("ITUNESADVISORY", "1"));
    let name = frame(b"TT2", &support::text_body("In front"));
    let len = u8::try_from(mark.len() + name.len()).expect("small");
    let mut bytes = [b"ID3\x02\0\0\0\0\0".as_slice(), &[len], &mark, &name].concat();
    bytes.extend(support::flac());
    assert!(explicit(&bytes));
    let written = write(&bytes, false);
    assert!(!explicit(&written));
    assert_eq!(title(&written).as_deref(), Some("In front"));
    assert_eq!(&written[10..10 + name.len()], name.as_slice());
}

#[test]
fn the_other_writes_keep_the_mark() {
    let lines = [TimedLine {
        start_ms: Some(1000),
        text: "one".to_owned(),
    }];
    let tags = BasicTags {
        album: Some("Album".to_owned()),
        ..BasicTags::default()
    };
    for (name, bytes) in formats(Some(1)) {
        let mut cursor = Cursor::new(bytes);
        write_synced_lyrics_to(&mut cursor, &lines).expect("writes the lyrics");
        cursor.set_position(0);
        write_basic_tags_to(&mut cursor, &tags).expect("writes the album");
        assert!(explicit(&cursor.into_inner()), "{name}");
    }
}
