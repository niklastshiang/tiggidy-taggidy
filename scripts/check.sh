#!/usr/bin/env bash
# Mirrors the "Checked by" column in CONSTRAINTS.md. On any deviation, CONSTRAINTS.md wins.
#   fast: after every change (< 30 s)
#   task: before every commit, also the pre-commit hook (< 4 min)
#   full: CI; everything in task, the floor guard over the whole push (BASE), and slow checks
# A second word runs one part of the tier only (core, tests, build): CI runs the three side by side.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

# The toolchain lives in the toolbox container `tiggidy` (CLAUDE.md, *Toolchain*). On the host,
# run this script inside it; in CI and inside the container, run it directly.
if [[ -z "${CI:-}" && ! -e /run/.containerenv ]] && command -v toolbox >/dev/null; then
  exec toolbox run -c tiggidy "$PWD/scripts/check.sh" "$@"
fi
source scripts/env.sh
source scripts/onnxruntime.sh

# What the tests write into the temp folder goes under target/tmp/run.*, a directory of this run
# that is removed when the script ends: /tmp is a small RAM disk on the owner's machine and shared
# with other programs (2026-12-11, 3,241 files of 1.8 GB left behind). One directory per run, so
# runs at the same time (the hook beside another run) do not delete each other's files. TMPDIR
# reaches the Rust tests and the tools.
# The JVMs get a directory that stays, target/tmp/jvm: Gradle starts a new daemon for every value
# of java.io.tmpdir, and a per-run value left 13 daemons pointing at deleted folders (2026-12-11).
# What the JVMs leave there is deleted when it is a day old, as are run.* folders of killed runs.
mkdir -p "$PWD/target/tmp/jvm"
find "$PWD/target/tmp/jvm" -mindepth 1 -type f -mmin +1440 -delete 2>/dev/null || true
find "$PWD/target/tmp/jvm" -mindepth 1 -type d -empty -mmin +1440 -delete 2>/dev/null || true
find "$PWD/target/tmp" -mindepth 1 -maxdepth 1 -type d -name 'run.*' -mmin +1440 -exec rm -rf {} + 2>/dev/null || true
tests_tmp="$(mktemp -d "$PWD/target/tmp/run.XXXXXX")"
trap 'rm -rf "$tests_tmp"' EXIT
export TMPDIR="$tests_tmp"
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$PWD/target/tmp/jvm${JAVA_TOOL_OPTIONS:+ $JAVA_TOOL_OPTIONS}"

stage="${1:-task}"
case "$stage" in
  fast | task | full) ;;
  *) echo "check.sh: unknown tier '$stage' (use fast, task or full)" >&2; exit 2 ;;
esac
part="${2:-all}"
case "$part" in
  all | core | tests | build) ;;
  *) echo "check.sh: unknown part '$part' (use core, tests or build, or none for all)" >&2; exit 2 ;;
esac

# A scaffold with unfilled placeholders is not a project yet.
if unfilled=$(git ls-files -co --exclude-standard -z | xargs -0 grep -IlE '\{\{[A-Z0-9_]+\}\}' --); then
  echo "check.sh: unfilled placeholders in:" >&2
  printf '  %s\n' "${unfilled//$'\n'/$'\n'  }" >&2
  exit 2
fi

# The hook must be on in every clone (principle *Hook in every clone*); CI sets CI and needs none.
if [[ "$stage" != fast && -z "${CI:-}" && "$(git config --get core.hooksPath || true)" != .githooks ]]; then
  echo "check.sh: the pre-commit hook is not enabled in this clone. Run:" >&2
  echo "  git config core.hooksPath .githooks" >&2
  exit 2
fi

floor_guard=(python3 scripts/floor_guard.py) # the floor guard command, one array element per word

# Every check belongs to one part, so that CI can run the parts of a tier side by side, each on its
# own machine (.github/workflows/check.yml). Without a part all three run here, one after another.
#   core: the floor guard, the Rust core, the scripts
#   tests: the Android app's tests with their coverage
#   build: the Android app's format, Lint, both APKs and the licences
in_part() { [[ "$part" == all || "$part" == "$1" ]]; }

fast_core() {
  # No commit message exists yet: deleted test files, removed tests and new exceptions are left to
  # .githooks/commit-msg and to CI, which read the reason from the message (CONSTRAINTS.md, *Floor*).
  "${floor_guard[@]}" --defer-deletions --defer-removals --defer-exceptions
  cargo fmt --all --check
  cargo clippy --workspace --all-targets --all-features --quiet -- -D warnings
}

fast_build() {
  ./gradlew --quiet spotlessCheck
}

task_core() {
  provide_onnxruntime || exit 2
  python3 -m unittest discover --quiet -s scripts/tests
  cargo deny --log-level error check licenses bans sources
  cargo llvm-cov --workspace --quiet --fail-under-lines 85 --summary-only
}

# Gradle prints only the first finding of Lint; in CI the report with the others is out of reach.
lint_findings() {
  local report=app/build/intermediates/lint_intermediate_text_report/debug/lintReportDebug/lint-results-debug.txt
  if in_part build && [[ -f "$report" ]]; then cat "$report" >&2; fi
}

# One Gradle call for whatever the part asks for: without a part, that is quicker than two.
task_app() {
  local tasks=()
  if in_part tests; then
    provide_onnxruntime || exit 2
    tasks+=(:app:testDebugUnitTest :app:koverVerifyDebug)
  fi
  if in_part build; then tasks+=(:app:lintDebug :app:assembleDebug :app:runtimeLibraries); fi
  ./gradlew --quiet "${tasks[@]}" || { local code=$?; lint_findings; exit "$code"; }
  # What the app shows under "Licences" is what is built into it.
  if in_part build; then python3 scripts/licences.py --check; fi
}

full_core() {
  cargo deny --log-level error check advisories
  if [[ -n "${BASE:-}" && "$BASE" != 0000000000000000000000000000000000000000 ]]; then
    "${floor_guard[@]}" --base "$BASE"
  fi
}

full_build() {
  python3 scripts/advisories.py # reads the list task_app's runtimeLibraries wrote
  ./gradlew --quiet :app:assembleRelease
  # R8 must leave what the Rust core is reached through (ADR 0009).
  # The APK is app-release.apk with the owner's key and app-release-unsigned.apk without (CI).
  # A build with the other key situation may have left the other name behind: the newest is the
  # one just built (review of release 2: both names were passed, and the check could not run).
  local apk="" candidate
  for candidate in app/build/outputs/apk/release/app-release*.apk; do
    if [[ -z "$apk" || "$candidate" -nt "$apk" ]]; then apk="$candidate"; fi
  done
  python3 scripts/release_keeps.py "$apk" \
    app/build/generated/uniffi/ng/tshia/tiggidytaggidy/core/tiggidy_core.kt
}

if in_part core; then fast_core; fi
if in_part build; then fast_build; fi
if [[ "$stage" != fast ]]; then
  if in_part core; then task_core; fi
  if in_part tests || in_part build; then task_app; fi
fi
if [[ "$stage" == full ]]; then
  if in_part core; then full_core; fi
  if in_part build; then full_build; fi
fi
