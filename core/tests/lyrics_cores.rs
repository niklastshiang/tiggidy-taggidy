//! Which CPUs a song's networks run on, over a fake kernel and fake networks (SPEC-lyrics-speed 7
//! to 9), and that the real kernel leaves the caller's thread alone.
//!
//! The fake kernel does what the probe saw on the Pixel 6 (`spikes/affinity/RESULTS.md`): when
//! Android moves the app to other CPUs, every thread loses its restriction and has all of the new
//! ones. A second behaviour is the one of Linux 6.2 and later, which keeps the request.

use std::cell::{Cell, RefCell};
use std::sync::{Arc, Mutex, MutexGuard};
use std::thread::Builder;

use tiggidy_core::audio::Pcm;
use tiggidy_core::lyrics::align::{CancelToken, LyricsError, Passes, Progress, SpeechNetwork};
use tiggidy_core::lyrics::cores::{
    Cores, Keep, Kernel, Linux, MAX_REOPENINGS, Steady, faster, hear_on_faster_cores, on_own_thread,
};
use tiggidy_core::lyrics::separate::{Network, SeparateError};
use tiggidy_core::lyrics::text::clean_lines;
use tiggidy_core::models::ModelError;
use tiggidy_core::models::networks::Logits;

/// The Pixel 6: four slow CPUs, two faster, two fastest.
const PIXEL: [u64; 8] = [
    1_803_000, 1_803_000, 1_803_000, 1_803_000, 2_253_000, 2_253_000, 2_802_000, 2_802_000,
];
/// Where Android keeps an app in the background, and one that is open.
const BACKGROUND: &[usize] = &[0, 1, 2, 3, 4, 5];
const OPEN: &[usize] = &[0, 1, 2, 3, 4, 5, 6, 7];

#[derive(Default)]
struct State {
    cpuset: Vec<usize>,
    /// What the thread may use now.
    now: Vec<usize>,
    /// What the thread asked for, kept over a move by newer kernels.
    asked: Option<Vec<usize>>,
    /// The app is moved here right before the next restriction takes effect.
    move_before_restriction: Option<Vec<usize>>,
    /// A restriction gives these instead of what was asked for.
    gives: Option<Vec<usize>>,
    reads_fail: bool,
    /// Successful reads left before every later one fails.
    reads_left: Option<usize>,
    refuses: bool,
    clears: usize,
}

struct Phone {
    state: Mutex<State>,
    frequencies: Vec<Option<u64>>,
    keeps_the_request: bool,
}

fn common(asked: &[usize], cpuset: &[usize]) -> Vec<usize> {
    let both: Vec<usize> = cpuset
        .iter()
        .copied()
        .filter(|cpu| asked.contains(cpu))
        .collect();
    if both.is_empty() {
        cpuset.to_vec()
    } else {
        both
    }
}

impl Phone {
    fn new(cpuset: &[usize]) -> Self {
        Self {
            state: Mutex::new(State {
                cpuset: cpuset.to_vec(),
                now: cpuset.to_vec(),
                ..State::default()
            }),
            frequencies: PIXEL.map(Some).to_vec(),
            keeps_the_request: false,
        }
    }

    fn state(&self) -> MutexGuard<'_, State> {
        self.state.lock().expect("lock")
    }

    fn move_to(&self, cpuset: &[usize]) {
        let mut state = self.state();
        self.moved(&mut state, cpuset);
    }

    fn moved(&self, state: &mut State, cpuset: &[usize]) {
        state.cpuset = cpuset.to_vec();
        state.now = match &state.asked {
            Some(asked) if self.keeps_the_request => common(asked, cpuset),
            _ => cpuset.to_vec(),
        };
    }

    fn now(&self) -> Vec<usize> {
        self.state().now.clone()
    }
}

impl Kernel for Phone {
    fn allowed(&self) -> Result<Vec<usize>, String> {
        let mut state = self.state();
        if state.reads_left == Some(0) || state.reads_fail {
            return Err("no".into());
        }
        state.reads_left = state.reads_left.map(|left| left - 1);
        Ok(state.now.clone())
    }

    fn restrict(&self, cpus: &[usize]) -> Result<(), String> {
        let mut state = self.state();
        if let Some(cpuset) = state.move_before_restriction.take() {
            self.moved(&mut state, &cpuset);
        }
        if state.refuses {
            return Err("EINVAL".into());
        }
        state.asked = Some(cpus.to_vec());
        state.now = match &state.gives {
            Some(gives) => gives.clone(),
            None => common(cpus, &state.cpuset),
        };
        Ok(())
    }

    fn clear(&self) -> Result<(), String> {
        let mut state = self.state();
        state.clears += 1;
        state.asked = None;
        state.now = common(OPEN, &state.cpuset);
        Ok(())
    }

    fn max_frequency(&self, cpu: usize) -> Option<u64> {
        self.frequencies[cpu]
    }
}

/// Keeps the notes.
#[derive(Default)]
struct Notes(Mutex<Vec<String>>);

impl Progress for Notes {
    fn step(&self, _: u32, _: u32) {}

    fn note(&self, text: String) {
        self.0.lock().expect("lock").push(text);
    }
}

impl Notes {
    fn all(&self) -> Vec<String> {
        self.0.lock().expect("lock").clone()
    }

    fn reopenings(&self) -> usize {
        let again = |note: &&String| note.contains("opened again");
        self.all().iter().filter(again).count()
    }
}

// The rule as a pure function.

fn pixel(cpu: usize) -> Option<u64> {
    PIXEL.get(cpu).copied()
}

#[test]
fn two_faster_of_six() {
    assert_eq!(faster(BACKGROUND, pixel), Ok(vec![4, 5]));
}

#[test]
fn four_faster_of_eight() {
    assert_eq!(faster(OPEN, pixel), Ok(vec![4, 5, 6, 7]));
    // The lowest of the set counts, not of the phone.
    assert_eq!(faster(&[4, 5, 6, 7], pixel), Ok(vec![6, 7]));
}

/// What a song's first network is opened with: the threads, the notes, and the CPUs it then has.
fn first_opening(phone: &Phone) -> (usize, Vec<String>, Vec<usize>) {
    let notes = Notes::default();
    let threads = Cell::new(0);
    {
        let cores = RefCell::new(Cores::own(phone, &notes));
        let opened = Steady::open(&cores, "net", |n| {
            threads.set(n);
            Ok(())
        });
        assert!(opened.is_ok());
    }
    (threads.get(), notes.all(), phone.now())
}

/// The first opening keeps 4 threads without a restriction, and says why.
fn keeps_four_threads(phone: &Phone, why: &str) {
    let (threads, notes, now) = first_opening(phone);
    assert_eq!(threads, 4);
    assert_eq!(notes.len(), 1, "{notes:?}");
    assert!(notes[0].contains(why), "{notes:?}");
    assert!(notes[0].contains("4 threads, no restriction"), "{notes:?}");
    assert_eq!(now, phone.state().cpuset);
}

#[test]
fn the_faster_cpus_get_a_thread_each_and_the_note_names_them_with_the_mask() {
    let phone = Phone::new(BACKGROUND);
    let (threads, notes, now) = first_opening(&phone);
    assert_eq!((threads, now), (2, vec![4, 5]));
    assert_eq!(
        notes,
        ["cores: 2 threads on CPUs 4,5 (mask 30) of 0,1,2,3,4,5 (mask 3f)"]
    );
    let phone = Phone::new(OPEN);
    let (threads, _, now) = first_opening(&phone);
    assert_eq!((threads, now), (4, vec![4, 5, 6, 7]));
}

#[test]
fn all_equal_keeps_four_threads() {
    assert_eq!(faster(&[0, 1, 2, 3], pixel), Err(Keep::AllEqual));
    assert_eq!(faster(&[], pixel), Err(Keep::AllEqual));
    keeps_four_threads(&Phone::new(&[0, 1, 2, 3]), "all are equally fast");
}

#[test]
fn one_faster_core_keeps_four_threads() {
    assert_eq!(faster(&[0, 1, 4], pixel), Err(Keep::OneFaster));
    keeps_four_threads(&Phone::new(&[0, 1, 4]), "only one is faster");
}

#[test]
fn unreadable_frequency_keeps_four_threads() {
    let mut phone = Phone::new(BACKGROUND);
    phone.frequencies[3] = None;
    keeps_four_threads(&phone, "the frequency of CPU 3 cannot be read");
}

#[test]
fn unreadable_allowed_set_keeps_four_threads() {
    let phone = Phone::new(BACKGROUND);
    phone.state().reads_fail = true;
    keeps_four_threads(&phone, "the allowed CPUs cannot be read (no)");
}

#[test]
fn a_failed_restriction_keeps_four_threads() {
    let phone = Phone::new(BACKGROUND);
    phone.state().refuses = true;
    keeps_four_threads(&phone, "the restriction was refused (EINVAL)");
}

#[test]
fn a_restriction_that_leaves_one_cpu_or_cannot_be_read_back_is_cleared() {
    let phone = Phone::new(BACKGROUND);
    phone.state().gives = Some(vec![4]);
    keeps_four_threads(&phone, "the restriction left 4 (mask 10)");
    assert_eq!(phone.state().clears, 2);

    let phone = Phone::new(BACKGROUND);
    phone.state().reads_left = Some(1);
    keeps_four_threads(&phone, "the restriction cannot be read back (no)");
    assert_eq!(phone.state().clears, 2);
}

// The check before each piece.

/// What happened to the sessions, in order.
#[derive(Default)]
struct Sessions(RefCell<Vec<String>>);

/// A session that says when it is opened, run and closed.
struct Fake<'a> {
    name: &'static str,
    sessions: &'a Sessions,
}

impl Sessions {
    fn open(&self, name: &'static str, threads: usize) -> Fake<'_> {
        self.0.borrow_mut().push(format!("{name}+{threads}"));
        Fake {
            name,
            sessions: self,
        }
    }

    fn log(&self) -> String {
        self.0.borrow().join(" ")
    }
}

impl Drop for Fake<'_> {
    fn drop(&mut self) {
        let closed = format!("{}-", self.name);
        self.sessions.0.borrow_mut().push(closed);
    }
}

impl Network for Fake<'_> {
    fn run(&mut self, _: &[f32]) -> Result<Vec<f32>, SeparateError> {
        self.sessions.0.borrow_mut().push("run".into());
        Ok(Vec::new())
    }
}

impl SpeechNetwork for Fake<'_> {
    fn run(&mut self, _: &[f32]) -> Result<Logits, ModelError> {
        self.sessions.0.borrow_mut().push("run".into());
        Err(ModelError::Run("not asked for".into()))
    }
}

/// Runs a separation of `chunks` chunks; `before` is told each chunk's number before it.
fn chunks(phone: &Phone, chunks: usize, before: impl Fn(usize)) -> (String, Notes) {
    let (sessions, notes) = (Sessions::default(), Notes::default());
    {
        let cores = RefCell::new(Cores::own(phone, &notes));
        let mut net = Steady::open(&cores, "net", |n| Ok(sessions.open("a", n))).expect("opens");
        for n in 0..chunks {
            before(n);
            Network::run(&mut net, &[]).expect("runs");
        }
    }
    (sessions.log(), notes)
}

#[test]
fn an_unchanged_set_never_reopens() {
    let (log, notes) = chunks(&Phone::new(BACKGROUND), 4, |_| ());
    assert_eq!(log, "a+2 run run run run a-");
    assert_eq!(notes.reopenings(), 0);
    // Also where there is nothing to restrict to.
    let (log, _) = chunks(&Phone::new(&[0, 1, 2]), 3, |_| ());
    assert_eq!(log, "a+4 run run run a-");
}

#[test]
fn a_changed_set_reopens_once() {
    let phone = Phone::new(BACKGROUND);
    let (log, notes) = chunks(&phone, 4, |n| {
        if n == 2 {
            phone.move_to(OPEN);
        }
    });
    // Closed before it is opened again.
    assert_eq!(log, "a+2 run run a- a+4 run run a-");
    assert_eq!(phone.now(), [4, 5, 6, 7]);
    let notes = notes.all();
    assert_eq!(notes.len(), 3, "{notes:?}");
    assert!(notes[1].contains("4 threads on CPUs 4,5,6,7 (mask f0)"));
    assert!(notes[2].starts_with("cores: net opened again with 4 threads in "));
    assert!(notes[2].ends_with(" ms, 1 of at most 8"));
}

#[test]
fn a_reopening_without_faster_cores_uses_four_threads_unrestricted() {
    let phone = Phone::new(BACKGROUND);
    let (log, _) = chunks(&phone, 3, |n| {
        if n == 1 {
            phone.move_to(&[0, 1, 2, 3]);
        }
    });
    assert_eq!(log, "a+2 run a- a+4 run run a-");
    assert_eq!(phone.now(), [0, 1, 2, 3]);
}

#[test]
fn a_read_that_fails_before_a_later_piece_changes_nothing() {
    let phone = Phone::new(BACKGROUND);
    let (log, notes) = chunks(&phone, 4, |n| phone.state().reads_fail = n == 1 || n == 2);
    assert_eq!(log, "a+2 run run run run a-");
    assert_eq!(notes.all().len(), 1);
}

#[test]
fn a_kernel_that_fails_every_read_never_reopens() {
    let phone = Phone::new(BACKGROUND);
    phone.state().reads_fail = true;
    let (log, _) = chunks(&phone, 5, |_| ());
    assert_eq!(log, "a+4 run run run run run a-");
}

#[test]
fn a_kernel_that_gives_less_than_asked_is_not_asked_again() {
    let phone = Phone::new(OPEN);
    phone.state().gives = Some(vec![4, 5]);
    let (log, _) = chunks(&phone, 5, |_| ());
    assert_eq!(log, "a+2 run run run run run a-");
}

#[test]
fn a_kernel_that_keeps_the_request_reopens_only_when_it_has_to() {
    let mut phone = Phone::new(OPEN);
    phone.keeps_the_request = true;
    let (log, _) = chunks(&phone, 5, |n| match n {
        1 => phone.move_to(BACKGROUND),
        3 => phone.move_to(OPEN),
        _ => (),
    });
    // 4-7, cut to 4-5 in the background; open again it stays 4-5.
    assert_eq!(log, "a+4 run a- a+2 run run run run a-");
    assert_eq!(phone.now(), [4, 5]);
}

#[test]
fn a_set_that_changes_between_read_and_restriction_is_settled_with_what_is_read_back() {
    let phone = Phone::new(OPEN);
    phone.state().move_before_restriction = Some(BACKGROUND.to_vec());
    let (log, notes) = chunks(&phone, 4, |_| ());
    assert_eq!(log, "a+2 run run run run a-");
    assert_eq!(phone.now(), [4, 5]);
    assert_eq!(notes.reopenings(), 0);
}

#[test]
fn reopenings_stop_at_eight() {
    let phone = Phone::new(BACKGROUND);
    let (log, notes) = chunks(&phone, 20, |n| {
        phone.move_to(if n % 2 == 0 { OPEN } else { BACKGROUND });
    });
    assert_eq!(MAX_REOPENINGS, 8);
    assert_eq!(notes.reopenings(), 8);
    assert_eq!(log.matches("a+").count(), 9);
    assert_eq!(log.matches("run").count(), 20);
}

#[test]
fn only_the_steps_session_is_reopened() {
    let phone = Phone::new(BACKGROUND);
    let (sessions, notes) = (Sessions::default(), Notes::default());
    let cores = RefCell::new(Cores::own(&phone, &notes));
    let mut first = Steady::open(&cores, "a", |n| Ok(sessions.open("a", n))).expect("opens");
    phone.move_to(OPEN);
    Network::run(&mut first, &[]).expect("runs");
    drop(first);
    // Moved between the steps: the next network opens with the new count, which is no reopening.
    phone.move_to(BACKGROUND);
    let mut second = Steady::open(&cores, "b", |n| Ok(sessions.open("b", n))).expect("opens");
    let _ = SpeechNetwork::run(&mut second, &[]);
    phone.move_to(OPEN);
    let _ = SpeechNetwork::run(&mut second, &[]);
    drop(second);
    assert_eq!(
        sessions.log(),
        "a+2 a- a+4 run a- b+2 run b- b+4 run b-",
        "the two are never open together"
    );
    assert_eq!(notes.reopenings(), 2);
}

#[test]
fn a_failed_reopening_is_a_model_error() {
    let phone = Phone::new(BACKGROUND);
    let (sessions, notes) = (Sessions::default(), Notes::default());
    let cores = RefCell::new(Cores::own(&phone, &notes));
    let opened = Cell::new(0);
    let mut net = Steady::open(&cores, "net", |n| {
        opened.set(opened.get() + 1);
        if opened.get() > 1 {
            return Err(ModelError::Load("the file is gone".into()));
        }
        Ok(sessions.open("a", n))
    })
    .expect("opens");
    phone.move_to(OPEN);
    let error = Network::run(&mut net, &[]).expect_err("fails");
    let error = LyricsError::from(error);
    assert!(
        matches!(&error, LyricsError::Model(why) if why.contains("the file is gone")),
        "{error:?}"
    );
}

#[test]
fn on_the_callers_thread_nothing_is_read_or_restricted() {
    let (sessions, notes) = (Sessions::default(), Notes::default());
    let cores = RefCell::new(Cores::callers(&notes));
    let mut net = Steady::open(&cores, "net", |n| Ok(sessions.open("a", n))).expect("opens");
    Network::run(&mut net, &[]).expect("runs");
    drop(net);
    assert_eq!(sessions.log(), "a+4 run a-");
    assert_eq!(notes.all().len(), 0);
}

// A whole song.

/// Hands the spectrogram back.
struct Echo<F>(F);

impl<F: Fn()> Network for Echo<F> {
    fn run(&mut self, spec: &[f32]) -> Result<Vec<f32>, SeparateError> {
        self.0();
        Ok(spec.to_vec())
    }
}

/// Hears "ant" from frame 50 on. With more threads the scores differ a little, as real sums do.
struct Ant<F> {
    threads: usize,
    after: F,
}

impl<F: Fn()> SpeechNetwork for Ant<F> {
    fn run(&mut self, audio: &[f32]) -> Result<Logits, ModelError> {
        let frames = (audio.len() - 400) / 320 + 1;
        let mut data = vec![if self.threads == 2 { 0.0 } else { 1e-4 }; frames * 28];
        let place = |letter: char| {
            tiggidy_core::lyrics::ctc::LABELS
                .iter()
                .position(|l| *l == letter)
                .expect("a label")
        };
        for (f, row) in data.as_chunks_mut::<28>().0.iter_mut().enumerate() {
            let label = match f {
                50 => place('a'),
                51 => place('n'),
                52 => place('t'),
                _ => 0,
            };
            row[label] = 12.0;
        }
        (self.after)();
        Ok(Logits {
            frames,
            labels: 28,
            data,
        })
    }
}

/// 8 s of sound: two chunks, one piece per pass.
fn song() -> Pcm {
    let mut state = 5_u32;
    Pcm {
        samples: (0..2 * 8 * 44_100)
            .map(|_| {
                state = state.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
                f32::from(u16::try_from(state >> 16).unwrap_or(0)) / 131_072.0
            })
            .collect(),
        rate: 44_100,
        channels: 2,
    }
}

/// The song with a move to `there` during its `at`-th piece of work (0 and 1: chunks, 2: MMS).
fn whole_song(phone: &Phone, at: Option<usize>, there: &[usize]) -> (Passes, Notes) {
    let notes = Notes::default();
    let done = Arc::new(Mutex::new(0));
    let after_each = || {
        let mut done = done.lock().expect("lock");
        if Some(*done) == at {
            phone.move_to(there);
        }
        *done += 1;
    };
    let heard = hear_on_faster_cores(
        song(),
        phone,
        Builder::new(),
        |_| Ok(Echo(after_each)),
        |threads| {
            Ok(Ant {
                threads,
                after: after_each,
            })
        },
        &notes,
        &CancelToken::new(),
    )
    .expect("hears");
    let lines = clean_lines("ant").expect("text");
    (heard.align(&lines, 0).expect("aligns"), notes)
}

#[test]
fn a_move_in_the_middle_of_a_song_still_gives_the_whole_song() {
    let (still, notes) = whole_song(&Phone::new(BACKGROUND), None, OPEN);
    assert_eq!(notes.reopenings(), 0);
    assert_eq!(still.vocals_ms, [Some(1000)]);
    // During the first chunk and during pass A: the session is opened again. During the last
    // chunk: MMS opens with the new count, no reopening.
    for (at, reopenings) in [(0, 1), (1, 0), (2, 1)] {
        let (moved, notes) = whole_song(&Phone::new(BACKGROUND), Some(at), OPEN);
        assert_eq!(notes.reopenings(), reopenings, "at {at}: {:?}", notes.all());
        assert!(notes.all().iter().any(|n| n.contains("4 threads on CPUs")));
        assert_eq!(moved.vocals_ms.len(), 1);
    }
}

#[test]
fn a_reopening_does_not_change_the_result() {
    let (still, _) = whole_song(&Phone::new(BACKGROUND), None, OPEN);
    let (moved, notes) = whole_song(&Phone::new(BACKGROUND), Some(2), OPEN);
    assert_eq!(notes.reopenings(), 1);
    for (a, b) in [
        (&still.vocals_ms, &moved.vocals_ms),
        (&still.mix_ms, &moved.mix_ms),
    ] {
        assert_eq!(a.len(), b.len());
        for (a, b) in a.iter().zip(b) {
            let (a, b) = (a.expect("a start"), b.expect("a start"));
            assert!(a.abs_diff(b) <= 20, "{a} and {b}");
        }
    }
    let text = |p: &Passes| p.aligned.lines[0].text.clone();
    assert_eq!(text(&still), text(&moved));
}

// The thread of its own, with the real kernel.

/// The machine's own CPUs, the first of them said to be slower than the others.
struct Slower {
    folder: std::path::PathBuf,
    kernel: Linux,
    allowed: Vec<usize>,
}

impl Slower {
    fn new(name: &str) -> Self {
        let folder =
            std::env::temp_dir().join(format!("tiggidy-cores-{}-{name}", std::process::id()));
        let allowed = Linux::default().allowed().expect("readable");
        for (n, cpu) in allowed.iter().enumerate() {
            let dir = folder.join(format!("cpu{cpu}/cpufreq"));
            std::fs::create_dir_all(&dir).expect("temp dir");
            let frequency = if n == 0 { "1000000\n" } else { "2000000\n" };
            std::fs::write(dir.join("cpuinfo_max_freq"), frequency).expect("written");
        }
        let kernel = Linux {
            cpus: folder.clone(),
        };
        Self {
            folder,
            kernel,
            allowed,
        }
    }

    /// What the thread is to be restricted to: all but the first, when those are two or more.
    fn expected(&self) -> Vec<usize> {
        if self.allowed.len() > 2 {
            self.allowed[1..].to_vec()
        } else {
            self.allowed.clone()
        }
    }
}

impl Drop for Slower {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.folder);
    }
}

/// How the separation ends.
#[derive(Clone, Copy, Debug)]
enum End {
    Success,
    Error,
    Cancel,
    Panic,
}

struct Ending<'a> {
    end: End,
    seen: &'a Mutex<Vec<usize>>,
    cancel: &'a CancelToken,
}

impl Network for Ending<'_> {
    fn run(&mut self, spec: &[f32]) -> Result<Vec<f32>, SeparateError> {
        *self.seen.lock().expect("lock") = Linux::default().allowed().expect("readable");
        match self.end {
            End::Success => Ok(spec.to_vec()),
            End::Error => Err(ModelError::Run("boom".into()).into()),
            End::Cancel => {
                self.cancel.cancel();
                Ok(spec.to_vec())
            }
            End::Panic => panic!("the network panicked"),
        }
    }
}

#[test]
fn the_callers_cpus_are_untouched_after_success_error_cancel_and_panic() {
    let machine = Slower::new("caller");
    for end in [End::Success, End::Error, End::Cancel, End::Panic] {
        let seen = Mutex::new(Vec::new());
        let (cancel, notes) = (CancelToken::new(), Notes::default());
        let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            hear_on_faster_cores(
                song(),
                &machine.kernel,
                Builder::new(),
                |_| {
                    Ok(Ending {
                        end,
                        seen: &seen,
                        cancel: &cancel,
                    })
                },
                |threads| {
                    Ok(Ant {
                        threads,
                        after: || (),
                    })
                },
                &notes,
                &cancel,
            )
        }));
        match end {
            End::Success => assert!(matches!(result, Ok(Ok(_)))),
            End::Error => assert!(matches!(result, Ok(Err(LyricsError::Model(_))))),
            End::Cancel => assert!(matches!(result, Ok(Err(LyricsError::Cancelled)))),
            End::Panic => assert!(result.is_err()),
        }
        assert_eq!(*seen.lock().expect("lock"), machine.expected(), "{end:?}");
        assert_eq!(
            Linux::default().allowed().as_ref(),
            Ok(&machine.allowed),
            "{end:?}"
        );
    }
}

#[test]
fn the_real_kernel_restricts_and_clears_a_thread() {
    let machine = Slower::new("clear");
    on_own_thread(Builder::new(), |_| {
        let last = machine.allowed.last().copied().expect("a CPU");
        machine.kernel.restrict(&[last]).expect("restricts");
        assert_eq!(machine.kernel.allowed(), Ok(vec![last]));
        machine.kernel.clear().expect("clears");
        assert_eq!(machine.kernel.allowed().as_ref(), Ok(&machine.allowed));
    });
    assert_eq!(
        machine.kernel.max_frequency(machine.allowed[0]),
        Some(1_000_000)
    );
    assert_eq!(machine.kernel.max_frequency(100_000), None);
    std::fs::write(
        machine.folder.join(format!(
            "cpu{}/cpufreq/cpuinfo_max_freq",
            machine.allowed[0]
        )),
        "fast",
    )
    .expect("written");
    assert_eq!(machine.kernel.max_frequency(machine.allowed[0]), None);
}

#[test]
fn a_panic_reaches_the_caller() {
    let panic = std::panic::catch_unwind(|| {
        on_own_thread(Builder::new(), |_| -> () {
            panic!("from the song's thread")
        });
    })
    .expect_err("panics");
    assert_eq!(
        panic.downcast_ref::<&str>().copied(),
        Some("from the song's thread")
    );
}

#[test]
fn a_thread_that_cannot_start_runs_on_the_caller_with_four_threads() {
    // No machine has this much memory for a stack.
    let impossible = || Builder::new().stack_size(1 << 60);
    let here = std::thread::current().id();
    let (own, id) = on_own_thread(impossible(), |own| (own, std::thread::current().id()));
    assert_eq!((own, id), (false, here));
    let (own, id) = on_own_thread(Builder::new(), |own| (own, std::thread::current().id()));
    assert!(own);
    assert_ne!(id, here);

    let phone = Phone::new(BACKGROUND);
    let notes = Notes::default();
    let threads = Mutex::new(Vec::new());
    hear_on_faster_cores(
        song(),
        &phone,
        impossible(),
        |n| {
            threads.lock().expect("lock").push(n);
            Ok(Echo(|| ()))
        },
        |n| {
            threads.lock().expect("lock").push(n);
            Ok(Ant {
                threads: n,
                after: || (),
            })
        },
        &notes,
        &CancelToken::new(),
    )
    .expect("hears");
    assert_eq!(*threads.lock().expect("lock"), [4, 4]);
    assert_eq!(phone.state().clears, 0);
    assert_eq!(phone.now(), BACKGROUND);
    assert_eq!(notes.all().len(), 1);
    assert!(notes.all()[0].contains("no thread of its own"));
}
