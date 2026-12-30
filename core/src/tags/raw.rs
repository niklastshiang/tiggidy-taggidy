//! The fields of Vorbis comments and MP4 `ilst` atoms as the file has them, read raw, for the
//! guard of the write (SPEC-tags, "No frame is lost by the write"): `lofty` drops while reading
//! what it cannot parse (an entry without `=`, a key or value it refuses, a picture that does not
//! decode, an MP4 value of an unknown type), so a comparison on what it parsed cannot see that
//! loss. The counts here are compared with what would be written.
//!
//! These readers take untrusted bytes: every access is bounds-checked, and a file they cannot
//! read is `Unsupported`, so that its write is not made.

use std::collections::BTreeMap;
use std::io::{Read, Seek, SeekFrom};

use lofty::file::FileType;
use lofty::mp4::AtomIdent;

use super::read::TagsError;

/// The key every picture of a Vorbis comment block or a FLAC `PICTURE` block is counted under:
/// `lofty` moves the comments' pictures and the picture blocks between the two on writing.
pub(super) const PICTURE: &str = "picture";

/// The native key of the lyrics field in Vorbis comments, left out of every count.
pub(super) const LYRICS_KEY: &str = "LYRICS";

/// The other lyrics field of Vorbis comments; the app writes `LYRICS`.
pub(super) const UNSYNCED_KEY: &str = "UNSYNCEDLYRICS";

/// The MP4 atom of the lyrics field, `©lyr`, left out of every count.
pub(super) const LYR: [u8; 4] = *b"\xa9lyr";

/// The name of the "explicit" mark's field in Vorbis comments and of its `TXXX` frame.
pub(super) const ADVISORY_KEY: &str = "ITUNESADVISORY";

/// The MP4 atom of the "explicit" mark.
pub(super) const RTNG: [u8; 4] = *b"rtng";

/// The name of the tempo's field in Vorbis comments, and of a decimal one beside `TBPM` or `tmpo`.
pub(super) const BPM_KEY: &str = "BPM";

/// The MP4 atom of the tempo.
pub(super) const TMPO: [u8; 4] = *b"tmpo";

/// Whether an MP4 atom holds a tempo: `tmpo`, or a freeform item named `BPM` in any case.
pub(super) fn is_bpm_atom(ident: &AtomIdent<'_>) -> bool {
    match ident {
        AtomIdent::Fourcc(name) => *name == TMPO,
        AtomIdent::Freeform { name, .. } => name.eq_ignore_ascii_case(BPM_KEY),
    }
}

/// The names of the loudness' fields, in any case, in Vorbis comments, `TXXX` frames and freeform MP4
/// items (`ReplayGain`).
pub(super) const GAIN_KEY: &str = "REPLAYGAIN_TRACK_GAIN";
pub(super) const PEAK_KEY: &str = "REPLAYGAIN_TRACK_PEAK";

/// Whether `name` is one of the loudness' fields.
pub(super) fn is_loudness_key(name: &str) -> bool {
    [GAIN_KEY, PEAK_KEY]
        .iter()
        .any(|key| name.eq_ignore_ascii_case(key))
}

/// Whether an MP4 atom holds the song's loudness: a freeform item of that name.
pub(super) fn is_loudness_atom(ident: &AtomIdent<'_>) -> bool {
    matches!(ident, AtomIdent::Freeform { name, .. } if is_loudness_key(name))
}

/// The name of the mood's field in Vorbis comments, in a `TXXX` frame and in a freeform MP4 item.
pub(super) const MOOD_KEY: &str = "MOOD";

/// The name of the genre's field in Vorbis comments.
pub(super) const GENRE_KEY: &str = "GENRE";

/// The MP4 atom of the genre as text, and the old one that holds a number.
pub(super) const GEN: [u8; 4] = *b"\xa9gen";
pub(super) const GNRE: [u8; 4] = *b"gnre";

/// Whether an MP4 atom holds a genre: `©gen`, or the old `gnre`.
pub(super) fn is_genre_atom(ident: &AtomIdent<'_>) -> bool {
    matches!(ident, AtomIdent::Fourcc(name) if *name == GEN || *name == GNRE)
}

/// Whether an MP4 atom holds a mood: a freeform item named `MOOD` in any case.
pub(super) fn is_mood_atom(ident: &AtomIdent<'_>) -> bool {
    matches!(ident, AtomIdent::Freeform { name, .. } if name.eq_ignore_ascii_case(MOOD_KEY))
}

/// FLAC's metadata block types this module counts.
const VORBIS_COMMENT: u8 = 4;
const FLAC_PICTURE: u8 = 6;

fn cannot_read(why: &str) -> TagsError {
    TagsError::Unsupported(format!("the fields cannot be checked: {why}"))
}

fn io(e: &std::io::Error) -> TagsError {
    TagsError::Io(e.to_string())
}

/// The fields of a FLAC, Ogg Vorbis, Opus or Speex file (Vorbis comments, pictures apart) or of
/// an MP4 file (`ilst` values), by key and count, the lyrics field left out. Reads from the
/// start; the position afterwards is not defined.
///
/// # Errors
///
/// `Unsupported` when the fields cannot be read raw (also for any other file type), `Io` when
/// reading fails.
pub(super) fn field_counts<R: Read + Seek>(
    reader: &mut R,
    file_type: FileType,
) -> Result<BTreeMap<String, usize>, TagsError> {
    reader.seek(SeekFrom::Start(0)).map_err(|e| io(&e))?;
    match file_type {
        FileType::Flac => flac_counts(reader),
        FileType::Vorbis => ogg_comment_counts(reader, b"\x03vorbis"),
        FileType::Opus => ogg_comment_counts(reader, b"OpusTags"),
        FileType::Speex => ogg_comment_counts(reader, b""),
        FileType::Mp4 => ilst_counts(reader),
        other => Err(cannot_read(&format!("{other:?} file"))),
    }
}

/// The key a Vorbis comment is counted under: its key in capitals (the whole entry when it has no
/// `=`), pictures under [`PICTURE`]; `None` for the lyrics field.
pub(super) fn vorbis_key(entry_key: &str) -> Option<String> {
    let key = entry_key.to_ascii_uppercase();
    match key.as_str() {
        LYRICS_KEY => None,
        "METADATA_BLOCK_PICTURE" | "COVERART" => Some(PICTURE.to_owned()),
        _ => Some(key),
    }
}

/// The key an MP4 atom is counted under: `lofty`'s own name of the identifier, so that the raw
/// count and the count of a parsed `Ilst` meet.
pub(super) fn atom_key(ident: &AtomIdent<'_>) -> String {
    format!("{ident:?}")
}

fn add(counts: &mut BTreeMap<String, usize>, key: String, n: usize) {
    if n > 0 {
        *counts.entry(key).or_insert(0) += n;
    }
}

/// A little-endian `u32` at `at`.
fn le32(bytes: &[u8], at: usize) -> Option<usize> {
    let b = bytes.get(at..at.checked_add(4)?)?;
    usize::try_from(u32::from_le_bytes([b[0], b[1], b[2], b[3]])).ok()
}

/// A big-endian `u32` at `at`.
fn be32(bytes: &[u8], at: usize) -> Option<u64> {
    let b = bytes.get(at..at.checked_add(4)?)?;
    Some(u64::from(u32::from_be_bytes([b[0], b[1], b[2], b[3]])))
}

/// Adds the entries of a Vorbis comment block (vendor, count, entries) to `counts`.
fn add_vorbis_block(block: &[u8], counts: &mut BTreeMap<String, usize>) -> Result<(), TagsError> {
    let broken = || cannot_read("a Vorbis comment block is cut short");
    let vendor = le32(block, 0).ok_or_else(broken)?;
    let mut at = 4_usize.checked_add(vendor).ok_or_else(broken)?;
    let entries = le32(block, at).ok_or_else(broken)?;
    at += 4;
    for _ in 0..entries {
        let len = le32(block, at).ok_or_else(broken)?;
        at += 4;
        let end = at.checked_add(len).ok_or_else(broken)?;
        let entry = block.get(at..end).ok_or_else(broken)?;
        at = end;
        let key = entry.split(|&b| b == b'=').next().unwrap_or(entry);
        if let Some(key) = vorbis_key(&String::from_utf8_lossy(key)) {
            add(counts, key, 1);
        }
    }
    Ok(())
}

/// FLAC: the entries of every `VORBIS_COMMENT` block and the number of `PICTURE` blocks, after
/// an `ID3v2` tag in front, if there is one.
fn flac_counts<R: Read + Seek>(reader: &mut R) -> Result<BTreeMap<String, usize>, TagsError> {
    let mut head = [0_u8; 10];
    reader.read_exact(&mut head).map_err(|e| io(&e))?;
    let start = if &head[..3] == b"ID3" {
        let size = head[6..10].iter().try_fold(0_u64, |acc, &b| {
            (b < 0x80).then(|| (acc << 7) | u64::from(b))
        });
        let footer = if head[5] & 0x10 == 0 { 0 } else { 10 };
        10 + size.ok_or_else(|| cannot_read("the ID3 tag in front"))? + footer
    } else {
        0
    };
    reader.seek(SeekFrom::Start(start)).map_err(|e| io(&e))?;
    let mut marker = [0_u8; 4];
    reader.read_exact(&mut marker).map_err(|e| io(&e))?;
    if &marker != b"fLaC" {
        return Err(cannot_read("no FLAC stream marker"));
    }
    let mut counts = BTreeMap::new();
    loop {
        let mut header = [0_u8; 4];
        reader.read_exact(&mut header).map_err(|e| io(&e))?;
        let last = header[0] & 0x80 != 0;
        let kind = header[0] & 0x7F;
        let len = u64::from(u32::from_be_bytes([0, header[1], header[2], header[3]]));
        match kind {
            VORBIS_COMMENT if len > 0 => {
                let mut block = Vec::new();
                reader
                    .by_ref()
                    .take(len)
                    .read_to_end(&mut block)
                    .map_err(|e| io(&e))?;
                if block.len() as u64 != len {
                    return Err(cannot_read("a FLAC block is cut short"));
                }
                add_vorbis_block(&block, &mut counts)?;
            }
            _ => {
                if kind == FLAC_PICTURE && len > 0 {
                    add(&mut counts, PICTURE.to_owned(), 1);
                }
                let offset = i64::try_from(len).map_err(|_| cannot_read("a FLAC block"))?;
                reader.seek(SeekFrom::Current(offset)).map_err(|e| io(&e))?;
            }
        }
        if last {
            return Ok(counts);
        }
    }
}

/// Ogg Vorbis, Opus, Speex: the entries of the comment header, the second packet of the first
/// logical stream, after its `magic`.
fn ogg_comment_counts<R: Read + Seek>(
    reader: &mut R,
    magic: &[u8],
) -> Result<BTreeMap<String, usize>, TagsError> {
    let packet = second_ogg_packet(reader)?;
    let block = packet
        .strip_prefix(magic)
        .ok_or_else(|| cannot_read("the comment header's magic"))?;
    let mut counts = BTreeMap::new();
    add_vorbis_block(block, &mut counts)?;
    Ok(counts)
}

/// The second packet of the first logical stream, put together from its pages.
fn second_ogg_packet<R: Read>(reader: &mut R) -> Result<Vec<u8>, TagsError> {
    let mut serial = None;
    let mut packets = 0;
    let mut packet = Vec::new();
    loop {
        let mut head = [0_u8; 27];
        reader.read_exact(&mut head).map_err(|e| io(&e))?;
        if &head[..4] != b"OggS" {
            return Err(cannot_read("an Ogg page"));
        }
        let page_serial = &head[14..18];
        let mut lacing = vec![0_u8; usize::from(head[26])];
        reader.read_exact(&mut lacing).map_err(|e| io(&e))?;
        let mut body = vec![0_u8; lacing.iter().map(|&l| usize::from(l)).sum()];
        reader.read_exact(&mut body).map_err(|e| io(&e))?;
        if *serial.get_or_insert_with(|| page_serial.to_vec()) != page_serial {
            continue;
        }
        let mut at = 0;
        for &len in &lacing {
            let end = at + usize::from(len);
            packet.extend_from_slice(&body[at..end]);
            at = end;
            if len < 255 {
                packets += 1;
                if packets == 2 {
                    return Ok(packet);
                }
                packet.clear();
            }
        }
    }
}

/// One box of an MP4 file held in memory: its type and body.
struct MemBox<'a> {
    kind: [u8; 4],
    body: &'a [u8],
}

/// The boxes one after another in `bytes`; `None` when one is cut short or malformed.
fn mem_boxes(bytes: &[u8]) -> Option<Vec<MemBox<'_>>> {
    let mut boxes = Vec::new();
    let mut at = 0;
    while at < bytes.len() {
        let size = be32(bytes, at)?;
        let kind: [u8; 4] = bytes.get(at + 4..at + 8)?.try_into().ok()?;
        let (header, size) = match size {
            0 => (8, (bytes.len() - at) as u64),
            1 => {
                let wide = bytes.get(at + 8..at + 16)?;
                (16, u64::from_be_bytes(wide.try_into().ok()?))
            }
            n => (8, n),
        };
        let end = at.checked_add(usize::try_from(size).ok()?)?;
        let body = bytes.get(at.checked_add(header)?..end)?;
        boxes.push(MemBox { kind, body });
        at = end;
    }
    Some(boxes)
}

/// MP4: the values of every `ilst` `lofty` reads (`moov.udta.meta.ilst`, the first `meta` of each
/// `udta`, its first `ilst`), each item counted by its values that hold content.
fn ilst_counts<R: Read + Seek>(reader: &mut R) -> Result<BTreeMap<String, usize>, TagsError> {
    let moov = read_moov(reader)?;
    let broken = || cannot_read("an MP4 box is cut short");
    let mut counts = BTreeMap::new();
    for udta in mem_boxes(&moov).ok_or_else(broken)? {
        if &udta.kind != b"udta" {
            continue;
        }
        let children = mem_boxes(udta.body).ok_or_else(broken)?;
        let Some(meta) = children.iter().find(|b| &b.kind == b"meta") else {
            continue;
        };
        // A `meta` box is a full box, but some files leave out its version and flags.
        let non_full = matches!(
            meta.body.get(4..8),
            Some(b"hdlr" | b"ilst" | b"mhdr" | b"ctry" | b"lang")
        );
        let inner = meta
            .body
            .get(if non_full { 0 } else { 4 }..)
            .ok_or_else(broken)?;
        let children = mem_boxes(inner).ok_or_else(broken)?;
        let Some(ilst) = children.iter().find(|b| &b.kind == b"ilst") else {
            continue;
        };
        for item in mem_boxes(ilst.body).ok_or_else(broken)? {
            add_ilst_item(&item, &mut counts)?;
        }
    }
    Ok(counts)
}

/// The body of the first top-level `moov` box.
fn read_moov<R: Read + Seek>(reader: &mut R) -> Result<Vec<u8>, TagsError> {
    let end = reader.seek(SeekFrom::End(0)).map_err(|e| io(&e))?;
    let mut at = 0_u64;
    while at < end {
        reader.seek(SeekFrom::Start(at)).map_err(|e| io(&e))?;
        let mut head = [0_u8; 8];
        reader.read_exact(&mut head).map_err(|e| io(&e))?;
        let (header, size) = match u32::from_be_bytes([head[0], head[1], head[2], head[3]]) {
            0 => (8, end - at),
            1 => {
                let mut wide = [0_u8; 8];
                reader.read_exact(&mut wide).map_err(|e| io(&e))?;
                (16, u64::from_be_bytes(wide))
            }
            n => (8, u64::from(n)),
        };
        if size < header {
            return Err(cannot_read("an MP4 box"));
        }
        if &head[4..8] == b"moov" {
            let mut moov = Vec::new();
            reader
                .by_ref()
                .take(size - header)
                .read_to_end(&mut moov)
                .map_err(|e| io(&e))?;
            if moov.len() as u64 != size - header {
                return Err(cannot_read("the moov box is cut short"));
            }
            return Ok(moov);
        }
        at = at
            .checked_add(size)
            .ok_or_else(|| cannot_read("an MP4 box"))?;
    }
    Err(cannot_read("no moov box"))
}

/// One item of an `ilst`: its key and the number of its values that hold content. Every other
/// box in it counts too (`lofty` skips such boxes), except a freeform item's `mean` and `name`.
fn add_ilst_item(item: &MemBox<'_>, counts: &mut BTreeMap<String, usize>) -> Result<(), TagsError> {
    if matches!(&item.kind, b"free" | b"skip") || item.kind == LYR {
        return Ok(());
    }
    let parts = mem_boxes(item.body).ok_or_else(|| cannot_read("an MP4 item"))?;
    let text = |kind: &[u8; 4]| {
        parts
            .iter()
            .find(|p| &p.kind == kind)
            .and_then(|p| p.body.get(4..))
            .map(|t| String::from_utf8_lossy(t).into_owned())
    };
    let ident = match (&item.kind, text(b"mean"), text(b"name")) {
        (b"----", Some(mean), Some(name)) => AtomIdent::Freeform {
            mean: mean.into(),
            name: name.into(),
        },
        (kind, _, _) => AtomIdent::Fourcc(*kind),
    };
    let freeform = matches!(ident, AtomIdent::Freeform { .. });
    let values = parts
        .iter()
        .filter(|p| !(freeform && matches!(&p.kind, b"mean" | b"name")))
        // A `data` box without content (its 8 bytes of type and locale only) carries nothing.
        .filter(|p| !(&p.kind == b"data" && p.body.len() == 8))
        .count();
    add(counts, atom_key(&ident), values);
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;

    fn mp4_box(kind: [u8; 4], body: &[u8]) -> Vec<u8> {
        let size = u32::try_from(body.len() + 8).expect("small");
        [&size.to_be_bytes()[..], &kind, body].concat()
    }

    #[test]
    fn vorbis_keys_are_capitals_pictures_share_one_and_the_lyrics_are_left_out() {
        assert_eq!(vorbis_key("artist").as_deref(), Some("ARTIST"));
        assert_eq!(vorbis_key("coverart").as_deref(), Some(PICTURE));
        assert_eq!(
            vorbis_key("METADATA_BLOCK_PICTURE").as_deref(),
            Some(PICTURE)
        );
        assert_eq!(vorbis_key("Lyrics"), None);
    }

    #[test]
    fn a_comment_block_cut_short_is_not_read() {
        let mut counts = BTreeMap::new();
        // Vendor of 0 bytes, two entries announced, one of 3 bytes given.
        let block = [
            &0_u32.to_le_bytes()[..],
            &2_u32.to_le_bytes(),
            &3_u32.to_le_bytes(),
            b"A=b",
        ]
        .concat();
        assert!(add_vorbis_block(&block, &mut counts).is_err());
        assert!(add_vorbis_block(&block[..6], &mut counts).is_err());
        let huge = [&u32::MAX.to_le_bytes()[..], &[0; 4]].concat();
        assert!(add_vorbis_block(&huge, &mut counts).is_err());
    }

    #[test]
    fn boxes_with_a_wide_size_or_one_to_the_end_are_walked() {
        let wide = [
            &1_u32.to_be_bytes()[..],
            b"free",
            &17_u64.to_be_bytes(),
            b"x",
        ]
        .concat();
        let to_end = [&0_u32.to_be_bytes()[..], b"skip", b"rest"].concat();
        let both = [wide, to_end].concat();
        let boxes = mem_boxes(&both).expect("walks");
        assert_eq!(boxes.len(), 2);
        assert_eq!(boxes[0].body, b"x");
        assert_eq!(boxes[1].body, b"rest");
        // Smaller than its header, or longer than what is there.
        assert!(mem_boxes(&[0, 0, 0, 4, b'f', b'r', b'e', b'e']).is_none());
        assert!(mem_boxes(&[0, 0, 0, 9, b'f', b'r', b'e', b'e']).is_none());
        assert!(mem_boxes(&[0, 0, 0]).is_none());
    }

    #[test]
    fn a_moov_after_the_audio_and_one_with_a_wide_size_are_found() {
        let mdat = mp4_box(*b"mdat", &[0; 32]);
        let moov = mp4_box(*b"moov", b"inside");
        let after = [mp4_box(*b"ftyp", b"M4A "), mdat.clone(), moov].concat();
        assert_eq!(
            read_moov(&mut Cursor::new(after)).expect("finds"),
            b"inside"
        );
        let wide = [
            &1_u32.to_be_bytes()[..],
            b"moov",
            &22_u64.to_be_bytes(),
            b"inside",
        ]
        .concat();
        assert_eq!(read_moov(&mut Cursor::new(wide)).expect("finds"), b"inside");
        // Without a moov the file has no fields to check: not a failed read.
        assert!(matches!(
            read_moov(&mut Cursor::new(mdat)),
            Err(TagsError::Unsupported(_))
        ));
        let short = [&40_u32.to_be_bytes()[..], b"moov", b"cut"].concat();
        assert!(read_moov(&mut Cursor::new(short)).is_err());
        let tiny = [&3_u32.to_be_bytes()[..], b"moov"].concat();
        assert!(read_moov(&mut Cursor::new(tiny)).is_err());
    }

    #[test]
    fn an_empty_box_before_the_moov_and_a_moov_to_the_end_of_the_file_are_read() {
        let empty_then_moov = [mp4_box(*b"free", b""), mp4_box(*b"moov", b"inside")].concat();
        assert_eq!(
            read_moov(&mut Cursor::new(empty_then_moov)).expect("finds"),
            b"inside"
        );
        // A size of 0 is "to the end of the file"; here the moov starts behind another box.
        let to_end = [
            mp4_box(*b"ftyp", b"M4A "),
            [&0_u32.to_be_bytes()[..], b"moov", b"inside"].concat(),
        ]
        .concat();
        assert_eq!(
            read_moov(&mut Cursor::new(to_end)).expect("finds"),
            b"inside"
        );
    }

    #[test]
    fn every_atom_is_counted_under_a_key_of_its_own() {
        let keys = [
            atom_key(&AtomIdent::Fourcc(*b"\xa9nam")),
            atom_key(&AtomIdent::Fourcc(*b"\xa9ART")),
            atom_key(&AtomIdent::Freeform {
                mean: "com.apple.iTunes".into(),
                name: "MOOD".into(),
            }),
            atom_key(&AtomIdent::Freeform {
                mean: "com.apple.iTunes".into(),
                name: "BPM".into(),
            }),
        ];
        let distinct: std::collections::BTreeSet<_> = keys.iter().collect();
        assert_eq!(distinct.len(), keys.len(), "{keys:?}");
        assert!(keys.iter().all(|key| !key.is_empty()));
    }

    #[test]
    fn a_non_full_meta_box_is_read_too() {
        let data = mp4_box(*b"data", &[0, 0, 0, 1, 0, 0, 0, 0, b'T']);
        let ilst = mp4_box(*b"ilst", &mp4_box(*b"\xa9nam", &data));
        let hdlr = mp4_box(*b"hdlr", &[0; 25]);
        for meta in [
            mp4_box(*b"meta", &[&hdlr[..], &ilst].concat()),
            mp4_box(*b"meta", &[&[0; 4][..], &hdlr, &ilst].concat()),
        ] {
            let moov = mp4_box(*b"moov", &mp4_box(*b"udta", &meta));
            let counts = ilst_counts(&mut Cursor::new(moov)).expect("reads");
            assert_eq!(
                counts.get(&atom_key(&AtomIdent::Fourcc(*b"\xa9nam"))),
                Some(&1)
            );
        }
    }

    #[test]
    fn a_freeform_item_without_a_name_counts_as_its_four_letters() {
        let data = mp4_box(*b"data", &[0, 0, 0, 1, 0, 0, 0, 0, b'v']);
        let mean = mp4_box(*b"mean", b"\0\0\0\0com.apple.iTunes");
        let item = mp4_box(*b"----", &[mean, data].concat());
        let mut counts = BTreeMap::new();
        add_ilst_item(&mem_boxes(&item).expect("walks").remove(0), &mut counts).expect("reads");
        assert_eq!(
            counts.get(&atom_key(&AtomIdent::Fourcc(*b"----"))),
            Some(&2)
        );
    }

    #[test]
    fn an_ogg_stream_of_another_serial_is_passed_over() {
        let page = |serial: u8, packets: &[&[u8]]| {
            let mut lacing = Vec::new();
            for p in packets {
                lacing.push(u8::try_from(p.len()).expect("short"));
            }
            let mut head = b"OggS".to_vec();
            head.extend([0_u8; 10]);
            head.extend([serial, 0, 0, 0]);
            head.extend([0_u8; 8]);
            head.push(u8::try_from(lacing.len()).expect("short"));
            [head, lacing, packets.concat()].concat()
        };
        let bytes = [
            page(1, &[b"first"]),
            page(2, &[b"other", b"other"]),
            page(1, &[b"second"]),
        ]
        .concat();
        assert_eq!(
            second_ogg_packet(&mut Cursor::new(bytes)).expect("reads"),
            b"second"
        );
        assert!(second_ogg_packet(&mut Cursor::new(b"Ogg?".repeat(8))).is_err());
    }

    /// A FLAC's metadata as `flac_counts` walks it: the marker, then every block with its header
    /// (the last one flagged); no audio, which it does not read.
    fn flac_blocks(id3: &[u8], blocks: &[(u8, &[u8])]) -> Vec<u8> {
        let mut bytes = [id3, b"fLaC"].concat();
        for (i, (kind, body)) in blocks.iter().enumerate() {
            let last = if i + 1 == blocks.len() { 0x80 } else { 0 };
            let len = u32::try_from(body.len()).expect("small").to_be_bytes();
            bytes.extend([last | kind, len[1], len[2], len[3]]);
            bytes.extend_from_slice(body);
        }
        bytes
    }

    fn one_comment(entry: &[u8]) -> Vec<u8> {
        let len = u32::try_from(entry.len()).expect("small").to_le_bytes();
        [&0_u32.to_le_bytes()[..], &1_u32.to_le_bytes(), &len, entry].concat()
    }

    #[test]
    fn empty_flac_blocks_are_passed_over_and_an_empty_picture_does_not_count() {
        let comment = one_comment(b"ARTIST=a");
        let bytes = flac_blocks(
            b"",
            &[
                (0, &[0; 34]),
                (VORBIS_COMMENT, b""),
                (FLAC_PICTURE, b""),
                (FLAC_PICTURE, b"a picture"),
                (VORBIS_COMMENT, &comment),
            ],
        );
        let counts = flac_counts(&mut Cursor::new(bytes)).expect("reads");
        assert_eq!(counts.get("ARTIST"), Some(&1));
        assert_eq!(counts.get(PICTURE), Some(&1));
    }

    #[test]
    fn a_flac_behind_an_id3_tag_of_any_size_and_with_a_footer_is_read() {
        let comment = one_comment(b"ARTIST=a");
        let blocks: &[(u8, &[u8])] = &[(VORBIS_COMMENT, &comment)];
        // 200 bytes of tag body: a size above 127, written in two synchsafe bytes (1, 72).
        let tag = [&b"ID3\x04\0\0\0\0\x01\x48"[..], &[0; 200]].concat();
        let footer = [
            &b"ID3\x04\0\x10\0\0\x01\x48"[..],
            &[0; 200],
            b"3DI\x04\0\x10\0\0\x01\x48",
        ]
        .concat();
        for id3 in [tag, footer] {
            let counts = flac_counts(&mut Cursor::new(flac_blocks(&id3, blocks))).expect("reads");
            assert_eq!(counts.get("ARTIST"), Some(&1));
        }
        // A size byte with its high bit set is not synchsafe, even when a stream would follow
        // where that size points.
        let mut bad = b"ID3\x04\0\0\0\0\0\x80".to_vec();
        bad.extend([0; 128]);
        assert!(flac_counts(&mut Cursor::new(flac_blocks(&bad, blocks))).is_err());
    }

    #[test]
    fn a_flac_without_its_marker_or_with_a_broken_tag_in_front_is_not_read() {
        let mut no_marker = Cursor::new(b"RIFF\0\0\0\0WAVEfmt ".to_vec());
        assert!(flac_counts(&mut no_marker).is_err());
        let mut broken_id3 = Cursor::new(b"ID3\x04\0\0\x80\0\0\0fLaC".to_vec());
        assert!(flac_counts(&mut broken_id3).is_err());
        assert!(
            field_counts(&mut Cursor::new(Vec::new()), FileType::Wav).is_err(),
            "a WAVE file has no fields here"
        );
    }
}
