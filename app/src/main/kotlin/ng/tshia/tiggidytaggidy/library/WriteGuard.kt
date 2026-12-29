package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.storage.StorageManager
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ng.tshia.tiggidytaggidy.core.AudioException
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Completeness
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.core.audioCompleteness
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.core.readCover
import ng.tshia.tiggidytaggidy.core.readSongDetails
import ng.tshia.tiggidytaggidy.cover.BeforeCovers
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.pipeline.settledFollow

/**
 * The writes of this process that have begun and not ended, by the id of their row, and the songs
 * being taken back (from the start of the undo to its end: SPEC-undo, 6).
 */
class ActiveWrites {
    private val uris = ConcurrentHashMap<Long, Uri>()
    private val undoing = ConcurrentHashMap.newKeySet<Uri>()
    private val claimed = ConcurrentHashMap.newKeySet<Uri>()

    internal fun add(id: Long, uri: Uri) {
        uris[id] = uri
    }

    internal fun remove(id: Long) {
        uris.remove(id)
    }

    internal fun has(id: Long) = uris.containsKey(id)

    /** Whether any write or undo of this process has begun and not ended, or a song is held. */
    internal fun anyGoingOn() = uris.isNotEmpty() || undoing.isNotEmpty() || claimed.isNotEmpty()

    internal fun hasUri(uri: Uri) = uris.containsValue(uri) || uri in undoing || uri in claimed

    /** Whether a write of [uri] has its row, or the song is being taken back. */
    internal fun hasBegun(uri: Uri) = uris.containsValue(uri) || uri in undoing

    /**
     * A write of [uri] comes, unless another one or an undo of it is going on: false then. The song
     * is held until [releaseWrite], which is after the media index shows the write: whoever comes
     * next then compares its stamp with the file as it is.
     */
    internal fun claimWrite(uri: Uri): Boolean =
        synchronized(this) {
            if (hasUri(uri)) false else claimed.add(uri)
        }

    /** The write of [uri] is over, and its stamp is known. */
    internal fun releaseWrite(uri: Uri) {
        claimed.remove(uri)
    }

    /**
     * An undo of [uri] begins, unless a write or another undo of it is going on: false then. Under
     * this object's monitor, which [WriteGuard.begin] holds while it registers a write, so that two
     * writes of one song, or a write and an undo, never both begin.
     */
    internal fun claimUndo(uri: Uri): Boolean =
        synchronized(this) {
            if (hasUri(uri)) false else undoing.add(uri)
        }

    /**
     * Runs [block] while no write or undo of [uri] can begin, and returns true; false, without
     * running it, when one is going on. Never waits.
     */
    internal fun whileIdle(uri: Uri, block: () -> Unit): Boolean {
        if (!claimWrite(uri)) return false
        try {
            block()
        } finally {
            releaseWrite(uri)
        }
        return true
    }

    /** The undo of [uri] is over. */
    internal fun releaseUndo(uri: Uri) {
        undoing.remove(uri)
    }

    internal companion object {
        /** What every guard of the process shares: the job and the service write in one process. */
        val PROCESS = ActiveWrites()
    }
}

/**
 * The copy before every write and the check after it (SPEC-library, "A copy before every write, a
 * check after it"). In order: the room is checked, the song is copied into the safety folder, a row
 * says which copy belongs to which song, the edit is made, the file is read again and compared. The
 * row is written before the edit starts, so a process that dies in between leaves what
 * [restoreInterrupted] needs. When the check passed the copy is not needed any more, but what is
 * remembered of the song must still follow its new stamp: the row and the copy go after that
 * ([Ticket.complete]); when it cannot be done now, the copy goes at once and a small row of state
 * [SafetyRows.FOLLOWING] stays for the next settling ([Ticket.defer], [settlePending]).
 *
 * [inspect] reads a song through a descriptor (the core's `read_song_details` in the app).
 */
class WriteGuard(
    private val copies: SafetyCopies,
    private val rows: SafetyRows,
    private val inspect: (ParcelFileDescriptor) -> SongDetails,
    private val storageShort: StorageShort? = null,
    private val active: ActiveWrites = ActiveWrites.PROCESS,
    /** Where a write's step goes (SPEC-undo); null only in tests of the guard alone. */
    internal val undo: UndoStore? = null,
    /**
     * Whether the song behind a descriptor decodes to its end (the core's `audio_completeness`).
     */
    private val judge: (ParcelFileDescriptor) -> Completeness = ::completenessWithCore,
    /** The chosen cover of the song behind a descriptor (the core's `read_cover`). */
    private val readCover: (ParcelFileDescriptor) -> ByteArray? = ::coverWithCore,
    /**
     * The SHA-256 of the file behind a descriptor, hex; throws [IOException] when it cannot be
     * read.
     */
    private val checksum: (ParcelFileDescriptor) -> String = { sha256(channelOf(it)) },
    /**
     * Told of a write that did not end and is settled now: its row and the stamp the file has by
     * it, so that the memories go along. Not told when someone else changed the file since.
     */
    private val settled: (SafetyRow, FileStamp) -> Unit = { _, _ -> },
    /**
     * Told, while the song is still held, that a write or a putting back gave the file a new stamp:
     * what waits for the old one moves along (SPEC-suggestions, "Review of phase 2, races").
     */
    internal val moved: (Uri, FileStamp, FileStamp) -> Unit = { _, _, _ -> },
    /** Makes the small pictures of a change record (SPEC-changes-shown 1). */
    private val thumbnails: Thumbnails = Thumbnails.PLATFORM,
) {
    /** A write between its row and its end. */
    inner class Ticket
    internal constructor(
        private val row: Long,
        private val copy: String,
        private val shaBefore: String?,
        private val uri: Uri,
    ) {
        /**
         * The checksum of the file as it is now, when it is known: after the edit, the edit's;
         * after a copy that went back, the one before. What a pending row is checked against.
         */
        private var knownSha: String? = null

        /** The song as it was before the edit; null when the core could not read it then. */
        internal var before: SongDetails? = null

        /** The song as the check read it after the edit; null until a check passed that far. */
        internal var after: SongDetails? = null

        /**
         * The edit has finished: the row learns the checksum of the file behind [descriptor], so
         * that a settling finds a file that is byte for byte this one whole without decoding it.
         */
        fun edited(descriptor: ParcelFileDescriptor) {
            try {
                val sha = checksum(descriptor)
                rows.setAfter(row, sha)
                knownSha = sha
            } catch (e: IOException) {
                // Without it a settling decodes the file instead: slower, not less safe.
                Log.w(TAG, "the checksum after the edit is not known: $e")
            }
        }

        /**
         * Keeps what the write changed, while the copy is still there (SPEC-undo, 1): the id of the
         * step, or null when this guard keeps none. When the room for it is short, the storage
         * notice shows.
         *
         * @throws IOException when the step cannot be stored; the caller writes the copy back.
         */
        fun keepStep(
            uri: Uri,
            descriptor: ParcelFileDescriptor,
            alongside: ((SQLiteDatabase) -> Unit)? = null,
        ): Long? = keepStep(uri, descriptor, null, alongside)

        /** The same for a step of the run [run] (null: the one the counter stands at). */
        fun keepStep(
            uri: Uri,
            descriptor: ParcelFileDescriptor,
            run: Long?,
            alongside: ((SQLiteDatabase) -> Unit)? = null,
            /** The picture the write gave as the cover, when it gave one. */
            cover: ByteArray? = null,
        ): Long? {
            check(alongside == null || undo != null) {
                "what comes with a step needs an undo store"
            }
            return try {
                val changes = if (undo != null) changeRecord(descriptor, cover) else null
                undo?.record(uri, copies.file(copy), descriptor, run, alongside, changes)
            } catch (e: NoRoomForUndo) {
                storageShort?.isShort = true
                throw e
            } catch (e: RuntimeException) {
                // What comes with the step failed or the database did: nothing of it was kept
                // (one transaction), and the write is put back like one without room for its step.
                if (alongside == null) throw e
                throw IOException("the step and what comes with it could not be kept: $e", e)
            }
        }

        /**
         * What the write changed, from the two reads of the song (SPEC-changes-shown 1): null when
         * the check did not read the song after, or the record could not be built; the step is kept
         * all the same, a record is never a reason to stop a write.
         */
        private fun changeRecord(descriptor: ParcelFileDescriptor, given: ByteArray?): String? {
            val after = after ?: return null
            return try {
                val covers =
                    CoverSides(
                        before = {
                            ParcelFileDescriptor.open(
                                    copies.file(copy),
                                    ParcelFileDescriptor.MODE_READ_ONLY,
                                )
                                .use { readCover(it) }
                        },
                        after = { readCover(descriptor) },
                        given = given,
                    )
                ChangeRecords.build(before, after, covers, thumbnails).toJson()
            } catch (e: Exception) {
                Log.w(TAG, "the change record of $uri could not be built: $e")
                null
            } catch (e: Error) {
                // Also an OutOfMemoryError: the write is finished, and a record is never a reason
                // to lose its step (SPEC-changes-shown 13). Caught here and nowhere else.
                Log.w(TAG, "the change record of $uri could not be built: $e")
                null
            }
        }

        /**
         * The write is over, the file is as it should be, and nothing waits for its stamp: the row
         * and the copy go.
         */
        fun done() {
            passed()
            finish()
        }

        /**
         * The check passed, but the row and the copy stay until [complete] or [defer]: what is
         * remembered of the song has not followed its new stamp yet, and a death before that is
         * settled by the next start from the row (SPEC-suggestions, "Review of phase 2, races").
         */
        fun passed() {
            storageShort?.isShort = false
        }

        /**
         * What waited for the follow is done: the row, the copy and the registration go, and so
         * does a pending row of the song (it waited for the same stamp: [settlePending]).
         */
        fun complete() {
            finish()
            rows.deleteFollowing(uri)
        }

        /**
         * The write was good (the check passed, or the copy went back), but the follow did not
         * happen or did not end: the copy is not needed, so it goes at once, and the row becomes
         * the small row of a pending follow (song, old stamp, checksum of the file now) for the
         * next settling, which never writes to the file. Without a known checksum nothing can say
         * that a file seen later is this one, so row and copy go and the rows stay where they are
         * (inert for any other stamp). The write no longer counts as going on.
         */
        fun defer() {
            try {
                val sha = knownSha
                if (sha == null) rows.delete(row) else rows.pend(row, uri, sha)
                copies.delete(copy)
            } catch (e: RuntimeException) {
                // Row and copy that stay are settled like those of a death: the file is whole.
                Log.w(TAG, "the follow of $uri could not be kept for later: $e", e)
            } finally {
                active.remove(row)
            }
        }

        /**
         * The write ended in a way that says nothing about the file (an error that is not an
         * exception): the write no longer counts as going on, and row and copy stay, so that the
         * next settling (of this process too) judges the file.
         */
        fun abandon() = active.remove(row)

        /**
         * Whether the file behind [descriptor] is byte for byte what it was before the edit. An
         * edit has up to three parts (lyrics, tags, cover), and one the core refuses may come after
         * one it wrote. Not known counts as no.
         */
        fun isUntouched(descriptor: ParcelFileDescriptor): Boolean =
            try {
                shaBefore != null && sha256(channelOf(descriptor)) == shaBefore
            } catch (e: IOException) {
                Log.w(TAG, "the file after a refused edit cannot be read: $e")
                false
            }

        /** The edit did not touch the file: the row and the copy go. */
        fun untouched() = finish()

        /**
         * The file may be damaged: the copy is written over it through [descriptor], then the row
         * and the copy go. When that fails, both stay for [restoreInterrupted], and the write no
         * longer counts as going on, so that the next restore of this process settles it too. True
         * when the file is back as it was. The row forgets the checksum after the edit first: the
         * edit's file is not wanted, and a settling must not find it whole by that checksum. With
         * [keepRow] a copy that went back leaves row and copy for [complete] or [defer].
         */
        fun restore(descriptor: ParcelFileDescriptor, keepRow: Boolean = false): Boolean {
            rows.setAfter(row, null)
            knownSha = null
            val back = copies.copyBack(copy, descriptor)
            if (back) {
                knownSha = shaBefore
                if (!keepRow) finish()
            } else {
                Log.w(TAG, "the copy $copy could not be written back")
                active.remove(row)
            }
            return back
        }

        private fun finish() {
            rows.delete(row)
            copies.delete(copy)
            active.remove(row)
        }
    }

    /**
     * Makes the copy and its row for the song behind [descriptor] (opened for writing; [stamp] is
     * its stamp at reading). Null when the room is short, or the song is being written or taken
     * back: nothing is left behind and the song is not written. The row is written before this
     * returns.
     *
     * @throws CopyFailed when the copy cannot be made although there is room: an error of this song
     *   (it cannot be read to its end), not a matter of storage. Nothing is left behind.
     */
    fun begin(uri: Uri, descriptor: ParcelFileDescriptor, stamp: FileStamp): Ticket? {
        // With undo, the part of the step needs room too, at most the song's size once more:
        // asked for before the edit, so that a song is not written and then put back for it.
        val needed = if (undo != null) 2 * stamp.size else stamp.size
        if (!copies.hasRoomFor(needed))
            return refused(uri, "no room for a copy of ${stamp.size} B and the undo part")
        val name = copies.newName()
        var shaBefore: String? = null
        // Copy, row and registration in one step: a restore never sees a copy without its row.
        val row =
            synchronized(active) {
                // A write or an undo of the song began since the caller looked: a copy made now
                // would be one of a half-written file. The song is left for a later run.
                if (active.hasBegun(uri)) {
                    Log.w(TAG, "$uri is being written or taken back, it is not written now")
                    return null
                }
                try {
                    copies.copy(descriptor, name)
                } catch (e: IOException) {
                    // A disk that filled up while copying is still "no room".
                    if (!copies.hasRoomFor(stamp.size))
                        return refused(uri, "the copy cannot be made: $e")
                    throw CopyFailed(uri, e)
                }
                // The file before, by its checksum: a settling finds a file that is still it whole
                // without decoding it. Unknown, a settling decodes instead.
                shaBefore =
                    try {
                        FileInputStream(copies.file(name)).channel.use { sha256(it) }
                    } catch (e: IOException) {
                        Log.w(TAG, "the checksum of the copy is not known: $e")
                        null
                    }
                try {
                    rows.begin(uri, name, stamp, shaBefore).also { active.add(it, uri) }
                } catch (e: RuntimeException) {
                    copies.delete(name)
                    throw e
                }
            }
        val ticket = Ticket(row, name, shaBefore, uri)
        // A song the core cannot read now is no reason to stop; the check then asks less.
        ticket.before = runCatching { inspect(descriptor) }.getOrNull()
        return ticket
    }

    /**
     * Tells [moved] that [uri]'s file went from [before] to [after]; false when it threw, which is
     * logged (the row of the write then stays for the next settling, SPEC-suggestions "races").
     */
    internal fun follow(uri: Uri, before: FileStamp, after: FileStamp): Boolean =
        try {
            moved(uri, before, after)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "what is remembered of $uri did not follow its write: $e", e)
            false
        }

    /**
     * Holds [uri] for one write, from before its stamp is compared until what is remembered of the
     * song has followed the stamp after the write; false when a write or an undo of it is going on
     * in this process.
     */
    internal fun claim(uri: Uri): Boolean = active.claimWrite(uri)

    /**
     * Settles the pending follows of [uri] before a write of it begins (the song is held). It never
     * stops the write: bookkeeping of suggestions does not decide whether a song is written. A row
     * that cannot be settled (the file cannot be read, [settled] throws, the database fails) is
     * logged and left; the write goes on, and the row is replaced or deleted only when that write
     * ends ([Ticket.complete], [Ticket.defer]), so it stays when the write never begins. What it
     * stood for may then stay behind at its old stamp (SPEC-suggestions, "Review of phase 2,
     * races", 2).
     */
    internal fun settlePending(uri: Uri, files: MediaFiles) {
        try {
            for (row in rows.following(uri)) settleFollowing(row, files)
        } catch (e: Exception) {
            Log.w(TAG, "the pending follows of $uri could not be settled, the write goes on: $e", e)
        }
    }

    /**
     * Settles one pending follow (SPEC-suggestions, "Review of phase 2, races"); never writes to
     * the file, and reads it only when its stamp is not the row's. The file is gone: the row goes.
     * The stamp is the row's: nothing to follow yet, the row stays. Another stamp: the file's
     * checksum is read; it is the row's, so [settled] is told the stamp and the row goes; it is
     * another, so someone changed the file since and the row goes without a word; it cannot be
     * read, or [settled] threw: the row stays for a later settling.
     */
    private fun settleFollowing(row: SafetyRow, files: MediaFiles) {
        val now = files.stamp(row.uri)
        if (now == null || row.shaAfter == null) {
            rows.delete(row.id)
            return
        }
        if (now == row.stamp) return
        val sha =
            try {
                files.openRead(row.uri).use { sha256(channelOf(it)) }
            } catch (e: Exception) {
                Log.w(TAG, "${row.uri}: the file cannot be read to settle a follow: $e")
                return
            }
        if (sha == row.shaAfter) {
            try {
                settled(row, now)
            } catch (e: Exception) {
                Log.w(TAG, "${row.uri}: a pending follow could not be settled: $e", e)
                return
            }
        }
        rows.delete(row.id)
    }

    /** Lets go of what [claim] held. */
    internal fun release(uri: Uri) = active.releaseWrite(uri)

    private fun refused(uri: Uri, why: String): Ticket? {
        Log.w(TAG, "$uri is not written: $why")
        storageShort?.isShort = true
        return null
    }

    /**
     * Whether the file behind [descriptor], read again after the edit, is what it was and holds
     * what was written: it opens; its codec, duration, sample rate and channels equal those of
     * before (when before could be read); its lyrics are [lyrics], each field given in [basic]
     * reads back as given, its chosen picture has the SHA-256 of [cover], it is marked as
     * [explicit] or not, its lyrics are the [replaced] ones, and its tempo is [bpm] ([null]: not
     * compared), its title and artist are the [names] given, and its genre and mood are each the
     * [genres] and the [moods] given, joined as the core writes them ([null]: not compared), and
     * its loudness is [trackGain].
     */
    fun checks(
        ticket: Ticket,
        descriptor: ParcelFileDescriptor,
        lyrics: List<TimedLine>?,
        basic: BasicTags? = null,
        cover: ByteArray? = null,
        explicit: Boolean? = null,
        replaced: ReplacedLyrics? = null,
        bpm: UInt? = null,
        names: NewNames? = null,
        genres: List<String>? = null,
        moods: List<String>? = null,
        trackGain: TrackGain? = null,
    ): Boolean {
        val after =
            try {
                inspect(descriptor)
            } catch (e: Exception) {
                Log.w(TAG, "the song does not open after the write: $e")
                return false
            }
        ticket.after = after
        val before = ticket.before
        if (before != null && !sameAudio(before, after)) {
            Log.w(TAG, "the audio facts changed by the write: $before -> $after")
            return false
        }
        if (lyrics != null && !holds(after.tags.lyrics, lyrics)) {
            Log.w(TAG, "the lyrics read back are not the ones written")
            return false
        }
        if (basic != null && !holds(after, basic)) {
            Log.w(TAG, "the basic tags read back are not the ones written")
            return false
        }
        if (cover != null && !sameBytes(readBackCover(descriptor), cover)) {
            Log.w(TAG, "the cover read back is not the one written")
            return false
        }
        if (explicit != null && after.explicit != explicit) {
            Log.w(TAG, "the explicit mark read back is not the one written")
            return false
        }
        if (replaced != null && !holds(after.tags.lyrics, replaced)) {
            Log.w(TAG, "the lyrics read back are not the ones that came in place of the old")
            return false
        }
        if (bpm != null && after.bpm != bpm) {
            Log.w(TAG, "the tempo read back is not the one written")
            return false
        }
        if (names != null && !holds(after, names)) {
            Log.w(TAG, "the title and artist read back are not the ones written")
            return false
        }
        if (genres != null && after.genre != genres.joinToString(VALUE_SEPARATOR)) {
            Log.w(TAG, "the genre read back is not the one written")
            return false
        }
        if (moods != null && after.mood != moods.joinToString(VALUE_SEPARATOR)) {
            Log.w(TAG, "the mood read back is not the one written")
            return false
        }
        if (trackGain != null && after.trackGain != trackGain.gain) {
            Log.w(TAG, "the loudness read back is not the one written")
            return false
        }
        return true
    }

    private fun readBackCover(descriptor: ParcelFileDescriptor): ByteArray? =
        try {
            readCover(descriptor)
        } catch (e: Exception) {
            Log.w(TAG, "the cover cannot be read after the write: $e")
            null
        }

    /**
     * Settles every write that did not end (a row found at the start of the app or the job): the
     * copy is written back over the file only when the file is not whole ([isWhole]), when the file
     * is still there; then row and copy go; a copy left without a row is deleted too. Called before
     * any other work; safe to call again and from several threads at once: restores follow one
     * another, and a row of a write that is going on in this process is left alone. A song that
     * cannot be opened for writing (no grant yet) keeps its row for the next start.
     */
    suspend fun restoreInterrupted(files: MediaFiles, pause: suspend (Long) -> Unit = {}) =
        lock.withLock {
            if (!files.canSee()) {
                // Every song would read as gone, and its copy would be deleted for it.
                Log.w(TAG, "the songs cannot be seen, unfinished writes stay for the next start")
                return@withLock
            }
            val stale =
                synchronized(active) {
                    // A copy without a row: the process died between the two (a copy that is
                    // being made holds this monitor, so none of those is live).
                    val known = rows.copyNames()
                    for (name in copies.names()) if (name !in known) copies.delete(name)
                    rows.writing().filter { !active.has(it.id) && !active.hasUri(it.uri) }
                }
            for (row in stale) {
                if (!active.claimWrite(row.uri)) continue
                try {
                    perRow { restoreOne(row, files, pause) }
                } finally {
                    active.releaseWrite(row.uri)
                }
            }
            for (row in rows.following()) {
                if (!active.claimWrite(row.uri)) continue
                try {
                    perRow { settleFollowing(row, files) }
                } finally {
                    active.releaseWrite(row.uri)
                }
            }
        }

    /**
     * Settles the unfinished writes of [uri] before a new write of it begins; the caller holds the
     * song's claim ([claim]). True when no row of the song's unfinished writes is left. A new write
     * over a file that an earlier one left damaged would make its safety copy from the damaged file
     * and judge the earlier row against the new edit (SPEC-suggestions, "Release 7, the repair at
     * start"); a repair that cannot run now (no grant, a file that cannot be read) leaves its row
     * and copy as they are and says false.
     */
    internal suspend fun repairFirst(
        uri: Uri,
        files: MediaFiles,
        pause: suspend (Long) -> Unit = {},
    ): Boolean = lock.withLock {
        // Every song would read as gone, and its copy would be deleted for it.
        if (!files.canSee()) return@withLock false
        for (row in rows.writing().filter { it.uri == uri && !active.has(it.id) }) {
            perRow { restoreOne(row, files, pause) }
        }
        rows.writing().none { it.uri == uri && !active.has(it.id) }
    }

    /**
     * What one row throws (a query that fails for its volume, say) is logged by its class only and
     * ends that row, which stays as it is; the rows after it are settled all the same. A
     * cancellation is never swallowed (SPEC-write-grants, "R7", second review).
     */
    private suspend fun perRow(settle: suspend () -> Unit) {
        try {
            settle()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "an unfinished write could not be settled now: ${e.javaClass.simpleName}")
        }
    }

    private suspend fun restoreOne(
        row: SafetyRow,
        files: MediaFiles,
        pause: suspend (Long) -> Unit,
    ) {
        val missing = files.stamp(row.uri) == null
        // A missing stamp is no proof: the file may be in the trash, or the query may have failed
        // (SPEC-write-grants, "R7"). The copy goes only when the file is known to be gone.
        val gone = missing && files.isGone(row.uri)
        if (missing && !gone && copies.exists(row.copy)) {
            Log.w(TAG, "a song is not found, but not known to be gone; its copy stays")
            return
        }
        if (gone || !copies.exists(row.copy)) {
            Log.w(TAG, "${row.uri}: ${if (gone) "gone" else "no copy"}, nothing to write back")
            rows.delete(row.id)
            copies.delete(row.copy)
            return
        }
        // Read first (SPEC-suggestions, "the repair at start"): only a file that a copy has to go
        // over is asked for write access. A good file, the app's own write or someone's later
        // one, needs none, so the repair writes nothing and asks for nothing when it has nothing
        // to put back, whatever the mode is by now.
        val seen =
            try {
                files.openRead(row.uri).use { verdictOf(row, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "${row.uri} cannot be read to judge the unfinished write: $e")
                return
            }
        if (seen != Verdict.DAMAGED && seen != Verdict.UNKEPT) {
            if (seen == Verdict.EDITED || seen == Verdict.AS_BEFORE) {
                Log.w(TAG, "${row.uri}: the file is whole, the copy is not written back")
                tellSettled(row, files, null, pause, wrote = false, edited = seen == Verdict.EDITED)
            } else {
                Log.w(TAG, "${row.uri}: the file was changed since and is whole, it stays")
                end(row)
            }
            return
        }
        // Asked, never requested (SPEC-write-grants, second slice): the system blocks a request
        // from the background, and this runs at the start of the process, whoever started it. A
        // file without a grant keeps its row and its copy, waits for nothing, and is repaired at
        // the next moment the app is visible: the pass that takes the grants runs the repair.
        if (row.uri !in files.hasWriteGrant(listOf(row.uri))) {
            Log.w(TAG, "${row.uri}: no write grant, the copy stays for the next visible moment")
            return
        }
        val descriptor =
            try {
                files.openWrite(row.uri)
            } catch (e: IOException) {
                Log.w(TAG, "${row.uri} cannot be opened to write the copy back: $e")
                null
            }
        if (descriptor == null) {
            Log.w(
                TAG,
                "${row.uri}: cannot be opened for writing, the copy stays for the next start",
            )
            return
        }
        // Judged again on the descriptor for writing: the file may have changed since it was read.
        // The stamp is read inside the use: a throw there still closes the descriptor.
        var left: Verdict? = null
        var atOpen: FileStamp? = null
        val back = descriptor.use {
            atOpen = files.stamp(row.uri)
            val verdict = verdictOf(row, it)
            if (verdict == Verdict.DAMAGED || verdict == Verdict.UNKEPT) {
                copies.copyBack(row.copy, it).also { back ->
                    if (back) Log.w(TAG, "${row.uri}: an unfinished write was undone")
                }
            } else {
                Log.w(TAG, "${row.uri}: the file is whole, the copy is not written back")
                left = verdict
                true
            }
        }
        if (back) {
            when (left) {
                null -> tellSettled(row, files, atOpen, pause, wrote = true)
                Verdict.WHOLE -> end(row)
                else ->
                    tellSettled(
                        row,
                        files,
                        null,
                        pause,
                        wrote = false,
                        edited = left == Verdict.EDITED,
                    )
            }
        } else {
            Log.w(TAG, "${row.uri}: the copy could not be written back, it stays")
        }
    }

    private fun end(row: SafetyRow) {
        rows.delete(row.id)
        copies.delete(row.copy)
    }

    /**
     * The file is known good: it has the checksum the row records ([edited]: the one after the
     * write; else the one before), or the copy went back in this settling ([wrote]). Its stamp is
     * the app's own doing and is told, read after the descriptor is closed; with [wrote] the media
     * index may need a moment, as after a write. When the index still shows the row's stamp for a
     * file that is not as it was (the edit, or a copy that went back), the follow is not lost and
     * not waited for: the copy goes and the small row of a pending follow stays, which a later
     * settling follows ([settleFollowing]); an undo's row keeps its "before", which tells the
     * settling that it is an undo's. A file that is as before the write has nothing to follow.
     */
    private suspend fun tellSettled(
        row: SafetyRow,
        files: MediaFiles,
        atOpen: FileStamp?,
        pause: suspend (Long) -> Unit,
        wrote: Boolean,
        edited: Boolean = false,
    ) {
        var now = files.stamp(row.uri)
        for (attempt in 1 until STAMP_TRIES) {
            if (!wrote || now != atOpen) break
            pause(STAMP_RETRY_MS)
            now = files.stamp(row.uri)
        }
        if (now != null && now != row.stamp) {
            settled(row, now)
        } else if (now != null && (edited || wrote)) {
            val back = if (edited) row.shaAfter?.let { it to true } else putBack(row, files)
            if (back != null) {
                rows.pend(row.id, row.uri, back.first, keepBefore = back.second)
                copies.delete(row.copy)
                return
            }
        }
        end(row)
    }

    /**
     * The checksum of the file after a copy went back, when it is the copy's (a write's copy is the
     * row's "before", an undo's is its "after"), and whether the row is an undo's, which keeps its
     * "before" in the small row. Null when it cannot be vouched for.
     */
    private fun putBack(row: SafetyRow, files: MediaFiles): Pair<String, Boolean>? =
        try {
            val copy = copyChecksum(row)
            val file = files.openRead(row.uri).use { sha256(channelOf(it)) }
            if (copy != null && file == copy && (copy == row.shaBefore || copy == row.shaAfter)) {
                file to (copy == row.shaAfter && copy != row.shaBefore)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "${row.uri}: the file cannot be read after the copy went back: $e")
            null
        }

    /** The SHA-256 of the row's copy; null when it is missing or cannot be read. */
    private fun copyChecksum(row: SafetyRow): String? =
        try {
            if (copies.exists(row.copy)) {
                FileInputStream(copies.file(row.copy)).channel.use { sha256(it) }
            } else {
                null
            }
        } catch (e: IOException) {
            null
        }

    /** What a settling finds in the file of an unfinished write. */
    private enum class Verdict {
        /**
         * Byte for byte the one after the write of the row: the app's edit, or an undo's result.
         */
        EDITED,

        /**
         * The edit, but the undo step of the write was not kept whole and the copy is: the copy
         * goes back (owner, 2026-12-16).
         */
        UNKEPT,

        /** Byte for byte the one before the write: the edit never began, or was put back. */
        AS_BEFORE,

        /** Another file than the app's, but whole: someone changed it since. */
        WHOLE,

        /** None of these: the copy goes over it. */
        DAMAGED,
    }

    /**
     * Whether [row] is a write whose edit is in the file and whose undo step was not kept whole
     * (owner, 2026-12-16): the write is then put back, because the owner could not take it back.
     * Only with an undo store (without one no step is kept by design), never for an undo's row, and
     * only when the copy is whole (its checksum is the row's "before").
     */
    private fun unkept(row: SafetyRow): Boolean {
        val store = undo ?: return false
        val before = row.shaBefore ?: return false
        val after = row.shaAfter ?: return false
        if (
            before == after ||
                store.isUndo(row.uri, before, after) ||
                store.keeps(row.uri, before, after)
        ) {
            return false
        }
        // An undo's copy is the file it leads to, the row's "after": its row is never put back,
        // also
        // when its step is gone (an edit's copy is the row's "before").
        val copy = copyChecksum(row)
        val whole = copy == before
        if (!whole) Log.w(TAG, "${row.uri}: the copy is not whole, the edit stays")
        return whole
    }

    private fun verdictOf(row: SafetyRow, descriptor: ParcelFileDescriptor): Verdict {
        val now = runCatching { sha256(channelOf(descriptor)) }.getOrNull()
        return when {
            now != null && now == row.shaAfter ->
                if (unkept(row)) Verdict.UNKEPT else Verdict.EDITED
            now != null && now == row.shaBefore -> Verdict.AS_BEFORE
            isWhole(row, descriptor) -> Verdict.WHOLE
            else -> Verdict.DAMAGED
        }
    }

    /**
     * Whether the file behind [descriptor] is whole, so that it is left as it is (SPEC-library,
     * review of release 2, finding 1): a file that is byte for byte the one before or after the
     * write of [row] is whole ([verdictOf] asks first). Any other must open with the core and
     * decode to its end ([judge]): complete, it is whole (someone changed it since); incomplete, it
     * is not (a write that died while the file was written again leaves its start, which opens with
     * the length of the whole song). When decoding cannot tell (Opus, or a header that claims no
     * length), the audio facts of the copy decide ([sameAudio]): for those a file cut short reads
     * shorter. When the copy itself cannot be read then, a file that opens is whole all the same:
     * it is not overwritten by a copy that cannot be vouched for; a file that does not open gets
     * the copy, the best there is.
     */
    private fun isWhole(row: SafetyRow, descriptor: ParcelFileDescriptor): Boolean {
        val file = runCatching { inspect(descriptor) }.getOrNull() ?: return false
        when (judge(descriptor)) {
            Completeness.COMPLETE -> return true
            Completeness.INCOMPLETE -> return false
            Completeness.UNKNOWN -> Unit
        }
        val copy =
            runCatching { copies.openRead(row.copy)?.use { inspect(it) } }.getOrNull()
                ?: run {
                    Log.w(TAG, "${row.uri}: the copy cannot be read, the file that opens stays")
                    return true
                }
        return sameAudio(copy, file)
    }

    private companion object {
        const val TAG = "TiggidyLibrary"
        const val STAMP_TRIES = 4
        const val STAMP_RETRY_MS = 250L

        /** What the core puts between several genres or moods that it writes as one value. */
        const val VALUE_SEPARATOR = "; "
        val lock = Mutex()
    }
}

/** The safety copy of [uri] could not be made although there is room for it. */
class CopyFailed(uri: Uri, cause: IOException) :
    IOException("no safety copy of $uri: $cause", cause)

/**
 * Whether the audio facts of [a] and [b] are those of one and the same audio: codec, sample rate,
 * channels and duration. A raw AAC (ADTS) file has no duration of its own, `lofty` estimates it
 * from the file's size, so the tag the write adds lengthens it a little: for AAC the duration may
 * differ by [AAC_DRIFT] of the first (the core's tests show the drift, `tags_no_frame_lost.rs`).
 */
internal fun sameAudio(a: SongDetails, b: SongDetails): Boolean {
    val drift = if (a.file.codec == Codec.AAC) a.tags.durationMs / AAC_DRIFT else 0uL
    val (low, high) = a.tags.durationMs to a.tags.durationMs + drift
    return a.file.codec == b.file.codec &&
        a.file.sampleRateHz == b.file.sampleRateHz &&
        a.file.channels == b.file.channels &&
        b.tags.durationMs in low..high
}

private const val AAC_DRIFT = 10u

/**
 * Whether [read] holds [written] as the core wrote it (SPEC-untimed-lines 4): every line of the
 * lyrics field, the ones without a start too, in the order of the LRC text, which reads back with
 * centiseconds; the timed lines of an MP3 come from its `SYLT` and keep their exact milliseconds.
 * Texts are compared trimmed.
 */
internal fun holds(read: LyricsState, written: List<TimedLine>): Boolean {
    fun compared(lines: List<TimedLine>) = lines.map { it.startMs to it.text.trim() }
    val got = compared(read.synced ?: return false)
    val asLrc = parseLrc(formatLrc(written))?.lines ?: return false
    val exact = written.filter { it.startMs != null }.sortedBy { it.startMs }
    if (asLrc.count { it.startMs != null } != exact.size) return got == compared(asLrc)
    val times = exact.iterator()
    val asSylt = asLrc.map { if (it.startMs == null) it else times.next() }
    return got == compared(asSylt) || got == compared(asLrc)
}

/**
 * Whether [read] holds the lyrics [written] in place of the old ones, the lines without a start
 * too; synced ones are compared as LRC text, which is what most fields hold.
 */
internal fun holds(read: LyricsState, written: ReplacedLyrics): Boolean {
    fun asLrc(lines: List<TimedLine>) = formatLrc(lines.map { it.copy(text = it.text.trim()) })
    return when (written) {
        is ReplacedLyrics.Synced -> read.synced?.let(::asLrc) == asLrc(written.lines)
        is ReplacedLyrics.Plain -> read.plain == written.text
    }
}

/** Whether [read] holds every field given in [written]; texts are compared trimmed. */
internal fun holds(read: SongDetails, written: BasicTags): Boolean {
    fun same(got: String?, want: String?) = want == null || got?.trim() == want.trim()
    return same(read.tags.title, written.title) &&
        same(read.tags.artist, written.artist) &&
        same(read.tags.album, written.album) &&
        (written.year == null || read.year == written.year) &&
        (written.trackNumber == null || read.trackNumber == written.trackNumber) &&
        same(read.albumArtist, written.albumArtist) &&
        (written.discNumber == null || read.discNumber == written.discNumber)
}

/** Whether [read] holds each name given in [written] (SPEC-names 12); compared trimmed. */
internal fun holds(read: SongDetails, written: NewNames): Boolean =
    holds(read, BasicTags(written.title, written.artist, null, null, null))

/** Whether [read] is [written] byte for byte, compared by SHA-256 (SPEC-cover rule 7). */
internal fun sameBytes(read: ByteArray?, written: ByteArray): Boolean {
    if (read == null) return false
    val sha = { bytes: ByteArray -> MessageDigest.getInstance("SHA-256").digest(bytes) }
    return sha(read).contentEquals(sha(written))
}

/** The chosen cover of the song behind [descriptor], as the core reads it. */
internal fun coverWithCore(descriptor: ParcelFileDescriptor): ByteArray? = readCover(descriptor.fd)

/**
 * Whether the song behind [descriptor] decodes to its end, as the core says; a descriptor the core
 * cannot use is not complete (the settling then writes the copy back, the cautious answer).
 */
internal fun completenessWithCore(descriptor: ParcelFileDescriptor): Completeness =
    try {
        audioCompleteness(descriptor.fd)
    } catch (e: AudioException) {
        Log.w("TiggidyLibrary", "the song cannot be decoded to judge it: $e")
        Completeness.INCOMPLETE
    }

/** The file behind [descriptor] as a channel; not closed, which would close the descriptor. */
internal fun channelOf(descriptor: ParcelFileDescriptor) =
    java.io.FileInputStream(descriptor.fileDescriptor).channel

/** What the core reads from the song behind [descriptor]: its details, lyrics and audio facts. */
internal fun inspectWithCore(descriptor: ParcelFileDescriptor): SongDetails =
    readSongDetails(descriptor.fd)

/** The real guard, on the app's files: copies in `filesDir/safety/`, rows in the queue database. */
fun writeGuard(context: Context): WriteGuard {
    val folder = File(context.filesDir, "safety")
    return WriteGuard(
        SafetyCopies(folder) { allocatableBytes(context, folder) },
        SafetyRows(QueueDatabase.shared(context)),
        ::inspectWithCore,
        storageShort(context),
        undo = undoStore(context),
        settled = settledFollow(QueueDatabase.shared(context)),
        moved = { uri, before, after ->
            Suggestions.moveRows(QueueDatabase.shared(context), uri, before, after)
        },
    )
}

/**
 * The real undo store: parts in `filesDir/undo/`, steps in the queue database; the covers the swipe
 * found (`filesDir/covers/found/`) are counted in its room and deleted with "Delete undo data"
 * (SPEC-cover 13).
 */
fun undoStore(context: Context): UndoStore {
    val folder = File(context.filesDir, "undo")
    val database = QueueDatabase.shared(context)
    val found = CoversFound(database, File(context.filesDir, "covers/found"))
    return UndoStore(
        UndoParts(folder) { allocatableBytes(context, folder) },
        UndoSteps(database),
        CountsToo(
            BeforeCovers(File(context.filesDir, "covers/before")),
            found::bytes,
            found::deleteAll,
        ),
    )
}

/**
 * What the volume of [folder] can give: its free space and the cached data of apps that Android
 * would clear for it (the lint rule `UsableSpace` asks for this over `File.usableSpace`). When
 * Android cannot say, nothing: the write is then refused, as for lack of room.
 */
internal fun allocatableBytes(context: Context, folder: File): Long =
    try {
        folder.mkdirs()
        val storage = context.getSystemService(StorageManager::class.java)
        storage.getAllocatableBytes(storage.getUuidForPath(folder))
    } catch (e: IOException) {
        Log.w("TiggidyLibrary", "the free space of $folder is not known: $e")
        0L
    }

/**
 * Writes back the writes that did not end (library-15): one function for every place where the app
 * or a job starts, called before any other work. Safe to call twice.
 */
suspend fun restoreInterruptedWrites(context: Context) {
    writeGuard(context).restoreInterrupted(MediaStoreFiles(context)) {
        kotlinx.coroutines.delay(it)
    }
    // After the unfinished writes: an undo that died is settled first (SPEC-undo, 7).
    try {
        undoStore(context).sweep(MediaStoreFiles(context))
    } catch (e: RuntimeException) {
        Log.w("TiggidyLibrary", "the undo data could not be swept: $e")
    }
}
