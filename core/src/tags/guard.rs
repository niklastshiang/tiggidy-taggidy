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
fn is_ours_body(body: &[u8]) -> bool {
    let (Some(&encoding), Some(b"und"), Some(rest)) = (body.first(), body.get(1..4), body.get(4..))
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

/// Frame keys and counts of a tag, the app's own `USLT` and (for an MP3) `SYLT` apart. The merged
/// keys count once, whatever the number of frames they stand for.
fn counts(frames: &[RawFrame<'_>], mp3: bool) -> BTreeMap<String, usize> {
    let mut counts = BTreeMap::new();
    for frame in frames {
        let ours = match upgrade_v2(&frame.id).unwrap_or(&frame.id) {
            "USLT" => true,
            "SYLT" => mp3,
            _ => false,
        } && is_ours_body(frame.body);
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

/// Compares the raw tag the file has with the raw tag that would replace it.
///
/// # Errors
///
/// `Unsupported` when a frame of the file is missing from the written tag, or either cannot be
/// walked.
pub(super) fn check_id3(before: Option<&[u8]>, after: &[u8], mp3: bool) -> Result<(), TagsError> {
    let Some(before) = before else {
        return Ok(());
    };
    let had = counts(&walk(before)?, mp3);
    let will_have = counts(&walk(after)?, mp3);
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
}
