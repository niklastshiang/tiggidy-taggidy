#!/usr/bin/env bash
# Every song against the texts of all other songs, for some of the ways of accuracy.sh: an additional
# look at the guards. On the same computer, after accuracy.sh (it needs work/eval.tsv and the
# models). Writes work/wrong-texts.md; goes on where it was stopped.
set -euo pipefail
cd "$(dirname "$0")"
source models.sh
get_models
lib=${ORT_DYLIB_PATH:-}
if [ -z "$lib" ]; then
  source ../../scripts/onnxruntime.sh
  provide_onnxruntime
  lib=$ORT_DYLIB_PATH
fi
if [ ! -f work/eval.tsv ]; then
  echo "wrong_texts.sh: work/eval.tsv is missing; accuracy.sh writes it" >&2
  exit 1
fi
(cd bench && cargo build --release --locked)
bench/target/release/wrong_texts "$lib" work/eval.tsv models work/wrong-texts "$@"
python3 wrong_table.py work/eval.tsv work/wrong-texts | tee work/wrong-texts.md
