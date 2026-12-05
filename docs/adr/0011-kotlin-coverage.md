# ADR 0011: Kotlin coverage 85 %, no mutation run for the app

- Status: accepted; changes the Kotlin number of [ADR 0006](0006-stack-specific-decisions.md)
- Date: 2026-12-05
- Decided by: owner

## Context

[ADR 0010](0010-rust-coverage-and-mutation.md) lowered the Rust core's line coverage to 85 % and
left Kotlin at the 95 % of ADR 0006, because the owner had only been asked about Rust. The owner
then asked whether mutation testing makes sense for Kotlin at all, or mainly for the core.

What the app is made of on 2026-12-05: about 120 Kotlin files, 73 of them in `shell` (the
interface), 31 with Compose functions; `library` and `pipeline` (35 files) hold the queue
database and the jobs. The logic for tags, models and rules is in the Rust core on purpose.

## Options

- **A mutation run for the app.** Mutants in interface code (a padding, a colour, an order) are
  ones no useful test catches. Pitest is built for the JVM; with Android, Robolectric and the
  UniFFI bindings it was expected to cost much setup and long runs. This is an estimate: it was
  not tried.
- **No mutation run; property-based tests only where Kotlin has logic of its own** (`library`,
  `pipeline`), when such code is next changed.
- **The threshold:** 95 % as it was, or 85 % as for Rust. In interface code a high number is
  what asks for tests that only run lines, the needless tests the owner wants to avoid.

## Decision

"1. ja": 85 % line coverage for the Kotlin app. No mutation run for the app.

## Consequences

- Kover's `minBound`, `CONSTRAINTS.md` and `README.md` say 85. The floor guard reports this as a
  loosened threshold, which it is: the commit is made with the owner's word and names the
  guard's finding.
- What is excluded from Kotlin coverage stays as it is (`CONSTRAINTS.md`).
- No test is deleted by this decision; deleting one is its own change with its reason.

## Sources

- The owner's question and answer in the session of 2026-12-05; the file counts from `app/src/main`.
