//! Listening for genre and mood (SPEC-genre-mood 4 and 6) with small networks built in code, which
//! answer with means of what they were given: so a test sees which rows reached them. Run through
//! the host's ONNX Runtime (`ORT_DYLIB_PATH`, provided by `scripts/check.sh`).

mod onnx;
mod support;

use std::fs::File;
use std::io::{Cursor, Seek, SeekFrom};
use std::os::fd::AsRawFd;
use std::path::{Path, PathBuf};
use std::sync::Once;
use std::sync::atomic::{AtomicUsize, Ordering};

use tiggidy_core::audio::{Pcm, resample, to_mono};
use tiggidy_core::genre_mood::hear::{
    GenreError, Mood, MoodEar, MoodModels, MoodNets, Windows, choose_genres, choose_moods,
    hear_genres, hear_genres_with_library, hear_moods, hear_moods_with_library, hear_styles,
    hear_styles_of, hear_styles_with_library, mood_levels_of, mood_name,
};
use tiggidy_core::genre_mood::mel::{BANDS, MelBands, rows_of};
use tiggidy_core::genre_mood::names::name_styles;
use tiggidy_core::models::networks::Maest;
use tiggidy_core::models::{Settings, init_runtime};
use tiggidy_core::tags::is_top_category;

/// Rows of a MAEST window, and of a patch and between two patches.
const WINDOW: usize = 1876;
const PATCH: usize = 128;
const PATCH_HOP: usize = 64;
/// What MAEST's makers take from every band and divide it by.
const MEAN: f64 = 2.067_556_860_985_54;
const SPREAD: f64 = 2.536_585_641_334_582;
/// The answers of the Jamendo head.
const ANSWERS: usize = 56;
/// The 30 moods as the spec lists them (rule 6): the mood, its place in the head's answer, its
/// threshold and its name in the file.
const TABLE: [(Mood, usize, f32, &str); 30] = [
    (Mood::Calm, 5, 0.008_093, "Calm"),
    (Mood::Cool, 9, 0.020_588, "Cool"),
    (Mood::Dark, 11, 0.081_357, "Dark"),
    (Mood::Deep, 12, 0.058_078, "Deep"),
    (Mood::Dramatic, 15, 0.011_751, "Dramatic"),
    (Mood::Dream, 16, 0.024_791, "Dream"),
    (Mood::Emotional, 17, 0.023_329, "Emotional"),
    (Mood::Energetic, 18, 0.236_345, "Energetic"),
    (Mood::Epic, 19, 0.080_409, "Epic"),
    (Mood::Fun, 22, 0.032_373, "Fun"),
    (Mood::Funny, 23, 0.047_599, "Funny"),
    (Mood::Groovy, 25, 0.014_663, "Groovy"),
    (Mood::Happy, 26, 0.082_359, "Happy"),
    (Mood::Heavy, 27, 0.135_543, "Heavy"),
    (Mood::Hopeful, 29, 0.007_486, "Hopeful"),
    (Mood::Inspiring, 30, 0.022_352, "Inspiring"),
    (Mood::Love, 31, 0.106_431, "Love"),
    (Mood::Meditative, 32, 0.017_025, "Meditative"),
    (Mood::Melancholic, 33, 0.013_607, "Melancholic"),
    (Mood::Motivational, 35, 0.028_335, "Motivational"),
    (Mood::Party, 38, 0.055_942, "Party"),
    (Mood::Positive, 39, 0.017_516, "Positive"),
    (Mood::Powerful, 40, 0.048_461, "Powerful"),
    (Mood::Relaxing, 41, 0.025_421, "Relaxing"),
    (Mood::Romantic, 43, 0.022_801, "Romantic"),
    (Mood::Sad, 44, 0.023_246, "Sad"),
    (Mood::Sexy, 45, 0.012_295, "Sexy"),
    (Mood::Soft, 47, 0.007_963, "Soft"),
    (Mood::Upbeat, 54, 0.038_707, "Upbeat"),
    (Mood::Uplifting, 55, 0.019_868, "Uplifting"),
];

fn library() -> PathBuf {
    PathBuf::from(
        std::env::var_os("ORT_DYLIB_PATH")
            .expect("ORT_DYLIB_PATH names the host's libonnxruntime.so (scripts/check.sh sets it)"),
    )
}

fn runtime() {
    static ONCE: Once = Once::new();
    ONCE.call_once(|| init_runtime(&library()).expect("the runtime loads"));
}

/// A file in a directory of this test run.
///
/// The bytes go to a temporary file next to the final path, which is then renamed onto it. The
/// tests of this binary run as parallel threads of one process and several of them write the same
/// stand-in names, so a plain write would truncate a file that another test is loading; a rename
/// replaces the file in one step, and a reader sees the old file or the whole new one.
fn put(name: &str, bytes: &[u8]) -> PathBuf {
    static STAGED: AtomicUsize = AtomicUsize::new(0);
    let dir = std::env::temp_dir().join(format!("tiggidy-genre-mood-{}", std::process::id()));
    std::fs::create_dir_all(&dir).expect("temp dir");
    let path = dir.join(name);
    let staging = dir.join(format!(
        "{name}.{}.tmp",
        STAGED.fetch_add(1, Ordering::Relaxed)
    ));
    std::fs::write(&staging, bytes).expect("staged");
    std::fs::rename(&staging, &path).expect("renamed onto the final path");
    path
}

fn text(path: &Path) -> String {
    path.to_str().expect("a plain path").to_owned()
}

/// The stand-in for MAEST, open.
fn maest() -> Maest {
    runtime();
    let path = put("maest.onnx", &onnx::mean_of_rows(1876, 96));
    Maest::open(&path, Settings::default()).expect("opens")
}

/// A head with `count` answers, each the embedding's number of the same place, that takes
/// embeddings `size` wide.
fn head_file(name: &str, count: u64, size: onnx::Dim) -> String {
    text(&put(name, &onnx::columns_of_embeddings(0, count, size)))
}

/// Where the stand-ins for `EffNet` and the Jamendo head are.
fn mood_models() -> MoodModels {
    MoodModels {
        effnet: text(&put("effnet.onnx", &onnx::means_of_patches(128, 96))),
        head: head_file("head.onnx", 56, onnx::Dim::Dynamic("size")),
    }
}

fn mood_nets() -> MoodNets {
    runtime();
    MoodNets::open(&mood_models(), Settings::default()).expect("opens")
}

/// A triangle wave that rises from 49 Hz to 7.8 kHz over `frames` frames at 16 kHz: every part of
/// the song sounds different.
fn sweep(frames: usize) -> Vec<i16> {
    let mut phase = 0_usize;
    (0..frames)
        .map(|n| {
            phase = (phase + 200 + n * 31_800 / frames) % 65_536;
            let height = if phase < 32_768 {
                phase
            } else {
                65_536 - phase
            };
            i16::try_from(height / 2).unwrap() - 8192
        })
        .collect()
}

/// Two channels as the models hear them: mixed and brought to 16 kHz as the core does it everywhere,
/// and then louder by the square root of 2, because the spike's ffmpeg mixed stereo to
/// `0.707 * (left + right)` and every threshold was set on what was heard that way.
fn heard_stereo(stereo: &[i16], rate: u32) -> Vec<f32> {
    let pcm = Pcm {
        samples: decoded(stereo),
        rate,
        channels: 2,
    };
    resample(to_mono(pcm), 16_000)
        .expect("resamples")
        .samples
        .into_iter()
        .map(|sample| sample * std::f32::consts::SQRT_2)
        .collect()
}

/// The samples as the decoder gives them.
fn decoded(samples: &[i16]) -> Vec<f32> {
    samples
        .iter()
        .map(|sample| f32::from(*sample) / 32_768.0)
        .collect()
}

/// The mel rows of mono audio at 16 kHz.
fn rows(audio: &[f32]) -> Vec<[f32; BANDS]> {
    MelBands::new().rows(audio)
}

/// What the stand-in for MAEST must answer for a song of these rows: for each band the sigmoid of
/// its normalised mean over a window, the mean of the windows that start at `starts`; rows past the
/// song's end are silence.
fn styles_of(rows: &[[f32; BANDS]], starts: &[usize]) -> Vec<f64> {
    let window = |start: usize, band: usize| {
        let sum: f64 = (start..start + WINDOW)
            .map(|at| (rows.get(at).map_or(0.0, |row| f64::from(row[band])) - MEAN) / SPREAD)
            .sum();
        1.0 / (1.0 + (-sum / 1876.0).exp())
    };
    (0..BANDS)
        .map(|band| {
            starts.iter().map(|start| window(*start, band)).sum::<f64>()
                / f64::from(u8::try_from(starts.len()).unwrap())
        })
        .collect()
}

/// What the stand-ins for `EffNet` and the head must answer: for each of the 56 answers the mean,
/// over the patches, of the mean of the bands of the patch's row of the same place.
fn levels_of(rows: &[[f32; BANDS]]) -> [f64; ANSWERS] {
    let patches = (rows.len() - PATCH) / PATCH_HOP + 1;
    std::array::from_fn(|answer| {
        let sum: f64 = (0..patches)
            .map(|patch| {
                let row = rows[patch * PATCH_HOP + answer];
                row.iter().map(|band| f64::from(*band)).sum::<f64>() / 96.0
            })
            .sum();
        sum / f64::from(u32::try_from(patches).unwrap())
    })
}

/// The 56 answers, all zero but those given by place.
fn answers(given: &[(usize, f32)]) -> [f32; ANSWERS] {
    let mut all = [0.0; ANSWERS];
    for (place, value) in given {
        all[*place] = *value;
    }
    all
}

/// An answer that is `ratio` times the mood's threshold, for `answers`.
fn at(mood: Mood, ratio: f32) -> (usize, f32) {
    (mood.place(), mood.threshold() * ratio)
}

fn assert_close(ours: &[f32], theirs: &[f64]) {
    assert_eq!(ours.len(), theirs.len());
    for (place, (our, their)) in ours.iter().zip(theirs).enumerate() {
        assert!(
            (f64::from(*our) - their).abs() < 1e-4,
            "{place}: {our} is not {their}"
        );
    }
}

/// MAEST's answer for a FLAC.
fn styles(flac: &[u8]) -> Result<Vec<f32>, GenreError> {
    let bytes = flac.to_vec();
    hear_styles_of(|| Ok(Cursor::new(bytes.clone())), &mut maest())
}

// ---- the choice ----

#[test]
fn the_best_genre_is_always_taken_however_unsure() {
    assert_eq!(choose_genres(vec![("a", 0.02), ("b", 0.05)]), ["b"]);
}

#[test]
fn a_second_and_third_genre_need_035_and_six_tenths_of_the_first() {
    assert_eq!(
        choose_genres(vec![("a", 0.5), ("b", 0.35), ("c", 0.3499)]),
        ["a", "b"]
    );
    assert_eq!(
        choose_genres(vec![("a", 0.9), ("b", 0.54), ("c", 0.5399)]),
        ["a", "b"]
    );
    assert_eq!(
        choose_genres(vec![("c", 0.6), ("a", 0.9), ("b", 0.7)]),
        ["a", "b", "c"]
    );
}

#[test]
fn never_more_than_three_genres_and_none_of_none() {
    let four = vec![("a", 0.9), ("b", 0.9), ("c", 0.9), ("d", 0.9)];
    assert_eq!(choose_genres(four).len(), 3);
    assert_eq!(choose_genres(Vec::<(&str, f32)>::new()), [] as [&str; 0]);
}

#[test]
fn the_30_moods_have_their_places_thresholds_and_names() {
    assert_eq!(Mood::ALL.len(), TABLE.len());
    for (mood, place, threshold, name) in TABLE {
        assert_eq!(mood.place(), place, "{name}");
        assert_eq!(mood.threshold(), threshold, "{name}");
        assert_eq!(mood.name(), name);
        assert_eq!(mood_name(mood), name);
    }
    assert_eq!(Mood::ALL, TABLE.map(|row| row.0));
}

#[test]
fn a_mood_is_found_at_its_place_in_the_answer() {
    for (mood, place, _, name) in TABLE {
        assert_eq!(choose_moods(&answers(&[(place, 0.5)])), [mood], "{name}");
    }
}

#[test]
fn the_mood_nearest_its_threshold_is_always_taken() {
    // Energetic is the highest number, as for most songs; measured by its threshold, calm is.
    let levels = answers(&[(Mood::Energetic.place(), 0.3), (Mood::Calm.place(), 0.02)]);
    assert_eq!(choose_moods(&levels), [Mood::Calm, Mood::Energetic]);
    // However unsure: nothing reaches its threshold, the best is given alone.
    let unsure = answers(&[at(Mood::Sad, 0.1), at(Mood::Love, 0.05)]);
    assert_eq!(choose_moods(&unsure), [Mood::Sad]);
}

#[test]
fn a_second_and_third_mood_need_their_threshold() {
    let just_under = answers(&[
        at(Mood::Sad, 3.0),
        at(Mood::Soft, 0.999),
        at(Mood::Dark, 0.999),
    ]);
    assert_eq!(choose_moods(&just_under), [Mood::Sad]);
    let just_at = answers(&[at(Mood::Sad, 3.0), at(Mood::Soft, 1.0), at(Mood::Dark, 1.0)]);
    assert_eq!(choose_moods(&just_at).len(), 3);
    let one_of_two = answers(&[
        at(Mood::Sad, 3.0),
        at(Mood::Soft, 1.0),
        at(Mood::Dark, 0.999),
    ]);
    assert_eq!(choose_moods(&one_of_two), [Mood::Sad, Mood::Soft]);
}

#[test]
fn the_moods_come_in_the_order_of_their_ratios() {
    let levels = answers(&[
        at(Mood::Dark, 2.0),
        at(Mood::Epic, 5.0),
        at(Mood::Funny, 3.0),
    ]);
    assert_eq!(choose_moods(&levels), [Mood::Epic, Mood::Funny, Mood::Dark]);
}

#[test]
fn never_more_than_three_moods() {
    let all = TABLE.map(|(mood, ..)| at(mood, 2.0));
    assert_eq!(choose_moods(&answers(&all)).len(), 3);
}

#[test]
fn the_26_answers_that_are_no_moods_are_never_given() {
    let others: Vec<usize> = (0..ANSWERS)
        .filter(|place| !TABLE.iter().any(|row| row.1 == *place))
        .collect();
    assert_eq!(others.len(), 26);
    // The highest number of all is a theme, and every mood is under its threshold.
    let mut levels = answers(&[at(Mood::Calm, 0.5)]);
    levels[0] = 0.99;
    assert_eq!(choose_moods(&levels), [Mood::Calm]);
    // All 26 at the highest number: only moods come out.
    for place in &others {
        levels[*place] = 1.0;
    }
    assert_eq!(choose_moods(&levels), [Mood::Calm]);
}

// ---- the styles ----

#[test]
fn a_song_is_heard_in_three_windows_at_its_quarters() {
    let song = sweep(45 * 16_000);
    let rows = rows(&decoded(&song));
    assert_eq!(rows.len(), 2812);
    let heard = styles(&support::flac_of(&song, 16_000, 1)).expect("heard");
    assert_close(&heard, &styles_of(&rows, &[234, 468, 702]));
}

#[test]
fn a_song_shorter_than_a_window_is_filled_up_with_silence() {
    let song = sweep(10 * 16_000);
    let rows = rows(&decoded(&song));
    assert!(rows.len() < WINDOW);
    let heard = styles(&support::flac_of(&song, 16_000, 1)).expect("heard");
    assert_close(&heard, &styles_of(&rows, &[0]));
}

#[test]
fn a_song_at_another_rate_in_stereo_is_heard_as_mono_at_16_khz() {
    let stereo: Vec<i16> = support::music_like(35, 44_100, 2);
    let rows = rows(&heard_stereo(&stereo, 44_100));
    let left = rows.len() - WINDOW;
    let heard = styles(&support::flac_of(&stereo, 44_100, 2)).expect("heard");
    assert_close(
        &heard,
        &styles_of(&rows, &[left / 4, left / 2, left * 3 / 4]),
    );
}

#[test]
fn one_channel_is_heard_as_it_is_and_two_alike_louder() {
    let song = sweep(5 * 16_000);
    let twice: Vec<i16> = song.iter().flat_map(|sample| [*sample, *sample]).collect();
    let mono = styles(&support::flac_of(&song, 16_000, 1)).expect("heard");
    assert_close(&mono, &styles_of(&rows(&decoded(&song)), &[0]));
    let stereo = styles(&support::flac_of(&twice, 16_000, 2)).expect("heard");
    assert_close(
        &stereo,
        &styles_of(&rows(&heard_stereo(&twice, 16_000)), &[0]),
    );
    assert!(
        mono.iter()
            .zip(&stereo)
            .any(|(one, two)| (one - two).abs() > 0.001)
    );
}

#[test]
fn a_song_under_three_seconds_is_too_short() {
    let short = support::flac_of(&sweep(3 * 16_000 - 1), 16_000, 1);
    assert_eq!(styles(&short), Err(GenreError::TooShort));
    let enough = support::flac_of(&sweep(3 * 16_000), 16_000, 1);
    assert_eq!(styles(&enough).expect("heard").len(), BANDS);
}

#[test]
fn opus_cannot_be_heard_and_a_broken_file_cannot_be_read() {
    assert!(matches!(
        styles(&support::opus()),
        Err(GenreError::Unsupported(_))
    ));
    assert!(matches!(
        styles(b"no audio at all"),
        Err(GenreError::Damaged(_))
    ));
}

#[test]
fn a_song_that_cannot_be_opened_is_passed_on() {
    let closed = || Err::<Cursor<Vec<u8>>, _>(GenreError::Damaged("closed".into()));
    assert_eq!(
        hear_styles_of(closed, &mut maest()),
        Err(GenreError::Damaged("closed".into()))
    );
}

#[test]
fn a_network_with_another_answer_is_a_model_error() {
    runtime();
    let dims = [
        onnx::Dim::Fixed(1),
        onnx::Dim::Fixed(1876),
        onnx::Dim::Fixed(96),
    ];
    let path = put(
        "not-maest.onnx",
        &onnx::identity_named("input_values", "logits", &dims),
    );
    let mut other = Maest::open(&path, Settings::default()).expect("opens");
    let bytes = support::flac_of(&sweep(4 * 16_000), 16_000, 1);
    let heard = hear_styles_of(|| Ok(Cursor::new(bytes.clone())), &mut other);
    assert!(matches!(heard, Err(GenreError::Model(_))), "{heard:?}");
}

#[test]
fn the_windows_of_an_hour_are_no_larger_than_those_of_a_minute() {
    let minute = Windows::new(usize::try_from(rows_of(60 * 16_000)).unwrap());
    let hour = Windows::new(usize::try_from(rows_of(3600 * 16_000)).unwrap());
    assert_eq!(hour.held(), minute.held());
    assert_eq!(hour.held(), 3 * WINDOW * BANDS);
}

// ---- the moods ----

#[test]
fn each_answer_is_the_mean_of_the_heads_number_over_the_whole_song() {
    let song = sweep(45 * 16_000);
    // 42 patches: one full batch of 32 and a rest.
    let rows = rows(&decoded(&song));
    let flac = Cursor::new(support::flac_of(&song, 16_000, 1));
    let levels = mood_levels_of(flac, &mut mood_nets()).expect("heard");
    assert_close(&levels, &levels_of(&rows));
}

#[test]
fn the_moods_of_a_song_in_stereo_at_another_rate() {
    let stereo: Vec<i16> = support::music_like(5, 48_000, 2);
    let rows = rows(&heard_stereo(&stereo, 48_000));
    let flac = Cursor::new(support::flac_of(&stereo, 48_000, 2));
    let levels = mood_levels_of(flac, &mut mood_nets()).expect("heard");
    assert_close(&levels, &levels_of(&rows));
}

#[test]
fn the_moods_need_three_seconds_too() {
    let short = Cursor::new(support::flac_of(&sweep(3 * 16_000 - 1), 16_000, 1));
    assert_eq!(
        mood_levels_of(short, &mut mood_nets()),
        Err(GenreError::TooShort)
    );
    let enough = Cursor::new(support::flac_of(&sweep(3 * 16_000), 16_000, 1));
    assert!(mood_levels_of(enough, &mut mood_nets()).is_ok());
}

#[test]
fn opus_has_no_mood_and_a_broken_file_neither() {
    let opus = mood_levels_of(Cursor::new(support::opus()), &mut mood_nets());
    assert!(matches!(opus, Err(GenreError::Unsupported(_))));
    let broken = mood_levels_of(Cursor::new(b"no audio at all".to_vec()), &mut mood_nets());
    assert!(matches!(broken, Err(GenreError::Damaged(_))));
}

#[test]
fn a_head_that_fails_is_a_model_error() {
    runtime();
    // A head that wants embeddings of 1280 numbers gets those of the stand-in, which are 128.
    let models = MoodModels {
        head: head_file("head-wide.onnx", 56, onnx::Dim::Fixed(1280)),
        ..mood_models()
    };
    let mut nets = MoodNets::open(&models, Settings::default()).expect("opens");
    let flac = Cursor::new(support::flac_of(&sweep(4 * 16_000), 16_000, 1));
    let heard = mood_levels_of(flac, &mut nets);
    assert!(matches!(heard, Err(GenreError::Model(_))), "{heard:?}");
}

#[test]
fn a_head_with_another_number_of_answers_than_56_is_a_model_error() {
    runtime();
    for (name, count) in [
        ("head-55.onnx", 55),
        ("head-57.onnx", 57),
        ("head-2.onnx", 2),
    ] {
        let models = MoodModels {
            head: head_file(name, count, onnx::Dim::Dynamic("size")),
            ..mood_models()
        };
        let mut nets = MoodNets::open(&models, Settings::default()).expect("opens");
        let flac = Cursor::new(support::flac_of(&sweep(4 * 16_000), 16_000, 1));
        let heard = mood_levels_of(flac, &mut nets);
        assert!(
            matches!(heard, Err(GenreError::Model(_))),
            "{count}: {heard:?}"
        );
    }
}

#[test]
fn an_hour_is_heard_with_no_more_kept_than_a_minute() {
    let mut nets = mood_nets();
    let second = decoded(&sweep(16_000));
    let mut most = [0_usize; 2];
    for (kept, seconds) in most.iter_mut().zip([60, 3600]) {
        let mut ear = MoodEar::new(&mut nets);
        for _ in 0..seconds {
            ear.hear(&second);
            *kept = (*kept).max(ear.held());
        }
        ear.finish().expect("heard");
    }
    // Never more than a batch that is not full yet (31 patches), the patch that grows and a frame.
    let room = 32 * PATCH * BANDS + 512;
    assert!(most[0] <= room && most[1] <= room, "{most:?}");
    assert!(most[1] > room / 2, "the hour was heard: {most:?}");
}

#[test]
fn audio_that_fills_no_patch_is_too_short_for_the_ear() {
    let mut nets = mood_nets();
    let mut ear = MoodEar::new(&mut nets);
    ear.hear(&decoded(&sweep(16_000)));
    assert_eq!(ear.finish(), Err(GenreError::TooShort));
}

// ---- from a descriptor ----

#[test]
fn the_moods_of_an_open_file_are_chosen_from_its_numbers() {
    let song = sweep(20 * 16_000);
    let path = put("song.flac", &support::flac_of(&song, 16_000, 1));
    let file = File::open(&path).expect("opens");
    let moods =
        hear_moods_with_library(&library(), file.as_raw_fd(), &mood_models()).expect("heard");
    let flac = Cursor::new(support::flac_of(&song, 16_000, 1));
    let levels = mood_levels_of(flac, &mut mood_nets()).expect("heard");
    assert_eq!(moods, choose_moods(&levels));
    // The main mood by the table and the stand-ins' numbers, worked out apart from the core.
    let heard = levels_of(&rows(&decoded(&song)));
    let best = TABLE
        .iter()
        .max_by(|a, b| {
            let ratio = |row: &(Mood, usize, f32, &str)| heard[row.1] / f64::from(row.2);
            ratio(a).total_cmp(&ratio(b))
        })
        .expect("a table");
    assert_eq!(moods[0], best.0);
}

#[test]
fn the_styles_of_an_open_file_are_those_of_its_audio() {
    let song = support::flac_of(&sweep(100 * 16_000), 16_000, 1);
    let path = put("styles.flac", &song);
    let file = File::open(&path).expect("opens");
    let model = put("maest-fd.onnx", &onnx::mean_of_rows(1876, 96));
    let heard = hear_styles_with_library(&library(), file.as_raw_fd(), &text(&model));
    assert_eq!(heard, styles(&song));
    assert_eq!(heard.expect("heard").len(), 96);
}

#[test]
fn the_styles_say_a_missing_model_and_a_closed_descriptor() {
    let path = put(
        "styles-short.flac",
        &support::flac_of(&sweep(4 * 16_000), 16_000, 1),
    );
    let file = File::open(&path).expect("opens");
    let heard = hear_styles_with_library(&library(), file.as_raw_fd(), "/nowhere/maest.onnx");
    assert!(matches!(heard, Err(GenreError::Model(_))), "{heard:?}");
    assert!(matches!(
        hear_styles(file.as_raw_fd(), "/nowhere/maest.onnx"),
        Err(GenreError::Model(_))
    ));
    let model = put("maest-closed.onnx", &onnx::mean_of_rows(1876, 96));
    let closed = hear_styles_with_library(&library(), -1, &text(&model));
    assert!(matches!(closed, Err(GenreError::Damaged(_))), "{closed:?}");
    // The descriptor is checked before the model is opened: both are wrong, the descriptor is said.
    let both = hear_styles_with_library(&library(), -1, "/nowhere/maest.onnx");
    assert!(matches!(both, Err(GenreError::Damaged(_))), "{both:?}");
}

#[test]
fn the_styles_of_a_descriptor_that_is_not_at_its_start_are_those_of_its_audio() {
    let song = support::flac_of(&sweep(100 * 16_000), 16_000, 1);
    let path = put("styles-moved.flac", &song);
    let mut file = File::open(&path).expect("opens");
    file.seek(SeekFrom::End(0)).expect("seeks to the end");
    let model = put("maest-moved.onnx", &onnx::mean_of_rows(1876, 96));
    let heard = hear_styles_with_library(&library(), file.as_raw_fd(), &text(&model));
    assert_eq!(heard, styles(&song));
}

#[test]
fn the_genres_of_an_open_file_are_the_names_of_its_400_styles() {
    let song = sweep(100 * 16_000);
    let path = put("genres.flac", &support::flac_of(&song, 16_000, 1));
    let model = put("maest400.onnx", &onnx::four_hundred_of_rows(1876, 96));
    let open = || File::open(&path).expect("opens");
    let (file, again) = (open(), open());
    let heard =
        hear_genres_with_library(&library(), file.as_raw_fd(), &text(&model)).expect("heard");
    // The stand-in gives style `k` the score of band `k % 96`: what comes out is what went in.
    let scores =
        hear_styles_with_library(&library(), again.as_raw_fd(), &text(&model)).expect("heard");
    let rows = rows(&decoded(&song));
    let left = rows.len() - WINDOW;
    assert_eq!(scores.len(), 400);
    assert_close(
        &scores[..96],
        &styles_of(&rows, &[left / 4, left / 2, left * 3 / 4]),
    );
    assert_eq!(scores[96..192], scores[..96]);
    assert_eq!(heard, name_styles(&scores).expect("named"));
    assert!((1..=3).contains(&heard.len()), "{heard:?}");
    assert!(heard.iter().all(|name| !is_top_category(name)));
}

#[test]
fn a_model_with_another_number_of_styles_is_a_model_error() {
    let path = put(
        "genres-96.flac",
        &support::flac_of(&sweep(20 * 16_000), 16_000, 1),
    );
    let file = File::open(&path).expect("opens");
    let model = put("maest96.onnx", &onnx::mean_of_rows(1876, 96));
    let heard = hear_genres_with_library(&library(), file.as_raw_fd(), &text(&model));
    assert!(matches!(heard, Err(GenreError::Model(_))), "{heard:?}");
}

#[test]
fn the_genres_say_a_missing_model_a_closed_descriptor_and_a_short_song() {
    let path = put(
        "genres-short.flac",
        &support::flac_of(&sweep(2 * 16_000), 16_000, 1),
    );
    let file = File::open(&path).expect("opens");
    let model = put("maest400-short.onnx", &onnx::four_hundred_of_rows(1876, 96));
    let short = hear_genres_with_library(&library(), file.as_raw_fd(), &text(&model));
    assert_eq!(short, Err(GenreError::TooShort));
    let missing = hear_genres_with_library(&library(), file.as_raw_fd(), "/nowhere/maest.onnx");
    assert!(matches!(missing, Err(GenreError::Model(_))), "{missing:?}");
    assert!(matches!(
        hear_genres(file.as_raw_fd(), "/nowhere/maest.onnx"),
        Err(GenreError::Model(_))
    ));
    let closed = hear_genres_with_library(&library(), -1, &text(&model));
    assert!(matches!(closed, Err(GenreError::Damaged(_))), "{closed:?}");
}

#[test]
fn a_missing_model_or_a_closed_descriptor_is_said() {
    let path = put(
        "short.flac",
        &support::flac_of(&sweep(4 * 16_000), 16_000, 1),
    );
    let file = File::open(&path).expect("opens");
    let missing = MoodModels {
        head: "/nowhere/head.onnx".into(),
        ..mood_models()
    };
    let heard = hear_moods_with_library(&library(), file.as_raw_fd(), &missing);
    assert!(matches!(heard, Err(GenreError::Model(_))), "{heard:?}");
    assert!(matches!(
        hear_moods(file.as_raw_fd(), &missing),
        Err(GenreError::Model(_))
    ));
    let closed = hear_moods_with_library(&library(), -1, &mood_models());
    assert!(matches!(closed, Err(GenreError::Damaged(_))), "{closed:?}");
}

#[test]
fn every_error_says_what_it_is() {
    let errors = [
        GenreError::Unsupported("opus".into()),
        GenreError::Damaged("cut".into()),
        GenreError::TooShort,
        GenreError::Model("gone".into()),
        GenreError::BadAnswer("no list".into()),
    ];
    let said: Vec<String> = errors.iter().map(ToString::to_string).collect();
    assert_eq!(
        said,
        [
            "cannot be heard: opus",
            "cannot be read: cut",
            "shorter than 3 seconds",
            "the model failed: gone",
            "not a list of genres: no list"
        ]
    );
}
