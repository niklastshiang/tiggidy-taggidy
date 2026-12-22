package ng.tshia.tiggidytaggidy.shell.status

import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The status card's state holder (SPEC-status 5). It reads the facts on [io] and resolves them when
 * the list says what it holds ([listChanged]), when [refresh] is asked (a plug or network change,
 * the minute's tick) and whenever [triggers] emit (a run's end, the run's progress). It only reads:
 * it starts no job, posts no notification and writes no file (SPEC-status 6).
 */
class StatusController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val reader: StatusReader,
    private val now: () -> Long = System::currentTimeMillis,
    triggers: Flow<Unit> = emptyFlow(),
) {
    /** What the list holds: whether the index has a song, whether a blocking notice shows. */
    private data class ListFacts(
        val songsPresent: Boolean,
        val blocked: Boolean,
        val timing: Boolean,
        val hearing: Boolean,
        val ownerWaits: Int,
    )

    private val list = MutableStateFlow<ListFacts?>(null)
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val current = MutableStateFlow<StatusCardState?>(null)

    /** The card to show; null while the list has no song and before the first reading. */
    val state: StateFlow<StatusCardState?> = current.asStateFlow()

    init {
        scope.launch {
            for (request in requests) {
                val facts = list.value ?: continue
                current.value = if (facts.songsPresent) resolve(facts) else null
            }
        }
        scope.launch { triggers.collect { refresh() } }
    }

    /** The list was built: [songsPresent], whether a [blocked] notice shows, [timing] a song. */
    fun listChanged(
        songsPresent: Boolean,
        blocked: Boolean,
        timing: Boolean,
        hearing: Boolean = false,
        ownerWaits: Int = 0,
    ) {
        val facts = ListFacts(songsPresent, blocked, timing, hearing, ownerWaits)
        if (list.value == facts) return
        list.value = facts
        refresh()
    }

    /** Reads the facts again, soon. */
    fun refresh() {
        requests.trySend(Unit)
    }

    private suspend fun resolve(facts: ListFacts): StatusCardState =
        withContext(io) {
            try {
                StatusResolver.resolve(
                    reader.read(facts.blocked, facts.timing, facts.hearing, facts.ownerWaits),
                    now(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TiggidyShell", "the status card could not be read: $e", e)
                StatusCardState.CannotTell
            }
        }
}
