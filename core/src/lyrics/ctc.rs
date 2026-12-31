//! CTC forced alignment over MMS emissions: a port of torchaudio's `forced_align` and
//! `merge_tokens` as the alignment spike used them (SPEC-lyrics, *Alignment*).

use std::fmt;

use crate::models::networks::Logits;

/// The vocabulary of the pinned `mms_vocab.json`; the index in this array is the label.
pub const LABELS: [char; 29] = [
    '-', 'a', 'i', 'e', 'n', 'o', 'u', 't', 's', 'r', 'm', 'k', 'l', 'd', 'g', 'h', 'y', 'b', 'p',
    'w', 'c', 'v', 'j', 'z', 'f', '\'', 'q', 'x', '*',
];
/// The CTC blank.
pub const BLANK: usize = 0;
/// The wildcard that absorbs everything that is not a line (silence, music).
pub const STAR: usize = 28;
/// Scores per frame the network gives; `*` is added after them.
pub const NETWORK_LABELS: usize = 28;
/// Columns of an emission row: the network's labels and `*`.
pub const EMISSION_LABELS: usize = 29;
/// Milliseconds of audio one network frame stands for.
pub const FRAME_MS: u64 = 20;
/// Milliseconds of audio in one piece the network is run on.
pub const PIECE_MS: u64 = 10_000;

/// The most the back-pointers of one alignment may take (SPEC-lyrics, *Boundaries*).
pub const MAX_BACK_POINTER_BYTES: usize = 256_000_000;

/// Why alignment was not possible.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum CtcError {
    /// The logits do not have the network's 28 labels, or `data` has the wrong length.
    BadLogits,
    /// A token is the blank or outside the vocabulary.
    BadToken(usize),
    /// A character of a line is not in the vocabulary.
    UnknownChar(char),
    /// There are fewer frames than tokens (plus the blanks between equal neighbours) need.
    TooFewFrames {
        /// Frames the tokens need at least.
        needed: usize,
        /// Frames there are.
        have: usize,
    },
    /// The back-pointers would take more than [`MAX_BACK_POINTER_BYTES`].
    TooLarge {
        /// Bytes they would take.
        bytes: usize,
    },
}

impl fmt::Display for CtcError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::BadLogits => write!(f, "logits do not have {NETWORK_LABELS} labels per frame"),
            Self::BadToken(t) => write!(f, "token {t} is not a label that can be aligned"),
            Self::UnknownChar(c) => write!(f, "character {c:?} is not in the vocabulary"),
            Self::TooFewFrames { needed, have } => {
                write!(
                    f,
                    "{have} frames are too few for the text, it needs {needed}"
                )
            }
            Self::TooLarge { bytes } => write!(f, "the alignment would take {bytes} bytes"),
        }
    }
}

impl std::error::Error for CtcError {}

/// Log-probabilities per frame over the 29 labels, row-major.
#[derive(Debug, Clone, Default, PartialEq)]
pub struct Emissions {
    frames: usize,
    data: Vec<f32>,
}

impl Emissions {
    /// Log-softmax over the network's 28 scores of every frame, then a `*` column of 0.
    ///
    /// # Errors
    ///
    /// `BadLogits` when `logits` does not have 28 labels or its data is not `frames * labels`.
    pub fn from_logits(logits: &Logits) -> Result<Self, CtcError> {
        if logits.labels != NETWORK_LABELS || logits.data.len() != logits.frames * logits.labels {
            return Err(CtcError::BadLogits);
        }
        let mut data = Vec::with_capacity(logits.frames * EMISSION_LABELS);
        let (rows, _) = logits.data.as_chunks::<NETWORK_LABELS>();
        for row in rows {
            let max = row.iter().copied().fold(f32::NEG_INFINITY, f32::max);
            let sum: f32 = row.iter().map(|x| (x - max).exp()).sum();
            let log_sum = max + sum.ln();
            data.extend(row.iter().map(|x| x - log_sum));
            data.push(0.0);
        }
        Ok(Self {
            frames: logits.frames,
            data,
        })
    }

    /// Appends the frames of the next piece.
    pub fn append(&mut self, next: &Self) {
        self.frames += next.frames;
        self.data.extend_from_slice(&next.data);
    }

    /// Number of frames.
    #[must_use]
    pub fn frames(&self) -> usize {
        self.frames
    }

    /// Builds emissions from rows that are already log-probabilities with 29 columns.
    ///
    /// # Errors
    ///
    /// `BadLogits` when `data` is not a whole number of 29-column rows.
    pub fn from_rows(data: Vec<f32>) -> Result<Self, CtcError> {
        if !data.len().is_multiple_of(EMISSION_LABELS) {
            return Err(CtcError::BadLogits);
        }
        Ok(Self {
            frames: data.len() / EMISSION_LABELS,
            data,
        })
    }

    fn at(&self, frame: usize, label: usize) -> f32 {
        self.data[frame * EMISSION_LABELS + label]
    }
}

/// Where a token sits: frames `start..end` (`end` is exclusive, as in torchaudio).
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Span {
    /// First frame of the token.
    pub start: usize,
    /// One past the last frame of the token.
    pub end: usize,
    /// Mean probability (not log) over the frames of the span.
    pub score: f64,
}

/// A frame count as a float; counts here are far below 2^32.
fn as_f64(n: usize) -> f64 {
    f64::from(u32::try_from(n).unwrap_or(u32::MAX))
}

/// Frames `tokens` need at least: one each, and a blank between equal neighbours.
fn frames_needed(tokens: &[usize]) -> usize {
    tokens.len() + tokens.windows(2).filter(|w| w[0] == w[1]).count()
}

/// How many two-bit steps of [`BackPointers`] a byte holds.
const STATES_PER_BYTE: usize = 4;

/// Bytes the steps of one frame take.
fn frame_bytes(states: usize) -> usize {
    states.div_ceil(STATES_PER_BYTE)
}

/// From how many states back (0, 1 or 2) the best path came, for every frame and state: two bits
/// each, a frame starting at a byte of its own.
struct BackPointers {
    /// Bytes of one frame.
    width: usize,
    data: Vec<u8>,
}

impl BackPointers {
    fn new(frames: usize, states: usize) -> Self {
        let width = frame_bytes(states);
        Self {
            width,
            data: vec![0; frames * width],
        }
    }

    /// Keeps the steps of all states of `frame`, each 0, 1 or 2.
    fn set_frame(&mut self, frame: usize, steps: &[u8]) {
        let row = &mut self.data[frame * self.width..][..self.width];
        for (byte, four) in row.iter_mut().zip(steps.chunks(STATES_PER_BYTE)) {
            *byte = four.iter().rev().fold(0, |bits, step| bits << 2 | step);
        }
    }

    fn at(&self, frame: usize, state: usize) -> usize {
        let byte = self.data[frame * self.width + state / STATES_PER_BYTE];
        usize::from(byte >> (2 * (state % STATES_PER_BYTE)) & 0b11)
    }
}

/// Whether `tokens` tokens over `frames` frames can be aligned within
/// [`MAX_BACK_POINTER_BYTES`].
///
/// # Errors
///
/// `TooLarge` when they cannot.
pub fn check_size(frames: usize, tokens: usize) -> Result<(), CtcError> {
    let bytes = frames.saturating_mul(frame_bytes(2 * tokens + 1));
    if bytes > MAX_BACK_POINTER_BYTES {
        return Err(CtcError::TooLarge { bytes });
    }
    Ok(())
}

/// How many tokens [`align_lines`] makes of `lines`: their characters, and the `*` around them.
#[must_use]
pub fn token_count(lines: &[&str]) -> usize {
    let own = lines.iter().map(|line| line.chars().count());
    1 + own.filter(|&n| n > 0).map(|n| n + 1).sum::<usize>()
}

/// Viterbi alignment of `tokens` over `emissions`, as torchaudio's `forced_align` (blank 0)
/// followed by `merge_tokens`: one span per token, in order.
///
/// Memory is two bits per frame and extended state (blank, token, blank, …) for the
/// back-pointers and two rows of scores.
///
/// # Errors
///
/// `BadToken` for the blank or a label beyond the 29; `TooFewFrames` when the tokens do not fit;
/// `TooLarge` when they would take too much memory.
pub fn forced_align(emissions: &Emissions, tokens: &[usize]) -> Result<Vec<Span>, CtcError> {
    if let Some(&bad) = tokens.iter().find(|&&t| t == BLANK || t >= EMISSION_LABELS) {
        return Err(CtcError::BadToken(bad));
    }
    let needed = frames_needed(tokens);
    if emissions.frames < needed || tokens.is_empty() {
        return Err(CtcError::TooFewFrames {
            needed: needed.max(1),
            have: emissions.frames,
        });
    }
    check_size(emissions.frames, tokens.len())?;
    let states = 2 * tokens.len() + 1;
    let label_of = |i: usize| {
        if i.is_multiple_of(2) {
            BLANK
        } else {
            tokens[i / 2]
        }
    };

    let mut back = BackPointers::new(emissions.frames, states);
    let mut steps = vec![0_u8; states];
    let mut prev = vec![f32::NEG_INFINITY; states];
    let mut cur = vec![f32::NEG_INFINITY; states];
    prev[0] = emissions.at(0, BLANK);
    prev[1] = emissions.at(0, tokens[0]);
    for t in 1..emissions.frames {
        for i in 0..states {
            let stay = prev[i];
            let step = if i >= 1 {
                prev[i - 1]
            } else {
                f32::NEG_INFINITY
            };
            let skip = if i % 2 == 1 && i != 1 && tokens[i / 2] != tokens[i / 2 - 1] {
                prev[i - 2]
            } else {
                f32::NEG_INFINITY
            };
            // torchaudio's tie-breaking: a strict winner, otherwise stay.
            let (from, best) = if skip > step && skip > stay {
                (2, skip)
            } else if step > stay && step > skip {
                (1, step)
            } else {
                (0, stay)
            };
            steps[i] = from;
            cur[i] = best + emissions.at(t, label_of(i));
        }
        back.set_frame(t, &steps);
        std::mem::swap(&mut prev, &mut cur);
    }

    let mut state = if prev[states - 1] > prev[states - 2] {
        states - 1
    } else {
        states - 2
    };
    let mut spans = vec![
        Span {
            start: 0,
            end: 0,
            score: 0.0
        };
        tokens.len()
    ];
    for t in (0..emissions.frames).rev() {
        if state % 2 == 1 {
            let span = &mut spans[state / 2];
            span.start = t;
            if span.end == 0 {
                span.end = t + 1;
            }
            span.score += f64::from(emissions.at(t, label_of(state)).exp());
        }
        state -= back.at(t, state);
    }
    for span in &mut spans {
        span.score /= as_f64(span.end - span.start);
    }
    Ok(spans)
}

/// Where a line starts and how sure the alignment is of it.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct LineAlignment {
    /// First frame of the line's first character.
    pub start_frame: usize,
    /// Mean over the line's characters of the mean probability over their frames.
    pub confidence: f64,
}

/// Aligns normalised `lines` (only `a-z` and `'`) over `emissions` with the tokens
/// `*, line, *, line, …, *`. A line without characters gets `None`.
///
/// # Errors
///
/// `UnknownChar` for a character outside the vocabulary; what `forced_align` returns.
pub fn align_lines(
    emissions: &Emissions,
    lines: &[&str],
) -> Result<Vec<Option<LineAlignment>>, CtcError> {
    let mut tokens = vec![STAR];
    let mut ranges = Vec::with_capacity(lines.len());
    for line in lines {
        let first = tokens.len();
        for c in line.chars() {
            let label = LABELS
                .iter()
                .position(|&l| l == c && c != '-' && c != '*')
                .ok_or(CtcError::UnknownChar(c))?;
            tokens.push(label);
        }
        ranges.push(first..tokens.len());
        if tokens.len() > first {
            tokens.push(STAR);
        }
    }
    let spans = forced_align(emissions, &tokens)?;
    Ok(ranges
        .into_iter()
        .map(|range| {
            let own = spans.get(range)?;
            Some(LineAlignment {
                start_frame: own.first()?.start,
                confidence: own.iter().map(|s| s.score).sum::<f64>() / as_f64(own.len()),
            })
        })
        .collect())
}

/// Start of `frame` in milliseconds when the emissions were built from pieces of
/// `piece_frames[p]` frames, piece `p` starting at `p * 10 s` (a full piece has 499 frames, so a
/// plain `frame * 20 ms` would drift). `None` when `frame` is beyond the last piece.
#[must_use]
pub fn frame_to_ms(piece_frames: &[usize], frame: usize) -> Option<u64> {
    let mut first = 0;
    for (piece, &frames) in piece_frames.iter().enumerate() {
        if frame < first + frames {
            return Some(piece as u64 * PIECE_MS + (frame - first) as u64 * FRAME_MS);
        }
        first += frames;
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    /// Emissions where, per frame, `likely[t]` has probability ~0.9 (the rest share the rest).
    fn peaked(likely: &[usize]) -> Emissions {
        let low = (0.1_f32 / 28.0).ln();
        let high = 0.9_f32.ln();
        let mut data = Vec::new();
        for &l in likely {
            for label in 0..EMISSION_LABELS {
                data.push(if label == l { high } else { low });
            }
        }
        Emissions::from_rows(data).unwrap()
    }

    const PIN_TWO: [(usize, usize); 2] = [(0, 1), (1, 6)];
    const PIN_REPEAT: [(usize, usize); 3] = [(0, 1), (2, 3), (3, 6)];
    const PIN_ONE: [(usize, usize); 1] = [(0, 3)];
    const PINNED_CHECKSUM: u64 = 11_416_612_945_489_468_349;
    const A: usize = 1;
    const N: usize = 4;
    const T: usize = 7;

    #[test]
    fn one_line_with_a_star_stretch_absorbing_silence() {
        // * * a a - n n n t * * *   (a, n, t)
        let em = peaked(&[STAR, STAR, A, A, BLANK, N, N, T, STAR, STAR, STAR]);
        let spans = forced_align(&em, &[STAR, A, N, T, STAR]).unwrap();
        let got: Vec<(usize, usize)> = spans.iter().map(|s| (s.start, s.end)).collect();
        assert_eq!(got, [(0, 2), (2, 4), (5, 7), (7, 8), (8, 11)]);
        assert!((spans[1].score - 0.9).abs() < 1e-6);
        let lines = align_lines(&em, &["ant"]).unwrap();
        let line = lines[0].unwrap();
        assert_eq!(line.start_frame, 2);
        assert!((line.confidence - 0.9).abs() < 1e-6);
    }

    #[test]
    fn a_repeated_line_is_found_twice() {
        let em = peaked(&[STAR, A, N, STAR, STAR, STAR, A, N, STAR]);
        let lines = align_lines(&em, &["an", "", "an"]).unwrap();
        assert_eq!(lines[0].unwrap().start_frame, 1);
        assert!(lines[1].is_none());
        assert_eq!(lines[2].unwrap().start_frame, 6);
    }

    #[test]
    fn two_equal_letters_need_a_blank_between() {
        let em = peaked(&[A, BLANK, A, N]);
        let spans = forced_align(&em, &[A, A, N]).unwrap();
        let got: Vec<(usize, usize)> = spans.iter().map(|s| (s.start, s.end)).collect();
        assert_eq!(got, [(0, 1), (2, 3), (3, 4)]);
        assert_eq!(
            forced_align(&peaked(&[A, A, N]), &[A, A, N]),
            Err(CtcError::TooFewFrames { needed: 4, have: 3 })
        );
    }

    #[test]
    fn too_few_frames_is_an_error() {
        let em = peaked(&[STAR, A]);
        assert_eq!(
            forced_align(&em, &[STAR, A, N]),
            Err(CtcError::TooFewFrames { needed: 3, have: 2 })
        );
        assert!(forced_align(&em, &[]).is_err());
        assert!(align_lines(&em, &["an"]).is_err());
    }

    #[test]
    fn bad_tokens_and_characters_are_errors() {
        let em = peaked(&[A, A, A]);
        assert_eq!(forced_align(&em, &[BLANK]), Err(CtcError::BadToken(0)));
        assert_eq!(forced_align(&em, &[29]), Err(CtcError::BadToken(29)));
        assert_eq!(align_lines(&em, &["a1"]), Err(CtcError::UnknownChar('1')));
        assert_eq!(align_lines(&em, &["a*"]), Err(CtcError::UnknownChar('*')));
        assert_eq!(align_lines(&em, &["a-"]), Err(CtcError::UnknownChar('-')));
    }

    #[test]
    fn no_line_text_aligns_only_the_star() {
        let em = peaked(&[STAR, STAR]);
        assert_eq!(align_lines(&em, &["", ""]).unwrap(), [None, None]);
    }

    #[test]
    fn apostrophe_maps_to_its_label() {
        let em = peaked(&[STAR, 25, A, STAR]);
        let lines = align_lines(&em, &["'a"]).unwrap();
        assert_eq!(lines[0].unwrap().start_frame, 1);
    }

    #[test]
    fn emissions_are_log_softmax_with_a_zero_star_column() {
        let mut data = vec![0.0_f32; NETWORK_LABELS];
        data[3] = 5.0;
        let logits = Logits {
            frames: 1,
            labels: NETWORK_LABELS,
            data,
        };
        let em = Emissions::from_logits(&logits).unwrap();
        assert_eq!(em.frames(), 1);
        let sum: f32 = (0..NETWORK_LABELS).map(|l| em.at(0, l).exp()).sum();
        assert!((sum - 1.0).abs() < 1e-5);
        assert!(em.at(0, 3) > em.at(0, 2));
        assert!(em.at(0, STAR).abs() < f32::EPSILON);
    }

    #[test]
    fn bad_logits_are_refused() {
        let wrong_labels = Logits {
            frames: 1,
            labels: 29,
            data: vec![0.0; 29],
        };
        assert_eq!(
            Emissions::from_logits(&wrong_labels),
            Err(CtcError::BadLogits)
        );
        let short = Logits {
            frames: 2,
            labels: NETWORK_LABELS,
            data: vec![0.0; NETWORK_LABELS],
        };
        assert_eq!(Emissions::from_logits(&short), Err(CtcError::BadLogits));
        assert_eq!(
            Emissions::from_rows(vec![0.0; 30]),
            Err(CtcError::BadLogits)
        );
    }

    #[test]
    fn pieces_append() {
        let mut em = peaked(&[A]);
        em.append(&peaked(&[N, N]));
        assert_eq!(em.frames(), 3);
        assert_eq!(Emissions::default().frames(), 0);
    }

    #[test]
    fn frames_map_to_time_across_pieces() {
        let pieces = [499, 499, 120];
        assert_eq!(frame_to_ms(&pieces, 0), Some(0));
        assert_eq!(frame_to_ms(&pieces, 498), Some(9_960));
        assert_eq!(frame_to_ms(&pieces, 499), Some(10_000));
        assert_eq!(frame_to_ms(&pieces, 500), Some(10_020));
        assert_eq!(frame_to_ms(&pieces, 997), Some(19_960));
        assert_eq!(frame_to_ms(&pieces, 998), Some(20_000));
        assert_eq!(frame_to_ms(&pieces, 1_117), Some(22_380));
        assert_eq!(frame_to_ms(&pieces, 1_118), None);
        assert_eq!(frame_to_ms(&[], 0), None);
    }

    #[test]
    fn error_messages() {
        assert!(CtcError::BadLogits.to_string().contains("28"));
        assert!(CtcError::BadToken(0).to_string().contains("token 0"));
        assert!(CtcError::UnknownChar('1').to_string().contains("'1'"));
        assert!(
            CtcError::TooFewFrames { needed: 3, have: 2 }
                .to_string()
                .contains("too few")
        );
    }

    fn uniform(frames: usize) -> Emissions {
        Emissions::from_rows(vec![-3.0; frames * EMISSION_LABELS]).unwrap()
    }

    #[test]
    fn trailing_blank_frames_do_not_stretch_the_last_token() {
        let em = peaked(&[A, BLANK, BLANK]);
        let spans = forced_align(&em, &[A]).unwrap();
        assert_eq!((spans[0].start, spans[0].end), (0, 1));
        let em = peaked(&[BLANK, A, BLANK, BLANK, N, BLANK]);
        let spans = forced_align(&em, &[A, N]).unwrap();
        assert_eq!((spans[0].start, spans[0].end), (1, 2));
        assert_eq!((spans[1].start, spans[1].end), (4, 5));
    }

    #[test]
    fn ties_are_broken_as_torchaudio_does() {
        // Every path scores the same: a tie everywhere, so these are the tie-breaking rules.
        let spans = forced_align(&uniform(6), &[A, N]).unwrap();
        let got: Vec<(usize, usize)> = spans.iter().map(|s| (s.start, s.end)).collect();
        assert_eq!(got, PIN_TWO);
        let spans = forced_align(&uniform(6), &[A, A, N]).unwrap();
        let got: Vec<(usize, usize)> = spans.iter().map(|s| (s.start, s.end)).collect();
        assert_eq!(got, PIN_REPEAT);
        let spans = forced_align(&uniform(3), &[A]).unwrap();
        let got: Vec<(usize, usize)> = spans.iter().map(|s| (s.start, s.end)).collect();
        assert_eq!(got, PIN_ONE);
    }

    proptest! {
        /// Whatever the (tie-prone) emissions: one span per token, inside the frames, in order,
        /// never overlapping, with a blank frame between equal neighbours, scores in (0, 1].
        #[test]
        fn alignments_are_ordered_and_inside_the_frames(
            tokens in proptest::collection::vec(1..EMISSION_LABELS, 1..8),
            extra in 0_usize..6,
            seed in proptest::collection::vec(0_i8..4, 1..2000),
        ) {
            let frames = frames_needed(&tokens) + extra;
            let data: Vec<f32> = (0..frames * EMISSION_LABELS)
                .map(|i| -f32::from(seed[i % seed.len()]))
                .collect();
            let em = Emissions::from_rows(data).unwrap();
            let spans = forced_align(&em, &tokens).unwrap();
            prop_assert_eq!(spans.len(), tokens.len());
            for span in &spans {
                prop_assert!(span.start < span.end && span.end <= frames);
                prop_assert!(span.score > 0.0 && span.score <= 1.0 + 1e-9);
            }
            for (pair, tokens) in spans.windows(2).zip(tokens.windows(2)) {
                let gap = usize::from(tokens[0] == tokens[1]);
                prop_assert!(pair[0].end + gap <= pair[1].start);
            }
        }
    }

    #[test]
    fn back_pointers_take_two_bits_a_state() {
        // SPEC-lyrics, "Alignment": a 6-minute song with 3000 tokens takes about 27 MB, not 108.
        assert_eq!(BackPointers::new(18_000, 6001).data.len(), 18_000 * 1501);
        for states in 1..=9 {
            let step = |frame: usize, state: usize| (frame + state * state) % 3;
            let mut back = BackPointers::new(5, states);
            for frame in (0..5).rev() {
                let steps: Vec<u8> = (0..states)
                    .map(|state| u8::try_from(step(frame, state)).unwrap())
                    .collect();
                back.set_frame(frame, &steps);
            }
            for frame in 0..5 {
                for state in 0..states {
                    assert_eq!(back.at(frame, state), step(frame, state));
                }
            }
        }
    }

    #[test]
    fn a_text_far_too_long_for_the_memory_is_refused_before_anything_is_allocated() {
        // 20 minutes and 20,000 characters: 600 MB of back-pointers.
        let em = Emissions::from_rows(vec![-1.0; 60_000 * EMISSION_LABELS]).unwrap();
        let bytes = 60_000 * 10_001;
        assert_eq!(
            forced_align(&em, &[A, N].repeat(10_000)),
            Err(CtcError::TooLarge { bytes })
        );
        assert_eq!(
            check_size(usize::MAX, 9),
            Err(CtcError::TooLarge { bytes: usize::MAX })
        );
        // The bound itself is allowed: 1000 bytes a frame are 1999 tokens.
        assert_eq!(check_size(256_000, 1999), Ok(()));
        assert!(check_size(256_001, 1999).is_err());
        assert!(check_size(256_000, 2000).is_err());
    }

    #[test]
    fn the_tokens_counted_are_the_tokens_aligned() {
        for (lines, tokens) in [(&["ab", "", "c"][..], 6), (&[][..], 1), (&["", ""][..], 1)] {
            assert_eq!(token_count(lines), tokens);
        }
        // Six tokens fit six frames and not five.
        let em = |frames| Emissions::from_rows(vec![-1.0; frames * EMISSION_LABELS]).unwrap();
        assert!(align_lines(&em(6), &["ab", "", "c"]).is_ok());
        assert!(align_lines(&em(5), &["ab", "", "c"]).is_err());
    }

    #[test]
    fn many_small_tie_ridden_cases_keep_their_alignments() {
        // Emissions of 0, -1 and -2 tie constantly, so the tie-breaking rules decide every
        // alignment; the checksum pins what the rules (the strict comparisons of torchaudio's
        // `forced_align`) give today.
        let mut state = 7_u32;
        let mut next = move |n: u32| {
            state = state.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
            (state >> 16) % n
        };
        let mut checksum = 0_u64;
        for _ in 0..300 {
            let tokens: Vec<usize> = (0..=next(5))
                .map(|_| 1 + usize::try_from(next(3)).unwrap())
                .collect();
            let frames = frames_needed(&tokens) + usize::try_from(next(5)).unwrap();
            let data: Vec<f32> = (0..frames * EMISSION_LABELS)
                .map(|_| -f32::from(u8::try_from(next(3)).unwrap()))
                .collect();
            let spans = forced_align(&Emissions::from_rows(data).unwrap(), &tokens).unwrap();
            for span in spans {
                for part in [span.start, span.end] {
                    checksum = checksum
                        .wrapping_mul(1_000_003)
                        .wrapping_add(part as u64 + 1);
                }
            }
        }
        assert_eq!(checksum, PINNED_CHECKSUM);
    }
}
