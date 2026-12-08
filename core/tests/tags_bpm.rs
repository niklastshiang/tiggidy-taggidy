//! The tempo (SPEC-tempo, task tags-18): written as a whole number into `TBPM`, `tmpo` and the
//! comment `BPM`, in place of every value the tag has, and nothing else changes.

mod support;

use std::io::Cursor;

use tiggidy_core::tags::{
    SongDetails, TagsError, bpm_is_open_in, read_song_details_from, write_bpm_to,
};

fn details(bytes: &[u8]) -> SongDetails {
    read_song_details_from(&mut Cursor::new(bytes.to_vec())).expect("reads")
}

fn bpm(bytes: &[u8]) -> Option<u32> {
    details(bytes).bpm
}

fn try_write(bytes: &[u8], bpm: u32) -> (Result<(), TagsError>, Vec<u8>) {
    let mut cursor = Cursor::new(bytes.to_vec());
    let result = write_bpm_to(&mut cursor, bpm);
    (result, cursor.into_inner())
}

fn write(bytes: &[u8], bpm: u32) -> Vec<u8> {
    let (result, written) = try_write(bytes, bpm);
    result.expect("writes");
    written
}

fn count(bytes: &[u8], part: &[u8]) -> usize {
    bytes
        .windows(part.len())
        .filter(|window| *window == part)
        .count()
}

/// The body of a `TXXX` frame in ISO-8859-1.
fn txxx(description: &str, value: &str) -> Vec<u8> {
    [&[0][..], description.as_bytes(), &[0], value.as_bytes()].concat()
}

/// What a file says before the write: a whole number, a decimal one, both or none.
const BEFORE: [(Option<&str>, Option<&str>); 5] = [
    (None, None),
    (Some("98"), None),
    (None, Some("97.6")),
    (Some("98"), Some("97.6")),
    (Some("0"), None),
];

/// An MP3 with a title, another `TXXX`, `TBPM` and `TXXX:bpm`.
fn mp3(version: u8, whole: Option<&str>, decimal: Option<&str>) -> Vec<u8> {
    let name = support::text_body("Title");
    let other = txxx("MOOD2", "1");
    let whole = whole.map(support::text_body);
    let decimal = decimal.map(|value| txxx("bpm", value));
    let mut frames: Vec<(&str, &[u8])> = vec![("TIT2", &name), ("TXXX", &other)];
    frames.extend(whole.iter().map(|body| ("TBPM", body.as_slice())));
    frames.extend(decimal.iter().map(|body| ("TXXX", body.as_slice())));
    support::mp3_with_id3(version, &frames, 64)
}

/// The length of the `ID3v2` tag at the start of `bytes`, header included.
fn tag_len(bytes: &[u8]) -> usize {
    10 + bytes[6..10]
        .iter()
        .fold(0_usize, |acc, &b| (acc << 7) | usize::from(b))
}

/// `rest` behind the tag of `mp3`.
fn behind_id3(whole: &str, rest: &[u8]) -> Vec<u8> {
    let tagged = mp3(3, Some(whole), None);
    [&tagged[..tag_len(&tagged)], rest].concat()
}

/// Comments with a title, another field and a `BPM` per value.
fn comments(whole: Option<&str>, decimal: Option<&str>) -> Vec<Vec<u8>> {
    let mut entries = vec![b"TITLE=Title".to_vec(), b"SOMETHING=1".to_vec()];
    entries.extend(decimal.map(|value| format!("bpm={value}").into_bytes()));
    entries.extend(whole.map(|value| format!("BPM={value}").into_bytes()));
    entries
}

fn flac(entries: &[&[u8]]) -> Vec<u8> {
    support::flac_with_blocks(&[(4, &support::vorbis_comments(b"vendor", entries))])
}

/// The iTunes freeform item `name`.
fn freeform(name: &str, value: &str) -> Vec<u8> {
    support::ilst_item(
        *b"----",
        &[
            support::freeform_part(*b"mean", "com.apple.iTunes"),
            support::freeform_part(*b"name", name),
            support::data_box(0, 1, value.as_bytes()),
        ],
    )
}

fn m4a(whole: Option<&str>, decimal: Option<(&str, &str)>) -> Vec<u8> {
    let mut items = vec![
        support::ilst_item(*b"\xa9nam", &[support::data_box(0, 1, b"Title")]),
        freeform("MOOD2", "1"),
    ];
    items.extend(whole.map(|value| {
        let number: i16 = value.parse().expect("a number");
        support::ilst_item(*b"tmpo", &[support::data_box(0, 21, &number.to_be_bytes())])
    }));
    items.extend(decimal.map(|(name, value)| freeform(name, value)));
    support::mp4_with_ilst(Some(&items))
}

/// Every format with the values given.
fn formats(whole: Option<&str>, decimal: Option<&str>) -> Vec<(&'static str, Vec<u8>)> {
    let entries = comments(whole, decimal);
    let entries: Vec<&[u8]> = entries.iter().map(Vec::as_slice).collect();
    let tagged = mp3(4, whole, decimal);
    let aac = [&tagged[..tag_len(&tagged)], &support::aac()].concat();
    vec![
        ("mp3, ID3v2.3", mp3(3, whole, decimal)),
        ("mp3, ID3v2.4", tagged),
        ("aac", aac),
        ("flac", flac(&entries)),
        ("ogg vorbis", support::ogg_vorbis_with(&entries)),
        ("opus", support::opus_with(&entries)),
        ("speex", support::speex_with(&entries)),
        ("m4a", m4a(whole, decimal.map(|value| ("BPM", value)))),
    ]
}

#[test]
fn a_field_without_a_value_with_0_or_with_a_range_is_open() {
    for (decimal, open) in [
        (None, true),
        (Some("0"), true),
        (Some("0.0"), true),
        (Some(" "), true),
        (Some("97.6"), false),
        (Some("120-130"), true),
        (Some("97.5 - 98.5 BPM"), true),
        (Some("120-"), false),
        (Some("120-fast"), false),
        (Some("0-130"), false),
        (Some("120-130-140"), false),
        (Some("120/60"), false),
        (Some("slow"), false),
    ] {
        for (name, bytes) in formats(None, decimal) {
            let found = bpm_is_open_in(&mut Cursor::new(bytes)).expect("reads");
            assert_eq!(found, open, "{name}: {decimal:?}");
        }
    }
    // The long dashes, which the MP3s' ISO-8859-1 here has no place for.
    for range in ["BPM=120–130", "BPM=120 — 130"] {
        let found = bpm_is_open_in(&mut Cursor::new(flac(&[range.as_bytes()])));
        assert_eq!(found, Ok(true), "{range}");
    }
    let small = m4a(None, Some(("bpm", "slow")));
    assert_eq!(bpm_is_open_in(&mut Cursor::new(small)), Ok(false));
    // An item of another program: the write would replace it, the generic tag does not know it.
    let others = support::ilst_item(
        *b"----",
        &[
            support::freeform_part(*b"mean", "org.example"),
            support::freeform_part(*b"name", "BPM"),
            support::data_box(0, 1, b"slow"),
        ],
    );
    let others = support::mp4_with_ilst(Some(&[others]));
    assert_eq!(bpm_is_open_in(&mut Cursor::new(others)), Ok(false));
    for (whole, open) in [("0", true), ("98", false)] {
        for (name, bytes) in formats(Some(whole), None) {
            let found = bpm_is_open_in(&mut Cursor::new(bytes)).expect("reads");
            assert_eq!(found, open, "{name}: {whole}");
        }
    }
}

#[test]
fn a_tempo_in_a_second_tag_is_not_open_because_only_the_first_is_written() {
    // Review of release 4: the second tag's 0 was read back instead of the number written, the
    // write failed its check, and the song's lyrics and cover went with it.
    let front = mp3(3, None, None);
    let front = &front[..tag_len(&front)];
    for value in ["0", "120-130"] {
        let two = [front, &mp3(3, Some(value), None)].concat();
        let found = bpm_is_open_in(&mut Cursor::new(two));
        assert_eq!(found, Ok(false), "{value}");
    }
    let without = [front, &mp3(3, None, None)].concat();
    assert_eq!(bpm_is_open_in(&mut Cursor::new(without)), Ok(true));
}

#[test]
fn a_range_gives_way_to_the_whole_number() {
    for (name, bytes) in formats(None, Some("120-130")) {
        let written = write(&bytes, 125);
        assert_eq!(bpm(&written), Some(125), "{name}");
        assert_eq!(count(&written, b"120-130"), 0, "{name}");
        assert_eq!(
            bpm_is_open_in(&mut Cursor::new(written)),
            Ok(false),
            "{name}"
        );
    }
}

#[test]
fn the_number_is_written_in_place_of_every_value() {
    for (whole, decimal) in BEFORE {
        for (name, bytes) in formats(whole, decimal) {
            let written = write(&bytes, 174);
            let case = format!("{name}: {whole:?} and {decimal:?}");
            let read = details(&written);
            assert_eq!(read.bpm, Some(174), "{case}");
            assert_eq!(read.tags.title.as_deref(), Some("Title"), "{case}");
            assert_eq!(count(&written, b"97.6"), 0, "{case}");
            let other: &[u8] = match name {
                "m4a" | "mp3, ID3v2.3" | "mp3, ID3v2.4" | "aac" => b"MOOD2",
                _ => b"SOMETHING=1",
            };
            assert_eq!(count(&written, other), 1, "{case}");
        }
    }
}

#[test]
fn what_is_written_is_one_whole_number_in_the_formats_field() {
    let written = write(&m4a(Some("98"), Some(("bpm", "97.6"))), 120);
    let item = support::ilst_item(*b"tmpo", &[support::data_box(0, 21, &[0, 120])]);
    assert_eq!(count(&written, &item), 1);
    assert_eq!(count(&written, b"tmpo"), 1);
    assert_eq!(count(&written, b"97.6"), 0);
    let twice = support::opus_with(&[b"BPM=98", b"Bpm=97.6", b"BPM=1"]);
    let written = write(&twice, 120);
    assert_eq!(count(&written, b"BPM=120"), 1);
    assert_eq!(count(&written.to_ascii_uppercase(), b"BPM="), 1);
    assert_eq!(count(&write(&mp3(4, Some("98"), None), 120), b"TBPM"), 1);
    let frame = [&[1, 0xFF, 0xFE][..], b"1\x002\x000\x00"].concat();
    assert_eq!(count(&write(&mp3(3, Some("98"), None), 120), &frame), 1);
}

#[test]
fn the_tempo_of_an_m4a_is_read_whatever_kind_of_number_it_is() {
    // The types 0 (not said), 21 (signed) and 22 (unsigned), in one, two and four bytes.
    for (kind, data, expected) in [
        (21, &[98][..], Some(98)),
        (21, &[0, 98], Some(98)),
        (21, &[0, 0, 0, 98], Some(98)),
        (0, &[0, 98], Some(98)),
        (22, &[1, 4], Some(260)),
        (21, &[0, 0], None),
        (21, &[0xFF, 0xFE], None),
        (0, &[0, 0, 0, 0, 98], None),
    ] {
        let item = support::ilst_item(*b"tmpo", &[support::data_box(0, kind, data)]);
        let bytes = support::mp4_with_ilst(Some(&[item]));
        assert_eq!(bpm(&bytes), expected, "type {kind}: {data:?}");
    }
    // Without a number above zero the decimal one counts.
    assert_eq!(bpm(&m4a(Some("0"), Some(("BPM", "97.6")))), Some(98));
    assert_eq!(bpm(&m4a(Some("120"), Some(("BPM", "97.6")))), Some(120));
}

#[test]
fn a_frame_that_is_there_twice_becomes_one() {
    let (first, second) = (support::text_body("98"), support::text_body("99"));
    let twice = support::mp3_with_id3(4, &[("TBPM", &first), ("TBPM", &second)], 0);
    let written = write(&twice, 120);
    assert_eq!(bpm(&written), Some(120));
    assert_eq!(count(&written, b"TBPM"), 1);
}

#[test]
fn a_song_without_any_tag_gets_the_number() {
    for (name, bytes) in [
        ("mp3", support::mp3()),
        ("aac", support::aac()),
        ("flac", support::flac()),
        ("ogg vorbis", support::ogg_vorbis()),
        ("opus", support::opus()),
        ("speex", support::speex()),
        ("m4a", support::mp4()),
    ] {
        assert_eq!(bpm(&write(&bytes, 20)), Some(20), "{name}");
    }
}

#[test]
fn the_audio_stays_as_it_is() {
    assert!(write(&mp3(3, Some("98"), None), 120).ends_with(&support::mp3()));
    assert!(write(&flac(&[b"BPM=98"]), 120).ends_with(&support::flac()[42..]));
}

#[test]
fn the_formats_own_tag_is_read_before_one_in_front() {
    // The tag in front stays as it is; the number written is still the one read back.
    let before = behind_id3("98", &flac(&[b"BPM=110.4"]));
    assert_eq!(bpm(&before), Some(110));
    let written = write(&before, 120);
    assert_eq!(bpm(&written), Some(120));
    let len = tag_len(&before);
    assert_eq!(&written[..len], &before[..len]);
    // One that has no tempo of its own has the one in front.
    assert_eq!(bpm(&behind_id3("98", &flac(&[b"BPM=0"]))), Some(98));
}

#[test]
fn a_number_that_is_no_tempo_is_refused() {
    let bytes = m4a(Some("98"), None);
    for number in [0, 32_768, u32::MAX] {
        let (result, after) = try_write(&bytes, number);
        assert!(
            matches!(result, Err(TagsError::Unsupported(_))),
            "{number}: {result:?}"
        );
        assert_eq!(after, bytes);
    }
    assert_eq!(bpm(&write(&bytes, 32_767)), Some(32_767));
}

#[test]
fn another_field_that_would_be_lost_still_stops_the_write() {
    // An entry without "=" is one lofty drops.
    let bytes = support::opus_with(&[b"BPM=98", b"no equals sign"]);
    let (result, after) = try_write(&bytes, 120);
    assert!(
        matches!(result, Err(TagsError::Unsupported(_))),
        "{result:?}"
    );
    assert_eq!(after, bytes);
}

#[test]
fn what_is_no_song_or_no_format_of_the_app_is_refused() {
    let (result, _) = try_write(b"not a song at all", 120);
    assert!(
        matches!(result, Err(TagsError::Unreadable(_))),
        "{result:?}"
    );
    let mut wav = b"RIFF\x24\0\0\0WAVEfmt \x10\0\0\0\x01\0\x01\0".to_vec();
    wav.extend_from_slice(&[0x44, 0xAC, 0, 0, 0x88, 0x58, 1, 0, 2, 0, 16, 0]);
    wav.extend_from_slice(b"data\0\0\0\0");
    let (result, _) = try_write(&wav, 120);
    assert!(
        matches!(result, Err(TagsError::Unsupported(_))),
        "{result:?}"
    );
}
