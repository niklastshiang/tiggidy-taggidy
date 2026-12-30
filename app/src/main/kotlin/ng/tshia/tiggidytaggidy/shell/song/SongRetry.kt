package ng.tshia.tiggidytaggidy.shell.song

import android.database.SQLException
import android.net.Uri
import android.util.Log
import androidx.core.database.sqlite.transaction
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.duplicates.SoundPrintMemory
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.pipeline.OwnersLyrics
import ng.tshia.tiggidytaggidy.pipeline.OwnersWords
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.tempo.TempoMemory

/** What became of the owner's "Start over" (SPEC-standings 21, 22). */
sealed interface StartedOver {
    /**
     * The memories are forgotten and the song is queued, in one commit; the follow-up run was asked
     * for after it. [waitsForCharger]: the phone is not plugged in, and the job hands songs over
     * only while it is.
     */
    data class Done(val waitsForCharger: Boolean = false) : StartedOver

    /** The file is not what the view showed (changed, or the view is behind): nothing was done. */
    data object Changed : StartedOver

    /** The file is gone, or cannot be opened for the moment: nothing was done. */
    data object Gone : StartedOver

    /**
     * A write of the job or the service, an undo or another tap holds the song: nothing was done. A
     * look or a timing that is only going on does not (review fix F3: its end gives way to the tap,
     * see [ng.tshia.tiggidytaggidy.library.Restarts]).
     */
    data object Busy : StartedOver

    /** The database could not keep it: the transaction was rolled back, nothing was done. */
    data object NoRoom : StartedOver

    /**
     * Something else went wrong before the commit (an error the code did not expect): the
     * transaction was rolled back and nothing was done. What follows the commit cannot end here (it
     * is caught), so "nothing was changed" is true (review fix F8).
     */
    data object Failed : StartedOver
}

/**
 * Start over, once called Retry (SPEC-standings D): clears the song's memory in `pipeline`,
 * `identify`, `cover`, `tempo`, `loudness`, `quality` and `genre-mood`, drops the suggestions that
 * wait and the covers the swipe found (SPEC-identify rule 8, SPEC-cover rules 11 and 13, SPEC-tempo
 * rule 10, SPEC-genre-mood 11, SPEC-quality-check 5, SPEC-more-tags 11), queues the song again in
 * `library`'s queue (its origin stays, so new songs still go before existing ones) and asks for one
 * run of the job, with the job's own constraints. The owner's noes stay. The song then reads
 * "queued" until that run has handled it. The screen offers it only where
 * [SongState.rememberedMisses].
 */
class SongRetry(
    private val library: Library,
    private val database: QueueDatabase,
    private val memory: PipelineMemory,
    private val identities: IdentityMemory,
    private val covers: CoverMemory,
    private val tempos: TempoMemory,
    private val qualities: QualityMemory,
    private val genreMoods: GenreMoodMemory,
    private val coversFound: CoversFound,
    private val suggestions: Suggestions,
    private val queue: SongQueue,
    /** Starts the follow-up run of the job, once, after the commit (SPEC-standings 12). */
    private val followUp: () -> Unit,
    private val held: (Uri, () -> Unit) -> Boolean,
    private val pluggedIn: () -> Boolean = { true },
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val loudness: LoudnessMemory = LoudnessMemory(database),
    private val prints: SoundPrintMemory = SoundPrintMemory(database),
    private val ownLyrics: OwnersLyrics = OwnersLyrics(database),
    /** What he said the song is goes, too. */
    private val words: OwnersWords = OwnersWords.PROCESS,
) {
    /**
     * Starts [song] over for the view that showed [shown] (SPEC-standings 20 to 22): under the
     * song's claim ([held]; a song that is held ends as [StartedOver.Busy] and nothing changes),
     * and only when the file is still the one the view showed. **Nothing is forgotten on the word
     * of a view that may be behind:** the file's stamp is read now; gone or unreadable is
     * [StartedOver.Gone], a different one [StartedOver.Changed], and nothing is changed in either.
     *
     * Then the memories of the song, the suggestions that wait and the song's place in the queue
     * change in **one transaction** on the queue database, which holds every store (a database
     * error rolls it back: [StartedOver.NoRoom]); the noes are not touched. The covers the swipe
     * found go after the commit (their pictures are files), and the follow-up run is asked for
     * after the claim, once; a failure of that call is logged and changes nothing, because the song
     * is queued: the next run of the job takes it. The tap writes no file and asks for no write
     * access, in either mode: the run it starts writes, as for any song.
     */
    suspend fun startOver(song: Song, shown: FileStamp): StartedOver =
        // Once begun, a tap is carried to its end, as every tap of the owner is.
        withContext(NonCancellable + io) {
            var answer: StartedOver = StartedOver.Busy
            val ran = held(song.uri) { answer = underClaim(song, shown) }
            if (!ran) return@withContext StartedOver.Busy
            (answer as? StartedOver.Done)?.let {
                startFollowUp()
                it.copy(waitsForCharger = !pluggedInOrNot())
            } ?: answer
        }

    private fun pluggedInOrNot(): Boolean =
        try {
            pluggedIn()
        } catch (e: Exception) {
            Log.w(TAG, "the plug could not be read, the note says the run starts at once: $e", e)
            true
        }

    private fun startFollowUp() {
        try {
            followUp()
        } catch (e: Exception) {
            Log.w(TAG, "the follow-up run could not be asked for, the song stays queued: $e", e)
        }
    }

    private fun underClaim(song: Song, shown: FileStamp): StartedOver {
        val now =
            try {
                library.openForReading(song).use { it.stamp }
            } catch (e: IllegalStateException) {
                return StartedOver.Gone
            } catch (e: IOException) {
                return StartedOver.Gone
            }
        if (now != shown) return StartedOver.Changed
        // What the file holds is only taken from a row of this very file.
        val row = SongIndex(database).get(song.uri)?.takeIf { it.stamp == now }
        try {
            database.writableDatabase.transaction {
                words.drop(song.uri)
                memory.forget(song.uri)
                ownLyrics.forgetMisses(song.uri)
                row?.let { ownLyrics.forgetUndone(song.uri, it.plainText) }
                identities.forget(song.uri)
                covers.forget(song.uri)
                tempos.forget(song.uri)
                loudness.forget(song.uri)
                qualities.forget(song.uri)
                prints.forget(song.uri)
                genreMoods.forget(song.uri)
                // The suggestions go and are brought anew; the owner's noes stay (SPEC-standings
                // 20, SPEC-suggestions 9): a no is taken back only by the owner's tap on that item.
                suggestions.forget(song.uri)
                // A song the queue does not know would never be looked at: nothing is changed.
                if (queue.requeueIn(this, song.uri) == 0) throw NotInTheQueue()
            }
        } catch (e: NotInTheQueue) {
            Log.w(TAG, "${song.uri} is not in the queue, nothing is changed")
            return StartedOver.Gone
        } catch (e: SQLException) {
            Log.w(TAG, "start over for ${song.uri} could not be kept, nothing is changed: $e", e)
            return StartedOver.NoRoom
        }
        // After the commit nothing may throw into a note that says nothing was changed (review fix
        // F8): the song is queued; what is left over is taken by the next sweep and the next run.
        try {
            coversFound.drop(song.uri)
        } catch (e: Exception) {
            Log.w(TAG, "the covers found for ${song.uri} could not be dropped: $e", e)
        }
        try {
            // The pictures of the suggestions that went with the commit: files, so after it.
            suggestions.sweep()
        } catch (e: Exception) {
            Log.w(TAG, "the pictures of ${song.uri} could not be swept: $e", e)
        }
        return StartedOver.Done()
    }

    /** Rolls the transaction back: the song has no row in the queue (review fix F4). */
    private class NotInTheQueue : RuntimeException()

    private companion object {
        const val TAG = "TiggidyStartOver"
    }
}
