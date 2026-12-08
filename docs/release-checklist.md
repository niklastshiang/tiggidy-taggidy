# Release checklist

For every release (numbered 1, 2, 3 …). It grows with the product: a release that adds a feature
that matters adds a line under "Tried by hand".

## Before the tag

- [ ] `git fetch`; the checkout is current; `main` is green (`gh run list --branch main --limit 1`).
- [ ] Security alerts of the repository read; `cargo deny check` green (part of `scripts/check.sh full`).
- [ ] Versions checked on the web with the date (ADR 0003); an update is its own commit.
- [ ] A packaged library that was added or updated: its manifest and the merged manifest read for
      components and permissions it brings (`NoTelemetryTest` holds the known case).
- [ ] `docs/lessons.md` read through to the newest commit; a lesson seen twice is a rule.
- [ ] One fresh-context subagent compared every document with the code; a second one reviewed the
      code changed since the last release. Their findings are fixed or listed as known.
- [ ] `python3 scripts/ai_usage.py --record <device>` on every device that worked on it, then
      `--summary`; the README's figures are regenerated.
- [ ] The release number raised by one (`gradle.properties`, `core/Cargo.toml`, `core/fd/Cargo.toml`); the tests that hold `versionName` and
      `versionCode` pass.
- [ ] The release APK built with the owner's key and its signature checked
      (`apksigner verify --print-certs`, the certificate's digest as in ADR 0006).

## Tried by hand, on the phone, with the release APK

- [ ] Install over the previous release: the app starts, settings, queue and index are kept.
- [ ] Fresh install: the setup's steps (seven on GrapheneOS, six elsewhere), GrapheneOS's own dialogs included; a skipped step
      shows as a notice and can be fixed from the list.
- [ ] A song without lyrics copied into `Music/`: it appears in the list, gets LRCLIB's synced
      lyrics without a tap; filled tags are unchanged, empty basic tags are filled, the cover is kept,
      replaced or made smaller as SPEC-cover says (compare the fields).
- [ ] A song without any tags, with an AcoustID key connected: tags, cover and lyrics in one write;
      "Connect AcoustID" and "Remove key" in the settings.
- [ ] The cover swipe: another cover is written on leaving, the file's own writes nothing, nor does one
      that came in by itself without a tap, nor the end; there "Picture from file", and "Search on COV"
      opens the browser.
- [ ] A song without a cover whose album the archive has no picture of: another release's, and the song
      view says whose.
- [ ] The BPM: filled in at the charger; ×2, ÷2 and "Use" written on leaving.
- [ ] The switch "Explicit" on and off; the "E" in the list.
- [ ] "Clean up lyrics" for one song and for all: the lines shown are the ones that go; taken back.
- [ ] The list: the search, A–Z with its bar of letters, weeks that fold.
- [ ] The bar while the models download.
- [ ] Undo of one song and of the last run: the files byte for byte as before.
- [ ] An Opus file: tags, cover and synced lyrics written, the audio packets the same.
- [ ] A song for which LRCLIB has only plain text: aligned by the service while charging; the
      progress card and the notification show; Cancel stops it.
- [ ] "Synchronise now" without power; the stop at 20 %.
- [ ] Settings: an item of the bar switched off changes the list at once; the colours (original,
      Material You, own colour); the cover quality; "Delete models" asks, and "Download" brings
      them back.
- [ ] The app's connections during one run: only lrclib.net, musicbrainz.org,
      coverartarchive.org, archive.org, the models' host (Hugging Face) and, with a key connected,
      api.acoustid.org.
- [ ] Light and dark, German and English, each main screen once.
- [ ] The tag writer run over real files from several sources (other programs' tags), not only
      the built fixtures; each compared before and after.

## The tag

- [ ] The release commit; the tag is the release number and equals `versionName`.
- [ ] The APK attached to the GitHub release; the release notes say what is new and what is known
      not to work.
- [ ] Obtainium finds the release and installs it (first public release: after the repository is
      public, ADR 0005).
