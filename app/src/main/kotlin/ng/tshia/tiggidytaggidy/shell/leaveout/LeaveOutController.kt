package ng.tshia.tiggidytaggidy.shell.leaveout

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.library.LeftOut
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.MediaIndex
import ng.tshia.tiggidytaggidy.library.MediaStoreSource
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.shell.index.songIndexer

/** What leaving out and taking back in touch (SPEC-leave-out 2, 3 and 6). */
class LeaveOutSources(
    val leftOut: LeftOut,
    /** The songs per folder now ([ng.tshia.tiggidytaggidy.library.MediaSource.folders]). */
    val folders: () -> Map<String, Int>?,
    /** Queues what came back in ([MediaIndex.readAgain]); the songs queued. */
    val readAgain: () -> List<Song>,
    /** The song left the app's scope: its index row goes, with what goes with it. */
    val drop: suspend (Uri) -> Unit,
    /** The song is new to the index. */
    val index: suspend (Song) -> Unit,
    /** One run of the job, as "Start over" asks for it. */
    val startRun: () -> Unit,
    /** The screens read again. */
    val changed: () -> Unit,
)

/**
 * The owner's taps on what is left out (SPEC-leave-out), from the page and from a song's menu: the
 * choice is kept first, and what follows from it, which each of them returns to be run after it, is
 * only tidying up that the next refresh or scan does as well when it fails here.
 */
class LeaveOut(private val sources: LeaveOutSources) {
    /**
     * The switch of the folder [path] at the top goes off; its exceptions stay (SPEC-folders 4).
     */
    fun topOut(path: String) = dropAll(sources.leftOut.leaveOutFolder(path))

    /** Leaves the folders [paths] out, with everything in them (SPEC-folders 5). */
    fun folders(paths: Collection<String>) = dropAll(sources.leftOut.settleOut(paths))

    /** Leaves [song] out. */
    fun song(song: LeftOutSong) = dropAll(sources.leftOut.leaveOutSong(song))

    /** The switch of the folder [path] at the top goes on; its exceptions stay. */
    fun topBack(path: String): suspend () -> Unit {
        sources.leftOut.takeInFolder(path)
        return ::bringBack
    }

    /** Takes the folders [paths] in, with everything in them (SPEC-folders 5). */
    fun foldersBack(paths: Collection<String>): suspend () -> Unit {
        sources.leftOut.settleIn(paths)
        return ::bringBack
    }

    /** Takes the song at [uri] back in. */
    fun songBack(uri: Uri): suspend () -> Unit {
        sources.leftOut.takeInSong(uri)
        return ::bringBack
    }

    private fun dropAll(gone: List<Uri>): suspend () -> Unit = {
        following("the index rows of left-out songs") { gone.forEach { sources.drop(it) } }
        sources.changed()
    }

    private suspend fun bringBack() {
        following("the songs that came back in") {
            val back = sources.readAgain()
            back.forEach { sources.index(it) }
            // Also when none was found: a volume that could not be read is read by the run.
            sources.startRun()
        }
        sources.changed()
    }

    private suspend fun following(what: String, work: suspend () -> Unit) {
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TiggidyLeaveOut", "$what are left to the next refresh: $e", e)
        }
    }
}

/** The state holder of the page "Folders" (SPEC-folders 7 to 11, SPEC-leave-out 13). */
class LeaveOutController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val sources: LeaveOutSources,
) {
    private val leaveOut = LeaveOut(sources)
    private val shown = MutableStateFlow<LeaveOutState?>(null)

    /** What the page shows; null until the first read. */
    val state: StateFlow<LeaveOutState?> = shown.asStateFlow()

    private val turn = Mutex()
    private var counts: Map<String, Int>? = null

    /** The end of what follows from the last tap; what follows from the next one waits for it. */
    private var tidied: Job = Job().apply { complete() }

    /** Reads the folders and what is left out, when the page comes to the front. */
    fun reload() = inTurn {
        counts = sources.folders()
        show()
    }

    /** The switch of the folder [path] at the top: [on], the app works on it. */
    fun setTop(path: String, on: Boolean) = tap {
        if (on) leaveOut.topBack(path) else leaveOut.topOut(path)
    }

    /** The folders [paths] and everything in them: [on], the app works on them. */
    fun setFolders(paths: Collection<String>, on: Boolean) = tap {
        if (on) leaveOut.foldersBack(paths) else leaveOut.folders(paths)
    }

    /** "Bring back" of the song at [uri]. */
    fun bringBack(uri: Uri) = tap { leaveOut.songBack(uri) }

    /**
     * One tap to its end, also when the page is left meanwhile. The page shows the choice as soon
     * as it is kept, and the next tap is taken then: what follows from [choose] takes seconds for a
     * folder of hundreds of songs, and goes on behind it, in the order of the taps.
     */
    private fun tap(choose: () -> suspend () -> Unit) = scope.launch {
        withContext(NonCancellable + io) {
            val done = Job()
            var follows: suspend () -> Unit = {}
            val before = turn.withLock {
                val kept =
                    try {
                        follows = choose()
                        true
                    } catch (e: Exception) {
                        Log.w("TiggidyLeaveOut", "the choice could not be kept: $e", e)
                        false
                    }
                show(failed = !kept)
                tidied.also { tidied = done }
            }
            try {
                before.join()
                follows()
            } finally {
                done.complete()
            }
        }
    }

    private fun inTurn(work: suspend () -> Unit) = scope.launch {
        withContext(NonCancellable + io) { turn.withLock { work() } }
    }

    private fun show(failed: Boolean = false) {
        shown.value =
            leaveOutState(counts, sources.leftOut.choices())
                .copy(songs = sources.leftOut.songs(), failed = failed)
    }
}

/** "Leave out this song" of a song's view; a choice that cannot be kept leaves the song listed. */
suspend fun leaveSongOut(context: Context, song: LeftOutSong) {
    try {
        LeaveOut(leaveOutSources(context)).song(song)()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("TiggidyLeaveOut", "the song could not be left out: $e", e)
    }
}

/** Leaving out on the real queue, media index and index. */
fun leaveOutSources(context: Context): LeaveOutSources {
    val app = context.applicationContext
    val database = QueueDatabase.shared(app)
    val media = MediaStoreSource(app)
    val index = MediaIndex(media, SongQueue(database))
    val indexer = songIndexer(app)
    return LeaveOutSources(
        leftOut = LeftOut(database),
        folders = media::folders,
        readAgain = { index.readAgain() },
        drop = indexer::remove,
        index = { indexer.update(it) },
        startRun = {
            LibraryScheduler(WorkManager.getInstance(app)).enqueueFollowUp(ExistingWorkPolicy.KEEP)
        },
        changed = RunSignal::emit,
    )
}
