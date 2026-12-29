#!/usr/bin/env bash
# Runs the probe on one phone: installs it, goes through the phases, pulls the result, removes the
# probe again and puts the phone to sleep. It names no other app and removes nothing else.
#
#   spikes/affinity/phone.sh <adb serial>
#
# Unlock the phone first and leave it on the cable. About 11 minutes. Writes work/<time>/.
# For a test without a phone: ADB=<stand-in> APK=<file> PAUSE=true.
set -euo pipefail
serial=${1:-}
if [[ -z "$serial" || $# -ne 1 ]]; then
  echo "usage: phone.sh <adb serial>   (see: adb devices)" >&2
  exit 2
fi
here=$(cd "$(dirname "$0")" && pwd)
if [[ -z "${ADB:-}" && ! -e /run/.containerenv ]] && command -v toolbox >/dev/null; then
  exec toolbox run -c tiggidy "$here/phone.sh" "$serial"
fi
ADB=${ADB:-adb}
pause=${PAUSE:-sleep}
id=ng.tshia.affinityprobe # the only app this script installs, stops or removes

device() { "$ADB" -s "$serial" "$@" </dev/null; }
sh_() { device shell "$@" | tr -d '\r'; }

if [[ "$(device get-state | tr -d '\r')" != device ]]; then
  echo "phone.sh: no device $serial" >&2
  exit 1
fi
if [[ -z "${APK:-}" ]]; then
  "$here/build.sh"
  APK=$here/app/build/outputs/apk/debug/app-debug.apk
fi

out=$here/work/$(date +%Y%m%d-%H%M%S)
mkdir -p "$out"
installed=
cleanup() {
  status=$?
  trap - EXIT INT TERM
  if [[ -n "$installed" ]]; then
    device uninstall $id || { echo "phone.sh: $id is still installed" >&2; status=1; }
  fi
  sh_ input keyevent KEYCODE_SLEEP || true
  wake=
  for _ in 1 2 3 4 5; do
    "$pause" 2
    wake=$(sh_ dumpsys power | sed -n 's/.*mWakefulness=\([A-Za-z]*\).*/\1/p' | head -n 1) || true
    [[ "$wake" == Dozing || "$wake" == Asleep ]] && break
  done
  if [[ "$wake" == Dozing || "$wake" == Asleep ]]; then
    echo "Phone is $wake."
  else
    echo "phone.sh: the phone is NOT asleep (mWakefulness=${wake:-unknown}): check the display" >&2
    status=1
  fi
  echo "Result in $out"
  exit $status
}
trap cleanup EXIT
trap 'exit 130' INT TERM

key() { sh_ input keyevent "$1"; }
mark() {
  echo "$(date +%T) $*" | tee -a "$out/phases.txt"
  sh_ log -t AffinityProbe "'phase: $*'"
}
wait_() { "$pause" "$1"; }
# What the run wrote so far; logcat too, before its buffer turns over.
pull() {
  sh_ cat /sdcard/Android/data/$id/files/affinity-$1.txt >"$out/affinity-$1.txt" ||
    echo "phone.sh: could not read the file of run $1" >&2
  device logcat -d -s AffinityProbe >"$out/logcat-$1.txt" || true
  grep -q DONE "$out/affinity-$1.txt" || echo "phone.sh: run $1 did not reach its end" >&2
}
start() { # RUN DELAY SECONDS
  sh_ am force-stop $id
  sh_ am start -n $id/.ProbeActivity --es run "$1" --ei delay "$2" --ei seconds "$3"
}

device install -r "$APK"
installed=1
key KEYCODE_WAKEUP

# Run "front": restricted while the app is on screen, then the app leaves and the screen goes off.
mark "front: app on screen, restricted there"
start front 0 390
wait_ 60
mark "front: Home, app in the background"
key KEYCODE_HOME
wait_ 90
mark "front: screen off"
key KEYCODE_SLEEP
wait_ 150
mark "front: screen on, app to the front again"
key KEYCODE_WAKEUP
sh_ am start -n $id/.ProbeActivity
wait_ 110
pull front

# Run "dark": restricted only when the screen is already off, as the product does for most songs.
mark "dark: start, then Home and screen off before restricting"
key KEYCODE_WAKEUP
start dark 30 240
wait_ 5
key KEYCODE_HOME
wait_ 3
key KEYCODE_SLEEP
wait_ 142
mark "dark: screen on, app to the front"
key KEYCODE_WAKEUP
sh_ am start -n $id/.ProbeActivity
wait_ 110
pull dark
