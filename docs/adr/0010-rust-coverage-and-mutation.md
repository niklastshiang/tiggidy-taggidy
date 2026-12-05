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
`39b1e5a`) on 2026-12-04, at 95 % line coverage:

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
- The mutation run is run by hand, after a larger change to the core and before a release:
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
