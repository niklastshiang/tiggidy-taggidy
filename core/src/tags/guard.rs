//! The guard of the write (SPEC-tags, "No frame is lost by the write"): before anything is saved,
//! what would be written is compared with what the file has, and a write that would lose a field
//! is not made.
//!
//! For `ID3v2` both sides are read raw, frame id by frame id, so that a frame `lofty` skipped or
//! cannot parse is seen too. The walk reads untrusted bytes: every access is bounds-checked and a
//! tag it cannot walk is `Unsupported`.

use std::collections::BTreeMap;
use std::io::Read;

use lofty::id3::v2::{upgrade_v2, upgrade_v3};

use super::raw::{ADVISORY_KEY, BPM_KEY, GAIN_KEY, MOOD_KEY, PEAK_KEY};
use super::read::TagsError;

/// The frames of v2.4 that v2.3 has no place for; `lofty` drops them when it writes v2.3.
pub(super) const V24_ONLY: [&str; 14] = [
    "TSOA", "TSOP", "TSOT", "TMOO", "TSST", "RVA2", "TDRL", "TDEN", "TDTG", "TPRO", "ASPI", "EQU2",
    "SEEK", "SIGN",
];

/// One frame of a raw tag: its id as written, and its body.
pub(super) struct RawFrame<'a> {
    pub id: String,
    pub body: &'a [u8],
    /// Whether the frame has no flags set (v2.2 has none): its body is then its plain content.
    pub plain: bool,
}

fn cannot_walk(why: &str) -> TagsError {
    TagsError::Unsupported(format!("the ID3 tag cannot be checked: {why}"))
}

/// The raw `ID3v2` tag at the start of the file (header, body), `None` when the file does not
/// start with one. Reads at most the size the header declares.
///
/// # Errors
///
/// `Unsupported` when the header is not one this module can walk, or the tag is cut short;
/// `Io` when reading fails.
pub(super) fn read_raw_tag<R: Read>(reader: &mut R) -> Result<Option<Vec<u8>>, TagsError> {
    let mut header = [0_u8; 10];
    let mut have = 0;
    while have < header.len() {
        match reader.read(&mut header[have..]) {
            Ok(0) => break,
            Ok(n) => have += n,
            Err(e) => return Err(TagsError::Io(e.to_string())),
        }
    }
    if have < header.len() || &header[..3] != b"ID3" {
        return Ok(None);
    }
    let size = synchsafe(&header[6..10]).ok_or_else(|| cannot_walk("the tag's size"))?;
    let mut tag = header.to_vec();
    reader
        .take(u64::from(size))
        .read_to_end(&mut tag)
        .map_err(|e| TagsError::Io(e.to_string()))?;
    if tag.len() != 10 + size as usize {
        return Err(cannot_walk("the tag is cut short"));
    }
    Ok(Some(tag))
}

/// A synchsafe integer: four bytes of seven bits; `None` when a byte uses the eighth.
fn synchsafe(bytes: &[u8]) -> Option<u32> {
    bytes.iter().try_fold(0_u32, |acc, &b| {
        (b < 0x80).then(|| (acc << 7) | u32::from(b))
    })
}

fn plain(bytes: &[u8]) -> usize {
    bytes
        .iter()
        .fold(0_usize, |acc, &b| (acc << 8) | usize::from(b))
}

/// The frames of a raw tag (header and body), in order.
///
/// # Errors
///
/// `Unsupported` for anything the walk cannot follow: an unknown version, unsynchronisation or
/// compression, a size that leaves the tag, an id that is not made of capitals and digits.
pub(super) fn walk(tag: &[u8]) -> Result<Vec<RawFrame<'_>>, TagsError> {
    let header = tag.get(..10).ok_or_else(|| cannot_walk("no header"))?;
    let version = header[3];
    let flags = header[5];
    if !(2..=4).contains(&version) {
        return Err(cannot_walk("an unknown version"));
    }
    // v2.2 has no extended header; its 0x40 is compression.
    if flags & 0x80 != 0 || (version == 2 && flags & 0x40 != 0) {
        return Err(cannot_walk("unsynchronisation or compression"));
    }
    let size = synchsafe(&header[6..10]).ok_or_else(|| cannot_walk("the tag's size"))? as usize;
    let body = tag
        .get(10..)
        .and_then(|rest| rest.get(..size))
        .ok_or_else(|| cannot_walk("the tag is cut short"))?;

    let mut at = 0_usize;
    if version >= 3 && flags & 0x40 != 0 {
        let raw = body
            .get(..4)
            .ok_or_else(|| cannot_walk("the extended header"))?;
        at = if version == 3 {
            plain(raw).checked_add(4)
        } else {
            synchsafe(raw).map(|n| n as usize)
        }
        .filter(|&n| n >= 4 && n <= body.len())
        .ok_or_else(|| cannot_walk("the extended header"))?;
    }

    let (id_len, header_len) = if version == 2 { (3, 6) } else { (4, 10) };
    let mut frames = Vec::new();
    while let Some(head) = body.get(at..).and_then(|rest| rest.get(..header_len)) {
        if head[0] == 0 {
            break; // padding
        }
        let id = &head[..id_len];
        if !id
            .iter()
            .all(|b| b.is_ascii_uppercase() || b.is_ascii_digit())
        {
            return Err(cannot_walk("a frame id"));
        }
        let size_bytes = &head[id_len..id_len + if version == 2 { 3 } else { 4 }];
        let len = match version {
            2 | 3 => plain(size_bytes),
            _ => synchsafe(size_bytes).ok_or_else(|| cannot_walk("a frame's size"))? as usize,
        };
        let start = at + header_len;
        let end = start
            .checked_add(len)
            .filter(|&end| end <= body.len())
            .ok_or_else(|| cannot_walk("a frame leaves the tag"))?;
        frames.push(RawFrame {
            id: String::from_utf8_lossy(id).into_owned(),
            body: &body[start..end],
            plain: version == 2 || head[8..10] == [0, 0],
        });
        at = end;
    }
    Ok(frames)
}

/// Whether a raw `USLT` or `SYLT` body is one the app writes: language `und`, empty description.
/// In a `SYLT` the timestamp format and the content type, one byte each, stand between the two.
fn is_ours_body(body: &[u8], sylt: bool) -> bool {
    let description = if sylt { 6 } else { 4 };
    let (Some(&encoding), Some(b"und"), Some(rest)) =
        (body.first(), body.get(1..4), body.get(description..))
    else {
        return false;
    };
    match encoding {
        0 | 3 => rest.first() == Some(&0),
        1 | 2 => {
            let rest = rest
                .strip_prefix(&[0xFF, 0xFE])
                .or_else(|| rest.strip_prefix(&[0xFE, 0xFF]))
                .unwrap_or(rest);
            rest.get(..2) == Some(&[0, 0])
        }
        _ => false,
    }
}

/// Whether a frame is the "explicit" mark's: a `TXXX` named `ITUNESADVISORY`, in any case.
fn is_advisory(frame: &RawFrame<'_>) -> bool {
    is_user_text(frame, ADVISORY_KEY)
}

/// Whether a frame holds a tempo: `TBPM`, or a `TXXX` named `BPM`, in any case.
fn is_bpm(frame: &RawFrame<'_>) -> bool {
    key(&frame.id) == "TBPM" || is_user_text(frame, BPM_KEY)
}

/// Whether a frame holds a mood: `TMOO`, or a `TXXX` named `MOOD`, in any case.
fn is_mood(frame: &RawFrame<'_>) -> bool {
    key(&frame.id) == "TMOO" || is_user_text(frame, MOOD_KEY)
}

/// Whether a frame holds the track gain or peak: a `TXXX` of that name, in any case.
fn is_loudness(frame: &RawFrame<'_>) -> bool {
    is_user_text(frame, GAIN_KEY) || is_user_text(frame, PEAK_KEY)
}

/// Whether a frame is a `TXXX` with this name (plain ASCII), in any case.
fn is_user_text(frame: &RawFrame<'_>, wanted: &str) -> bool {
    if upgrade_v2(&frame.id).unwrap_or(&frame.id) != "TXXX" {
        return false;
    }
    let Some((&encoding, text)) = frame.body.split_first() else {
        return false;
    };
    // The name is plain ASCII, so in UTF-16 one byte of each pair is zero.
    let name: Vec<u8> = match encoding {
        0 | 3 => text.iter().copied().take_while(|&byte| byte != 0).collect(),
        1 | 2 => text
            .as_chunks::<2>()
            .0
            .iter()
            .filter(|pair| !matches!(pair, [0xFF, 0xFE] | [0xFE, 0xFF]))
            .take_while(|pair| **pair != [0, 0])
            .flatten()
            .copied()
            .filter(|&byte| byte != 0)
            .collect(),
        _ => return false,
    };
    name.eq_ignore_ascii_case(wanted.as_bytes())
}

/// The raw tag (header and body) without the "explicit" mark's frames, as long as it was: what
/// stood behind them moves up and zeros fill the end.
///
/// # Errors
///
/// `Unsupported` for a tag with any flag set, or one the walk cannot follow.
pub(super) fn without_advisory(tag: &[u8]) -> Result<Vec<u8>, TagsError> {
    let frames = walk(tag)?;
    if tag[5] != 0 {
        return Err(cannot_walk("its flags"));
    }
    let header_len = if tag[3] == 2 { 6 } else { 10 };
    let mut kept = tag[..10].to_vec();
    let mut at = 10;
    for frame in &frames {
        let end = at + header_len + frame.body.len();
        if !is_advisory(frame) {
            kept.extend_from_slice(&tag[at..end]);
        }
        at = end;
    }
    kept.resize(tag.len(), 0);
    Ok(kept)
}

/// The id a frame is compared under: v2.2 and v2.3 ids are brought to their v2.4 names, and the
/// frames `lofty` merges or splits when it changes the version share one key.
fn key(id: &str) -> String {
    let upgraded = if id.len() == 3 {
        upgrade_v2(id)
    } else {
        upgrade_v3(id)
    }
    .unwrap_or(id);
    match upgraded {
        // The release time is one `TDRC` in `lofty` and up to three frames in v2.3.
        "TDRC" | "TDAT" | "TIME" => "TDRC",
        // Involved people and musician credits are one `IPLS` in v2.3.
        "TIPL" | "TMCL" => "TIPL",
        other => other,
    }
    .to_owned()
}

/// Frame keys and counts of a tag, the app's own `USLT` and (for an MP3) `SYLT` apart, and the
/// frames that may go. The merged keys count once, whatever the number of frames they stand for.
fn counts(frames: &[RawFrame<'_>], mp3: bool, goes: Goes) -> BTreeMap<String, usize> {
    let mut counts = BTreeMap::new();
    for frame in frames {
        let ours = match upgrade_v2(&frame.id).unwrap_or(&frame.id) {
            "USLT" | "SYLT" if goes == Goes::Lyrics => true,
            "USLT" => is_ours_body(frame.body, false),
            "SYLT" => mp3 && is_ours_body(frame.body, true),
            _ => match goes {
                Goes::Nothing | Goes::Names { .. } | Goes::Lyrics => false,
                Goes::Advisory => is_advisory(frame),
                Goes::Bpm => is_bpm(frame),
                Goes::Genre => key(&frame.id) == "TCON",
                Goes::Mood => is_mood(frame),
                Goes::Loudness => is_loudness(frame),
            },
        };
        if ours {
            continue;
        }
        let key = key(&frame.id);
        let merged = matches!(key.as_str(), "TDRC" | "TIPL");
        let count = counts.entry(key).or_insert(0);
        *count = if merged { 1 } else { *count + 1 };
    }
    counts
}

/// Which field a write may take away, apart from the lyrics it replaces.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(super) enum Goes {
    Nothing,
    /// The "explicit" mark's.
    Advisory,
    /// Every lyrics text's, also one of another program: the owner's own takes their place.
    Lyrics,
    /// The tempo's, which the write replaces.
    Bpm,
    /// The genre's, which the write replaces: every `TCON`, `GENRE` or `©gen`, and an old `gnre`.
    Genre,
    /// The mood's, which the write replaces: `TMOO` and `TXXX:MOOD`, `MOOD`, a freeform `MOOD`.
    Mood,
    /// The track gain's and peak's, which the write replaces.
    Loudness,
    /// The title's and the artist's, each when the write replaces it: several values become one.
    Names {
        title: bool,
        artist: bool,
    },
}

/// Compares the raw tag the file has with the raw tag that would replace it.
///
/// # Errors
///
/// `Unsupported` when a frame of the file is missing from the written tag, or either cannot be
/// walked.
pub(super) fn check_id3(
    before: Option<&[u8]>,
    after: &[u8],
    mp3: bool,
    goes: Goes,
) -> Result<(), TagsError> {
    let Some(before) = before else {
        return Ok(());
    };
    let had = counts(&walk(before)?, mp3, goes);
    // A tag without a frame is not written at all.
    let written = if after.is_empty() {
        Vec::new()
    } else {
        walk(after)?
    };
    let will_have = counts(&written, mp3, goes);
    missing(&had, &will_have)
}

/// Keys and counts of Vorbis comments or MP4 atoms, the lyrics field apart.
pub(super) fn count_keys<I: IntoIterator<Item = String>>(keys: I) -> BTreeMap<String, usize> {
    let mut counts = BTreeMap::new();
    for key in keys {
        *counts.entry(key).or_insert(0) += 1;
    }
    counts
}

/// `Unsupported` when `after` has fewer of some key than `before`.
pub(super) fn missing(
    before: &BTreeMap<String, usize>,
    after: &BTreeMap<String, usize>,
) -> Result<(), TagsError> {
    for (key, count) in before {
        if after.get(key).copied().unwrap_or(0) < *count {
            return Err(TagsError::Unsupported(format!(
                "writing would lose the field {key}"
            )));
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_tag_cut_short_is_not_read() {
        let mut bytes = b"ID3\x04\x00\x00\x00\x00\x00\x20".to_vec();
        bytes.extend_from_slice(&[0; 5]);
        let error = read_raw_tag(&mut bytes.as_slice()).expect_err("cut short");
        assert!(matches!(error, TagsError::Unsupported(_)));
    }

    #[test]
    fn a_file_without_a_tag_has_no_raw_tag() {
        assert!(read_raw_tag(&mut b"ID3".as_slice()).expect("ok").is_none());
        assert!(
            read_raw_tag(&mut [0_u8; 20].as_slice())
                .expect("ok")
                .is_none()
        );
    }

    #[test]
    fn a_failing_reader_is_an_io_error() {
        struct Broken;
        impl Read for Broken {
            fn read(&mut self, _: &mut [u8]) -> std::io::Result<usize> {
                Err(std::io::Error::other("broken"))
            }
        }
        assert!(matches!(read_raw_tag(&mut Broken), Err(TagsError::Io(_))));
    }

    #[test]
    fn a_header_alone_or_extended_header_past_the_body_is_not_walked() {
        assert!(walk(b"ID3").is_err());
        // v2.4 with the extended-header flag and a body of two bytes.
        assert!(walk(b"ID3\x04\x00\x40\x00\x00\x00\x02\x00\x00").is_err());
        // v2.3 compression bit in v2.2 is not an extended header.
        assert!(walk(b"ID3\x02\x00\x40\x00\x00\x00\x00").is_err());
    }

    fn synchsafe_bytes(n: u32) -> [u8; 4] {
        let byte = |shift: u32| u8::try_from((n >> shift) & 0x7F).expect("seven bits");
        [byte(21), byte(14), byte(7), byte(0)]
    }

    /// A raw tag: `frames` are (id, size field as written, body).
    fn raw_tag(version: u8, flags: u8, frames: &[(&str, Vec<u8>, Vec<u8>)]) -> Vec<u8> {
        let mut body = Vec::new();
        for (id, size, data) in frames {
            body.extend_from_slice(id.as_bytes());
            body.extend_from_slice(size);
            if version > 2 {
                body.extend_from_slice(&[0, 0]);
            }
            body.extend_from_slice(data);
        }
        let mut tag = b"ID3".to_vec();
        tag.extend_from_slice(&[version, 0, flags]);
        tag.extend_from_slice(&synchsafe_bytes(u32::try_from(body.len()).expect("small")));
        tag.extend_from_slice(&body);
        tag
    }

    #[test]
    fn a_reader_is_not_asked_for_nothing_once_the_header_is_full() {
        struct Strict<'a>(&'a [u8]);
        impl Read for Strict<'_> {
            fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
                assert!(!buf.is_empty(), "asked for zero bytes");
                let n = buf.len().min(self.0.len());
                buf[..n].copy_from_slice(&self.0[..n]);
                self.0 = &self.0[n..];
                Ok(n)
            }
        }
        let bytes = b"ID3\x04\x00\x00\x00\x00\x00\x00";
        let tag = read_raw_tag(&mut Strict(bytes)).expect("ok").expect("tag");
        assert_eq!(tag, bytes);
    }

    #[test]
    fn a_size_byte_with_the_eighth_bit_is_refused() {
        assert_eq!(synchsafe(&[0, 0, 0, 0x7F]), Some(0x7F));
        assert_eq!(synchsafe(&[0, 0, 0, 0x80]), None);
        assert_eq!(synchsafe(&[0x7F, 0x7F, 0x7F, 0x7F]), Some(0x0FFF_FFFF));
        let bytes = b"ID3\x04\x00\x00\x00\x00\x00\x80";
        assert!(read_raw_tag(&mut bytes.as_slice()).is_err());
    }

    #[test]
    fn plain_integers_are_big_endian() {
        assert_eq!(plain(&[1, 0]), 256);
        assert_eq!(plain(&[0, 0, 1, 2]), 258);
        assert_eq!(plain(&[]), 0);
    }

    #[test]
    fn v23_frame_sizes_are_plain_and_v24_ones_synchsafe() {
        let data = vec![7_u8; 200];
        let v3 = raw_tag(3, 0, &[("TIT2", vec![0, 0, 0, 200], data.clone())]);
        let frames = walk(&v3).expect("v2.3");
        assert_eq!(frames.len(), 1);
        assert_eq!(frames[0].id, "TIT2");
        assert_eq!(frames[0].body, &data[..]);
        assert!(frames[0].plain);

        let v4 = raw_tag(4, 0, &[("TIT2", vec![0, 0, 1, 0x48], data.clone())]);
        let frames = walk(&v4).expect("v2.4");
        assert_eq!(frames[0].body.len(), 200);

        // 0x80 in a v2.4 size is not synchsafe.
        let bad = raw_tag(4, 0, &[("TIT2", vec![0, 0, 0, 200], data)]);
        assert!(walk(&bad).is_err());
    }

    #[test]
    fn v22_frames_have_three_byte_ids_and_sizes() {
        let tag = raw_tag(
            2,
            0,
            &[
                ("TT2", vec![0, 0, 2], vec![0, b'a']),
                ("TP1", vec![0, 1, 0], vec![1; 256]),
            ],
        );
        let frames = walk(&tag).expect("v2.2");
        assert_eq!(frames.len(), 2);
        assert_eq!(frames[0].id, "TT2");
        assert_eq!(frames[0].body, &[0, b'a']);
        assert!(frames[0].plain);
        assert_eq!(frames[1].id, "TP1");
        assert_eq!(frames[1].body.len(), 256);
    }

    #[test]
    fn a_v23_tag_without_extended_header_flag_starts_at_its_first_frame() {
        let tag = raw_tag(3, 0, &[("TIT2", vec![0, 0, 0, 1], vec![0])]);
        assert_eq!(walk(&tag).expect("walks").len(), 1);
        // The extended-header flag in v2.2 is compression, in a v2.3 tag a real header.
        let mut ext = vec![0, 0, 0, 6, 0, 0, 0, 0, 0, 0];
        ext.extend_from_slice(b"TIT2\x00\x00\x00\x01\x00\x00\x00");
        let mut tag = b"ID3\x03\x00\x40".to_vec();
        tag.extend_from_slice(&synchsafe_bytes(u32::try_from(ext.len()).expect("small")));
        tag.extend_from_slice(&ext);
        let frames = walk(&tag).expect("walks");
        assert_eq!(frames.len(), 1);
        assert_eq!(frames[0].id, "TIT2");
    }

    #[test]
    fn a_v24_extended_header_is_skipped_and_its_size_checked() {
        let mut body = synchsafe_bytes(6).to_vec();
        body.extend_from_slice(&[1, 0]);
        body.extend_from_slice(b"TIT2\x00\x00\x00\x01\x00\x00\x00");
        let mut tag = b"ID3\x04\x00\x40".to_vec();
        tag.extend_from_slice(&synchsafe_bytes(u32::try_from(body.len()).expect("small")));
        tag.extend_from_slice(&body);
        assert_eq!(walk(&tag).expect("walks").len(), 1);

        // An extended header that is exactly the body is fine, one byte more is not.
        let mut only = synchsafe_bytes(4).to_vec();
        let mut tag = b"ID3\x04\x00\x40".to_vec();
        tag.extend_from_slice(&synchsafe_bytes(u32::try_from(only.len()).expect("small")));
        tag.append(&mut only);
        assert!(walk(&tag).expect("walks").is_empty());
        let mut over = synchsafe_bytes(5).to_vec();
        let mut tag = b"ID3\x04\x00\x40".to_vec();
        tag.extend_from_slice(&synchsafe_bytes(u32::try_from(over.len()).expect("small")));
        tag.append(&mut over);
        assert!(walk(&tag).is_err());
        // Smaller than its own size field.
        let mut tiny = synchsafe_bytes(3).to_vec();
        let mut tag = b"ID3\x04\x00\x40".to_vec();
        tag.extend_from_slice(&synchsafe_bytes(u32::try_from(tiny.len()).expect("small")));
        tag.append(&mut tiny);
        assert!(walk(&tag).is_err());
    }

    fn is_ours_body_uslt(body: &[u8]) -> bool {
        is_ours_body(body, false)
    }

    #[test]
    fn our_lyrics_bodies_are_told_from_foreign_ones() {
        let utf16 = |bom: &[u8]| {
            let mut b = vec![1];
            b.extend_from_slice(b"und");
            b.extend_from_slice(bom);
            b.extend_from_slice(&[0, 0]);
            b
        };
        let one_byte = |enc: u8, desc: &[u8]| {
            let mut b = vec![enc];
            b.extend_from_slice(b"und");
            b.extend_from_slice(desc);
            b
        };
        assert!(is_ours_body_uslt(&one_byte(0, &[0, b'x'])));
        assert!(is_ours_body_uslt(&one_byte(3, &[0])));
        assert!(!is_ours_body_uslt(&one_byte(0, b"d\0")));
        assert!(!is_ours_body_uslt(&one_byte(3, b"d\0")));
        assert!(is_ours_body_uslt(&utf16(&[0xFF, 0xFE])));
        assert!(is_ours_body_uslt(&utf16(&[0xFE, 0xFF])));
        assert!(is_ours_body_uslt(&utf16(&[])));
        assert!(is_ours_body_uslt(&one_byte(2, &[0, 0])));
        assert!(!is_ours_body_uslt(&one_byte(2, &[0, b'd', 0, 0])));
        assert!(!is_ours_body_uslt(&one_byte(
            1,
            &[0xFF, 0xFE, b'd', 0, 0, 0]
        )));
        assert!(!is_ours_body_uslt(&one_byte(4, &[0, 0])));
        assert!(!is_ours_body_uslt(b"\x00eng\x00"));
        assert!(!is_ours_body_uslt(b"\x00und"));
        assert!(!is_ours_body_uslt(b"\x00un"));
        assert!(!is_ours_body_uslt(b""));
    }

    fn frame<'a>(id: &str, body: &'a [u8]) -> RawFrame<'a> {
        RawFrame {
            id: id.to_owned(),
            body,
            plain: true,
        }
    }

    #[test]
    fn a_sylt_of_ours_is_told_by_the_description_after_its_two_format_bytes() {
        // Encoding, language, timestamp format (ms), content type (lyrics), description.
        let utf8 = [&[3_u8][..], b"und", &[2, 1, 0], b"line\0", &[0, 0, 1, 0]].concat();
        let utf16 = [&[1_u8][..], b"und", &[2, 1, 0xFF, 0xFE, 0, 0]].concat();
        let described = [&[3_u8][..], b"und", &[2, 1], b"d\0"].concat();
        let english = [&[3_u8][..], b"eng", &[2, 1, 0]].concat();
        let c = counts(
            &[
                frame("SYLT", &utf8),
                frame("SYLT", &utf16),
                frame("SYLT", &described),
                frame("SYLT", &english),
            ],
            true,
            Goes::Nothing,
        );
        assert_eq!(c.get("SYLT"), Some(&2));
        // A `SYLT` cut short before its description is not ours.
        let short = [&[3_u8][..], b"und", &[2]].concat();
        assert_eq!(
            counts(&[frame("SYLT", &short)], true, Goes::Nothing).get("SYLT"),
            Some(&1)
        );
    }

    #[test]
    fn counting_leaves_out_our_lyrics_and_keeps_foreign_ones() {
        let ours = [0_u8, b'u', b'n', b'd', 0];
        let foreign = [0_u8, b'e', b'n', b'g', 0];
        let our_sylt = [0_u8, b'u', b'n', b'd', 2, 1, 0];
        let frames = [
            frame("USLT", &ours),
            frame("USLT", &foreign),
            frame("SYLT", &our_sylt),
            frame("ULT", &ours),
            frame("TIT2", &ours),
            frame("TIT2", &foreign),
        ];
        let mp3 = counts(&frames, true, Goes::Nothing);
        assert_eq!(mp3.get("USLT"), Some(&1));
        assert_eq!(mp3.get("SYLT"), None);
        assert_eq!(mp3.get("TIT2"), Some(&2));
        let other = counts(&frames, false, Goes::Nothing);
        assert_eq!(other.get("USLT"), Some(&1));
        assert_eq!(other.get("SYLT"), Some(&1));
        assert_eq!(other.get("TIT2"), Some(&2));
    }

    #[test]
    fn merged_keys_count_once() {
        let body = [0_u8];
        let frames = [
            frame("TDRC", &body),
            frame("TDAT", &body),
            frame("TIME", &body),
            frame("TIPL", &body),
            frame("TMCL", &body),
            frame("TALB", &body),
            frame("TALB", &body),
        ];
        let c = counts(&frames, false, Goes::Nothing);
        assert_eq!(c.get("TDRC"), Some(&1));
        assert_eq!(c.get("TIPL"), Some(&1));
        assert_eq!(c.get("TALB"), Some(&2));
        assert_eq!(c.len(), 3);
    }

    #[test]
    fn keys_are_counted_one_by_one() {
        let c = count_keys(["A", "B", "A", "A"].map(String::from));
        assert_eq!(c.len(), 2);
        assert_eq!(c.get("A"), Some(&3));
        assert_eq!(c.get("B"), Some(&1));
        assert!(count_keys(Vec::new()).is_empty());
    }
}
