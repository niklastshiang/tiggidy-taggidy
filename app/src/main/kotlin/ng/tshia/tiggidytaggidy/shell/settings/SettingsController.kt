package ng.tshia.tiggidytaggidy.shell.settings

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.identify.AcoustIdLinker
import ng.tshia.tiggidytaggidy.identify.LinkStep
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllPlan
import ng.tshia.tiggidytaggidy.shell.owner.Started
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.FixTracker
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourChoice
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness

/** What the settings screen does to the world; the real ones are in `SettingsWiring.kt`. */
class SettingsActions(
    /** Stores the interval and schedules the periodic run again. */
    val changeInterval: (CheckInterval) -> Unit,
    /** Records the consent and schedules the model download. */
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
    /** What "Accept all" would write now: the question's numbers (off the main thread). */
    val askAcceptAll: () -> AcceptAllPlan = { AcceptAllPlan(emptyList(), 0) },
    /** Begins the run of the plan the owner was shown (blocks: WorkManager is asked). */
    val startAcceptAll: (AcceptAllPlan) -> Started = { Started.NothingToWrite },
    /** Whether a run of "Accept all" is at work. */
    val acceptAllAtWork: () -> Boolean = { false },
    /** Asks for an ordinary run of the job (it writes what waits, in the automatic mode). */
    val requestRun: () -> Unit = {},
    /** A run for the lookups that waits follows the two switches for mobile data. */
    val followNetworkRule: () -> Unit = {},
    /** The downloads that wait or run follow the switch "Download models on mobile data too". */
    val followModelSwitch: () -> Unit = {},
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
    /** The settings' search; it changes nothing by itself and is written nowhere. */
    val search = SettingsSearch()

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

    private val chosenThickness = MutableStateFlow(store.textThickness)

    /** How thick the texts are drawn, for the theme, like [colours]. */
    val textThickness: StateFlow<TextThickness> = chosenThickness

    init {
        scope.launch {
            for (request in requests) {
                built.value = withContext(io) { buildSettingsState(read()) }.withAcoustIdNotes()
                // A restored backup may have brought others (SPEC-backup 13).
                chosenColours.value = ColourChoice(store.colours, store.colourBlock)
                chosenThickness.value = store.textThickness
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

    private val switching = MutableStateFlow(ModeSwitch())

    /** The question of the switch to "Just do it" and the note of the last switch. */
    val modeSwitch: StateFlow<ModeSwitch> = switching

    // The state of a switch in the making, guarded by [lock]: every tap on a mode is a new
    // generation, and only the latest one may switch to "Just do it" (a switch to "Ask first" is
    // always safe, so it always holds).
    private val lock = Any()
    private var generation = 0
    private var asking: WriteMode? = null
    private var waiting: AcceptAllPlan? = null

    /**
     * A radio of the mode was tapped. "Ask first" is stored at once. "Just do it" asks first what
     * waits (off the main thread); with nothing to write it switches at once, else the question is
     * shown and nothing changes until it is answered (SPEC-suggestions 7).
     */
    fun setWriteMode(mode: WriteMode) {
        val ticket =
            synchronized(lock) {
                // A second tap while the count is read or the question is open asks nothing again.
                if (mode == WriteMode.AUTOMATIC && (asking == mode || waiting != null)) return
                waiting = null
                asking = mode
                ++generation
            }
        switching.value = ModeSwitch()
        scope.launch {
            val current = withContext(io) { store.writeMode }
            if (mode == current) {
                // "Ask first", which only held until now, is the owner's word (SPEC-backup 11).
                withContext(io) { if (store.modeHeld) store.storeWriteMode(mode) }
                synchronized(lock) { if (ticket == generation) asking = null }
                return@launch
            }
            when (mode) {
                WriteMode.MANUAL -> {
                    // Both steps end together even when the screen is left meanwhile; a tap that a
                    // newer one has overtaken stores nothing (the last tap wins).
                    val (atWork, stored) =
                        withContext(NonCancellable + io) {
                            val atWork = guarded { actions.acceptAllAtWork() } ?: false
                            atWork to commit(ticket, WriteMode.MANUAL)
                        }
                    when (stored) {
                        Commit.STALE -> return@launch
                        Commit.STORED ->
                            tell(
                                ticket,
                                ModeSwitch(
                                    note =
                                        ModeNote(
                                            if (atWork) ModeNoteKind.MANUAL_RUN_GOES_ON
                                            else ModeNoteKind.MANUAL,
                                        ),
                                ),
                            ) {
                                asking = null
                            }
                        Commit.FAILED ->
                            tell(ticket, ModeSwitch(note = ModeNote(ModeNoteKind.COULD_NOT_SAVE))) {
                                asking = null
                            }
                    }
                    reload()
                }
                WriteMode.AUTOMATIC -> askBeforeSwitching(ticket)
            }
        }
    }

    private suspend fun askBeforeSwitching(ticket: Int) {
        val plan = withContext(io) { guarded { actions.askAcceptAll() } }
        when {
            plan == null ->
                tell(ticket, ModeSwitch(note = ModeNote(ModeNoteKind.COULD_NOT_ASK))) {
                    asking = null
                }
            plan.songs.isEmpty() -> {
                // Nothing that fills or mends waits: no question, nothing to write.
                synchronized(lock) { if (ticket == generation) asking = null }
                val stored = withContext(NonCancellable + io) { commitAutomatic(ticket) }
                if (stored == Commit.FAILED) {
                    tell(ticket, ModeSwitch(note = ModeNote(ModeNoteKind.COULD_NOT_SAVE))) {}
                }
                reload()
            }
            else ->
                tell(ticket, ModeSwitch(question = plan.numbers)) {
                    asking = null
                    waiting = plan
                }
        }
    }

    /** Says [what] and runs [also] under the lock, unless a later tap has come since [ticket]. */
    private inline fun tell(ticket: Int, what: ModeSwitch, also: () -> Unit) {
        synchronized(lock) {
            if (ticket != generation) return
            also()
            switching.value = what
        }
    }

    /** What storing a mode came to. */
    private enum class Commit {
        /** The preferences took it. */
        STORED,

        /** The preferences did not take it: the mode is what it was. */
        FAILED,

        /** A later tap has come since the ticket: nothing was stored. */
        STALE,
    }

    /**
     * [mode] is stored if no later tap has come since [ticket]; the answer says what came of it.
     */
    private fun commit(ticket: Int, mode: WriteMode): Commit =
        synchronized(lock) {
            when {
                ticket != generation -> Commit.STALE
                store.storeWriteMode(mode) -> Commit.STORED
                else -> Commit.FAILED
            }
        }

    /**
     * "Just do it": stored as [commit] does, and when it is stored the ordinary run of the job is
     * asked for (it writes what waits, SPEC-suggestions 7); a failure of that ask is logged only.
     */
    private fun commitAutomatic(ticket: Int): Commit =
        commit(ticket, WriteMode.AUTOMATIC).also {
            if (it == Commit.STORED) guarded { actions.requestRun() }
        }

    /**
     * "Switch" in the question: the run for the plan that was shown begins (off the main thread,
     * through the same starter as "Accept all"), and only when it has begun, or there is nothing
     * left to write, the mode changes. A process that dies before that leaves "Ask first" and, at
     * worst, a run that goes on at the next start.
     */
    fun confirmModeSwitch() {
        val (plan, ticket) =
            synchronized(lock) {
                val shown = waiting ?: return
                waiting = null
                shown to generation
            }
        switching.value = ModeSwitch()
        scope.launch {
            // The run is begun and the mode stored as one piece: leaving the settings meanwhile
            // must not lose the second step (the run is begun, the owner agreed to it).
            val (started, stored) =
                withContext(NonCancellable + io) {
                    val started = guarded { actions.startAcceptAll(plan) } ?: Started.Failed
                    val stored =
                        when (started) {
                            is Started.Run,
                            Started.NothingToWrite -> commitAutomatic(ticket)
                            Started.AlreadyRunning,
                            Started.Failed -> null
                        }
                    started to stored
                }
            val note =
                when (started) {
                    is Started.Run ->
                        when (stored) {
                            Commit.STORED -> ModeNote(ModeNoteKind.STARTED, plan.songs.size)
                            Commit.FAILED ->
                                ModeNote(ModeNoteKind.STARTED_NOT_SAVED, plan.songs.size)
                            else -> null
                        }
                    Started.NothingToWrite ->
                        if (stored == Commit.FAILED) ModeNote(ModeNoteKind.COULD_NOT_SAVE) else null
                    Started.AlreadyRunning -> ModeNote(ModeNoteKind.RUN_AT_WORK)
                    Started.Failed -> ModeNote(ModeNoteKind.COULD_NOT_START)
                }
            // A newer tap has set its own note; this answer is only told while it is still current.
            tell(ticket, ModeSwitch(note = note)) {}
            reload()
        }
    }

    /** "Cancel" in the question: the mode stays "Ask first", nothing is started. */
    fun cancelModeSwitch() {
        synchronized(lock) {
            waiting = null
            asking = null
            generation++
        }
        switching.value = ModeSwitch()
    }

    /** The note was read. */
    fun dismissModeNote() {
        switching.value = switching.value.copy(note = null)
    }

    private inline fun <T> guarded(block: () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TiggidySettings", "mode switch: $e", e)
            null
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

    /** The switch "Fill in missing covers" was turned. */
    fun setCoverFill(on: Boolean) {
        store.coverFill = on
        reload()
    }

    /** The switch "Improve existing covers" was turned. */
    fun setCoverImprove(on: Boolean) {
        store.coverImprove = on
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

    /** The switch "Make large covers smaller" was turned. */
    fun setCoverShrink(on: Boolean) {
        store.coverShrink = on
        reload()
    }

    /** The size large covers are made smaller to was chosen. */
    fun setCoverLimit(limit: CoverLimit) {
        store.coverLimit = limit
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

    /** A thickness of the texts was chosen. */
    fun setTextThickness(thickness: TextThickness) {
        store.textThickness = thickness
        chosenThickness.value = thickness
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

    /** "News after an update" was turned (SPEC-whats-new 4, 5). */
    fun setNewsWanted(on: Boolean) {
        store.newsWanted = on
        reload()
    }

    /** "Work on songs now may use mobile data" was turned (SPEC-status F6). */
    fun setManualMetered(on: Boolean) {
        store.manualMetered = on
        reload()
        followNetworkRule()
    }

    /** "Automatic lookups may use mobile data" was turned (SPEC-work-offline 6). */
    fun setLookupsMetered(on: Boolean) {
        store.lookupsMetered = on
        reload()
        followNetworkRule()
    }

    /** A run for the lookups that waits follows the switch, also when the page is left at once. */
    private fun followNetworkRule() {
        scope.launch { withContext(NonCancellable + io) { actions.followNetworkRule() } }
    }

    /**
     * "Download models on mobile data too" was turned (SPEC-models-mobile): it is stored at once,
     * then a download that waits or runs follows it. It starts none.
     */
    fun setModelsMetered(on: Boolean) {
        store.modelsMetered = on
        reload()
        scope.launch { withContext(NonCancellable + io) { actions.followModelSwitch() } }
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
