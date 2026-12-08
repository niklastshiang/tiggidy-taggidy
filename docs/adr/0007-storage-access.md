# ADR 0007: Storage access through the media index

- Status: accepted
- Date: 2026-11-28
- Decided by: owner

## Context

The app must notice new songs that other apps download into `Music/` or `Download/`, read them,
rewrite their tags in place, and put a `.lrc` file next to each, in the background and with as
few dialogs as possible. The owner's phone runs GrapheneOS (Pixel 9 Pro XL), so its permission
model has to be taken into account as well as Android 17's.

Read on 2026-11-28 (the two points marked * checked a second time at the primary source):

- With `READ_MEDIA_AUDIO`, `MediaStore.Audio.Media` lists audio files wherever they lie, `Download/`
  included: the AOSP MediaProvider filters audio by media type, not by directory. No document says
  so explicitly.
- Through the media index, non-media files may be created only in `Download/` and `Documents/`,
  except playlist and subtitle types, which are also allowed in `Music/`. `application/lrc` is a
  subtitle type in AOSP's `MimeUtils`*. So a `.lrc` file can be created in `Music/<album>/` with
  that MIME type set explicitly, and in `Download/` with any type.
- The Storage Access Framework's folder picker cannot grant the root of `Download/` since Android 11.
- `MANAGE_MEDIA` ("Media management apps", granted once in Settings through
  `ACTION_REQUEST_MANAGE_MEDIA`) lets `MediaStore.createWriteRequest` pass without a confirmation.
  In AOSP's `PermissionActivity`, the dialog is skipped for an app targeting 33 or higher when it
  holds `READ_MEDIA_AUDIO` (for audio), `MANAGE_MEDIA` and, for write requests,
  `ACCESS_MEDIA_LOCATION`. The request still launches `PermissionActivity` through a
  `PendingIntent`, which then approves by itself. Whether that launch is allowed from a background
  job is **not confirmed**; Android 17 tightens background activity launches through
  `IntentSender`.
- "All files access" (`MANAGE_EXTERNAL_STORAGE`) would allow direct reads and writes everywhere in
  shared storage with one toggle; Google Play restricts it by policy, a sideloaded app may ask for
  it.
- GrapheneOS: Storage Scopes, which can only be turned on for an app without a storage
  permission, shows the app only its own files*; it does not fit an app that works on other apps'
  downloads. `MANAGE_MEDIA` is available. The Network permission is on by default; when it is off,
  network access fails and jobs that need the network do not run.

## Options

- **A: All files access** (recommended by Claude): one toggle; direct file I/O for tags and `.lrc`
  everywhere, also from the background. Broad: the app could read all shared files.
- **B: the media index with `MANAGE_MEDIA`**: `READ_MEDIA_AUDIO`, `ACCESS_MEDIA_LOCATION` and
  `MANAGE_MEDIA`, each granted once; tags written after `createWriteRequest`; `.lrc` files created
  through the media index. Narrower access, more code, and the background case is unproven.

## Decision

"Eher B, ich will die sichere Variante": option B. The app asks for `READ_MEDIA_AUDIO`,
`ACCESS_MEDIA_LOCATION` and `MANAGE_MEDIA`, not for All files access.

## Consequences

- Manifest: `READ_MEDIA_AUDIO`, `ACCESS_MEDIA_LOCATION`, `MANAGE_MEDIA`; never
  `MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE` or `WRITE_EXTERNAL_STORAGE`.
- The setup screen walks the user through the three grants once, and shows which are missing.
- Tags are written by opening the song through its media-index URI after a `createWriteRequest`
  for the batch; Rust receives the file descriptor (ADR 0002).
- `.lrc` files are created through the media index: in `Music/…` with MIME type `application/lrc`,
  in `Download/…` as a download. The app owns the `.lrc` files it creates and can update them.
- **First spike of the `library` module, on the owner's phone (GrapheneOS):** does
  `createWriteRequest` pass without a dialog when started from a background job, and may that job
  start a foreground service of type `mediaProcessing`? If the background write is blocked, the
  fallback is: finish the analysis in the background, then post one notification ("n songs ready")
  whose tap opens the app and writes the batch. A notification tap is an allowed start, and with
  `MANAGE_MEDIA` no further dialog follows. The spec records which case holds.
- How fast the media scanner indexes files that another app drops into `Download/`, and whether a
  content-URI trigger fires for them, is checked in the same spike.
- **Spike result (2026-11-28, `spikes/background-write/RESULTS.md`):** on the owner's phone
  (GrapheneOS build 2026111801, Android 17) `createWriteRequest` passes from a background job with
  no visible dialog, and the song can then be opened `"rw"`. The background write holds; the
  notification-tap fallback is dropped. `.lrc` creation works in both folders, the content-URI
  trigger fires for a browser download, and audio in `Download/` is in `MediaStore.Audio.Media`.
- **Also from the spike:** the job may not start a `mediaProcessing` foreground service (all three
  variants refused), so long work runs inside the job in pieces under JobScheduler's 10-minute
  limit. (Amended: with battery optimisation off the start is allowed, `spikes/fgs-speed`; alignment
  runs in that service, SPEC-pipeline decision 1.) A job waiting for the "charging" constraint did not start on its own on a mains charger,
  so the job does not use it; it reads the plug state itself and runs on the trigger and at an
  interval the user sets (owner, 2026-11-29; SPEC-library, "Noticing new songs").
- **Added 2026-11-29 (owner, `spikes/job-start/RESULTS.md`):** the manifest also declares
  `INTERNET`. Without it no job with a network constraint starts; on GrapheneOS it is the Network
  permission, which the setup screen checks as a fifth requirement.
- On GrapheneOS the README and the setup screen say that the Network permission must stay on and
  that Storage Scopes does not work with this app.

## Sources

All read on 2026-11-28.

- Android, media in shared storage: <https://developer.android.com/training/data-storage/shared/media>
- Android, documents and other files (SAF restrictions):
  <https://developer.android.com/training/data-storage/shared/documents-files>
- Android, manage all files: <https://developer.android.com/training/data-storage/manage-all-files>
- Android 17 behaviour changes: <https://developer.android.com/about/versions/17/behavior-changes-all>,
  <https://developer.android.com/about/versions/17/behavior-changes-17>
- AOSP MediaProvider (main branch): `MediaProvider.java`, `PermissionActivity.java`,
  `util/PermissionUtils.java`, `util/MimeUtils.java`*:
  <https://android.googlesource.com/platform/packages/providers/MediaProvider/+/refs/heads/main/src/com/android/providers/media/>
- GrapheneOS usage guide, storage access*: <https://grapheneos.org/usage#storage-access>
- GrapheneOS features and FAQ: <https://grapheneos.org/features>, <https://grapheneos.org/faq>
