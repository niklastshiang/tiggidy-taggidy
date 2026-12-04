# Spike: colours from the cover

For SPEC-expressive-look, item 15 and Claude's choice 2. A throwaway project; it compiles the
app's own scheme generator (`shell/theme/Colors.kt`, `Oklch.kt`, `SchemeFor.kt`) as it is.

## The report on this computer

1. Put twenty covers into `work/covers/` as `01.jpg` … `20.jpg` (outside git). `work/pick.py` is
   how the owner's were chosen on 2026-12-04: one song per album from `~/Musik`, the embedded
   cover cut square by ffmpeg, the darkest, lightest, greyest and most colourful ones and a
   spread of hues.
2. In the toolbox, from the repository's root:
   `./gradlew -p spikes/cover-colours :app:testDebugUnitTest`
3. Read `work/summary.md` (the numbers), `work/every-hue.txt` (the own tones over the whole hue
   circle) and open `work/report.html` (each cover beside a small song view in each way's
   colours, light and dark).

## The timing on the phone

1. `./gradlew -p spikes/cover-colours :app:installDebug`
2. Start the app once, so that its folder exists, then
   `adb push spikes/cover-colours/work/covers /sdcard/Android/data/ng.tshia.tiggidytaggidy.spike.covercolours/files/`
3. Start it again; the table is on the screen and in `adb logcat -s covercolours`.
4. Uninstall it: `adb uninstall ng.tshia.tiggidytaggidy.spike.covercolours`.
