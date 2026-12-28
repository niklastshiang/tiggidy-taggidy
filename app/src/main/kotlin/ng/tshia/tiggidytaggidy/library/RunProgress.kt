package ng.tshia.tiggidytaggidy.library

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What a run of the job is doing now (SPEC-status 2a to 2d). */
enum class RunPhase {
    /** The run holds the lock and has not counted its songs. */
    LOOKING,

    /** The run hands songs over. */
    HANDING_OVER,
}

/**
 * The run's progress as the status card reads it: the [phase] (null: no run now), the songs [done]
 * in this stretch and the [total] (null: not known).
 */
data class RunProgressNow(val phase: RunPhase?, val done: Int, val total: Int?)

/**
 * The progress of the job inside the process, for the status card (SPEC-status 2a to 2d): one
 * source with the notification, which is fed the same numbers. It lives in the process and in no
 * table; after a killed process the stretch begins again at 0.
 */
class RunProgress : Progress {
    private val flow = MutableStateFlow(RunProgressNow(null, 0, null))

    /** The progress now; after a run it keeps the last numbers of the stretch, with no phase. */
    val state: StateFlow<RunProgressNow> = flow.asStateFlow()

    /** The songs done in the stretch so far. */
    fun stretchDone(): Int = flow.value.done

    override fun looking(done: Int, handsOver: Boolean) {
        flow.value = RunProgressNow(RunPhase.LOOKING, done, null)
    }

    override fun update(done: Int, total: Int) {
        flow.value = RunProgressNow(RunPhase.HANDING_OVER, done, total)
    }

    /** The run is over: no phase, the last numbers stay for the gap before a continuation. */
    override fun clear() {
        flow.value = flow.value.copy(phase = null)
    }

    companion object {
        /** The process's one holder. */
        val shared = RunProgress()
    }
}

/** Passes everything to both [first] and [second]. */
class ProgressToAll(private val first: Progress, private val second: Progress) : Progress {
    override fun looking(done: Int, handsOver: Boolean) {
        first.looking(done, handsOver)
        second.looking(done, handsOver)
    }

    override fun update(done: Int, total: Int) {
        first.update(done, total)
        second.update(done, total)
    }

    override fun clear() {
        first.clear()
        second.clear()
    }
}
