package ng.tshia.tiggidytaggidy.shell.settings

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.identify.AcoustIdLinker
import ng.tshia.tiggidytaggidy.identify.LinkStep
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.FixTracker
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourChoice
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource

/** What the settings screen does to the world; the real ones are in `SettingsWiring.kt`. */
class SettingsActions(
    /** Stores the interval and schedules the periodic run again. */
    val changeInterval: (CheckInterval) -> Unit,
    /** Records the consent and schedules the model download (on an unmetered network). */
    val download: () -> Unit,
    /** Cancels the download job, deletes every model file and takes the consent back. */
    val deleteModels: () -> Unit,
    /** Records the genre-and-mood consent and schedules their download (its own job). */
    val downloadGenreMood: () -> Unit = {},
    /** Cancels the genre-and-mood job, deletes their files and takes their consent back. */
    val deleteGenreMood: () -> Unit = {},
    /** Deletes every undo step and its part: nothing can be taken back afterwards. */
    val deleteUndo: () -> Unit = {},
    /** Connects the owner's AcoustID key; null in a build without the app's key. */
    val linker: AcoustIdLinker? = null,
    /** The name AcoustID shows for this phone. */
    val device: String = "",
)

/**
 * The state holder of the settings screen, without Compose. A change is written at once (so the
 * list's counts change when the user goes back) and the state is built again off the main thread
 * from [read]; it is built again when the screen comes to the front ([reload]), because the model
 * download and the system settings have no change signal.
 */
class SettingsController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val store: SettingsStore,
    private val read: () -> SettingsInput,
    private val actions: SettingsActions,
    private val fixes: FixTracker,
) {
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val built = MutableStateFlow<SettingsState?>(null)

    /** The settings to draw; null until the first build is done. */
    val state: StateFlow<SettingsState?> = built

    private val chosenColours = MutableStateFlow(ColourChoice(store.colours, store.colourBlock))

    /**
     * The colour setting, known from the start and changed at once, so the theme can follow it
     * without a restart of the activity.
     */
    val colours: StateFlow<ColourChoice> = chosenColours

    init {
        scope.launch {
            for (request in requests) {
                built.value = withContext(io) { buildSettingsState(read()) }.withAcoustIdNotes()
            }
        }
    }

    // What the section "AcoustID" says beyond the stored key, until the settings are left.
    private var newChances = 0
    private var pasteProblem: PasteProblem? = null
    private var unreachable = false

    private fun SettingsState.withAcoustIdNotes() =
        copy(
            acoustId =
                acoustId?.copy(
                    newChances = newChances,
                    paste = pasteProblem,
                    unreachable = unreachable,
                ),
        )

    /** Builds the state again, soon. */
    fun reload() {
        requests.trySend(Unit)
    }

    /** The switch of [item] was turned. */
    fun setOnBar(item: BarItem, on: Boolean) {
        store.setOnBar(item, on)
        reload()
    }

    /** A grouping was chosen. */
    fun setGrouping(grouping: Grouping) {
        store.grouping = grouping
        reload()
    }

    /** A cover quality was chosen. */
    fun setCoverQuality(quality: CoverQuality) {
        store.coverQuality = quality
        reload()
    }

    /** A colour source was chosen. */
    fun setColours(colours: ColourSource) {
        store.colours = colours
        chosenColours.value = chosenColours.value.copy(source = colours)
        reload()
    }

    /** A block of the own colour was chosen. */
    fun setColourBlock(block: Int) {
        val valid = ColourBlocks.valid(block)
        store.colourBlock = valid
        chosenColours.value = chosenColours.value.copy(block = valid)
        reload()
    }

    /** "Also work on existing songs" was turned. */
    fun setWorkOnExisting(on: Boolean) {
        store.workOnExisting = on
        reload()
    }

    /** "Check lyrics from LRCLIB on the phone" was turned. */
    fun setCheckLyrics(on: Boolean) {
        store.checkLyrics = on
        reload()
    }

    /** The interval slider was released at [interval]. */
    fun setInterval(interval: CheckInterval) {
        actions.changeInterval(interval)
        reload()
    }

    /** Download was pressed (and, if it was needed, the consent given). */
    fun download() {
        scope.launch {
            withContext(io) { actions.download() }
            reload()
        }
    }

    /** Delete was pressed. */
    fun deleteModels() {
        scope.launch {
            withContext(io) { actions.deleteModels() }
            reload()
        }
    }

    /** Download was pressed in the section "Genre and mood models" (and the consent given). */
    fun downloadGenreMood() {
        scope.launch {
            withContext(io) { actions.downloadGenreMood() }
            reload()
        }
    }

    /** Delete was pressed in the section "Genre and mood models": the lyrics' models stay. */
    fun deleteGenreMood() {
        scope.launch {
            withContext(io) { actions.deleteGenreMood() }
            reload()
        }
    }

    /** "Delete undo data" was confirmed. */
    fun deleteUndo() {
        scope.launch {
            withContext(io) { actions.deleteUndo() }
            reload()
        }
    }

    /** "Connect AcoustID": asks for a link and [open]s it in the browser. */
    fun connectAcoustId(open: (String) -> Unit) {
        val linker = actions.linker ?: return
        scope.launch {
            val step = withContext(io) { linker.connect(actions.device) }
            unreachable = step == LinkStep.NoAnswer
            if (step is LinkStep.Open) open(step.url)
            reload()
        }
    }

    /** Asks whether a waiting key was approved (on coming to the front, and every few seconds). */
    fun checkAcoustId() {
        val linker = actions.linker ?: return
        scope.launch {
            val step = withContext(io) { linker.check() }
            if (step is LinkStep.Connected) newChances = step.newChances
            if (step != LinkStep.Nothing && step != LinkStep.Waiting) reload()
        }
    }

    /** A key was pasted and saved. */
    fun pasteAcoustId(text: String) {
        val linker = actions.linker ?: return
        scope.launch {
            val step = withContext(io) { linker.paste(text) }
            pasteProblem =
                when (step) {
                    LinkStep.Refused -> PasteProblem.NOT_ACCEPTED
                    LinkStep.NoAnswer -> PasteProblem.NO_ANSWER
                    else -> null
                }
            if (step is LinkStep.Connected) newChances = step.newChances
            reload()
        }
    }

    /** The paste dialog was closed without a key. */
    fun pasteClosed() {
        pasteProblem = null
        reload()
    }

    /** "Cancel" while waiting for the approval. */
    fun cancelAcoustId() {
        val linker = actions.linker ?: return
        scope.launch {
            withContext(io) { linker.cancel() }
            unreachable = false
            reload()
        }
    }

    /** "Remove key". */
    fun removeAcoustId() {
        val linker = actions.linker ?: return
        scope.launch {
            withContext(io) { linker.remove() }
            newChances = 0
            reload()
        }
    }

    /** A requirement's Fix was pressed: remembers it, then [launch]es it. */
    fun fix(status: StepStatus, launch: (Fix) -> Unit) {
        fixes.started(status)
        launch(status.fix)
    }

    /** The fix came back: a refused dialog is counted, the state is built again. */
    fun fixReturned() {
        scope.launch {
            withContext(io) { fixes.returned() }
            reload()
        }
    }
}
