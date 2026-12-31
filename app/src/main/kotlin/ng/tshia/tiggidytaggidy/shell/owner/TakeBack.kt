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
import ng.tshia.tiggidytaggidy.library.NoOf
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.pipeline.AskAgain

/**
 * What became of the owner's tap on "Suggest it after all" for one declined item (SPEC-standings 9,
 * 15).
 */
sealed interface WayBack {
    /**
     * The no of [item] is gone, what held its suggestion back is forgotten for the stamp the view
     * showed, and the song is queued: all in one commit; the follow-up run was asked for after it.
     * [waitsForCharger]: the phone is not plugged in, and the job hands songs over only while it
     * is, so the song's turn comes with the next charge.
     */
    data class Done(
        val item: SuggestionItem,
        val waitsForCharger: Boolean = false,
        /**
         * The suggestion of [item] was kept (a no hides a waiting suggestion, it does not delete
         * it): with the no gone it shows again at once, and nothing has to be looked for. The note
         * says so and promises no later run (review fix F18).
         */
        val suggestionBack: Boolean = false,
        /**
         * The app leaves the song alone (it failed, or the owner took its change back), so no run
         * would look for [item]: the note says so and names "Start over" (review fix F22).
         */
        val leftAlone: Boolean = false,
    ) : WayBack

    /**
     * The no was gone already (a second tap, or one given for what the file said before): nothing
     * was done.
     */
    data object AlreadyGone : WayBack

    /** The file is not what the view showed (changed, or the view is behind): nothing was done. */
    data object Changed : WayBack

    /**
     * The file is gone, or cannot be opened for the moment, or the queue does not know the song any
     * more (it would never be looked at): nothing was done.
     */
    data object Gone : WayBack

    /**
     * A write of the job or the service, an undo or another tap holds the song: nothing was done,
     * tap again. A look or a timing that is only going on does not hold it (review fix F3).
     */
    data object Busy : WayBack

    /**
     * The database could not keep it (no room): the transaction was rolled back, nothing was done.
     */
    data object NoRoom : WayBack

    /**
     * Something else went wrong before the commit (an error the code did not expect): the
     * transaction was rolled back and nothing was done. Nothing after the commit can end here (the
     * follow-up call and the reading of the plug are caught), so "nothing was changed" is true
     * (review fix F8).
     */
    data object Failed : WayBack
}

/**
 * "Suggest it after all" for one declined item of one song (SPEC-standings 9, 10, 14, 15): the
 * owner's no for that item is taken back, and only that one, under the song's claim (the one
 * "Accept" and "Decline all" take: a write of the job or the service, an undo and another tap hold
 * the same; a look or a timing that goes on does not, and its end gives way to this tap through the
 * song's counter, [SongQueue.requeueIn], review fix F3).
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
 * stay true. The follow-up run is asked for once, after the commit and the claim, and only for
 * [WayBack.Done]; a failure of that call is logged and changes nothing (the song is queued). The
 * tap writes no file, asks for no write access and changes no media row.
 */
class TakeBack(
    private val library: Library,
    private val database: QueueDatabase,
    private val queue: SongQueue,
    private val askAgain: AskAgain,
    /** The waiting suggestions: whether the one of the item is still there (review fix F18). */
    private val suggestions: Suggestions,
    /** Runs a block while no write of the song can begin; false when one is going on. */
    private val held: (Uri, () -> Unit) -> Boolean,
    /** Starts the follow-up run of the job, once, after the commit (SPEC-standings 12). */
    private val followUp: () -> Unit = {},
    /** Whether the phone is plugged in now: the job hands songs over only then. */
    private val pluggedIn: () -> Boolean = { true },
    /** Whether the job leaves the song alone at this stamp: no run looks at it then (F22). */
    private val leftAlone: (Uri, FileStamp) -> Boolean = { _, _ -> false },
    /**
     * Judges at once, from what is remembered and without a request, what differs for the song. The
     * view is built again after the tap and would do it a moment later; judged here, the answer
     * does not depend on whether a build came between the commit and the read (SPEC-standings).
     */
    private val judge: (Uri) -> Unit = {},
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
        which: NoOf = NoOf.Every,
    ): WayBack =
        // Once begun, a tap is carried to its end, as every tap of the owner is.
        withContext(NonCancellable + io) {
            var answer: WayBack = WayBack.Busy
            var lookAgain = true
            val ran =
                held(song.uri) {
                    answer = underClaim(song, shown, item, fileSaid, which) { lookAgain = it }
                }
            if (!ran) return@withContext WayBack.Busy
            // After the commit and outside the claim: the song is queued whatever becomes of this
            // call, a kill between the two costs the run's wait and nothing else (rule 15). A
            // suggestion that was kept shows again at once and nothing was forgotten: nothing has
            // to be looked for, so no run is asked for and the note names no charger (F18).
            (answer as? WayBack.Done)?.let { done ->
                if (!lookAgain) return@let done
                startFollowUp()
                // After the commit nothing may throw into a note that says nothing was changed.
                done.copy(waitsForCharger = !pluggedInOrNot())
            } ?: answer
        }

    private fun pluggedInOrNot(): Boolean =
        try {
            pluggedIn()
        } catch (e: Exception) {
            Log.w(TAG, "the plug could not be read, the note says the run starts at once: $e", e)
            true
        }

    /** The run is asked for once; if it cannot be, the next run of the job takes the song. */
    private fun startFollowUp() {
        try {
            followUp()
        } catch (e: Exception) {
            Log.w(TAG, "the follow-up run could not be asked for, the song stays queued: $e", e)
        }
    }

    private fun underClaim(
        song: Song,
        shown: FileStamp,
        item: SuggestionItem,
        fileSaid: String,
        which: NoOf,
        lookAgain: (Boolean) -> Unit,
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
            var forgot = false
            val deleted =
                database.writableDatabase.transaction {
                    val gone = Declined.takeBackIn(this, song.uri, item, fileSaid, which)
                    if (gone > 0) {
                        forgot = askAgain.forItem(song.uri, shown, item)
                        // A song the queue does not know (its row left with the file, or with the
                        // scope, and the index has not heard of it yet) would never be looked at:
                        // the note would be false, so nothing is changed (review fix F4).
                        if (queue.requeueIn(this, song.uri) == 0) throw NotInTheQueue()
                    }
                    gone
                }
            if (deleted > 0) {
                val alone = isLeftAlone(song.uri, shown)
                judgeNow(song.uri)
                // Read after the commit, under the claim: a kept row of the item that no other no
                // of it hides is the suggestion the view shows again at once.
                val back = suggestionShows(song, shown, item, fileSaid)
                lookAgain(!alone && (forgot || !back))
                WayBack.Done(item, suggestionBack = back, leftAlone = alone && !back)
            } else {
                WayBack.AlreadyGone
            }
        } catch (e: NotInTheQueue) {
            Log.w(TAG, "${song.uri} is not in the queue, nothing is changed")
            WayBack.Gone
        } catch (e: SQLException) {
            Log.w(TAG, "the no of ${song.uri} could not be taken back, nothing is changed: $e", e)
            WayBack.NoRoom
        }
    }

    /**
     * Whether the song is left alone. It runs after the commit, so nothing may throw: a read that
     * fails is "no", as if the song were any other.
     */
    private fun isLeftAlone(uri: Uri, shown: FileStamp): Boolean =
        try {
            leftAlone(uri, shown)
        } catch (e: Exception) {
            Log.w(TAG, "whether $uri is left alone could not be read: $e", e)
            false
        }

    /** [judge], after the commit: a failure is logged, and the run looks for the item instead. */
    private fun judgeNow(uri: Uri) =
        try {
            judge(uri)
        } catch (e: Exception) {
            Log.w(TAG, "what differs for $uri could not be judged: $e", e)
        }

    /**
     * Whether the suggestion of [item] waits for the file as the view showed it ([shown]) and no no
     * of the item that holds while the file says [fileSaid] hides it. A read that fails is "no":
     * the note then promises the run, which is true whether or not a suggestion was kept.
     */
    private fun suggestionShows(song: Song, shown: FileStamp, item: SuggestionItem, said: String) =
        try {
            suggestions.has(song.uri, shown, item) &&
                !Declined(database).holds(song.uri, item, said)
        } catch (e: SQLException) {
            Log.w(TAG, "the waiting suggestion of ${song.uri} could not be read: $e", e)
            false
        }

    /** Rolls the transaction back: the song has no row in the queue (review fix F4). */
    private class NotInTheQueue : RuntimeException()

    private companion object {
        const val TAG = "TiggidyTakeBack"
    }
}
