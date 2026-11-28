# Spec: library — V1

Status: approved by the owner on 2026-11-28.

Module `library` from `CAPABILITY-MAP.md`. Kotlin, in `app/`. Depends on no other module; `pipeline`
uses it.

## Objective

`library` is the app's only contact with the phone's shared storage. It notices songs that other
apps put into `Music/` or `Download/`, opens them for reading, and writes the results back: tags
into the song itself, and a `.lrc` file next to it. It also owns the one-time setup of the
permissions and the background job that runs the work.

The user is the owner, on a Pixel 9 Pro XL with GrapheneOS; other users on Android 13 or newer
come later. Success means: after the setup, a song the owner downloads is picked up and written
back without the owner doing anything, or, if Android forbids that from the background, with a
single tap on one notification per batch (ADR 0007).

### What it provides to `pipeline`

```kotlin
interface Library {
    /** Audio files added since the last call that are finished, supported and in scope. */
    suspend fun newSongs(): List<Song>

    /** A read-only file descriptor for Rust (ADR 0002); the caller closes it. */
    fun openForReading(song: Song): ParcelFileDescriptor

    /** Writes tags and `.lrc` files for a batch; see "Writing" below. */
    suspend fun write(batch: List<SongResult>): WriteOutcome
}

data class Song(val uri: Uri, val relativePath: String, val displayName: String,
                val mimeType: String, val durationMs: Long, val generationAdded: Long)
```

`SongResult` carries, per song, the tag changes (as a function that edits an open read-write file
descriptor, done in Rust by `tags`) and the `.lrc` text. `WriteOutcome` lists each song as written,
skipped (changed or gone since it was read) or waiting for the user's tap.

### Scope rules (tested)

- **In scope:** audio rows of the media index whose `RELATIVE_PATH` starts with `Music/` or
  `Download/`, on any external volume, with one of the MIME types `audio/mpeg`, `audio/flac`,
  `audio/ogg`, `audio/opus`, `audio/mp4`, `audio/x-m4a`, `audio/aac`.
- **Never touched:** anything outside those folders; rows with `IS_PENDING = 1` (another app is
  still writing them); files the app did not open through the media index.
- **New** means a `GENERATION_ADDED` above the generation stored after the last run, per volume
  (`MediaStore.getGeneration`).
- **The existing library once, then only new songs** (owner, 2026-11-28): on the first run after
  the setup, every in-scope song already on the phone is queued as the backlog. From then on only
  new songs are queued. New songs go before the backlog. At minutes per song the backlog takes
  several runs, within the 6-hour-in-24 limit of the foreground service; its progress survives
  restarts.

### Noticing new songs

- A WorkManager job with a content-URI trigger on `MediaStore.Audio.Media.EXTERNAL_CONTENT_URI`
  (descendants included), constraints "charging" and "unmetered network". Each run re-registers the
  trigger, queries rows above the stored generation, hands them to `pipeline`, and stores the new
  generation only after `pipeline` has taken them.
- Long work (alignment takes minutes per song) runs in a foreground service of type
  `mediaProcessing`, with a notification that shows progress. The 6-hour-in-24 limit is respected:
  on `onTimeout` the service stops cleanly, and unfinished songs stay queued.

### Writing

- **Tags:** one `MediaStore.createWriteRequest` per batch, then each song is opened `"rw"` through
  its URI and edited in place. Before writing, the song's size and `DATE_MODIFIED` are compared with
  what was read; if they differ, the song is skipped and re-queued.
- **`.lrc`:** created through the media index next to the song, same base name. In `Music/…` with
  MIME type `application/lrc`; in `Download/…` as a download (`MediaStore.Downloads`). An existing
  `.lrc` that the app did not create is never overwritten; one it created may be updated.
- **Background or tap:** if the spike (`library-1`) shows that the write request passes from the
  background without a dialog, writing happens in the background. Otherwise the analysis finishes in
  the background and one notification ("n songs ready") opens the app on tap, which writes the
  batch. The code supports both and picks by a tested rule, not by trial at run time.

### Setup

A setup screen (drawn by `app-shell`, state from `library`) shows each requirement and whether it
is met, with a button that opens the right system page:

1. `READ_MEDIA_AUDIO` (runtime dialog)
2. `ACCESS_MEDIA_LOCATION` (runtime dialog)
3. `MANAGE_MEDIA` (Settings → Media management apps, `ACTION_REQUEST_MANAGE_MEDIA`)
4. `POST_NOTIFICATIONS` (runtime dialog; required, owner 2026-11-28: progress, the "ready"
   notification and the "permission missing" notice depend on it)
5. On GrapheneOS: a hint that the Network permission must stay on and that Storage Scopes does not
   work with this app.

The app re-checks the state on every start and every job run; a missing permission pauses the
job and shows a notification instead of failing silently.

## Tech Stack

Kotlin, Jetpack Compose (setup screen only), AndroidX WorkManager (version decided when added; ask
first), MediaStore. Versions as in ADR 0003.

## Commands

```sh
scripts/check.sh fast        # after every change
scripts/check.sh task        # before every commit (also the hook)
scripts/run.sh               # build, install on the phone, start
```

## Project Structure

```
app/src/main/kotlin/ng/tshia/tiggidytaggidy/library/   Library, scope rules, generation store,
                                                         worker, foreground service, writer
app/src/test/kotlin/ng/tshia/tiggidytaggidy/library/   JVM tests (JUnit 4, Robolectric)
spikes/background-write/                                library-1: the spike app code and RESULTS.md
```

## Code Style

ktfmt (Kotlin style) as enforced by Spotless. Decisions live in plain functions that take values
and return values; Android calls stay in thin adapters around them.

```kotlin
/** Whether a media-index row belongs to the songs the app may touch (SPEC-library, scope rules). */
fun inScope(relativePath: String, mimeType: String, isPending: Boolean): Boolean =
    !isPending &&
        (relativePath.startsWith("Music/") || relativePath.startsWith("Download/")) &&
        mimeType.lowercase() in SUPPORTED_MIME_TYPES
```

## Testing Strategy

- **JVM tests (JUnit 4, Robolectric)** for the scope rules, the generation store, the choice
  between background write and tap, the skip rule for changed files, the `.lrc` placement (path and
  MIME type per folder), the permission state, and the worker's flow with a fake `Library`
  dependency. Robolectric's MediaStore and ContentResolver shadows cover the adapters where they
  can.
- **Coverage:** at least 95 % of lines for the Kotlin code (CONSTRAINTS.md). The device-only part
  (what MediaProvider and GrapheneOS actually allow) sits in thin adapters; if Robolectric cannot
  run them, they are listed in CONSTRAINTS.md with that reason, and covered by the spike and the
  manual check below.
- **On the owner's phone:** the spike `library-1` and, at the end, a manual check script in the
  plan (download a song into `Download/` and one into `Music/…`, wait while charging on Wi-Fi, see
  tags and `.lrc` written).

## Boundaries

- **Always:** touch only in-scope songs; open files through the media index; re-check permissions
  before each run; keep unfinished songs queued; write tests first.
- **Ask first:** adding WorkManager or any other dependency; any new permission; changing the scope
  folders or MIME types; changing the fallback from background write to tap.
- **Never:** `MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (ADR 0007);
  file paths instead of URIs; overwriting a `.lrc` the app did not create; deleting or moving a song.

## Success Criteria

1. On the owner's phone (GrapheneOS), after the setup, an MP3 downloaded into `Download/` and a FLAC
   copied into `Music/<folder>/` are both picked up within 15 minutes while the phone charges on
   Wi-Fi. Work starts as soon as both conditions hold, at any time of day (owner, 2026-11-28),
   and pauses when the phone is unplugged.
2. For both, a test edit (a tag set by the spike, later by `pipeline`) is written into the file and
   a `.lrc` appears next to it, with no dialog beyond the one-time setup, or with exactly one tap on
   one notification per batch if the background write is blocked.
3. A song that another app is still writing (`IS_PENDING`) is not touched until it is finished.
4. Songs outside `Music/` and `Download/`, and files of other types, are never opened.
5. A song changed between reading and writing is skipped and picked up again later.
6. After the setup, the songs already in `Music/` and `Download/` are queued once as the backlog,
   new songs go first, and the backlog's progress survives a restart of the phone.
7. With a permission revoked, the job pauses and a notification says which one is missing.
8. `scripts/check.sh task` is green, with Kotlin line coverage at least 95 %.

## Out of Scope (Deferred)

- Other folders than `Music/` and `Download/` (e.g. `Podcasts/`, `Audiobooks/`): later, if asked.
- Undo of written tags, or a backup of the original file before writing: later; Metadator's
  backup-before-write idea is noted in the evaluation.
- A time window (e.g. only at night) as a setting: later, if the owner wants it.
- SD cards and USB storage beyond what "any external volume" covers without extra code: untested.

## Open Questions

1. ~~Existing songs~~: decided, the existing library once, then only new songs.
2. ~~Delay~~: decided, as soon as the phone charges on Wi-Fi, at any time of day.
3. ~~Notification permission~~: decided, required.
4. **Spike result:** only known after `library-1`, which comes first in the plan: does the write
   request pass from the background, and may the job start the `mediaProcessing` service?
