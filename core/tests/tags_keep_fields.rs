//! Writing synced lyrics must leave every field the app does not own as it was: the native tag
//! (Vorbis comments, `ilst`, `ID3v2`) is compared before and after, field by field. The second
//! half is the read side: a song counts as synced when any lyrics field holds timestamped LRC.

mod support;

use std::borrow::Cow;
use std::io::Cursor;

use lofty::TextEncoding;
use lofty::aac::AacFile;
use lofty::config::{ParseOptions, WriteOptions};
use lofty::flac::FlacFile;
use lofty::id3::v2::{
    AttachedPictureFrame, ExtendedTextFrame, Frame, FrameId, Id3v2Tag, TextInformationFrame,
    UnsynchronizedTextFrame,
};
use lofty::mp4::{Atom, AtomData, AtomIdent, Ilst, Mp4File};
use lofty::mpeg::MpegFile;
use lofty::ogg::tag::VorbisComments;
use lofty::ogg::{OggPictureStorage, OpusFile, SpeexFile, VorbisFile};
use lofty::picture::{MimeType, Picture, PictureInformation, PictureType};
use lofty::prelude::*;
use tiggidy_core::tags::{
    TimedLine, lyrics_done, read_song_details_from, read_tags_from, write_synced_lyrics_to,
};

const LRC: &str = "[00:01.00]one\n[00:02.50]two\n";
const PLAIN_WITH_HEADERS: &str =
    "[ti:Song]\n[ar:Artist]\n[by:someone]\nfirst words\nsecond words\n";

/// A builder of an untagged test file.
type Builder = fn() -> Vec<u8>;

fn two_lines() -> Vec<TimedLine> {
    vec![
        TimedLine {
            start_ms: Some(1000),
            text: "one".to_owned(),
        },
        TimedLine {
            start_ms: Some(2500),
            text: "two".to_owned(),
        },
    ]
}

fn write(bytes: Vec<u8>) -> Vec<u8> {
    let mut cursor = Cursor::new(bytes);
    write_synced_lyrics_to(&mut cursor, &two_lines()).expect("writes");
    cursor.into_inner()
}

fn cover() -> Picture {
    Picture::unchecked(vec![0x89, b'P', b'N', b'G', 1, 2, 3])
        .pic_type(PictureType::CoverFront)
        .mime_type(MimeType::Png)
        .build()
}

// ---- Vorbis comments: FLAC, Ogg Vorbis, Opus -----------------------------------------------

/// Every field a Vorbis-comments file might carry, including look-alikes of the app's own.
const VORBIS_FIELDS: [(&str, &str); 17] = [
    ("TITLE", "Title"),
    ("ARTIST", "First Artist"),
    ("ARTIST", "Second Artist"),
    ("ESSENTIA_MOOD", "happy"),
    ("ESSENTIA_GENRE", "Rock---Hard Rock"),
    ("RELEASESTATUS", "official"),
    ("TOTALTRACKS", "12"),
    ("TRACKTOTAL", "12"),
    ("TOTALDISCS", "2"),
    ("DISCTOTAL", "2"),
    ("ORGANIZATION", "Some Records"),
    ("LABEL", "Other Records"),
    ("ORIGINALYEAR", "1999"),
    ("ORIGINALDATE", "1999-05-04"),
    ("UNSYNCEDLYRICS", PLAIN_WITH_HEADERS),
    ("LYRICS", PLAIN_WITH_HEADERS),
    ("MixedCaseKey", "kept"),
];

fn seed_vorbis(bytes: Vec<u8>) -> Vec<u8> {
    let mut tag = VorbisComments::new();
    tag.set_vendor("some encoder".to_owned());
    for (key, value) in VORBIS_FIELDS {
        tag.push(key.to_owned(), value.to_owned());
    }
    tag.insert_picture(cover(), Some(PictureInformation::default()))
        .expect("fits");
    let mut cursor = Cursor::new(bytes);
    tag.save_to(&mut cursor, WriteOptions::new())
        .expect("writes the seed");
    cursor.into_inner()
}

/// The native Vorbis comments of a FLAC, Ogg Vorbis or Opus file, the pictures included.
fn native_vorbis(bytes: &[u8]) -> VorbisComments {
    let options = ParseOptions::new();
    let mut reader = Cursor::new(bytes);
    if let Ok(mut flac) = FlacFile::read_from(&mut reader, options) {
        let mut tag = flac.vorbis_comments().cloned().unwrap_or_default();
        for (picture, info) in flac.pictures() {
            tag.insert_picture(picture.clone(), Some(*info))
                .expect("fits");
        }
        flac.remove_vorbis_comments();
        return tag;
    }
    if let Ok(file) = VorbisFile::read_from(&mut Cursor::new(bytes), options) {
        return file.vorbis_comments().clone();
    }
    if let Ok(file) = OpusFile::read_from(&mut Cursor::new(bytes), options) {
        return file.vorbis_comments().clone();
    }
    SpeexFile::read_from(&mut Cursor::new(bytes), options)
        .expect("a Vorbis-comments file")
        .vorbis_comments()
        .clone()
}

fn items_without_lyrics(tag: &VorbisComments) -> Vec<(String, String)> {
    tag.items()
        .filter(|(key, _)| !key.eq_ignore_ascii_case("LYRICS"))
        .map(|(key, value)| (key.to_owned(), value.to_owned()))
        .collect()
}

fn pictures(tag: &VorbisComments) -> Vec<(Vec<u8>, Option<PictureType>, Option<String>)> {
    tag.pictures()
        .iter()
        .map(|(picture, _)| {
            (
                picture.data().to_vec(),
                Some(picture.pic_type()),
                picture.mime_type().map(|m| m.as_str().to_owned()),
            )
        })
        .collect()
}

#[test]
fn vorbis_comments_formats_keep_every_field_the_app_does_not_own() {
    let cases: [(&str, Builder); 3] = [
        ("flac", support::flac),
        ("ogg", support::ogg_vorbis),
        ("opus", support::opus),
    ];
    for (name, build) in cases {
        let before = seed_vorbis(build());
        let after = write(before.clone());
        let (old, new) = (native_vorbis(&before), native_vorbis(&after));
        assert_eq!(
            items_without_lyrics(&new),
            items_without_lyrics(&old),
            "{name}: fields changed"
        );
        assert_eq!(
            new.get_all("LYRICS").collect::<Vec<_>>(),
            vec![LRC],
            "{name}: LYRICS"
        );
        assert_eq!(
            new.get("UNSYNCEDLYRICS"),
            Some(PLAIN_WITH_HEADERS),
            "{name}: the user's own field changed"
        );
        assert_eq!(new.vendor(), old.vendor(), "{name}: vendor");
        assert_eq!(pictures(&new), pictures(&old), "{name}: pictures");
        assert_eq!(pictures(&new).len(), 1, "{name}: the seed had a picture");
    }
}

// ---- MP4 -------------------------------------------------------------------------------------

fn freeform(name: &'static str, value: &str) -> Atom<'static> {
    Atom::new(
        AtomIdent::Freeform {
            mean: Cow::Borrowed("com.apple.iTunes"),
            name: Cow::Borrowed(name),
        },
        AtomData::UTF8(value.to_owned()),
    )
}

fn seed_mp4(bytes: Vec<u8>) -> Vec<u8> {
    let mut ilst = Ilst::new();
    ilst.insert(Atom::new(
        AtomIdent::Fourcc(*b"\xa9nam"),
        AtomData::UTF8("Title".to_owned()),
    ));
    let mut artists = Atom::new(
        AtomIdent::Fourcc(*b"\xa9ART"),
        AtomData::UTF8("First Artist".to_owned()),
    );
    artists.push_data(AtomData::UTF8("Second Artist".to_owned()));
    ilst.insert(artists);
    ilst.insert(freeform("ESSENTIA_MOOD", "happy"));
    ilst.insert(freeform("RELEASESTATUS", "official"));
    ilst.insert(freeform("UNSYNCEDLYRICS", PLAIN_WITH_HEADERS));
    ilst.insert(Atom::new(
        AtomIdent::Fourcc(*b"\xa9lyr"),
        AtomData::UTF8(PLAIN_WITH_HEADERS.to_owned()),
    ));
    ilst.insert(Atom::new(
        AtomIdent::Fourcc(*b"trkn"),
        AtomData::Unknown {
            code: lofty::mp4::DataType::Other(0),
            data: vec![0, 0, 0, 3, 0, 12, 0, 0],
        },
    ));
    ilst.insert_picture(cover());
    let mut cursor = Cursor::new(bytes);
    ilst.save_to(&mut cursor, WriteOptions::new())
        .expect("writes the seed");
    cursor.into_inner()
}

fn native_ilst(bytes: &[u8]) -> Ilst {
    Mp4File::read_from(&mut Cursor::new(bytes), ParseOptions::new())
        .expect("an MP4")
        .ilst()
        .cloned()
        .expect("has an ilst")
}

fn lyr() -> AtomIdent<'static> {
    AtomIdent::Fourcc(*b"\xa9lyr")
}

fn atoms_without_lyrics(ilst: &Ilst) -> Vec<Atom<'static>> {
    ilst.into_iter()
        .filter(|atom| *atom.ident() != lyr())
        .cloned()
        .collect()
}

#[test]
fn mp4_keeps_every_atom_the_app_does_not_own() {
    let before = seed_mp4(support::mp4());
    let after = write(before.clone());
    let (old, new) = (native_ilst(&before), native_ilst(&after));
    assert_eq!(atoms_without_lyrics(&new), atoms_without_lyrics(&old));
    let lyrics: Vec<_> = new.get(&lyr()).expect("©lyr").data().collect();
    assert_eq!(lyrics, vec![&AtomData::UTF8(LRC.to_owned())]);
    assert_eq!(new.pictures().expect("covr").count(), 1);
    assert!(new.get(&AtomIdent::Fourcc(*b"covr")).is_some());
}

// ---- ID3v2: MP3 and AAC ------------------------------------------------------------------------

fn uslt(language: [u8; 3], description: &str, content: &str) -> Frame<'static> {
    Frame::UnsynchronizedText(UnsynchronizedTextFrame::new(
        TextEncoding::UTF8,
        language,
        description.to_owned(),
        content.to_owned(),
    ))
}

fn seed_id3(bytes: Vec<u8>) -> Vec<u8> {
    let mut tag = Id3v2Tag::new();
    let text = |id: &'static str, value: &str| {
        Frame::Text(TextInformationFrame::new(
            FrameId::Valid(Cow::Borrowed(id)),
            TextEncoding::UTF8,
            value.to_owned(),
        ))
    };
    tag.insert(text("TIT2", "Title"));
    tag.insert(text("TPE1", "First Artist\0Second Artist"));
    tag.insert(Frame::UserText(ExtendedTextFrame::new(
        TextEncoding::UTF8,
        "ESSENTIA_MOOD",
        "happy",
    )));
    tag.insert(Frame::UserText(ExtendedTextFrame::new(
        TextEncoding::UTF8,
        "RELEASESTATUS",
        "official",
    )));
    tag.insert(uslt(*b"und", "", PLAIN_WITH_HEADERS));
    tag.insert(uslt(*b"eng", "other", "english words"));
    tag.insert(Frame::Picture(AttachedPictureFrame::new(
        TextEncoding::UTF8,
        cover(),
    )));
    let mut cursor = Cursor::new(bytes);
    tag.save_to(&mut cursor, WriteOptions::new())
        .expect("writes the seed");
    cursor.into_inner()
}

fn native_id3(bytes: &[u8]) -> Id3v2Tag {
    let options = ParseOptions::new();
    MpegFile::read_from(&mut Cursor::new(bytes), options)
        .ok()
        .and_then(|file| file.id3v2().cloned())
        .or_else(|| {
            AacFile::read_from(&mut Cursor::new(bytes), options)
                .ok()
                .and_then(|file| file.id3v2().cloned())
        })
        .expect("has an ID3v2 tag")
}

/// The frames the app does not own: everything but the `und` `USLT` without description and a
/// `SYLT` (written for MP3 only).
fn foreign_frames(tag: &Id3v2Tag) -> Vec<Frame<'static>> {
    tag.iter()
        .filter(|frame| match frame {
            Frame::UnsynchronizedText(u) => !(&u.language == b"und" && u.description.is_empty()),
            Frame::Binary(b) => b.id().as_str() != "SYLT",
            _ => true,
        })
        .cloned()
        .collect()
}

#[test]
fn id3v2_formats_keep_every_frame_the_app_does_not_own() {
    for (name, build) in [
        ("mp3", support::mp3 as fn() -> Vec<u8>),
        ("aac", support::aac),
    ] {
        let before = seed_id3(build());
        let after = write(before.clone());
        let (old, new) = (native_id3(&before), native_id3(&after));
        let kept = foreign_frames(&old);
        assert_eq!(kept.len(), 6, "{name}: the seed");
        assert_eq!(foreign_frames(&new), kept, "{name}: frames changed");
    }
}

// ---- reading: a song is synced when any lyrics field holds LRC ------------------------------

/// A FLAC with the same plain text (LRC header lines, no timestamps) in `LYRICS` and
/// `UNSYNCEDLYRICS`, as the phone had it.
fn flac_with_both_fields() -> Vec<u8> {
    seed_vorbis(support::flac())
}

fn flac_with(fields: &[(&str, &str)]) -> Vec<u8> {
    let mut tag = VorbisComments::new();
    for (key, value) in fields {
        tag.push((*key).to_owned(), (*value).to_owned());
    }
    let mut cursor = Cursor::new(support::flac());
    tag.save_to(&mut cursor, WriteOptions::new())
        .expect("writes");
    cursor.into_inner()
}

#[test]
fn a_flac_with_plain_text_in_both_fields_reads_as_synced_after_the_write() {
    let before = flac_with_both_fields();
    let state = read_tags_from(&mut Cursor::new(before.clone()))
        .expect("reads")
        .lyrics;
    assert_eq!(state.synced, None);
    assert_eq!(state.plain.as_deref(), Some(PLAIN_WITH_HEADERS));
    assert!(!lyrics_done(&state, None));

    let after = write(before);
    let details = read_song_details_from(&mut Cursor::new(after.clone())).expect("reads");
    assert_eq!(details.tags.lyrics.synced, Some(two_lines()));
    assert!(lyrics_done(&details.tags.lyrics, None));
    // The user's plain text stays available as plain.
    assert_eq!(
        details.tags.lyrics.plain.as_deref(),
        Some(PLAIN_WITH_HEADERS)
    );
    let again = read_tags_from(&mut Cursor::new(write(after))).expect("reads");
    assert_eq!(again.lyrics.synced, Some(two_lines()));
}

#[test]
fn lrc_only_in_unsyncedlyrics_reads_as_synced() {
    let bytes = flac_with(&[("UNSYNCEDLYRICS", LRC)]);
    let state = read_tags_from(&mut Cursor::new(bytes))
        .expect("reads")
        .lyrics;
    assert_eq!(state.synced, Some(two_lines()));
    assert_eq!(state.plain, None);
    assert!(lyrics_done(&state, None));
}

#[test]
fn lrc_in_lyrics_wins_over_lrc_in_unsyncedlyrics() {
    let bytes = flac_with(&[("UNSYNCEDLYRICS", "[00:09.00]stale\n"), ("LYRICS", LRC)]);
    let state = read_tags_from(&mut Cursor::new(bytes))
        .expect("reads")
        .lyrics;
    assert_eq!(state.synced, Some(two_lines()));
}

#[test]
fn header_lines_without_timestamps_are_not_synced() {
    let bytes = flac_with(&[("LYRICS", "[ti:Song]\n[ar:Artist]\n[by:me]\n")]);
    let state = read_tags_from(&mut Cursor::new(bytes))
        .expect("reads")
        .lyrics;
    assert_eq!(state.synced, None);
    assert!(!lyrics_done(&state, None));
    let bytes = flac_with(&[("UNSYNCEDLYRICS", PLAIN_WITH_HEADERS)]);
    let state = read_tags_from(&mut Cursor::new(bytes))
        .expect("reads")
        .lyrics;
    assert_eq!(state.synced, None);
    assert_eq!(state.plain.as_deref(), Some(PLAIN_WITH_HEADERS));
}

#[test]
fn id3v2_reads_lrc_from_any_uslt_frame() {
    for build in [support::mp3 as Builder, support::aac] {
        let mut tag = Id3v2Tag::new();
        tag.insert(uslt(*b"eng", "", PLAIN_WITH_HEADERS));
        tag.insert(uslt(*b"deu", "synced", LRC));
        let mut cursor = Cursor::new(build());
        tag.save_to(&mut cursor, WriteOptions::new())
            .expect("writes");
        let state = read_tags_from(&mut Cursor::new(cursor.into_inner()))
            .expect("reads")
            .lyrics;
        assert_eq!(state.synced, Some(two_lines()));
        assert_eq!(state.plain.as_deref(), Some(PLAIN_WITH_HEADERS));
    }
}

#[test]
fn mp4_reads_lrc_from_lyr_next_to_a_plain_unsyncedlyrics_atom() {
    let after = write(seed_mp4(support::mp4()));
    let state = read_tags_from(&mut Cursor::new(after))
        .expect("reads")
        .lyrics;
    assert_eq!(state.synced, Some(two_lines()));
}
