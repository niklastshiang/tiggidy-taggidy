package ng.tshia.tiggidytaggidy.pipeline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongSink

/** What the job does for one song, in the order it does it (SPEC-studio-view 3). */
enum class WorkStep {
    /** The check of the file, its tempo, its loudness and its mood, while the phone charges. */
    QUALITY,
    BPM,
    LOUDNESS,
    MOOD,
    LYRICS,
    TAGS,
    COVER,
    GENRE,

    /** The song's one write, or what is kept in its place as suggestions. */
    SAVE,
}

/** How a step of the song in hand stands. */
enum class StepState {
    PLANNED,
    RUNNING,
    FOUND,
    NOTHING,

    /** A service did not answer: the step is due in a later run. */
    LATER,

    /** The lookup waits for a network it may use (SPEC-work-offline 2). */
    NO_NETWORK;

    companion object {
        /** The state of a lookup that found something, or is still due for the reason [later]. */
        fun of(found: Boolean, later: String?): StepState =
            when {
                found -> FOUND
                later == null -> NOTHING
                ServiceBreaker.isNetworkWait(later) -> NO_NETWORK
                later.endsWith(ServiceBreaker.NO_CONNECTION) -> NO_NETWORK
                else -> LATER
            }
    }
}

/** The [song] the job has in hand and its [steps], in the order of [WorkStep]. */
data class SongInHand(
    val song: Song,
    val startedAt: Long,
    val steps: Map<WorkStep, StepState> = emptyMap(),
    val outcome: Outcome = Outcome.UNCHANGED,
)

/** What became of a song's file. */
enum class Outcome {
    UNCHANGED,
    WRITTEN,

    /** The manual mode: what was found waits as suggestions. */
    SUGGESTED,
}

/** A song the job is through with. */
data class EndedSong(val song: Song, val startedAt: Long, val endedAt: Long, val outcome: Outcome)

/**
 * The song the job works on and the ones it ended last, for the view behind the status card
 * (SPEC-studio-view 3, 5). It is told by the steps themselves and tells them nothing: no step reads
 * it. It lives in the process and in no table, and nothing of it is logged (SPEC-status 10). What a
 * step says while no song is in hand is dropped, so the same steps can serve the owner's lookup
 * with a holder of their own that shows nowhere.
 */
class SongAtWork(private val now: () -> Long = System::currentTimeMillis) {
    private val hand = MutableStateFlow<SongInHand?>(null)
    private val lately = MutableStateFlow<List<EndedSong>>(emptyList())

    /** The song in hand; null between two songs and while no run works. */
    val current: StateFlow<SongInHand?> = hand.asStateFlow()

    /** The last [KEPT] songs the job ended in this process, the newest first. */
    val ended: StateFlow<List<EndedSong>> = lately.asStateFlow()

    /** [step] will come for the song in hand; a step that has begun stays as it is. */
    fun plan(step: WorkStep) = change { if (step in it) it else it + (step to StepState.PLANNED) }

    /** [step] runs now. */
    fun begin(step: WorkStep) = change { it + (step to StepState.RUNNING) }

    /** [step] came to [state]. */
    fun end(step: WorkStep, state: StepState) = change { it + (step to state) }

    /** [step] was planned and will not come: it is not shown any more. */
    fun drop(step: WorkStep) = change { steps ->
        if (steps[step] == StepState.PLANNED) steps - step else steps
    }

    /** What became of the song's file. */
    fun file(outcome: Outcome) = hand.update { it?.copy(outcome = outcome) }

    private fun change(steps: (Map<WorkStep, StepState>) -> Map<WorkStep, StepState>) =
        hand.update {
            it?.copy(steps = steps(it.steps).toSortedMap())
        }

    /** Hands [song] to [sink] and holds it meanwhile, however the sink ends. */
    private suspend fun holding(song: Song, sink: SongSink): SinkResult {
        hand.value = SongInHand(song, now())
        try {
            val result = sink.process(song)
            hand.value
                ?.takeIf { isThrough(result, it.outcome) }
                ?.let { ended ->
                    val row = EndedSong(song, ended.startedAt, now(), ended.outcome)
                    lately.update { before ->
                        (listOf(row) + before.filter { it.song.uri != song.uri }).take(KEPT)
                    }
                }
            return result
        } finally {
            hand.value = null
        }
    }

    /** Not with a song whose lookups wait for a network, unless something went into it already. */
    private fun isThrough(result: SinkResult, outcome: Outcome) =
        when (result) {
            SinkResult.DONE,
            SinkResult.SKIPPED -> true
            SinkResult.WAITS_FOR_NETWORK -> outcome != Outcome.UNCHANGED
            SinkResult.NOT_READY,
            SinkResult.IO_ERROR,
            SinkResult.WAITS -> false
        }

    /** [sink] with the song it has in hand shown here. */
    fun showing(sink: SongSink): SongSink = SongSink { holding(it, sink) }

    companion object {
        const val KEPT = 5

        /** The holder of the job in this process. */
        val shared = SongAtWork()
    }
}
