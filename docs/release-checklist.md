# Release checklist

For every release (numbered 1, 2, 3 …). It grows with the product: a release that adds a feature
that matters adds a line under "Tried by hand".

## Before the tag

- [ ] `git fetch`; the checkout is current; `main` is green (`gh run list --branch main --limit 1`).
- [ ] Security alerts of the repository read; `cargo deny check` green (part of `scripts/check.sh full`).
- [ ] Versions checked on the web with the date (ADR 0003); an update is its own commit.
- [ ] A packaged library that was added or updated: its manifest and the merged manifest read for
      components and permissions it brings (`NoTelemetryTest` holds the known case).
- [ ] The mutation run of the Rust core over the files changed since the last run (ADR 0010; a
      full run only after a large change to the core); the share of caught mutants has not
      fallen, or the missed ones are worked through.
- [ ] `docs/lessons.md` read through to the newest commit; a lesson seen twice is a rule.
- [ ] One fresh-context subagent compared every document with the code; a second one reviewed the
      code changed since the last release. Their findings are fixed or listed as known.
- [ ] `python3 scripts/ai_usage.py --record <device>` on every device that worked on it, then
      `--summary`; the README's figures are regenerated.
- [ ] The release number raised by one (`gradle.properties`); the tests that hold `versionName` and
      `versionCode` pass.
- [ ] The release APK built with the owner's key and its signature checked
      (`apksigner verify --print-certs`, the certificate's digest as in ADR 0006).

## Tried by hand, on the phone, with the release APK

- [ ] Install over the previous release: the app starts, settings, queue and index are kept.
- [ ] Fresh install: the setup's seven steps, GrapheneOS's own dialogs included; a skipped step
      shows as a notice and can be fixed from the list.
- [ ] A song without lyrics copied into `Music/`: it appears in the list, gets LRCLIB's synced
      lyrics without a tap; every other tag and the cover are unchanged (compare the fields).
- [ ] A song for which LRCLIB has only plain text: aligned by the service while charging; the
      progress card and the notification show; Cancel stops it.
- [ ] "Synchronise now" without power; the stop at 20 %.
- [ ] Settings: an item of the bar switched off changes the list at once; the colours (original,
      Material You, own colour); the cover quality; "Delete models" asks, and "Download" brings
      them back.
- [ ] The app's connections during one run: only LRCLIB and the models' host.
- [ ] Light and dark, German and English, each main screen once.
- [ ] The tag writer run over real files from several sources (other programs' tags), not only
      the built fixtures; each compared before and after.

## The tag

- [ ] The release commit; the tag is the release number and equals `versionName`.
- [ ] The APK attached to the GitHub release; the release notes say what is new and what is known
      not to work.
- [ ] Obtainium finds the release and installs it (first public release: after the repository is
      public, ADR 0005).
