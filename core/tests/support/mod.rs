//! Test files built in code (tasks/plan.md, "Test files are built in code"; CONSTRAINTS.md keeps
//! audio files out of git). Every builder returns a small, valid, untagged file of silence that
//! `lofty` reads and can write tags into. Shared by integration tests with `mod support;`.

/// Length in seconds of every file that reports one; the tests compare against it.
pub const SECONDS: u64 = 1;

/// A length or count as the `u32` the formats store; test files are tiny, so this never fails.
fn u32_of(n: usize) -> u32 {
    u32::try_from(n).expect("test files are small")
}

/// A length or count as the `u8` the formats store.
fn u8_of(n: usize) -> u8 {
    u8::try_from(n).expect("value fits a byte")
}

/// Concatenates byte slices.
fn cat(parts: &[&[u8]]) -> Vec<u8> {
    parts.concat()
}

// ---------------------------------------------------------------------------------------------
// MP3: MPEG-1 Layer III, 44.1 kHz, 128 kbit/s, stereo, 417-byte frames of zeroed data.
// ---------------------------------------------------------------------------------------------

/// About one second of MPEG-1 Layer III silence.
///
/// Each frame is a 4-byte header (sync, MPEG-1, Layer III, no CRC, 128 kbit/s, 44.1 kHz, no
/// padding, stereo) followed by zeroed side info and main data up to 144 * 128000 / 44100 = 417
/// bytes. 39 frames of 1152 samples are 1.01 s.
#[must_use]
pub fn mp3() -> Vec<u8> {
    const FRAME_LEN: usize = 417;
    let mut frame = vec![0_u8; FRAME_LEN];
    frame[..4].copy_from_slice(&[0xFF, 0xFB, 0x90, 0x00]);
    frame.repeat(39)
}

/// An MP3 whose `ID3v2` tag is assembled by hand from `frames` (id and body), in v2.3 (plain frame
/// sizes) or v2.4 (synchsafe sizes). `lofty` refuses to write the v2.4-only frames into a v2.3 tag,
/// so a v2.3 file that holds them can only be built like this. `padding` zero bytes close the tag.
#[must_use]
pub fn mp3_with_id3(version: u8, frames: &[(&str, &[u8])], padding: usize) -> Vec<u8> {
    fn synchsafe(n: usize) -> [u8; 4] {
        [
            u8_of((n >> 21) & 0x7F),
            u8_of((n >> 14) & 0x7F),
            u8_of((n >> 7) & 0x7F),
            u8_of(n & 0x7F),
        ]
    }
    let mut body = Vec::new();
    for (id, data) in frames {
        body.extend_from_slice(id.as_bytes());
        if version == 4 {
            body.extend_from_slice(&synchsafe(data.len()));
        } else {
            body.extend_from_slice(&u32_of(data.len()).to_be_bytes());
        }
        body.extend_from_slice(&[0, 0]);
        body.extend_from_slice(data);
    }
    body.extend(std::iter::repeat_n(0_u8, padding));
    cat(&[
        b"ID3",
        &[version, 0, 0],
        &synchsafe(body.len()),
        &body,
        &mp3(),
    ])
}

/// The body of a text frame: ISO-8859-1 encoding byte, then the text.
#[must_use]
pub fn text_body(text: &str) -> Vec<u8> {
    cat(&[&[0], text.as_bytes()])
}

// ---------------------------------------------------------------------------------------------
// FLAC: `fLaC`, STREAMINFO (last block), one frame with a CONSTANT subframe.
// ---------------------------------------------------------------------------------------------

/// CRC-8 (polynomial 0x07, initial value 0) over a FLAC frame header.
fn crc8(data: &[u8]) -> u8 {
    data.iter().fold(0, |mut crc, &byte| {
        crc ^= byte;
        for _ in 0..8 {
            crc = if crc & 0x80 == 0 {
                crc << 1
            } else {
                (crc << 1) ^ 0x07
            };
        }
        crc
    })
}

/// CRC-16 (polynomial 0x8005, initial value 0) over a whole FLAC frame.
fn crc16(data: &[u8]) -> u16 {
    data.iter().fold(0, |mut crc, &byte| {
        crc ^= u16::from(byte) << 8;
        for _ in 0..8 {
            crc = if crc & 0x8000 == 0 {
                crc << 1
            } else {
                (crc << 1) ^ 0x8005
            };
        }
        crc
    })
}

/// One second of mono 16-bit 44.1 kHz FLAC silence: a single frame of 44100 samples.
#[must_use]
pub fn flac() -> Vec<u8> {
    flac_with_blocks(&[])
}

/// `flac()` with metadata blocks after `STREAMINFO`, each a block type and a body as they are
/// (4: `VORBIS_COMMENT`, 6: `PICTURE`).
#[must_use]
pub fn flac_with_blocks(blocks: &[(u8, &[u8])]) -> Vec<u8> {
    const RATE: u64 = 44_100;
    // STREAMINFO body (34 bytes): min/max block size, min/max frame size (unknown: 0), then the
    // 64 bits sample rate (20) | channels - 1 (3) | bits per sample - 1 (5) | total samples (36),
    // then the MD5 of the audio (zero: not recorded).
    let block_size = u16::try_from(RATE).expect("fits 16 bits");
    let packed = (RATE << 44) | (15 << 36) | RATE;
    let streaminfo = cat(&[
        &block_size.to_be_bytes(),
        &block_size.to_be_bytes(),
        &[0; 6],
        &packed.to_be_bytes(),
        &[0; 16],
    ]);

    // Frame header: sync 0xFFF8 (fixed block size), block size "16 bit value follows" (0111) and
    // 44.1 kHz (1001), mono (0000) and 16 bit (100), frame number 0 (UTF-8), block size - 1.
    let mut frame = vec![0xFF, 0xF8, 0x79, 0x08, 0x00];
    frame.extend((block_size - 1).to_be_bytes());
    frame.push(crc8(&frame));
    // Subframe: padding bit, type CONSTANT (000000), no wasted bits, then the 16-bit value 0.
    frame.extend([0x00, 0x00, 0x00]);
    frame.extend(crc16(&frame).to_be_bytes());

    // Block header: the last-block flag, the type (0: STREAMINFO), a 24-bit length.
    let header = |last: bool, kind: u8, body: &[u8]| {
        let len = u32_of(body.len()).to_be_bytes();
        cat(&[&[if last { 0x80 | kind } else { kind }], &len[1..], body])
    };
    let mut out = cat(&[b"fLaC", &header(blocks.is_empty(), 0, &streaminfo)]);
    for (i, (kind, body)) in blocks.iter().enumerate() {
        out.extend(header(i + 1 == blocks.len(), *kind, body));
    }
    out.extend(frame);
    out
}

// ---------------------------------------------------------------------------------------------
// FLAC with audio: VERBATIM subframes carrying a known sine.
// ---------------------------------------------------------------------------------------------

/// Samples per channel in every frame of `flac_sine` except the last, which holds the rest.
pub const FLAC_BLOCK: usize = 4096;

/// The amplitude of the sine in `flac_sine`, in 16-bit steps.
const SINE_AMPLITUDE: f64 = 20_000.0;

/// A float rounded to a whole number of type `T`. Parsing the text avoids a lossy `as` cast.
pub fn rounded<T: std::str::FromStr>(x: f64) -> T {
    format!("{x:.0}")
        .parse()
        .unwrap_or_else(|_| panic!("{x} does not fit"))
}

/// The frames of a sine FLAC (each complete with both CRCs), the interleaved expected samples and
/// the total samples per channel.
fn flac_sine_frames(
    freq_hz: f64,
    seconds: f64,
    rate: u32,
    channels: u16,
) -> (Vec<Vec<u8>>, Vec<i16>, usize) {
    let total: usize = rounded(seconds * f64::from(rate));
    let samples: Vec<i16> = (0..u32_of(total))
        .flat_map(|i| {
            (0..channels).map(move |c| {
                let phase =
                    std::f64::consts::TAU * freq_hz * f64::from(i) / f64::from(rate) + f64::from(c);
                rounded(SINE_AMPLITUDE * phase.sin())
            })
        })
        .collect();
    let frames = flac_frames(&samples, channels);
    (frames, samples, total)
}

/// The FLAC frames (each complete with both CRCs) holding the interleaved `samples`, `FLAC_BLOCK`
/// samples per channel in each but the last, every channel in a VERBATIM subframe.
fn flac_frames(samples: &[i16], channels: u16) -> Vec<Vec<u8>> {
    let width = usize::from(channels);
    samples
        .chunks(FLAC_BLOCK * width)
        .enumerate()
        .map(|(index, block)| {
            let block_len = block.len() / width;
            // Frame header: sync 0xFFF8 (fixed block size); block size code 1100 (4096) or 0111
            // (16 bit value follows); sample rate from STREAMINFO (0000); independent channels;
            // 16 bit samples (100); reserved bit; the frame number, UTF-8 style (below 2048).
            let size_code: u8 = if block_len == FLAC_BLOCK { 0xC0 } else { 0x70 };
            let mut frame = vec![0xFF, 0xF8, size_code, (u8_of(width - 1) << 4) | 0x08];
            if index < 0x80 {
                frame.push(u8_of(index));
            } else {
                frame.extend([0xC0 | u8_of(index >> 6), 0x80 | u8_of(index & 0x3F)]);
            }
            if size_code == 0x70 {
                frame.extend(
                    u16::try_from(block_len - 1)
                        .expect("fits 16 bits")
                        .to_be_bytes(),
                );
            }
            frame.push(crc8(&frame));
            for channel in 0..width {
                // Subframe header: padding bit, type VERBATIM (000001), no wasted bits.
                frame.push(0x02);
                for pair in block.chunks(width) {
                    frame.extend(pair[channel].to_be_bytes());
                }
            }
            frame.extend(crc16(&frame).to_be_bytes());
            frame
        })
        .collect()
}

/// A 16-bit FLAC holding the interleaved `samples` exactly.
#[must_use]
pub fn flac_of(samples: &[i16], rate: u32, channels: u16) -> Vec<u8> {
    let total = samples.len() / usize::from(channels);
    flac_file(&flac_frames(samples, channels), total, rate, channels)
}

/// `seconds` of something with the changes a fingerprint needs, at `rate` with `channels`
/// channels: every half second three notes picked by a fixed pseudo-random sequence, with a little
/// noise; the same samples on every call (identify-9 compares its fingerprint with `fpcalc`'s).
#[must_use]
pub fn music_like(seconds: usize, rate: u32, channels: u16) -> Vec<i16> {
    let half = usize::try_from(rate / 2).expect("fits");
    let mut state: u32 = 20_261_206;
    let mut next = move || {
        state = state.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
        state >> 8
    };
    let mut out = Vec::with_capacity(seconds * half * 2 * usize::from(channels));
    for _ in 0..seconds * 2 {
        let notes: Vec<f64> = (0..3)
            .map(|_| 110.0 * 2_f64.powf(f64::from(next() % 48) / 12.0))
            .collect();
        for i in 0..half {
            let t = f64::from(u32_of(i)) / f64::from(rate);
            let fade = (t * 8.0).min(1.0) * ((0.5 - t) * 8.0).min(1.0);
            let tone: f64 = notes
                .iter()
                .map(|f| (std::f64::consts::TAU * f * t).sin())
                .sum();
            let noise = f64::from(next() % 2001) / 1000.0 - 1.0;
            for c in 0..channels {
                let level = 6000.0 - 1000.0 * f64::from(c);
                let sample: i16 = rounded(fade * tone * level + noise * 300.0);
                out.push(sample);
            }
        }
    }
    out
}

/// A FLAC file around the given frames: `fLaC` and a STREAMINFO block for `total` samples.
fn flac_file(frames: &[Vec<u8>], total: usize, rate: u32, channels: u16) -> Vec<u8> {
    let block = u16::try_from(FLAC_BLOCK.min(total)).expect("fits 16 bits");
    let packed = (u64::from(rate) << 44)
        | (u64::from(channels - 1) << 41)
        | (15 << 36)
        | u64::try_from(total).expect("fits 36 bits");
    let streaminfo = cat(&[
        &block.to_be_bytes(),
        &block.to_be_bytes(),
        &[0; 6],
        &packed.to_be_bytes(),
        &[0; 16],
    ]);
    let header = [0x80, 0x00, 0x00, u8_of(streaminfo.len())];
    cat(&[b"fLaC", &header, &streaminfo, &frames.concat()])
}

/// A 16-bit FLAC of a sine (`freq_hz`, `seconds` long, a different phase on every channel) and
/// the interleaved samples it holds. Frames of `FLAC_BLOCK` samples per channel, the last shorter,
/// every channel in a VERBATIM subframe, so a decoder must return exactly these samples.
#[must_use]
pub fn flac_sine(freq_hz: f64, seconds: f64, rate: u32, channels: u16) -> (Vec<u8>, Vec<i16>) {
    let (frames, samples, total) = flac_sine_frames(freq_hz, seconds, rate, channels);
    (flac_file(&frames, total, rate, channels), samples)
}

/// Like `flac_sine`, but STREAMINFO claims `claimed` samples instead of the ones the frames hold,
/// so every frame decodes and the stream ends cleanly where the claim says otherwise.
#[must_use]
pub fn flac_sine_claiming(
    freq_hz: f64,
    seconds: f64,
    rate: u32,
    channels: u16,
    claimed: usize,
) -> Vec<u8> {
    let (frames, _, _) = flac_sine_frames(freq_hz, seconds, rate, channels);
    flac_file(&frames, claimed, rate, channels)
}

/// Like `flac_sine` in stereo, but frame number `mono` is a mono frame (one channel in its header
/// and one subframe), a frame whose channels are not the stream's. Each frame keeps its CRCs.
#[must_use]
pub fn flac_sine_stereo_with_a_mono_frame(
    freq_hz: f64,
    seconds: f64,
    rate: u32,
    mono: usize,
) -> Vec<u8> {
    let (mut frames, _, total) = flac_sine_frames(freq_hz, seconds, rate, 2);
    let (mono_frames, _, _) = flac_sine_frames(freq_hz, seconds, rate, 1);
    frames[mono].clone_from(&mono_frames[mono]);
    flac_file(&frames, total, rate, 2)
}

/// Like `flac_sine`, but one byte inside the audio of frame number `damaged` is flipped, so its
/// CRC-16 no longer matches. The returned samples are those of the undamaged file.
#[must_use]
pub fn flac_sine_damaged(
    freq_hz: f64,
    seconds: f64,
    rate: u32,
    channels: u16,
    damaged: usize,
) -> (Vec<u8>, Vec<i16>) {
    flac_sine_damaged_frames(freq_hz, seconds, rate, channels, &[damaged])
}

/// Like `flac_sine_damaged`, with every frame in `damaged` flipped.
#[must_use]
pub fn flac_sine_damaged_frames(
    freq_hz: f64,
    seconds: f64,
    rate: u32,
    channels: u16,
    damaged: &[usize],
) -> (Vec<u8>, Vec<i16>) {
    let (mut frames, samples, total) = flac_sine_frames(freq_hz, seconds, rate, channels);
    for &index in damaged {
        let middle = frames[index].len() / 2;
        frames[index][middle] ^= 0xFF;
    }
    (flac_file(&frames, total, rate, channels), samples)
}

/// A mono 8 kHz FLAC with one real frame whose STREAMINFO claims `claimed_samples` samples: a
/// file whose properties say it is long, without the bytes of a long file.
#[must_use]
pub fn flac_claiming(claimed_samples: usize) -> Vec<u8> {
    let (frames, _, _) = flac_sine_frames(440.0, 0.1, 8000, 1);
    flac_file(&frames, claimed_samples, 8000, 1)
}

// ---------------------------------------------------------------------------------------------
// Ogg: pages with CRC-32 (polynomial 0x04C11DB7, no reflection, initial value 0).
// ---------------------------------------------------------------------------------------------

/// Ogg page checksum.
fn ogg_crc(data: &[u8]) -> u32 {
    data.iter().fold(0, |mut crc, &byte| {
        crc ^= u32::from(byte) << 24;
        for _ in 0..8 {
            crc = if crc & 0x8000_0000 == 0 {
                crc << 1
            } else {
                (crc << 1) ^ 0x04C1_1DB7
            };
        }
        crc
    })
}

/// One Ogg page holding whole packets: header, lacing table (255-byte segments, the last one
/// shorter), body, with the checksum filled in. `kind` is the header type flags (0x02 first page
/// of the stream, 0x04 last).
fn ogg_page(kind: u8, granule: u64, sequence: u32, packets: &[&[u8]]) -> Vec<u8> {
    let mut lacing = Vec::new();
    for packet in packets {
        lacing.extend(std::iter::repeat_n(255, packet.len() / 255));
        lacing.push(u8_of(packet.len() % 255));
    }
    let mut page = cat(&[b"OggS", &[0, kind], &granule.to_le_bytes()]);
    page.extend(1_u32.to_le_bytes()); // stream serial number
    page.extend(sequence.to_le_bytes());
    page.extend([0; 4]); // checksum, filled in below
    page.push(u8_of(lacing.len()));
    page.extend(lacing);
    page.extend(packets.concat());
    let crc = ogg_crc(&page);
    page[22..26].copy_from_slice(&crc.to_le_bytes());
    page
}

/// A Vorbis comment block: the vendor string, then every entry as it is (`KEY=value`, unchecked).
#[must_use]
pub fn vorbis_comments(vendor: &[u8], entries: &[&[u8]]) -> Vec<u8> {
    let mut block = cat(&[
        &u32_of(vendor.len()).to_le_bytes(),
        vendor,
        &u32_of(entries.len()).to_le_bytes(),
    ]);
    for entry in entries {
        block.extend(u32_of(entry.len()).to_le_bytes());
        block.extend_from_slice(entry);
    }
    block
}

/// One second of mono 44.1 kHz Ogg Vorbis: identification, comment and setup headers, then one
/// audio page whose granule position (44100 samples) gives the duration.
#[must_use]
pub fn ogg_vorbis() -> Vec<u8> {
    ogg_vorbis_with(&[])
}

/// `ogg_vorbis()` whose comment header holds `entries` as they are.
#[must_use]
pub fn ogg_vorbis_with(entries: &[&[u8]]) -> Vec<u8> {
    // Identification header: version 0, mono, 44100 Hz, no bitrate limits (max, nominal, min),
    // block sizes 2^8 and 2^11, framing bit.
    let identification = cat(&[
        b"\x01vorbis",
        &0_u32.to_le_bytes(),
        &[1],
        &44_100_u32.to_le_bytes(),
        &[0; 12],
        &[0xB8, 0x01],
    ]);
    // Comment header: vendor, no comments, framing bit.
    let comment = cat(&[b"\x03vorbis", &vorbis_comments(b"", entries), &[0x01]]);
    // lofty only needs the setup packet to exist (it is carried over on rewrites).
    let setup = b"\x05vorbis\x00\x01";
    let audio = [0_u8; 8];
    cat(&[
        &ogg_page(0x02, 0, 0, &[&identification]),
        &ogg_page(0x00, 0, 1, &[&comment, setup]),
        &ogg_page(0x04, 44_100, 2, &[&audio]),
    ])
}

/// One second of mono 44.1 kHz Speex: the 80-byte header, an empty comment block, then one audio
/// page whose granule position (44100 samples) gives the duration.
#[must_use]
pub fn speex() -> Vec<u8> {
    speex_with(&[])
}

/// `speex()` whose comment packet holds `entries` as they are.
#[must_use]
pub fn speex_with(entries: &[&[u8]]) -> Vec<u8> {
    let word = |n: u32| n.to_le_bytes();
    let mut version = b"1.2".to_vec();
    version.resize(20, 0);
    let head = cat(&[
        b"Speex   ",
        &version,
        &word(1),      // header version
        &word(80),     // header size
        &word(44_100), // rate
        &word(1),      // wide-band mode
        &word(4),      // mode bitstream version
        &word(1),      // channels
        &[0xFF; 4],    // bitrate: unknown (-1)
        &word(640),    // frame size
        &word(0),      // not variable bitrate
        &word(1),      // frames per packet
        &word(0),      // extra headers
        &word(0),
        &word(0),
    ]);
    let comments = vorbis_comments(b"", entries);
    let audio = [0_u8; 8];
    cat(&[
        &ogg_page(0x02, 0, 0, &[&head]),
        &ogg_page(0x00, 0, 1, &[&comments]),
        &ogg_page(0x04, 44_100, 2, &[&audio]),
    ])
}

/// One second of mono Opus: `OpusHead`, `OpusTags`, then one audio page whose granule position
/// (48 kHz clock) gives the duration.
#[must_use]
pub fn opus() -> Vec<u8> {
    opus_with(&[])
}

/// `opus()` whose `OpusTags` packet holds `entries` as they are.
#[must_use]
pub fn opus_with(entries: &[&[u8]]) -> Vec<u8> {
    // OpusHead: version 1, mono, pre-skip 0, input rate 44100 Hz, gain 0, mapping family 0.
    let head = cat(&[
        b"OpusHead",
        &[1, 1],
        &0_u16.to_le_bytes(),
        &44_100_u32.to_le_bytes(),
        &0_u16.to_le_bytes(),
        &[0],
    ]);
    let tags = cat(&[b"OpusTags", &vorbis_comments(b"", entries)]);
    // A 20 ms packet whose TOC byte says CELT, 20 ms, mono, one frame.
    let audio = [0xF8, 0xFF, 0xFE];
    cat(&[
        &ogg_page(0x02, 0, 0, &[&head]),
        &ogg_page(0x00, 0, 1, &[&tags]),
        &ogg_page(0x04, 48_000, 2, &[&audio]),
    ])
}

// ---------------------------------------------------------------------------------------------
// MP4 / M4A: a box is a 32-bit size, a four-letter type and a body.
// ---------------------------------------------------------------------------------------------

/// Samples per second of the audio track, also the movie and media time scale.
const MP4_RATE: u32 = 44_100;

/// A box: size (header included), type, body.
fn mp4_box(kind: [u8; 4], body: &[u8]) -> Vec<u8> {
    cat(&[&u32_of(body.len() + 8).to_be_bytes(), &kind, body])
}

/// A "full" box: a box whose body starts with a version byte and 24 bits of flags.
fn full_box(kind: [u8; 4], flags: u32, body: &[u8]) -> Vec<u8> {
    mp4_box(kind, &cat(&[&flags.to_be_bytes(), body]))
}

/// A table box (`stts`, `stsc`, `stco`) with zero entries.
fn empty_table(kind: [u8; 4]) -> Vec<u8> {
    full_box(kind, 0, &0_u32.to_be_bytes())
}

/// An MP4 descriptor: tag, length (one byte is enough here), body.
fn descriptor(tag: u8, body: &[u8]) -> Vec<u8> {
    cat(&[&[tag, u8_of(body.len())], body])
}

/// The identity transformation matrix every `mvhd` and `tkhd` carries.
fn identity_matrix() -> Vec<u8> {
    [0x0001_0000_u32, 0, 0, 0, 0x0001_0000, 0, 0, 0, 0x4000_0000]
        .iter()
        .flat_map(|n| n.to_be_bytes())
        .collect()
}

/// `mvhd`: times, time scale, duration, rate 1.0, volume 1.0, reserved, matrix, next track id.
fn movie_header() -> Vec<u8> {
    full_box(
        *b"mvhd",
        0,
        &cat(&[
            &[0; 8],
            &MP4_RATE.to_be_bytes(),
            &MP4_RATE.to_be_bytes(),
            &0x0001_0000_u32.to_be_bytes(),
            &0x0100_u16.to_be_bytes(),
            &[0; 10],
            &identity_matrix(),
            &[0; 24],
            &2_u32.to_be_bytes(),
        ]),
    )
}

/// `tkhd`: flags 3 (enabled, in movie), times, track id 1, reserved, duration, layer, group,
/// volume 1.0, matrix, width and height 0 (audio).
fn track_header() -> Vec<u8> {
    full_box(
        *b"tkhd",
        3,
        &cat(&[
            &[0; 8],
            &1_u32.to_be_bytes(),
            &[0; 4],
            &MP4_RATE.to_be_bytes(),
            &[0; 12],
            &0x0100_u16.to_be_bytes(),
            &[0; 2],
            &identity_matrix(),
            &[0; 8],
        ]),
    )
}

/// `mdhd`: times, time scale, duration, language "und", quality.
fn media_header() -> Vec<u8> {
    let language = 0x55C4_u16.to_be_bytes();
    full_box(
        *b"mdhd",
        0,
        &cat(&[
            &[0; 8],
            &MP4_RATE.to_be_bytes(),
            &MP4_RATE.to_be_bytes(),
            &language,
            &[0; 2],
        ]),
    )
}

/// `mp4a` sample entry: reserved, data reference 1, reserved, mono, 16 bit, rate 44100.0, and an
/// `esds` box: ES descriptor (id 1) > decoder config (AAC, audio stream) > `AudioSpecificConfig`
/// (AAC-LC, 44.1 kHz, mono), then the SL config descriptor.
fn sample_entry() -> Vec<u8> {
    let specific = descriptor(0x05, &[0x12, 0x08]);
    let decoder = descriptor(0x04, &cat(&[&[0x40, 0x15], &[0; 11], &specific]));
    let es = descriptor(
        0x03,
        &cat(&[
            &1_u16.to_be_bytes(),
            &[0],
            &decoder,
            &descriptor(0x06, &[0x02]),
        ]),
    );
    mp4_box(
        *b"mp4a",
        &cat(&[
            &[0; 6],
            &1_u16.to_be_bytes(),
            &[0; 8],
            &1_u16.to_be_bytes(),
            &16_u16.to_be_bytes(),
            &[0; 4],
            &(MP4_RATE << 16).to_be_bytes(),
            &full_box(*b"esds", 0, &es),
        ]),
    )
}

/// `stsd` with the one sample entry.
fn sample_description() -> Vec<u8> {
    full_box(*b"stsd", 0, &cat(&[&1_u32.to_be_bytes(), &sample_entry()]))
}

/// `stbl`: the sample description and four empty sample tables.
fn sample_table() -> Vec<u8> {
    let description = sample_description();
    let sizes = full_box(*b"stsz", 0, &[0; 8]);
    mp4_box(
        *b"stbl",
        &cat(&[
            &description,
            &empty_table(*b"stts"),
            &empty_table(*b"stsc"),
            &sizes,
            &empty_table(*b"stco"),
        ]),
    )
}

/// One second of mono 44.1 kHz AAC-LC in an M4A container: `ftyp`, `moov` (one audio track with
/// empty sample tables) and a small `mdat`.
#[must_use]
pub fn mp4() -> Vec<u8> {
    mp4_with_ilst(None)
}

/// An `ilst` item: a box of type `kind` holding `children` (data, mean or name boxes).
#[must_use]
pub fn ilst_item(kind: [u8; 4], children: &[Vec<u8>]) -> Vec<u8> {
    mp4_box(kind, &children.concat())
}

/// A `data` box: the type set (0: well-known), the 24-bit type (1: UTF-8, 21: integer), the
/// locale (0) and the content.
#[must_use]
pub fn data_box(type_set: u8, kind: u32, content: &[u8]) -> Vec<u8> {
    let kind = kind.to_be_bytes();
    mp4_box(*b"data", &cat(&[&[type_set], &kind[1..], &[0; 4], content]))
}

/// A `mean` or `name` box of a freeform (`----`) item.
#[must_use]
pub fn freeform_part(kind: [u8; 4], text: &str) -> Vec<u8> {
    full_box(kind, 0, text.as_bytes())
}

/// `trak`: the one audio track with the sample table `table`.
fn track(table: &[u8]) -> Vec<u8> {
    let handler = full_box(*b"hdlr", 0, &cat(&[&[0; 4], b"soun", &[0; 12], b"\0"]));
    let url = full_box(*b"url ", 1, &[]);
    let refs = full_box(*b"dref", 0, &cat(&[&1_u32.to_be_bytes(), &url]));
    let media_info = mp4_box(
        *b"minf",
        &cat(&[
            &full_box(*b"smhd", 0, &[0; 4]),
            &mp4_box(*b"dinf", &refs),
            table,
        ]),
    );
    let media = mp4_box(*b"mdia", &cat(&[&media_header(), &handler, &media_info]));
    mp4_box(*b"trak", &cat(&[&track_header(), &media]))
}

/// What an M4A packet of `m4a_of_packets` is made of.
#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Packet {
    /// A silent AAC frame of 1024 samples.
    Whole,
    /// Three zero bytes: the decoder answers `IoError` ("unexpected end of bitstream").
    Damaged,
    /// A raw data block that starts with the element id 5, a program config element: Symphonia's AAC
    /// decoder answers `Unsupported("aac: program config")`, as it did for a real corrupt file.
    Unsupported,
}

/// An M4A of one packet per entry of `packets`, each given by the frames it claims to last and
/// whether it can be decoded: a silent one of 1024 frames, or a damaged one of three zero bytes.
#[must_use]
pub fn m4a_of_packets(packets: &[(u32, bool)]) -> Vec<u8> {
    let kinds: Vec<(u32, Packet)> = packets
        .iter()
        .map(|&(frames, whole)| {
            (
                frames,
                if whole {
                    Packet::Whole
                } else {
                    Packet::Damaged
                },
            )
        })
        .collect();
    m4a_of_kinds(&kinds)
}

/// Like [`m4a_of_packets`], with a kind of packet for each entry.
#[must_use]
pub fn m4a_of_kinds(packets: &[(u32, Packet)]) -> Vec<u8> {
    let adts = aac();
    let silent = &adts[7..adts.len() / 44];
    let bytes = |kind: Packet| match kind {
        Packet::Whole => silent,
        Packet::Damaged => &[0; 3][..],
        Packet::Unsupported => &[0xA0, 0, 0, 0][..],
    };
    let table = |kind, entries: u32, values: &[u32]| {
        let values: Vec<u8> = values.iter().flat_map(|v| v.to_be_bytes()).collect();
        full_box(kind, 0, &cat(&[&entries.to_be_bytes(), &values]))
    };
    let count = u32::try_from(packets.len()).expect("few packets");
    let times: Vec<u32> = packets
        .iter()
        .flat_map(|&(frames, _)| [1, frames])
        .collect();
    let sizes: Vec<u32> = std::iter::once(count)
        .chain(
            packets
                .iter()
                .map(|&(_, kind)| u32::try_from(bytes(kind).len()).expect("small packets")),
        )
        .collect();
    let ftyp = mp4_box(
        *b"ftyp",
        &cat(&[b"M4A ", &0_u32.to_be_bytes(), b"M4A mp42isom"]),
    );
    let audio: Vec<u8> = packets
        .iter()
        .flat_map(|&(_, kind)| bytes(kind))
        .copied()
        .collect();
    let start = u32::try_from(ftyp.len() + 8).expect("at the front");
    let samples = mp4_box(
        *b"stbl",
        &cat(&[
            &sample_description(),
            &table(*b"stts", count, &times),
            // One chunk with every packet; `stsz` begins with 0 for "sizes differ".
            &table(*b"stsc", 1, &[1, count, 1]),
            &table(*b"stsz", 0, &sizes),
            &table(*b"stco", 1, &[start]),
        ]),
    );
    let movie = mp4_box(*b"moov", &cat(&[&movie_header(), &track(&samples)]));
    cat(&[&ftyp, &mp4_box(*b"mdat", &audio), &movie])
}

/// `mp4()` with `moov.udta.meta.ilst` holding `items` as they are (none: no `udta`).
#[must_use]
pub fn mp4_with_ilst(items: Option<&[Vec<u8>]>) -> Vec<u8> {
    let ftyp = mp4_box(
        *b"ftyp",
        &cat(&[b"M4A ", &0_u32.to_be_bytes(), b"M4A mp42isom"]),
    );
    let track = track(&sample_table());
    let udta = items.map_or_else(Vec::new, |items| {
        let handler = full_box(*b"hdlr", 0, &cat(&[&[0; 4], b"mdirappl", &[0; 8], b"\0"]));
        let ilst = mp4_box(*b"ilst", &items.concat());
        mp4_box(*b"udta", &full_box(*b"meta", 0, &cat(&[&handler, &ilst])))
    });
    let movie = mp4_box(*b"moov", &cat(&[&movie_header(), &track, &udta]));
    cat(&[&ftyp, &movie, &mp4_box(*b"mdat", &[0; 16])])
}

// ---------------------------------------------------------------------------------------------
// AAC: raw ADTS frames.
// ---------------------------------------------------------------------------------------------

/// Packs `(value, width)` bit fields, most significant bit first, zero-padded to whole bytes.
fn pack_bits(fields: &[(u32, u32)]) -> Vec<u8> {
    let bits: Vec<bool> = fields
        .iter()
        .flat_map(|&(value, width)| (0..width).rev().map(move |i| (value >> i) & 1 == 1))
        .collect();
    bits.chunks(8)
        .map(|byte| {
            (0..8).fold(0, |acc, i| {
                (acc << 1) | u8::from(byte.get(i) == Some(&true))
            })
        })
        .collect()
}

/// About one second of mono AAC-LC silence at 44.1 kHz in ADTS framing: 44 frames of 1024
/// samples, each a 7-byte header and a silent raw data block.
#[must_use]
pub fn aac() -> Vec<u8> {
    // Raw data block of a silent mono frame: a single channel element with global gain 0, a long
    // window, no scale factor bands and no tools (26 + 3 zero bits), two fill elements (id 0b110,
    // a count, zero payload) that lift the frame to 32 bytes, then the END element (0b111).
    // `lofty` derives the duration from the frame size, rounded down to whole kbit/s, so the size
    // is chosen to make that rounding small.
    let zero_bytes = |n: usize| vec![(0, 8); n];
    let fields = [
        &[(0, 29), (0b110, 3), (14, 4)][..],
        &zero_bytes(14),
        &[(0b110, 3), (5, 4)],
        &zero_bytes(5),
        &[(0b111, 3)],
    ]
    .concat();
    let block = pack_bits(&fields);
    let length = u16::try_from(7 + block.len()).expect("fits 13 bits");
    // Header: sync 0xFFF, MPEG-4, layer 0, no CRC; AAC-LC, 44.1 kHz, channel configuration 1
    // (mono; a decoder cannot start without one); 13-bit frame length;
    // 11-bit buffer fullness 0x7FF; one raw data block per frame.
    let header = [
        0xFF,
        0xF1,
        0x50,
        0x40 | u8::try_from(length >> 11).expect("two bits"),
        u8::try_from((length >> 3) & 0xFF).expect("masked"),
        u8::try_from((length & 0x07) << 5).expect("three bits") | 0x1F,
        0xFC,
    ];
    cat(&[&header, &block]).repeat(44)
}

// Every test file includes this module and none uses every builder; this test, compiled into
// each of them, keeps the unused ones from being reported as dead code (no lint is silenced).
#[test]
fn every_builder_builds_a_file() {
    let files = [
        mp3(),
        mp3_with_id3(3, &[("TIT2", &text_body("T"))], 0),
        flac(),
        flac_sine(440.0, 0.1, 8000, 1).0,
        flac_sine_damaged(440.0, 0.1, 8000, 2, 0).0,
        flac_claiming(8000),
        flac_sine_claiming(440.0, 0.1, 8000, 1, 800),
        flac_sine_stereo_with_a_mono_frame(440.0, 1.0, 8000, 1),
        ogg_vorbis(),
        opus(),
        speex(),
        mp4(),
        m4a_of_packets(&[(1024, true), (1024, false)]),
        m4a_of_kinds(&[(1024, Packet::Unsupported)]),
        mp4_with_ilst(Some(&[ilst_item(
            *b"----",
            &[
                freeform_part(*b"mean", "m"),
                freeform_part(*b"name", "n"),
                data_box(0, 1, b"v"),
            ],
        )])),
        aac(),
        flac_of(&music_like(1, 8000, 1), 8000, 1),
    ];
    assert!(files.iter().all(|file| !file.is_empty()));
    assert_eq!(SECONDS, 1);
    assert_eq!(FLAC_BLOCK, 4096);
}
