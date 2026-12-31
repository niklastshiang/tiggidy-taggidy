package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.delay

/** What became of taking a write back. */
enum class TakeBackResult {
    /** The file is what it was before the write. */
    TAKEN_BACK,

    /** The file is not the one the app wrote: it was left as it is, and its steps are gone. */
    CHANGED_OUTSIDE,

    /** No room for the file before (its size and 50 MB): nothing was changed. */
    NO_ROOM,

    /** The file before could not be put together or written; see the log. */
    FAILED,

    /** The song has no step. */
    NOTHING,

    /** The song is being written right now. */
    BUSY,
}

/**
 * What became of the last run: [takenBack] songs are what they were, [not] could not be taken back;
 * [after] holds the stamp of each song that went back.
 */
data class LastRunTakenBack(val takenBack: Int, val not: Int, val after: Map<Uri, FileStamp?>)

/**
 * The result of [UndoTaker.takeBack], the stamp the song has after it when it was changed, and when
 * the step that was taken back was written ([writtenAt], null when none was).
 */
data class TakenBack(
    val result: TakeBackResult,
    val after: FileStamp? = null,
    val writtenAt: Long? = null,
)

/** Whether the song's file is what the app left (SPEC-changes-shown 8); only a label. */
enum class FileVsStep {
    /** The stamp is the one after the write. */
    AS_LEFT,

    /** The stamp differs: another app, the owner or a late index may have changed the file. */
    MAYBE_CHANGED,

    /** Nothing can be said: no stamp after, no stamp now, or a write or undo is open. */
    UNKNOWN,
}

/** What the song view's card shows of a song's undo steps (SPEC-changes-shown 3, 5, 7, 8). */
data class SongUndo(
    val step: UndoStep,
    /**
     * The newest step's record; null: not kept, does not parse, or a version this build does not
     * know.
     */
    val record: ChangeRecord?,
    val earlier: EarlierSteps?,
    val file: FileVsStep,
)

/** One song of a run, for the dialog of "Undo the last run" (SPEC-changes-shown 15). */
data class RunSong(
    val uri: Uri,
    val createdAt: Long,
    val record: ChangeRecord?,
    /** False: the index does not hold the song any more. */
    val known: Boolean,
)

/**
 * Takes back the newest write of a song (SPEC-undo, 3 and 4). The song's checksum decides: only a
 * file that is the one the app wrote is changed, and the file before is checked by its checksum
 * before it is written over the song.
 */
class UndoTaker(
    private val files: MediaFiles,
    private val steps: UndoSteps,
    private val parts: UndoParts,
    private val copies: SafetyCopies,
    private val rows: SafetyRows,
    private val stamps: WrittenStamps,
    private val active: ActiveWrites = ActiveWrites.PROCESS,
    private val settle: suspend (Long) -> Unit = { delay(it) },
    /**
     * Settles the writes that did not end ([WriteGuard.restoreInterrupted]): a song with an open
     * safety row is settled before its checksum is read.
     */
    private val settleWrites: suspend () -> Unit = {},
    /**
     * Called before the song is changed for good: `pipeline` remembers it as taken back, whatever
     * stamp the undo gives it (SPEC-undo, 9).
     */
    private val takingBack: (Uri) -> Unit = {},
    /** Told the stamps before and after an undo: `identify`'s memory goes along (its rule 8). */
    private val moved: (Uri, FileStamp, FileStamp) -> Unit = { _, _, _ -> },
    /**
     * The one sender of a write request (SPEC-write-grants 4): the owner's tap is a visible moment,
     * so the taker sends there and only there.
     */
    private val grants: GrantTaker = appGrantTaker(files, atTheTap = true),
    /** Whether a run of the job or the alignment is at work: nothing is taken back then. */
    private val busy: () -> Boolean = { false },
) {
    /**
     * Takes back the newest step of every song that has a step of the last run, one song after the
     * other (SPEC-undo, 5); [songOf] gives the song of a URI, null when it is not known.
     */
    suspend fun takeBackLastRun(songOf: (Uri) -> Song?): LastRunTakenBack {
        val after = mutableMapOf<Uri, FileStamp?>()
        var not = 0
        for (step in steps.ofLastRun()) {
            val taken = songOf(step.uri)?.let { takeBack(it) }
            if (taken?.result == TakeBackResult.TAKEN_BACK) after[step.uri] = taken.after else not++
        }
        return LastRunTakenBack(after.size, not, after)
    }

    /** How many songs "Take back the last run" would take back. */
    fun songsOfLastRun(): Int = steps.ofLastRun().size

    /** What the card of [uri] shows; null when the song has no step. Writes and deletes nothing. */
    fun cardOf(uri: Uri): SongUndo? {
        val step = steps.newest(uri) ?: return null
        return SongUndo(
            step,
            ChangeRecord.parse(step.changes),
            steps.earlier(uri),
            fileAgainst(step),
        )
    }

    /**
     * Every answer the sources can give without an error, and only a label comes of it: no stamp
     * after the write, no stamp now (gone, trashed, pending, the query failed), or a write or undo
     * of the song open or going on say nothing; equal is as left; another stamp may be a change by
     * someone else, or an index that was behind. Nothing is forgotten or restored on this word.
     */
    private fun fileAgainst(step: UndoStep): FileVsStep {
        val after = step.after ?: return FileVsStep.UNKNOWN
        if (unsettled(step.uri) || active.hasUri(step.uri)) return FileVsStep.UNKNOWN
        val now = files.stamp(step.uri) ?: return FileVsStep.UNKNOWN
        return if (now == after) FileVsStep.AS_LEFT else FileVsStep.MAYBE_CHANGED
    }

    /** The songs of the last run with their records; [songOf] says whether the index holds one. */
    fun songsOfLastRunList(songOf: (Uri) -> Song?): List<RunSong> =
        runSongs(steps.lastRun(), songOf)

    /** The songs of run [run]; null when it is no longer the last. */
    fun songsOfRunList(run: Long, songOf: (Uri) -> Song?): List<RunSong>? =
        runSongs(run, songOf).takeIf { steps.lastRun() == run }

    private fun runSongs(run: Long, songOf: (Uri) -> Song?): List<RunSong> =
        steps.ofRunWithRecords(run).map {
            RunSong(it.uri, it.createdAt, ChangeRecord.parse(it.changes), songOf(it.uri) != null)
        }

    /** The number of the last run, 0 when there is none. */
    fun lastRunId(): Long = steps.lastRun()

    /** How many songs taking back run [run] would take back; null when it is no longer the last. */
    fun songsOfRun(run: Long): Int? = steps.ofRun(run).size.takeIf { steps.lastRun() == run }

    /**
     * Takes back run [run] if it is still the last; null, and nothing touched, when a later run
     * exists. Only the steps of [run] are taken, so a run that comes in after the check is never
     * the one that goes back (a later step of the same song makes it [TakeBackResult.NOTHING]).
     */
    suspend fun takeBackRun(run: Long, songOf: (Uri) -> Song?): LastRunTakenBack? {
        if (steps.lastRun() != run) return null
        val after = mutableMapOf<Uri, FileStamp?>()
        var not = 0
        for (step in steps.ofRun(run)) {
            val taken = songOf(step.uri)?.let { takeBack(it, onlyRun = run) }
            if (taken?.result == TakeBackResult.TAKEN_BACK) after[step.uri] = taken.after else not++
        }
        return LastRunTakenBack(after.size, not, after)
    }

    /** Takes back the newest step of [song]. */
    suspend fun takeBack(song: Song, onlyRun: Long? = null): TakenBack {
        val step = steps.newest(song.uri) ?: return TakenBack(TakeBackResult.NOTHING)
        // A newer step of another run came in after the run was chosen: it is not this run's.
        if (onlyRun != null && step.run != onlyRun) return TakenBack(TakeBackResult.NOTHING)
        if (busy() || active.hasUri(song.uri)) return TakenBack(TakeBackResult.BUSY)
        // A write or undo of the song that did not end is settled before the song's checksum is
        // read: a fragment it left would read as changed outside and cost the steps. When it
        // cannot be settled now, the steps stay for a later tap.
        // The repair is asked, never requested, in the background (SPEC-write-grants 3): the tap
        // is a visible moment, so the grant is taken first, and a repair that waited for it can
        // run now. Without a grant the reason is "no write access" (FAILED), not "busy".
        if (unsettled(song.uri)) {
            val granted = grants.take(listOf(song.uri))
            settleWrites()
            if (unsettled(song.uri)) {
                return TakenBack(
                    if (song.uri in granted) TakeBackResult.BUSY else TakeBackResult.FAILED,
                )
            }
        }
        // From here to its end the undo counts as a write of the song: a run that starts meanwhile
        // leaves the song for a later run (SPEC-undo, 6; review of release 2, finding 4).
        if (!active.claimUndo(song.uri)) return TakenBack(TakeBackResult.BUSY)
        return try {
            takeBackClaimed(song, step)
        } finally {
            active.releaseUndo(song.uri)
        }
    }

    private suspend fun takeBackClaimed(song: Song, step: UndoStep): TakenBack {
        if (step.part == null) {
            takingBack(song.uri)
            finish(song, step)
            // The song itself was not touched: its stamp is the one it has.
            return TakenBack(TakeBackResult.TAKEN_BACK, files.stamp(song.uri), step.createdAt)
        }
        val before = files.stamp(song.uri)
        val descriptor =
            try {
                grants.take(listOf(song.uri))
                files.openWrite(song.uri)
            } catch (e: FileNotFoundException) {
                Log.w(TAG, "${song.uri} cannot be opened to be taken back: $e")
                null
            } ?: return TakenBack(TakeBackResult.FAILED)
        val result =
            try {
                descriptor.use { restore(song.uri, step, it) }
            } catch (e: IOException) {
                Log.w(TAG, "${song.uri} could not be taken back: $e")
                TakeBackResult.FAILED
            }
        return when (result) {
            TakeBackResult.TAKEN_BACK -> {
                finish(song, step)
                val after = keepStamp(song.uri, before)
                if (before != null && after != null) moved(song.uri, before, after)
                TakenBack(result, after, step.createdAt)
            }
            TakeBackResult.CHANGED_OUTSIDE -> {
                forget(song.uri)
                TakenBack(result)
            }
            else -> TakenBack(result)
        }
    }

    private fun unsettled(uri: Uri) = rows.writing().any { it.uri == uri }

    /** Every step of [uri] and its part go. */
    fun forget(uri: Uri) {
        for (step in steps.all().filter { it.uri == uri }) drop(step)
    }

    private fun drop(step: UndoStep) {
        steps.delete(step.id)
        step.part?.let(parts::delete)
    }

    /** The file before is written over the song behind [descriptor], when the song is the app's. */
    private fun restore(
        uri: Uri,
        step: UndoStep,
        descriptor: ParcelFileDescriptor,
    ): TakeBackResult {
        // Not closed: closing the channel would close the descriptor under the caller.
        val song = FileInputStream(descriptor.fileDescriptor).channel
        val now = sha256(song)
        // An undo that did not end, but went through: only the bookkeeping is left.
        if (now == step.shaBefore && song.size() == step.sizeBefore) {
            takingBack(uri)
            return TakeBackResult.TAKEN_BACK
        }
        if (now != step.shaAfter || song.size() != step.sizeAfter) {
            return TakeBackResult.CHANGED_OUTSIDE
        }
        if (!copies.hasRoomFor(step.sizeBefore)) return TakeBackResult.NO_ROOM
        val part = parts.file(checkNotNull(step.part))
        // The file before is built in the safety folder and gets its row in one step, as a copy
        // in WriteGuard.begin: a restore never sees it without its row and deletes it (review of
        // release 2, finding 2).
        val (name, row) =
            synchronized(active) {
                val name = copies.newName()
                val built = copies.file(name)
                if (!putTogether(song, step, part, built)) {
                    // The step cannot give the file before: it is of no use.
                    built.delete()
                    drop(step)
                    return TakeBackResult.FAILED
                }
                // From here on the file before is the song's safety copy: an undo that does not
                // end is settled like a write that does not end (SPEC-library).
                val stamp = files.stamp(uri) ?: FileStamp(step.sizeAfter, 0, 0)
                // The undo's "before" is the step's "after", and what it makes is the step's
                // "before".
                name to
                    rows.begin(uri, name, stamp, step.shaAfter, step.shaBefore).also {
                        active.add(it, uri)
                    }
            }
        // Before the file changes: a process that dies from here on, before the stamp after the
        // undo is known, still leaves the song taken back (SPEC-undo, 9).
        takingBack(uri)
        val back = copies.copyBack(name, descriptor) && sha256(song) == step.shaBefore
        active.remove(row)
        if (!back) {
            Log.w(TAG, "$uri: the file before was not written whole, its copy stays")
            return TakeBackResult.FAILED
        }
        rows.delete(row)
        copies.delete(name)
        return TakeBackResult.TAKEN_BACK
    }

    /**
     * Writes the file before into [target]: the song's common start, the part, the song's common
     * end. True when its checksum is the step's.
     */
    private fun putTogether(
        song: java.nio.channels.FileChannel,
        step: UndoStep,
        part: File,
        target: File,
    ): Boolean {
        if (!part.isFile) return false
        val suffix = step.sizeBefore - step.prefix - part.length()
        if (suffix < 0 || step.prefix + suffix > song.size()) return false
        target.parentFile?.mkdirs()
        java.io.FileOutputStream(target).channel.use { out ->
            transfer(song, 0, step.prefix, out)
            FileInputStream(part).channel.use { transfer(it, 0, it.size(), out) }
            transfer(song, song.size() - suffix, suffix, out)
            out.force(true)
        }
        return FileInputStream(target).channel.use { sha256(it) } == step.shaBefore
    }

    private fun transfer(
        from: java.nio.channels.FileChannel,
        start: Long,
        length: Long,
        to: java.nio.channels.FileChannel,
    ) {
        var position = start
        val end = start + length
        while (position < end) {
            val moved = from.transferTo(position, end - position, to)
            if (moved <= 0) throw IOException("short read at $position")
            position += moved
        }
    }

    /** The `.lrc` goes back to what it was, then the step and its part go. */
    private fun finish(song: Song, step: UndoStep) {
        try {
            val own = files.findLrc(lrcPlacement(song))?.takeIf { it.ownedByApp }
            when (step.lrc) {
                LrcChange.CREATED -> own?.let { files.deleteLrc(it.uri) }
                LrcChange.CHANGED -> own?.let { files.updateLrc(it.uri, step.lrcText.orEmpty()) }
                LrcChange.NONE -> Unit
            }
        } catch (e: Exception) {
            Log.w(TAG, "the .lrc of ${song.uri} could not be taken back: $e")
        }
        steps.deleteUndone(step.id)
        step.part?.let(parts::delete)
    }

    /**
     * Keeps the stamp the undo left as the app's own (SPEC-undo, 4), read after the descriptor is
     * closed, as after a write.
     */
    private suspend fun keepStamp(uri: Uri, before: FileStamp?): FileStamp? {
        var after: FileStamp? = null
        for (attempt in 1..STAMP_TRIES) {
            val now = files.stamp(uri) ?: break
            after = now
            if (now != before) break
            if (attempt < STAMP_TRIES) settle(STAMP_RETRY_MS)
        }
        stamps.keep(uri, after)
        return after
    }

    private companion object {
        const val TAG = "TiggidyLibrary"
        const val STAMP_TRIES = 4
        const val STAMP_RETRY_MS = 250L
    }
}

/**
 * The real taker, on the app's files; [working] says whether the alignment is at work, and
 * [takingBack] tells `pipeline`'s memory of an undo before it changes the file, [moved]
 * `identify`'s the stamps before and after it (the library knows neither).
 */
fun undoTaker(
    context: Context,
    takingBack: (Uri) -> Unit,
    moved: (Uri, FileStamp, FileStamp) -> Unit,
    files: MediaFiles = MediaStoreFiles(context),
    working: () -> Boolean,
): UndoTaker {
    val db = QueueDatabase.shared(context)
    val safety = File(context.filesDir, "safety")
    val undo = File(context.filesDir, "undo")
    return UndoTaker(
        files,
        UndoSteps(db),
        UndoParts(undo) { allocatableBytes(context, undo) },
        SafetyCopies(safety) { allocatableBytes(context, safety) },
        SafetyRows(db),
        SongQueue(db),
        settleWrites = {
            writeGuard(context).restoreInterrupted(MediaStoreFiles(context)) { delay(it) }
        },
        takingBack = takingBack,
        moved = moved,
        busy = { LibraryRun.isRunning() || working() },
    )
}
