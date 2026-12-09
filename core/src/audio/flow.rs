//! A song as it is decoded, mixed to one channel and brought to a rate piece by piece (SPEC-audio,
//! *Resampling*, "As a flow"): what [`to_mono`](super::to_mono) and [`resample`](super::resample)
//! give for the whole song, without the whole song in memory.

use std::fmt;

use rubato::audioadapter_buffers::direct::InterleavedSlice;
use rubato::{Fft, Resampler};

use super::AudioError;
use super::resample::{CHUNK_FRAMES, output_frames, planned};

/// Mixes and resamples what it hears and passes it on. It keeps less than one piece of the
/// resampler (`CHUNK_FRAMES` frames), however long the song is.
pub struct Flow {
    rate: u32,
    to_rate: u32,
    channels: u16,
    /// `None` when the song has the wanted rate already.
    resampler: Option<Fft<f32>>,
    /// Mono frames that wait for a full piece.
    pending: Vec<f32>,
    /// Where the resampler writes.
    out: Vec<f32>,
    /// Frames of the resampler's delay still to drop.
    skip: usize,
    /// Frames heard.
    frames: u64,
    /// Frames passed on.
    given: u64,
}

impl fmt::Debug for Flow {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("Flow")
            .field("rate", &self.rate)
            .field("to_rate", &self.to_rate)
            .field("frames", &self.frames)
            .finish_non_exhaustive()
    }
}

fn fail(why: impl fmt::Display) -> AudioError {
    AudioError::Unreadable(format!("resampling: {why}"))
}

/// Runs one piece through the resampler and passes on what comes out, without the delay's first
/// frames and at most `room` frames.
fn turn(
    resampler: &mut Fft<f32>,
    piece: &[f32],
    out: &mut [f32],
    skip: &mut usize,
    room: u64,
    sink: &mut dyn FnMut(&[f32]),
) -> Result<u64, AudioError> {
    let space = out.len();
    let input = InterleavedSlice::new(piece, 1, piece.len()).map_err(fail)?;
    let mut output = InterleavedSlice::new_mut(out, 1, space).map_err(fail)?;
    let (_, made) = resampler
        .process_into_buffer(&input, &mut output, None)
        .map_err(fail)?;
    let from = made.min(*skip);
    *skip -= from;
    let upto = from + (made - from).min(usize::try_from(room).unwrap_or(usize::MAX));
    sink(&out[from..upto]);
    Ok(u64::try_from(upto - from).unwrap_or(u64::MAX))
}

/// How many frames `frames` frames at `rate` become at `to_rate`: what a [`Flow`] gives in all.
#[must_use]
pub fn frames_at(frames: u64, rate: u32, to_rate: u32) -> u64 {
    output_frames(frames, rate, to_rate)
}

impl Flow {
    /// A flow for a song of `rate` and `channels` channels, to `to_rate`.
    ///
    /// # Errors
    ///
    /// `Unreadable` when a rate or the channel count is 0, or the resampler cannot be set up.
    pub fn new(rate: u32, channels: u16, to_rate: u32) -> Result<Self, AudioError> {
        if rate == 0 || to_rate == 0 || channels == 0 {
            return Err(fail("rate or channel count is 0"));
        }
        let resampler = if rate == to_rate {
            None
        } else {
            Some(planned(rate, to_rate, 1)?)
        };
        let (space, skip) = resampler
            .as_ref()
            .map_or((0, 0), |r| (r.output_frames_max(), r.output_delay()));
        Ok(Self {
            rate,
            to_rate,
            channels,
            resampler,
            pending: Vec::new(),
            out: vec![0.0; space],
            skip,
            frames: 0,
            given: 0,
        })
    }

    /// Takes the next interleaved `samples` (whole frames) and gives `sink` the mono audio at the
    /// wanted rate that is ready, perhaps none.
    ///
    /// # Errors
    ///
    /// `Unreadable` when the resampler fails.
    pub fn hear(
        &mut self,
        samples: &[f32],
        sink: &mut dyn FnMut(&[f32]),
    ) -> Result<(), AudioError> {
        let width = f32::from(self.channels);
        for frame in samples.chunks_exact(usize::from(self.channels)) {
            self.pending.push(frame.iter().sum::<f32>() / width);
            self.frames += 1;
        }
        let Some(resampler) = self.resampler.as_mut() else {
            sink(&self.pending);
            self.pending.clear();
            return Ok(());
        };
        let mut at = 0;
        while self.pending.len() - at >= CHUNK_FRAMES {
            let piece = &self.pending[at..at + CHUNK_FRAMES];
            self.given += turn(
                resampler,
                piece,
                &mut self.out,
                &mut self.skip,
                u64::MAX,
                sink,
            )?;
            at += CHUNK_FRAMES;
        }
        self.pending.drain(..at);
        Ok(())
    }

    /// Gives `sink` what is left when the song has ended: in all as many frames as the song's
    /// length at the wanted rate, rounded to the nearest.
    ///
    /// # Errors
    ///
    /// `Unreadable` when the resampler fails.
    pub fn finish(&mut self, sink: &mut dyn FnMut(&[f32])) -> Result<(), AudioError> {
        let Some(resampler) = self.resampler.as_mut() else {
            return Ok(());
        };
        let wanted = frames_at(self.frames, self.rate, self.to_rate);
        // The rest, and then silence, until the delayed end of the song has come out.
        self.pending.resize(CHUNK_FRAMES, 0.0);
        while self.given < wanted {
            let room = wanted - self.given;
            self.given += turn(
                resampler,
                &self.pending,
                &mut self.out,
                &mut self.skip,
                room,
                sink,
            )?;
            self.pending.fill(0.0);
        }
        self.pending.clear();
        Ok(())
    }

    /// The frames heard so far, at the song's own rate.
    #[must_use]
    pub fn frames(&self) -> u64 {
        self.frames
    }
}
