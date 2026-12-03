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
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.settings.FoldStore
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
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
    private var scanGate: CompletableDeferred<Unit>? = null
    private var scans = 0
    private var short = false
    private var lastRunSongs = 0
    private var cancels = 0
    private var syncs = 0
    private val refusals = mutableListOf<SetupStep>()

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
                    settings = { SettingsSnapshot() },
                    steps = { steps },
                    storageShort = { short },
                    lastRunSongs = { lastRunSongs },
                ),
            builder = ListStateBuilder({ _, _ -> Memory.New }),
            fold = fold,
            aligning = aligning,
            scan = {
                scans++
                scanGate?.await()
                ScanResult.DONE
            },
            cancelAlignment = { cancels++ },
            synchroniseNow = { syncs++ },
            recordRefusal = { refusals += it },
            runs = runs,
            takeBackLastRun = {
                lastRunSongs = 0
                LastRunResult(2, 1)
            },
        )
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
        assertEquals(1, controller.state.value!!.existing.groups.single().rows.size)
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
    fun aScanThatStillRunsIsNotStartedTwice() {
        val gate = CompletableDeferred<Unit>()
        scanGate = gate
        controller.cameToFront()
        controller.cameToFront()
        assertEquals(1, scans)
        gate.complete(Unit)
        controller.cameToFront()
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
}
