package ng.tshia.tiggidytaggidy.pipeline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the service does with a song: its lyrics are timed, or its genre is heard (SPEC-status 13).
 */
enum class AligningKind {
    ALIGNING,
    HEARING,
}

/**
 * The song being aligned or heard: song [n] of [m], [title], with [done] of [total] steps finished;
 * [uri] is the song's, so that its own screen can tell (SPEC-expressive-look, 6); [kind] says
 * which.
 */
data class AligningNow(
    val title: String,
    val n: Int,
    val m: Int,
    val done: Int,
    val total: Int,
    val uri: String? = null,
    val kind: AligningKind = AligningKind.ALIGNING,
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
        // A song that is heard for its genre is published with its kind: it is not "timed"
        // (SPEC-status 13).
        AlignmentProgress.set(AligningNow(title, n, m, 0, 0, uri, AligningKind.HEARING))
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
