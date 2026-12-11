# ADR 0010: Rust coverage 85 %, and a mutation run beside it

- Status: accepted; changes the Rust number of [ADR 0006](0006-stack-specific-decisions.md)
- Date: 2026-12-05
- Decided by: owner

## Context

[ADR 0006](0006-stack-specific-decisions.md) set 95 % line coverage for the Rust core and the
Kotlin app each. On 2026-12-04 the owner asked, for every project, for a threshold that leaves
out needless tests, and for mutation testing and property-based testing. The project `infra`
went first (its ADR 0012): 85 % line coverage, with a mutation run that blocks.

The first mutation run of the core (cargo-mutants 27.1.0, `core/` and `core/fd`, commit
`7b89079`) on 2026-12-04, at 95 % line coverage:

| | |
|---|---|
| Mutants | 1073 |
| Did not build | 90 |
| Caught by the tests | 894 (90.9 % of those that build) |
| Missed | 89 |

Unlike in `infra`, most of the missed ones changed logic: a comparison in `bpm_of` and
`cover_info`, a match arm in `tags/guard.rs` (23 of them there), arithmetic in
`lyrics/separate.rs` and `lyrics/ctc.rs`.

## Options

Put to the owner on 2026-12-04 and 2026-12-05:

- **The threshold for Rust:** 95 % as it was, or 85 % as in `infra`: a net against a module
  without tests, while the mutation run shows what the tests check.
- **The mutation run in CI:** a full run takes one to two hours here, so the proposal was a run
  over the lines a push changes (`cargo mutants --in-diff`), a full run before a release, and
  95 % as the blocking number.

## Decision

"2. ja, 3. nein": 85 % line coverage for the Rust core; no mutation run in CI and no blocking
number.

Kotlin was not asked about and stays at 95 %.

## Consequences

- `CONSTRAINTS.md`, `scripts/check.sh`, `README.md` and `SPEC-quality.md` say 85 for Rust. The
  floor guard reports this as a loosened threshold, which it is: the commit that lowers the
  number is made with the owner's word, and the guard's finding is named in its message.
- The tests written from the missed mutants come with this decision, three of them
  property-based (proptest, already a development dependency): the rule of `bpm_of`, the order
  and bounds of `forced_align`'s spans, the median in `check_lyrics`. No test is deleted and
  no line under `core/src` changed outside its test module.
- The second run on 2026-12-05 caught 955 of the 984 mutants that build (97.1 %); 29 are
  missed. The number stands in `CONSTRAINTS.md`, "Measured, not yet enforced". Of the 29, the
  tests cannot tell 13 from the original (for example `|` for `^` on bits that are zero, or
  weights that are divided by their sum), 3 change a `Debug` text or the bindings tool's
  `main`, 9 are in two private functions of `models/ffi.rs` that only feed the benchmark, and
  4 need a real model or a file with a codec Symphonia can probe but not decode. This sorting
  is the judgement of the session that wrote the tests, not a measurement.
- **Only when the owner asks** (owner, 2026-12-07: "Den Mutationslauf machen wir zukünftig nur nach
  Nachfrage von mir, nicht bei jedem Release. Dauert zu lange"). This
  replaces the next point; how a run is made stays as it says.
- ~~Before every release, over the files that changed~~ (owner, 2026-12-05: "1", asked after
  the run before release 2): a run with `-f` over every file of `core/` changed since the last
  run; a full run only after a large change to the core. The share stays measured, not
  blocking. Until then this line said "after a larger change to the core and before a
  release", written by the session, not decided by the owner.
- The run before release 2 (2026-12-05, cargo-mutants 27.1.0, `-f` over the five files of the
  core changed since the second run: `tags/raw.rs`, `tags/write.rs`, `tags/guard.rs`,
  `audio/mod.rs`, `audio/ffi.rs`; 49 minutes with two jobs): 391 mutants, 20 do not build, 347
  of the 371 that build caught (93.5 %), 24 missed. New tests and one sharper assertion catch
  twelve of them, each seen red with its mutant put in by hand: an MP4 box of eight bytes and a `moov` that runs to
  the end of the file, a file without `moov` as unsupported, not as a failed read, one key per
  atom, empty FLAC blocks, an `ID3v2` tag of more than 127 bytes and one with a footer in front
  of a FLAC, a size byte that is not synchsafe, and a FLAC whose frames hold more than its
  header claims. That makes 359 of 371 (96.8 %). The twelve left, read in the code: five change
  nothing (`|` for `^` on bits that are zero, twice in `guard.rs` and once in `raw.rs`; a count
  of 0 added to the counts, in `raw.rs` and `write.rs`, which `guard::missing` reads as absent);
  `>` for `>=` on a hole of 0 frames in `decode_source` adds nothing; a size of 0 read as
  `end + at` still reads to the end of the file; the check of an MP4 write's own keys in
  `write_lyrics_field` is repeated against the file's counts on the next line; `lofty` replaces
  a `USLT` of the same language and description by itself, so `is_ours` without its `USLT` arm
  ends the same; the two checks of a decoded buffer's channels are not reached by FLAC, whose
  decoder already refuses a frame with other channels than the stream's (two tests show it with
  and without the checks); and the error of a codec without a decoder needs one Symphonia can
  probe but not decode, as in the second run.
- The run for release 3 (2026-12-07, `-f` over the files of the core changed since release 2):
  **stopped by the owner** after 477 of 558 mutants ("den machen wir wann anders voll"). Not run:
  the last 73 of `tags/write.rs` and 8 of `tags/ffi.rs`. Of the 477, 57 do not build, 392 of the
  420 that build were caught (93.3 %; two of them as timeouts), 28 missed. New tests catch 21 of
  them, each seen red with its mutant put in by hand, which makes 413 of 420 (98.3 %). The seven
  left, read in the code: `|` for `^` on separate bits (`cover/mod.rs` 94,
  `identify/fingerprint.rs` 69) and a hole of 0 frames (`audio/mod.rs` 235) change nothing; the two
  checks of a decoded buffer's channels (`audio/mod.rs` 244, 337) are not reached, because
  Symphonia's MP3 and FLAC decoders refuse such a frame themselves; `identify/answer.rs` 140 repeats
  what the parse already refuses (negative and infinite lengths); `identify/text.rs` 61 differs only
  for a bracket without a space on either side. The share in `CONSTRAINTS.md` stays the one of the
  last full run.
- The mutation run is run by hand:
  `TMPDIR=~/.cache/cargo-mutants-tmp cargo mutants --workspace -j 1` inside the container, with
  the environment of `scripts/check.sh`. cargo-mutants copies the tree once per job into
  `TMPDIR`; `/tmp` is memory on the owner's computer, and a run with six jobs there was stopped
  for lack of memory, as was one with three jobs on disk while the swap was full. With `-f
  <file>` a run covers one file in minutes.
- Which tests catch nothing that another test does not catch is not measured; no test is
  deleted on that ground yet.

## Sources

- The mutation runs of 2026-12-04 and 2026-12-05 on the owner's computer.
- cargo-mutants 27.1.0 (crates.io, installed on 2026-12-04).
- `infra`, `docs/adr/0012-coverage-and-mutation.md` (2026-12-04).
