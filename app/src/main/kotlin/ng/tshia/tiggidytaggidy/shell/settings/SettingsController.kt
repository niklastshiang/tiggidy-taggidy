package ng.tshia.tiggidytaggidy.shell.settings

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.BarItem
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
    /** Deletes every undo step and its part: nothing can be taken back afterwards. */
    val deleteUndo: () -> Unit = {},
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
                built.value = withContext(io) { buildSettingsState(read()) }
            }
        }
    }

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

    /** "Delete undo data" was confirmed. */
    fun deleteUndo() {
        scope.launch {
            withContext(io) { actions.deleteUndo() }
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
