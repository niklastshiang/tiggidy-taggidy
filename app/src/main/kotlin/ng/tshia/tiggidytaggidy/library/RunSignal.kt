package ng.tshia.tiggidytaggidy.library

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * The one signal inside the app's process that says a run is over: a run of the job ends, or the
 * alignment service finishes a song (SPEC-app-shell, *The index*). The open screens collect [ended]
 * and read their state again; a process without a screen has no collector and loses nothing. The
 * index is already refreshed when it fires: the run's row listener and `IndexingLibrary` write it
 * before the run reports back.
 */
object RunSignal {
    private val signal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Fires after a run ended or a song was finished; nothing is replayed to a late collector. */
    val ended: SharedFlow<Unit> = signal.asSharedFlow()

    /** Reports that a run ended or a song was finished. */
    fun emit() {
        signal.tryEmit(Unit)
    }
}
