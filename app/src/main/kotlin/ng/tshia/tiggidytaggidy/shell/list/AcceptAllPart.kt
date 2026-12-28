package ng.tshia.tiggidytaggidy.shell.list

import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllState
import ng.tshia.tiggidytaggidy.shell.owner.Started

/** What the tap on "Accept all" came to when it did not begin a run (every answer is shown). */
enum class AcceptAllNote {
    /** A run is at work: it is the one run, nothing was begun. */
    ALREADY_RUNNING,

    /** Nothing that fills or mends waits any more (at the question, or at the start). */
    NOTHING_TO_WRITE,

    /** The run could not be begun (the disk or the database); nothing is left of it. */
    COULD_NOT_START,

    /** The numbers could not be read. */
    COULD_NOT_ASK,

    /** The run is not the last one any more (or wrote nothing): nothing was taken back. */
    RUN_NOT_LAST,
}

/** The question before taking back a run of "Accept all": which run, and how many songs. */
data class TakeBackAsk(val run: Long, val songs: Int)

/** The answer of a start that began no run, or null when it began one. */
internal fun Started.note(): AcceptAllNote? =
    when (this) {
        is Started.Run -> null
        Started.AlreadyRunning -> AcceptAllNote.ALREADY_RUNNING
        Started.NothingToWrite -> AcceptAllNote.NOTHING_TO_WRITE
        Started.Failed -> AcceptAllNote.COULD_NOT_START
    }

/**
 * "Accept all" as the list shows it (SPEC-suggestions 10, app-shell-75): the [run] at work or the
 * last one that ended and was not dismissed yet, the [question] with the true numbers while the
 * owner is asked, whether a [cancelling] is under way, and the [note] of a tap that began nothing.
 */
data class AcceptAllPart(
    val run: AcceptAllState? = null,
    val question: AcceptAllNumbers? = null,
    val cancelling: Boolean = false,
    val note: AcceptAllNote? = null,
    /** The question "Take back the last run?" for the ended [run], while it is asked. */
    val takeBack: TakeBackAsk? = null,
    /**
     * The songs of the run [takeBack] asks about, as the dialog lists them; null while they are
     * being read (the dialog says so and cannot be confirmed yet). An empty list when the read
     * failed: the sentence and the buttons stand, the take-back itself still checks the run.
     */
    val takeBackList: List<RunRow>? = null,
) {
    /** A run is at work. */
    val working: Boolean
        get() = run != null && run.end == null

    /** A run has ended and waits for the owner to dismiss what is said of it. */
    val ended: Boolean
        get() = run?.end != null
}
