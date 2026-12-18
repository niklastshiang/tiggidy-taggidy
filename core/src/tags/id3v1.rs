//! The `ID3v1` tag of an MP3 (SPEC-tags, "A second tag in an MP3"): the 128 bytes at the end of the
//! file. The app writes its tags into the `ID3v2` tag; where the file also has an `ID3v1` tag, the fields
//! the write changed are brought along, so that no player shows the old value, and bytes are patched
//! in place: nothing else of the tag changes, and a tag that is not there is not made.
//!
//! What `ID3v1` cannot hold is emptied, never left stale and never cut into something false (owner,
//! 2026-12-18, "B, leer"): a text is shortened to its 30 bytes (the format's own nature, as every tagger
//! does), but one with a letter outside Latin-1 (or a zero byte) is written as 30 zero bytes, a year
//! above 9999 as four zero bytes, and a track number above 255 as none (byte 0) in a `ID3v1.1` tag; a
//! tag of `ID3v1.0` (a comment of 30 bytes) has no track field, so there is nothing to empty.
//! The reader reads the `ID3v2` value first, so an emptied field is not read; where `ID3v2` lacks the
//! field, an emptied one is missing, as it should be.

use std::io::SeekFrom;

use lofty::io::FileLike;

use super::bar::BarItem;
use super::basic::BasicTags;
use super::read::TagsError;

/// The length of the tag.
const LEN: usize = 128;
/// Where the fields lie in the tag: title, artist and album (30 bytes each), the year (4 digits),
/// the comment (30 bytes; in `ID3v1.1` 28, a zero, and the track number), the genre.
const TITLE: std::ops::Range<usize> = 3..33;
const ARTIST: std::ops::Range<usize> = 33..63;
const ALBUM: std::ops::Range<usize> = 63..93;
const YEAR: std::ops::Range<usize> = 93..97;
const COMMENT_END: usize = 125;
const TRACK: usize = 126;

fn io(error: &std::io::Error) -> TagsError {
    TagsError::Io(error.to_string())
}

/// The last 128 bytes of the file when they are an `ID3v1` tag, else `None`. The position of the
/// file is not kept.
fn read_tail<F: FileLike>(file: &mut F) -> Result<Option<[u8; LEN]>, TagsError> {
    let len = file.seek(SeekFrom::End(0)).map_err(|e| io(&e))?;
    let Some(start) = len.checked_sub(LEN as u64) else {
        return Ok(None);
    };
    file.seek(SeekFrom::Start(start)).map_err(|e| io(&e))?;
    let mut tag = [0_u8; LEN];
    file.read_exact(&mut tag).map_err(|e| io(&e))?;
    Ok(tag.starts_with(b"TAG").then_some(tag))
}

/// The basic fields the file's `ID3v1` tag holds a value in; none without such a tag. This is what
/// the reader falls back on where the `ID3v2` tag has nothing.
///
/// # Errors
///
/// `TagsError::Io` when the file cannot be read.
pub(super) fn held<F: FileLike>(file: &mut F) -> Result<Vec<BarItem>, TagsError> {
    let Some(tag) = read_tail(file)? else {
        return Ok(Vec::new());
    };
    let text = |range: std::ops::Range<usize>| tag[range].iter().any(|b| !matches!(b, 0 | b' '));
    let year = tag[YEAR].iter().all(u8::is_ascii_digit) && tag[YEAR] != *b"0000";
    let track = tag[COMMENT_END] == 0 && tag[TRACK] != 0;
    Ok([
        (BarItem::Title, text(TITLE)),
        (BarItem::Artist, text(ARTIST)),
        (BarItem::Album, text(ALBUM)),
        (BarItem::Year, year),
        (BarItem::TrackNumber, track),
    ]
    .into_iter()
    .filter_map(|(item, held)| held.then_some(item))
    .collect())
}

/// The text as `ID3v1` spells it: Latin-1, at most 30 bytes; `None` when a letter has no place
/// in Latin-1 (or is a zero byte), which ends a field.
fn latin1(text: &str) -> Option<Vec<u8>> {
    let mut bytes = text
        .trim()
        .chars()
        .map(|c| u8::try_from(u32::from(c)).ok().filter(|b| *b != 0))
        .collect::<Option<Vec<u8>>>()?;
    bytes.truncate(30);
    Some(bytes)
}

/// Brings the fields of `tags` that the file's `ID3v1` tag can hold into it. The audio and the rest of
/// the tag are not touched; a file without the tag stays without.
///
/// # Errors
///
/// `TagsError::Io` when the file cannot be read or written.
pub(super) fn follow<F: FileLike>(file: &mut F, tags: &BasicTags) -> Result<(), TagsError> {
    let Some(old) = read_tail(file)? else {
        return Ok(());
    };
    let mut tag = old;
    for (range, value) in [
        (TITLE, &tags.title),
        (ARTIST, &tags.artist),
        (ALBUM, &tags.album),
    ] {
        if let Some(value) = value.as_deref() {
            // A text that cannot be spelled is written empty: nothing false rather than stale.
            let bytes = latin1(value).unwrap_or_default();
            tag[range.clone()].fill(0);
            tag[range.start..range.start + bytes.len()].copy_from_slice(&bytes);
        }
    }
    if let Some(year) = tags.year {
        if year <= 9999 {
            tag[YEAR].copy_from_slice(format!("{year:04}").as_bytes());
        } else {
            tag[YEAR].fill(0);
        }
    }
    // Only `ID3v1.1` has a place for the track: a comment of 30 bytes has none, so there is
    // nothing to write or to empty. A number above 255 does not fit the byte: none.
    if let (Some(n), true) = (tags.track_number, tag[COMMENT_END] == 0) {
        tag[TRACK] = u8::try_from(n).unwrap_or(0);
    }
    if tag != old {
        let len = file.seek(SeekFrom::End(0)).map_err(|e| io(&e))?;
        file.seek(SeekFrom::Start(len - LEN as u64))
            .map_err(|e| io(&e))?;
        file.write_all(&tag).map_err(|e| io(&e))?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use std::io::Cursor;

    use super::*;

    fn tags() -> BasicTags {
        BasicTags {
            title: Some("T".to_owned()),
            year: Some(2000),
            ..BasicTags::default()
        }
    }

    #[test]
    fn a_file_shorter_than_the_tag_has_none() {
        let mut file = Cursor::new(vec![b'T'; 50]);
        assert_eq!(held(&mut file).expect("held"), Vec::new());
        follow(&mut file, &tags()).expect("follow");
        assert_eq!(file.into_inner(), vec![b'T'; 50]);
    }

    #[test]
    fn an_end_that_is_no_tag_is_left_alone() {
        let mut file = Cursor::new(vec![7_u8; 300]);
        assert_eq!(held(&mut file).expect("held"), Vec::new());
        follow(&mut file, &tags()).expect("follow");
        assert_eq!(file.into_inner(), vec![7_u8; 300]);
    }

    #[test]
    fn a_text_is_trimmed_cut_to_thirty_and_kept_out_when_it_is_not_latin_one() {
        assert_eq!(latin1("  ab "), Some(b"ab".to_vec()));
        assert_eq!(latin1(&"x".repeat(40)).map(|b| b.len()), Some(30));
        assert_eq!(latin1("a\u{30a2}"), None);
        assert_eq!(latin1("a\0b"), None);
        assert_eq!(latin1("\u{e9}"), Some(vec![0xE9]));
    }

    #[test]
    fn a_fresh_tag_holds_nothing_and_a_filled_one_what_it_has() {
        let mut tag = vec![0_u8; 300];
        tag.extend(b"TAG");
        tag.extend([0_u8; 125]);
        let mut file = Cursor::new(tag.clone());
        assert_eq!(held(&mut file).expect("held"), Vec::new());
        follow(&mut file, &tags()).expect("follow");
        let after = file.into_inner();
        assert_eq!(&after[after.len() - 128..][93..97], b"2000");
        assert_eq!(&after[after.len() - 128..][3..4], b"T");
        let mut file = Cursor::new(after);
        let items = held(&mut file).expect("held");
        assert!(items.contains(&BarItem::Title) && items.contains(&BarItem::Year));
        assert!(!items.contains(&BarItem::Album));
    }

    #[test]
    fn what_has_no_place_is_emptied_not_left_stale() {
        let mut tag = vec![0_u8; 300];
        tag.extend(b"TAG");
        tag.extend([b'x'; 30]);
        tag.extend([b'y'; 30]);
        tag.extend([b'z'; 30]);
        tag.extend(b"1999");
        tag.extend([b'c'; 28]);
        tag.extend([0, 7, 17]);
        let wanted = BasicTags {
            title: Some("a\0b".to_owned()),
            artist: Some("\u{30a2}".to_owned()),
            year: Some(10_000),
            track_number: Some(256),
            ..BasicTags::default()
        };
        let mut file = Cursor::new(tag);
        follow(&mut file, &wanted).expect("follow");
        let after = file.into_inner();
        let end = &after[after.len() - 128..];
        assert_eq!(&end[3..63], &[0_u8; 60][..]);
        assert_eq!(&end[63..93], &[b'z'; 30][..], "no album given");
        assert_eq!(&end[93..97], &[0_u8; 4][..], "a year above 9999 is empty");
        assert_eq!(end[126], 0, "a track over 255 is none");
        assert_eq!(end[127], 17);
    }

    #[test]
    fn a_v1_0_tag_has_no_track_to_empty() {
        let mut tag = vec![0_u8; 300];
        tag.extend(b"TAG");
        tag.extend([0_u8; 90]);
        tag.extend(b"1999");
        tag.extend([b'c'; 30]);
        tag.push(17);
        let before = tag.clone();
        let wanted = BasicTags {
            track_number: Some(256),
            ..BasicTags::default()
        };
        let mut file = Cursor::new(tag);
        follow(&mut file, &wanted).expect("follow");
        assert_eq!(file.into_inner(), before);
    }
}
