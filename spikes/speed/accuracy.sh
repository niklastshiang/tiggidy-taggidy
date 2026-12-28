#!/usr/bin/env bash
# Are the faster ways as exact as the app's? On the computer that has the alignment spike's songs
# and its work/ folder. Writes work/accuracy.md; goes on where it was stopped.
set -euo pipefail
cd "$(dirname "$0")"
source models.sh
get_models
mkdir -p work
lib=${ORT_DYLIB_PATH:-}
if [ -z "$lib" ]; then
  source ../../scripts/onnxruntime.sh
  provide_onnxruntime
  lib=$ORT_DYLIB_PATH
fi
if [ ! -f work/eval.tsv ]; then
  python=(uv run python)
  [ -x ../alignment-quality/.venv/bin/python ] && python=(.venv/bin/python)
  (cd ../alignment-quality && "${python[@]}" export_eval.py ../speed/work/eval.part)
  mv work/eval.part work/eval.tsv
fi
(cd bench && cargo build --release --locked)
bench/target/release/accuracy "$lib" work/eval.tsv models work/accuracy "$@"
python3 table.py work/eval.tsv work/accuracy | tee work/accuracy.md
