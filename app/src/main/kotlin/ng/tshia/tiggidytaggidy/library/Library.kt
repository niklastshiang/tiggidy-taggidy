package ng.tshia.tiggidytaggidy.library

import android.app.ActivityOptions
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.MediaStore
import android.util.Log
import java.io.Closeable
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.TrackGain

/**
 * What identifies a file's content at a moment: size, `DATE_MODIFIED` and `GENERATION_MODIFIED`.
 */
data class FileStamp(val size: Long, val dateModified: Long, val generationModified: Long)

/**
 * Where [MediaLibrary] keeps a song's [FileStamp] as its own write left it (SPEC-library, "The
 * app's own write does not queue the song again"); [SongQueue] keeps it on the song's queue row.
 * Null clears the kept stamp. It also says whether the owner left a song out since it was handed
 * over (SPEC-leave-out 4).
 */
fun interface WrittenStamps {
    fun keep(uri: Uri, stamp: FileStamp?)

    /** Whether [song] is left out now: then it is not written. */
    fun leftOut(song: Song): Boolean = false
}

/** A song opened read-only, with its [stamp] at that moment; [close] closes the descriptor. */
class OpenedSong(val song: Song, val descriptor: ParcelFileDescriptor, val stamp: FileStamp) :
    Closeable {
    override fun close() = descriptor.close()
}

/**
 * What `pipeline` wants written for [song]: [edit] changes the open read-write descriptor, [stamp]
 * is the one from reading, and [lrc] is the text of the `.lrc` file (null: none for this song).
 * [lyrics] are the lines the edit writes, checked after it (SPEC-library, library-15).
 */
class SongResult(
    val song: Song,
    val stamp: FileStamp,
    val edit: (ParcelFileDescriptor) -> Unit,
    val lrc: String? = null,
    /** The lines [edit] writes, which the file must hold when it is read again; null: unchecked. */
    val lyrics: List<TimedLine>? = null,
    /** The basic tags [edit] writes; null: unchecked. */
    val basic: BasicTags? = null,
    /** The picture [edit] writes as the chosen cover; null: unchecked. */
    val cover: ByteArray? = null,
    /** Whether [edit] sets or removes the "explicit" mark; null: unchecked. */
    val explicit: Boolean? = null,
    /** The lyrics [edit] puts in the place of the song's own; null: unchecked. */
    val replaced: ReplacedLyrics? = null,
    /** The tempo [edit] writes; null: unchecked. */
    val bpm: UInt? = null,
    /** The title and artist [edit] puts in the place of the song's own; null: unchecked. */
    val names: NewNames? = null,
    /** The genres [edit] writes as one value in place of the song's own; null: unchecked. */
    val genres: List<String>? = null,
    /** The moods [edit] writes as one value in place of the song's own; null: unchecked. */
    val moods: List<String>? = null,
    /**
     * Where each item of the write comes from (`lrclib`, `musicbrainz`, `cover_archive`,
     * `measured`, `heard`, `aligned`, `cleaning`), for the suggestion kept in its place in the
     * manual mode.
     */
    val sources: Map<SuggestionItem, String> = emptyMap(),
    /**
     * What the automatic write of a cover hands to the extras besides the picture, for the cover's
     * suggestion kept in the manual mode (SPEC-suggestions, "the bookkeeping of a cover"); null:
     * none.
     */
    val coverNotes: CoverNotes? = null,
    /**
     * Run in the very transaction that stores this write's undo step, once the check has passed:
     * what must be true if and only if the step is kept (the suggestions "Accept" consumes and the
     * noes it gives, SPEC-suggestions, "library-30"). A write whose step is not kept, put back at
     * the next start, runs nothing of it. Needs an undo store; null: nothing.
     */
    val alongsideStep: ((SQLiteDatabase) -> Unit)? = null,
    /**
     * The same for a write whose tags the core refused (a kind of file it does not write) and whose
     * `.lrc` was placed: run in the transaction of the `.lrc`'s step of its own. Not run when no
     * `.lrc` was placed. Needs an undo store; null: nothing.
     */
    val alongsideLrcOnly: ((SQLiteDatabase) -> Unit)? = null,
    /**
     * The run this write's undo step belongs to (SPEC-undo, 5), for a run that reserved its own
     * number ("Accept all", SPEC-suggestions 10); null: the one the counter stands at.
     */
    val run: Long? = null,
    /** The loudness [edit] writes (SPEC-more-tags 7); null: unchecked. */
    val trackGain: TrackGain? = null,
)

/**
 * The bookkeeping of a cover write: [replaced] names the release of a wrong cover that was
 * replaced, [standIn] the release of a cover that is not the song's album's, and [album] are the
 * album's other songs.
 */
data class CoverNotes(val replaced: String?, val standIn: String?, val album: List<Uri>)

/**
 * A title and an artist that come in the place of a song's own (SPEC-names 12); a null one is left
 * as it is.
 */
data class NewNames(val title: String?, val artist: String?)

/** What became of one song of a batch. */
enum class WriteResult {
    /** The edit ran. */
    WRITTEN,

    /** The file changed since it was read; nothing was written. */
    CHANGED,

    /** The file is gone; nothing was written. */
    GONE,

    /**
     * The app has no write grant for the file at the moment of the open (SPEC-write-grants 3): no
     * copy, row or undo step exists, the stamp is unchanged, and the song waits for the app to be
     * opened. Not an error of the song, and no reason to end a run.
     */
    REFUSED,

    /**
     * The edit threw, or the file read again after it was not what it should be and the copy made
     * before was written back over it (SPEC-library, "A copy before every write, a check after
     * it").
     */
    FAILED,

    /**
     * There is no room for the safety copy (the song's size and 50 MB free), or the song is being
     * taken back or written right now: nothing was written, the song is tried again in a later run.
     */
    NO_ROOM,

    /**
     * The core refused the edit (`TagsException.Unsupported`: a kind of file it does not write, or
     * a write that would lose a field, SPEC-tags): the file was not touched. The `.lrc` is still
     * written.
     */
    UNSUPPORTED,
}

/** What became of the `.lrc` file of one song. */
enum class LrcResult {
    /** A new file was created. */
    CREATED,

    /** The app's own file was overwritten. */
    UPDATED,

    /** A file the app did not create is in the way; it was left alone. */
    KEPT_FOREIGN,

    /** The `.lrc` work threw; the tags are not affected. */
    FAILED,
}

/**
 * The result of each song of a batch, by URI; [lrc] holds only the songs whose `.lrc` was attempted
 * (tags written and text given).
 */
data class WriteOutcome(
    val results: Map<Uri, WriteResult>,
    val lrc: Map<Uri, LrcResult> = emptyMap(),
    /**
     * The stamp each song has after the app's write, or after its copy went back over it: the app's
     * own doing, under which a failed write is remembered. Absent when the file was not touched or
     * the media index did not report the change in time.
     */
    val after: Map<Uri, FileStamp> = emptyMap(),
    /**
     * The songs whose write was not begun because a write or an undo of the song was going on
     * (their result is [WriteResult.NO_ROOM], as it always was, but for this reason only).
     */
    val claimRefused: Set<Uri> = emptySet(),
)

/** What the library offers `pipeline` for reading and writing files. */
interface Library {
    /** Opens [song] read-only; the caller closes the result. Throws when the song is gone. */
    fun openForReading(song: Song): OpenedSong

    /** Writes a batch with one write request; see [WriteResult]. */
    suspend fun write(batch: List<SongResult>): WriteOutcome
}

/** An existing `.lrc` row; [ownedByApp] tells whether this app created it. */
data class LrcFile(val uri: Uri, val ownedByApp: Boolean)

/** The thin boundary to the media store, so [MediaLibrary] runs without a device. */
interface MediaFiles {
    /** The current stamp of [uri], or null when the file is gone. */
    fun stamp(uri: Uri): FileStamp?

    /**
     * Whether the app may read the media index's audio rows at all. Without that, [stamp] answers
     * null for every song, which says nothing about the song.
     */
    fun canSee(): Boolean

    /**
     * Opens [uri] read-only. Throws [IOException] when it cannot be opened for now (never an
     * [IllegalStateException]: that is [MediaLibrary.openForReading]'s word for a gone song).
     */
    fun openRead(uri: Uri): ParcelFileDescriptor

    /**
     * Asks for write access to [uris] in one request. Only `GrantTaker` calls this from the app's
     * own work, and only while a window of the app is visible (SPEC-write-grants 1): the system
     * blocks the request's activity otherwise.
     */
    fun requestWriteAccess(uris: List<Uri>)

    /**
     * Whether the app holds the permission to manage media (SPEC-write-grants, "R4"). Without it a
     * write request makes the system show its own dialog, so [GrantTaker] sends one only at the
     * owner's tap. True by default, for a fake that does not say.
     */
    fun canManageMedia(): Boolean = true

    /**
     * The URIs among [uris] that the app may write to now, as the system says (SPEC-write-grants
     * 2). No table of the app's own: the answer is asked each time, and is a question, never a
     * promise (the open for writing can still fail).
     */
    fun hasWriteGrant(uris: List<Uri>): Set<Uri>

    /**
     * The URIs among [uris] whose row the media store still holds (a pending row counts), or null
     * when it cannot tell (no cursor, an error): then nothing may be taken for gone.
     */
    fun present(uris: List<Uri>): Set<Uri>? = null

    /**
     * Whether the file of [uri] is known to be gone: true only when the media store was asked,
     * answered, and holds no row of it, trashed and pending rows counted, on a volume that is
     * mounted. False in every other case, and by default: a missing stamp may be a trashed file, a
     * file that is not readable now, a failed query or a volume that is not there, and nothing may
     * be deleted on the word of a stamp that may be behind (SPEC-write-grants, "R7").
     */
    fun isGone(uri: Uri): Boolean = false

    /**
     * Opens [uri] `"rw"`, or returns null while write access is refused. Throws
     * [FileNotFoundException] when the file is gone (or cannot be opened for another reason).
     */
    fun openWrite(uri: Uri): ParcelFileDescriptor?

    /** The existing `.lrc` row at [placement] that the app can see, or null. */
    fun findLrc(placement: LrcPlacement): LrcFile?

    /**
     * Creates the `.lrc` at [placement] with [text] (UTF-8). Returns null, with nothing left
     * behind, when the media store renamed it because a file the app cannot see is in the way.
     */
    fun createLrc(placement: LrcPlacement, text: String): Uri?

    /** Replaces the text of the `.lrc` at [uri] with [text] (UTF-8). */
    fun updateLrc(uri: Uri, text: String)

    /** The text of the `.lrc` at [uri] (UTF-8), or null when it cannot be read. */
    fun readLrc(uri: Uri): String? = null

    /** Deletes the `.lrc` at [uri]. */
    fun deleteLrc(uri: Uri) = Unit
}

/**
 * [Library] on top of [MediaFiles]. A write asks [grants] for write access first, which sends a
 * request only while a window of the app is visible (SPEC-write-grants 4); the file is then opened
 * once: a song that has no grant at that moment is [WriteResult.REFUSED], before any copy or row
 * exists. After every successful write the file's new stamp goes to [stamps], so no caller can
 * forget it; [settle] waits for the media index to report the write (see [keepStampOfWrite]). Every
 * edit is made inside [guard]: a copy before it, a check after it (SPEC-library, library-15).
 */
class MediaLibrary(
    private val files: MediaFiles,
    private val stamps: WrittenStamps,
    private val guard: WriteGuard,
    private val settle: suspend (Long) -> Unit = { delay(it) },
    /** The owner's tap started this library's writes (SPEC-write-grants, "R4"). */
    atTheTap: Boolean = false,
    private val grants: GrantTaker = appGrantTaker(files, atTheTap),
) : Library {

    override fun openForReading(song: Song): OpenedSong {
        val stamp = checkNotNull(files.stamp(song.uri)) { "gone: ${song.uri}" }
        return OpenedSong(song, files.openRead(song.uri), stamp)
    }

    override suspend fun write(batch: List<SongResult>): WriteOutcome {
        if (batch.isEmpty()) return WriteOutcome(emptyMap())
        grants.take(batch.map { it.song.uri })
        val after = mutableMapOf<Uri, FileStamp>()
        val steps = mutableMapOf<Uri, Long>()
        val held = mutableSetOf<Uri>()
        val results = batch.associate { it.song.uri to writeOne(it, after, steps, held) }
        val lrc =
            batch
                // The core's refusal leaves the file alone; the `.lrc` is still written
                // (SPEC-tags).
                .filter {
                    results.getValue(it.song.uri) in
                        setOf(WriteResult.WRITTEN, WriteResult.UNSUPPORTED)
                }
                .mapNotNull { r -> r.lrc?.let { r.song.uri to placeLrc(r, it, steps) } }
                .toMap()
        return WriteOutcome(results, lrc, after, held)
    }

    /**
     * Writes the `.lrc` next to [song]. What that did to the file goes on the step of this write
     * ([steps]), or on a step of its own when the tags were not written (SPEC-undo, 1); the text
     * the app's own file had is read before it is replaced.
     */
    private fun placeLrc(result: SongResult, text: String, steps: Map<Uri, Long>): LrcResult {
        val song = result.song
        return try {
            val placement = lrcPlacement(song)
            val existing = files.findLrc(placement)
            val undo = guard.undo
            val step = steps[song.uri]
            // The step of an `.lrc` alone (the tags were not written) is a transaction with what
            // the caller wants true if and only if it is kept; one that goes with the tags' step
            // has had that already.
            val alongside = result.alongsideLrcOnly.takeIf { step == null }
            when {
                existing == null -> {
                    val created = files.createLrc(placement, text)
                    if (created != null) {
                        try {
                            undo?.recordLrc(
                                song.uri,
                                step,
                                LrcChange.CREATED,
                                null,
                                result.run,
                                alongside,
                                ChangeRecords.lrcItem(null, text),
                            )
                        } catch (e: RuntimeException) {
                            // Without its step (and what comes with it) the `.lrc` is not kept.
                            if (alongside != null) files.deleteLrc(created)
                            throw e
                        }
                        LrcResult.CREATED
                    } else {
                        LrcResult.KEPT_FOREIGN
                    }
                }
                existing.ownedByApp -> {
                    val before = if (undo != null) files.readLrc(existing.uri) else null
                    files.updateLrc(existing.uri, text)
                    // A text that could not be read cannot be given back: no change is kept.
                    if (before != null) {
                        try {
                            undo?.recordLrc(
                                song.uri,
                                step,
                                LrcChange.CHANGED,
                                before,
                                result.run,
                                alongside,
                                ChangeRecords.lrcItem(before, text),
                            )
                        } catch (e: RuntimeException) {
                            if (alongside != null) files.updateLrc(existing.uri, before)
                            throw e
                        }
                    }
                    LrcResult.UPDATED
                }
                else -> LrcResult.KEPT_FOREIGN
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, ".lrc of ${song.uri} failed: $e")
            LrcResult.FAILED
        }
    }

    private suspend fun writeOne(
        result: SongResult,
        after: MutableMap<Uri, FileStamp>,
        steps: MutableMap<Uri, Long>,
        held: MutableSet<Uri>,
    ): WriteResult {
        val uri = result.song.uri
        // A song being taken back or written right now is left alone, and tried again in a later
        // run, as when the room is short (SPEC-undo, 6; review of release 2, finding 4).
        if (!guard.claim(uri)) {
            Log.w(TAG, "$uri is being written or taken back, it is tried again later")
            held += uri
            return WriteResult.NO_ROOM
        }
        return try {
            // Left out while a run or "Accept all" held it: not touched any more.
            if (stamps.leftOut(result.song)) return WriteResult.CHANGED
            // An earlier write of the song that did not end is settled first, with the grant the
            // caller took: an edit over the damage it left would copy the damaged file as the
            // song's safety copy. Not settled (no grant): nothing is touched, the song waits.
            if (!guard.repairFirst(uri, files, settle)) {
                Log.w(TAG, "$uri has an unfinished write that cannot be settled now, not written")
                return WriteResult.REFUSED
            }
            // What waits for an older write's stamp is settled first when it can be; when it
            // cannot, the write goes on all the same (suggestions never stop a write).
            guard.settlePending(uri, files)
            writeClaimed(result, after, steps)
        } finally {
            guard.release(uri)
        }
    }

    private suspend fun writeClaimed(
        result: SongResult,
        after: MutableMap<Uri, FileStamp>,
        steps: MutableMap<Uri, Long>,
    ): WriteResult {
        val uri = result.song.uri
        val descriptor =
            try {
                files.openWrite(uri)
            } catch (e: FileNotFoundException) {
                // A song deleted meanwhile is gone, as when reading; a row that is still there
                // but cannot be opened is an error of this song.
                if (files.stamp(uri) == null) return WriteResult.GONE
                throw e
            } ?: return WriteResult.REFUSED // no grant at this moment: nothing was touched
        // Told apart from the result: a ticket kept for the follow must be ended even when closing
        // the descriptor throws (the write was good then: only its follow is left).
        var pending: WriteGuard.Ticket? = null
        val (written, touched) =
            try {
                descriptor.use {
                    val now = files.stamp(uri)
                    when {
                        now == null -> Guarded(WriteResult.GONE, touched = false)
                        now != result.stamp -> Guarded(WriteResult.CHANGED, touched = false)
                        else -> guarded(result, descriptor, now, steps)
                    }.also { pending = it.pending }
                }
            } catch (e: Throwable) {
                pending?.defer()
                throw e
            }
        // A restored file has a new stamp too, and it is the app's own doing, not a change. What
        // waits for the old stamp moves to the new one while the song is still held, and the
        // safety row of the write goes only after that: a death in between is settled at the next
        // start from the row (SPEC-suggestions, "Review of phase 2, races"). A copy that could not
        // be written back is not followed here ([touched] is false): the settling puts it back
        // and follows from the row's stamp to the final one.
        var followed = !touched
        try {
            if (touched) {
                val stamp = keepStampOfWrite(uri, result.stamp)
                if (stamp == null) {
                    // A file that is gone has nothing to follow. One that is still there but
                    // shows its old stamp is a media index that is late: the copy goes, a small
                    // row stays, and the next settling follows the stamp the file has by then.
                    followed = files.stamp(uri) == null
                } else {
                    after[uri] = stamp
                    steps[uri]?.let { guard.undo?.stampAfter(it, stamp) }
                    followed = guard.follow(uri, result.stamp, stamp)
                }
            }
        } finally {
            // Exactly one end for a kept ticket: completed, or reduced to the small row of a
            // pending
            // follow (a cancel, an exception, a follow that threw, a late index).
            if (followed) pending?.complete() else pending?.defer()
        }
        return written
    }

    /**
     * Keeps the stamp the write left, read after the descriptor is closed (the media index learns
     * of a write when the file is closed, so earlier the row still shows the old file). The row may
     * need a moment: while the stamp is still [before] it is read again, up to [STAMP_TRIES] times.
     * A stamp that never moves, or a file that is gone, keeps null, which clears an older stamp and
     * leaves the song behaving as before. A stamp read too early only differs from the final one,
     * which queues the song again: a false "changed", never a false "unchanged".
     */
    private suspend fun keepStampOfWrite(uri: Uri, before: FileStamp): FileStamp? {
        var after: FileStamp? = null
        for (attempt in 1..STAMP_TRIES) {
            val now = files.stamp(uri)
            if (now == null) break
            if (now != before) {
                after = now
                break
            }
            if (attempt < STAMP_TRIES) settle(STAMP_RETRY_MS)
        }
        stamps.keep(uri, after)
        return after
    }

    /** What became of a write, and whether the file was written to, if only to put it back. */
    private data class Guarded(
        val result: WriteResult,
        val touched: Boolean,
        /** A ticket whose row waits until the new stamp has been followed. */
        val pending: WriteGuard.Ticket? = null,
    )

    /**
     * The edit between the copy and the check. The row of the copy is written before the edit
     * starts and goes after the check passed; when the edit throws (a failure, or a cancel), or the
     * check does not pass, the copy is written back through the same descriptor. A refusal of the
     * core leaves the file alone, so there is nothing to write back; when an earlier part of the
     * edit is in the file already, the copy goes back and the write has failed.
     */
    private fun guarded(
        result: SongResult,
        descriptor: ParcelFileDescriptor,
        at: FileStamp,
        steps: MutableMap<Uri, Long>,
    ): Guarded {
        val ticket =
            guard.begin(result.song.uri, descriptor, at)
                ?: return Guarded(WriteResult.NO_ROOM, touched = false)
        return try {
            guardedBy(ticket, result, descriptor, steps)
        } catch (e: Throwable) {
            // Whatever ends the write here (an error that is not an exception, a failed restore):
            // the write no longer counts as going on, and row and copy stay for the next settling.
            ticket.abandon()
            throw e
        }
    }

    private fun guardedBy(
        ticket: WriteGuard.Ticket,
        result: SongResult,
        descriptor: ParcelFileDescriptor,
        steps: MutableMap<Uri, Long>,
    ): Guarded {
        val written =
            try {
                edit(result, descriptor)
            } catch (e: CancellationException) {
                // The file goes back; what waits for its stamp follows at the next settling.
                if (ticket.restore(descriptor, keepRow = true)) ticket.defer()
                throw e
            }
        // Before the check: a process that dies from here on leaves a row that knows this file.
        if (written == WriteResult.WRITTEN) ticket.edited(descriptor)
        return when {
            written == WriteResult.UNSUPPORTED && ticket.isUntouched(descriptor) -> {
                ticket.untouched()
                Guarded(written, touched = false)
            }
            written == WriteResult.WRITTEN &&
                guard.checks(
                    ticket,
                    descriptor,
                    result.lyrics,
                    result.basic,
                    result.cover,
                    result.explicit,
                    result.replaced,
                    result.bpm,
                    result.names,
                    result.genres,
                    result.moods,
                    result.trackGain,
                ) ->
                try {
                    ticket
                        .keepStep(
                            result.song.uri,
                            descriptor,
                            result.run,
                            result.alongsideStep,
                            result.cover,
                        )
                        ?.let {
                            steps[result.song.uri] = it
                        }
                    ticket.passed()
                    Guarded(written, touched = true, pending = ticket)
                } catch (e: IOException) {
                    // Without the step, no write (SPEC-undo, 2): the song is as it was and is
                    // tried again in a later run.
                    Log.w(TAG, "no undo step for ${result.song.uri}, the write is undone: $e")
                    // A copy that could not go back stays for the settling, which follows the
                    // stamp it ends at: not touched here, so no follow to a middle stamp.
                    val back = ticket.restore(descriptor, keepRow = true)
                    Guarded(WriteResult.NO_ROOM, touched = back, pending = ticket.takeIf { back })
                }
            else -> {
                val back = ticket.restore(descriptor, keepRow = true)
                Guarded(WriteResult.FAILED, touched = back, pending = ticket.takeIf { back })
            }
        }
    }

    private fun edit(result: SongResult, descriptor: ParcelFileDescriptor): WriteResult =
        try {
            result.edit(descriptor)
            WriteResult.WRITTEN
        } catch (e: CancellationException) {
            throw e
        } catch (e: TagsException.Unsupported) {
            Log.w(TAG, "edit of ${result.song.uri} refused: $e")
            WriteResult.UNSUPPORTED
        } catch (e: Exception) {
            Log.w(TAG, "edit of ${result.song.uri} failed: $e")
            WriteResult.FAILED
        }

    private companion object {
        const val TAG = "TiggidyLibrary"
        const val STAMP_TRIES = 4
        const val STAMP_RETRY_MS = 250L
    }
}

/** Other songs of a volume that the app must know before a missing row is believed. */
internal const val MIN_OTHERS_KNOWN = 5

/** The most songs asked for in the sample that must be held. */
internal const val SAMPLE_SIZE = 20

/** [n] songs of [songs] at the positions i * size / n, from the first part to the last part. */
internal fun spread(songs: List<Uri>, n: Int): List<Uri> =
    if (songs.size <= n) songs else List(n) { songs[it * songs.size / n] }

/** The songs of the queue of the shared database whose URI is on [volume]. */
private fun knownSongs(context: Context, volume: String): List<Uri> =
    SongQueue(QueueDatabase.shared(context.applicationContext))
        .all()
        .map { it.uri }
        .filter { it.pathSegments.firstOrNull() == volume }

/** The media store of the phone; a failed send of the write request is logged, not thrown. */
class MediaStoreFiles(
    private val context: Context,
    /** The songs the app knows on [volume] (the queue of the shared database by default). */
    private val known: (volume: String) -> List<Uri> = { knownSongs(context, it) },
) : MediaFiles {
    private val resolver = context.contentResolver

    override fun stamp(uri: Uri): FileStamp? =
        resolver
            .query(
                uri,
                arrayOf(
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    MediaStore.MediaColumns.GENERATION_MODIFIED,
                ),
                null,
                null,
                null,
            )
            ?.use {
                if (it.moveToFirst()) FileStamp(it.getLong(0), it.getLong(1), it.getLong(2))
                else null
            }

    override fun canSee(): Boolean =
        context.checkSelfPermission(Requirement.READ_MEDIA_AUDIO.permission) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Opens [uri] read-only. A provider that gives no descriptor is an [IOException]: the file may
     * only be unavailable for now. It is not the [IllegalStateException] of
     * [MediaLibrary.openForReading], which says that the song is gone, so that a caller telling a
     * gone song from one that cannot be read now (`GatedLibrary`) does not take the one for the
     * other.
     */
    override fun openRead(uri: Uri): ParcelFileDescriptor =
        resolver.openFileDescriptor(uri, "r") ?: throw IOException("cannot open: $uri")

    override fun hasWriteGrant(uris: List<Uri>): Set<Uri> {
        val pid = Process.myPid()
        val uid = Process.myUid()
        var failed = 0
        val granted =
            uris
                .filter {
                    try {
                        context.checkUriPermission(
                            it,
                            pid,
                            uid,
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        ) == PackageManager.PERMISSION_GRANTED
                    } catch (e: RuntimeException) {
                        // A question about a song that is gone is no reason to fail the others.
                        failed++
                        false
                    }
                }
                .toSet()
        if (failed > 0)
            Log.w("TiggidyLibrary", "the check of the write grant failed for $failed songs")
        return granted
    }

    override fun present(uris: List<Uri>): Set<Uri>? = presentUris(resolver, uris)

    override fun isGone(uri: Uri): Boolean {
        // The merged volume "external" is taken as mounted without asking; any other volume must be
        // among the names the system lists now (a row of a volume that is not there stays, as in
        // MediaIndex.dropGone, which looks at the rows of the listed volumes only).
        val volume = uri.pathSegments.firstOrNull() ?: return false
        if (
            volume != MediaStore.VOLUME_EXTERNAL &&
                volume !in MediaStore.getExternalVolumeNames(context)
        )
            return false
        val held = presentUris(resolver, listOf(uri), includeTrashed = true) ?: return false
        if (uri in held) return false
        // The guard of MediaIndex.dropGone (SPEC-write-grants, "The guard of isGone"): "gone" is
        // believed only when the app's own knowledge agrees with the media store. At least
        // MIN_OTHERS_KNOWN other songs of the volume must be known, and the store must hold every
        // one of a sample of them (trashed and pending rows count as held). A store that is only
        // partly filled, a failed query or a volume with few known songs is "cannot tell".
        val others =
            try {
                known(volume)
                    .filter { it != uri && it.pathSegments.firstOrNull() == volume }
                    .distinct()
            } catch (e: RuntimeException) {
                return false
            }
        if (others.size < MIN_OTHERS_KNOWN) return false
        val sample = spread(others, SAMPLE_SIZE)
        val heldSample = presentUris(resolver, sample, includeTrashed = true) ?: return false
        return sample.all { it in heldSample }
    }

    override fun canManageMedia(): Boolean = MediaStore.canManageMedia(context)

    override fun requestWriteAccess(uris: List<Uri>) {
        val request = MediaStore.createWriteRequest(resolver, uris)
        try {
            request.send(context, 0, null, null, null, null, sendOptions())
        } catch (e: android.app.PendingIntent.CanceledException) {
            Log.w("TiggidyLibrary", "send of the write request failed: $e")
        }
    }

    /** Lets the request's activity start from the background (minSdk 36, ADR 0008). */
    private fun sendOptions(): Bundle =
        ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS,
            )
            .toBundle()

    override fun openWrite(uri: Uri): ParcelFileDescriptor? =
        try {
            resolver.openFileDescriptor(uri, "rw")
        } catch (_: SecurityException) {
            null
        }

    override fun findLrc(placement: LrcPlacement): LrcFile? =
        resolver
            .query(
                MediaStore.Files.getContentUri(placement.volume),
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.OWNER_PACKAGE_NAME),
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                    "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                arrayOf(placement.displayName, placement.relativePath),
                null,
            )
            ?.use {
                if (it.moveToFirst()) {
                    LrcFile(
                        ContentUris.withAppendedId(
                            MediaStore.Files.getContentUri(placement.volume),
                            it.getLong(0),
                        ),
                        it.getString(1) == context.packageName,
                    )
                } else {
                    null
                }
            }

    override fun createLrc(placement: LrcPlacement, text: String): Uri? {
        val collection =
            if (placement.inDownloads) MediaStore.Downloads.getContentUri(placement.volume)
            else MediaStore.Files.getContentUri(placement.volume)
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, placement.displayName)
                put(MediaStore.MediaColumns.RELATIVE_PATH, placement.relativePath)
                put(MediaStore.MediaColumns.MIME_TYPE, LRC_MIME_TYPE)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val uri = resolver.insert(collection, values) ?: return null
        try {
            if (displayNameOf(uri) != placement.displayName) {
                resolver.delete(uri, null, null)
                return null
            }
            resolver.writeText(uri, text)
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    override fun updateLrc(uri: Uri, text: String) = resolver.writeText(uri, text)

    override fun deleteLrc(uri: Uri) {
        resolver.delete(uri, null, null)
    }

    override fun readLrc(uri: Uri): String? =
        try {
            resolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        } catch (e: IOException) {
            Log.w("TiggidyLibrary", "the .lrc $uri cannot be read: $e")
            null
        }

    private fun displayNameOf(uri: Uri): String? =
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
}

private const val LRC_MIME_TYPE = "application/lrc"

/** Writes [text] as UTF-8 over whatever [uri] holds ("wt" truncates). */
private fun ContentResolver.writeText(uri: Uri, text: String) {
    val stream = checkNotNull(openOutputStream(uri, "wt")) { "cannot open: $uri" }
    stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
}

/** Reads byte 0 and writes it back at offset 0 (the spike's test edit); does nothing if empty. */
fun rewriteFirstByte(descriptor: ParcelFileDescriptor) {
    val byte = ByteBuffer.allocate(1)
    // The channels are not closed here: closing one would close the descriptor under the caller.
    FileInputStream(descriptor.fileDescriptor).channel.read(byte, 0)
    byte.flip()
    if (!byte.hasRemaining()) return
    FileOutputStream(descriptor.fileDescriptor).channel.write(byte, 0)
}
