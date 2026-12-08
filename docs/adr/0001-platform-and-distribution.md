# ADR 0001: Platform and distribution

- Status: accepted
- Date: 2026-11-28
- Decided by: owner

## Context

Tiggidy Taggidy tags new songs on the phone. The timing spike (`spikes/alignment-phone/RESULTS.md`)
showed that the owner's Pixel 9 Pro XL runs the full model chain itself, so the platform is
Android alone, with no PC app. This ADR records how users get the app, who signs it, what they
see on first install and how an update reaches them.

The evaluation (`docs/evaluation.md`) had recommended IzzyOnDroid as the first store. Its
inclusion policy "strongly opposes" apps written wholly or partly by generative AI and asks for
code free of LLM output. Claude writes this project's code, so IzzyOnDroid is out, and that
recommendation is withdrawn.

Facts that apply to every channel:

- Android installs only signed APKs and updates an app only when the new APK carries the same
  certificate. Losing the key means a new package name, and users start over.
- Moving users from an F-Droid-signed build to an owner-signed one, or back, means uninstalling,
  and the app's data is lost. The signing route has to be chosen once.
- Play Protect may scan, warn about or block an app from outside Google Play. The exact dialogs
  and the "install unknown apps" permission were not confirmed from a primary source. Blocking
  of sideloaded apps with sensitive permissions is reported for Singapore, India, Thailand and
  Brazil, not for Germany.
- Google's developer verification has been enforced since 2026-09-30 in Brazil, Indonesia,
  Singapore and Thailand, for installs from participating stores. It is announced for all apps
  on certified devices worldwide from 2027, with no date for Germany. After that, an
  unregistered app installs only through the "advanced flow" (developer mode, a 24-hour wait, a
  warning per app) or through adb. A full account costs 25 USD and needs an ID. The free limited
  account covers 20 or 50 devices (the documentation contradicts itself) and is not meant for
  public distribution. Registration needs the package name and the SHA-256 of the signing key.

## Options

1. **GitHub Releases, owner-signed, with Obtainium for updates.** Works from day one, has no
   gatekeeper, and the owner keeps the key. Obtainium (GPL 3.0, v1.7.5 on 2026-11-28) watches
   the releases, notifies the user and can update in the background; a fully silent update was
   not confirmed. Each release needs a clean tag with the APK attached. Recommended as the
   first channel.
2. **F-Droid main repository, in addition, later.** F-Droid builds from source and signs with
   its own key; the owner's key is used only with reproducible builds. Updates arrive about 1 to
   5 days after a release. It needs a recipe in fdroiddata and a fully free toolchain. Its
   inclusion policy does not mention AI-written code. Whether the prebuilt ONNX Runtime and the
   non-commercial model licences pass is uncertain.
3. **An own F-Droid repository on static hosting.** Owner-signed, updates through any F-Droid
   client. Not researched.
4. **IzzyOnDroid.** Ruled out by its policy on AI-written code (see Context).

Also put to the owner: whether to register with Google's developer verification once it is
enforced in Germany, or to rely on the advanced flow.

## Decision

Options 1 and 2: GitHub Releases, signed by the owner, with Obtainium for updates, as the first
channel; the F-Droid main repository later, in addition, once a build from source is proven.

Google's developer verification: decided when it reaches Germany, not now.

## Consequences

- A signed APK (schemes v1, v2 and v3) is built and attached by hand
  (`docs/release-checklist.md`; amended 2026-12-08, there is no release workflow) to a GitHub
  release whose tag is the version number, so Obtainium can find it.
- The owner creates one signing key valid for at least 25 years and keeps it, with a backup,
  outside the repository. CI gets it only as a secret. Creating the key is a step 3 decision
  (item 6) and a task for the owner.
- The first release tests an update from start to end: install release 1 through Obtainium,
  publish release 2, and confirm that the update arrives and keeps the app's data.
- F-Droid signs with its own key unless the build is reproducible. To avoid the uninstall and
  data loss of a key change, the F-Droid build must be reproducible so that F-Droid ships the
  owner-signed APK, or users must be told that the two channels do not mix. This is decided
  when F-Droid is taken up; until then, nothing in the build should block reproducibility or a
  fully free toolchain (no proprietary Google libraries, no prebuilt binaries that cannot be
  rebuilt, where avoidable).
- The prebuilt ONNX Runtime and the model licences (CC BY-NC 4.0, CC BY-NC-SA 4.0) are open
  questions for F-Droid and are checked again when it is taken up.
- The README tells users how to install from GitHub and through Obtainium, including the
  "install unknown apps" step.
- When Google's verification is announced for Germany, the owner decides between registering
  (25 USD, an ID, package name and key fingerprint) and the advanced flow; that decision gets
  its own ADR.

## Sources

All read on 2026-11-28.

- IzzyOnDroid, App Inclusion Policy: <https://izzyondroid.org/docs/general/AppInclusionPolicy/>
- Android Developers, Sign your app: <https://developer.android.com/studio/publish/app-signing>
- Android Open Source Project, APK signature schemes:
  <https://source.android.com/docs/security/features/apksigning>
- F-Droid, FAQ for app developers: <https://f-droid.org/docs/FAQ_-_App_Developers/>
- F-Droid, Inclusion Policy: <https://f-droid.org/docs/Inclusion_Policy/>
- Obtainium (licence and release v1.7.5): <https://github.com/ImranR98/Obtainium>
- Google Play Help, Play Protect: <https://support.google.com/googleplay/answer/2812853>
- Android Developers, developer verification:
  <https://developer.android.com/developer-verification>, FAQ:
  <https://developer.android.com/developer-verification/guides/faq>
- F-Droid, open letter opposing developer verification (2026-02-24):
  <https://f-droid.org/en/2026/02/24/open-letter-opposing-developer-verification.html>
- `docs/evaluation.md` and `spikes/alignment-phone/RESULTS.md` in this repository.
