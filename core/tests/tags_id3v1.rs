//! An MP3 that carries an `ID3v1` tag next to its `ID3v2` tag (SPEC-tags, "A second tag in an MP3"): the
//! reader reads the `ID3v2` value first, a write into the `ID3v2` tag brings the `ID3v1` fields it changed
//! along where they can hold the value, and nothing else of the file changes. Found on 2026-12-18 in a
//! run over copies of real files: after the year was replaced, the reader still read the old year of
//! the `ID3v1` tag.

mod support;

use std::io::Cursor;

use lofty::ape::{ApeItem, ApeTag};
use lofty::config::WriteOptions;
use lofty::file::TaggedFileExt;
use lofty::tag::{ItemValue, TagExt};

use tiggidy_core::tags::{
    BasicTags, SongDetails, read_song_details_from, replace_basic_tags_to, write_basic_tags_to,
    write_names_to,
};

/// The 128 bytes of an `ID3v1` tag; a track number makes it v1.1; the comment is "keep me" (a
/// full 30 bytes without a track), the genre is 17 (Rock).
fn v1(title: &[u8], artist: &[u8], album: &[u8], year: &str, track: Option<u8>) -> Vec<u8> {
    let field = |text: &[u8], len: usize| {
        let mut bytes = text.to_vec();
        bytes.resize(len, 0);
        bytes
    };
    let mut tag = b"TAG".to_vec();
    tag.extend(field(title, 30));
    tag.extend(field(artist, 30));
    tag.extend(field(album, 30));
    tag.extend(field(year.as_bytes(), 4));
    match track {
        Some(n) => {
            tag.extend(field(b"keep me", 28));
            tag.extend([0, n]);
        }
        None => tag.extend(field(b"keep me, a comment of thirty by", 30)),
    }
    tag.push(17);
    assert_eq!(tag.len(), 128);
    tag
}

fn text_frames(frames: &[(&'static str, &str)], version: u8) -> Vec<u8> {
    let bodies: Vec<(&str, Vec<u8>)> = frames
        .iter()
        .map(|(id, text)| (*id, support::text_body(text)))
        .collect();
    let refs: Vec<(&str, &[u8])> = bodies.iter().map(|(id, b)| (*id, b.as_slice())).collect();
    support::mp3_with_id3(version, &refs, 64)
}

/// An MP3 whose `ID3v2` tag says the new-looking things and whose `ID3v1` tag says the old ones.
fn both_disagree(version: u8) -> Vec<u8> {
    let year = if version == 4 { "TDRC" } else { "TYER" };
    let mut bytes = text_frames(
        &[
            ("TIT2", "Title v2"),
            ("TPE1", "Artist v2"),
            ("TALB", "Album v2"),
            (year, "1999"),
            ("TRCK", "3"),
        ],
        version,
    );
    bytes.extend(v1(b"Title v1", b"Artist v1", b"Album v1", "1971", Some(9)));
    bytes
}

fn details(bytes: &[u8]) -> SongDetails {
    read_song_details_from(&mut Cursor::new(bytes.to_vec())).expect("reads")
}

fn tail(bytes: &[u8]) -> &[u8] {
    &bytes[bytes.len() - 128..]
}

fn text(field: &[u8]) -> String {
    let end = field.iter().position(|b| *b == 0).unwrap_or(field.len());
    field[..end].iter().map(|b| char::from(*b)).collect()
}

fn replaced(bytes: Vec<u8>, tags: &BasicTags) -> Vec<u8> {
    let mut cursor = Cursor::new(bytes);
    replace_basic_tags_to(&mut cursor, tags).expect("replaces");
    cursor.into_inner()
}

fn album_year_track(album: &str, year: u16, track: u32) -> BasicTags {
    BasicTags {
        album: Some(album.to_owned()),
        year: Some(year),
        track_number: Some(track),
        ..BasicTags::default()
    }
}

/// The audio: everything between the `ID3v2` tag and the `ID3v1` tag.
fn audio(bytes: &[u8]) -> Vec<u8> {
    let at = 10
        + bytes[6..10]
            .iter()
            .fold(0_usize, |acc, &b| (acc << 7) | usize::from(b));
    bytes[at..bytes.len() - 128].to_vec()
}

// --- reading -----------------------------------------------------------------------------------

#[test]
fn where_both_tags_have_a_value_the_id3v2_one_is_read() {
    for version in [3, 4] {
        let read = details(&both_disagree(version));
        assert_eq!(read.tags.title.as_deref(), Some("Title v2"), "v2.{version}");
        assert_eq!(read.tags.artist.as_deref(), Some("Artist v2"));
        assert_eq!(read.tags.album.as_deref(), Some("Album v2"));
        assert_eq!(read.year, Some(1999), "v2.{version}");
        assert_eq!(read.track_number, Some(3));
    }
}

#[test]
fn a_field_the_id3v2_tag_lacks_is_read_from_the_id3v1_tag() {
    let mut bytes = text_frames(&[("TIT2", "Title v2")], 4);
    bytes.extend(v1(b"Title v1", b"Artist v1", b"Album v1", "1971", Some(9)));
    let read = details(&bytes);
    assert_eq!(read.tags.title.as_deref(), Some("Title v2"));
    assert_eq!(read.tags.artist.as_deref(), Some("Artist v1"));
    assert_eq!(read.tags.album.as_deref(), Some("Album v1"));
    assert_eq!(read.year, Some(1971));
    assert_eq!(read.track_number, Some(9));
}

#[test]
fn an_ape_tag_does_not_outrank_the_id3v2_tag() {
    let mut ape = ApeTag::new();
    for (key, value) in [("Year", "1955"), ("Title", "Title ape")] {
        ape.insert(ApeItem::new(key.to_owned(), ItemValue::Text(value.to_owned())).expect("item"));
    }
    let mut dumped = Vec::new();
    ape.dump_to(&mut dumped, WriteOptions::default())
        .expect("ape");
    let mut bytes = both_disagree(4);
    let id3v1 = bytes.split_off(bytes.len() - 128);
    let ape_len = dumped.len();
    bytes.extend(dumped);
    bytes.extend(id3v1);
    let tag_types: Vec<_> = lofty::probe::Probe::new(Cursor::new(bytes.clone()))
        .guess_file_type()
        .expect("guess")
        .read()
        .expect("probe")
        .tags()
        .iter()
        .map(lofty::tag::Tag::tag_type)
        .collect();
    assert!(
        tag_types.contains(&lofty::tag::TagType::Ape),
        "{tag_types:?}"
    );
    let read = details(&bytes);
    assert_eq!(read.year, Some(1999));
    assert_eq!(read.tags.title.as_deref(), Some("Title v2"));
    // A write leaves the `APEv2` tag as it is, whatever it says.
    let after = replaced(bytes.clone(), &album_year_track("New Album", 2005, 2));
    assert_eq!(details(&after).year, Some(2005));
    let ape_of = |all: &[u8]| all[all.len() - 128 - ape_len..all.len() - 128].to_vec();
    assert_eq!(ape_of(&after), ape_of(&bytes));
}

// --- writing -----------------------------------------------------------------------------------

#[test]
fn a_replaced_year_is_the_year_read_back_and_the_id3v1_tag_follows() {
    for version in [3, 4] {
        let before = both_disagree(version);
        let after = replaced(before.clone(), &album_year_track("New Album", 2005, 2));
        let read = details(&after);
        assert_eq!(read.year, Some(2005), "v2.{version}");
        assert_eq!(read.tags.album.as_deref(), Some("New Album"));
        assert_eq!(read.track_number, Some(2));
        let end = tail(&after);
        assert_eq!(text(&end[63..93]), "New Album");
        assert_eq!(&end[93..97], b"2005");
        assert_eq!(end[126], 2);
        // What the write did not touch stays, byte for byte.
        assert_eq!(&end[..63], &tail(&before)[..63]);
        assert_eq!(&end[97..126], &tail(&before)[97..126]);
        assert_eq!(end[127], 17);
        assert_eq!(audio(&after), audio(&before));
    }
}

#[test]
fn names_written_reach_the_id3v1_tag_too() {
    let before = both_disagree(4);
    let mut cursor = Cursor::new(before.clone());
    write_names_to(&mut cursor, Some("New Title"), Some("New Artist")).expect("names");
    let after = cursor.into_inner();
    let read = details(&after);
    assert_eq!(read.tags.title.as_deref(), Some("New Title"));
    assert_eq!(read.tags.artist.as_deref(), Some("New Artist"));
    let end = tail(&after);
    assert_eq!(text(&end[3..33]), "New Title");
    assert_eq!(text(&end[33..63]), "New Artist");
    assert_eq!(&end[63..], &tail(&before)[63..]);
    assert_eq!(audio(&after), audio(&before));
}

#[test]
fn a_value_longer_than_thirty_bytes_is_cut_in_the_id3v1_tag_only() {
    let long = "An album title that is far longer than ID3v1 can hold";
    let after = replaced(both_disagree(4), &album_year_track(long, 2005, 2));
    assert_eq!(details(&after).tags.album.as_deref(), Some(long));
    assert_eq!(text(&tail(&after)[63..93]), &long[..30]);
}

#[test]
fn a_value_id3v1_cannot_spell_is_written_empty_there() {
    // Owner, 2026-12-18, "B, leer": nothing false rather than something stale.
    let kana = "\u{30a2}\u{30eb}\u{30d0}\u{30e0}";
    let before = both_disagree(4);
    let tags = BasicTags {
        album: Some(kana.to_owned()),
        track_number: Some(300),
        ..BasicTags::default()
    };
    let after = replaced(before.clone(), &tags);
    let read = details(&after);
    // The reader reads the ID3v2 tag first: the emptied fields cost the bar nothing.
    assert_eq!(read.tags.album.as_deref(), Some(kana));
    assert_eq!(read.track_number, Some(300));
    let (old, new) = (tail(&before), tail(&after));
    assert_eq!(&new[63..93], &[0_u8; 30][..], "the album: 30 zero bytes");
    assert_eq!(&new[93..97], &old[93..97], "no year given: untouched");
    assert_eq!(new[126], 0, "a track over 255 in a v1.1 tag: none");
    assert_eq!(&new[..63], &old[..63], "title and artist untouched");
    assert_eq!(&new[97..126], &old[97..126], "comment stays");
    assert_eq!(new[127], old[127], "genre stays");
}

#[test]
fn a_name_id3v1_cannot_spell_is_written_empty_and_the_other_one_follows() {
    let before = both_disagree(4);
    let mut cursor = Cursor::new(before.clone());
    write_names_to(&mut cursor, Some("\u{30a2}\u{30eb}"), Some("New Artist")).expect("names");
    let after = cursor.into_inner();
    assert_eq!(&tail(&after)[3..33], &[0_u8; 30][..]);
    assert_eq!(text(&tail(&after)[33..63]), "New Artist");
    assert_eq!(
        details(&after).tags.title.as_deref(),
        Some("\u{30a2}\u{30eb}")
    );
}

#[test]
fn an_id3v1_tag_that_was_emptied_does_not_hide_the_value_of_the_id3v2_tag() {
    let kana = "\u{30a2}\u{30eb}\u{30d0}\u{30e0}";
    let tags = BasicTags {
        album: Some(kana.to_owned()),
        ..BasicTags::default()
    };
    let after = replaced(both_disagree(3), &tags);
    let read = details(&after);
    assert_eq!(read.tags.album.as_deref(), Some(kana));
    assert_eq!(read.tags.title.as_deref(), Some("Title v2"));
}

#[test]
fn latin_one_letters_are_written_as_latin_one() {
    let after = replaced(
        both_disagree(4),
        &album_year_track("Caf\u{e9} del Mar", 2005, 2),
    );
    assert_eq!(&tail(&after)[63..75], b"Caf\xe9 del Mar");
    assert_eq!(
        details(&after).tags.album.as_deref(),
        Some("Caf\u{e9} del Mar")
    );
}

#[test]
fn a_track_has_no_place_in_an_id3v1_tag_whose_comment_uses_all_thirty_bytes() {
    let mut bytes = both_disagree(4);
    let len = bytes.len();
    bytes.truncate(len - 128);
    bytes.extend(v1(b"Title v1", b"Artist v1", b"Album v1", "1971", None));
    let before = bytes.clone();
    let after = replaced(bytes, &album_year_track("New Album", 2005, 2));
    assert_eq!(details(&after).track_number, Some(2));
    assert_eq!(
        &tail(&after)[97..],
        &tail(&before)[97..],
        "comment and genre stay"
    );
    assert_eq!(&tail(&after)[93..97], b"2005");
}

#[test]
fn a_file_without_an_id3v1_tag_does_not_get_one() {
    let mut bytes = both_disagree(4);
    let len = bytes.len();
    bytes.truncate(len - 128);
    let after = replaced(bytes.clone(), &album_year_track("New Album", 2005, 2));
    assert_ne!(&tail(&after)[..3], b"TAG");
    assert_eq!(audio_end(&after), audio_end(&bytes));
}

fn audio_end(bytes: &[u8]) -> Vec<u8> {
    bytes[bytes.len() - 600..].to_vec()
}

#[test]
fn a_file_with_only_an_id3v1_tag_gets_an_id3v2_tag_and_keeps_the_id3v1_one() {
    let mut bytes = support::mp3();
    bytes.extend(v1(b"", b"", b"Old Album", "1971", Some(9)));
    let before = bytes.clone();
    let after = replaced(bytes, &album_year_track("New Album", 2005, 2));
    let read = details(&after);
    assert_eq!(read.year, Some(2005));
    assert_eq!(read.tags.album.as_deref(), Some("New Album"));
    assert_eq!(&tail(&after)[93..97], b"2005");
    assert_eq!(&tail(&after)[..3], b"TAG");
    assert_eq!(
        &after[after.len() - 128 - 400..after.len() - 128],
        &before[before.len() - 128 - 400..before.len() - 128]
    );
}

#[test]
fn a_fill_leaves_a_value_the_id3v1_tag_holds_and_writes_the_blank_ones() {
    let mut bytes = text_frames(&[("TIT2", "Title v2")], 4);
    bytes.extend(v1(b"", b"", b"Album v1", "", None));
    let tags = BasicTags {
        title: Some("Other".to_owned()),
        artist: Some("Artist new".to_owned()),
        album: Some("Album new".to_owned()),
        year: Some(2005),
        track_number: None,
        album_artist: None,
        disc_number: None,
    };
    let mut cursor = Cursor::new(bytes);
    write_basic_tags_to(&mut cursor, &tags).expect("fills");
    let after = cursor.into_inner();
    let read = details(&after);
    assert_eq!(
        read.tags.title.as_deref(),
        Some("Title v2"),
        "the title stays"
    );
    assert_eq!(
        read.tags.album.as_deref(),
        Some("Album v1"),
        "the album the file has stays"
    );
    assert_eq!(read.tags.artist.as_deref(), Some("Artist new"));
    assert_eq!(read.year, Some(2005));
    let end = tail(&after);
    assert_eq!(text(&end[33..63]), "Artist new");
    assert_eq!(text(&end[63..93]), "Album v1");
    assert_eq!(&end[93..97], b"2005");
}

#[test]
fn a_year_below_a_thousand_is_padded_with_zeros_in_the_id3v1_tag() {
    let after = replaced(both_disagree(4), &album_year_track("New Album", 900, 2));
    assert_eq!(&tail(&after)[93..97], b"0900");
    assert_eq!(details(&after).year, Some(900));
}

#[test]
fn an_id3v1_year_of_zero_is_no_year() {
    let mut bytes = text_frames(&[("TIT2", "Title v2")], 4);
    bytes.extend(v1(b"", b"", b"", "0000", None));
    assert_eq!(details(&bytes).year, None);
    let empty = tiggidy_core::tags::empty_basic_fields_of(&mut Cursor::new(bytes)).expect("reads");
    assert!(empty.contains(&tiggidy_core::tags::BarItem::Year));
}
