package ng.tshia.tiggidytaggidy.shell.setup

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.models.ModelGroup
import ng.tshia.tiggidytaggidy.shell.index.IndexScan
import ng.tshia.tiggidytaggidy.shell.index.ScanProgress
import ng.tshia.tiggidytaggidy.shell.index.ScanResult

/** Where the setup is. */
sealed interface SetupState {
    /** Before the steps: "Been here before?", open a backup or begin without (SPEC-backup 18). */
    data object Welcome : SetupState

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
    private val storedMode: () -> WriteMode? = { null },
    private val storeMode: (WriteMode) -> Boolean = { true },
    private val storedExisting: () -> Boolean = { true },
    private val storeExisting: (Boolean) -> Unit = {},
    private val countSongs: () -> Int? = { null },
    private val storedBar: () -> BarChoice = { BarChoice.DEFAULT },
    private val storeBar: (BarChoice) -> Boolean = { true },
    private val storeModelsMetered: (Boolean) -> Unit = {},
    private val followModelSwitch: () -> Unit = {},
    private val io: CoroutineDispatcher = Dispatchers.IO,
    asksForBackup: Boolean = false,
    private val giveConsent: (ModelGroup) -> Unit,
) {
    private var step = SetupStep.entries.first()
    private val state =
        MutableStateFlow(
            when {
                store.finished -> SetupState.Done
                asksForBackup && !store.backupAsked -> SetupState.Welcome
                else -> atStep()
            },
        )

    /** Where the setup is. */
    val current: StateFlow<SetupState> = state.asStateFlow()

    private val mode = MutableStateFlow(storedMode() ?: WriteMode.DEFAULT)

    /**
     * The mode the step shows as chosen: the stored one, else the default. A tap changes only this
     * (the flow outlives a turn of the screen); it is stored when the owner presses Continue.
     */
    val chosenMode: StateFlow<WriteMode> = mode.asStateFlow()

    private val existing = MutableStateFlow(storedExisting())

    /**
     * The mode step's switch "Also work on existing songs": the stored value (on by default). A tap
     * changes only this; Continue stores it (SPEC-says-what-it-does 4).
     */
    val existingOn: StateFlow<Boolean> = existing.asStateFlow()

    /** "Begin without a backup": the steps follow. */
    fun beginWithout() {
        if (state.value != SetupState.Welcome) return
        store.backupAsked = true
        state.value = atStep()
    }

    /**
     * A backup was restored: the steps follow, showing what it brought, without the questions it
     * has answered: the bar, and the mode when it holds one.
     */
    fun beginRestored() {
        if (state.value != SetupState.Welcome) return
        store.barChosen = true
        store.restored = true
        store.backupAsked = true
        mode.value = storedMode() ?: WriteMode.DEFAULT
        existing.value = storedExisting()
        bar.value = storedBar()
        state.value = atStep()
    }

    private val songs = MutableStateFlow<Int?>(null)

    /**
     * How many songs the media store holds in scope, as the last [readSongCount] found it; null
     * while that is not known. Never stored and never taken from the index (rule 3).
     */
    val songCount: StateFlow<Int?> = songs.asStateFlow()

    /** The switch of the mode step was tapped; nothing is stored. */
    fun selectExisting(on: Boolean) {
        existing.value = on
    }

    /**
     * Reads the number of songs again, off the calling thread: when the step opens and when the app
     * returns to the setup. A throw is "do not know", like a missing answer.
     */
    suspend fun readSongCount() {
        songs.value =
            try {
                withContext(io) { countSongs() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
    }

    private val notSaved = MutableStateFlow(false)
    private val confirming = AtomicBoolean(false)

    /** Whether the last "Continue" on the mode step could not store the choice. */
    val modeNotSaved: StateFlow<Boolean> = notSaved.asStateFlow()

    /** A radio of the mode step was tapped; nothing is stored. */
    fun selectMode(selected: WriteMode) {
        mode.value = selected
        notSaved.value = false
    }

    /**
     * Continue on the mode step: stores [chosenMode], then moves on. Does nothing on another step.
     * Until this has stored the choice nothing is written (the store reads as manual while the
     * setup is not finished, SPEC-suggestions 18). When the preferences do not take the choice the
     * step stays and [modeNotSaved] says so; the setup cannot end without a stored choice.
     */
    suspend fun confirmMode(): ScanResult? {
        if (state.value !is SetupState.AtStep) return null
        val here = atStep()
        if (here.current.step != SetupStep.WRITE_MODE) return null
        // A second press while the first is storing does nothing.
        if (!confirming.compareAndSet(false, true)) return null
        try {
            val chosen = mode.value
            val existingChosen = existing.value
            // The preferences are written off the main thread; the screen stays as it is until the
            // choice is stored, and stays if it could not be (nothing is written without a choice).
            // The switch first, then the mode: a mode that cannot be stored keeps the step, and the
            // switch is the owner's choice already and starts nothing (no run before the setup
            // ends).
            if (
                !withContext(io) {
                    storeExisting(existingChosen)
                    storeMode(chosen)
                }
            ) {
                notSaved.value = true
                return null
            }
            notSaved.value = false
            return moveOn(here)
        } finally {
            confirming.set(false)
        }
    }

    private val bar = MutableStateFlow(storedBar())

    /**
     * The bar step's twelve switches as the step shows them: what the settings hold, all on on a
     * fresh install. A tap changes only this; it is stored when the owner presses Continue.
     */
    val chosenBar: StateFlow<BarChoice> = bar.asStateFlow()

    private val barUnsaved = MutableStateFlow(false)

    /** Whether the last "Continue" on the bar step could not store the choice. */
    val barNotSaved: StateFlow<Boolean> = barUnsaved.asStateFlow()

    /** A switch of the bar step was tapped ([BarItem.COVER] is "Fill in missing covers"). */
    fun selectBar(item: BarItem, on: Boolean) {
        bar.value = bar.value.with(item, on)
        barUnsaved.value = false
    }

    /** The switch "Improve existing covers" of the bar step was tapped. */
    fun selectCoverImprove(on: Boolean) {
        bar.value = bar.value.copy(improve = on)
        barUnsaved.value = false
    }

    /**
     * Continue on the bar step: stores the twelve switches in one write and the answer
     * (`bar_chosen`), then moves on. Does nothing on another step. Allowed with every switch off.
     * The step stays and [barNotSaved] says so when the preferences do not take the choice. Writes
     * no run, no download and no consent; the model steps' consent is its own.
     */
    suspend fun confirmBar(): ScanResult? {
        if (state.value !is SetupState.AtStep) return null
        val here = atStep()
        if (here.current.step != SetupStep.BAR) return null
        if (!confirming.compareAndSet(false, true)) return null
        try {
            val chosen = bar.value
            val stored =
                withContext(io) {
                    val written = storeBar(chosen)
                    // The answer is kept only after the bar is: all on is an answer too.
                    if (written) store.barChosen = true
                    written
                }
            if (!stored) {
                barUnsaved.value = true
                return null
            }
            barUnsaved.value = false
            return moveOn(here)
        } finally {
            confirming.set(false)
        }
    }

    /** The first scan's progress (312 of 724 songs). */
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
        // The mode step and the bar step are questions that have to be answered: no skip.
        if (here.current.step in QUESTIONS && !here.current.met) return null
        return moveOn(here)
    }

    private suspend fun moveOn(here: SetupState.AtStep): ScanResult? {
        // Skipping the genre-and-mood step is an answer: the list does not ask again (rule 10).
        if (here.current.step == SetupStep.GENRE_MOOD_MODELS && !here.current.met) skipGenreMood()
        val next = here.statuses.drop(here.index + 1).firstOrNull { !it.answeredByBackup }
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

    /**
     * The switch "Download models on mobile data too" of the model steps was tapped: stored at once
     * (it is the one of the settings), then a download that waits or runs follows it, off the
     * calling thread. It gives no consent and starts no download (SPEC-models-mobile).
     */
    suspend fun setModelsMetered(on: Boolean) {
        storeModelsMetered(on)
        reread()
        withContext(io) { followModelSwitch() }
    }

    private val StepStatus.answeredByBackup: Boolean
        get() = met && step in QUESTIONS && store.restored

    private companion object {
        val QUESTIONS = setOf(SetupStep.WRITE_MODE, SetupStep.BAR)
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
