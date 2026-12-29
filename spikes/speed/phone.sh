#!/usr/bin/env bash
# How fast are the networks on the connected phone with other settings? On the cores that a
# foreground service may use there (its cpuset), as the app works in the background. Installs
# nothing: everything goes to /data/local/tmp/tiggidy-speed and is removed at the end.
# Writes work/phone-<model>.md. Phone: cool, plugged in, screen off, the app not working.
set -euo pipefail
cd "$(dirname "$0")"
source models.sh
get_models
mkdir -p work
runs=${RUNS:-4} rest=${REST:-20}
target=aarch64-linux-android
aar_sha=d4d50660300ed2c4f38ffdfd5ab5bfa3a22f995f282dda24f42ea3ea55467b49
aar=https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.31.1/onnxruntime-android-1.31.1.aar
if [ ! -f work/libonnxruntime.so ]; then
  curl -fL --retry 3 -o work/ort.aar "$aar"
  echo "$aar_sha  work/ort.aar" | sha256sum -c --quiet -
  unzip -p work/ort.aar jni/arm64-v8a/libonnxruntime.so >work/libonnxruntime.part
  mv work/libonnxruntime.part work/libonnxruntime.so
fi
if [ -z "${BENCH:-}" ]; then
  source ../../scripts/env.sh
  export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/${target}36-clang"
  (cd bench && cargo build --release --locked --bin phone --target $target)
  BENCH=bench/target/$target/release/phone
fi

there=/data/local/tmp/tiggidy-speed
sh() { adb shell "$@" </dev/null | tr -d '\r'; }
trap 'adb shell rm -r $there </dev/null || true' EXIT
sh mkdir -p $there
adb push "$BENCH" $there/phone
adb push work/libonnxruntime.so models/htdemucs.onnx models/htd_16k.onnx models/mms.onnx $there/
sh chmod 755 $there/phone

# The service's cores, and of these the ones that are faster than the slowest: as taskset's masks.
cores=$(sh cat /dev/cpuset/foreground/cpus)
speeds=$(sh 'for c in /sys/devices/system/cpu/cpu[0-9]*; do echo "${c##*cpu} $(cat $c/cpufreq/cpuinfo_max_freq)"; done')
read -r all all_n fast fast_n < <(python3 - "$cores" "$speeds" <<'PY'
import sys
allowed = set()
for part in sys.argv[1].split(","):
    first, _, last = part.partition("-")
    allowed |= set(range(int(first), int(last or first) + 1))
speed = {int(c): int(s) for c, s in (row.split() for row in sys.argv[2].splitlines()) if int(c) in allowed}
fast = {c for c, s in speed.items() if s > min(speed.values())} or allowed
mask = lambda cores: f"{sum(1 << c for c in cores):x}"
print(mask(allowed), len(allowed), mask(fast), len(fast))
PY
)

name=$(sh getprop ro.product.model)
out=work/phone-${name// /-}.md
battery() { sh dumpsys battery | awk '/temperature/ { print $2 / 10 }'; }
{
  echo "# $name, $(date +%F), cores $cores (mask $all), the faster ones mask $fast"
  echo
  echo "| Network | Cores | Threads | Block | Open (s) | Median (s) | Slowest (s) | Peak (MB) | 4-minute song (s) | Battery (°C) |"
  echo "|---|---|---|---|---|---|---|---|---|---|"
} | tee "$out"
measure() { # NETWORK FILE MASK THREADS BLOCK
  local row
  sleep "$rest"
  row=$(sh "cd $there && taskset $3 ./phone ./libonnxruntime.so ./$2 $1 $4 $5 $runs") || true
  if [ "$(tr -cd '\t' <<<"$row" | wc -c)" != 7 ]; then
    echo "phone.sh: $1 mask $3 threads $4 block $5 gave no figures: $row" >&2
    row="$1	$4	$5	failed	-	-	-	-"
  fi
  awk -F'\t' -v mask="$3" -v t="$(battery)" \
    '{ printf "| %s | %s | %s | %s | %s | %s | %s | %s | %s | %s |\n", $1, mask, $2, $3, $4, $5, $6, $7, $8, t }' <<<"$row" | tee -a "$out"
}
for network in "demucs htdemucs.onnx" "htd htd_16k.onnx" "mms mms.onnx"; do
  read -r what file <<<"$network"
  measure "$what" "$file" "$all" 4 0 # the app today
  measure "$what" "$file" "$all" 4 4
  measure "$what" "$file" "$all" "$all_n" 0
  measure "$what" "$file" "$all" "$all_n" 4
  measure "$what" "$file" "$fast" "$fast_n" 0
  measure "$what" "$file" "$all" 4 0 # again: what the heat did meanwhile
done
echo "Written to $out"
