package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import android.util.Log
import java.io.FileNotFoundException
import kotlin.coroutines.cancellation.CancellationException
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult

/**
 * What became of a batch the app wanted to write by itself: [outcome] for the songs that went to
 * the library or were refused before (changed, gone), and the songs in [stored], whose plan was
 * kept as suggestions and whose file was not touched (SPEC-suggestions 5).
 */
class SelfOutcome(val outcome: WriteOutcome, val stored: Set<Uri> = emptySet())

/**
 * What the app's own work (the job and the alignment service) is given in place of a [Library]
 * (SPEC-suggestions 5, plan of release 7, "One gate"): it reads, and it writes only through a gate
 * that asks the mode. It is not a [Library], and no [Library] is one, so a place that writes by
 * itself cannot be handed the library's own write by mistake; `MediaLibrary` goes to the owner's
 * taps only (`LibraryCallersTest` lists every holder of it).
 */
interface SelfLibrary {
    /** Opens [song] read-only; the caller closes the result. Throws when the song is gone. */
    fun openForReading(song: Song): OpenedSong

    /**
     * Whether a write to [song] could happen now: the app has its write grant, or, in the manual
     * mode, nothing is written at all and none is needed (SPEC-write-grants 3). Asked before a song
     * is looked up, heard or aligned; it never requests anything.
     */
    fun canWrite(song: Song): Boolean

    /** Writes [batch] by the mode of this moment, or keeps its plan as suggestions. */
    suspend fun write(batch: List<SongResult>): SelfOutcome
}

/**
 * The gate: in [WriteMode.AUTOMATIC] the batch goes to [inner] as release 6 did it; in
 * [WriteMode.MANUAL] no byte and no file is written, not even a request for write access: each
 * song's file is read for its stamp, and when it is the one the plan was made for the plan is kept
 * by [plans]; a file that changed or is gone is told so, as the library would, and nothing is kept
 * for it. The mode is read here, at the moment of the write, not at the start of a run
 * (SPEC-suggestions 5); a write that has begun ends as it began (7). A plan that cannot be kept
 * leaves the song for a later run, like a copy that has no room.
 */
class GatedLibrary(
    private val inner: Library,
    private val mode: () -> WriteMode,
    private val plans: SuggestionPlans,
    /** Runs a block while no write of the song can begin; false when one is going on. */
    private val held: (Uri, () -> Unit) -> Boolean = { _, block ->
        block()
        true
    },
    /**
     * Whether a follow of the song's rows waits at that stamp (a write of the app ended before the
     * media index showed its stamp): the rows at that stamp are about to move, not stale.
     */
    private val followWaits: (Uri, FileStamp) -> Boolean = { _, _ -> false },
    /** Whether the app has the write grant of a song, as the system says now. */
    private val grants: (Song) -> Boolean = { true },
) : SelfLibrary {

    override fun openForReading(song: Song): OpenedSong = inner.openForReading(song)

    override fun canWrite(song: Song): Boolean =
        when (mode()) {
            WriteMode.AUTOMATIC -> grants(song)
            WriteMode.MANUAL -> true
        }

    override suspend fun write(batch: List<SongResult>): SelfOutcome =
        when (mode()) {
            WriteMode.AUTOMATIC -> automatic(batch)
            WriteMode.MANUAL -> store(batch)
        }

    /**
     * The release 6 write, then the bookkeeping of what waits as suggestions (SPEC-suggestions 11
     * to 13): the rows of a song whose file got a new stamp (written, or put back after a failed
     * check) go along to it, and the rows of the stamp of a song found changed go, the caller's
     * stamp only. A database error here is logged and leaves the rows where they are: they are
     * inert for any other stamp.
     */
    private suspend fun automatic(batch: List<SongResult>): SelfOutcome {
        val outcome = inner.write(batch)
        for (result in batch) {
            val uri = result.song.uri
            try {
                outcome.after[uri]?.let { plans.follow(uri, result.stamp, it) }
                if (outcome.results[uri] == WriteResult.CHANGED) plans.dropStale(uri, result.stamp)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the suggestions of $uri did not follow its write: $e", e)
            }
        }
        return SelfOutcome(outcome)
    }

    private fun store(batch: List<SongResult>): SelfOutcome {
        // A bug, not an error of a song: the owner's taps do not come through this gate.
        batch.forEach { SuggestionPlans.requireAutomatic(it) }
        val results = mutableMapOf<Uri, WriteResult>()
        val stored = mutableSetOf<Uri>()
        for (result in batch) {
            val uri = result.song.uri
            // With the song held no write or undo of it can move its stamp or its rows between
            // the look at the file and the store or the drop; a song that is being written is left
            // for a later run, as when a copy has no room (SPEC-suggestions, "races").
            val ran =
                held(uri) {
                    storeOne(result, results, stored)
                }
            if (!ran) {
                Log.w(TAG, "$uri is being written or taken back, its plan is kept in a later run")
                results[uri] = WriteResult.NO_ROOM
            }
        }
        return SelfOutcome(WriteOutcome(results), stored)
    }

    private fun storeOne(
        result: SongResult,
        results: MutableMap<Uri, WriteResult>,
        stored: MutableSet<Uri>,
    ) {
        val uri = result.song.uri
        // Read again inside the store's transaction: the file may change from outside between. A
        // song that is gone says so ([Library.openForReading] throws when the song is gone: an
        // IllegalStateException, or a FileNotFoundException when it vanishes between the index
        // and the open); any other error is a read that failed for now, not a missing file, and
        // leaves the song for a later run (it used to read as gone, which ends the song's turn).
        val current = {
            try {
                inner.openForReading(result.song).use { it.stamp }
            } catch (e: IllegalStateException) {
                Log.i(TAG, "$uri is gone, no suggestions kept: $e")
                null
            } catch (e: FileNotFoundException) {
                Log.i(TAG, "$uri is gone, no suggestions kept: $e")
                null
            }
        }
        try {
            val now = current()
            if (now == null) {
                results[uri] = WriteResult.GONE
                return
            }
            if (now != result.stamp) {
                results[uri] = WriteResult.CHANGED
                dropStale(result)
                return
            }
            when (plans.store(result, current)) {
                Stored.YES -> stored += uri
                Stored.CHANGED -> {
                    results[uri] = WriteResult.CHANGED
                    dropStale(result)
                }
                Stored.GONE -> results[uri] = WriteResult.GONE
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "the suggestions of $uri could not be kept, left for a later run: $e", e)
            results[uri] = WriteResult.NO_ROOM
        }
    }

    /**
     * The caller's stamp is behind: what waits for it goes, what waits for another stays, and what
     * a pending follow is about to move stays too.
     */
    private fun dropStale(result: SongResult) {
        try {
            // A write of the app that ended before the index showed its stamp: these rows are
            // about to move to the stamp the file has now, they are not stale.
            if (followWaits(result.song.uri, result.stamp)) {
                Log.i(TAG, "${result.song.uri}: a follow waits for these rows, they are kept")
                return
            }
            plans.dropStale(result.song.uri, result.stamp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "the suggestions of ${result.song.uri} for a changed file stay: $e", e)
        }
    }

    private companion object {
        const val TAG = "TiggidyPipeline"
    }
}
