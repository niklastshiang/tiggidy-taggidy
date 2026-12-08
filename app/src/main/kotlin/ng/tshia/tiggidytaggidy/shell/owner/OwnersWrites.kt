package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What became of the owner's change to the song [uri], named [song] (SPEC-cover 13, SPEC-explicit
 * 5).
 */
data class OwnersNote(val uri: Uri, val song: String, val result: OwnersResult)

/**
 * A cover the owner chose, with its [picture]. Until it is [written] the list shows it in any case,
 * afterwards only as long as a row still has the small cover called [instead].
 */
class ChosenCover(
    val picture: ImageBitmap,
    val written: Boolean = false,
    private val instead: String? = null,
) {
    /** Whether a row shows this and not its small cover [name]; [loaded] says that one is read. */
    fun goesBefore(name: String?, loaded: Boolean): Boolean =
        !written || name == instead || (name != null && !loaded)
}

/**
 * The owner's writes, for the whole process: they run in [scope], which outlives the song view they
 * were started from, and the list shows the [last] one.
 */
object OwnersWrites {
    /** Where an owner's write runs: not the view's scope, which ends as the view is left. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val turn = Mutex()

    /**
     * Runs [write], a write the owner asked for (a change on leaving, a clean-up, a take-back),
     * after the one before it: each then finds the song as the last one left it.
     */
    suspend fun <T> inTurn(write: suspend () -> T): T = turn.withLock { write() }

    private val chosen = MutableStateFlow<Map<Uri, ChosenCover>>(emptyMap())

    /** The covers the owner chose, for the list to show until it has them from the files. */
    val covers: StateFlow<Map<Uri, ChosenCover>> = chosen.asStateFlow()

    /** The owner left [song] with [picture] as its cover; those written before are let go. */
    fun coverChosen(song: Uri, picture: ImageBitmap) {
        chosen.update { all -> all.filterValues { !it.written } + (song to ChosenCover(picture)) }
    }

    /** [picture] is in the file and the index; the small cover before was called [instead]. */
    fun coverWritten(song: Uri, picture: ImageBitmap, instead: String?) {
        chosen.update { all ->
            if (all[song]?.picture !== picture) all
            else all + (song to ChosenCover(picture, written = true, instead = instead))
        }
    }

    /**
     * [picture] did not get into the file, or the list has the file's own by now: [picture] is let
     * go, and the list shows the file's cover.
     */
    fun letCoverGo(song: Uri, picture: ImageBitmap) {
        chosen.update { all -> if (all[song]?.picture !== picture) all else all - song }
    }

    private val latest = MutableStateFlow<OwnersNote?>(null)

    /** The last owner's write, for the list's line; null before the first. */
    val last: StateFlow<OwnersNote?> = latest.asStateFlow()

    fun tell(note: OwnersNote) {
        latest.value = note
    }

    /**
     * The newest write of [song] was taken back: a line about that song, or its cover, is no longer
     * true.
     */
    fun takenBack(song: Uri) {
        latest.update { note -> note.takeIf { it?.uri != song } }
        chosen.update { it - song }
    }
}
