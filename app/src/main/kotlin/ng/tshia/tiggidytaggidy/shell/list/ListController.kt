package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.pipeline.OwnTextState
import ng.tshia.tiggidytaggidy.shell.Answers
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllPlan
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllState
import ng.tshia.tiggidytaggidy.shell.owner.OwnersNote
import ng.tshia.tiggidytaggidy.shell.owner.OwnersWrites
import ng.tshia.tiggidytaggidy.shell.owner.Started
import ng.tshia.tiggidytaggidy.shell.settings.FoldStore
import ng.tshia.tiggidytaggidy.shell.settings.ListOrder
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.FixTracker
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.status.StatusCardState
import ng.tshia.tiggidytaggidy.shell.status.StatusController

/** Where the list's values come from; each is read off the main thread. */
class ListSources(
    val songs: () -> List<IndexedSong>,
    val queued: () -> Set<Uri>,
    val settings: () -> SettingsSnapshot,
    val steps: () -> List<StepStatus>,
    /** How many songs wait for their check; 0 by default. */
    val toCheck: () -> Int = { 0 },
    /** Whether the last write was refused for lack of room; false by default. */
    val storageShort: () -> Boolean = { false },
    /** How many songs the last run's undo would take back; 0 by default. */
    val lastRunSongs: () -> Int = { 0 },
    /** The number of the last run by the undo store; 0 when none. */
    val lastRunId: () -> Long = { 0L },
    /**
     * The songs of run n for the dialog of "Undo the last run"; null: it is not the last run any
     * more. Empty by default.
     */
    val lastRunList: (Long) -> List<RunRow>? = { emptyList() },
    /** What waits and what was declined, for every song at once; nothing by default. */
    val answers: () -> Answers = { Answers.NONE },
    /** Whether the genre-and-mood models are not on the phone and nothing was decided. */
    val genreMoodOpen: () -> Boolean = { false },
    /**
     * How many songs a pass could not unlock for writing, while the list shows it; 0 by default.
     */
    val grantsLeft: () -> Int = { 0 },
    /** The new songs the owner has not seen in the list yet; none by default. */
    val unseen: () -> Set<Uri> = { emptySet() },
    /** Where the texts the owner pasted stand; none by default (SPEC-own-lyrics 12). */
    val ownTexts: () -> Map<Uri, OwnTextState> = { emptyMap() },
    /** Is told how many songs meet the bar, of how many (SPEC-wrap-up 6). */
    val keepShare: (done: Int, total: Int) -> Unit = { _, _ -> },
)

/**
 * The state holder of the list screen, without Compose. It builds [ListState] with [builder] off
 * the main thread (on [io]) from [sources], and builds it again when asked ([reload]), when the
 * filter or the fold is toggled, when a run of the job or the alignment service ends ([runs]), when
 * the app comes to the front ([cameToFront]: the index scan refreshes, then the state is rebuilt)
 * and when `pipeline` starts or ends a song ([aligning]; the card's own numbers are read live from
 * it without a rebuild). The index, the memory and the settings have no change signal; they are
 * read again at those moments (SPEC-app-shell, *The index*). Requests that arrive while a build
 * runs are merged into one more build.
 */
class ListController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val sources: ListSources,
    private val builder: ListStateBuilder,
    private val fold: FoldStore,
    private val aligning: StateFlow<AligningNow?>,
    private val scan: suspend () -> ScanResult,
    private val cancelAlignment: () -> Unit,
    private val synchroniseNow: () -> Unit,
    recordRefusal: (SetupStep) -> Unit,
    private val runs: Flow<Unit> = RunSignal.ended,
    private val takeBackLastRun: suspend () -> LastRunResult = { LastRunResult(0, 0) },
    /** How many songs taking back run n would take back; null: it is not the last run any more. */
    private val songsOfRun: (Long) -> Int? = { null },
    /** Takes back run n if it is still the last run; null, and nothing touched, if it is not. */
    private val takeBackRun: suspend (Long) -> LastRunResult? = { null },
    /** The owner's last change in a song's view (SPEC-cover 13, SPEC-explicit 5). */
    private val ownersWrites: StateFlow<OwnersNote?> = OwnersWrites.last,
    /** Records the consent to the genre-and-mood models and starts their download. */
    private val acceptGenreMood: () -> Unit = {},
    /** Records "Not now" for the genre-and-mood models: the list does not offer them again. */
    private val declineGenreMood: () -> Unit = {},
    /** "Accept all": the question, the start, Cancel, the run's state. */
    private val acceptAll: AcceptAllDesk = AcceptAllDesk.NONE,
    /** "Try again" on the card of songs that could not be unlocked: starts one pass. */
    private val startGrantPass: () -> Unit = {},
    /** The status card's state holder (SPEC-status); the list tells it what it holds. */
    private val status: StatusController? = null,
    /** Keeps that the owner has seen these new songs. */
    private val markSeen: (Set<Uri>) -> Unit = {},
) {
    /** The status card to show above the notices; null: none (SPEC-status 1). */
    val statusCard: StateFlow<StatusCardState?> = status?.state ?: MutableStateFlow(null)

    /** The list is started and in front, or not: the card listens to a run's signals only then. */
    fun watchStatus(active: Boolean) {
        status?.watch(active)
    }

    /**
     * The songs are in front of the owner, or not any more: what he sees for the first time keeps
     * its number until he leaves (SPEC-new-songs-badge 2).
     */
    fun watchSongs(active: Boolean) {
        look.update { it.copy(watching = active, visit = emptySet()) }
        songsSeen()
    }

    /** The unseen songs of the last build are seen now, if the owner looks at the songs. */
    private fun songsSeen() {
        val fresh = built.value?.arrived.orEmpty()
        if (!look.value.watching || fresh.isEmpty()) return
        // What was seen in an earlier visit is not new in this one, though the build that called it
        // unseen may still be the last one.
        look.update { it.copy(seen = it.seen + fresh, visit = it.visit + (fresh - it.seen)) }
        scope.launch { withContext(io) { guarded { markSeen(fresh) } } }
    }

    /** Reads the card's facts again: a plug or network change, the minute's tick. */
    fun refreshStatus() {
        status?.refresh()
    }

    /**
     * The owner's tap on "Try again": one pass of the grants. Nothing else on the list starts one:
     * a build of the state, also after a pass has ended, only reads what it left.
     */
    fun tryGrantsAgain() = startGrantPass()

    private val lastRun = MutableStateFlow<LastRunResult?>(null)

    /** The plan the owner is asked about; the very one that is started when he confirms. */
    @Volatile private var question: AcceptAllPlan? = null
    private val acceptPart = MutableStateFlow(AcceptAllPart())

    /** The run as the files say it, for the time before this process has seen one live. */
    private val storedRun = MutableStateFlow<AcceptAllState?>(null)

    /**
     * Runs whose card the owner dismissed. A read of the files that began before the dismissal may
     * still return that run; it is not shown again (a new run has a new number).
     */
    private val dismissedRuns = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

    /** Reads the stored run on [io] and keeps it unless its card was dismissed. */
    private suspend fun readStored() {
        val read = withContext(io) { guarded { acceptAll.stored() } }
        storedRun.value = read?.takeIf { it.run !in dismissedRuns }
    }

    /** The run as the list shows it now: the live one, else what the files said. */
    private fun currentRun(): AcceptAllState? = acceptAll.live.value ?: storedRun.value

    /** "Take back the last run" was confirmed: carries it out, then builds again. */
    fun takeBackLastRun() {
        scope.launch {
            // The run the take-back takes is the last one as it stands before it starts.
            val (result, run) =
                withContext(io) {
                    val last = sources.lastRunId()
                    takeBackLastRun.invoke() to last
                }
            lastRun.value = result
            dropCardOfRunTakenBack(run, result)
            reload()
        }
    }

    /**
     * A take-back took songs of [run] back: the card of that run, "N songs were written", is no
     * longer true, so it goes, with its record (what was taken back and what not is told by the
     * result line). A take-back that took nothing changes nothing, and the card stays.
     */
    private fun dropCardOfRunTakenBack(run: Long, result: LastRunResult) {
        val card = currentRun() ?: return
        if (card.run == run && card.end != null && result.takenBack > 0) dismissAcceptAll()
    }

    private val onlyMissing = MutableStateFlow(false)
    /** The place Suggestions is shown; what is built does not depend on it. */
    private val onlySuggestions = MutableStateFlow(false)

    /** Whether the place Suggestions is shown, also while there is no [state] yet. */
    val showsSuggestions: StateFlow<Boolean> = onlySuggestions.asStateFlow()

    /** What the owner has seen of the new songs since the process began. */
    private val look = MutableStateFlow(NewSongsLook())
    /** The next build is the first since the list came to the front, as the very first one is. */
    private val front = AtomicBoolean(true)
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val built = MutableStateFlow<ListState?>(null)
    private val scanning = Mutex()
    /** The list came to the front and no scan has begun since. */
    private val scanAsked = AtomicBoolean(false)
    private val fixes = FixTracker(sources.steps, recordRefusal)

    /** The list to draw; null until the first build is done. */
    val state: StateFlow<ListState?> =
        combine(
                combine(built, onlySuggestions, look) { state, only, seen ->
                    state?.copy(onlySuggestions = only, arrived = seen.counted(state.arrived))
                },
                aligning,
                acceptAll.live,
                storedRun,
                acceptPart,
            ) { state, now, live, stored, part ->
                val run = live ?: stored
                state?.copy(
                    progress = now?.toCard(),
                    accept = part.copy(run = run, cancelling = part.cancelling && run?.end == null),
                )
            }
            .stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch {
            for (request in requests) {
                val next = withContext(io) { build() }
                // The owner may have tapped a header while this was built (SPEC-long-list 8a).
                built.value = next.refolded(builder.folds.now())
                look.update { it.copy(seen = it.seen intersect next.arrived) }
                songsSeen()
            }
        }
        scope.launch {
            aligning
                .map { now -> now?.let { Triple(it.title, it.n, it.m) } }
                .distinctUntilChanged()
                .collect { reload() }
        }
        status?.let { card ->
            scope.launch {
                state.filterNotNull().collect { shown ->
                    card.listChanged(
                        songsPresent = shown.emptyReason == null,
                        blocked = shown.notices.any { it.step.requirement?.blocksRuns == true },
                        timing = shown.progress?.kind == AligningKind.ALIGNING,
                        hearing = shown.progress?.kind == AligningKind.HEARING,
                        ownerWaits = if (shown.offersSuggestions) shown.suggestionSongs else 0,
                    )
                }
            }
        }
        // A finished run: a plain rebuild, no scan; the run's row listener refreshed the index.
        scope.launch { runs.collect { reload() } }
        scope.launch { ownersWrites.drop(1).collect { reload() } }
        // A run of "Accept all" that the files know (a process that began anew, a run that ended
        // while the app was closed) is seen from the first build on.
        scope.launch { readStored() }
    }

    /** The list's search; it works on the [state] there is and reads nothing. */
    val search = ListSearch()

    /** Builds the state again, soon. */
    fun reload() {
        requests.trySend(Unit)
    }

    /** The filter chip was pressed. */
    fun toggleFilter() {
        onlyMissing.update { !it }
        reload()
    }

    /**
     * "Accept all" was pressed: the question is asked with the true numbers of this moment (one
     * query on [io], not the list's). With nothing to write there is no question, only a note.
     */
    fun askAcceptAll() {
        scope.launch {
            val asked = withContext(io) { guarded { acceptAll.ask() } }
            question = asked?.takeIf { it.songs.isNotEmpty() }
            acceptPart.update {
                when {
                    asked == null -> it.copy(question = null, note = AcceptAllNote.COULD_NOT_ASK)
                    asked.songs.isEmpty() ->
                        it.copy(question = null, note = AcceptAllNote.NOTHING_TO_WRITE)
                    else -> it.copy(question = asked.numbers, note = null)
                }
            }
        }
    }

    /**
     * "Accept all" was confirmed: the plan the owner was shown begins as a run, on [io] (the start
     * asks WorkManager and blocks). Every answer of the start is shown; a run that began shows its
     * card at once, from its own files.
     */
    fun confirmAcceptAll() {
        val plan = question ?: return
        question = null
        acceptPart.update { it.copy(question = null) }
        scope.launch {
            val started = withContext(io) { guarded { acceptAll.start(plan) } ?: Started.Failed }
            if (started is Started.Run) readStored()
            acceptPart.update { it.copy(note = started.note(), cancelling = false) }
            reload()
        }
    }

    /** The question was answered "Cancel": nothing is started. */
    fun dismissQuestion() {
        question = null
        acceptPart.update { it.copy(question = null) }
    }

    /**
     * "Cancel" on the card of a run: it stops between two songs, so the card says so until the run
     * has ended.
     */
    fun cancelAcceptAll() {
        // Without a run at work there is nothing to stop, and nothing to say is under way.
        if (currentRun()?.end != null || currentRun() == null) return
        acceptPart.update { it.copy(cancelling = true) }
        scope.launch { withContext(io) { guarded { acceptAll.cancel() } } }
    }

    /**
     * "Undo the last run" in the top bar: asks about the last run as it stands now. The question
     * carries that run's number, so a run that begins while it is open is never the one taken back
     * ([confirmTakeBackRun]).
     */
    fun askTakeBackLastRun() {
        scope.launch {
            val run = withContext(io) { guarded { sources.lastRunId() } } ?: return@launch
            askRun(run)
        }
    }

    /** "Take back the last run" on the end card of a run: asks about that run, if it can be. */
    fun askTakeBackRun() {
        val run = currentRun()?.takeIf { it.end != null && it.written > 0 } ?: return
        scope.launch { askRun(run.run) }
    }

    /**
     * The question about [run]: how many songs it would take back is read at once, the dialog is
     * shown with that number, and the songs are listed when they are read
     * ([AcceptAllPart.takeBackList]). No run, or one with no step left, asks nothing and says so. A
     * list that cannot be read leaves the question with an empty list: the take-back itself still
     * checks the run and its count.
     */
    private suspend fun askRun(run: Long) {
        val songs = withContext(io) { guarded { songsOfRun(run) } }
        if (songs == null || songs == 0) {
            acceptPart.update {
                it.copy(takeBack = null, takeBackList = null, note = AcceptAllNote.RUN_NOT_LAST)
            }
            return
        }
        acceptPart.update {
            it.copy(takeBack = TakeBackAsk(run, songs), takeBackList = null, note = null)
        }
        val rows =
            withContext(io) {
                try {
                    sources.lastRunList(run)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TiggidyList", "list the songs of a run: $e", e)
                    emptyList()
                }
            }
        acceptPart.update {
            when {
                // The question was dismissed or is another one by now: this list is not its.
                it.takeBack?.run != run -> it
                // The run is not the last any more: what the dialog said is not true.
                rows == null ->
                    it.copy(takeBack = null, takeBackList = null, note = AcceptAllNote.RUN_NOT_LAST)
                else -> it.copy(takeBackList = rows)
            }
        }
    }

    /**
     * The question of [askTakeBackRun] was confirmed. The run is checked again now: if another run
     * came in meanwhile, or the number of songs is not the one the dialog named, nothing is taken
     * back and the owner is told.
     */
    fun confirmTakeBackRun() {
        val asked = acceptPart.value.takeBack ?: return
        acceptPart.update { it.copy(takeBack = null, takeBackList = null) }
        scope.launch {
            val result =
                withContext(io) {
                    try {
                        if (songsOfRun(asked.run) != asked.songs) null else takeBackRun(asked.run)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("TiggidyList", "take back a run: $e", e)
                        null
                    }
                }
            if (result == null) {
                acceptPart.update { it.copy(note = AcceptAllNote.RUN_NOT_LAST) }
            } else {
                lastRun.value = result
                dropCardOfRunTakenBack(asked.run, result)
            }
            reload()
        }
    }

    /** The question of [askTakeBackRun] was answered "Cancel". */
    fun dismissTakeBackRun() {
        acceptPart.update { it.copy(takeBack = null, takeBackList = null) }
    }

    /** The owner has read how the run ended: its record goes and the card with it. */
    fun dismissAcceptAll() {
        currentRun()?.let { dismissedRuns += it.run }
        scope.launch {
            withContext(io) { guarded { acceptAll.dismiss() } }
            storedRun.value = null
            acceptPart.update { it.copy(note = null, cancelling = false) }
            reload()
        }
    }

    /** What [work] gives, or null when it threw (told in the log; a cancel passes). */
    private fun <T> guarded(work: () -> T): T? =
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TiggidyList", "not done: $e", e)
            null
        }

    /** The place Suggestions is shown; an open search belongs to the songs and is closed. */
    fun lookThrough() {
        search.close()
        onlySuggestions.value = true
    }

    /** The place Songs is shown. */
    fun showSongs() {
        onlySuggestions.value = false
    }

    /** The existing songs' card was pressed; the fold is kept across starts. */
    fun toggleExisting() {
        fold.existingFolded = !fold.existingFolded
        reload()
    }

    /** The owner chose an order; it is kept across starts. */
    fun setOrder(order: ListOrder) {
        fold.order = order
        reload()
    }

    /** The header of the complete group [id] was pressed; it shows at once, without a build. */
    fun toggleGroup(id: GroupId) {
        builder.folds.toggle(id)
        built.update { it?.refolded(builder.folds.now()) }
    }

    /**
     * The list came to the front: folds the complete groups (SPEC-long-list 7), shows what is
     * known, runs the index scan (it reads only songs whose stamp changed and drops gone ones), and
     * builds again. A scan still running is not started twice; it may have passed the place of a
     * new song already, so one more follows it, however often the list came to the front meanwhile.
     */
    fun cameToFront() {
        front.set(true)
        lookAgain()
        scope.launch { readStored() }
    }

    /**
     * Reads the phone's songs again and then builds the state: when the list comes to the front,
     * and when the owner pulls it down (SPEC-pull-to-start 2). One that is asked for while another
     * reads is done after it.
     */
    fun lookAgain() {
        // Before the lock is tried: whoever holds it looks at this once he has let go of it.
        scanAsked.set(true)
        // Held before the first build, so that build knows of the scan and an empty list says so.
        val mine = scanning.tryLock()
        reload()
        scope.launch {
            var held = mine
            while (held) {
                scanAsked.set(false)
                try {
                    withContext(io) { scan() }
                } finally {
                    scanning.unlock()
                }
                reload()
                held = scanAsked.get() && scanning.tryLock()
            }
        }
    }

    /** "Download" in the notice about the genre-and-mood models. */
    fun acceptGenreMood() {
        scope.launch {
            withContext(io) { acceptGenreMood.invoke() }
            reload()
        }
    }

    /** "Not now" in the notice about the genre-and-mood models. */
    fun notNowGenreMood() {
        scope.launch {
            withContext(io) { declineGenreMood.invoke() }
            reload()
        }
    }

    /** Cancel on the progress card: the same as the notification's. */
    fun cancel() = cancelAlignment()

    /**
     * "Start" in the "Synchronise now" dialog: the owner's run begins ([synchroniseNow] on [io]),
     * then the state is built again.
     */
    fun startSync() {
        scope.launch {
            withContext(io) { synchroniseNow() }
            reload()
        }
    }

    /** A notice's button was pressed: remembers it, then [launch]es its fix. */
    fun fix(status: StepStatus, launch: (Fix) -> Unit) {
        fixes.started(status)
        launch(status.fix)
    }

    /**
     * The fix came back (the runtime dialog was answered, the consent was given): when the
     * permission is still missing that was a refusal, which the setup counts too (after two the fix
     * opens the app's settings). The state is built again.
     */
    fun fixReturned() {
        scope.launch {
            withContext(io) { fixes.returned() }
            reload()
        }
    }

    private fun build(): ListState {
        val songs = sources.songs()
        val state =
            builder.build(
                ListInput(
                    songs = songs,
                    queued = sources.queued(),
                    settings = sources.settings(),
                    steps = sources.steps(),
                    aligning = aligning.value,
                    onlyMissing = onlyMissing.value,
                    existingFolded = fold.existingFolded,
                    toCheck = sources.toCheck(),
                    storageShort = sources.storageShort(),
                    lastRunSongs = sources.lastRunSongs(),
                    lastRunId = sources.lastRunId(),
                    lastRunResult = lastRun.value,
                    cameToFront = front.getAndSet(false),
                    order = fold.order,
                    answers = sources.answers(),
                    genreMoodOpen = sources.genreMoodOpen(),
                    grantsLeft = sources.grantsLeft(),
                    reading = scanning.isLocked,
                    ownTexts = sources.ownTexts(),
                ),
            )
        guarded { sources.keepShare(state.complete, state.total) }
        // Only what the list holds: a song counts once it is read, and no more once it is gone.
        val listed = songs.mapTo(HashSet()) { it.uri }
        look.update { it.copy(visit = it.visit intersect listed) }
        val arrived = guarded { sources.unseen() }.orEmpty() intersect listed
        return state.copy(ownersNote = ownersWrites.value, arrived = arrived)
    }
}
