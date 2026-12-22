package ng.tshia.tiggidytaggidy.shell.status

import ng.tshia.tiggidytaggidy.library.RunPhase
import ng.tshia.tiggidytaggidy.library.RunProgressNow

/**
 * A fact the card needs, read or not (SPEC-status 4): a source that throws, or answers that it
 * cannot say, gives [Unknown], and a state whose condition needs it does not hold.
 */
sealed interface Known<out T> {
    data class Value<out T>(val value: T) : Known<T>

    data object Unknown : Known<Nothing>
}

/** True only when the fact is read and is true. */
internal fun Known<Boolean>.isTrue(): Boolean = (this as? Known.Value)?.value == true

/** True only when the fact is read and is false. */
internal fun Known<Boolean>.isFalse(): Boolean = (this as? Known.Value)?.value == false

/** What the card is built from (SPEC-status 2, 4); every field is read, none is guessed. */
data class StatusFacts(
    /** A notice with a requirement that stops every run is shown (state 1). */
    val blocked: Boolean,
    /** A run of the job, or work in its place, holds the lock. */
    val runLock: Known<Boolean>,
    /** The run's progress holder (2a to 2d). */
    val progress: RunProgressNow,
    /** The service has a song to time (state 3). */
    val timing: Boolean = false,
    val pluggedIn: Known<Boolean>,
    /** The songs with work left, from [ng.tshia.tiggidytaggidy.library.songsWithWorkLeft]. */
    val workLeft: Known<Int>,
    /** A network without a data limit is there. */
    val unmetered: Known<Boolean>,
    /** One of the library's jobs is enqueued and waits to start. */
    val jobWaits: Known<Boolean>,
    /** The follow-up of a stretch waits to start (2d). */
    val continuationWaits: Known<Boolean>,
    /** The end of the journal's last job row; null when the journal has none. */
    val lastLooked: Known<Long?>,
    /** The next time of the periodic job, when it is enqueued; null when none is said. */
    val nextLookAt: Long? = null,
)

/** What the card says (SPEC-status 2); [Done] is the state in which the card is hidden. */
sealed interface StatusCardState {
    /** State 1. */
    data object Paused : StatusCardState

    /** State 2: [total] null: the bar has no value. */
    data class Working(val done: Int, val total: Int?) : StatusCardState

    /** State 3: the list's progress card says it, with its own numbers. */
    data object Timing : StatusCardState

    /** State 5, with [alsoNetwork] 5 and 6 together. */
    data class WaitingForCharger(val songs: Int, val alsoNetwork: Boolean) : StatusCardState

    /** State 6. */
    data class WaitingForNetwork(val songs: Int) : StatusCardState

    /** State 10: [lastLooked] is null without a journal row; [nextInMinutes] only when said. */
    data class Done(val lastLooked: Long?, val nextInMinutes: Int?) : StatusCardState

    /** State 11. */
    data object CannotTell : StatusCardState
}

/** The first state that holds, in the order of SPEC-status 2 and 3. */
object StatusResolver {
    fun resolve(facts: StatusFacts, now: Long): StatusCardState {
        if (facts.blocked) return StatusCardState.Paused
        working(facts)?.let {
            return it
        }
        if (facts.timing) return StatusCardState.Timing
        val songs = (facts.workLeft as? Known.Value)?.value?.takeIf { it > 0 }
        val charger = songs != null && facts.pluggedIn.isFalse()
        val network = songs != null && facts.jobWaits.isTrue() && facts.unmetered.isFalse()
        if (songs != null && (charger || network)) {
            return if (network && !charger) StatusCardState.WaitingForNetwork(songs)
            else StatusCardState.WaitingForCharger(songs, alsoNetwork = network)
        }
        if (facts.runLock.isFalse() && (facts.workLeft as? Known.Value)?.value == 0) {
            return StatusCardState.Done(
                (facts.lastLooked as? Known.Value)?.value,
                minutes(facts, now),
            )
        }
        return StatusCardState.CannotTell
    }

    /** State 2: the lock is held by a run, or the follow-up of its stretch waits to start. */
    private fun working(facts: StatusFacts): StatusCardState.Working? {
        val progress = facts.progress
        val running = facts.runLock.isTrue() && progress.phase != null
        val gap = facts.continuationWaits.isTrue() && facts.unmetered.isTrue()
        if (!running && !gap) return null
        // Before the hand-over, and with nothing to hand over, there is no total (2b).
        val total = progress.total?.takeIf { progress.phase != RunPhase.LOOKING && it > 0 }
        return StatusCardState.Working(progress.done, total?.coerceAtLeast(progress.done))
    }

    /** The periodic job's next look in whole minutes, rounded up; only a time ahead (rule 8). */
    private fun minutes(facts: StatusFacts, now: Long): Int? =
        facts.nextLookAt?.takeIf { it > now }?.let { ((it - now + 59_999) / 60_000).toInt() }
}
