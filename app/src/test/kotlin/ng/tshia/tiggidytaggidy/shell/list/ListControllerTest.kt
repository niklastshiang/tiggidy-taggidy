package ng.tshia.tiggidytaggidy.shell.list

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.RunProgressNow
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.WaitingKind
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.shell.Answers
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.owner.ChangedPart
import ng.tshia.tiggidytaggidy.shell.owner.OwnersNote
import ng.tshia.tiggidytaggidy.shell.owner.OwnersResult
import ng.tshia.tiggidytaggidy.shell.settings.FoldStore
import ng.tshia.tiggidytaggidy.shell.settings.ListOrder
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.status.LookupsNow
import ng.tshia.tiggidytaggidy.shell.status.StatusCardState
import ng.tshia.tiggidytaggidy.shell.status.StatusController
import ng.tshia.tiggidytaggidy.shell.status.StatusReader
import ng.tshia.tiggidytaggidy.shell.status.StatusSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ListControllerTest {
    private val prefs =
        RuntimeEnvironment.getApplication().getSharedPreferences("list-test", Context.MODE_PRIVATE)
    private val fold = FoldStore(prefs)
    private var songs: List<IndexedSong> =
        listOf(
            TestRows.complete(1),
            TestRows.bare(2),
            TestRows.complete(3, origin = Origin.BACKLOG),
        )
    private var reads = 0
    private var steps = emptyList<StepStatus>()
    private val aligning = MutableStateFlow<AligningNow?>(null)
    private val runs = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val covers = MutableStateFlow<OwnersNote?>(null)
    private var scanGate: CompletableDeferred<Unit>? = null
    private var scans = 0
    /** What the scan with this number finds, once it is let through. */
    private var onScan: (Int) -> Unit = {}
    private var short = false
    private var lastRunSongs = 0
    private var answers = Answers.NONE
    private var settings = SettingsSnapshot()
    private var answerReads = 0
    /** Runs while a build is under way, after it has decided what is folded. */
    private var lateInABuild: () -> Unit = {}
    private var cancels = 0
    private var syncs = 0
    private val refusals = mutableListOf<SetupStep>()
    private var genreMoodOpen = true
    private var accepted = 0
    private var declined = 0
    private var grantsLeft = 0
    private var grantTries = 0

    private var keepShare: (Int, Int) -> Unit = { _, _ -> }

    private var statusReads = 0
    private var statusWorkLeft = 3
    private val status =
        StatusController(
            CoroutineScope(Dispatchers.Unconfined),
            Dispatchers.Unconfined,
            StatusReader(
                StatusSources(
                    runLock = { false },
                    progress = { RunProgressNow(null, 0, null) },
                    pluggedIn = {
                        statusReads++
                        false
                    },
                    lookups = { LookupsNow.ALLOWED },
                    workLeft = { statusWorkLeft },
                    jobs = { emptyList() },
                    lastLooked = { null },
                ),
            ),
        )

    private val controller by lazy {
        fold.existingFolded = true
        ListController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            sources =
                ListSources(
                    songs = {
                        reads++
                        songs
                    },
                    queued = { emptySet<Uri>() },
                    settings = { settings },
                    steps = { steps },
                    storageShort = { short },
                    lastRunSongs = { lastRunSongs },
                    answers = {
                        answerReads++
                        answers
                    },
                    genreMoodOpen = { genreMoodOpen },
                    grantsLeft = { grantsLeft },
                    unseen = {
                        lateInABuild()
                        emptySet()
                    },
                    keepShare = { done, total -> keepShare(done, total) },
                ),
            builder = ListStateBuilder({ _, _ -> Memory.New }),
            fold = fold,
            aligning = aligning,
            scan = {
                val pass = ++scans
                scanGate?.await()
                onScan(pass)
                ScanResult.DONE
            },
            cancelAlignment = { cancels++ },
            synchroniseNow = { syncs++ },
            recordRefusal = { refusals += it },
            runs = runs,
            ownersWrites = covers,
            takeBackLastRun = {
                lastRunSongs = 0
                LastRunResult(2, 1)
            },
            acceptGenreMood = {
                accepted++
                genreMoodOpen = false
            },
            declineGenreMood = {
                declined++
                genreMoodOpen = false
            },
            startGrantPass = { grantTries++ },
            status = status,
        )
    }

    @Test
    fun theStatusCardFollowsWhatTheListHolds() {
        // The list has songs and nothing blocks: the facts say work waits for the charger.
        assertEquals(StatusCardState.WaitingForCharger(3, false), controller.statusCard.value)
        // A permission that blocks the runs shows its notice: the card says paused.
        steps = listOf(StepStatus(SetupStep.READ_MEDIA_AUDIO, false, Fix.AppSettings))
        controller.reload()
        assertEquals(StatusCardState.Paused, controller.statusCard.value)
        // The notifications do not block (F4): the card is as without the notice.
        steps = listOf(StepStatus(SetupStep.POST_NOTIFICATIONS, false, Fix.AppSettings))
        controller.reload()
        assertEquals(StatusCardState.WaitingForCharger(3, false), controller.statusCard.value)
        // The service has a song: the card says timing.
        aligning.value = AligningNow("Song", 1, 2, 0, 4)
        assertEquals(StatusCardState.Timing, controller.statusCard.value)
        aligning.value = null
        // No song in the index: no card.
        songs = emptyList()
        controller.reload()
        assertNull(controller.statusCard.value)
    }

    @Test
    fun theHearingAndTheSuggestionsThatWaitForTheOwnerReachTheCard() {
        statusWorkLeft = 0
        controller.reload()
        assertEquals(StatusCardState.Done(null, null), controller.statusCard.value)
        aligning.value =
            AligningNow(
                "Song",
                1,
                2,
                0,
                0,
                null,
                ng.tshia.tiggidytaggidy.pipeline.AligningKind.HEARING,
            )
        assertEquals(StatusCardState.Listening, controller.statusCard.value)
        aligning.value = null
        // Suggestions in the manual mode wait for the owner; in the automatic mode they are quiet.
        answers =
            Answers(listOf(waiting(2, SuggestionItem.ALBUM, SuggestionKind.FILLS)), emptyList())
        settings = SettingsSnapshot(writeMode = ng.tshia.tiggidytaggidy.library.WriteMode.AUTOMATIC)
        controller.reload()
        assertEquals(StatusCardState.Done(null, null), controller.statusCard.value)
        settings = SettingsSnapshot(writeMode = ng.tshia.tiggidytaggidy.library.WriteMode.MANUAL)
        controller.reload()
        assertEquals(StatusCardState.WaitingForOwner(1), controller.statusCard.value)
    }

    @Test
    fun aRunsEndAndAFreshReadAreSeenByTheCardButAListBuildAloneReadsOnce() {
        assertEquals(StatusCardState.WaitingForCharger(3, false), controller.statusCard.value)
        val reads = statusReads
        // Building the list again with the same facts does not read the card's facts again.
        controller.reload()
        assertEquals(reads, statusReads)
        statusWorkLeft = 0
        controller.refreshStatus()
        assertEquals(StatusCardState.Done(null, null), controller.statusCard.value)
    }

    @Test
    fun songsThatCouldNotBeUnlockedComeFromTheSourceAndOnlyTheButtonStartsAPass() {
        assertEquals(0, controller.state.value!!.grantsLeft)
        grantsLeft = 4
        controller.reload()
        assertEquals(4, controller.state.value!!.grantsLeft)
        // A pass ended (the signal of a run, the card is built again): nothing starts a pass.
        runs.tryEmit(Unit)
        controller.reload()
        assertEquals(4, controller.state.value!!.grantsLeft)
        assertEquals(0, grantTries)
        controller.tryGrantsAgain()
        assertEquals(1, grantTries)
        controller.reload()
        assertEquals(1, grantTries)
    }

    @Test
    fun theGenreMoodOfferComesFromTheSourceAndGoesWhenItIsAnswered() {
        assertEquals(
            ng.tshia.tiggidytaggidy.models.Manifest.GENRE_MOOD.totalSize,
            controller.state.value!!.genreMoodOffer,
        )
        controller.notNowGenreMood()
        assertEquals(1, declined)
        assertEquals(0, accepted)
        assertNull(controller.state.value!!.genreMoodOffer)

        genreMoodOpen = true
        controller.reload()
        assertTrue(controller.state.value!!.genreMoodOffer != null)
        controller.acceptGenreMood()
        assertEquals(1, accepted)
        assertEquals(1, declined)
        assertNull(controller.state.value!!.genreMoodOffer)
    }

    @Test
    fun theLastRunIsOfferedTakenBackAndItsResultIsSaid() {
        lastRunSongs = 3
        controller.reload()
        assertEquals(3, controller.state.value!!.lastRunSongs)
        assertNull(controller.state.value!!.lastRunResult)
        controller.takeBackLastRun()
        assertEquals(LastRunResult(2, 1), controller.state.value!!.lastRunResult)
        assertEquals(0, controller.state.value!!.lastRunSongs)
    }

    @Test
    fun theFirstBuildStartsWithTheController() {
        val state = controller.state.value!!
        assertEquals(2, state.newSongs.single().rows.size)
        assertEquals(1, state.existing.summary.songs)
    }

    @Test
    fun theShortStorageIsReadWithEveryBuild() {
        assertFalse(controller.state.value!!.storageShort)
        short = true
        controller.reload()
        assertTrue(controller.state.value!!.storageShort)
    }

    @Test
    fun theFilterIsAnInputOfTheNextBuild() {
        controller.reload()
        assertFalse(controller.state.value!!.onlyMissing)
        controller.toggleFilter()
        val on = controller.state.value!!
        assertTrue(on.onlyMissing)
        assertEquals(listOf(2), on.newSongs.single().rows.map { it.uri.lastPathSegment!!.toInt() })
        controller.toggleFilter()
        assertFalse(controller.state.value!!.onlyMissing)
    }

    @Test
    fun theFoldIsKeptAndTheExistingSongsAppearWhenUnfolded() {
        controller.reload()
        assertTrue(controller.state.value!!.existing.folded)
        assertEquals(emptyList<SongGroup>(), controller.state.value!!.existing.groups)
        controller.toggleExisting()
        assertFalse(fold.existingFolded)
        assertEquals(1, controller.state.value!!.existing.groups.single().total)
        controller.toggleExisting()
        assertTrue(fold.existingFolded)
    }

    @Test
    fun theProgressCardFollowsThePipelineLiveAndASongChangeRebuilds() {
        controller.reload()
        val before = reads
        assertNull(controller.state.value!!.progress)
        aligning.value = AligningNow("Teardrop", 1, 3, 0, 0)
        assertEquals(ProgressCard("Teardrop", 1, 3, 0, 0), controller.state.value!!.progress)
        assertEquals(before + 1, reads)
        aligning.value = AligningNow("Teardrop", 1, 3, 5, 12)
        assertEquals(ProgressCard("Teardrop", 1, 3, 5, 12), controller.state.value!!.progress)
        assertEquals(before + 1, reads)
        aligning.value = AligningNow("Next", 2, 3, 0, 0)
        assertEquals(before + 2, reads)
        aligning.value = null
        assertNull(controller.state.value!!.progress)
        assertEquals(before + 3, reads)
    }

    @Test
    fun aFinishedRunBuildsTheListAgainWithoutScanning() {
        controller.reload()
        assertEquals(2, controller.state.value!!.newSongs.single().rows.size)
        val before = reads
        songs = songs + TestRows.complete(4)
        runs.tryEmit(Unit)
        assertEquals(before + 1, reads)
        assertEquals(3, controller.state.value!!.newSongs.single().rows.size)
        assertEquals(0, scans)
    }

    @Test
    fun comingToTheFrontScansAndThenBuildsAgain() {
        controller.cameToFront()
        assertEquals(1, scans)
        assertTrue(reads >= 2)
        assertEquals(1, controller.state.value!!.existing.summary.songs)
    }

    @Test
    fun anEmptyListSaysThatItReadsUntilTheScanHasEnded() {
        songs = emptyList()
        val gate = CompletableDeferred<Unit>()
        scanGate = gate
        controller.cameToFront()
        assertEquals(EmptyReason.READING, controller.state.value!!.emptyReason)
        gate.complete(Unit)
        assertEquals(EmptyReason.NO_SONGS, controller.state.value!!.emptyReason)
    }

    @Test
    fun aScanThatStillRunsIsNotStartedTwiceButOneMoreFollowsIt() {
        val gate = CompletableDeferred<Unit>()
        scanGate = gate
        controller.cameToFront()
        controller.cameToFront()
        controller.cameToFront()
        assertEquals(1, scans)
        gate.complete(Unit)
        assertEquals(2, scans)
        controller.cameToFront()
        assertEquals(3, scans)
    }

    @Test
    fun lookingAgainFindsASongThatCameWhileTheListWasInFront() {
        songs = listOf(TestRows.complete(1))
        controller.cameToFront()
        onScan = { songs = songs + TestRows.bare(2) }
        controller.lookAgain()
        assertEquals(2, scans)
        assertEquals(2, controller.state.value!!.newSongs.single().rows.size)
        assertEquals("a look starts no run", 0, syncs)
    }

    @Test
    fun aSongThatCameWhileAScanRanIsInTheListAfterIt() {
        songs = listOf(TestRows.complete(1))
        onScan = { pass -> if (pass == 2) songs = songs + TestRows.bare(2) }
        val gate = CompletableDeferred<Unit>()
        scanGate = gate
        controller.cameToFront()
        controller.cameToFront()
        gate.complete(Unit)
        assertEquals(2, controller.state.value!!.newSongs.single().rows.size)
        assertEquals(2, scans)
    }

    @Test
    fun cancelGoesToTheService() {
        controller.cancel()
        assertEquals(1, cancels)
    }

    @Test
    fun startingTheSyncRunsItOffTheMainThreadAndBuildsAgain() {
        controller.reload()
        val before = reads
        controller.startSync()
        assertEquals(1, syncs)
        assertTrue(reads > before)
    }

    private val music = StepStatus(SetupStep.READ_MEDIA_AUDIO, false, Fix.RequestPermission("p"))

    @Test
    fun aFixAsksForItsButtonAndAStillMissingPermissionCountsAsARefusal() {
        steps = listOf(music)
        val launched = mutableListOf<Fix>()
        controller.fix(music) { launched += it }
        assertEquals(listOf(music.fix), launched)
        controller.fixReturned()
        assertEquals(listOf(SetupStep.READ_MEDIA_AUDIO), refusals)
        assertTrue(controller.state.value != null)
    }

    @Test
    fun aGrantedPermissionIsNotARefusal() {
        steps = listOf(music.copy(met = true))
        controller.fix(music) {}
        controller.fixReturned()
        assertEquals(emptyList<SetupStep>(), refusals)
    }

    @Test
    fun aConsentOrASettingsPageIsNotARefusalEither() {
        val models = StepStatus(SetupStep.MODELS, false, Fix.DownloadModels(1, true, false))
        steps = listOf(models)
        controller.fix(models) {}
        controller.fixReturned()
        controller.fixReturned()
        assertEquals(emptyList<SetupStep>(), refusals)
    }

    private fun folded() =
        (controller.state.value!!.newSongs.single().fold as? GroupFold.Complete)?.folded

    @Test
    fun theFirstStateHasItsCompleteGroupsFolded() {
        songs = listOf(TestRows.complete(1))
        assertEquals(true, folded())
    }

    @Test
    fun nothingThatCompletesAGroupFoldsItBeforeTheListComesToTheFront() {
        assertNull(folded())
        // Each a way a build starts while the owner looks at the list, after a song was filled
        // by the job, the service, the owner in a song, a setting or another app.
        val causes =
            mapOf<String, () -> Unit>(
                "the job's run ended" to { runs.tryEmit(Unit) },
                "the service began a song" to
                    {
                        aligning.value = AligningNow("Teardrop", 1, 1, 0, 0)
                    },
                "the service ended" to { aligning.value = null },
                "the owner's change was written" to
                    {
                        covers.value =
                            OwnersNote(
                                TestRows.uri(1),
                                "Teardrop",
                                OwnersResult(listOf(ChangedPart.COVER)),
                            )
                    },
                "a setting or another app, read again" to { controller.reload() },
                "the filter, on" to { controller.toggleFilter() },
                "the filter, off" to { controller.toggleFilter() },
            )
        songs = listOf(TestRows.complete(1), TestRows.complete(2))
        for ((cause, build) in causes) {
            val before = reads
            build()
            assertTrue("$cause builds", reads > before)
            if (!controller.state.value!!.onlyMissing) assertEquals(cause, false, folded())
        }
        // The scan that follows coming to the front is no second front.
        scanGate = CompletableDeferred()
        songs = listOf(TestRows.complete(1), TestRows.bare(2))
        controller.cameToFront()
        songs = listOf(TestRows.complete(1), TestRows.complete(2))
        scanGate!!.complete(Unit)
        assertEquals(false, folded())
        controller.cameToFront()
        assertEquals(true, folded())
    }

    @Test
    fun aFoldedGroupThatGetsASongWithAGapOpensWithTheNextBuild() {
        songs = listOf(TestRows.complete(1))
        assertEquals(true, folded())
        songs = listOf(TestRows.complete(1), TestRows.bare(2))
        controller.reload()
        assertNull(folded())
        assertEquals(2, controller.state.value!!.newSongs.single().rows.size)
    }

    @Test
    fun theOwnersTapUnfoldsAGroupAndItStaysOpen() {
        songs = listOf(TestRows.complete(1))
        val id = (controller.state.value!!.newSongs.single().fold as GroupFold.Complete).id
        controller.toggleGroup(id)
        assertEquals(false, folded())
        assertEquals(1, controller.state.value!!.newSongs.single().rows.size)
        controller.cameToFront()
        assertEquals(false, folded())
        controller.toggleGroup(id)
        assertEquals(true, folded())
    }

    @Test
    fun theOwnersTapOnAGroupShowsAtOnceWithoutABuild() {
        songs = listOf(TestRows.complete(1))
        val id = (controller.state.value!!.newSongs.single().fold as GroupFold.Complete).id
        val before = reads
        controller.toggleGroup(id)
        assertEquals(false, folded())
        assertEquals(1, controller.state.value!!.newSongs.single().rows.size)
        controller.toggleGroup(id)
        assertEquals(true, folded())
        assertEquals(0, controller.state.value!!.newSongs.single().rows.size)
        assertEquals(before, reads)
    }

    @Test
    fun aBuildThatWasUnderWayDuringTheTapDoesNotFoldTheGroupAgain() {
        songs = listOf(TestRows.complete(1))
        val id = (controller.state.value!!.newSongs.single().fold as GroupFold.Complete).id
        lateInABuild = {
            lateInABuild = {}
            controller.toggleGroup(id)
        }
        val before = reads
        controller.reload()
        // Open with the very build that had it folded; no second one puts it right.
        assertEquals(false, folded())
        assertEquals(before + 1, reads)
    }

    @Test
    fun theOrderIsKeptAndTheNextBuildHasIt() {
        assertEquals(ListOrder.TIME, controller.state.value!!.order)
        controller.setOrder(ListOrder.NAME)
        assertEquals(ListOrder.NAME, fold.order)
        assertEquals(3, controller.state.value!!.letters!!.sumOf { it.rows.size })
        controller.setOrder(ListOrder.TIME)
        assertNull(controller.state.value!!.letters)
    }

    // ---- suggestions: the place, the numbers and the reads (app-shell-75) ----

    private fun suggested() =
        controller.state.value!!.suggested.map { it.uri.lastPathSegment!!.toInt() }.toSet()

    private fun waiting(id: Int, item: SuggestionItem, kind: SuggestionKind) =
        WaitingKind(TestRows.uri(id), TestRows.stamp, item, kind)

    private fun shown() =
        controller.state.value!!.songs.map { it.row.uri.lastPathSegment!!.toInt() }.toSet()

    @Test
    fun thePlaceSuggestionsHasTheSongsWithSuggestionsAndThePlaceSongsAllOfThem() {
        answers =
            Answers(
                listOf(
                    waiting(2, SuggestionItem.ALBUM, SuggestionKind.FILLS),
                    waiting(3, SuggestionItem.YEAR, SuggestionKind.DIFFERS),
                ),
                emptyList(),
            )
        controller.reload()
        assertEquals(2, controller.state.value!!.suggestionSongs)
        assertFalse(controller.state.value!!.onlySuggestions)
        controller.lookThrough()
        assertTrue(controller.state.value!!.onlySuggestions)
        assertEquals(setOf(2, 3), suggested())
        controller.showSongs()
        assertFalse(controller.state.value!!.onlySuggestions)
        assertEquals(setOf(1, 2, 3), shown())
    }

    @Test
    fun lookThroughShowsThePlaceClosesTheSearchAndTwiceLeavesItShown() {
        answers =
            Answers(listOf(waiting(2, SuggestionItem.ALBUM, SuggestionKind.FILLS)), emptyList())
        controller.reload()
        controller.search.open()
        controller.lookThrough()
        controller.lookThrough()
        assertNull(controller.search.input)
        assertTrue(controller.state.value!!.onlySuggestions)
        assertEquals(setOf(2), suggested())
    }

    @Test
    fun whenTheLastSuggestionGoesThePlaceStaysAndIsEmpty() {
        answers =
            Answers(listOf(waiting(2, SuggestionItem.ALBUM, SuggestionKind.FILLS)), emptyList())
        controller.reload()
        controller.lookThrough()
        assertEquals(setOf(2), suggested())
        answers = Answers.NONE
        runs.tryEmit(Unit)
        assertTrue(controller.state.value!!.onlySuggestions)
        assertEquals(emptySet<Int>(), suggested())
        // A suggestion that comes later is there, and only the owner changes the place.
        answers =
            Answers(listOf(waiting(3, SuggestionItem.ALBUM, SuggestionKind.FILLS)), emptyList())
        runs.tryEmit(Unit)
        assertEquals(1, controller.state.value!!.suggestionSongs)
        assertEquals(setOf(3), suggested())
        controller.showSongs()
        runs.tryEmit(Unit)
        assertFalse(controller.state.value!!.onlySuggestions)
        assertEquals(setOf(1, 2, 3), shown())
    }

    @Test
    fun changingThePlaceReadsNothingAndStartsNothing() {
        controller.reload()
        val before = listOf(answerReads, scans, syncs)
        controller.lookThrough()
        controller.showSongs()
        assertEquals(before, listOf(answerReads, scans, syncs))
    }

    @Test
    fun theAnswersAreReadOncePerBuildWhateverTheNumberOfSongs() {
        songs = (1..3_000).map { TestRows.complete(it) }
        controller.reload()
        val before = answerReads
        controller.reload()
        assertEquals(before + 1, answerReads)
        assertEquals(3_000, controller.state.value!!.songs.size)
    }

    @Test
    fun suggestionsThatComeAreReadAgainWithoutStartingAnythingAndWithoutADifferentList() {
        controller.reload()
        val scansBefore = scans
        val syncsBefore = syncs
        val first = controller.state.value!!
        answers =
            Answers(listOf(waiting(2, SuggestionItem.ALBUM, SuggestionKind.FILLS)), emptyList())
        runs.tryEmit(Unit)
        val second = controller.state.value!!
        assertEquals(1, second.suggestionSongs)
        assertEquals(1, second.writableSongs)
        // Nothing else moved: the same songs in the same order, no scan, no run.
        assertEquals(first.songs.map { it.row.uri }, second.songs.map { it.row.uri })
        assertEquals(scansBefore, scans)
        assertEquals(syncsBefore, syncs)
        // A build with the same answers is the same state: nothing is drawn again for it.
        runs.tryEmit(Unit)
        assertEquals(second, controller.state.value)
    }

    @Test
    fun theListFollowsTheModeTheSettingsSetWhenItComesToTheFrontWithoutARestart() {
        answers =
            Answers(listOf(waiting(2, SuggestionItem.ALBUM, SuggestionKind.FILLS)), emptyList())
        controller.cameToFront()
        assertEquals(
            ng.tshia.tiggidytaggidy.library.WriteMode.AUTOMATIC,
            controller.state.value!!.mode,
        )
        assertFalse(controller.state.value!!.offersSuggestions)
        // The owner switches to "Ask first" in the settings and comes back.
        settings = SettingsSnapshot(writeMode = ng.tshia.tiggidytaggidy.library.WriteMode.MANUAL)
        controller.cameToFront()
        assertEquals(
            ng.tshia.tiggidytaggidy.library.WriteMode.MANUAL,
            controller.state.value!!.mode,
        )
        assertTrue(controller.state.value!!.offersSuggestions)
        // And back to "Just do it": the card goes, the quiet sign stays.
        settings = SettingsSnapshot(writeMode = ng.tshia.tiggidytaggidy.library.WriteMode.AUTOMATIC)
        controller.cameToFront()
        assertFalse(controller.state.value!!.offersSuggestions)
        assertEquals(1, controller.state.value!!.suggestionSongs)
    }

    @Test
    fun everyBuildSaysHowManySongsAreCompleteAndGoesOnWhenThatCannotBeKept() {
        val kept = mutableListOf<Pair<Int, Int>>()
        keepShare = { done, total -> kept += done to total }
        songs = listOf(TestRows.complete(1), TestRows.bare(2), TestRows.bare(3))
        controller.cameToFront()
        assertEquals(1 to 3, kept.last())
        keepShare = { _, _ -> throw IllegalStateException("the disk is full") }
        songs = songs + TestRows.bare(4)
        controller.reload()
        assertEquals(4, controller.state.value!!.songs.size)
    }
}
