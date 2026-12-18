# ADR 0012: Write grants are taken while the app is visible

- Status: accepted (owner, 2026-12-18: "prima, machen wir so", to the proposal of option A below, including that a new download waits until the app was opened once)
- Date: 2026-12-18
- Decided by: owner
- Amends: ADR 0007 (its choice of the media index with `MANAGE_MEDIA` stays; only its claim that the write request can be sent from a background job is replaced)

## Context

ADR 0007 chose option B, the media index with `READ_MEDIA_AUDIO`, `ACCESS_MEDIA_LOCATION` and `MANAGE_MEDIA`, "the safe variant" (owner: "Eher B, ich will die sichere Variante"),
and wrote that the background case was unproven. The first spike (2026-11-28, GrapheneOS 2026111801) showed a request from a job passing. On 2026-12-18 the owner said
"mir kommt es so vor, als kommt die App nicht weiter" and "warum es die ganzen Lieder von mir nicht eingereiht hat"; the log of his Pixel 9 Pro XL (GrapheneOS 2026121001, Android 17)
shows the cause: from the background the system blocks the request's activity (`Background activity launch blocked`, `BAL_BLOCK result code=102`), the app waits ten seconds per song
and ends the run (ADR 0007, "Found on 2026-12-18").

Seen on the Pixel 6 on 2026-12-18 (adb, read-only): on GrapheneOS 2026113001 the media provider's start was still allowed as an allowlisted component (`BAL_ALLOW_ALLOWLISTED_COMPONENT`, five starts on 2026-12-17); the block comes with a later build (ADR 0007, "Found on 2026-12-18"), so the Pixel 6 will most likely meet it when it is updated (two different phones: a difference of the devices is not ruled out; the log does not say whether the app was in the background at those starts, and no background write was run there that day; the update will show it on one phone).

Correction of fact (2026-12-18): the Pixel 9 took an update that morning and restarted at 08:34 phone time (boot reason `reboot,ota`, read on the phone at 10:13). The block was first seen at 08:10 on GrapheneOS 2026121001; the visible write at 08:40 and every measurement of `spikes/write-grants` ran on 2026121601. So the block holds on both builds, and the way out is measured on the newer one.

The second spike (`spikes/write-grants/RESULTS.md`, 2026-12-18, same phone, files of its own, 3 or more runs each) measured:
- A request from a job, a foreground service of type `mediaProcessing`, expedited work, within 3 s after leaving the app, and after a swipe is blocked in every case, with
  `ALLOW_ALWAYS`, the deprecated `ALLOWED` and no option alike. A job of the same process passes while the app's activity is visible (`BAL_ALLOW_VISIBLE_WINDOW [realCaller]`).
- With a visible window one request for 5, 50 or 300 files is silent (`MANAGE_MEDIA`) and returns `RESULT_OK` in 136 ms, 257 to 751 ms and 1466 ms.
- The grant outlives the window: writes worked at once after Home, after the task was swiped away and the process died, after a kill and a restart by a job, a second time to the
  same file, and 19 minutes later with the screen off and the keyguard showing.
- Not measured: hours, a restart of the phone, another app changing the file, a rescan, stock Android, the 2000-URI limit, real songs.

## Options

- **A: take the grants while the app is visible (chosen).** On every start or return the app requests write access for all in-scope songs without a grant, in batches; background work
  writes only to songs with a grant and sets the others aside until the app is opened. Cost: a song downloaded while the app is closed waits for one opening of the app (a notification says so,
  once a day at most); the grant's life beyond 19 minutes is unmeasured, and a restart may end it (then the same opening takes it again); the media provider's window flashes over the app
  for under a second per batch. Narrow access stays (ADR 0007's choice).
- **B: `SYSTEM_ALERT_WINDOW` ("display over other apps").** The AOSP source read on 2026-12-18 (ADR 0007) lists it as an exception of the sender when the mode is `ALLOW_ALWAYS`, which the app
  already sends. Not tested. It would let the background send the request without an opening of the app. Cost: a wide permission, one more setup step, and on GrapheneOS an overlay
  permission the owner has to switch on; needs the owner's decision (CLAUDE.md, "Ask first").
- **C: `MANAGE_EXTERNAL_STORAGE` ("all files access").** ADR 0007's option A: direct writes from the background, no request at all. Cost: the app may read every shared file; the owner
  chose against it on 2026-11-28; a sideloaded app may ask for it.
- **D: keep as it is.** Every background write is refused on this phone. The app does nothing for the owner's new songs. Not acceptable.

## Decision

Option A, as specified in `SPEC-write-grants.md`: the taker is the only code that sends a request; it runs only with a visible window; background code checks the grant with
`Context.checkUriPermission` and never requests; a song without a grant waits, is not looked up, aligned or counted as failed, and does not end the run; the owner is told on the status
card and by one notification. ADR 0007 keeps its decision B; its sentence "the request still launches `PermissionActivity` through a `PendingIntent`, which then approves by itself. Whether
that launch is allowed from a background job is not confirmed" is answered: it is not allowed from the background, and is allowed with a window. ADR 0008's reason for `minSdk` 36
(`ALLOW_ALWAYS` for a background request) no longer holds for this use; the minimum stays (the owner's phones, one write path) unless the owner says otherwise.

## Consequences

- New: `GrantTaker`, `MediaFiles.hasWriteGrant`, a queue state `WAITING_FOR_GRANT` (one more value of the text column `songs.state`: no version step, the database stays at 17), the sink result `WAITS`, a notification, two lines on the status card; the retry
  loop of ten seconds goes. Tests: the callers test reads the sources for requests.
- The promise "without being asked" becomes "without being asked, once the app was opened since the download". The intent document and SPEC-library are edited when the owner confirms.
- If a grant does not survive a restart, the owner opens the app once after every restart; the status card and the notification say so.
- If B or C is wanted later, the taker and the waiting state stay as the fall-back where the permission is not given.
- The spike's app and files were removed from the phone; nothing of it is in the product.

## Sources (all read on 2026-12-18)

- `spikes/write-grants/RESULTS.md` (this repository): the measurements above, logcat lines of `ActivityTaskManager` and `MediaProvider`.
- Android reference, `MediaStore.createWriteRequest` (https://developer.android.com/reference/android/provider/MediaStore, fetched 2026-12-18; the lines below are as the fetch tool returned them):
  "if your app targets `Build.VERSION_CODES.BAKLAVA` and above, you can send a maximum of 2000 uris in each request"; "Permissions granted through this mechanism are tied to the lifecycle
  of the `Activity` that requests them" (the measurement above shows it does not end within 19 minutes on this build); the page names `JobInfo.Builder.setClipData` and `Context.startService`
  with a `ClipData` as the documented way to keep access for background work (not tried).
- AOSP `BackgroundActivityStartController.java` and `BackgroundLaunchProcessController.java`, main branch, as read for ADR 0007 on 2026-12-18 (the exceptions list for `SYSTEM_ALERT_WINDOW`; that
  source is older than the phone's build and has not the `ALLOW_IF_SENDER_CAN_START` mode the logs show).
- AOSP `PermissionActivity.java`, main branch, as read for ADR 0007 on 2026-12-18 (the conditions under which the dialog is skipped).
- ADR 0007, "Found on 2026-12-18"; ADR 0008; `spikes/background-write/RESULTS.md` (2026-11-28).
