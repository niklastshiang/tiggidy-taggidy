#!/usr/bin/env bash
# The core's own path measured (SPEC-lyrics-speed, Success Criteria 1 to 3): on the same computer, after
# accuracy.sh and wrong_texts.sh (it needs their work/ files and the models). Writes work/core.md; goes on
# where it was stopped. Exit code 1 when a start, a frame count or a verdict is not what it has to be.
set -euo pipefail
cd "$(dirname "$0")"
source models.sh
get_models
if [ -z "${ORT_DYLIB_PATH:-}" ]; then
  source ../../scripts/onnxruntime.sh
  provide_onnxruntime
fi
export ORT_DYLIB_PATH
for needed in work/eval.tsv work/accuracy work/wrong-texts; do
  if [ ! -e "$needed" ]; then
    echo "core.sh: $needed is missing; accuracy.sh and wrong_texts.sh write it" >&2
    exit 1
  fi
done
mkdir -p work/core
status=0
cargo run --release --locked --manifest-path ../../core/Cargo.toml --example evaluate_speed -- \
  work/eval.tsv models work/accuracy work/wrong-texts work/core "$@" 2>&1 | tee -a work/core.log || status=1
{
  python3 table.py work/eval.tsv work/core/accuracy
  python3 wrong_table.py work/eval.tsv work/core/wrong-texts
} | tee work/core.md
exit "$status"
