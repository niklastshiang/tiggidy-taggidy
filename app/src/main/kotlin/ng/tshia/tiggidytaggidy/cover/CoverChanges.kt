package ng.tshia.tiggidytaggidy.cover

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What became of the cover the owner chose for the song named [song] (SPEC-cover 13). */
data class CoverChangeNote(val song: String, val change: CoverChange)

/**
 * The owner's cover writes, for the whole process: they run in [scope], which outlives the song
 * view they were started from, and the list shows the [last] one in one line.
 */
object CoverChanges {
    /** Where an owner's write runs: not the view's scope, which ends as the view is left. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val latest = MutableStateFlow<CoverChangeNote?>(null)

    /** The last owner's write, for the list's line; null before the first. */
    val last: StateFlow<CoverChangeNote?> = latest.asStateFlow()

    fun tell(note: CoverChangeNote) {
        latest.value = note
    }
}
