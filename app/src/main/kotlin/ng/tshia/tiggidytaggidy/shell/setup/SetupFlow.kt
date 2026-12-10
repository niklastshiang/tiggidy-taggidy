package ng.tshia.tiggidytaggidy.shell.setup

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ng.tshia.tiggidytaggidy.models.ModelGroup
import ng.tshia.tiggidytaggidy.shell.index.IndexScan
import ng.tshia.tiggidytaggidy.shell.index.ScanProgress
import ng.tshia.tiggidytaggidy.shell.index.ScanResult

/** Where the setup is. */
sealed interface SetupState {
    /**
     * One of the steps, shown with the state of every step: [statuses] are the steps that apply, in
     * order, and [index] points at the current one. [grapheneOs] adds the hints for GrapheneOS (its
     * own dialog comes first for the media permission; Storage Scopes does not work with this app).
     */
    data class AtStep(val statuses: List<StepStatus>, val index: Int, val grapheneOs: Boolean) :
        SetupState {
        /** The current step. */
        val current: StepStatus
            get() = statuses[index]
    }

    /** After the last step: the first scan reads every song ([SetupFlow.scanProgress]). */
    data object Scanning : SetupState

    /** The setup is over; the list follows. */
    data object Done : SetupState
}

/** The first scan as the setup needs it. */
interface FirstScan {
    /** How far the scan is; null while it does not run. */
    val progress: StateFlow<ScanProgress?>

    /** Reads every song once; returns when the index holds them all. */
    suspend fun run(): ScanResult
}

/** [IndexScan] as the setup's [FirstScan]. */
fun IndexScan.asFirstScan(): FirstScan =
    object : FirstScan {
        override val progress = this@asFirstScan.progress

        override suspend fun run() = this@asFirstScan.run()
    }

/**
 * The setup's steps (SPEC-app-shell, *First start*), as a state holder without Compose. Every step
 * has its state read from [facts]; [reread] reads again when the app returns to the step; a step
 * can be skipped ([advance] moves on whatever the state); after two refusals of a runtime dialog
 * the step's fix becomes the app's settings page; after the last step the first scan runs and the
 * setup is over. Which steps are still unmet afterwards is [statuses], which the list's notices
 * read too.
 */
class SetupFlow(
    private val facts: () -> SetupFacts,
    private val store: SetupStore,
    private val scan: FirstScan,
    private val skipGenreMood: () -> Unit = {},
    private val giveConsent: (ModelGroup) -> Unit,
) {
    private var step = SetupStep.entries.first()
    private val state =
        MutableStateFlow<SetupState>(if (store.finished) SetupState.Done else atStep())

    /** Where the setup is. */
    val current: StateFlow<SetupState> = state.asStateFlow()

    /** The first scan's progress ("Reading songs: 312 of 724"). */
    val scanProgress: StateFlow<ScanProgress?> = scan.progress

    /** The state of every step that applies, read now. */
    fun statuses(): List<StepStatus> = stepStatuses(facts(), store::refusals)

    /** Reads every state again; call it when the app returns to the screen. */
    fun reread() {
        if (state.value is SetupState.AtStep) state.value = atStep()
    }

    /**
     * Skip or continue: moves on to the next step whether or not the current one is met; after the
     * last one the first scan runs and the setup ends. Returns how the scan ended, null while
     * another step follows.
     */
    suspend fun advance(): ScanResult? {
        if (state.value !is SetupState.AtStep) return null
        val here = atStep()
        // Skipping the genre-and-mood step is an answer: the list does not ask again (rule 10).
        if (here.current.step == SetupStep.GENRE_MOOD_MODELS && !here.current.met) skipGenreMood()
        val next = here.statuses.getOrNull(here.index + 1)
        if (next != null) {
            step = next.step
            state.value = atStep()
            return null
        }
        state.value = SetupState.Scanning
        val result = scan.run()
        store.finished = true
        state.value = SetupState.Done
        return result
    }

    /**
     * The runtime dialog of the current step came back: when the permission is still missing, that
     * was a refusal, and after the second one the step's fix is the settings page.
     */
    fun dialogReturned() {
        val here = state.value as? SetupState.AtStep ?: return
        val status = stepStatuses(facts()).first { it.step == here.current.step }
        if (!status.met && here.current.fix is Fix.RequestPermission) {
            store.recordRefusal(status.step)
        }
        reread()
    }

    /** The user agreed to the download of [group]'s models; the other group has its own consent. */
    fun consent(group: ModelGroup) {
        giveConsent(group)
        reread()
    }

    private fun atStep(): SetupState.AtStep {
        val read = facts()
        val statuses = stepStatuses(read, store::refusals)
        // A step that stopped applying (the Network step once granted) gives way to the next one.
        val index = statuses.indexOfFirst { it.step.ordinal >= step.ordinal }.coerceAtLeast(0)
        step = statuses[index].step
        return SetupState.AtStep(statuses, index, read.permissions.grapheneOs)
    }
}
