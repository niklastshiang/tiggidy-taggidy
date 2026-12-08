package ng.tshia.tiggidytaggidy.shell.cleanup

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.library.LibraryRun
import ng.tshia.tiggidytaggidy.library.WriteResult

/** How far the clean-up of several songs is. */
sealed interface CleanUpState {
    /** None was started, or its result was seen. */
    data object Idle : CleanUpState

    /** Song [n] of [total], [title], is being written; [stopping]: it is the last one. */
    data class Running(
        val n: Int,
        val total: Int,
        val title: String,
        val stopping: Boolean = false,
    ) : CleanUpState

    /** A run of the job or the alignment was at work: nothing was done. */
    data object Busy : CleanUpState

    /** [cleaned] songs were written, [not] says why others were not and how many. */
    data class Done(val cleaned: Int, val not: Map<WriteResult, Int> = emptyMap()) : CleanUpState
}

/**
 * The clean-up of one or several songs, one after the other, for the whole process
 * (SPEC-lyrics-cleanup 14 to 16): it goes on in [scope] when its page is left, [stop] ends it after
 * the song at hand, and a process that ends leaves the songs not reached as they were. Nothing is
 * done while the job or the alignment ([aligning]) is at work; a run of the job that starts
 * meanwhile waits for the end.
 */
class CleanUpRun(
    private val scope: CoroutineScope,
    private val clean: suspend (SongToClean) -> WriteResult,
    private val aligning: () -> Boolean,
    /** The clean-up of all songs is a run of its own, taken back in one go (SPEC-undo, 5). */
    private val newRun: () -> Unit,
    /** Tells the open screens that songs changed. */
    private val signal: () -> Unit,
) {
    private val now = MutableStateFlow<CleanUpState>(CleanUpState.Idle)

    /** How far it is. */
    val state: StateFlow<CleanUpState> = now.asStateFlow()

    /** Cleans [songs] as a run of their own; nothing happens while one is going on. */
    fun start(songs: List<SongToClean>) {
        val first = songs.firstOrNull() ?: return
        val begin = CleanUpState.Running(1, songs.size, first.heading)
        val before = now.value
        if (before is CleanUpState.Running || !now.compareAndSet(before, begin)) return
        scope.launch {
            var end: CleanUpState = CleanUpState.Busy
            try {
                exclusively {
                    newRun()
                    cleanAll(songs)
                }
                    ?.let { end = it }
            } finally {
                now.value = end
                signal()
            }
        }
    }

    /** Cleans one song from its own view; null while other work is going on. */
    suspend fun cleanOne(song: SongToClean): WriteResult? = exclusively {
        clean(song)
    }
        .also { signal() }

    /** The song at hand is the last one. */
    fun stop() = now.update { if (it is CleanUpState.Running) it.copy(stopping = true) else it }

    /** The result was seen. */
    fun seen() = now.update { it as? CleanUpState.Running ?: CleanUpState.Idle }

    private suspend fun cleanAll(songs: List<SongToClean>): CleanUpState.Done {
        val results = mutableListOf<WriteResult>()
        for ((i, song) in songs.withIndex()) {
            if ((now.value as? CleanUpState.Running)?.stopping == true) break
            now.update {
                if (it is CleanUpState.Running) it.copy(n = i + 1, title = song.heading) else it
            }
            results += clean(song)
        }
        val (cleaned, not) = results.partition { it == WriteResult.WRITTEN }
        return CleanUpState.Done(cleaned.size, not.groupingBy { it }.eachCount())
    }

    private suspend fun <T : Any> exclusively(work: suspend () -> T): T? =
        if (aligning()) null else LibraryRun.inPlaceOfARun(work)
}
