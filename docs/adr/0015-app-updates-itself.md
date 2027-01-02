# ADR 0015: The app updates itself from GitHub, except in a store's build

- Status: accepted
- Date: 2026-12-31
- Decided by: owner ("So bauen, für v16", to the proposal with the drawing); the points marked *Claude's choice* were not put to him one by one
- Amends: ADR 0002 (distribution through GitHub Releases with Obtainium, F-Droid later)

## Context

Who installs the APK by hand hears of no update. Obtainium does it, but asks for another app. Read on 2026-12-31:

- Android lets an app update itself without a question under conditions the app can meet (`SPEC-auto-update.md`, *Facts*).
- Google Play: an app distributed there may not update itself by any other way than Play's
  (<https://support.google.com/googleplay/android-developer/answer/16559646?hl=en>), and `REQUEST_INSTALL_PACKAGES` needs a core purpose the app does not have
  (<https://support.google.com/googleplay/android-developer/answer/12085295?hl=en>).
- F-Droid: no download of executables without the user's explicit consent (<https://www.f-droid.org/en/docs/Inclusion_Policy/>).

## Options

- **The app updates itself, off until the owner of the phone turns it on, and a store's build leaves it out** (chosen).
- Only a hint that a new version is there: less code and no permission, but every update stays work.
- Nothing, Obtainium as before.

## Decision

- The updater of `SPEC-auto-update.md`, opt-in. It trusts the signing certificate, not GitHub: a file that another key signed is never handed to Android.
- The Gradle property `tiggidy.updates` (on unless it says `false`) decides at build time. It sets `BuildConfig.UPDATES` and adds the overlay manifest
  `app/src/updates/AndroidManifest.xml` with the two permissions and the receiver. Not a product flavour (*Claude's choice*): flavours rename every Gradle task that
  the scripts and CI call.
- The emulator's build is made without it, so that every pull request builds and starts the store's variant as well (*Claude's choice*).

## Consequences

- The APK from GitHub holds two more permissions. "Install unknown apps" is still the user's to give, on a page of Android's.
- Every published release reaches the phones with the switch on, usually within about a day, without anyone looking at it first. The draft is tried on the phone before it is published (ADR 0013);
  that try matters more now. A bad release is followed by the next number, which arrives the same way.
- The names of the asset (`tiggidy-taggidy-<number>.apk`) and the tag are read by installed apps and cannot change any more; `scripts/release.py` makes both.
  The same holds for the repository's owner and name: installed apps take a download only from `github.com/niklastshiang/tiggidy-taggidy`.
- Before the app goes into a store: build with `-Ptiggidy.updates=false`.
