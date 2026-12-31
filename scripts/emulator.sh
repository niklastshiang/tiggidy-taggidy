#!/usr/bin/env bash
# Plays the journeys of SPEC-emulator-tests.md in an Android emulator: builds the app for x86_64 and
# the tests, starts an emulator of its own, fills it with generated songs, runs the tests offline
# and keeps what they left in build/emulator/. Needs KVM and the Android SDK.
#   TIGGIDY_SONGS   how many songs (750)
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
if [[ -z "${CI:-}" && ! -e /run/.containerenv ]] && command -v toolbox >/dev/null; then
  exec toolbox run -c tiggidy "$PWD/scripts/emulator.sh" "$@"
fi
source scripts/env.sh

songs="${TIGGIDY_SONGS:-750}"
image="system-images;android-37.2;google_apis;x86_64"
app=ng.tshia.tiggidytaggidy
tests=$app.emulator
out="$PWD/build/emulator"
port=5580 # not the default, so that an emulator or a phone already there is left alone
serial="emulator-$port"
staged=/data/local/tmp/tiggidy
sdk="$ANDROID_HOME/cmdline-tools/latest/bin"

rm -rf "$out"
mkdir -p "$out"
export ANDROID_AVD_HOME="$out/avd"
mkdir -p "$ANDROID_AVD_HOME"

device() { "$ANDROID_HOME/platform-tools/adb" -s "$serial" "$@"; }
say() { echo "emulator.sh: $* (${SECONDS} s)"; }

(yes || true) | "$sdk/sdkmanager" --licenses >/dev/null 2>&1
"$sdk/sdkmanager" --install platform-tools emulator "$image" >/dev/null
echo no | "$sdk/avdmanager" --silent create avd --name tiggidy --package "$image" --device pixel_7 >/dev/null
say "the emulator is installed"

"$ANDROID_HOME/emulator/emulator" -avd tiggidy -port "$port" -no-window -no-audio -no-boot-anim \
  -no-snapshot -no-metrics -gpu swiftshader -memory 4096 -cores 4 >"$out/emulator.log" 2>&1 &
emulator=$!
finish() {
  device logcat -d >"$out/logcat.txt" 2>/dev/null || true
  kill "$emulator" 2>/dev/null || true
  wait "$emulator" 2>/dev/null || true
}
trap finish EXIT

# The build goes on while the emulator starts.
# Without the updater, as a store gets the app (ADR 0015): so that build is made and run somewhere,
# and its card is in no journey's way.
./gradlew --quiet -Ptiggidy.emulator=only -Ptiggidy.updates=false \
  :app:assembleDebug :emulator-tests:assembleDebug
say "the app and the tests are built"
permissions="$("$ANDROID_HOME/build-tools/36.0.0/aapt2" dump permissions app/build/outputs/apk/debug/app-debug.apk)"
grep -q "android.permission.INTERNET" <<<"$permissions" || { echo "emulator.sh: the permissions could not be read" >&2; exit 1; }
if grep -E "REQUEST_INSTALL_PACKAGES|UPDATE_PACKAGES_WITHOUT_USER_ACTION" <<<"$permissions" >&2; then
  echo "emulator.sh: a build for a store asks for the right to install" >&2
  exit 1
fi
python3 scripts/emulator_songs.py "$out/songs" "$songs"

for _ in $(seq 150); do
  [[ "$(device shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]] && break
  kill -0 "$emulator" || { cat "$out/emulator.log" >&2; exit 1; }
  sleep 2
done
device shell getprop ro.build.fingerprint
say "the emulator is up"

# No network: the generated songs are never looked up at anyone's service, and every run is the same.
device shell cmd connectivity airplane-mode enable
device shell settings put global window_animation_scale 0
device shell settings put global transition_animation_scale 0
# Smaller writing, so that the notices and the songs under them are on the screen together.
device shell wm density 280
device shell settings put system screen_off_timeout 1800000

device push "$out/songs/." "$staged/" >/dev/null
# The shared storage can refuse writes for a moment after the system says it has booted (seen in CI
# on 2026-12-28: the first 12 of 751 songs), so the copy is tried again, for a minute at most.
copied=false
for _ in $(seq 20); do
  if device shell "mkdir -p /sdcard/Music && cp $staged/Music/* /sdcard/Music/"; then
    copied=true
    break
  fi
  sleep 3
done
[[ "$copied" == true ]] || { echo "emulator.sh: the songs could not be copied" >&2; exit 1; }
device shell content call --uri content://media --method scan_volume --arg external_primary >/dev/null
found=0
for _ in $(seq 60); do
  found="$(device shell content query --uri content://media/external/audio/media --projection _id | grep -c '^Row' || true)"
  [[ "$found" == "$songs" ]] && break
  sleep 1
done
[[ "$found" == "$songs" ]] || { echo "emulator.sh: the media index has $found of $songs songs" >&2; exit 1; }
say "$songs songs are there"

device install -r app/build/outputs/apk/debug/app-debug.apk
device install -r emulator-tests/build/outputs/apk/debug/emulator-tests-debug.apk
# What the owner sets on pages of Android's settings; the dialogs are answered by the first journey.
device shell appops set "$app" MANAGE_MEDIA allow
device shell cmd deviceidle whitelist "+$app"

device logcat -c
device shell am instrument -w -e songs "$songs" "$tests/androidx.test.runner.AndroidJUnitRunner" |
  tee "$out/tests.txt"
say "the tests have run"
device exec-out run-as "$tests" tar c -C files evidence 2>/dev/null | tar x -C "$out" 2>/dev/null || true

failed=0
# `am instrument` ends with 0 whatever the tests say.
grep -q '^OK (' "$out/tests.txt" || failed=1
device logcat -d >"$out/logcat.txt"
if grep -E "ANR in $app|FATAL EXCEPTION|Fatal signal" -A 25 "$out/logcat.txt" >"$out/crashes.txt"; then
  echo "emulator.sh: something crashed or did not answer:" >&2
  head -80 "$out/crashes.txt" >&2
  failed=1
fi
exit "$failed"
