package ng.tshia.tiggidytaggidy.shell.list

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllPlan
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllState
import ng.tshia.tiggidytaggidy.shell.owner.Started

/**
 * What the list needs of "Accept all" (SPEC-suggestions 10, library-32), as functions so that a
 * test can give its own or the real ones over built files. Every function that touches the disk or
 * WorkManager is called off the main thread.
 */
class AcceptAllDesk(
    /**
     * The question's plan: what waits now, by song, item and value
     * ([ng.tshia.tiggidytaggidy.shell.owner.askAcceptAll]).
     */
    val ask: () -> AcceptAllPlan,
    /** Begins the run of the plan the owner was shown; blocks (WorkManager is asked). */
    val start: (AcceptAllPlan) -> Started,
    /** "Cancel": the run stops between two songs. */
    val cancel: () -> Unit,
    /** The owner has read how the run ended: its record goes. */
    val dismiss: () -> Unit,
    /** The run as this process sees it, live; null when none was seen. */
    val live: StateFlow<AcceptAllState?>,
    /** The run as its files say it, for a process that began anew; null when none. */
    val stored: () -> AcceptAllState?,
) {
    companion object {
        /** No run, and nothing to ask or start. */
        val NONE =
            AcceptAllDesk(
                ask = { AcceptAllPlan(emptyList(), 0) },
                start = { Started.NothingToWrite },
                cancel = {},
                dismiss = {},
                live = MutableStateFlow(null),
                stored = { null },
            )
    }
}
