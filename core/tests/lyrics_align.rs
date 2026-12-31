//! The alignment pipeline on short generated audio with fake networks (SPEC-lyrics, lyrics-3).
//!
//! The fake separator hands the mix's spectrogram back. The fake speech network turns a
//! scripted label per frame into peaked logits, so every line lands at a known frame.

use std::cell::{Cell, RefCell};
use std::rc::Rc;
use std::sync::{Arc, Mutex};

use tiggidy_core::audio::Pcm;
use tiggidy_core::lyrics::align::{
    Aligned, CancelToken, LyricsError, Passes, Progress, SpeechNetwork, agreement_below_floor,
    agreement_share, align_decoded, align_decoded_passes, confidence_below_floor, frame_count,
    hear, left_out,
};
use tiggidy_core::lyrics::ctc::LABELS;
use tiggidy_core::lyrics::separate::{Network, SeparateError};
use tiggidy_core::lyrics::text::{Line, clean_lines};
use tiggidy_core::models::ModelError;
use tiggidy_core::models::networks::Logits;

/// Frames per full piece of 160,000 samples.
const PIECE_FRAMES: usize = 499;

/// Hands the mix back as the vocals; says when it is dropped.
struct Echo {
    dropped: Rc<Cell<bool>>,
    fail: Option<SeparateError>,
}

impl Echo {
    fn new() -> Self {
        Self {
            dropped: Rc::new(Cell::new(false)),
            fail: None,
        }
    }
}

impl Drop for Echo {
    fn drop(&mut self) {
        self.dropped.set(true);
    }
}

impl Network for Echo {
    fn run(&mut self, spec: &[f32]) -> Result<Vec<f32>, SeparateError> {
        self.fail.clone().map_or_else(|| Ok(spec.to_vec()), Err)
    }
}

/// Frames the network gives for `samples` samples of audio.
fn frames_for(samples: usize) -> usize {
    (samples - 400) / 320 + 1
}

/// Writes `text` into `timeline` from `start`, one frame per character (the star takes the other
/// frames, so a character sits where it scores best, and one frame is all it needs).
fn put(timeline: &mut [usize], start: usize, text: &str) {
    for (i, c) in text.chars().enumerate() {
        let label = LABELS
            .iter()
            .position(|&l| l == c)
            .expect("in the vocabulary");
        timeline[start + i] = label;
    }
}

/// Answers the first `pieces` calls from `timelines[0]` (pass A), the next ones from
/// `timelines[1]` (pass B).
struct Script {
    timelines: [Vec<usize>; 2],
    pieces: usize,
    calls: usize,
    /// Mean and variance of the audio of every call.
    seen: Rc<RefCell<Vec<(f32, f32)>>>,
}

impl Script {
    fn new(timelines: [Vec<usize>; 2], pieces: usize) -> Self {
        Self {
            timelines,
            pieces,
            calls: 0,
            seen: Rc::default(),
        }
    }
}

impl SpeechNetwork for Script {
    fn run(&mut self, audio: &[f32]) -> Result<Logits, ModelError> {
        let (pass, piece) = (self.calls / self.pieces, self.calls % self.pieces);
        self.calls += 1;
        let n = f32::from(u16::try_from(audio.len() / 10).expect("small")) * 10.0;
        let mean = audio.iter().sum::<f32>() / n;
        let var = audio.iter().map(|x| (x - mean) * (x - mean)).sum::<f32>() / n;
        self.seen.borrow_mut().push((mean, var));
        let frames = frames_for(audio.len());
        let mut data = vec![0.0_f32; frames * 28];
        for f in 0..frames {
            let label = self.timelines[pass]
                .get(piece * PIECE_FRAMES + f)
                .copied()
                .unwrap_or(0);
            data[f * 28 + label] = 12.0;
        }
        Ok(Logits {
            frames,
            labels: 28,
            data,
        })
    }
}

fn noise(n: usize, seed: u32) -> Vec<f32> {
    let mut state = seed;
    (0..n)
        .map(|_| {
            state = state.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
            f32::from(u16::try_from(state >> 16).unwrap_or(0)) / 65_536.0 * 0.5
        })
        .collect()
}

/// 44.1 kHz stereo noise of `frames` frames.
fn song(frames: usize) -> Pcm {
    Pcm {
        samples: noise(frames * 2, 5),
        rate: 44_100,
        channels: 2,
    }
}

/// 12 s: two chunks of the separation, two pieces (a full one and one of 32,000 samples).
const TWELVE_SECONDS: usize = 529_200;
/// Frames of the whole 12 s song: 499 + 99.
const TOTAL_FRAMES: usize = PIECE_FRAMES + 99;

/// Records every step; sets the token at step `cancel_at`.
struct Recorder {
    steps: Mutex<Vec<(u32, u32)>>,
    cancel_at: Option<u32>,
    token: Arc<CancelToken>,
}

fn recorder(cancel_at: Option<u32>) -> Recorder {
    Recorder {
        steps: Mutex::new(Vec::new()),
        cancel_at,
        token: Arc::new(CancelToken::new()),
    }
}

impl Progress for Recorder {
    fn step(&self, done: u32, total: u32) {
        self.steps.lock().expect("lock").push((done, total));
        if self.cancel_at == Some(done) {
            self.token.cancel();
        }
    }

    fn note(&self, _: String) {}
}

fn lines(text: &str) -> Vec<Line> {
    clean_lines(text).expect("usable text")
}

fn never_opened() -> Result<Script, LyricsError> {
    panic!("the speech network must not be opened")
}

const TEXT: &str = "ant\ndog\nhug\n1234";

/// Pass A puts the lines at frames 50, 505 (piece 1, frame 6) and 520; pass B 25 frames later for
/// line 1 (500 ms), 51 later for line 2 (1020 ms) and 50 later for line 3 (exactly 1000 ms).
fn script() -> Script {
    let mut a = vec![0; TOTAL_FRAMES];
    let mut b = vec![0; TOTAL_FRAMES];
    put(&mut a, 50, "ant");
    put(&mut a, 505, "dog");
    put(&mut a, 520, "hug");
    put(&mut b, 75, "ant");
    put(&mut b, 556, "dog");
    put(&mut b, 570, "hug");
    Script::new([a, b], 2)
}

fn run(offset: u32, progress: &Recorder) -> Result<Aligned, LyricsError> {
    align_decoded(
        song(TWELVE_SECONDS),
        offset,
        &lines(TEXT),
        Echo::new(),
        || Ok(script()),
        progress,
        &progress.token,
    )
}

#[test]
fn every_aligned_line_gets_pass_a_start_and_the_one_without_letters_none() {
    let progress = recorder(None);
    let aligned = run(0, &progress).expect("aligns");
    let starts: Vec<Option<u32>> = aligned.lines.iter().map(|l| l.start_ms).collect();
    // Line 1: frame 50 is 1000 ms. Line 2: more than 1 s apart, pass A's start all the same
    // (piece 1, frame 505 - 499 = 6 is 10,000 + 120 ms). Line 3: piece 1, frame 520 - 499 = 21
    // is 10,000 + 420 ms. Line 4 has no letters.
    assert_eq!(starts, [Some(1000), Some(10_120), Some(10_420), None]);
    let texts: Vec<&str> = aligned.lines.iter().map(|l| l.text.as_str()).collect();
    assert_eq!(texts, ["ant", "dog", "hug", "1234"]);
    // Two of the three aligned lines agree within 1 s (exactly 1000 ms still agrees).
    assert!((aligned.agreement - 2.0 / 3.0).abs() < 1e-6);
    assert!(aligned.lines[0].confidence > 0.99);
    assert!(aligned.lines[2].confidence > 0.99);
    assert!(aligned.lines[3].confidence.abs() < f64::EPSILON);
}

#[test]
fn the_leading_offset_is_subtracted_and_stops_at_zero() {
    let aligned = run(300, &recorder(None)).expect("aligns");
    assert_eq!(aligned.lines[0].start_ms, Some(700));
    assert_eq!(aligned.lines[2].start_ms, Some(10_120));
    let aligned = run(2000, &recorder(None)).expect("aligns");
    assert_eq!(aligned.lines[0].start_ms, Some(0));
}

#[test]
fn the_passes_are_returned_with_their_own_starts_and_the_offset_subtracted() {
    let passes = align_decoded_passes(
        song(TWELVE_SECONDS),
        300,
        &lines(TEXT),
        Echo::new(),
        || Ok(script()),
        &recorder(None),
        &CancelToken::new(),
    )
    .expect("aligns");
    // Also the line the passes disagree on has both starts; the line without letters has none.
    assert_eq!(
        passes.vocals_ms,
        [Some(700), Some(9820), Some(10_120), None]
    );
    assert_eq!(
        passes.mix_ms,
        [Some(1200), Some(10_840), Some(11_120), None]
    );
    assert_eq!(passes.aligned.lines[1].start_ms, Some(9820));
    assert_eq!(passes.aligned.lines[0].start_ms, Some(700));
    assert!(!passes.low_agreement);
    assert!(!passes.low_confidence);
}

#[test]
fn the_starts_do_not_decrease_from_line_to_line() {
    let aligned = run(0, &recorder(None)).expect("aligns");
    let starts: Vec<u32> = aligned.lines.iter().filter_map(|l| l.start_ms).collect();
    assert_eq!(starts.len(), 3);
    assert!(starts.windows(2).all(|w| w[0] <= w[1]), "{starts:?}");
}

/// Pass A as in `script()`; pass B puts every line more than 1 s from pass A's.
fn disagreeing_script() -> Script {
    let mut a = vec![0; TOTAL_FRAMES];
    let mut b = vec![0; TOTAL_FRAMES];
    put(&mut a, 50, "ant");
    put(&mut a, 505, "dog");
    put(&mut a, 520, "hug");
    put(&mut b, 200, "ant");
    put(&mut b, 300, "dog");
    put(&mut b, 400, "hug");
    Script::new([a, b], 2)
}

#[test]
fn a_song_where_the_passes_never_agree_is_low_agreement_and_the_passes_are_still_there() {
    let error = align_decoded(
        song(TWELVE_SECONDS),
        0,
        &lines(TEXT),
        Echo::new(),
        || Ok(disagreeing_script()),
        &recorder(None),
        &CancelToken::new(),
    );
    assert_eq!(error, Err(LyricsError::LowAgreement));
    let passes = align_decoded_passes(
        song(TWELVE_SECONDS),
        0,
        &lines(TEXT),
        Echo::new(),
        || Ok(disagreeing_script()),
        &recorder(None),
        &CancelToken::new(),
    )
    .expect("the passes");
    assert!(passes.low_agreement);
    assert!(!passes.low_confidence);
    assert!(passes.aligned.agreement.abs() < f32::EPSILON);
    assert_eq!(passes.aligned.lines[1].start_ms, Some(10_120));
}

#[test]
fn a_frame_in_the_second_piece_counts_from_its_start_not_from_499_times_20() {
    let mut a = vec![0; TOTAL_FRAMES];
    let mut b = vec![0; TOTAL_FRAMES];
    // Piece 1 starts at global frame 499 (10,000 ms), so 510 is 10,220 ms; a plain 20 ms per
    // frame would say 10,200.
    put(&mut a, 510, "ant");
    put(&mut b, 510, "ant");
    let aligned = align_decoded(
        song(TWELVE_SECONDS),
        0,
        &lines("ant"),
        Echo::new(),
        || Ok(Script::new([a, b], 2)),
        &recorder(None),
        &CancelToken::new(),
    )
    .expect("aligns");
    assert_eq!(aligned.lines[0].start_ms, Some(10_220));
    assert!((aligned.agreement - 1.0).abs() < 1e-6);
}

#[test]
fn progress_counts_chunks_then_pieces() {
    let progress = recorder(None);
    run(0, &progress).expect("aligns");
    let steps = progress.steps.lock().expect("lock").clone();
    // 2 chunks + 2 pieces of pass A + 2 pieces of pass B.
    let expected: Vec<(u32, u32)> = (1..=6).map(|n| (n, 6)).collect();
    assert_eq!(steps, expected);
}

#[test]
fn each_piece_is_normalised_to_zero_mean_and_unit_variance() {
    let speech = script();
    let seen = Rc::clone(&speech.seen);
    let progress = recorder(None);
    align_decoded(
        song(TWELVE_SECONDS),
        0,
        &lines(TEXT),
        Echo::new(),
        || Ok(speech),
        &progress,
        &progress.token,
    )
    .expect("aligns");
    let seen = seen.borrow();
    assert_eq!(seen.len(), 4);
    for (mean, var) in seen.iter() {
        assert!(mean.abs() < 1e-3, "mean {mean}");
        assert!((var - 1.0).abs() < 1e-3, "variance {var}");
    }
}

#[test]
fn a_silent_piece_reaches_the_network_as_zeros_not_as_nan() {
    let speech = script();
    let seen = Rc::clone(&speech.seen);
    let progress = recorder(None);
    let silent = Pcm {
        samples: vec![0.0; TWELVE_SECONDS * 2],
        rate: 44_100,
        channels: 2,
    };
    // Whether silence aligns is not the question; what the network is handed is.
    let _ = align_decoded(
        silent,
        0,
        &lines(TEXT),
        Echo::new(),
        || Ok(speech),
        &progress,
        &progress.token,
    );
    let seen = seen.borrow();
    assert!(!seen.is_empty());
    for (mean, var) in seen.iter() {
        assert!(*mean == 0.0 && *var == 0.0, "mean {mean}, variance {var}");
    }
}

#[test]
fn cancel_between_chunks_stops() {
    let progress = recorder(Some(1));
    let result = run(0, &progress);
    assert_eq!(result, Err(LyricsError::Cancelled));
    assert_eq!(progress.steps.lock().expect("lock").len(), 1);
}

#[test]
fn cancel_after_the_last_chunk_stops_before_the_first_piece() {
    let progress = recorder(Some(2));
    let result = align_decoded(
        song(TWELVE_SECONDS),
        0,
        &lines(TEXT),
        Echo::new(),
        || Ok(script()),
        &progress,
        &progress.token,
    );
    assert_eq!(result, Err(LyricsError::Cancelled));
    assert_eq!(progress.steps.lock().expect("lock").len(), 2);
}

#[test]
fn cancel_between_pieces_of_pass_b_stops_there() {
    let progress = recorder(Some(5));
    assert_eq!(run(0, &progress), Err(LyricsError::Cancelled));
    assert_eq!(progress.steps.lock().expect("lock").len(), 5);
}

#[test]
fn a_token_cancelled_before_the_start_stops_before_any_step() {
    let progress = recorder(None);
    progress.token.cancel();
    assert!(progress.token.is_cancelled());
    assert_eq!(run(0, &progress), Err(LyricsError::Cancelled));
    assert!(progress.steps.lock().expect("lock").is_empty());
}

#[test]
fn the_separator_is_gone_before_the_speech_network_is_opened() {
    let echo = Echo::new();
    let dropped = Rc::clone(&echo.dropped);
    let progress = recorder(None);
    align_decoded(
        song(TWELVE_SECONDS),
        0,
        &lines(TEXT),
        echo,
        || {
            assert!(
                dropped.get(),
                "the separator must be dropped before MMS opens"
            );
            Ok(script())
        },
        &progress,
        &progress.token,
    )
    .expect("aligns");
}

fn expect_error(
    pcm: Pcm,
    text: &str,
    separator: Echo,
    open: impl FnOnce() -> Result<Script, LyricsError>,
) -> LyricsError {
    let progress = recorder(None);
    align_decoded(
        pcm,
        0,
        &lines(text),
        separator,
        open,
        &progress,
        &progress.token,
    )
    .expect_err("fails")
}

#[test]
fn separator_failures_map_to_the_error_kinds() {
    for (inner, is_model) in [
        (SeparateError::Network(ModelError::Run("boom".into())), true),
        (SeparateError::Output("shape".into()), true),
        (SeparateError::Cancelled, false),
    ] {
        let mut echo = Echo::new();
        echo.fail = Some(inner);
        let error = expect_error(song(TWELVE_SECONDS), TEXT, echo, never_opened);
        if is_model {
            assert!(matches!(error, LyricsError::Model(_)), "{error:?}");
        } else {
            assert_eq!(error, LyricsError::Cancelled);
        }
    }
}

#[test]
fn audio_that_is_not_44100_stereo_is_an_audio_error() {
    let mut pcm = song(1000);
    pcm.rate = 22_050;
    let error = expect_error(pcm, TEXT, Echo::new(), never_opened);
    assert!(matches!(error, LyricsError::Audio(_)), "{error:?}");
}

#[test]
fn a_speech_network_that_fails_is_a_model_error() {
    struct Failing;
    impl SpeechNetwork for Failing {
        fn run(&mut self, _: &[f32]) -> Result<Logits, ModelError> {
            Err(ModelError::Run("boom".into()))
        }
    }
    let progress = recorder(None);
    let error = align_decoded(
        song(TWELVE_SECONDS),
        0,
        &lines(TEXT),
        Echo::new(),
        || Ok(Failing),
        &progress,
        &progress.token,
    )
    .expect_err("fails");
    assert!(matches!(error, LyricsError::Model(_)), "{error:?}");
}

#[test]
fn logits_without_28_labels_are_a_model_error() {
    struct Narrow;
    impl SpeechNetwork for Narrow {
        fn run(&mut self, audio: &[f32]) -> Result<Logits, ModelError> {
            Ok(Logits {
                frames: audio.len(),
                labels: 1,
                data: vec![0.0; audio.len()],
            })
        }
    }
    let progress = recorder(None);
    let error = align_decoded(
        song(TWELVE_SECONDS),
        0,
        &lines(TEXT),
        Echo::new(),
        || Ok(Narrow),
        &progress,
        &progress.token,
    )
    .expect_err("fails");
    assert!(matches!(error, LyricsError::Model(_)), "{error:?}");
}

#[test]
fn a_speech_network_that_does_not_open_is_passed_on() {
    let error = expect_error(song(TWELVE_SECONDS), TEXT, Echo::new(), || {
        Err(LyricsError::Model("no mms".into()))
    });
    assert_eq!(error, LyricsError::Model("no mms".into()));
}

#[test]
fn text_longer_than_the_audio_can_hold_is_no_text() {
    // 700 tokens in 598 frames.
    let text = "ab".repeat(350);
    let error = expect_error(song(TWELVE_SECONDS), &text, Echo::new(), || {
        Ok(Script::new(
            [vec![0; TOTAL_FRAMES], vec![0; TOTAL_FRAMES]],
            2,
        ))
    });
    assert_eq!(error, LyricsError::NoText);
}

/// SPEC-lyrics, *Boundaries*: the answer comes before a network runs, which would take minutes.
#[test]
fn a_text_too_long_for_the_memory_is_no_text_before_any_network_runs() {
    // One sample a second: 20 minutes without the samples of 20 minutes.
    let long = || Pcm {
        samples: vec![0.0; 1200],
        rate: 1,
        channels: 1,
    };
    let progress = recorder(None);
    let aligned = |text: &str| {
        align_decoded(
            long(),
            0,
            &lines(text),
            Echo::new(),
            never_opened,
            &progress,
            &progress.token,
        )
    };
    assert_eq!(aligned(&"la ".repeat(4500)), Err(LyricsError::NoText));
    assert!(progress.steps.lock().expect("lock").is_empty());
    // Below the bound the song goes on to the separation, which refuses this one's rate.
    assert!(matches!(
        aligned(&"la ".repeat(4000)),
        Err(LyricsError::Audio(_))
    ));
}

#[test]
fn audio_too_short_for_one_piece_is_no_text() {
    // 300 samples at 44.1 kHz are 108 at 16 kHz: no piece, no frames.
    let error = expect_error(song(300), TEXT, Echo::new(), || {
        Ok(Script::new([Vec::new(), Vec::new()], 1))
    });
    assert_eq!(error, LyricsError::NoText);
}

#[test]
fn a_short_last_piece_of_at_least_400_samples_is_used_and_a_shorter_one_is_not() {
    // 160,400 samples at 16 kHz: a full piece and one of 400 (used, 1 frame).
    let progress = recorder(None);
    let result = align_decoded(
        song(442_103),
        0,
        &lines("a"),
        Echo::new(),
        || Ok(Script::new([vec![1; 500], vec![1; 500]], 2)),
        &progress,
        &progress.token,
    );
    // The total is 2 chunks + 2 + 2 pieces; whether the text fits is not the point.
    let _ = result;
    let steps = progress.steps.lock().expect("lock").clone();
    assert_eq!(steps.last().copied(), Some((6, 6)));
    // 160,399 samples: the last piece has 399 samples and is dropped.
    let progress = recorder(None);
    let _ = align_decoded(
        song(442_100),
        0,
        &lines("a"),
        Echo::new(),
        || Ok(Script::new([vec![1; 500], vec![1; 500]], 1)),
        &progress,
        &progress.token,
    );
    let steps = progress.steps.lock().expect("lock").clone();
    assert_eq!(steps.last().copied(), Some((4, 4)));
}

#[test]
fn the_error_texts_say_what_failed() {
    assert!(LyricsError::Audio("x".into()).to_string().contains('x'));
    assert!(LyricsError::Model("y".into()).to_string().contains('y'));
    assert_ne!(LyricsError::NoText.to_string(), "");
    assert_ne!(LyricsError::LowConfidence.to_string(), "");
    assert_ne!(LyricsError::LowAgreement.to_string(), "");
    assert_ne!(
        LyricsError::LowAgreement.to_string(),
        LyricsError::LowConfidence.to_string()
    );
    assert_ne!(LyricsError::Cancelled.to_string(), "");
}

#[test]
fn the_floor_is_at_a_mean_of_0_05() {
    assert!(confidence_below_floor([Some(0.049)]));
    assert!(!confidence_below_floor([Some(0.05)]));
    // The mean decides, not a single line.
    assert!(!confidence_below_floor([Some(0.0), Some(0.2)]));
    assert!(confidence_below_floor([Some(0.0), Some(0.09)]));
}

#[test]
fn lines_without_text_do_not_count_and_no_aligned_line_is_low() {
    assert!(!confidence_below_floor([None, Some(0.05), None]));
    assert!(confidence_below_floor([None, Some(0.049), None]));
    assert!(confidence_below_floor([None, None]));
    assert!(confidence_below_floor(std::iter::empty()));
}

#[test]
fn a_low_mean_gives_low_confidence_and_no_timestamps() {
    let passes = |low_confidence, low_agreement| Passes {
        aligned: Aligned {
            lines: Vec::new(),
            agreement: 0.0,
        },
        low_confidence,
        low_agreement,
        vocals_ms: Vec::new(),
        mix_ms: Vec::new(),
    };
    assert_eq!(
        passes(true, false).into_aligned(),
        Err(LyricsError::LowConfidence)
    );
    assert_eq!(
        passes(false, true).into_aligned(),
        Err(LyricsError::LowAgreement)
    );
    // Confidence is checked first.
    assert_eq!(
        passes(true, true).into_aligned(),
        Err(LyricsError::LowConfidence)
    );
    assert!(passes(false, false).into_aligned().is_ok());
}

/// `agreeing` of `total` aligned lines with starts 0 ms (A) and 1000 ms or 1001 ms (B).
fn pairs(agreeing: usize, total: usize) -> Vec<(Option<u64>, Option<u64>)> {
    (0..total)
        .map(|i| (Some(0), Some(if i < agreeing { 1000 } else { 1001 })))
        .collect()
}

#[test]
fn the_song_needs_an_agreement_of_0_4() {
    assert!(agreement_below_floor(pairs(39, 100)));
    assert!(!agreement_below_floor(pairs(40, 100)));
    assert!(!agreement_below_floor(pairs(2, 5)));
    assert!(agreement_below_floor(pairs(1, 5)));
    assert_eq!(agreement_share(pairs(39, 100)), Some(0.39));
    assert_eq!(agreement_share(pairs(100, 100)), Some(1.0));
}

#[test]
fn lines_without_text_do_not_count_for_the_agreement_and_no_aligned_line_is_low() {
    let mut with_gaps = pairs(2, 5);
    with_gaps.insert(1, (None, None));
    with_gaps.push((None, None));
    assert!(!agreement_below_floor(with_gaps.clone()));
    assert_eq!(agreement_share(with_gaps), Some(0.4));
    assert!(agreement_below_floor([(None, None), (None, None)]));
    assert!(agreement_below_floor(std::iter::empty()));
    assert_eq!(agreement_share(std::iter::empty()), None);
}

#[test]
fn a_song_without_speech_is_low_confidence_but_the_passes_are_still_there() {
    let silent = || Script::new([Vec::new(), Vec::new()], 2);
    let error = align_decoded(
        song(TWELVE_SECONDS),
        0,
        &lines(TEXT),
        Echo::new(),
        || Ok(silent()),
        &recorder(None),
        &CancelToken::new(),
    );
    assert_eq!(error, Err(LyricsError::LowConfidence));
    let passes = align_decoded_passes(
        song(TWELVE_SECONDS),
        0,
        &lines(TEXT),
        Echo::new(),
        || Ok(silent()),
        &recorder(None),
        &CancelToken::new(),
    )
    .expect("the passes");
    assert!(passes.low_confidence);
}

// Pieces without vocals (SPEC-lyrics-speed 4 to 6).

#[test]
fn a_piece_more_than_40_db_below_the_loudest_is_left_out() {
    assert!(left_out(0.009_99, 1.0));
    assert!(left_out(0.0, 0.2));
    assert!(!left_out(0.0101, 1.0));
    assert!(!left_out(1.0, 1.0));
}

#[test]
fn a_piece_exactly_40_db_below_is_run() {
    assert!(!left_out(0.01, 1.0));
    assert!(!left_out(0.005, 0.5));
}

#[test]
fn silent_vocals_leave_nothing_out() {
    assert!(!left_out(0.0, 0.0));
    let speech = Pieces::new(&[""; 4]);
    let runs = Rc::clone(&speech.runs);
    let pcm = Pcm {
        samples: vec![0.0; TWELVE_SECONDS * 2],
        rate: 44_100,
        channels: 2,
    };
    let _ = align_pieces(pcm, "ant", speech, &recorder(None));
    assert_eq!(runs.borrow().len(), 4);
}

/// Answers its n-th call with the n-th text, one letter per frame from frame 6 on.
struct Pieces {
    texts: Vec<&'static str>,
    /// Samples of the audio of every call.
    runs: Rc<RefCell<Vec<usize>>>,
}

impl Pieces {
    fn new(texts: &[&'static str]) -> Self {
        Self {
            texts: texts.to_vec(),
            runs: Rc::default(),
        }
    }
}

impl SpeechNetwork for Pieces {
    fn run(&mut self, audio: &[f32]) -> Result<Logits, ModelError> {
        let call = self.runs.borrow().len();
        self.runs.borrow_mut().push(audio.len());
        let mut timeline = vec![0; frames_for(audio.len())];
        put(&mut timeline, 6, self.texts[call]);
        let mut data = vec![0.0_f32; timeline.len() * 28];
        for (row, label) in data.as_chunks_mut::<28>().0.iter_mut().zip(&timeline) {
            row[*label] = 12.0;
        }
        Ok(Logits {
            frames: timeline.len(),
            labels: 28,
            data,
        })
    }
}

/// 22 s, three pieces; the middle one is 60 dB quieter than the others.
fn song_with_a_quiet_middle() -> Pcm {
    let mut pcm = song(22 * 44_100);
    for sample in &mut pcm.samples[2 * 10 * 44_100..2 * 20 * 44_100] {
        *sample *= 0.001;
    }
    pcm
}

fn align_pieces(
    pcm: Pcm,
    text: &str,
    speech: Pieces,
    progress: &Recorder,
) -> Result<Passes, LyricsError> {
    align_decoded_passes(
        pcm,
        0,
        &lines(text),
        Echo::new(),
        || Ok(speech),
        progress,
        &progress.token,
    )
}

#[test]
fn mms_is_not_run_on_a_left_out_piece() {
    // Pass A runs the first and the last piece, pass B all three.
    let speech = Pieces::new(&["ant", "dog", "ant", "", "dog"]);
    let runs = Rc::clone(&speech.runs);
    let progress = recorder(None);
    align_pieces(song_with_a_quiet_middle(), "ant\ndog", speech, &progress).expect("aligns");
    assert_eq!(*runs.borrow(), [160_000, 32_000, 160_000, 160_000, 32_000],);
    // The left-out piece counts as a finished step: 3 chunks + 3 + 3 pieces.
    let steps = progress.steps.lock().expect("lock").clone();
    assert_eq!(steps, (1..=9).map(|n| (n, 9)).collect::<Vec<_>>());
}

#[test]
fn what_was_heard_says_how_many_pieces_were_left_out() {
    let progress = recorder(None);
    let heard = hear(
        song_with_a_quiet_middle(),
        Echo::new(),
        || Ok(Pieces::new(&["", "", "", "", ""])),
        &progress,
        &progress.token,
    )
    .expect("hears");
    assert_eq!(heard.left_out(), (1, 3));
}

#[test]
fn pass_b_runs_every_piece() {
    // Only the last piece is loud: pass A runs one, pass B three.
    let mut pcm = song(22 * 44_100);
    for sample in &mut pcm.samples[..2 * 20 * 44_100] {
        *sample *= 0.001;
    }
    let speech = Pieces::new(&["ant", "", "", "ant"]);
    let runs = Rc::clone(&speech.runs);
    align_pieces(pcm, "ant", speech, &recorder(None)).expect("aligns");
    assert_eq!(*runs.borrow(), [32_000, 160_000, 160_000, 32_000]);
}

#[test]
fn a_left_out_piece_keeps_the_later_lines_times() {
    let speech = Pieces::new(&["ant", "dog", "ant", "", "dog"]);
    let passes = align_pieces(
        song_with_a_quiet_middle(),
        "ant\ndog",
        speech,
        &recorder(None),
    )
    .expect("aligns");
    assert_eq!(passes.vocals_ms, [Some(120), Some(20_120)]);
    assert_eq!(passes.vocals_ms, passes.mix_ms);
    assert!(passes.aligned.lines.iter().all(|l| l.confidence > 0.99));
}

#[test]
fn a_left_out_piece_has_as_many_frames_as_the_network_would_give() {
    for (samples, frames) in [
        (400, 1),
        (719, 1),
        (720, 2),
        (32_000, 99),
        (160_000, PIECE_FRAMES),
    ] {
        assert_eq!(frame_count(samples), frames, "{samples} samples");
    }
}
