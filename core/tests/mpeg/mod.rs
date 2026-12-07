//! MPEG streams for the decoder's edges, made from the silent MP3 of `support`. They stand apart
//! from it because only the tests that decode need them.

use crate::support;

/// The length of one frame of [`support::mp3`].
const FRAME_LEN: usize = 417;

/// A stereo MP3 of 39 silent frames whose frame `mono` is a mono one, as files put together from
/// two have them.
#[must_use]
pub fn mp3_stereo_with_a_mono_frame(mono: usize) -> Vec<u8> {
    let mut file = support::mp3();
    file[mono * FRAME_LEN + 3] = 0xC0;
    file
}

/// About one second of MPEG-1 Layer II silence (an MP2): a format Symphonia's MPEG reader opens
/// and the core has no decoder for. 128 kbit/s, 44.1 kHz, stereo: 417 bytes a frame.
#[must_use]
pub fn mp2() -> Vec<u8> {
    let mut file = support::mp3();
    for frame in file.as_chunks_mut::<FRAME_LEN>().0 {
        frame[1] = 0xFD;
        frame[2] = 0x80;
    }
    file
}
