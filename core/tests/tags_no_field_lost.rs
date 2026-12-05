//! No field is lost by the write, in the formats without `ID3v2` (SPEC-tags, "No frame is lost
//! by the write"; finding G of the second review before release 1): Vorbis comments (FLAC, Ogg
//! Vorbis, Opus, Speex) and MP4 atoms are compared as the file has them, read raw, with what
//! would be written, so a field `lofty` drops while reading stops the write too.
//!
//! The files are assembled byte by byte: `lofty` cannot write the fields it drops.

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

/// The write is refused as `Unsupported` and the file is left byte for byte.
fn assert_refused(name: &str, bytes: &[u8]) {
    match write(bytes.to_vec()) {
        Ok(_) => panic!("{name}: written"),
        Err((error, after)) => {
            assert!(
                matches!(&error, TagsError::Unsupported(m) if m.contains("lose")),
                "{name}: {error:?}"
            );
            assert!(after == bytes, "{name}: the file changed");
        }
    }
}

/// The write goes through and the lyrics read back.
fn assert_written(name: &str, bytes: Vec<u8>) -> Vec<u8> {
    let after = write(bytes).unwrap_or_else(|(e, _)| panic!("{name}: {e:?}"));
    let tags = read_tags_from(&mut Cursor::new(after.clone())).expect("reads");
    assert!(tags.lyrics.synced.is_some(), "{name}: no lyrics");
    after
}

fn contains(haystack: &[u8], needle: &[u8]) -> bool {
    haystack.windows(needle.len()).any(|w| w == needle)
}

fn flac_with_comments(entries: &[&[u8]]) -> Vec<u8> {
    support::flac_with_blocks(&[(4, &support::vorbis_comments(b"vendor", entries))])
}

type Build = fn(&[&[u8]]) -> Vec<u8>;

const VORBIS: [(&str, Build); 4] = [
    ("flac", flac_with_comments),
    ("ogg", support::ogg_vorbis_with),
    ("opus", support::opus_with),
    ("speex", support::speex_with),
];

#[test]
fn a_comment_lofty_drops_while_reading_stops_the_write() {
    let dropped: [(&str, &[u8]); 5] = [
        ("no separator", b"NOSEPARATOR"),
        ("a key outside the allowed bytes", b"BAD~KEY=value"),
        ("a value that is not UTF-8", b"TITLE=\xff\xfe"),
        (
            "a picture that does not decode",
            b"METADATA_BLOCK_PICTURE=!!!",
        ),
        ("an old cover that does not decode", b"COVERART=!!!"),
    ];
    for (format, build) in VORBIS {
        for (case, entry) in dropped {
            assert_refused(&format!("{format}, {case}"), &build(&[b"ARTIST=a", entry]));
        }
    }
}

#[test]
fn comments_lofty_reads_whole_are_written_and_kept() {
    for (format, build) in VORBIS {
        let after = assert_written(
            format,
            build(&[b"ARTIST=a", b"artist=b", b"CUSTOM KEY=c", b"LYRICS=old"]),
        );
        for kept in [&b"ARTIST=a"[..], b"artist=b", b"CUSTOM KEY=c"] {
            assert!(contains(&after, kept), "{format}: {kept:?} lost");
        }
        assert!(
            !contains(&after, b"LYRICS=old"),
            "{format}: old lyrics stayed"
        );
    }
}

#[test]
fn a_track_number_with_its_total_is_written_back_as_it_was() {
    // `lofty` splits "3/12" into a track number and a total when it may convert; the write must
    // not rewrite the owner's fields.
    for (format, build) in VORBIS {
        let after = assert_written(format, build(&[b"TRACKNUMBER=3/12", b"DISCNUMBER=1/2"]));
        assert!(contains(&after, b"TRACKNUMBER=3/12"), "{format}");
        assert!(contains(&after, b"DISCNUMBER=1/2"), "{format}");
        assert!(!contains(&after, b"TRACKTOTAL"), "{format}");
    }
}

#[test]
fn a_flac_picture_block_lofty_cannot_read_stops_the_write() {
    let comments = support::vorbis_comments(b"vendor", &[b"ARTIST=a"]);
    let bytes = support::flac_with_blocks(&[(4, &comments), (6, b"\0\0\0\x03")]);
    assert_refused("picture block", &bytes);
}

#[test]
fn a_second_comment_block_of_a_flac_stops_the_write() {
    // `lofty` keeps the last `VORBIS_COMMENT` block and writes one: the first one's fields would go.
    let first = support::vorbis_comments(b"vendor", &[b"ARTIST=a"]);
    let second = support::vorbis_comments(b"vendor", &[b"TITLE=t"]);
    assert_refused(
        "two comment blocks",
        &support::flac_with_blocks(&[(4, &first), (4, &second)]),
    );
}

#[test]
fn a_flac_with_comments_and_a_picture_block_is_written() {
    // A picture block `lofty` reads: type 3, "image/png", no description, 1 x 1, 24 bit, no
    // palette, and four bytes of data.
    let mime = b"image/png";
    let picture = [
        &3_u32.to_be_bytes()[..],
        &u32::try_from(mime.len()).expect("short").to_be_bytes(),
        mime,
        &0_u32.to_be_bytes(),
        &1_u32.to_be_bytes(),
        &1_u32.to_be_bytes(),
        &24_u32.to_be_bytes(),
        &0_u32.to_be_bytes(),
        &4_u32.to_be_bytes(),
        b"\x89PNG",
    ]
    .concat();
    let comments = support::vorbis_comments(b"vendor", &[b"ARTIST=a"]);
    let after = assert_written(
        "flac with a picture",
        support::flac_with_blocks(&[(4, &comments), (6, &picture)]),
    );
    assert!(contains(&after, b"\x89PNG"));
}

fn utf8(text: &str) -> Vec<u8> {
    support::data_box(0, 1, text.as_bytes())
}

fn mp4_with(items: &[Vec<u8>]) -> Vec<u8> {
    support::mp4_with_ilst(Some(items))
}

#[test]
fn an_mp4_atom_lofty_drops_while_reading_stops_the_write() {
    let name = support::ilst_item(*b"\xa9nam", &[utf8("Title")]);
    let dropped = [
        (
            "a value outside the well-known types",
            support::ilst_item(*b"\xa9ART", &[support::data_box(1, 1, b"A")]),
        ),
        (
            "a second value of a flag",
            support::ilst_item(
                *b"cpil",
                &[
                    support::data_box(0, 21, &[1]),
                    support::data_box(0, 21, &[0]),
                ],
            ),
        ),
        (
            "an album id that is not eight bytes",
            support::ilst_item(*b"plID", &[support::data_box(0, 21, &[0, 0, 0, 7])]),
        ),
    ];
    for (case, item) in dropped {
        assert_refused(case, &mp4_with(&[name.clone(), item]));
    }
}

#[test]
fn mp4_atoms_lofty_reads_whole_are_written_and_kept() {
    let freeform = support::ilst_item(
        *b"----",
        &[
            support::freeform_part(*b"mean", "com.apple.iTunes"),
            support::freeform_part(*b"name", "MOOD"),
            utf8("calm"),
        ],
    );
    let items = [
        support::ilst_item(*b"\xa9nam", &[utf8("Title")]),
        support::ilst_item(*b"\xa9ART", &[utf8("A"), utf8("B")]),
        freeform,
        support::ilst_item(*b"\xa9lyr", &[utf8("old")]),
    ];
    let after = assert_written("mp4", mp4_with(&items));
    for kept in [&b"Title"[..], b"MOOD", b"calm", b"A", b"B"] {
        assert!(contains(&after, kept), "{kept:?} lost");
    }
}

#[test]
fn an_empty_mp4_value_does_not_stop_the_write() {
    // A `data` box without content carries nothing; `lofty` leaves it out.
    let items = [support::ilst_item(
        *b"\xa9nam",
        &[utf8("Title"), support::data_box(0, 1, b"")],
    )];
    assert_written("empty value", mp4_with(&items));
}

#[test]
fn an_old_genre_next_to_a_genre_stays() {
    // `lofty` turns `gnre` into `©gen` when it may convert, and drops it when there is a `©gen`.
    let items = [
        support::ilst_item(*b"\xa9gen", &[utf8("Rock")]),
        support::ilst_item(*b"gnre", &[support::data_box(0, 0, &[0, 18])]),
    ];
    let after = assert_written("gnre", mp4_with(&items));
    assert!(contains(&after, b"gnre"));
    assert!(contains(&after, b"Rock"));
}

proptest! {
    #![proptest_config(ProptestConfig::with_cases(64))]

    /// Random comment entries never make the write panic, and a refused write changes nothing.
    #[test]
    fn random_comments_never_panic(
        entries in prop::collection::vec(prop::collection::vec(any::<u8>(), 0..40), 0..6),
        which in 0..4_usize,
    ) {
        let entries: Vec<&[u8]> = entries.iter().map(Vec::as_slice).collect();
        let bytes = VORBIS[which].1(&entries);
        if let Err((_, after)) = write(bytes.clone()) {
            prop_assert!(after == bytes);
        }
    }

    /// Random `ilst` contents never make the write panic, and a refused write changes nothing.
    #[test]
    fn random_ilst_never_panic(body in prop::collection::vec(any::<u8>(), 0..120)) {
        let bytes = mp4_with(&[body]);
        if let Err((_, after)) = write(bytes.clone()) {
            prop_assert!(after == bytes);
        }
    }

    /// Random bytes in a FLAC metadata block never make the write panic.
    #[test]
    fn random_flac_blocks_never_panic(
        body in prop::collection::vec(any::<u8>(), 0..120),
        kind in 1..8_u8,
    ) {
        let bytes = support::flac_with_blocks(&[(kind, &body)]);
        if let Err((_, after)) = write(bytes.clone()) {
            prop_assert!(after == bytes);
        }
    }
}
