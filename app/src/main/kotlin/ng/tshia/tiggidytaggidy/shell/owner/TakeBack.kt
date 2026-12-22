package ng.tshia.tiggidytaggidy.shell.owner

import android.database.SQLException
import android.net.Uri
import android.util.Log
import androidx.core.database.sqlite.transaction
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.pipeline.AskAgain

/**
 * What became of the owner's tap on "Suggest it after all" for one declined item (SPEC-standings 9,
 * 15).
 */
sealed interface WayBack {
    /**
     * The no of [item] is gone, what held its suggestion back is forgotten for the stamp the view
     * showed, and the song is queued: all in one commit. The follow-up run comes after it.
     */
    data class Done(val item: SuggestionItem) : WayBack

    /**
     * The no was gone already (a second tap, or one given for what the file said before): nothing
     * was done.
     */
    data object AlreadyGone : WayBack

    /** The file is not what the view showed (changed, or the view is behind): nothing was done. */
    data object Changed : WayBack

    /** The file is gone, or cannot be opened for the moment: nothing was done. */
    data object Gone : WayBack

    /** The job, the service, an undo or another tap holds the song: nothing was done, tap again. */
    data object Busy : WayBack

    /**
     * The database could not keep it (no room): the transaction was rolled back, nothing was done.
     */
    data object NoRoom : WayBack
}

/**
 * "Suggest it after all" for one declined item of one song (SPEC-standings 9, 10, 14, 15): the
 * owner's no for that item is taken back, and only that one, under the song's claim (the one
 * "Accept" and "Decline all" take: the job, the service, an undo and another tap hold the same).
 *
 * **Nothing is deleted on the word of a view that may be behind.** The file's stamp is read now and
 * compared with the stamp of the view that showed the line; different is [WayBack.Changed], gone is
 * [WayBack.Gone] (and so is a file that cannot be opened for the moment: nothing is known about
 * it), a claim that is taken is [WayBack.Busy]; nothing is changed in any of them.
 *
 * **One transaction** on the queue database, which holds every store: the no of the item whose
 * `file_said` is what the view showed ([Declined.takeBackIn]; 0 rows is [WayBack.AlreadyGone] and
 * nothing else is done), what holds that item's suggestion back for the view's stamp
 * ([AskAgain.forItem]) and the song's place in the queue ([SongQueue.requeueIn]) go together or not
 * at all; a database error rolls it back ([WayBack.NoRoom]). A kill before the commit changes
 * nothing, after it the no is gone and the song is queued: nothing waits on the follow-up run to
 * stay true. The tap writes no file, asks for no write access and changes no media row.
 */
class TakeBack(
    private val library: Library,
    private val database: QueueDatabase,
    private val queue: SongQueue,
    private val askAgain: AskAgain,
    /** Runs a block while no write of the song can begin; false when one is going on. */
    private val held: (Uri, () -> Unit) -> Boolean,
    /** Where the file and database work runs. */
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * Takes back the no for [item] of [song] that was given while the file said [fileSaid] (what
     * the view showed), for the view that held [shown].
     */
    suspend fun takeBack(
        song: Song,
        shown: FileStamp,
        item: SuggestionItem,
        fileSaid: String,
    ): WayBack =
        // Once begun, a tap is carried to its end, as every tap of the owner is.
        withContext(NonCancellable + io) {
            var answer: WayBack = WayBack.Busy
            val ran = held(song.uri) { answer = underClaim(song, shown, item, fileSaid) }
            if (ran) answer else WayBack.Busy
        }

    private fun underClaim(
        song: Song,
        shown: FileStamp,
        item: SuggestionItem,
        fileSaid: String,
    ): WayBack {
        val now =
            try {
                library.openForReading(song).use { it.stamp }
            } catch (e: IllegalStateException) {
                return WayBack.Gone
            } catch (e: IOException) {
                return WayBack.Gone
            }
        if (now != shown) return WayBack.Changed
        return try {
            val deleted =
                database.writableDatabase.transaction {
                    val gone = Declined.takeBackIn(this, song.uri, item, fileSaid)
                    if (gone > 0) {
                        askAgain.forItem(song.uri, shown, item)
                        queue.requeueIn(this, song.uri)
                    }
                    gone
                }
            if (deleted > 0) WayBack.Done(item) else WayBack.AlreadyGone
        } catch (e: SQLException) {
            Log.w(TAG, "the no of ${song.uri} could not be taken back, nothing is changed: $e", e)
            WayBack.NoRoom
        }
    }

    private companion object {
        const val TAG = "TiggidyTakeBack"
    }
}
