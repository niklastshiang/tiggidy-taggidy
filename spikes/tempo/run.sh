#!/usr/bin/env bash
# run.sh OUT METHODS PARTS: the bench over $WORK/paths.txt (WORK=work or work/score) in eight
# processes of one thread each.
set -euo pipefail
cd "$(dirname "$0")"
lib=${ORT_DYLIB_PATH:-$HOME/.cache/tiggidy-taggidy/onnxruntime/1.31.1/libonnxruntime.so}
n=8
work=${WORK:-work}
for ((i = 0; i < n; i++)); do
  awk -v n=$n -v i=$i '(NR - 1) % n == i' "$work/paths.txt" |
    bench/target/release/tempo-spike "$lib" models 1 "$2" "$3" |
    python3 -Ic '
import json, sys
n, i = map(int, sys.argv[1:])
for line in sys.stdin:
    d = json.loads(line)
    d["song"] = d["song"] * n + i
    print(json.dumps(d))' $n $i >"$work/$1.$i" &
done
wait
cat "$work/$1".? >"$work/$1.jsonl"
rm "$work/$1".?
