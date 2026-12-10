//! The genre and the mood (SPEC-genre-mood 7, task tags-25): several values written as one,
//! joined by "; ", into `TCON`, `GENRE` and `©gen` for the genre and `TMOO` (`TXXX:MOOD` in
//! ID3v2.3), `MOOD` and `----:com.apple.iTunes:MOOD` for the mood, in place of every value the file
//! has; an old `gnre` goes, the comment "Essentia Mood" and everything else stay.

mod support;

use std::io::Cursor;

use tiggidy_core::tags::{
    SongDetails, TagsError, read_song_details_from, write_genre_to, write_mood_to,
};

const GENRES: [&str; 3] = ["Electronic", "Hardstyle", "Frenchcore"];
const MOODS: [&str; 2] = ["Energetic", "Dark"];
const JOINED_GENRES: &str = "Electronic; Hardstyle; Frenchcore";
const JOINED_MOODS: &str = "Energetic; Dark";

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum Field {
    Genre,
    Mood,
}

fn strings(values: &[&str]) -> Vec<String> {
    values.iter().map(|value| (*value).to_owned()).collect()
}

fn try_write(field: Field, bytes: &[u8], values: &[&str]) -> (Result<(), TagsError>, Vec<u8>) {
    let mut cursor = Cursor::new(bytes.to_vec());
    let values = strings(values);
    let result = match field {
        Field::Genre => write_genre_to(&mut cursor, &values),
        Field::Mood => write_mood_to(&mut cursor, &values),
    };
    (result, cursor.into_inner())
}

fn write(field: Field, bytes: &[u8], values: &[&str]) -> Vec<u8> {
    let (result, written) = try_write(field, bytes, values);
    result.expect("writes");
    written
}

fn details(bytes: &[u8]) -> SongDetails {
    read_song_details_from(&mut Cursor::new(bytes.to_vec())).expect("reads")
}

/// The details without the field that was written.
fn without(field: Field, bytes: &[u8]) -> SongDetails {
    let mut details = details(bytes);
    // The bitrate is the file's size over its length, and a field changes the size.
    details.file.audio_bitrate_kbps = None;
    match field {
        Field::Genre => details.genre = None,
        Field::Mood => details.mood = None,
    }
    details
}

fn value(field: Field, bytes: &[u8]) -> Option<String> {
    let details = details(bytes);
    match field {
        Field::Genre => details.genre,
        Field::Mood => details.mood,
    }
}

fn count(bytes: &[u8], part: &[u8]) -> usize {
    bytes.windows(part.len()).filter(|w| *w == part).count()
}

/// How often `part` is in `bytes`, whatever the case.
fn count_any_case(bytes: &[u8], part: &[u8]) -> usize {
    count(&bytes.to_ascii_uppercase(), &part.to_ascii_uppercase())
}

/// What a file has before the write.
#[derive(Clone, Copy)]
struct Before<'a> {
    genres: &'a [&'a str],
    moods: &'a [&'a str],
}

const NONE: Before<'static> = Before {
    genres: &[],
    moods: &[],
};
const ONE: Before<'static> = Before {
    genres: &["OldGenreA"],
    moods: &["OldMoodA"],
};
const SEVERAL: Before<'static> = Before {
    genres: &["OldGenreA", "OldGenreB", "OldGenreC"],
    moods: &["OldMoodA", "OldMoodB"],
};

fn old(field: Field, before: &Before<'_>) -> Vec<String> {
    match field {
        Field::Genre => strings(before.genres),
        Field::Mood => strings(before.moods),
    }
}

// ---------------------------------------------------------------------------------------------
// ID3v2
// ---------------------------------------------------------------------------------------------

/// The body of a `TXXX` frame in ISO-8859-1.
fn txxx(description: &str, value: &str) -> Vec<u8> {
    [&[0][..], description.as_bytes(), &[0], value.as_bytes()].concat()
}

/// The body of a text frame with several values, as v2.4 has them: separated by a zero byte.
fn several(values: &[&str]) -> Vec<u8> {
    support::text_body(&values.join("\0"))
}

/// The body of a `COMM` frame in ISO-8859-1, language "eng".
fn comment(description: &str, text: &str) -> Vec<u8> {
    [
        &[0][..],
        b"eng",
        description.as_bytes(),
        &[0],
        text.as_bytes(),
    ]
    .concat()
}

/// The body of an `APIC` frame: a front cover of bytes that are no picture, which nothing reads.
fn apic() -> Vec<u8> {
    [&[0][..], b"image/png\0", &[3], b"\0", b"PICTUREBYTES"].concat()
}

/// An MP3 with a title, another `TXXX`, the comment "Essentia Mood", a picture and the values of
/// `before` where the version keeps them: `TCON` and `TXXX:MOOD` in v2.3, `TCON` and `TMOO` in v2.4,
/// each one frame.
fn mp3(version: u8, before: &Before<'_>) -> Vec<u8> {
    let mut frames: Vec<(&str, Vec<u8>)> = vec![
        ("TIT2", support::text_body("Title")),
        ("TXXX", txxx("MOOD2", "1")),
        ("COMM", comment("Essentia Mood", "calm")),
        ("APIC", apic()),
    ];
    if version == 3 {
        // v2.3 has several values in one frame behind a slash.
        if !before.genres.is_empty() {
            frames.push(("TCON", support::text_body(&before.genres.join("/"))));
        }
        if !before.moods.is_empty() {
            frames.push(("TXXX", txxx("MOOD", &before.moods.join("/"))));
        }
    } else {
        if !before.genres.is_empty() {
            frames.push(("TCON", several(before.genres)));
        }
        if !before.moods.is_empty() {
            frames.push(("TMOO", several(before.moods)));
        }
    }
    let frames: Vec<(&str, &[u8])> = frames.iter().map(|(id, body)| (*id, &body[..])).collect();
    support::mp3_with_id3(version, &frames, 64)
}

/// The length of the `ID3v2` tag at the start of `bytes`, header included.
fn tag_len(bytes: &[u8]) -> usize {
    10 + bytes[6..10]
        .iter()
        .fold(0_usize, |acc, &b| (acc << 7) | usize::from(b))
}

/// The frames of the tag at the start of the file: id and body, read plainly (v2.3 or v2.4).
fn frames(bytes: &[u8]) -> Vec<(String, Vec<u8>)> {
    let version = bytes[3];
    let body = &bytes[10..tag_len(bytes)];
    let mut frames = Vec::new();
    let mut at = 0;
    while at + 10 <= body.len() && body[at] != 0 {
        let raw = &body[at + 4..at + 8];
        let len = if version == 4 {
            raw.iter()
                .fold(0_usize, |acc, &b| (acc << 7) | usize::from(b))
        } else {
            raw.iter()
                .fold(0_usize, |acc, &b| (acc << 8) | usize::from(b))
        };
        frames.push((
            String::from_utf8_lossy(&body[at..at + 4]).into_owned(),
            body[at + 10..at + 10 + len].to_vec(),
        ));
        at += 10 + len;
    }
    frames
}

/// The texts of a frame body: one per zero-terminated string, in ISO-8859-1, UTF-8 or UTF-16 with
/// a byte order mark.
fn texts(body: &[u8]) -> Vec<String> {
    let mut parts: Vec<String> = match body[0] {
        0 | 3 => body[1..]
            .split(|byte| *byte == 0)
            .map(|part| String::from_utf8_lossy(part).into_owned())
            .collect(),
        _ => {
            let units: Vec<u16> = body[1..]
                .chunks(2)
                .map(|pair| u16::from_le_bytes([pair[0], pair[1]]))
                .collect();
            units
                .split(|unit| *unit == 0)
                .map(|part| {
                    let part = part.strip_prefix(&[0xFEFF]).unwrap_or(part);
                    String::from_utf16_lossy(part)
                })
                .collect()
        }
    };
    if parts.last().is_some_and(String::is_empty) {
        parts.pop();
    }
    parts
}

/// The texts of every frame with `id`.
fn texts_of(bytes: &[u8], id: &str) -> Vec<Vec<String>> {
    frames(bytes)
        .iter()
        .filter(|(frame, _)| frame == id)
        .map(|(_, body)| texts(body))
        .collect()
}

/// The values of every `TXXX` named `name`.
fn user_texts(bytes: &[u8], name: &str) -> Vec<String> {
    texts_of(bytes, "TXXX")
        .into_iter()
        .filter(|parts| parts.first().is_some_and(|d| d.eq_ignore_ascii_case(name)))
        .flat_map(|parts| parts.into_iter().skip(1))
        .collect()
}

// ---------------------------------------------------------------------------------------------
// The other formats
// ---------------------------------------------------------------------------------------------

/// Comments with a title, another field, the comment "Essentia Mood" and a `GENRE` or `MOOD` per
/// value of `before`, the keys in changing case.
fn comments(before: &Before<'_>) -> Vec<Vec<u8>> {
    let mut entries = vec![
        b"TITLE=Title".to_vec(),
        b"SOMETHING=1".to_vec(),
        b"Essentia Mood=calm".to_vec(),
    ];
    for (at, genre) in before.genres.iter().enumerate() {
        let key = ["GENRE", "genre", "Genre"][at % 3];
        entries.push(format!("{key}={genre}").into_bytes());
    }
    for (at, mood) in before.moods.iter().enumerate() {
        let key = ["MOOD", "mood"][at % 2];
        entries.push(format!("{key}={mood}").into_bytes());
    }
    entries
}

fn slices(entries: &[Vec<u8>]) -> Vec<&[u8]> {
    entries.iter().map(Vec::as_slice).collect()
}

/// A picture block of type 3, "image/png", 1 x 1, 24 bit, no palette, `PICTUREBYTES`.
fn picture_block() -> Vec<u8> {
    let data = b"PICTUREBYTES";
    [
        &3_u32.to_be_bytes()[..],
        &9_u32.to_be_bytes(),
        b"image/png",
        &0_u32.to_be_bytes(),
        &1_u32.to_be_bytes(),
        &1_u32.to_be_bytes(),
        &24_u32.to_be_bytes(),
        &0_u32.to_be_bytes(),
        &u32::try_from(data.len()).expect("short").to_be_bytes(),
        data,
    ]
    .concat()
}

fn flac(before: &Before<'_>) -> Vec<u8> {
    let entries = comments(before);
    let block = support::vorbis_comments(b"vendor", &slices(&entries));
    support::flac_with_blocks(&[(4, &block), (6, &picture_block())])
}

/// A freeform item of iTunes' own namespace with a `data` box per value.
fn freeform(name: &str, values: &[&str]) -> Vec<u8> {
    let mut parts = vec![
        support::freeform_part(*b"mean", "com.apple.iTunes"),
        support::freeform_part(*b"name", name),
    ];
    parts.extend(values.iter().map(|v| support::data_box(0, 1, v.as_bytes())));
    support::ilst_item(*b"----", &parts)
}

/// An M4A with a title, another freeform item, "Essentia Mood", a cover and the values of
/// `before`; `gnre` is the old numeric genre (17: Rock) next to or in place of `©gen`.
fn m4a(before: &Before<'_>, gnre: bool) -> Vec<u8> {
    let mut items = vec![
        support::ilst_item(*b"\xa9nam", &[support::data_box(0, 1, b"Title")]),
        freeform("MOOD2", &["1"]),
        freeform("Essentia Mood", &["calm"]),
        support::ilst_item(*b"covr", &[support::data_box(0, 14, b"PICTUREBYTES")]),
    ];
    if !before.genres.is_empty() {
        let boxes: Vec<Vec<u8>> = before
            .genres
            .iter()
            .map(|genre| support::data_box(0, 1, genre.as_bytes()))
            .collect();
        items.push(support::ilst_item(*b"\xa9gen", &boxes));
    }
    if gnre {
        items.push(support::ilst_item(
            *b"gnre",
            &[support::data_box(0, 0, &[0, 18])],
        ));
    }
    if !before.moods.is_empty() {
        items.push(freeform("MOOD", before.moods));
    }
    support::mp4_with_ilst(Some(&items))
}

/// Every format the core writes, with the values of `before`.
fn formats(before: &Before<'_>) -> Vec<(&'static str, Vec<u8>)> {
    let entries = comments(before);
    let tagged = mp3(4, before);
    let aac = [&tagged[..tag_len(&tagged)], &support::aac()].concat();
    vec![
        ("mp3, ID3v2.3", mp3(3, before)),
        ("mp3, ID3v2.4", tagged),
        ("aac", aac),
        ("flac", flac(before)),
        ("ogg vorbis", support::ogg_vorbis_with(&slices(&entries))),
        ("opus", support::opus_with(&slices(&entries))),
        ("speex", support::speex_with(&slices(&entries))),
        ("m4a", m4a(before, false)),
    ]
}

// ---------------------------------------------------------------------------------------------
// The tests
// ---------------------------------------------------------------------------------------------

#[test]
fn every_format_gets_the_values_as_one_joined_by_a_semicolon_in_place_of_the_old_ones() {
    for (field, values, joined) in [
        (Field::Genre, &GENRES[..], JOINED_GENRES),
        (Field::Mood, &MOODS[..], JOINED_MOODS),
    ] {
        for before in [NONE, ONE, SEVERAL] {
            for (name, bytes) in formats(&before) {
                let case = format!("{field:?}, {name}, {} before", old(field, &before).len());
                let written = write(field, &bytes, values);
                assert_eq!(value(field, &written).as_deref(), Some(joined), "{case}");
                for gone in old(field, &before) {
                    assert_eq!(count(&written, gone.as_bytes()), 0, "{case}: {gone}");
                }
                // The other field and everything else the index reads are as they were.
                assert_eq!(without(field, &written), without(field, &bytes), "{case}");
            }
        }
    }
}

#[test]
fn a_single_value_is_written_as_it_is() {
    for (name, bytes) in formats(&SEVERAL) {
        for field in [Field::Genre, Field::Mood] {
            let written = write(field, &bytes, &["Hardstyle"]);
            assert_eq!(
                value(field, &written).as_deref(),
                Some("Hardstyle"),
                "{field:?}, {name}"
            );
        }
    }
}

#[test]
fn both_fields_can_be_written_one_after_the_other() {
    for (name, bytes) in formats(&SEVERAL) {
        let genre = write(Field::Genre, &bytes, &GENRES);
        let both = write(Field::Mood, &genre, &MOODS);
        let read = details(&both);
        assert_eq!(read.genre.as_deref(), Some(JOINED_GENRES), "{name}");
        assert_eq!(read.mood.as_deref(), Some(JOINED_MOODS), "{name}");
    }
}

#[test]
fn id3v23_gets_one_tcon_and_a_txxx_mood_and_no_tmoo() {
    for before in [NONE, ONE, SEVERAL] {
        let bytes = mp3(3, &before);
        let written = write(Field::Mood, &bytes, &MOODS);
        assert_eq!(written[3], 3, "stays v2.3");
        assert_eq!(texts_of(&written, "TMOO").len(), 0);
        assert_eq!(user_texts(&written, "MOOD"), [JOINED_MOODS]);
        // The other `TXXX` is still there.
        assert_eq!(user_texts(&written, "MOOD2"), ["1"]);
        let written = write(Field::Genre, &bytes, &GENRES);
        assert_eq!(written[3], 3, "stays v2.3");
        assert_eq!(texts_of(&written, "TCON"), [[JOINED_GENRES]]);
        // The mood the file had is where it was.
        assert_eq!(
            user_texts(&written, "MOOD").len(),
            usize::from(!before.moods.is_empty())
        );
    }
}

#[test]
fn two_frames_of_a_field_that_is_not_written_stop_an_id3v23_write_that_would_merge_them() {
    // `lofty` keeps one `TCON` and one `TXXX` per description: the write of the other field would
    // lose a frame, so it is refused and the file stays as it is.
    let title = support::text_body("Title");
    let (first, second) = (
        support::text_body("OldGenreA"),
        support::text_body("OldGenreB"),
    );
    let genres = [("TIT2", &title), ("TCON", &first), ("TCON", &second)];
    let bytes = support::mp3_with_id3(3, &genres.map(|(id, body)| (id, &body[..])), 32);
    let (result, after) = try_write(Field::Mood, &bytes, &MOODS);
    assert!(
        matches!(&result, Err(TagsError::Unsupported(m)) if m.contains("TCON")),
        "{result:?}"
    );
    assert!(after == bytes);
    // The write of the field itself puts one in place of both.
    let written = write(Field::Genre, &bytes, &GENRES);
    assert_eq!(texts_of(&written, "TCON"), [[JOINED_GENRES]]);
}

#[test]
fn id3v24_gets_one_tcon_and_a_tmoo_and_no_txxx_mood() {
    for before in [NONE, ONE, SEVERAL] {
        let bytes = mp3(4, &before);
        let written = write(Field::Mood, &bytes, &MOODS);
        assert_eq!(written[3], 4, "stays v2.4");
        assert_eq!(texts_of(&written, "TMOO"), [[JOINED_MOODS]]);
        assert_eq!(user_texts(&written, "MOOD").len(), 0);
        assert_eq!(user_texts(&written, "MOOD2"), ["1"]);
        let written = write(Field::Genre, &bytes, &GENRES);
        assert_eq!(texts_of(&written, "TCON"), [[JOINED_GENRES]]);
    }
}

#[test]
fn an_id3v2_mood_in_the_field_of_the_other_version_gives_way_to_the_one_of_its_own() {
    // A v2.4 tag with a `TXXX:MOOD` (any case): the `TMOO` comes, so that the tag does not say two
    // things.
    let old = txxx("Mood", "OldMoodA");
    let title = support::text_body("Title");
    let bytes = support::mp3_with_id3(4, &[("TIT2", &title), ("TXXX", &old)], 32);
    assert_eq!(details(&bytes).mood.as_deref(), Some("OldMoodA"));
    let written = write(Field::Mood, &bytes, &MOODS);
    assert_eq!(texts_of(&written, "TMOO"), [[JOINED_MOODS]]);
    assert_eq!(user_texts(&written, "MOOD").len(), 0);
    assert_eq!(details(&written).mood.as_deref(), Some(JOINED_MOODS));
    // A v2.3 tag that holds a `TMOO` is written as v2.4 (as every v2.4-only frame moves the tag):
    // the `TMOO` is replaced.
    let moo = support::text_body("OldMoodA");
    let bytes = support::mp3_with_id3(3, &[("TIT2", &title), ("TMOO", &moo)], 32);
    let written = write(Field::Mood, &bytes, &MOODS);
    assert_eq!(texts_of(&written, "TMOO"), [[JOINED_MOODS]]);
    assert_eq!(details(&written).mood.as_deref(), Some(JOINED_MOODS));
}

#[test]
fn a_mood_in_a_txxx_is_read_and_a_tmoo_comes_before_it() {
    let (txxx_mood, moo) = (txxx("MOOD", "FromTxxx"), support::text_body("FromTmoo"));
    for version in [3, 4] {
        let only = support::mp3_with_id3(version, &[("TXXX", &txxx_mood)], 0);
        assert_eq!(
            details(&only).mood.as_deref(),
            Some("FromTxxx"),
            "{version}"
        );
    }
    let both = support::mp3_with_id3(4, &[("TXXX", &txxx_mood), ("TMOO", &moo)], 0);
    assert_eq!(details(&both).mood.as_deref(), Some("FromTmoo"));
    // A blank one is no mood.
    let blank = txxx("MOOD", " ");
    let blank = support::mp3_with_id3(3, &[("TXXX", &blank)], 0);
    assert_eq!(details(&blank).mood, None);
}

#[test]
fn an_old_numeric_genre_goes_and_the_text_genre_stays_in_an_m4a() {
    for genres in [&["OldGenreA"][..], &[]] {
        let before = Before {
            genres,
            moods: &["OldMoodA"],
        };
        let bytes = m4a(&before, true);
        assert_eq!(count(&bytes, b"gnre"), 1);
        let written = write(Field::Genre, &bytes, &GENRES);
        assert_eq!(count(&written, b"gnre"), 0, "{genres:?}");
        assert_eq!(count(&written, b"\xa9gen"), 1, "{genres:?}");
        assert_eq!(count(&written, JOINED_GENRES.as_bytes()), 1, "{genres:?}");
        assert_eq!(details(&written).genre.as_deref(), Some(JOINED_GENRES));
        assert_eq!(count(&written, b"OldGenreA"), 0);
        // The mood write leaves the genre atoms as they are, `gnre` too.
        let moods = write(Field::Mood, &bytes, &MOODS);
        assert_eq!(count(&moods, b"gnre"), 1, "{genres:?}");
        assert_eq!(count(&moods, b"OldGenreA"), genres.len(), "{genres:?}");
    }
}

#[test]
fn the_mood_of_an_m4a_is_one_item_of_the_iphones_name_space() {
    let written = write(Field::Mood, &m4a(&SEVERAL, false), &MOODS);
    let item = freeform("MOOD", &[JOINED_MOODS]);
    assert_eq!(count(&written, &item), 1);
    // A freeform item of another name space holding the same name is replaced as well, so that the
    // file does not say two things.
    let others = support::ilst_item(
        *b"----",
        &[
            support::freeform_part(*b"mean", "org.example"),
            support::freeform_part(*b"name", "mood"),
            support::data_box(0, 1, b"OldMoodX"),
        ],
    );
    let bytes = support::mp4_with_ilst(Some(&[others]));
    assert_eq!(details(&bytes).mood, None);
    let written = write(Field::Mood, &bytes, &MOODS);
    assert_eq!(count(&written, b"OldMoodX"), 0);
    assert_eq!(details(&written).mood.as_deref(), Some(JOINED_MOODS));
}

#[test]
fn the_comment_essentia_mood_is_neither_read_nor_changed() {
    for (name, bytes) in formats(&NONE) {
        // Only the comment: no mood.
        assert_eq!(details(&bytes).mood, None, "{name}");
        for field in [Field::Genre, Field::Mood] {
            let written = write(field, &bytes, &["Hardstyle"]);
            assert_eq!(
                count_any_case(&written, b"Essentia Mood"),
                count_any_case(&bytes, b"Essentia Mood"),
                "{field:?}, {name}"
            );
            assert_eq!(count_any_case(&written, b"calm"), 1, "{field:?}, {name}");
        }
        let moods = write(Field::Mood, &bytes, &MOODS);
        assert_eq!(
            details(&moods).mood.as_deref(),
            Some(JOINED_MOODS),
            "{name}"
        );
    }
}

#[test]
fn every_other_frame_of_an_id3v2_tag_is_byte_for_byte_where_it_was() {
    for version in [3, 4] {
        for field in [Field::Genre, Field::Mood] {
            let bytes = mp3(version, &SEVERAL);
            let written = write(field, &bytes, &["Hardstyle"]);
            let ours = |id: &str, body: &[u8]| match field {
                Field::Genre => id == "TCON",
                Field::Mood => {
                    id == "TMOO" || (id == "TXXX" && texts(body)[0].eq_ignore_ascii_case("MOOD"))
                }
            };
            let others = |bytes: &[u8]| -> Vec<(String, Vec<u8>)> {
                frames(bytes)
                    .into_iter()
                    .filter(|(id, body)| !ours(id, body))
                    .collect()
            };
            assert_eq!(others(&written), others(&bytes), "v2.{version}, {field:?}");
        }
    }
}

#[test]
fn the_audio_stays_as_it_is() {
    for field in [Field::Genre, Field::Mood] {
        assert!(write(field, &mp3(3, &SEVERAL), &GENRES).ends_with(&support::mp3()));
        assert!(write(field, &mp3(4, &SEVERAL), &GENRES).ends_with(&support::mp3()));
        let flac_audio = &support::flac()[42..];
        assert!(write(field, &flac(&SEVERAL), &GENRES).ends_with(flac_audio));
        let tagged = mp3(4, &SEVERAL);
        let aac = [&tagged[..tag_len(&tagged)], &support::aac()].concat();
        assert!(write(field, &aac, &GENRES).ends_with(&support::aac()));
    }
}

#[test]
fn the_other_fields_and_pictures_of_the_vorbis_formats_and_the_m4a_stay() {
    for (name, bytes) in formats(&SEVERAL) {
        if name.starts_with("mp3") || name == "aac" {
            continue;
        }
        for field in [Field::Genre, Field::Mood] {
            let written = write(field, &bytes, &GENRES);
            for kept in [&b"Title"[..], b"PICTUREBYTES"] {
                assert_eq!(count(&written, kept), count(&bytes, kept), "{name}");
            }
            let other: &[u8] = if name == "m4a" {
                b"MOOD2"
            } else {
                b"SOMETHING=1"
            };
            assert_eq!(count_any_case(&written, other), 1, "{name}");
        }
    }
}

#[test]
fn several_values_of_the_other_field_stay_several() {
    // The genre write does not touch the moods, whatever their number.
    for (name, bytes) in formats(&SEVERAL) {
        let written = write(Field::Genre, &bytes, &GENRES);
        for mood in ["OldMoodA", "OldMoodB"] {
            assert_eq!(
                count(&written, mood.as_bytes()),
                count(&bytes, mood.as_bytes()),
                "{name}"
            );
        }
    }
}

#[test]
fn a_song_without_any_tag_gets_both() {
    for (name, bytes) in [
        ("mp3", support::mp3()),
        ("aac", support::aac()),
        ("flac", support::flac()),
        ("ogg vorbis", support::ogg_vorbis()),
        ("opus", support::opus()),
        ("speex", support::speex()),
        ("m4a", support::mp4()),
    ] {
        let genre = write(Field::Genre, &bytes, &GENRES);
        let both = write(Field::Mood, &genre, &MOODS);
        let read = details(&both);
        assert_eq!(read.genre.as_deref(), Some(JOINED_GENRES), "{name}");
        assert_eq!(read.mood.as_deref(), Some(JOINED_MOODS), "{name}");
    }
}

#[test]
fn writing_the_same_values_again_changes_no_byte() {
    for (name, bytes) in formats(&SEVERAL) {
        for field in [Field::Genre, Field::Mood] {
            // The first write may move a FLAC's picture block (lofty puts it after the comments);
            // from then on the file does not change.
            let once = write(field, &write(field, &bytes, &GENRES), &GENRES);
            let twice = write(field, &once, &GENRES);
            assert!(once == twice, "{field:?}, {name}");
        }
    }
}

#[test]
fn no_value_or_a_blank_one_is_nothing_to_write_and_changes_nothing() {
    for (name, bytes) in formats(&SEVERAL) {
        for field in [Field::Genre, Field::Mood] {
            for values in [&[][..], &[""], &["Rock", " "], &["\t"]] {
                let (result, after) = try_write(field, &bytes, values);
                assert_eq!(
                    result,
                    Err(TagsError::NothingToWrite),
                    "{field:?}, {name}, {values:?}"
                );
                assert!(after == bytes, "{field:?}, {name}, {values:?}");
            }
        }
    }
}

#[test]
fn another_field_that_would_be_lost_still_stops_the_write() {
    // An entry without "=" is one lofty drops.
    let bytes = support::opus_with(&[b"GENRE=OldGenreA", b"MOOD=OldMoodA", b"no equals sign"]);
    for field in [Field::Genre, Field::Mood] {
        let (result, after) = try_write(field, &bytes, &GENRES);
        assert!(
            matches!(result, Err(TagsError::Unsupported(_))),
            "{field:?}: {result:?}"
        );
        assert!(after == bytes, "{field:?}");
    }
    // The same for an `ID3v2` frame that `lofty` skips in a v2.3 tag: a text frame without a body.
    let title = support::text_body("Title");
    let skipped = support::mp3_with_id3(3, &[("TIT2", &title), ("TIT3", &[])], 16);
    for field in [Field::Genre, Field::Mood] {
        let (result, after) = try_write(field, &skipped, &GENRES);
        assert!(
            matches!(&result, Err(TagsError::Unsupported(m)) if m.contains("TIT3")),
            "{field:?}: {result:?}"
        );
        assert!(after == skipped, "{field:?}");
    }
}

#[test]
fn what_is_no_song_or_no_format_of_the_app_is_refused_and_unchanged() {
    for field in [Field::Genre, Field::Mood] {
        let (result, _) = try_write(field, b"not a song at all", &GENRES);
        assert!(
            matches!(result, Err(TagsError::Unreadable(_))),
            "{field:?}: {result:?}"
        );
        let mut wav = b"RIFF\x24\0\0\0WAVEfmt \x10\0\0\0\x01\0\x01\0".to_vec();
        wav.extend_from_slice(&[0x44, 0xAC, 0, 0, 0x88, 0x58, 1, 0, 2, 0, 16, 0]);
        wav.extend_from_slice(b"data\0\0\0\0");
        let (result, after) = try_write(field, &wav, &GENRES);
        assert!(
            matches!(result, Err(TagsError::Unsupported(_))),
            "{field:?}: {result:?}"
        );
        assert!(after == wav);
    }
}

#[test]
fn a_damaged_file_is_refused_and_left_as_it_is() {
    let mut cut = flac(&SEVERAL);
    cut.truncate(60);
    let mut cut_m4a = m4a(&SEVERAL, false);
    cut_m4a.truncate(cut_m4a.len() / 2);
    let mut cut_tag = mp3(4, &SEVERAL);
    cut_tag.truncate(40);
    for (name, bytes) in [("flac", cut), ("m4a", cut_m4a), ("mp3", cut_tag)] {
        for field in [Field::Genre, Field::Mood] {
            let (result, after) = try_write(field, &bytes, &GENRES);
            assert!(result.is_err(), "{field:?}, {name}");
            assert!(after == bytes, "{field:?}, {name}");
        }
    }
}

#[test]
fn an_mp3_with_a_second_id3v2_tag_is_refused_and_unchanged() {
    // `lofty` reads both tags as one, the second's values over the first's: a value written into
    // the first would not be the one read back.
    let front = mp3(4, &ONE);
    let front = &front[..tag_len(&front)];
    let behind = mp3(4, &SEVERAL);
    let behind = &behind[..tag_len(&behind)];
    let bytes = [front, behind, &support::mp3()].concat();
    for field in [Field::Genre, Field::Mood] {
        let (result, after) = try_write(field, &bytes, &GENRES);
        assert!(
            matches!(result, Err(TagsError::Unsupported(_))),
            "{field:?}: {result:?}"
        );
        assert!(after == bytes, "{field:?}");
    }
}

#[test]
fn a_flac_behind_an_id3_tag_gets_the_values_in_its_own_tag_and_the_tag_in_front_stays() {
    let front = mp3(3, &SEVERAL);
    let len = tag_len(&front);
    let bytes = [&front[..len], &flac(&ONE)[..]].concat();
    for (field, values, joined) in [
        (Field::Genre, &GENRES[..], JOINED_GENRES),
        (Field::Mood, &MOODS[..], JOINED_MOODS),
    ] {
        let written = write(field, &bytes, values);
        assert_eq!(&written[..len], &front[..len], "{field:?}");
        assert_eq!(value(field, &written).as_deref(), Some(joined), "{field:?}");
    }
}

// ---------------------------------------------------------------------------------------------
// Real names (review of tags-25)
// ---------------------------------------------------------------------------------------------

/// Names the app will write; each list is one write.
const NAME_LISTS: [&[&str]; 16] = [
    &["Rap/Hip Hop"],
    &["Funk / Soul"],
    &["Drum n Bass"],
    &["R&B"],
    &["Hip-Hop"],
    &["Chanson à texte"],
    &["Русский рок"],
    &["(Post) Punk"],
    &["Hardstyle", "Frenchcore", "Gabber"],
    &["17"],
    &["(17)"],
    &["RX"],
    &["CR"],
    &["(17)Rock"],
    &["Rap/Hip Hop", "Funk / Soul", "R&B"],
    &["((Weird"],
];

/// Whether ID3 would read `genre` as an old reference: only digits, "RX" or "CR", or digits in
/// brackets at the start. Written out again here, not taken from the core.
fn is_reference(genre: &str) -> bool {
    let digits = |s: &str| !s.is_empty() && s.bytes().all(|b| b.is_ascii_digit());
    let bracketed = genre
        .strip_prefix('(')
        .and_then(|rest| rest.split_once(')'));
    digits(genre)
        || genre == "RX"
        || genre == "CR"
        || bracketed.is_some_and(|(inside, _)| digits(inside) || inside == "RX" || inside == "CR")
}

#[test]
fn real_names_come_back_exactly_in_every_format() {
    let mut failures = Vec::new();
    for field in [Field::Genre, Field::Mood] {
        for before in [NONE, ONE, SEVERAL] {
            for (name, bytes) in formats(&before) {
                for list in NAME_LISTS {
                    let joined = list.join("; ");
                    let (result, written) = try_write(field, &bytes, list);
                    let case = format!(
                        "{field:?}, {name}, {} before, {joined:?}",
                        old(field, &before).len()
                    );
                    // An MP3 or AAC does not take a genre ID3 reads as an old reference: it is
                    // refused and the file stays; every other name goes into every format.
                    let id3 = name.starts_with("mp3") || name == "aac";
                    if field == Field::Genre && id3 && is_reference(&joined) {
                        if !matches!(result, Err(TagsError::Unsupported(_))) || written != bytes {
                            failures.push(format!("{case}: not refused as it should be"));
                        }
                        continue;
                    }
                    if let Err(e) = result {
                        failures.push(format!("{case}: write refused: {e:?}"));
                        continue;
                    }
                    let read = value(field, &written);
                    if read.as_deref() != Some(joined.as_str()) {
                        failures.push(format!("{case}: read {read:?}"));
                    }
                }
            }
        }
    }
    assert!(
        failures.is_empty(),
        "{} failures:\n{}",
        failures.len(),
        failures.join("\n")
    );
}

#[test]
fn one_value_is_stored_raw_in_the_id3v2_frames() {
    let mut failures = Vec::new();
    for version in [3_u8, 4] {
        for list in NAME_LISTS {
            let joined = list.join("; ");
            for field in [Field::Genre, Field::Mood] {
                if field == Field::Genre && is_reference(&joined) {
                    continue; // refused, see the test of the references
                }
                let written = write(field, &mp3(version, &SEVERAL), list);
                let stored: Vec<Vec<String>> = match (field, version) {
                    (Field::Genre, _) => texts_of(&written, "TCON"),
                    (Field::Mood, 4) => texts_of(&written, "TMOO"),
                    (Field::Mood, _) => vec![user_texts(&written, "MOOD")],
                };
                if stored != vec![vec![joined.clone()]] {
                    failures.push(format!(
                        "v2.{version} {field:?} {joined:?}: stored {stored:?}"
                    ));
                }
            }
        }
    }
    assert!(
        failures.is_empty(),
        "{} failures:\n{}",
        failures.len(),
        failures.join("\n")
    );
}

// ---------------------------------------------------------------------------------------------
// The version rule and the guard (review of tags-25)
// ---------------------------------------------------------------------------------------------

#[test]
fn the_mood_is_read_back_after_a_write_in_every_version_and_container() {
    let title = support::text_body("Title");
    let v24_only = support::text_body("Sort");
    let old_moo = txxx("MOOD", "OldMoodA");
    let mut cases: Vec<(String, Vec<u8>)> = Vec::new();
    for version in [3_u8, 4] {
        let tagged = support::mp3_with_id3(version, &[("TIT2", &title), ("TXXX", &old_moo)], 16);
        let aac = [&tagged[..tag_len(&tagged)], &support::aac()].concat();
        cases.push((format!("mp3 v2.{version}"), tagged));
        cases.push((format!("aac v2.{version}"), aac));
    }
    // A v2.3 tag with a v2.4-only frame is written as v2.4.
    let sorted = support::mp3_with_id3(3, &[("TIT2", &title), ("TSOA", &v24_only)], 16);
    let sorted_aac = [&sorted[..tag_len(&sorted)], &support::aac()].concat();
    cases.push(("mp3 v2.3 with TSOA".to_owned(), sorted));
    cases.push(("aac v2.3 with TSOA".to_owned(), sorted_aac));
    cases.push(("aac without a tag".to_owned(), support::aac()));
    for (name, bytes) in cases {
        let written = write(Field::Mood, &bytes, &MOODS);
        assert_eq!(
            value(Field::Mood, &written).as_deref(),
            Some(JOINED_MOODS),
            "{name}"
        );
        let again = write(Field::Mood, &written, &["Calm"]);
        assert_eq!(
            value(Field::Mood, &again).as_deref(),
            Some("Calm"),
            "{name} again"
        );
        if written.len() > 10 && &written[..3] == b"ID3" {
            let frames = frames(&written);
            let has = |id: &str| frames.iter().any(|(f, _)| f == id);
            assert_eq!(has("TMOO"), written[3] == 4, "{name}: TMOO only in v2.4");
        }
    }
}

#[test]
fn two_tcon_and_a_lowercase_txxx_mood_are_all_replaced_by_one_and_nothing_else_goes() {
    let title = support::text_body("Title");
    let (a, b) = (support::text_body("A"), support::text_body("B"));
    let (m1, m2, other) = (txxx("MOOD", "m1"), txxx("mood", "m2"), txxx("KEEP", "k"));
    let bytes = support::mp3_with_id3(
        4,
        &[
            ("TIT2", &title),
            ("TCON", &a),
            ("TCON", &b),
            ("TXXX", &m1),
            ("TXXX", &m2),
            ("TXXX", &other),
        ],
        16,
    );
    let genre = write(Field::Genre, &bytes, &GENRES);
    assert_eq!(texts_of(&genre, "TCON"), [[JOINED_GENRES]]);
    assert_eq!(user_texts(&genre, "KEEP"), ["k"]);
    assert_eq!(
        user_texts(&genre, "MOOD").len(),
        2,
        "genre write must not touch the moods"
    );
    // Two TCON would become one (lofty keeps one per id): the mood write is refused, file as it is.
    let (result, after) = try_write(Field::Mood, &bytes, &MOODS);
    assert!(
        matches!(&result, Err(TagsError::Unsupported(m)) if m.contains("TCON")),
        "{result:?}"
    );
    assert!(after == bytes);
    let once = write(Field::Genre, &bytes, &GENRES);
    let mood = write(Field::Mood, &once, &MOODS);
    assert_eq!(user_texts(&mood, "MOOD").len(), 0);
    assert_eq!(user_texts(&mood, "KEEP"), ["k"]);
    assert_eq!(texts_of(&mood, "TCON"), [[JOINED_GENRES]]);
}

#[test]
fn a_gnre_without_gen_goes_and_a_text_genre_comes() {
    let gnre = support::ilst_item(*b"gnre", &[support::data_box(0, 0, &[0, 18])]);
    let bytes = support::mp4_with_ilst(Some(&[gnre]));
    let written = write(Field::Genre, &bytes, &GENRES);
    assert_eq!(count(&written, b"gnre"), 0);
    assert_eq!(details(&written).genre.as_deref(), Some(JOINED_GENRES));
}

#[test]
fn a_refused_write_leaves_every_format_byte_identical() {
    // An empty list and a blank value, in every format and for both fields.
    for (name, bytes) in formats(&SEVERAL) {
        for field in [Field::Genre, Field::Mood] {
            for values in [&[][..], &["Ok", " "][..]] {
                let (result, after) = try_write(field, &bytes, values);
                assert!(result.is_err(), "{name} {field:?} {values:?}");
                assert!(after == bytes, "{name} {field:?} {values:?} changed");
            }
        }
    }
}

#[test]
fn names_with_digits_and_edge_spacing_come_back_exactly_in_every_format() {
    let lists: [&[&str]; 8] = [
        &["2 Step"],
        &["2-Step"],
        &["80s"],
        &["8-bit"],
        &["17 Hippies"],
        &[" Rock"],
        &["Rock "],
        &["Nu Metal", "(Alt) Rock"],
    ];
    let mut failures = Vec::new();
    for field in [Field::Genre, Field::Mood] {
        for (name, bytes) in formats(&SEVERAL) {
            for list in lists {
                let joined = list.join("; ");
                let (result, written) = try_write(field, &bytes, list);
                let read = result.as_ref().ok().and_then(|()| value(field, &written));
                if read.as_deref() != Some(joined.as_str()) {
                    failures.push(format!(
                        "{field:?}, {name}, {joined:?}: {result:?} read {read:?}"
                    ));
                }
            }
        }
    }
    assert!(
        failures.is_empty(),
        "{} failures:\n{}",
        failures.len(),
        failures.join("\n")
    );
}

// ---------------------------------------------------------------------------------------------
// The genre of an ID3v2 tag: its text as it is held, except an old reference
// ---------------------------------------------------------------------------------------------

/// An MP3 (v2.3 or v2.4) and an AAC whose tag has one `TCON` frame per body.
fn id3_with_genre_frames(version: u8, bodies: &[Vec<u8>]) -> Vec<(String, Vec<u8>)> {
    let title = support::text_body("Title");
    let mut frames: Vec<(&str, &[u8])> = vec![("TIT2", &title)];
    frames.extend(bodies.iter().map(|body| ("TCON", body.as_slice())));
    let mp3 = support::mp3_with_id3(version, &frames, 32);
    let aac = [&mp3[..tag_len(&mp3)], &support::aac()].concat();
    vec![
        (format!("mp3 v2.{version}"), mp3),
        (format!("aac v2.{version}"), aac),
    ]
}

#[test]
fn an_old_genre_reference_in_an_existing_file_reads_as_it_always_did() {
    // What the reader gave before tags-25's change, pinned: lofty's meaning of the reference, only
    // the first value of a field with several.
    for (text, expected) in [
        ("(17)", "Rock"),
        ("17", "Rock"),
        ("RX", "Remix"),
        ("CR", "Cover"),
        ("(RX)", "Remix"),
        ("(CR)", "Cover"),
        ("(17)Rock", "Rock"),
        ("(17)(18)", "Rock"),
        ("(17)Some Refinement", "Rock"),
        ("2020", "2020"),
        ("Rock", "Rock"),
        ("Foo\0Bar", "Foo"),
        ("Foo\0(17)", "Foo"),
        ("((Weird", "((Weird"),
    ] {
        for version in [3, 4] {
            for (name, bytes) in id3_with_genre_frames(version, &[support::text_body(text)]) {
                assert_eq!(
                    details(&bytes).genre.as_deref(),
                    Some(expected),
                    "{name}: {text:?}"
                );
            }
        }
    }
    // Two frames: lofty keeps the last one.
    let two = [support::text_body("(17)"), support::text_body("Pop")];
    for (name, bytes) in id3_with_genre_frames(3, &two) {
        assert_eq!(details(&bytes).genre.as_deref(), Some("Pop"), "{name}");
    }
    let two = [support::text_body("Foo"), support::text_body("(17)")];
    for (name, bytes) in id3_with_genre_frames(3, &two) {
        assert_eq!(details(&bytes).genre.as_deref(), Some("Rock"), "{name}");
    }
}

#[test]
fn a_genre_with_brackets_that_is_no_reference_is_read_as_the_tag_holds_it() {
    for text in ["(Post) Punk", "(Post)Punk", "(abc)", "( 17)", "(17", "(1a)"] {
        for version in [3, 4] {
            for (name, bytes) in id3_with_genre_frames(version, &[support::text_body(text)]) {
                assert_eq!(
                    details(&bytes).genre.as_deref(),
                    Some(text),
                    "{name}: {text:?}"
                );
            }
        }
    }
}

#[test]
fn a_genre_an_mp3_would_read_as_a_reference_is_refused_and_the_file_stays() {
    for list in [
        &["17"][..],
        &["(17)"],
        &["RX"],
        &["CR"],
        &["(RX)"],
        &["(CR)"],
        &["(17)Rock"],
        &["(17)", "Rock"],
        &["2020"],
    ] {
        for version in [3, 4] {
            for (name, bytes) in id3_with_genre_frames(version, &[support::text_body("Rock")]) {
                let (result, after) = try_write(Field::Genre, &bytes, list);
                assert!(
                    matches!(result, Err(TagsError::Unsupported(_))),
                    "{name}: {list:?}: {result:?}"
                );
                assert!(after == bytes, "{name}: {list:?}");
            }
        }
    }
    // A name that only has digits in it, or starts a list, is no reference.
    for list in [&["17 Hippies"][..], &["Rock", "17"], &["RX Bandit"]] {
        let bytes = mp3(4, &NONE);
        let written = write(Field::Genre, &bytes, list);
        assert_eq!(
            value(Field::Genre, &written),
            Some(list.join("; ")),
            "{list:?}"
        );
    }
}
