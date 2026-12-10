//! Listening (SPEC-genre-mood 4 and 6): MAEST over three windows for the styles, `EffNet` and
//! the Jamendo head over the whole song for the moods, and what is chosen from their numbers. The song
//! is heard while it is decoded, so a long one needs no more memory than a short one.

use std::fmt;
use std::io::{Read, Seek};
use std::path::Path;

use super::mel::{BANDS, Rows, rows_of};
use super::names::name_styles;
use crate::audio::flow::{Flow, frames_at};
use crate::audio::{AudioError, decode_to};
use crate::models::ffi::ANDROID_LIBRARY;
use crate::models::networks::{
    EffNet, HEAD_ANSWERS as ANSWERS, MAEST_ROWS, MEL_BANDS, Maest, MoodHead, PATCH_ROWS,
};
use crate::models::{ModelError, Settings, init_runtime};
use crate::tags::fd::duplicate;

const _: () = assert!(
    BANDS == MEL_BANDS,
    "the networks take the rows as they are made"
);

/// The rate the models hear at.
const RATE: u32 = 16_000;
/// A song shorter than this many seconds is too short to say anything about (rule 4).
const SHORTEST_S: u64 = 3;
/// What MAEST's makers take from every band, and divide it by (twice the spread), before the
/// network sees it (`spikes/genre-mood/maest.py`).
const MAEST_MEAN: f32 = 2.067_556_9;
const MAEST_SPREAD: f32 = 2.536_585_6;
/// Rows from one `EffNet` patch to the next.
const PATCH_HOP: usize = 64;
/// Patches `EffNet` gets at once.
const BATCH: usize = 32;
/// A second or third genre needs this score, and this part of the first one's (rule 4).
const MORE_FROM: f32 = 0.35;
const MORE_PART: f32 = 0.6;

/// Why a song's genre or mood could not be heard.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
pub enum GenreError {
    /// A format the core does not decode, Opus among them.
    Unsupported(String),
    /// A file that is damaged or is no audio.
    Damaged(String),
    /// A song under three seconds.
    TooShort,
    /// A model that is missing, does not load or does not run.
    Model(String),
    /// A `MusicBrainz` answer that is no list of genres.
    BadAnswer(String),
}

impl fmt::Display for GenreError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Unsupported(what) => write!(f, "cannot be heard: {what}"),
            Self::Damaged(why) => write!(f, "cannot be read: {why}"),
            Self::TooShort => write!(f, "shorter than {SHORTEST_S} seconds"),
            Self::Model(why) => write!(f, "the model failed: {why}"),
            Self::BadAnswer(why) => write!(f, "not a list of genres: {why}"),
        }
    }
}

impl std::error::Error for GenreError {}

impl From<AudioError> for GenreError {
    fn from(error: AudioError) -> Self {
        match error {
            AudioError::Unsupported(what) => Self::Unsupported(what),
            other => Self::Damaged(other.to_string()),
        }
    }
}

impl From<ModelError> for GenreError {
    fn from(error: ModelError) -> Self {
        Self::Model(error.to_string())
    }
}

/// A mood of the Jamendo head: 30 of its 56 classes (rule 6), in the order of the head's own list.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum Mood {
    Calm,
    Cool,
    Dark,
    Deep,
    Dramatic,
    Dream,
    Emotional,
    Energetic,
    Epic,
    Fun,
    Funny,
    Groovy,
    Happy,
    Heavy,
    Hopeful,
    Inspiring,
    Love,
    Meditative,
    Melancholic,
    Motivational,
    Party,
    Positive,
    Powerful,
    Relaxing,
    Romantic,
    Sad,
    Sexy,
    Soft,
    Upbeat,
    Uplifting,
}

/// Each mood's place in the head's answer, its threshold and its name in the file, in the order
/// of [`Mood::ALL`].
const MOODS: [(usize, f32, &str); 30] = [
    (5, 0.008_093, "Calm"),
    (9, 0.020_588, "Cool"),
    (11, 0.081_357, "Dark"),
    (12, 0.058_078, "Deep"),
    (15, 0.011_751, "Dramatic"),
    (16, 0.024_791, "Dream"),
    (17, 0.023_329, "Emotional"),
    (18, 0.236_345, "Energetic"),
    (19, 0.080_409, "Epic"),
    (22, 0.032_373, "Fun"),
    (23, 0.047_599, "Funny"),
    (25, 0.014_663, "Groovy"),
    (26, 0.082_359, "Happy"),
    (27, 0.135_543, "Heavy"),
    (29, 0.007_486, "Hopeful"),
    (30, 0.022_352, "Inspiring"),
    (31, 0.106_431, "Love"),
    (32, 0.017_025, "Meditative"),
    (33, 0.013_607, "Melancholic"),
    (35, 0.028_335, "Motivational"),
    (38, 0.055_942, "Party"),
    (39, 0.017_516, "Positive"),
    (40, 0.048_461, "Powerful"),
    (41, 0.025_421, "Relaxing"),
    (43, 0.022_801, "Romantic"),
    (44, 0.023_246, "Sad"),
    (45, 0.012_295, "Sexy"),
    (47, 0.007_963, "Soft"),
    (54, 0.038_707, "Upbeat"),
    (55, 0.019_868, "Uplifting"),
];

impl Mood {
    /// The 30 moods, in the order of the head's list of classes.
    pub const ALL: [Self; 30] = [
        Self::Calm,
        Self::Cool,
        Self::Dark,
        Self::Deep,
        Self::Dramatic,
        Self::Dream,
        Self::Emotional,
        Self::Energetic,
        Self::Epic,
        Self::Fun,
        Self::Funny,
        Self::Groovy,
        Self::Happy,
        Self::Heavy,
        Self::Hopeful,
        Self::Inspiring,
        Self::Love,
        Self::Meditative,
        Self::Melancholic,
        Self::Motivational,
        Self::Party,
        Self::Positive,
        Self::Powerful,
        Self::Relaxing,
        Self::Romantic,
        Self::Sad,
        Self::Sexy,
        Self::Soft,
        Self::Upbeat,
        Self::Uplifting,
    ];

    /// The mood's place among the head's 56 answers.
    #[must_use]
    pub fn place(self) -> usize {
        MOODS[self as usize].0
    }

    /// What the mood's number has to reach to say something about a song (rule 6): its 90th
    /// percentile over the spike's 800 songs.
    #[must_use]
    pub fn threshold(self) -> f32 {
        MOODS[self as usize].1
    }

    /// The mood as the file says it: the head's word in English with a capital.
    #[must_use]
    pub fn name(self) -> &'static str {
        MOODS[self as usize].2
    }
}

/// The mood as the file says it (rule 6): "Energetic", "Love", "Dream".
#[uniffi::export]
#[must_use]
pub fn mood_name(mood: Mood) -> String {
    mood.name().to_owned()
}

/// Where the files of the mood models are.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct MoodModels {
    /// `discogs-effnet-bsdynamic-1.onnx`.
    pub effnet: String,
    /// `mtg_jamendo_moodtheme-discogs-effnet-1.onnx`.
    pub head: String,
}

/// `EffNet` and the Jamendo head, open.
#[derive(Debug)]
pub struct MoodNets {
    effnet: EffNet,
    head: MoodHead,
}

impl MoodNets {
    /// Opens the two models; the runtime must be initialised.
    ///
    /// # Errors
    ///
    /// What `Session::open` returns for the first file that fails.
    pub fn open(models: &MoodModels, settings: Settings) -> Result<Self, ModelError> {
        Ok(Self {
            effnet: EffNet::open(Path::new(&models.effnet), settings)?,
            head: MoodHead::open(Path::new(&models.head), settings)?,
        })
    }

    /// Each of the head's answers, added up over `patches`.
    fn sums(&mut self, patches: &[f32]) -> Result<[f32; ANSWERS], ModelError> {
        let embeddings = self.effnet.run(patches)?;
        let mut sums = [0.0; ANSWERS];
        for patch in self.head.run(&embeddings)?.as_chunks::<ANSWERS>().0 {
            for (sum, answer) in sums.iter_mut().zip(patch) {
                *sum += answer;
            }
        }
        Ok(sums)
    }
}

/// The best of `candidates` (a genre and its score each), and up to two more that are sure on
/// their own and close to the first (rule 4), the best first. None of none.
#[must_use]
pub fn choose_genres<T>(mut candidates: Vec<(T, f32)>) -> Vec<T> {
    candidates.sort_by(|a, b| b.1.total_cmp(&a.1));
    let best = candidates.first().map_or(0.0, |first| first.1);
    candidates
        .into_iter()
        .take(3)
        .enumerate()
        .filter(|(place, (_, score))| {
            *place == 0 || (*score >= MORE_FROM && *score >= MORE_PART * best)
        })
        .map(|(_, (genre, _))| genre)
        .collect()
}

/// The moods of a song with these numbers, the head's 56 means (rule 6): each mood is measured by
/// its threshold; the one that is highest that way always, and up to two more that reach theirs.
/// The head's other 26 answers are never given.
#[must_use]
pub fn choose_moods(levels: &[f32; ANSWERS]) -> Vec<Mood> {
    let mut ratios: Vec<(Mood, f32)> = Mood::ALL
        .into_iter()
        .map(|mood| (mood, levels[mood.place()] / mood.threshold()))
        .collect();
    ratios.sort_by(|a, b| b.1.total_cmp(&a.1));
    ratios
        .into_iter()
        .take(3)
        .enumerate()
        .filter(|(place, (_, ratio))| *place == 0 || *ratio >= 1.0)
        .map(|(_, (mood, _))| mood)
        .collect()
}

/// How much louder than their mean two channels are heard: the spike's ffmpeg mixed stereo to
/// `0.707 * (left + right)`, and the thresholds of rules 4 and 6 were set, and the owner's verdict
/// given, on what the models heard that way (genre-mood-5). One channel, or more than two, which
/// the spike did not meet, are heard as their mean.
fn gain(channels: u16) -> Option<f32> {
    (channels == 2).then_some(std::f32::consts::SQRT_2)
}

/// Passes `given` on, louder by `gain`; `loud` is the room for it.
fn pass(given: &[f32], gain: Option<f32>, loud: &mut Vec<f32>, each: &mut impl FnMut(&[f32])) {
    match gain {
        None => each(given),
        Some(gain) => {
            loud.clear();
            loud.extend(given.iter().map(|sample| sample * gain));
            each(loud);
        }
    }
}

/// Decodes the song in `reader` and gives `each` its audio as the models hear it, mono at 16 kHz,
/// piece by piece. Returns the song's frames and rate.
fn listen<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    mut each: impl FnMut(&[f32]),
) -> Result<(u64, u32), GenreError> {
    let mut flow: Option<Flow> = None;
    let mut heard = Ok(());
    let mut song_rate = 0;
    let mut louder = None;
    let mut loud = Vec::new();
    decode_to(reader, None, |samples, rate, channels| {
        if heard.is_ok() {
            song_rate = rate;
            louder = gain(channels);
            let mut sink = |given: &[f32]| pass(given, louder, &mut loud, &mut each);
            heard = match &mut flow {
                Some(flow) => flow.hear(samples, &mut sink),
                None => Flow::new(rate, channels, RATE).and_then(|mut new| {
                    let done = new.hear(samples, &mut sink);
                    flow = Some(new);
                    done
                }),
            };
        }
    })?;
    heard?;
    let mut frames = 0;
    if let Some(mut flow) = flow {
        flow.finish(&mut |given| pass(given, louder, &mut loud, &mut each))?;
        frames = flow.frames();
    }
    Ok((frames, song_rate))
}

/// The three windows MAEST hears of a song (rule 4), filled row by row as the song goes by. A
/// song shorter than a window has one, filled up with silence.
#[derive(Debug)]
pub struct Windows {
    starts: Vec<usize>,
    values: Vec<Vec<f32>>,
    at: usize,
}

impl Windows {
    /// The windows of a song of `rows` rows: they start at 1/4, 1/2 and 3/4 of what is left after
    /// a window's length.
    #[must_use]
    pub fn new(rows: usize) -> Self {
        let starts: Vec<usize> = match rows.saturating_sub(MAEST_ROWS) {
            0 => vec![0],
            left => (1..=3).map(|quarter| left * quarter / 4).collect(),
        };
        let silence = -MAEST_MEAN / MAEST_SPREAD;
        Self {
            values: vec![vec![silence; MAEST_ROWS * BANDS]; starts.len()],
            starts,
            at: 0,
        }
    }

    /// Takes the song's next row.
    pub fn row(&mut self, row: &[f32; BANDS]) {
        for (start, values) in self.starts.iter().zip(&mut self.values) {
            let place = self
                .at
                .checked_sub(*start)
                .filter(|place| *place < MAEST_ROWS);
            if let Some(place) = place {
                for (slot, band) in values[place * BANDS..][..BANDS].iter_mut().zip(row) {
                    *slot = (band - MAEST_MEAN) / MAEST_SPREAD;
                }
            }
        }
        self.at += 1;
    }

    /// The numbers kept: the same for a song of an hour as for one of a minute.
    #[must_use]
    pub fn held(&self) -> usize {
        self.values.iter().map(Vec::len).sum()
    }
}

/// What MAEST says of the song `source` opens: a score from 0 to 1 for each of its styles, in the
/// model's order, the mean of its windows. `source` is asked twice, for the song's length and
/// for the song.
///
/// # Errors
///
/// `Unsupported` and `Damaged` as the decoder says, `TooShort` for a song under three seconds,
/// `Model` when the network fails; and what `source` returns.
pub fn hear_styles_of<R: Read + Seek + Send + Sync + 'static>(
    mut source: impl FnMut() -> Result<R, GenreError>,
    maest: &mut Maest,
) -> Result<Vec<f32>, GenreError> {
    let (mut frames, mut song_rate) = (0_u64, 0_u32);
    decode_to(source()?, None, |samples, rate, channels| {
        let heard = samples.len() / usize::from(channels.max(1));
        frames += u64::try_from(heard).unwrap_or(u64::MAX);
        song_rate = rate;
    })?;
    if frames < SHORTEST_S * u64::from(song_rate) {
        return Err(GenreError::TooShort);
    }
    let rows = rows_of(frames_at(frames, song_rate, RATE));
    let mut windows = Windows::new(usize::try_from(rows).unwrap_or(usize::MAX));
    let mut mel = Rows::new();
    listen(source()?, |samples| {
        mel.hear(samples, |row| windows.row(row));
    })?;
    mel.finish(|row| windows.row(row));
    let mut sums: Vec<f32> = Vec::new();
    let mut count = 0.0_f32;
    for window in &windows.values {
        let scores = maest.run(window)?;
        sums.resize(scores.len(), 0.0);
        for (sum, score) in sums.iter_mut().zip(scores) {
            *sum += 1.0 / (1.0 + (-score).exp());
        }
        count += 1.0;
    }
    Ok(sums.into_iter().map(|sum| sum / count).collect())
}

/// Hears a song for its moods as its audio comes: the rows become patches, the patches go to
/// the networks in batches, and only the sums are kept.
#[derive(Debug)]
pub struct MoodEar<'a> {
    mel: Rows,
    patches: Patches<'a>,
}

#[derive(Debug)]
struct Patches<'a> {
    nets: &'a mut MoodNets,
    /// The rows of the patch that is growing.
    patch: Vec<f32>,
    /// The patches that wait for a full batch.
    batch: Vec<f32>,
    sums: [f32; ANSWERS],
    count: f32,
    failed: Option<ModelError>,
}

impl Patches<'_> {
    fn row(&mut self, row: &[f32; BANDS]) {
        self.patch.extend_from_slice(row);
        if self.patch.len() == PATCH_ROWS * BANDS {
            self.batch.extend_from_slice(&self.patch);
            self.patch.drain(..PATCH_HOP * BANDS);
            self.count += 1.0;
            if self.batch.len() == BATCH * PATCH_ROWS * BANDS {
                self.run();
            }
        }
    }

    /// Runs the batch, unless a run has failed already.
    fn run(&mut self) {
        if self.failed.is_none() && !self.batch.is_empty() {
            match self.nets.sums(&self.batch) {
                Ok(sums) => self
                    .sums
                    .iter_mut()
                    .zip(sums)
                    .for_each(|(all, new)| *all += new),
                Err(error) => self.failed = Some(error),
            }
        }
        self.batch.clear();
    }
}

impl<'a> MoodEar<'a> {
    /// An ear that asks `nets`.
    pub fn new(nets: &'a mut MoodNets) -> Self {
        Self {
            mel: Rows::new(),
            patches: Patches {
                nets,
                patch: Vec::new(),
                batch: Vec::new(),
                sums: [0.0; ANSWERS],
                count: 0.0,
                failed: None,
            },
        }
    }

    /// Takes the next audio, mono at 16 kHz.
    pub fn hear(&mut self, samples: &[f32]) {
        let Self { mel, patches } = self;
        mel.hear(samples, |row| patches.row(row));
    }

    /// The numbers kept between two calls: the same for a song of an hour as for one of a minute.
    #[must_use]
    pub fn held(&self) -> usize {
        self.mel.held() + self.patches.patch.len() + self.patches.batch.len()
    }

    /// Each of the head's answers for the song, in its order: the mean over the patches.
    ///
    /// # Errors
    ///
    /// `Model` when a network failed, `TooShort` for audio that fills no patch.
    pub fn finish(mut self) -> Result<[f32; ANSWERS], GenreError> {
        let Self { mel, patches } = &mut self;
        mel.finish(|row| patches.row(row));
        patches.run();
        if let Some(error) = self.patches.failed {
            return Err(error.into());
        }
        if self.patches.count == 0.0 {
            return Err(GenreError::TooShort);
        }
        Ok(self.patches.sums.map(|sum| sum / self.patches.count))
    }
}

/// Each of the head's answers for the song in `reader`, in its order (the moods are at
/// [`Mood::place`]).
///
/// # Errors
///
/// `Unsupported` and `Damaged` as the decoder says, `TooShort` for a song under three seconds,
/// `Model` when a network fails.
pub fn mood_levels_of<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    nets: &mut MoodNets,
) -> Result<[f32; ANSWERS], GenreError> {
    let mut ear = MoodEar::new(nets);
    let (frames, rate) = listen(reader, |samples| ear.hear(samples))?;
    if frames < SHORTEST_S * u64::from(rate) {
        return Err(GenreError::TooShort);
    }
    ear.finish()
}

/// The one to three moods of the song open as `fd`, with ONNX Runtime loaded from `library`.
///
/// # Errors
///
/// As [`mood_levels_of`]; `Damaged` also when the descriptor cannot be used, `Model` also when
/// the runtime or a model file does not load.
pub fn hear_moods_with_library(
    library: &Path,
    fd: i32,
    models: &MoodModels,
) -> Result<Vec<Mood>, GenreError> {
    let file = duplicate(fd).map_err(|error| GenreError::Damaged(error.to_string()))?;
    init_runtime(library)?;
    let mut nets = MoodNets::open(models, Settings::default())?;
    mood_levels_of(file, &mut nets).map(|levels| choose_moods(&levels))
}

/// The one to three moods of the song open as `fd`, the surest first (rule 6).
///
/// # Errors
///
/// As [`hear_moods_with_library`].
#[uniffi::export]
pub fn hear_moods(fd: i32, models: &MoodModels) -> Result<Vec<Mood>, GenreError> {
    hear_moods_with_library(Path::new(ANDROID_LIBRARY), fd, models)
}

/// What MAEST says of the song open as `fd`, with ONNX Runtime loaded from `library`: a score
/// from 0 to 1 for each of its styles, in the model's order.
///
/// # Errors
///
/// As [`hear_styles_of`]; `Damaged` also when the descriptor cannot be used, `Model` also when
/// the runtime or the model file does not load. The caller's descriptor stays open, and its
/// position is moved (the duplicates share it).
pub fn hear_styles_with_library(
    library: &Path,
    fd: i32,
    model: &str,
) -> Result<Vec<f32>, GenreError> {
    let open = || duplicate(fd).map_err(|error| GenreError::Damaged(error.to_string()));
    drop(open()?);
    init_runtime(library)?;
    let mut maest = Maest::open(Path::new(model), Settings::default())?;
    hear_styles_of(open, &mut maest)
}

/// The one to three genres of the song open as `fd`, with ONNX Runtime loaded from `library`.
///
/// # Errors
///
/// As [`hear_styles_with_library`]; `Model` also when the network does not answer with a score for
/// each of the table's 400 styles.
pub fn hear_genres_with_library(
    library: &Path,
    fd: i32,
    model: &str,
) -> Result<Vec<String>, GenreError> {
    name_styles(&hear_styles_with_library(library, fd, model)?)
}

/// What MAEST says of the song open as `fd` (rule 4), before anything is chosen or named: the
/// phone's measurement calls it (genre-mood-6), and `hear_genres` names what it gives. The model
/// is opened on every call.
///
/// # Errors
///
/// As [`hear_styles_with_library`].
#[uniffi::export]
pub fn hear_styles(fd: i32, model: &str) -> Result<Vec<f32>, GenreError> {
    hear_styles_with_library(Path::new(ANDROID_LIBRARY), fd, model)
}

/// The one to three genres of the song open as `fd`: what MAEST hears, named by the table
/// (rule 4), the best first. The model is opened on every call.
///
/// # Errors
///
/// As [`hear_genres_with_library`].
#[uniffi::export]
pub fn hear_genres(fd: i32, model: &str) -> Result<Vec<String>, GenreError> {
    hear_genres_with_library(Path::new(ANDROID_LIBRARY), fd, model)
}
