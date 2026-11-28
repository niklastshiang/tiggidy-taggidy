# ADR 0005: Repository and stores

- Status: accepted
- Date: 2026-11-28
- Decided by: owner

## Context

The principle *Hosting* puts the repository on GitHub and leaves public or private to the project,
with a check of whether GitHub and each store accept AI-generated code. ADR 0001 chose GitHub
Releases with Obtainium first and the F-Droid main repository later. Claude writes this project's
code.

Read on 2026-11-28:

- **GitHub:** the Acceptable Use Policies do not forbid AI-written code. Their AI section,
  "Synthetic Media and AI Tools", is about deceptive synthetic media, not code.
- **F-Droid:** the Inclusion Policy, the submission quick start guide and fdroiddata's
  `CONTRIBUTING.md` do not mention AI-written code. Apps are proposed by a merge request to
  fdroiddata, which anyone may open; no rule that a human must submit was found. F-Droid needs a
  tag on every release commit that matches the app's `versionName`, and encourages Fastlane
  metadata in the app's own repository. F-Droid builds only from public source.
- **IzzyOnDroid:** ruled out by its policy against AI-written apps (ADR 0001).
- **Obtainium:** no submission; users add the repository URL themselves. A private repository
  would need a personal token from every user.

## Options

1. **Public from day 1** (recommended): Obtainium and F-Droid need a public repository anyway,
   and it suits the GPL (ADR 0004). gitleaks runs from the first commit, so no history scan is
   needed before going public.
2. **Private until it works, then public:** nobody sees the work before then; the whole history
   is scanned for secrets before the switch (principle *Secrets*).

## Decision

"Erst privat, später öffentlich – sobald es läuft": the GitHub repository starts private and is
made public once the app works. Distribution follows ADR 0001: GitHub Releases with Obtainium,
F-Droid later.

## Consequences

- The repository is created private (`gh repo create --private`).
- Before it goes public: scan the whole history with gitleaks (`gitleaks git`), check that no
  music files, model weights or work files from the spikes were ever committed, and check the
  owner's personal data in the history (commit e-mail, paths). Going public is the owner's call,
  asked for explicitly.
- Releases for Obtainium need a public repository; the first public release therefore comes after
  the switch. Test builds before that are installed by hand (adb or an APK file).
- "Sobald es läuft" is the owner's judgement; the spec can name what that means.
- Release tags follow the plain integer version (principle *Release numbering*) and match
  `versionName`, so F-Droid and Obtainium can read them.
- Fastlane metadata (`fastlane/metadata/android/en-US/`) is added before the F-Droid submission.
- No store requires a human-written manifest or submission; the F-Droid merge request can be
  prepared by Claude and opened by the owner's account.

## Sources

All read on 2026-11-28.

- GitHub Acceptable Use Policies:
  <https://docs.github.com/en/site-policy/acceptable-use-policies/github-acceptable-use-policies>
- F-Droid Inclusion Policy: <https://f-droid.org/en/docs/Inclusion_Policy/>
- F-Droid, Submitting to F-Droid quick start guide:
  <https://f-droid.org/en/docs/Submitting_to_F-Droid_Quick_Start_Guide/>
- fdroiddata `CONTRIBUTING.md`: <https://gitlab.com/fdroid/fdroiddata/-/raw/master/CONTRIBUTING.md>
- IzzyOnDroid App Inclusion Policy: <https://izzyondroid.org/docs/general/AppInclusionPolicy/>
- Obtainium: <https://github.com/ImranR98/Obtainium>
