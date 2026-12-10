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

use tiggidy_core::audio::{Pcm, resample, to_mono};
use tiggidy_core::genre_mood::hear::{
    GenreError, Mood, MoodEar, MoodModels, MoodNets, Windows, choose_genres, choose_moods,
    hear_genres, hear_genres_with_library, hear_moods, hear_moods_with_library, hear_styles,
    hear_styles_of, hear_styles_with_library, mood_levels_of,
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
/// Where each stand-in head reads its two numbers, in the order of `Mood::ALL`.
const HEAD_AT: [usize; 5] = [0, 10, 20, 30, 40];
/// Which of the two is the mood's.
const YES: [usize; 5] = [0, 0, 1, 1, 1];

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
fn put(name: &str, bytes: &[u8]) -> PathBuf {
    let dir = std::env::temp_dir().join(format!("tiggidy-genre-mood-{}", std::process::id()));
    std::fs::create_dir_all(&dir).expect("temp dir");
    let path = dir.join(name);
    std::fs::write(&path, bytes).expect("written");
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

/// Where the stand-ins for `EffNet` and the five heads are.
fn mood_models() -> MoodModels {
    let head = |mood: usize| {
        text(&put(
            &format!("head{mood}.onnx"),
            &onnx::two_columns(HEAD_AT[mood] as u64),
        ))
    };
    MoodModels {
        effnet: text(&put("effnet.onnx", &onnx::means_of_patches(128, 96))),
        aggressive: head(0),
        happy: head(1),
        party: head(2),
        relaxed: head(3),
        sad: head(4),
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

/// What the stand-ins for `EffNet` and the heads must answer: for each mood the mean, over the
/// patches, of the mean of the bands of the row its head reads.
fn levels_of(rows: &[[f32; BANDS]]) -> [f64; 5] {
    let patches = (rows.len() - PATCH) / PATCH_HOP + 1;
    std::array::from_fn(|mood| {
        let sum: f64 = (0..patches)
            .map(|patch| {
                let row = rows[patch * PATCH_HOP + HEAD_AT[mood] + YES[mood]];
                row.iter().map(|band| f64::from(*band)).sum::<f64>() / 96.0
            })
            .sum();
        sum / f64::from(u32::try_from(patches).unwrap())
    })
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
fn the_mood_nearest_its_threshold_is_always_taken() {
    // Party is the highest number, as for most songs; measured by its threshold, sad is.
    assert_eq!(choose_moods([0.1, 0.1, 0.8, 0.1, 0.1]), [Mood::Party]);
    assert_eq!(choose_moods([0.1, 0.1, 0.5, 0.1, 0.17]), [Mood::Sad]);
}

#[test]
fn two_more_moods_are_taken_when_they_reach_their_threshold() {
    assert_eq!(
        choose_moods([0.66, 0.45, 0.94, 0.39, 0.9]),
        [Mood::Sad, Mood::Aggressive, Mood::Happy]
    );
    assert_eq!(choose_moods([0.64, 0.44, 0.94, 0.8, 0.17]), [Mood::Relaxed]);
}

#[test]
fn never_more_than_three_moods() {
    assert_eq!(
        choose_moods([0.99, 0.99, 0.99, 0.99, 0.99]),
        [Mood::Sad, Mood::Relaxed, Mood::Happy]
    );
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
fn each_mood_is_the_mean_of_its_heads_number_over_the_whole_song() {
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
    // A head that reads past the embeddings' end gives no two numbers.
    let models = MoodModels {
        sad: text(&put("head-outside.onnx", &onnx::two_columns(127))),
        ..mood_models()
    };
    let mut nets = MoodNets::open(&models, Settings::default()).expect("opens");
    let flac = Cursor::new(support::flac_of(&sweep(4 * 16_000), 16_000, 1));
    let heard = mood_levels_of(flac, &mut nets);
    assert!(matches!(heard, Err(GenreError::Model(_))), "{heard:?}");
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
    assert_eq!(moods, choose_moods(levels));
    assert_eq!(
        moods[0],
        Mood::Sad,
        "the stand-ins give every mood about the same number"
    );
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
        happy: "/nowhere/happy.onnx".into(),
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
