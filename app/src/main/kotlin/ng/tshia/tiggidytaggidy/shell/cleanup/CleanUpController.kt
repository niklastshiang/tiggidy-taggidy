package ng.tshia.tiggidytaggidy.shell.cleanup

import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The page "Clean up lyrics": the [songs] found (null while the index is looked through), those the
 * owner [unticked], and how far the clean-up is ([run]).
 */
data class CleanUpView(
    val songs: List<SongToClean>?,
    val unticked: Set<Uri>,
    val run: CleanUpState,
) {
    /** The songs the button cleans. */
    val ticked: List<SongToClean>
        get() = songs.orEmpty().filter { it.uri !in unticked }
}

/**
 * The page's state holder (SPEC-lyrics-cleanup 12, 15 and 16), without Compose: [find] looks the
 * index through off the main thread, when the page comes to the front and when [run], which lives
 * as long as the process, has ended.
 */
class CleanUpController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val find: () -> List<SongToClean>,
    private val run: CleanUpRun,
) {
    private val found = MutableStateFlow<List<SongToClean>?>(null)
    private val unticked = MutableStateFlow<Set<Uri>>(emptySet())
    private val looks = Channel<Unit>(Channel.CONFLATED)

    /** What the page draws. */
    val state: StateFlow<CleanUpView> =
        combine(found, unticked, run.state, ::CleanUpView)
            .stateIn(
                scope,
                SharingStarted.Eagerly,
                CleanUpView(null, emptySet(), run.state.value),
            )

    init {
        scope.launch { for (look in looks) found.value = withContext(io) { find() } }
        scope.launch {
            run.state.collect {
                // What was found is being changed, or was: the page looks again at the end.
                if (it is CleanUpState.Running || it is CleanUpState.Done) found.value = null
                if (it !is CleanUpState.Running) looks.trySend(Unit)
            }
        }
    }

    /** The owner opens the page: every song is ticked, and an old result is gone. */
    fun open() {
        unticked.value = emptySet()
        run.seen()
    }

    /** The page is on show: the index may have changed. */
    fun show() {
        if (run.state.value !is CleanUpState.Running) looks.trySend(Unit)
    }

    /** The tick of [song] was set or taken away. */
    fun tick(song: Uri, on: Boolean) = unticked.update { if (on) it - song else it + song }

    /** "Clean up <n> songs". */
    fun start() = run.start(state.value.ticked)

    /** "Stop after this song". */
    fun stop() = run.stop()
}
