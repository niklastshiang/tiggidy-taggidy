package ng.tshia.tiggidytaggidy.shell.status

import ng.tshia.tiggidytaggidy.library.RunPhase
import ng.tshia.tiggidytaggidy.library.RunProgressNow
import ng.tshia.tiggidytaggidy.library.RunReason
import ng.tshia.tiggidytaggidy.shell.owner.PassState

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

/** Whether the lookups of the automatic runs may use the network there is (SPEC-work-offline 7). */
enum class LookupsNow {
    /** They may. */
    ALLOWED,

    /** They wait for a network without a data limit. */
    WAIT,

    /** As [WAIT], and those of a run the owner starts may use the network there is. */
    WAIT_BUT_A_TAP_HELPS,

    /** Any network will do, and there is none. */
    OFFLINE,
}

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
    /** The service hears a song for its genre (state 4). */
    val hearing: Boolean = false,
    /** How many songs have suggestions while the owner answers them (manual mode); else 0. */
    val ownerWaits: Int = 0,
    /** The doors of the outside services (state 7). */
    val doors: Known<Doors> = Known.Value(Doors()),
    /** What the last service run ended with, a `LoopEnd` name; null: no such row. */
    val lastServiceEnd: Known<String?> = Known.Value(null),
    /** The charge is at the floor or under it and the phone is not charging (state 9). */
    val lowWithoutCharger: Known<Boolean> = Known.Value(false),
    /** The charge in whole percent. */
    val batteryPercent: Known<Int> = Known.Value(100),
    /** What the passes for write grants say (SPEC-status 2g). */
    val pass: PassState = PassState.NoneYet,
    /** The songs that wait for the app, the notification's count (states 12 and 13). */
    val waitingForApp: Known<Int> = Known.Value(0),
    /** The app may ask for write grants: the permission to manage media is held. */
    val mayAsk: Known<Boolean> = Known.Value(false),
    val pluggedIn: Known<Boolean>,
    /** The songs with work left, from [ng.tshia.tiggidytaggidy.library.songsWithWorkLeft]. */
    val workLeft: Known<Int>,
    /** The songs among [workLeft] that only wait for lyrics models that are missing (state 15). */
    val waitingForModels: Known<Int> = Known.Value(0),
    /** The songs among [workLeft] that wait for a lookup (SPEC-work-offline 3). */
    val networkWaiting: Known<Int> = Known.Value(0),
    /** The songs among [networkWaiting] that have work for the charger too. */
    val networkAndCharger: Known<Int> = Known.Value(0),
    /**
     * The run for the lookups that waits is the owner's: it needs a network and no charger
     * (SPEC-work-offline 4). False also when the jobs cannot be read.
     */
    val lookupsWithoutCharger: Boolean = false,
    /** Whether the lookups may use the network there is now. */
    val lookups: Known<LookupsNow>,
    /** One of the library's jobs is enqueued and waits to start. */
    val jobWaits: Known<Boolean>,
    /** The follow-up of a stretch waits to start (2d). */
    val continuationWaits: Known<Boolean>,
    /** The end of the journal's last job row; null when the journal has none. */
    val lastLooked: Known<Long?>,
    /** The next time of the periodic job, when it is enqueued; null when none is said. */
    val nextLookAt: Long? = null,
    /** The time of the retry that waits at the charger, while the phone is plugged in. */
    val retryAt: Long? = null,
) {
    /** The next run that goes on with the songs and asks a silent service again (7, 14). */
    val nextAskAt: Long?
        get() = listOfNotNull(nextLookAt, retryAt).minOrNull()
}

/**
 * The outside services that did not answer ([closed]: their names, in the order of the services),
 * the songs whose lyrics wait for LRCLIB, and the songs that are due for a service (SPEC-status 7).
 */
data class Doors(
    val closed: List<String> = emptyList(),
    val lyricsWaiting: Int = 0,
    val due: Int = 0,
)

/** When the app asks a service that did not answer again (SPEC-status 7, the third blank). */
sealed interface AsksAgain {
    data class InMinutes(val minutes: Int) : AsksAgain

    data object WhenCharging : AsksAgain

    data object NewSongOrTap : AsksAgain
}

/** What the card says (SPEC-status 2); [Done] is the state in which the card is hidden. */
sealed interface StatusCardState {
    /** State 1. */
    data object Paused : StatusCardState

    /** State 2: [total] null: the bar has no value; [reasons]: why the songs are in the run. */
    data class Working(
        val done: Int,
        val total: Int?,
        val reasons: Map<RunReason, Int> = emptyMap(),
    ) : StatusCardState

    /** State 3: the list's progress card says it, with its own numbers. */
    data object Timing : StatusCardState

    /** State 4: the list's progress card says it, in its hearing form. */
    data object Listening : StatusCardState

    /** State 9. */
    data class StoppedAtLowBattery(val percent: Int, val songs: Int) : StatusCardState

    /** State 7: [service] did not answer and [songs] wait for it. */
    data class ServiceSilent(val service: String, val songs: Int, val again: AsksAgain) :
        StatusCardState

    /** State 8: [songs] have suggestions that wait for the owner. */
    data class WaitingForOwner(val songs: Int) : StatusCardState

    /** State 12: a pass asks Android for the write access of [songs]. */
    data class GettingWriteAccess(val songs: Int) : StatusCardState

    /** State 13: Android did not give the write access of [songs]. */
    data class SongsCannotBeWritten(val songs: Int) : StatusCardState

    /**
     * State 5, with [alsoNetwork] 5 and 6 together. [lookupsGoOn]: the lookups that are left need
     * no charger, so the card does not name them and [songs] are the others (SPEC-work-offline 7).
     */
    data class WaitingForCharger(
        val songs: Int,
        val alsoNetwork: Boolean,
        val lookupsGoOn: Boolean = false,
    ) : StatusCardState

    /**
     * State 6. [tapHelps]: "Start now" would look up on the network there is; [offline]: any
     * network will do, there is none.
     */
    data class WaitingForNetwork(
        val songs: Int,
        val tapHelps: Boolean = false,
        val offline: Boolean = false,
    ) : StatusCardState

    /** State 10: [lastLooked] is null without a journal row; [nextInMinutes] only when said. */
    data class Done(val lastLooked: Long?, val nextInMinutes: Int?) : StatusCardState

    /**
     * State 14: [songs] have work left, the phone is plugged in and nothing runs or waits for a
     * condition; [nextInMinutes]: the next run, only when said.
     */
    data class ShortBreak(val songs: Int, val nextInMinutes: Int?) : StatusCardState

    /** State 15: [songs] wait for their times, and the lyrics' models are not on the phone. */
    data class ModelsMissing(val songs: Int) : StatusCardState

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
        if (facts.hearing) return StatusCardState.Listening
        val waitingForApp = (facts.waitingForApp as? Known.Value)?.value ?: 0
        gettingWriteAccess(facts, waitingForApp)?.let {
            return it
        }
        // What no run and no charger brings on is not promised for one: state 15 says it.
        val forModels = (facts.waitingForModels as? Known.Value)?.value ?: 0
        val songs = (facts.workLeft as? Known.Value)?.value?.minus(forModels)?.takeIf { it > 0 }
        stoppedAtLowBattery(facts, songs)?.let {
            return it
        }
        val charger = songs != null && facts.pluggedIn.isFalse()
        val waiting = networkWait(facts)
        if (songs != null && charger) return atTheCharger(facts, songs, waiting)
        if (songs != null && waiting != null) return waiting
        val doors = (facts.doors as? Known.Value)?.value
        silent(facts, doors, now)?.let {
            return it
        }
        if (facts.ownerWaits > 0) return StatusCardState.WaitingForOwner(facts.ownerWaits)
        val refused = (facts.pass as? PassState.Ended)?.left ?: 0
        if (refused > 0 && waitingForApp > 0) {
            return StatusCardState.SongsCannotBeWritten(waitingForApp)
        }
        shortBreak(facts, songs, doors, now)?.let {
            return it
        }
        if (
            forModels > 0 &&
                songs == null &&
                facts.workLeft is Known.Value &&
                facts.runLock.isFalse()
        ) {
            return StatusCardState.ModelsMissing(forModels)
        }
        // "All in tune" also needs the count of the songs that wait for the app (W2).
        if (
            facts.runLock.isFalse() &&
                doors != null &&
                songs == null &&
                facts.workLeft is Known.Value &&
                facts.waitingForModels is Known.Value &&
                facts.waitingForApp == Known.Value(0)
        ) {
            return StatusCardState.Done(
                (facts.lastLooked as? Known.Value)?.value,
                minutes(facts.nextLookAt, now),
            )
        }
        return StatusCardState.CannotTell
    }

    /**
     * State 14: songs are left and the phone is plugged in, but no run is going (a service that did
     * not answer is let in again before the next run asks it). Every fact that could name another
     * reason is read; one that is not leaves state 11.
     */
    private fun shortBreak(
        facts: StatusFacts,
        songs: Int?,
        doors: Doors?,
        now: Long,
    ): StatusCardState.ShortBreak? {
        val read =
            listOf(
                facts.waitingForApp,
                facts.waitingForModels,
                facts.networkWaiting,
                facts.lookups,
                facts.jobWaits,
                facts.continuationWaits,
            )
        if (songs == null || doors == null || read.any { it is Known.Unknown }) return null
        if (!facts.pluggedIn.isTrue() || !facts.runLock.isFalse()) return null
        return StatusCardState.ShortBreak(songs, minutes(facts.nextAskAt, now))
    }

    /** State 5, and 6 when the songs left wait for nothing but lookups that need no charger. */
    private fun atTheCharger(
        facts: StatusFacts,
        songs: Int,
        waiting: StatusCardState.WaitingForNetwork?,
    ): StatusCardState {
        // Songs with other work go on at the charger, whatever the network.
        val both = (facts.networkAndCharger as? Known.Value)?.value ?: 0
        val others = songs - (waiting?.songs ?: 0) + both
        return when {
            waiting == null -> StatusCardState.WaitingForCharger(songs, alsoNetwork = false)
            !facts.lookupsWithoutCharger -> {
                val alsoNetwork = !waiting.offline && others <= 0
                StatusCardState.WaitingForCharger(songs, alsoNetwork)
            }
            others <= 0 -> waiting
            else ->
                StatusCardState.WaitingForCharger(others, alsoNetwork = false, lookupsGoOn = true)
        }
    }

    /**
     * State 12: a pass asks Android for write access, or the app has just come to the front, the
     * permission to manage media is held and no pass has ended yet (the pass starts within the
     * first moments).
     */
    private fun gettingWriteAccess(facts: StatusFacts, songs: Int): StatusCardState? {
        if (songs <= 0) return null
        val beforeThePass = facts.pass == PassState.NoneYet && facts.mayAsk.isTrue()
        return if (facts.pass == PassState.Going || beforeThePass) {
            StatusCardState.GettingWriteAccess(songs)
        } else {
            null
        }
    }

    /** State 6: songs wait for a lookup that may not use the network there is, and a job waits. */
    private fun networkWait(facts: StatusFacts): StatusCardState.WaitingForNetwork? {
        val songs = (facts.networkWaiting as? Known.Value)?.value ?: 0
        val lookups = (facts.lookups as? Known.Value)?.value ?: return null
        return if (facts.jobWaits.isTrue()) networkWait(songs, lookups) else null
    }

    /** State 2: the lock is held by a run, or the follow-up of its stretch waits to start. */
    private fun working(facts: StatusFacts): StatusCardState.Working? {
        val progress = facts.progress
        val running = facts.runLock.isTrue() && progress.phase != null
        val gap = facts.continuationWaits.isTrue()
        if (!running && !gap) return null
        // Before the hand-over, and with nothing to hand over, there is no total (2b).
        val total = progress.total?.takeIf { progress.phase != RunPhase.LOOKING && it > 0 }
        return StatusCardState.Working(
            progress.done,
            total?.coerceAtLeast(progress.done),
            if (total == null) emptyMap() else progress.reasons,
        )
    }

    /** State 9: the service stopped at the floor, the phone is still unplugged and at the floor. */
    private fun stoppedAtLowBattery(facts: StatusFacts, songs: Int?): StatusCardState? {
        val stopped = (facts.lastServiceEnd as? Known.Value)?.value == LOW_BATTERY_END
        val percent = (facts.batteryPercent as? Known.Value)?.value
        if (songs == null || percent == null || !stopped) return null
        if (!facts.pluggedIn.isFalse() || !facts.lowWithoutCharger.isTrue()) return null
        return StatusCardState.StoppedAtLowBattery(percent, songs)
    }

    /** State 7: a door is closed with songs due for it, or songs wait for LRCLIB's answer. */
    private fun silent(facts: StatusFacts, doors: Doors?, now: Long): StatusCardState? {
        if (doors == null) return null
        val waiting =
            when {
                doors.closed.isNotEmpty() -> doors.due + doors.lyricsWaiting
                else -> doors.lyricsWaiting
            }
        if (waiting == 0) return null
        val again =
            minutes(facts.nextAskAt, now)?.let { AsksAgain.InMinutes(it) }
                ?: if (facts.pluggedIn.isFalse()) AsksAgain.WhenCharging else AsksAgain.NewSongOrTap
        return StatusCardState.ServiceSilent(doors.closed.firstOrNull() ?: LRCLIB, waiting, again)
    }

    /** The time until [at] in whole minutes, rounded up; only a time ahead (rule 8). */
    private fun minutes(at: Long?, now: Long): Int? =
        at?.takeIf { it > now }?.let { ((it - now + 59_999) / 60_000).toInt() }

    /** The name of `LoopEnd.BATTERY_LOW`, as the journal keeps it. */
    private const val LOW_BATTERY_END = "BATTERY_LOW"
    private const val LRCLIB = "LRCLIB"
}

/** The wait of [songs] for a network their lookups may use; null when none of them waits. */
internal fun networkWait(songs: Int, lookups: LookupsNow): StatusCardState.WaitingForNetwork? =
    if (songs <= 0 || lookups == LookupsNow.ALLOWED) null
    else
        StatusCardState.WaitingForNetwork(
            songs,
            tapHelps = lookups == LookupsNow.WAIT_BUT_A_TAP_HELPS,
            offline = lookups == LookupsNow.OFFLINE,
        )
