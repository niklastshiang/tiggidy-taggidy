//! Writing synchronised lyrics: the LRC text of every line in the lyrics field of every format,
//! plus a `SYLT` frame with the timed ones in an MP3.

use std::borrow::Cow;
use std::collections::{BTreeMap, BTreeSet};
use std::io::{Cursor, SeekFrom};

use lofty::TextEncoding;
use lofty::aac::AacFile;
use lofty::config::WriteOptions;
use lofty::file::FileType;
use lofty::flac::FlacFile;
use lofty::id3::v2::{
    BinaryFrame, Frame, FrameId, Id3v2Tag, Id3v2Version, SyncTextContentType,
    SynchronizedTextFrame, TimestampFormat, UnsynchronizedTextFrame,
};
use lofty::io::FileLike;
use lofty::mp4::{Atom, AtomData, AtomIdent, Ilst, Mp4File};
use lofty::mpeg::MpegFile;
use lofty::ogg::tag::VorbisComments;
use lofty::ogg::{OggPictureStorage, OpusFile, SpeexFile, VorbisFile};
use lofty::prelude::*;
use lofty::probe::Probe;

use super::TimedLine;
use super::basic::kind_of;
use super::guard::{self, Goes};
use super::lrc::format_lrc;
use super::raw::{
    self, ADVISORY_KEY, BPM_KEY, GAIN_KEY, GENRE_KEY, LYR, LYRICS_KEY, MOOD_KEY, PEAK_KEY, RTNG,
    UNSYNCED_KEY,
};
use super::read::{TagsError, lenient_options, parse_options, parse_sylt};

/// The language `SYLT` is written in: "undetermined".
pub(super) const LANGUAGE: [u8; 3] = *b"und";

/// Writes the lines as LRC text into the lyrics field of the file, a line without a start as plain
/// text behind the line before it (SPEC-untimed-lines 1), and for an MP3 the timed ones also as one
/// `SYLT` frame (milliseconds, lyrics, language `und`, empty description).
///
/// The lyrics field is `USLT` (MP3, AAC; language `und`, empty description), `LYRICS` (FLAC, Ogg
/// Vorbis, Opus) or `©lyr` (MP4). Only an existing value of exactly that field is replaced (for
/// `ID3v2`: a `USLT` or `SYLT` with the same language and description); every other field keeps its
/// value, although `lofty` rewrites the tag. The audio is untouched. An `ID3v2` file keeps its
/// version (UTF-16 text for v2.3, UTF-8 for v2.4); a file without a tag gets v2.4. No time is made
/// up for a line without a start: a `SYLT`, a frame of times, has no place for it.
///
/// Nothing is written when an error is returned.
///
/// # Errors
///
/// `TagsError::NothingToWrite` when no line has a start, `TagsError::Unsupported` for a kind of
/// file whose lyrics this module does not write (named in the message), `TagsError::Unreadable`
/// when `lofty` cannot read the file, `TagsError::Io` when reading or writing fails.
pub fn write_synced_lyrics_to<F: FileLike>(
    file: &mut F,
    lines: &[TimedLine],
) -> Result<(), TagsError> {
    let mut content: Vec<(u32, String)> = lines
        .iter()
        .filter_map(|line| Some((line.start_ms?, line.text.clone())))
        .collect();
    if content.is_empty() {
        return Err(TagsError::NothingToWrite);
    }
    content.sort_by_key(|&(start, _)| start);
    let text = format_lrc(lines);

    let file_type = Probe::new(&mut *file)
        .options(parse_options())
        .guess_file_type()
        .map_err(|e| TagsError::Io(e.to_string()))?
        .file_type();
    rewind(file)?;
    match file_type {
        Some(FileType::Mpeg | FileType::Aac) => write_id3v2(file, file_type, text, content),
        Some(
            kind @ (FileType::Flac
            | FileType::Vorbis
            | FileType::Opus
            | FileType::Speex
            | FileType::Mp4),
        ) => write_lyrics_field(file, kind, text),
        Some(other) => Err(TagsError::Unsupported(format!("{other:?} file"))),
        None => Err(TagsError::Unreadable("unknown file type".to_owned())),
    }
}

/// MP3 and AAC: a `USLT` frame with `text`, and for an MP3 a `SYLT` frame with the timed lines,
/// in the file's `ID3v2` tag.
fn write_id3v2<F: FileLike>(
    file: &mut F,
    file_type: Option<FileType>,
    text: String,
    content: Vec<(u32, String)>,
) -> Result<(), TagsError> {
    let mp3 = file_type == Some(FileType::Mpeg);
    edit_id3v2(file, mp3, Goes::Nothing, |tag, encoding, options| {
        tag.retain(|frame| !is_ours(frame, mp3));
        tag.insert(Frame::UnsynchronizedText(UnsynchronizedTextFrame::new(
            encoding,
            LANGUAGE,
            String::new(),
            text,
        )));
        if mp3 {
            tag.insert(sylt_frame(content, encoding, options)?);
        }
        Ok(())
    })
}

/// Edits the `ID3v2` tag of an MP3 (`mp3`) or AAC file with `edit` and writes it back, keeping
/// what the lyrics write has always kept (SPEC-tags): the version (v2.3 unless the tag holds
/// v2.4-only frames), the frames the lenient reading left out (v2.4), a language that is not
/// one named "unknown"; and nothing is written when a frame of the file would be missing from
/// the tag written, except one that `goes`. `edit` gets the tag, the text encoding of its version
/// and the write options.
pub(super) fn edit_id3v2<F: FileLike>(
    file: &mut F,
    mp3: bool,
    goes: Goes,
    edit: impl FnOnce(&mut Id3v2Tag, TextEncoding, WriteOptions) -> Result<(), TagsError>,
) -> Result<(), TagsError> {
    // The tag as the file has it, raw: the guard below compares it with what would be written.
    let raw = guard::read_raw_tag(file)?;
    rewind(file)?;
    let holds_v24_only = match &raw {
        Some(raw) => guard::walk(raw)?
            .iter()
            .any(|frame| guard::V24_ONLY.contains(&frame.id.as_str())),
        None => false,
    };
    let mut tag = read_id3v2(file, mp3)?;
    if let Some(raw) = &raw {
        tag = first_tag(raw)?;
    }
    let left_out = match &raw {
        Some(raw) => frames_left_out(raw, &tag)?,
        None => Vec::new(),
    };
    // v2.3 has no place for some frames of v2.4; `lofty` would drop them, so such a tag is
    // written as v2.4.
    let v23 = tag.original_version() == Id3v2Version::V3 && !holds_v24_only;
    let options = WriteOptions::new()
        .use_id3v23(v23)
        .parse_options(parse_options());
    if !v23 && tag.original_version() == Id3v2Version::V4 {
        for (id, body) in left_out {
            tag.insert(Frame::Binary(BinaryFrame::new(id, body)));
        }
    }
    let encoding = if v23 {
        TextEncoding::UTF16
    } else {
        TextEncoding::UTF8
    };

    name_unknown_languages(&mut tag);
    edit(&mut tag, encoding, options)?;
    let mut dumped = Vec::new();
    tag.dump_to(&mut dumped, options)
        .map_err(|e| TagsError::Io(e.to_string()))?;
    guard::check_id3(raw.as_deref(), &dumped, mp3, goes)?;
    // lofty looks for the old tag at the current position, which reading moved away from the start.
    rewind(file)?;
    tag.save_to(file, options)
        .map_err(|e| TagsError::Io(e.to_string()))
}

/// The frames of the raw tag that the lenient reading left out of `tag` (SPEC-tags, "Files from
/// elsewhere"): every flagless raw frame whose id the tag, written out as it was read, no longer
/// has at all. Ids `lofty` cannot hold as a frame id are passed over; the guard then refuses.
fn frames_left_out(
    raw: &[u8],
    tag: &Id3v2Tag,
) -> Result<Vec<(FrameId<'static>, Vec<u8>)>, TagsError> {
    let frames = guard::walk(raw)?;
    let mut as_read = Vec::new();
    if tag
        .dump_to(&mut as_read, WriteOptions::new().use_id3v23(false))
        .is_err()
    {
        return Ok(Vec::new());
    }
    let kept = guard::walk(&as_read)?;
    Ok(frames
        .iter()
        .filter(|frame| frame.plain && frame.id.len() == 4)
        .filter(|frame| !kept.iter().any(|k| k.id == frame.id))
        .filter_map(|frame| {
            let id = FrameId::new(frame.id.clone()).ok()?;
            Some((id, frame.body.to_vec()))
        })
        .collect())
}

/// The language `ID3v2` gives for "unknown".
const UNKNOWN_LANGUAGE: [u8; 3] = *b"XXX";

/// The language of a `COMM` or `USLT` frame, when it is not three ASCII letters: `lofty` refuses
/// to write such a frame, and with it the whole tag.
fn bad_language<'a>(frame: &'a mut Frame<'_>) -> Option<&'a mut [u8; 3]> {
    let language = match frame {
        Frame::Comment(comment) => &mut comment.language,
        Frame::UnsynchronizedText(text) => &mut text.language,
        _ => return None,
    };
    (!language.iter().all(u8::is_ascii_alphabetic)).then_some(language)
}

/// Gives the file's own `COMM` and `USLT` frames whose language is not one (three zero bytes are
/// common) the language "unknown", so that the tag can be written (SPEC-tags, "A language that
/// is not one"). Everything else of the frame stays. Should `lofty` take two of them for the
/// same frame, the guard sees the lower count and the tag is not written.
fn name_unknown_languages(tag: &mut Id3v2Tag) {
    let mut renamed = Vec::new();
    for frame in &*tag {
        let mut frame = frame.clone();
        if let Some(language) = bad_language(&mut frame) {
            *language = UNKNOWN_LANGUAGE;
            renamed.push(frame);
        }
    }
    if renamed.is_empty() {
        return;
    }
    tag.retain(|frame| bad_language(&mut frame.clone()).is_none());
    for frame in renamed {
        tag.insert(frame);
    }
}

/// Takes every comment named `key` out, in whatever case the file has it: to Vorbis comments `bpm` and
/// `BPM` are one field. `lofty`'s own `remove` takes only the exact case since 0.26.0.
pub(super) fn remove_comments(comments: &mut VorbisComments, key: &str) {
    let names: BTreeSet<String> = comments
        .items()
        .filter(|(name, _)| name.eq_ignore_ascii_case(key))
        .map(|(name, _)| name.to_owned())
        .collect();
    for name in names {
        comments.remove(&name).for_each(drop);
    }
}

/// FLAC, Ogg Vorbis, Opus, Speex and MP4: the LRC text as the `LYRICS` or `©lyr` value, replacing
/// the old one.
///
/// The format's own tag is edited (Vorbis comments, `ilst`), never lofty's generic `Tag`, whose
/// conversion drops unknown keys and renames or merges others. Everything but the lyrics field
/// stays as read; the file's own `save_to` also keeps the pictures that FLAC stores apart. The
/// file is read without `lofty`'s conversions (a track number "3/12" stays one field), and what
/// would be written is compared with the fields the file has, read raw (SPEC-tags, "No frame is
/// lost by the write"), so a field `lofty` dropped while reading stops the write.
fn write_lyrics_field<F: FileLike>(
    file: &mut F,
    file_type: FileType,
    text: String,
) -> Result<(), TagsError> {
    let mp4_text = text.clone();
    edit_fields(
        file,
        file_type,
        Goes::Nothing,
        |tag| set_vorbis_lyrics(tag, text),
        |ilst| {
            // `retain` keeps the order of the other atoms; `Ilst::remove` would shuffle it.
            let keys = |ilst: &Ilst| {
                guard::count_keys(
                    ilst.clone()
                        .into_iter()
                        .filter(|atom| *atom.ident() != AtomIdent::Fourcc(LYR))
                        .map(|atom| format!("{:?}", atom.ident())),
                )
            };
            let before = keys(ilst);
            ilst.retain(|atom| *atom.ident() != AtomIdent::Fourcc(LYR));
            ilst.insert(Atom::new(AtomIdent::Fourcc(LYR), AtomData::UTF8(mp4_text)));
            guard::missing(&before, &keys(ilst))
        },
    )
}

/// Edits the format's own tag of a FLAC, Ogg Vorbis, Opus, Speex or MP4 file (`vorbis` for the
/// Vorbis comments, `mp4` for the `ilst`) and writes it back. The file is read without `lofty`'s
/// conversions, and nothing is written when a field the file has, read raw, would be missing
/// from what is written (SPEC-tags, "No frame is lost by the write"), except one that `goes`.
/// FLAC keeps its pictures, which it stores apart; an `ID3v2` tag in front of a FLAC stream is left where it is.
pub(super) fn edit_fields<F: FileLike>(
    file: &mut F,
    file_type: FileType,
    goes: Goes,
    vorbis: impl FnOnce(&mut VorbisComments) -> Result<(), TagsError>,
    mp4: impl FnOnce(&mut Ilst) -> Result<(), TagsError>,
) -> Result<(), TagsError> {
    let mut had = raw::field_counts(file, file_type)?;
    match goes {
        Goes::Nothing => {}
        Goes::Advisory => {
            had.remove(ADVISORY_KEY);
            had.remove(&raw::atom_key(&AtomIdent::Fourcc(RTNG)));
        }
        Goes::Lyrics => {
            had.remove(UNSYNCED_KEY);
        }
        Goes::Bpm => {
            had.remove(BPM_KEY);
        }
        Goes::Genre => {
            had.remove(GENRE_KEY);
        }
        Goes::Mood => {
            had.remove(MOOD_KEY);
        }
        Goes::Loudness => {
            had.remove(GAIN_KEY);
            had.remove(PEAK_KEY);
        }
        Goes::Names { title, artist } => {
            for key in super::names::keys_that_go(title, artist) {
                had.remove(&key);
            }
        }
    }
    rewind(file)?;
    let options = parse_options().implicit_conversions(false);
    let unreadable = |e: lofty::error::FileParseError| TagsError::Unreadable(e.to_string());
    match file_type {
        FileType::Flac => {
            let mut parsed = FlacFile::read_from(&mut *file, options).map_err(unreadable)?;
            let mut tag = parsed.vorbis_comments().cloned().unwrap_or_default();
            // The picture blocks go to the comments, as lofty writes them: after the pictures
            // of the comments themselves, each a block again.
            for (picture, info) in parsed.remove_pictures() {
                tag.insert_picture(picture, Some(info))
                    .map_err(|e| TagsError::Unreadable(e.to_string()))?;
            }
            vorbis(&mut tag)?;
            guard::missing(&had, &vorbis_counts(&tag, parsed.pictures().len()))?;
            parsed.set_vorbis_comments(tag);
            // An ID3v2 tag in front of the stream is not the app's: lofty would try to write
            // it and fail; without it in hand, lofty leaves those bytes where they are.
            parsed.remove_id3v2();
            save(file, |f, o| parsed.save_to(f, o))
        }
        FileType::Vorbis => {
            let mut parsed = VorbisFile::read_from(&mut *file, options).map_err(unreadable)?;
            vorbis(parsed.vorbis_comments_mut())?;
            guard::missing(&had, &vorbis_counts(parsed.vorbis_comments(), 0))?;
            save(file, |f, o| parsed.save_to(f, o))
        }
        FileType::Opus => {
            let mut parsed = OpusFile::read_from(&mut *file, options).map_err(unreadable)?;
            vorbis(parsed.vorbis_comments_mut())?;
            guard::missing(&had, &vorbis_counts(parsed.vorbis_comments(), 0))?;
            save(file, |f, o| parsed.save_to(f, o))
        }
        FileType::Speex => {
            let mut parsed = SpeexFile::read_from(&mut *file, options).map_err(unreadable)?;
            vorbis(parsed.vorbis_comments_mut())?;
            guard::missing(&had, &vorbis_counts(parsed.vorbis_comments(), 0))?;
            save(file, |f, o| parsed.save_to(f, o))
        }
        _ => {
            let mut parsed = Mp4File::read_from(&mut *file, options).map_err(unreadable)?;
            let mut ilst = parsed.ilst().cloned().unwrap_or_default();
            let goes_with = |ident: &AtomIdent<'_>| match goes {
                Goes::Bpm => raw::is_bpm_atom(ident),
                Goes::Genre => raw::is_genre_atom(ident),
                Goes::Mood => raw::is_mood_atom(ident),
                Goes::Loudness => raw::is_loudness_atom(ident),
                _ => false,
            };
            for atom in (&ilst).into_iter().filter(|a| goes_with(a.ident())) {
                had.remove(&raw::atom_key(atom.ident()));
            }
            mp4(&mut ilst)?;
            guard::missing(&had, &ilst_counts(&ilst))?;
            parsed.set_ilst(ilst);
            save(file, |f, o| parsed.save_to(f, o))
        }
    }
}

/// The fields `tag` would write, counted as `raw::field_counts` counts the file's, with `more`
/// pictures that FLAC keeps apart from its comments.
fn vorbis_counts(tag: &VorbisComments, more: usize) -> BTreeMap<String, usize> {
    let mut counts = guard::count_keys(tag.items().filter_map(|(key, _)| raw::vorbis_key(key)));
    let pictures = tag.pictures().len() + more;
    if pictures > 0 {
        *counts.entry(raw::PICTURE.to_owned()).or_insert(0) += pictures;
    }
    counts
}

/// The values `ilst` would write, counted as `raw::field_counts` counts the file's.
fn ilst_counts(ilst: &Ilst) -> BTreeMap<String, usize> {
    let mut counts = BTreeMap::new();
    for atom in ilst {
        if *atom.ident() != AtomIdent::Fourcc(LYR) {
            *counts.entry(raw::atom_key(atom.ident())).or_insert(0) += atom.data().count();
        }
    }
    counts
}

/// Replaces every `LYRICS` item (any case) by one holding `text`; every other key keeps its count.
fn set_vorbis_lyrics(tag: &mut VorbisComments, text: String) -> Result<(), TagsError> {
    let keys = |tag: &VorbisComments| {
        guard::count_keys(
            tag.items()
                .map(|(key, _)| key.to_ascii_uppercase())
                .filter(|key| key != LYRICS_KEY),
        )
    };
    let before = keys(tag);
    tag.insert(LYRICS_KEY.to_owned(), text);
    guard::missing(&before, &keys(tag))
}

/// Rewinds, then writes the parsed file back.
fn save<F: FileLike>(
    file: &mut F,
    write: impl FnOnce(&mut F, WriteOptions) -> Result<(), lofty::error::FileEncodingError>,
) -> Result<(), TagsError> {
    rewind(file)?;
    write(file, WriteOptions::new().parse_options(parse_options()))
        .map_err(|e| TagsError::Io(e.to_string()))
}

/// The file's `ID3v2` tag, empty when it has none.
pub(super) fn read_id3v2<F: FileLike>(file: &mut F, mp3: bool) -> Result<Id3v2Tag, TagsError> {
    let options = lenient_options();
    let id3 = if mp3 {
        MpegFile::read_from(&mut *file, options)
            .map(|f| f.id3v2().cloned())
            .map_err(|e| TagsError::Unreadable(e.to_string()))?
    } else {
        AacFile::read_from(&mut *file, options)
            .map(|f| f.id3v2().cloned())
            .map_err(|e| TagsError::Unreadable(e.to_string()))?
    };
    Ok(id3.unwrap_or_default())
}

/// The tag in `raw` alone. `lofty` reads a second `ID3v2` tag behind it into the same one, its values
/// over the first's, but only the first is written (SPEC-tags, "Files from elsewhere").
fn first_tag(raw: &[u8]) -> Result<Id3v2Tag, TagsError> {
    // Zero bytes in place of the audio: `lofty` looks for the tags at the end of a file there.
    let alone = [raw, &[0; 256]].concat();
    MpegFile::read_from(
        &mut Cursor::new(alone),
        lenient_options().read_properties(false),
    )
    .map(|file| file.id3v2().cloned().unwrap_or_default())
    .map_err(|e| TagsError::Unreadable(e.to_string()))
}

/// Fails for a file whose first `ID3v2` tag cannot be walked, as [`edit_id3v2`] would: who asks
/// whether a field is open learns it before anything is measured for it. Leaves the file at its start.
pub(super) fn check_first_tag_walks<F: FileLike>(file: &mut F) -> Result<(), TagsError> {
    let edited_there = matches!(kind_of(file)?, Some(FileType::Mpeg | FileType::Aac));
    if edited_there && let Some(raw) = guard::read_raw_tag(file)? {
        guard::walk(&raw)?;
    }
    rewind(file)
}

/// Moves to the start of the file.
pub(super) fn rewind<F: FileLike>(file: &mut F) -> Result<(), TagsError> {
    file.seek(SeekFrom::Start(0))
        .map(drop)
        .map_err(|e| TagsError::Io(e.to_string()))
}

/// Whether the frame is one this module writes: a `USLT` or (MP3 only) a `SYLT` with language
/// `und` and an empty description.
fn is_ours(frame: &Frame<'_>, mp3: bool) -> bool {
    match frame {
        Frame::UnsynchronizedText(uslt) => uslt.language == LANGUAGE && uslt.description.is_empty(),
        Frame::Binary(binary) => {
            mp3 && binary.id().as_str() == "SYLT"
                && parse_sylt(binary).is_some_and(|sylt| {
                    sylt.language == LANGUAGE
                        && sylt.description.as_deref().unwrap_or("").is_empty()
                })
        }
        _ => false,
    }
}

/// The frame as `lofty` stores a `SYLT`: binary data it does not interpret when reading.
pub(super) fn sylt_frame(
    content: Vec<(u32, String)>,
    encoding: TextEncoding,
    options: WriteOptions,
) -> Result<Frame<'static>, TagsError> {
    let data = SynchronizedTextFrame::new(
        encoding,
        LANGUAGE,
        TimestampFormat::MS,
        SyncTextContentType::Lyrics,
        None,
        content,
    )
    .as_bytes(options)
    .map_err(|e| TagsError::Io(e.to_string()))?;
    Ok(Frame::Binary(BinaryFrame::new(
        FrameId::Valid(Cow::Borrowed("SYLT")),
        data,
    )))
}
