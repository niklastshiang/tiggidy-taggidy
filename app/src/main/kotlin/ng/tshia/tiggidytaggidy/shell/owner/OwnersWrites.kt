package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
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

    private val latest = MutableStateFlow<OwnersNote?>(null)

    /** The last owner's write, for the list's line; null before the first. */
    val last: StateFlow<OwnersNote?> = latest.asStateFlow()

    fun tell(note: OwnersNote) {
        latest.value = note
    }

    /** The newest write of [song] was taken back: a line about that song is no longer true. */
    fun takenBack(song: Uri) {
        latest.update { note -> note.takeIf { it?.uri != song } }
    }
}
