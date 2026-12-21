# ADR 0007: Storage access through the media index

- Status: accepted; its claim that the write request can be sent from the background is superseded by ADR 0012 (2026-12-18, owner); see "Found on 2026-12-18" at the end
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

## Found on 2026-12-18 (Pixel 9 Pro XL, GrapheneOS build 2026121001, Android 17, release 6)

Correction of fact (2026-12-18): the Pixel 9 took an update that morning and restarted at 08:34 phone time (boot reason `reboot,ota`, read on the phone at 10:13). The block was first seen at 08:10 on GrapheneOS 2026121001; the visible write at 08:40 and every measurement of `spikes/write-grants` ran on 2026121601. So the block holds on both builds, and the way out is measured on the newer one.

The decision above stands as written; what it rests on does not hold on this phone. The first version of this
section (commit b8993e2) wrongly said "stock Android": GrapheneOS keeps the stock fingerprint
(`google/komodo/komodo:17/CP4A.261205.008.B2`) and display id, which was taken for stock; the phone runs GrapheneOS
(*seen*: `ro.build.version.incremental` 2026121001; `app.grapheneos.info`, `app.grapheneos.apps`,
`app.grapheneos.setupwizard`, `app.vanadium.browser` installed; the owner said so on 2026-12-18). Whether stock
Android behaves the same has not been measured anywhere. Marked as in the review of the day: *seen* on the phone, *code* read in the repository, *web* read on the day, *inference* ours.

- **The background grant does not hold** (*seen*, logcat 2026-12-18, CET). The log buffer holds 15 write requests of
  the app that day. Nine times the app was visible: `START ... (BAL_ALLOW_VISIBLE_WINDOW [realCaller])
  result code=0`, the song was written; exactly nine audio
  rows have a modification time of that day, each 1 to 2 s after one of those starts (06:37:44 to 08:10:26). For the start of 08:10:25 the log also shows the activity gone about 20 ms after its window
  appeared (*seen*: no dialog); for the other eight that is *inference* from the writes that followed. Six
  times the app was in the background (a job or the alignment service): `Background activity launch blocked!`,
  `(BAL_BLOCK) result code=102`, then ten `RecoverableSecurityException` lines a second apart, then `REFUSED`
  (06:44:11, 07:30:07, 07:30:21, 07:31:45, 08:10:42, 08:11:27). No song was written after the first refusal.
- **The right is there, the start is blocked** (*seen*). `READ_MEDIA_AUDIO`, `ACCESS_MEDIA_LOCATION` granted;
  `cmd appops get` says `MANAGE_MEDIA: allow` (`dumpsys package` shows `granted=false` for it; inference:
  that is how an app-op permission shows; the dialog was skipped at 08:10:25, see above). The blocked lines say:
  `balAllowedByPiCreator: BSP.NONE`, `callerStartMode: MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_SENDER_CAN_START`,
  `resultIfPiCreatorAllowsBal: BAL_ALLOW_PERSISTENT_SYSTEM_PROCESS` (the media provider would be allowed to start but
  does not lend that right), `realCallingUidHasVisibleActivity: false`, `realCallingUidProcState:
  TRANSIENT_BACKGROUND` (FOREGROUND_SERVICE at 08:11:27), `balAllowedByPiSender: BSP.ALLOW_BAL`,
  `resultIfPiSenderAllowsBal: BAL_BLOCK`, `realCallerStartMode: MODE_BACKGROUND_ACTIVITY_START_ALWAYS`. So the
  app's own opt-in (`ALLOW_ALWAYS`, `library/Library.kt` `sendOptions`) is given and counts for nothing: the
  app itself may not start an activity in the background.
- **A foreground service is no exception** (*code*, AOSP `BackgroundActivityStartController.java` and
  `BackgroundLaunchProcessController.java`, main branch, read 2026-12-18): for the sender the exceptions are a
  visible window, `START_ACTIVITIES_FROM_BACKGROUND`, `SYSTEM_ALERT_WINDOW` (only with `ALLOW_ALWAYS`), a binding
  by a visible app, an activity in a visible task and a grace period of seconds after an activity started or
  finished. (*Seen*: the blocked start at 08:11:27 came from a process in `FOREGROUND_SERVICE` state.) That
  public source is older than the phone's build (*seen*: the media provider module reports `versionName` 17,
  `versionCode` 37): it has no `ALLOW_IF_SENDER_CAN_START`, and its `MediaProvider`
  sets the creator mode `ALLOWED` (`createRequest`), so the media provider lent its right there.
- **The dialog condition of this ADR is right** (*web*, `PermissionActivity.java`, main branch, 2026-12-18:
  target SDK 33 or higher, `MANAGE_MEDIA`, the `READ_MEDIA_*` of the type, `ACCESS_MEDIA_LOCATION` for write). The
  documentation of `createWriteRequest` (`developer.android.com/reference/android/provider/MediaStore`,
  2026-12-18) names no exception for `MANAGE_MEDIA`, says the grant is "tied to the lifecycle of the Activity
  that requests them", and allows 2000 URIs per request for apps targeting Android 16 and higher.
- **The spike and today's finding are on the same phone** (`spikes/background-write/RESULTS.md` line 3: the owner's
  Pixel 9 Pro XL, GrapheneOS build 2026111801, 2026-11-28; this ADR's context names the same phone). Between the two
  lie the system build (2026111801 to 2026121001) and the program: the throwaway spike app sent with the older
  `MODE_BACKGROUND_ACTIVITY_START_ALLOWED` (`Spike.kt`), the app sends `ALLOW_ALWAYS`. Inference: a difference between
  phone models is ruled out. The sending mode is unlikely to be the cause, because the sender's own verdict in the
  blocked lines is `BAL_BLOCK` (the mode cannot give a right the app lacks); what is left is the system or media
  provider of the newer build, but that is not measured, and a mode that differs in some other way cannot be ruled out
  without a test.
- **The app's own mode worked in the background on the Pixel 6 two days earlier** (plan of release 7, library-30 to -32,
  *seen* 2026-12-16 in the evening: "Accept all" over four songs with the app swiped away went on by itself, no
  dialog; which GrapheneOS build the Pixel 6 ran was not recorded, and no log of that run was read for a blocked
  start). *Code:* that run sends the request the same way: `AcceptAllWorker` (`shell/owner/AcceptAll.kt`) runs the
  writes through a `MediaLibrary`/`MediaStoreFiles` like the job's, so `Library.kt` `requestWriteAccess` and its
  `ALLOW_ALWAYS` options are the same code. The process state is not the same kind of run: "Accept all" is expedited
  WorkManager work (`setExpedited`, `RUN_AS_NON_EXPEDITED_WORK_REQUEST`), the job is `LibraryWorker`, and the
  alignment service is a foreground service; none of them was read for its state at the moment of a request on the
  Pixel 6, and the expedited quota was not read. Inference: this speaks against the mode as the cause, as far as an
  "Accept all" run and a job run are alike (same sending code, a background process in both; not known: the same state).
  It speaks for the build, or for a difference of the process state, as the cause. The Pixel 6 is not shown to work
  today either (its build was not read, and its job ran twice on 2026-12-18 without a log line of the app). (Read later the same day, see "Read on the Pixel 6 on 2026-12-18" below: build 2026113001; only log lines were read, and no background write was run there.)
- **Not known:** whether stock Android does the same (not measured on that day; measured on the emulator on 2026-12-21, see the section of that name below); what changed in GrapheneOS between the two builds (and
  whether it follows with an update); the Pixel 6's build and which mode its media provider logs (not
  attached, not read yet); whether an Android release note says why (none found); whether a request made
  while the app is visible keeps its grant for a whole batch after the activity is left.

- **Read on the Pixel 6 on 2026-12-18 (*seen on the phone*, adb, read-only, 12:33 phone time):** GrapheneOS build 2026113001 (build date
  2026-11-30), running since 2026-12-15; the app (versionName 6, the build installed on 2026-12-17) holds `MANAGE_MEDIA`. Its logcat holds five
  `START ... create_write_request ... PermissionActivity ... from uid 10113 (com.android.providers.media.module) (realCallingUid=10324)
  (BAL_ALLOW_ALLOWLISTED_COMPONENT) result code=0` lines of 2026-12-17 11:20 to 11:22, and no blocked start of the media provider. So on 2026113001
  the media provider's start was allowed as an allowlisted component, while on 2026121001 and 2026121601 (Pixel 9) the log says
  `balAllowedByPiCreator BSP.NONE` and the start is blocked. The log does not say whether the app was in the background at those five moments, and no background write was run on the Pixel 6 that day (a phone step, still open). *Inference:* the change most likely lies in the system between those builds, not in the app and not in
  its sending mode (the spike already showed that the mode does not matter); but these are two different phones (Pixel 6 and Pixel 9 Pro XL), so a difference of the devices is not ruled out, and the update of the Pixel 6 will show it on one phone. This answers the "not known" about the Pixel 6's build above. Not read:
  whether the Pixel 6 meets the block when it takes the update (expected, not seen); the owner was asked on 2026-12-18 not to update it yet, so that the fix
  can be installed there first and the update then shows whether it holds (before and after on one phone).

The decision is open again and waits for the owner. The options and a recommendation are in
`tasks/plan-release-7.md`, "Found on 2026-12-18". Nothing in the decision is changed until he decides.

*Note of 2026-12-21: settled. The owner decided on 2026-12-18 ("prima, machen wir so", option A) and ADR 0012 records it (accepted): the write grants are taken while the app is visible. The two lines above are the state at the moment this section was written and are kept as the record.*

## Measured on the emulator on 2026-12-21 (stock Android 17, image 37.2)

*Seen on the emulator* (a subagent of Claude, the spike APK of 2026-12-18 unchanged; logs not kept in the repository):

- Image `system-images;android-37.2;google_apis;x86_64` revision 8, fingerprint
  `google/sdk_gphone64_x86_64/emu64xa:17/CE4A.260930.018/17096306:userdebug/dev-keys`, security patch 2026-11-05,
  `ro.build.version.sdk_full` 37.2 (as the Pixel 9 reports); media provider `com.google.android.providers.media.module`,
  versionName 17, versionCode 37.
- The spike app with the three read permissions and `MANAGE_MEDIA` (set over adb), 60 small WAVs indexed in Music/.
- **No request was blocked.** From the background: 9 of 9 from a job after Home (three each for `ALLOW_ALWAYS`, the
  deprecated `ALLOWED` and none), 3 of 3 from a foreground service of type `mediaProcessing`, 3 of 3 as expedited
  work. With the app visible or just left: 24 of 24, a batch of 30 files among them. No
  `Background activity launch blocked` line; every `create_write_request` start logged
  `BAL_ALLOW_PERSISTENT_SYSTEM_PROCESS`, in the background runs as `[onlyCaller]`.
- *Inference:* the block of 2026-12-18 is GrapheneOS's (builds 2026121001 and 2026121601), not Android 17's: on stock the
  media provider's own right to start is enough, as it was on GrapheneOS 2026113001
  (`BAL_ALLOW_ALLOWLISTED_COMPONENT`). GrapheneOS's code was not read.
- **Not measured:** a user build or a real stock phone (one userdebug emulator image); the screen off or the phone
  locked; a task swiped from Recents; how long a grant lasts; the real app; three runs per case only.

The decision of ADR 0012 (grants taken while the app is visible) is unchanged by this: a batch grant taken while the app is visible, and a job writing with it after Home, were seen on both systems (the spike app; the real app on GrapheneOS only).
