//! The `ID3v1` tag of an MP3 (SPEC-tags, "A second tag in an MP3"): the 128 bytes at the end of the
//! file. The app writes its tags into the `ID3v2` tag; where the file also has an `ID3v1` tag, the fields
//! the write changed are brought along, so that no player shows the old value, and bytes are patched
//! in place: nothing else of the tag changes, and a tag that is not there is not made.
//!
//! What `ID3v1` cannot hold is left as it was, never cut into something false: a text is
//! shortened to its 30 bytes (the format's own nature, as every tagger does), but one with a letter
//! outside Latin-1 stays out, a year needs four digits, and a track number needs `ID3v1.1`'s byte and
//! a value from 1 to 255. The reader reads the `ID3v2` value first, so a field left behind is not read.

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
    let year = tag[YEAR].iter().all(u8::is_ascii_digit);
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
        if let Some(bytes) = value.as_deref().and_then(latin1) {
            tag[range.clone()].fill(0);
            tag[range.start..range.start + bytes.len()].copy_from_slice(&bytes);
        }
    }
    if let Some(year) = tags.year.filter(|year| *year <= 9999) {
        tag[YEAR].copy_from_slice(format!("{year:04}").as_bytes());
    }
    // Only `ID3v1.1` has a place for the track: a comment of 30 bytes has none.
    let track = tags.track_number.and_then(|n| u8::try_from(n).ok());
    if let Some(track) = track.filter(|n| *n != 0 && tag[COMMENT_END] == 0) {
        tag[TRACK] = track;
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
}
