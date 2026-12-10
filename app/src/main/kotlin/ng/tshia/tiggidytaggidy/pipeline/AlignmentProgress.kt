package ng.tshia.tiggidytaggidy.pipeline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The song being aligned: song [n] of [m], [title], with [done] of [total] steps finished; [uri] is
 * the song's, so that its own screen can tell (SPEC-expressive-look, 6).
 */
data class AligningNow(
    val title: String,
    val n: Int,
    val m: Int,
    val done: Int,
    val total: Int,
    val uri: String? = null,
)

/**
 * The alignment service's progress inside the process, for the app's progress card (SPEC-pipeline,
 * "For app-shell"); null while no song is aligned.
 */
object AlignmentProgress {
    private val state = MutableStateFlow<AligningNow?>(null)

    /** The current song, or null. */
    val now: StateFlow<AligningNow?> = state.asStateFlow()

    internal fun set(value: AligningNow?) {
        state.value = value
    }
}

/** Passes everything to [inner] and publishes the progress in [AlignmentProgress]. */
class PublishingNotice(private val inner: AlignmentNotice) : AlignmentNotice by inner {

    override fun aligning(title: String, n: Int, m: Int, uri: String) {
        AlignmentProgress.set(AligningNow(title, n, m, 0, 0, uri))
        inner.aligning(title, n, m, uri)
    }

    override fun hearing(title: String, n: Int, m: Int, uri: String) {
        // The card says "aligning"; a song that is heard for its genre is not shown as aligned.
        AlignmentProgress.set(null)
        inner.hearing(title, n, m, uri)
    }

    override fun progress(done: Int, total: Int) {
        AlignmentProgress.set(AlignmentProgress.now.value?.copy(done = done, total = total))
        inner.progress(done, total)
    }

    override fun clear() {
        AlignmentProgress.set(null)
        inner.clear()
    }
}
