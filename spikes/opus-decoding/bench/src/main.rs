//! The spike's bench: Ogg Opus files demuxed by Symphonia (as the core does), the packets decoded
//! by one of several pure-Rust Opus decoders, the result compared with a reference decoded by libopus.
//!
//! opus-spike info FILE
//! opus-spike decode ENGINE FILE [REFERENCE.f32]    (REFERENCE: raw f32le, interleaved, from ffmpeg)
//! opus-spike fuzz ENGINE FILE [N]
use std::{
    fs::File,
    io::Write,
    panic::{AssertUnwindSafe, catch_unwind},
    time::Instant,
};

use symphonia::core::{
    codecs::CodecParameters,
    formats::{FormatOptions, TrackType, probe::Hint},
    io::{MediaSourceStream, MediaSourceStreamOptions},
    meta::MetadataOptions,
};

const MAX_FRAME: usize = 5760; // 120 ms at 48 kHz

struct Head {
    channels: usize,
    pre_skip: usize,
    family: u8,
    streams: usize,
    coupled: usize,
    mapping: Vec<u8>,
    tail: Vec<u8>,
}

fn parse_head(extra: &[u8]) -> Head {
    let channels = extra[9] as usize;
    let pre_skip = u16::from_le_bytes([extra[10], extra[11]]) as usize;
    let family = extra[18];
    let (mut streams, mut coupled, mut mapping, mut tail) = (1, 0, vec![0, 1], vec![]);
    if family != 0 {
        tail = extra[19..].to_vec();
        streams = tail[0] as usize;
        coupled = tail[1] as usize;
        mapping = tail[2..2 + channels].to_vec();
    } else if channels == 2 {
        coupled = 1;
    } else {
        mapping = vec![0];
    }
    Head {
        channels,
        pre_skip,
        family,
        streams,
        coupled,
        mapping,
        tail,
    }
}

struct Packet {
    data: Vec<u8>,
    trim_start: usize,
    trim_end: usize,
    dur: usize,
}

struct Demuxed {
    head: Head,
    packets: Vec<Packet>,
    num_frames: Option<u64>,
    delay: Option<u32>,
}

fn demux(path: &str) -> Result<Demuxed, String> {
    let file = File::open(path).map_err(|e| e.to_string())?;
    let stream = MediaSourceStream::new(Box::new(file), MediaSourceStreamOptions::default());
    let mut hint = Hint::new();
    hint.with_extension("opus");
    let mut format = symphonia::default::get_probe()
        .probe(
            &hint,
            stream,
            FormatOptions::default(),
            MetadataOptions::default(),
        )
        .map_err(|e| format!("probe: {e}"))?;
    let track = format
        .first_track(TrackType::Audio)
        .ok_or("no audio track")?;
    let id = track.id;
    let (num_frames, delay) = (track.num_frames, track.delay);
    let Some(CodecParameters::Audio(params)) = &track.codec_params else {
        return Err("no audio params".into());
    };
    let extra = params.extra_data.clone().ok_or("no extra data")?;
    let head = parse_head(&extra);
    let mut packets = Vec::new();
    loop {
        match format.next_packet() {
            Ok(Some(p)) if p.track_id == id => packets.push(Packet {
                data: p.data.to_vec(),
                trim_start: p.trim_start.get() as usize,
                trim_end: p.trim_end.get() as usize,
                dur: p.dur.get() as usize,
            }),
            Ok(Some(_)) => {}
            Ok(None) => break,
            Err(e) => return Err(format!("next_packet: {e}")),
        }
    }
    Ok(Demuxed {
        head,
        packets,
        num_frames,
        delay,
    })
}

trait Engine {
    /// Decodes one packet, appends interleaved f32 (all output channels) to out, returns frames.
    fn decode(&mut self, packet: &[u8], out: &mut Vec<f32>) -> Result<usize, String>;
}

fn run_into(
    out: &mut Vec<f32>,
    channels: usize,
    f: impl FnOnce(&mut [f32]) -> Result<usize, String>,
) -> Result<usize, String> {
    let start = out.len();
    out.resize(start + MAX_FRAME * channels, 0.0);
    let r = f(&mut out[start..]);
    match r {
        Ok(n) if n <= MAX_FRAME => {
            out.truncate(start + n * channels);
            Ok(n)
        }
        Ok(n) => {
            out.truncate(start);
            Err(format!("claimed {n} frames"))
        }
        Err(e) => {
            out.truncate(start);
            Err(e)
        }
    }
}

#[cfg(feature = "opus-decoder")]
struct OpusDecoderCrate(opus_decoder::OpusDecoder, usize);
#[cfg(feature = "opus-decoder")]
impl Engine for OpusDecoderCrate {
    fn decode(&mut self, p: &[u8], out: &mut Vec<f32>) -> Result<usize, String> {
        let ch = self.1;
        run_into(out, ch, |b| {
            self.0.decode_float(p, b, false).map_err(|e| e.to_string())
        })
    }
}
#[cfg(feature = "opus-decoder")]
struct OpusDecoderMs(opus_decoder::OpusMultistreamDecoder, usize);
#[cfg(feature = "opus-decoder")]
impl Engine for OpusDecoderMs {
    fn decode(&mut self, p: &[u8], out: &mut Vec<f32>) -> Result<usize, String> {
        let ch = self.1;
        run_into(out, ch, |b| {
            self.0.decode_float(p, b, false).map_err(|e| e.to_string())
        })
    }
}
#[cfg(feature = "opus-pure")]
struct PureDec(opus_pure::OpusDecoder, usize);
#[cfg(feature = "opus-pure")]
impl Engine for PureDec {
    fn decode(&mut self, p: &[u8], out: &mut Vec<f32>) -> Result<usize, String> {
        let ch = self.1;
        run_into(out, ch, |b| {
            self.0.decode(p, MAX_FRAME, b).map_err(|e| e.to_string())
        })
    }
}
#[cfg(feature = "opus-pure")]
struct PureMs(opus_pure::OpusMSDecoder, usize);
#[cfg(feature = "opus-pure")]
impl Engine for PureMs {
    fn decode(&mut self, p: &[u8], out: &mut Vec<f32>) -> Result<usize, String> {
        let ch = self.1;
        run_into(out, ch, |b| {
            self.0.decode(p, MAX_FRAME, b).map_err(|e| e.to_string())
        })
    }
}
#[cfg(feature = "rusty-opus")]
struct RustyDec(rusty_opus::OpusDecoder, usize);
#[cfg(feature = "rusty-opus")]
impl Engine for RustyDec {
    fn decode(&mut self, p: &[u8], out: &mut Vec<f32>) -> Result<usize, String> {
        let ch = self.1;
        run_into(out, ch, |b| {
            self.0.decode(p, MAX_FRAME, b).map_err(|e| e.to_string())
        })
    }
}
#[cfg(feature = "rusty-opus")]
struct RustyMs(rusty_opus::multistream::OpusMSDecoder, usize);
#[cfg(feature = "rusty-opus")]
impl Engine for RustyMs {
    fn decode(&mut self, p: &[u8], out: &mut Vec<f32>) -> Result<usize, String> {
        let ch = self.1;
        run_into(out, ch, |b| {
            self.0.decode(p, MAX_FRAME, b).map_err(|e| e.to_string())
        })
    }
}
#[cfg(feature = "opuscule")]
struct OpusculeDec(opuscule::Decoder, usize);
#[cfg(feature = "opuscule")]
impl Engine for OpusculeDec {
    fn decode(&mut self, p: &[u8], out: &mut Vec<f32>) -> Result<usize, String> {
        let ch = self.1;
        run_into(out, ch, |b| {
            self.0
                .decode(Some(p), b, false)
                .map_err(|e| format!("{e:?}"))
        })
    }
}
#[cfg(feature = "opuscule")]
struct OpusculeMs(opuscule::MsDecoder, Vec<opuscule::Decoder>, usize);
#[cfg(feature = "opuscule")]
impl Engine for OpusculeMs {
    fn decode(&mut self, p: &[u8], out: &mut Vec<f32>) -> Result<usize, String> {
        let ch = self.2;
        let (ms, subs) = (&mut self.0, &mut self.1);
        run_into(out, ch, |b| {
            ms.decode(subs, Some(p), b, false)
                .map_err(|e| format!("{e:?}"))
        })
    }
}
#[cfg(feature = "opus-rs")]
struct RsDec(opus_rs::OpusDecoder, usize);
#[cfg(feature = "opus-rs")]
impl Engine for RsDec {
    fn decode(&mut self, p: &[u8], out: &mut Vec<f32>) -> Result<usize, String> {
        let ch = self.1;
        run_into(out, ch, |b| {
            self.0.decode(p, MAX_FRAME, b).map_err(|e| e.to_string())
        })
    }
}
#[cfg(feature = "opus-rs")]
struct RsMs(opus_rs::multistream::MultistreamDecoder, usize);
#[cfg(feature = "opus-rs")]
impl Engine for RsMs {
    fn decode(&mut self, p: &[u8], out: &mut Vec<f32>) -> Result<usize, String> {
        let ch = self.1;
        run_into(out, ch, |b| {
            self.0.decode(p, MAX_FRAME, b).map_err(|e| e.to_string())
        })
    }
}

/// libopus 1.6.1 itself (opusic-sys, bundled): a multistream decoder serves family 0 as well.
#[cfg(feature = "libopus")]
struct Libopus(*mut opusic_sys::OpusMSDecoder, usize);
#[cfg(feature = "libopus")]
impl Engine for Libopus {
    fn decode(&mut self, p: &[u8], out: &mut Vec<f32>) -> Result<usize, String> {
        let (st, ch) = (self.0, self.1);
        run_into(out, ch, |b| {
            // SAFETY: st is a live decoder, b holds MAX_FRAME * ch samples, p is a valid slice.
            let n = unsafe {
                opusic_sys::opus_multistream_decode_float(
                    st,
                    p.as_ptr(),
                    p.len() as i32,
                    b.as_mut_ptr(),
                    MAX_FRAME as i32,
                    0,
                )
            };
            if n < 0 {
                Err(format!("libopus error {n}"))
            } else {
                Ok(n as usize)
            }
        })
    }
}
#[cfg(feature = "libopus")]
impl Drop for Libopus {
    fn drop(&mut self) {
        // SAFETY: created by opus_multistream_decoder_create, destroyed once.
        unsafe { opusic_sys::opus_multistream_decoder_destroy(self.0) }
    }
}

fn make(engine: &str, h: &Head) -> Result<Box<dyn Engine>, String> {
    let ch = h.channels;
    let multi = h.family != 0;
    let e = |x: &dyn std::fmt::Debug| format!("{x:?}");
    Ok(match (engine, multi) {
        #[cfg(feature = "libopus")]
        ("libopus", _) => {
            let mut err = 0;
            // SAFETY: plain C call with valid pointers; the mapping has one entry per channel.
            let st = unsafe {
                opusic_sys::opus_multistream_decoder_create(
                    48_000,
                    ch as i32,
                    h.streams as i32,
                    h.coupled as i32,
                    h.mapping.as_ptr(),
                    &mut err,
                )
            };
            if st.is_null() || err != 0 {
                return Err(format!("libopus create error {err}"));
            }
            Box::new(Libopus(st, ch))
        }
        #[cfg(feature = "opus-decoder")]
        ("opus-decoder", false) => Box::new(OpusDecoderCrate(
            opus_decoder::OpusDecoder::new(48_000, ch).map_err(|x| e(&x))?,
            ch,
        )),
        #[cfg(feature = "opus-decoder")]
        ("opus-decoder", true) => Box::new(OpusDecoderMs(
            opus_decoder::OpusMultistreamDecoder::new(48_000, ch, h.streams, h.coupled, &h.mapping)
                .map_err(|x| e(&x))?,
            ch,
        )),
        #[cfg(feature = "opus-pure")]
        ("opus-pure", false) => Box::new(PureDec(
            opus_pure::OpusDecoder::new(48_000, ch).map_err(|x| e(&x))?,
            ch,
        )),
        #[cfg(feature = "opus-pure")]
        ("opus-pure", true) => Box::new(PureMs(
            opus_pure::OpusMSDecoder::new(48_000, ch, h.family).map_err(|x| e(&x))?,
            ch,
        )),
        #[cfg(feature = "rusty-opus")]
        ("rusty-opus", false) => Box::new(RustyDec(
            rusty_opus::OpusDecoder::new(48_000, ch).map_err(|x| e(&x))?,
            ch,
        )),
        #[cfg(feature = "rusty-opus")]
        ("rusty-opus", true) => Box::new(RustyMs(
            rusty_opus::multistream::OpusMSDecoder::new(48_000, ch, h.family as i32)
                .map_err(|x| e(&x))?,
            ch,
        )),
        #[cfg(feature = "opuscule")]
        ("opuscule", false) => {
            let c = if ch == 1 {
                opuscule::Channels::Mono
            } else {
                opuscule::Channels::Stereo
            };
            Box::new(OpusculeDec(
                opuscule::Decoder::new(opuscule::SampleRate::Hz48000, c),
                ch,
            ))
        }
        #[cfg(feature = "opuscule")]
        ("opuscule", true) => {
            let ms = opuscule::MsDecoder::new(ch, h.streams, h.coupled, &h.mapping)
                .map_err(|x| e(&x))?;
            let subs = (0..ms.nb_streams())
                .map(|s| {
                    opuscule::Decoder::new(opuscule::SampleRate::Hz48000, ms.stream_channels(s))
                })
                .collect();
            Box::new(OpusculeMs(ms, subs, ch))
        }
        #[cfg(feature = "opus-rs")]
        ("opus-rs", false) => Box::new(RsDec(
            opus_rs::OpusDecoder::new(48_000, ch).map_err(|x| x.to_string())?,
            ch,
        )),
        #[cfg(feature = "opus-rs")]
        ("opus-rs", true) => {
            let t = opus_rs::multistream::ChannelMappingTable::parse(h.family, ch as u8, &h.tail)
                .ok_or("bad mapping table")?;
            Box::new(RsMs(
                opus_rs::multistream::MultistreamDecoder::new(48_000, t)
                    .map_err(|x| x.to_string())?,
                ch,
            ))
        }
        _ => return Err(format!("unknown engine {engine}")),
    })
}

/// Decodes every packet, applies Symphonia's trims; returns interleaved PCM and the error count.
fn decode_all(engine: &str, d: &Demuxed) -> Result<(Vec<f32>, Vec<String>), String> {
    let ch = d.head.channels;
    let mut dec = make(engine, &d.head)?;
    let mut pcm = Vec::new();
    let mut errors = Vec::new();
    let mut scratch = Vec::new();
    // Symphonia 0.6.1's Ogg demuxer reports the pre-skip as track.delay but leaves trim_start at 0
    // (and counts it in the packets' duration); it trims the end. So the pre-skip is dropped here.
    let mut skip = d.head.pre_skip;
    for (i, p) in d.packets.iter().enumerate() {
        scratch.clear();
        match catch_unwind(AssertUnwindSafe(|| dec.decode(&p.data, &mut scratch))) {
            Ok(Ok(n)) => {
                let pre = skip.min(n);
                skip -= pre;
                let from = (p.trim_start + pre).min(n);
                let to = n.saturating_sub(p.trim_end).max(from);
                pcm.extend_from_slice(&scratch[from * ch..to * ch]);
            }
            Ok(Err(e)) => errors.push(format!("packet {i}: {e}")),
            Err(_) => {
                errors.push(format!("packet {i}: PANIC"));
                break;
            }
        }
    }
    Ok((pcm, errors))
}

fn compare(pcm: &[f32], reference: &[f32], ch: usize) -> String {
    let n = pcm.len().min(reference.len());
    let (mut max, mut sq, mut sig) = (0f64, 0f64, 0f64);
    let mut at = 0;
    for i in 0..n {
        let x = f64::from(pcm[i]);
        let r = f64::from(reference[i]);
        let diff = (x - r).abs();
        if diff > max {
            max = diff;
            at = i / ch;
        }
        sq += diff * diff;
        sig += r * r;
    }
    let rms = (sq / n.max(1) as f64).sqrt();
    let snr = if sq > 0.0 {
        10.0 * (sig / sq).log10()
    } else {
        f64::INFINITY
    };
    format!("max_diff={max:.6} (frame {at}) rms_diff={rms:.7} snr_db={snr:.1}")
}

/// ffmpeg writes 5.1 in the order FL FR FC LFE BL BR; Opus family 1 delivers FL FC FR BL BR LFE.
fn vorbis_to_ffmpeg_51(pcm: &mut [f32]) {
    for f in pcm.chunks_exact_mut(6) {
        let v = [f[0], f[1], f[2], f[3], f[4], f[5]];
        f.copy_from_slice(&[v[0], v[2], v[1], v[5], v[3], v[4]]);
    }
}

fn read_f32(path: &str) -> Vec<f32> {
    std::fs::read(path)
        .unwrap()
        .chunks_exact(4)
        .map(|b| f32::from_le_bytes([b[0], b[1], b[2], b[3]]))
        .collect()
}

fn main() {
    let a: Vec<String> = std::env::args().collect();
    std::panic::set_hook(Box::new(|_| {}));
    match a.get(1).map(String::as_str) {
        Some("info") => {
            let d = demux(&a[2]).unwrap();
            let dur: usize = d.packets.iter().map(|p| p.dur).sum();
            let total: usize = d
                .packets
                .iter()
                .map(|p| p.dur + p.trim_start + p.trim_end)
                .sum();
            println!(
                "channels={} family={} streams={} coupled={} pre_skip={} packets={} sum(dur)={} sum(dur+trims)={} track.num_frames={:?} track.delay={:?} first_trim=({},{}) last_trim=({},{})",
                d.head.channels,
                d.head.family,
                d.head.streams,
                d.head.coupled,
                d.head.pre_skip,
                d.packets.len(),
                dur,
                total,
                d.num_frames,
                d.delay,
                d.packets[0].trim_start,
                d.packets[0].trim_end,
                d.packets.last().unwrap().trim_start,
                d.packets.last().unwrap().trim_end
            );
        }
        Some("decode") => {
            let (engine, path) = (a[2].as_str(), a[3].as_str());
            let d = demux(path).unwrap();
            let ch = d.head.channels;
            let sum_dur: usize = d.packets.iter().map(|p| p.dur).sum();
            // Time the decoding alone, best of three.
            let mut best = f64::MAX;
            let mut result = None;
            for _ in 0..3 {
                let t = Instant::now();
                let r = decode_all(engine, &d);
                best = best.min(t.elapsed().as_secs_f64());
                result = Some(r);
            }
            let (mut pcm, errors) = match result.unwrap() {
                Ok(x) => x,
                Err(e) => {
                    println!("{engine} {path}: cannot start: {e}");
                    return;
                }
            };
            let frames = pcm.len() / ch;
            let secs = frames as f64 / 48_000.0;
            let nonfinite = pcm.iter().filter(|x| !x.is_finite()).count();
            let peak = pcm.iter().fold(0f32, |m, x| m.max(x.abs()));
            if ch == 6 {
                vorbis_to_ffmpeg_51(&mut pcm);
            }
            let mut line = format!(
                "{engine} {path}: frames={frames} (symphonia says {sum_dur}) errors={} nonfinite={nonfinite} peak={peak:.3} decode_s={best:.4} speed={:.0}x",
                errors.len(),
                secs / best
            );
            if let Some(r) = a.get(4) {
                let reference = read_f32(r);
                line += &format!(
                    " ref_frames={} {}",
                    reference.len() / ch,
                    compare(&pcm, &reference, ch)
                );
            }
            if let Some(e) = errors.first() {
                line += &format!(" first_error=[{e}]");
            }
            println!("{line}");
            if let Ok(out) = std::env::var("OPUS_SPIKE_OUT") {
                let mut f = File::create(out).unwrap();
                for x in &pcm {
                    f.write_all(&x.to_le_bytes()).unwrap();
                }
            }
        }
        #[cfg(feature = "symphonia-adapter-libopus")]
        Some("symphonia") => {
            // The path the core would take: Symphonia's own decoder interface, libopus registered
            // through symphonia-adapter-libopus, gapless on, as core/src/audio/mod.rs does.
            use symphonia::core::codecs::audio::AudioDecoderOptions;
            use symphonia::core::codecs::registry::CodecRegistry;
            let path = a[2].as_str();
            let file = File::open(path).unwrap();
            let stream =
                MediaSourceStream::new(Box::new(file), MediaSourceStreamOptions::default());
            let mut hint = Hint::new();
            hint.with_extension("opus");
            let mut format = symphonia::default::get_probe()
                .probe(
                    &hint,
                    stream,
                    FormatOptions::default(),
                    MetadataOptions::default(),
                )
                .unwrap();
            let track = format.first_track(TrackType::Audio).unwrap();
            let id = track.id;
            let Some(CodecParameters::Audio(params)) = &track.codec_params else {
                panic!("no params")
            };
            let mut registry = CodecRegistry::new();
            registry.register_audio_decoder::<symphonia_adapter_libopus::OpusDecoder>();
            let mut decoder = registry
                .make_audio_decoder(params, &AudioDecoderOptions::default().gapless(true))
                .unwrap();
            let mut pcm: Vec<f32> = Vec::new();
            let mut chunk = Vec::new();
            let mut channels = 0;
            let t = Instant::now();
            while let Ok(Some(p)) = format.next_packet() {
                if p.track_id != id {
                    continue;
                }
                let buf = decoder.decode(&p).unwrap();
                channels = buf.spec().channels().count();
                buf.copy_to_vec_interleaved(&mut chunk);
                pcm.extend_from_slice(&chunk);
            }
            let secs = t.elapsed().as_secs_f64();
            if channels == 6 {
                vorbis_to_ffmpeg_51(&mut pcm);
            }
            let mut line = format!(
                "symphonia+adapter {path}: channels={channels} frames={} demux+decode_s={secs:.4}",
                pcm.len() / channels
            );
            if let Some(r) = a.get(3) {
                let reference = read_f32(r);
                line += &format!(
                    " ref_frames={} {}",
                    reference.len() / channels,
                    compare(&pcm, &reference, channels)
                );
            }
            println!("{line}");
        }
        Some("fuzz") => {
            let (engine, path) = (a[2].as_str(), a[3].as_str());
            let n: usize = a.get(4).map_or(3000, |s| s.parse().unwrap());
            let d = demux(path).unwrap();
            let mut dec = make(engine, &d.head).unwrap();
            let mut state = 0x2545_f491_4f6c_dd1d_u64;
            let mut next = || {
                state ^= state << 13;
                state ^= state >> 7;
                state ^= state << 17;
                state
            };
            let (mut ok, mut err, mut panics, mut bad_out) = (0, 0, 0, 0);
            let mut scratch = Vec::new();
            let t = Instant::now();
            for i in 0..n {
                let mut p = d.packets[next() as usize % d.packets.len()].data.clone();
                match i % 4 {
                    0 => {
                        let k = 1 + next() as usize % 4;
                        for _ in 0..k {
                            let at = next() as usize % p.len();
                            p[at] ^= 1 << (next() % 8);
                        }
                    }
                    1 => p.truncate(next() as usize % p.len()),
                    2 => p = (0..(1 + next() % 300)).map(|_| next() as u8).collect(),
                    _ => {
                        let at = next() as usize % p.len();
                        p[at] = next() as u8;
                    }
                }
                scratch.clear();
                match catch_unwind(AssertUnwindSafe(|| dec.decode(&p, &mut scratch))) {
                    Ok(Ok(_)) => {
                        ok += 1;
                        if scratch.iter().any(|x| !x.is_finite()) {
                            bad_out += 1;
                        }
                    }
                    Ok(Err(_)) => err += 1,
                    Err(_) => {
                        panics += 1;
                        // A panicked decoder may be left in any state: start over.
                        dec = make(engine, &d.head).unwrap();
                    }
                }
            }
            println!(
                "{engine} {path}: fuzz {n} packets: ok={ok} err={err} panics={panics} non-finite-output={bad_out} in {:.1}s",
                t.elapsed().as_secs_f64()
            );
        }
        _ => eprintln!(
            "usage: opus-spike info FILE | decode ENGINE FILE [REF.f32] | fuzz ENGINE FILE [N]"
        ),
    }
}
