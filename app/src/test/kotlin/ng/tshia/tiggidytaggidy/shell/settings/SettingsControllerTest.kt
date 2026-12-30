package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.FixTracker
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.ColourChoice
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SettingsControllerTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("settings-controller", Context.MODE_PRIVATE)
    private val libraryPrefs =
        context.getSharedPreferences("settings-library", Context.MODE_PRIVATE)
    private val store =
        SettingsStore(
            prefs,
            ExistingSongsStore(libraryPrefs),
            CheckIntervalStore(libraryPrefs),
            setupFinished = { true },
        )
    private var reads = 0
    private var steps = emptyList<StepStatus>()
    private val intervals = mutableListOf<CheckInterval>()
    private var downloads = 0
    private var deletes = 0
    private var genreMoodDownloads = 0
    private var genreMoodDeletes = 0
    private var undoDeletes = 0
    private val refusals = mutableListOf<SetupStep>()

    @Before
    fun clean() {
        prefs.edit().clear().commit()
        libraryPrefs.edit().clear().commit()
    }

    private val controller by lazy {
        SettingsController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            store = store,
            read = {
                reads++
                SettingsInput(
                    store.snapshot(),
                    store.interval,
                    emptyMap<String, FileState>(),
                    false,
                    Manifest.PINNED,
                    steps,
                )
            },
            actions =
                SettingsActions(
                    changeInterval = {
                        intervals += it
                        store.interval = it
                    },
                    download = { downloads++ },
                    deleteModels = { deletes++ },
                    downloadGenreMood = { genreMoodDownloads++ },
                    deleteGenreMood = { genreMoodDeletes++ },
                    deleteUndo = { undoDeletes++ },
                ),
            fixes = FixTracker({ steps }, { refusals += it }),
        )
    }

    @Test
    fun theStateIsNullUntilTheFirstBuild() {
        assertNull(controller.state.value)
        controller.reload()
        assertEquals(1, reads)
        assertEquals(BarItem.entries.size, controller.state.value!!.bar.size)
    }

    @Test
    fun aSwitchTakesEffectAtOnceInTheStoreAndTheState() {
        controller.setOnBar(BarItem.MOOD, false)
        assertFalse(store.isOnBar(BarItem.MOOD))
        assertEquals(
            false,
            controller.state.value!!.bar.single { it.item == BarItem.MOOD }.on,
        )
        assertFalse(BarItem.MOOD in store.barItems)
        controller.setOnBar(BarItem.MOOD, true)
        assertTrue(store.isOnBar(BarItem.MOOD))
    }

    @Test
    fun coverHasNoSingleSwitch() {
        // SPEC-says-what-it-does 26: the screen sets the two cover switches apart.
        controller.setCoverFill(false)
        assertFalse(store.coverFill)
        assertTrue("improve is not touched by fill", store.coverImprove)
        assertEquals(false, controller.state.value!!.coverFill)
        assertEquals(true, controller.state.value!!.coverImprove)
        assertEquals(false, controller.state.value!!.bar.single { it.item == BarItem.COVER }.on)
        controller.setCoverImprove(false)
        assertFalse(store.coverImprove)
        assertFalse(store.isOnBar(BarItem.COVER))
        assertEquals(false, controller.state.value!!.coverImprove)
        assertEquals(false, controller.state.value!!.coverQualityEnabled)
        controller.setCoverFill(true)
        assertTrue(store.coverFill)
        assertFalse("fill is not touched by improve", store.coverImprove)
        assertTrue(store.isOnBar(BarItem.COVER))
        controller.setCoverImprove(true)
        assertEquals(CoverSwitches(fill = true, improve = true), store.coverSwitches)
    }

    @Test
    fun theGroupingAndTheExistingSongsAreStored() {
        controller.setGrouping(Grouping.DAY)
        assertEquals(Grouping.DAY, store.grouping)
        assertEquals(Grouping.DAY, controller.state.value!!.grouping)
        controller.setWorkOnExisting(false)
        assertFalse(store.workOnExisting)
        assertFalse(controller.state.value!!.workOnExisting)
    }

    @Test
    fun theLyricsCheckIsStoredAndTheStateFollows() {
        assertFalse(store.checkLyrics)
        controller.setCheckLyrics(true)
        assertTrue(store.checkLyrics)
        assertTrue(controller.state.value!!.checkLyrics)
        controller.setCheckLyrics(false)
        assertFalse(controller.state.value!!.checkLyrics)
    }

    @Test
    fun theNewsSwitchIsSetUntilTakenOutAndTheStateFollows() {
        assertTrue(store.newsWanted)
        controller.setNewsWanted(false)
        assertFalse(store.newsWanted)
        assertFalse(controller.state.value!!.newsWanted)
        controller.setNewsWanted(true)
        assertTrue(controller.state.value!!.newsWanted)
    }

    @Test
    fun theCoverQualityIsStoredAndTheStateFollows() {
        controller.setCoverQuality(CoverQuality.HUGE)
        assertEquals(CoverQuality.HUGE, store.coverQuality)
        assertEquals(CoverQuality.HUGE, controller.state.value!!.coverQuality)
    }

    @Test
    fun theCoverLimitIsStoredAndTheStateFollows() {
        controller.setCoverShrink(true)
        assertEquals(1200u, store.coverMaxSide)
        assertEquals(true, controller.state.value!!.coverShrink)
        controller.setCoverLimit(CoverLimit.PX_2000)
        assertEquals(2000u, store.coverMaxSide)
        assertEquals(CoverLimit.PX_2000, controller.state.value!!.coverLimit)
        controller.setCoverShrink(false)
        assertNull(store.coverMaxSide)
        assertEquals(false, controller.state.value!!.coverShrink)
    }

    @Test
    fun theColoursAreStoredAndAnnouncedAtOnce() {
        assertEquals(ColourChoice(ColourSource.ORIGINAL), controller.colours.value)
        controller.setColours(ColourSource.MATERIAL_YOU)
        assertEquals(ColourSource.MATERIAL_YOU, store.colours)
        assertEquals(ColourChoice(ColourSource.MATERIAL_YOU), controller.colours.value)
        assertEquals(ColourSource.MATERIAL_YOU, controller.state.value!!.colours)
    }

    @Test
    fun theOwnColoursBlockIsStoredAndAnnouncedAtOnceAndKeptWhenTheSourceChanges() {
        controller.setColours(ColourSource.OWN)
        controller.setColourBlock(2)
        assertEquals(2, store.colourBlock)
        assertEquals(ColourChoice(ColourSource.OWN, 2), controller.colours.value)
        assertEquals(2, controller.state.value!!.colourBlock)
        controller.setColours(ColourSource.ORIGINAL)
        assertEquals(ColourChoice(ColourSource.ORIGINAL, 2), controller.colours.value)
        controller.setColours(ColourSource.OWN)
        assertEquals(ColourChoice(ColourSource.OWN, 2), controller.colours.value)
    }

    @Test
    fun theThicknessOfTheTextsIsStoredAndAnnouncedAtOnce() {
        assertEquals(TextThickness.MEDIUM, controller.textThickness.value)
        controller.setTextThickness(TextThickness.BOLD)
        assertEquals(TextThickness.BOLD, store.textThickness)
        assertEquals(TextThickness.BOLD, controller.textThickness.value)
        assertEquals(TextThickness.BOLD, controller.state.value!!.textThickness)
    }

    @Test
    fun theColoursStartFromTheStore() {
        store.colours = ColourSource.OWN
        store.colourBlock = 10
        assertEquals(ColourChoice(ColourSource.OWN, 10), controller.colours.value)
    }

    @Test
    fun theIntervalGoesThroughTheSchedulerAction() {
        controller.setInterval(CheckInterval.HOUR_12)
        assertEquals(listOf(CheckInterval.HOUR_12), intervals)
        assertEquals(CheckInterval.HOUR_12, controller.state.value!!.interval)
    }

    @Test
    fun deletingTheUndoDataRunsItsActionAndBuildsAgain() {
        controller.reload()
        val before = reads
        controller.deleteUndo()
        assertEquals(1, undoDeletes)
        assertEquals(0, deletes)
        assertEquals(before + 1, reads)
    }

    @Test
    fun downloadAndDeleteRunTheirActionAndBuildAgain() {
        controller.reload()
        val before = reads
        controller.download()
        controller.deleteModels()
        assertEquals(1, downloads)
        assertEquals(1, deletes)
        assertEquals(before + 2, reads)
    }

    @Test
    fun theGenreMoodSectionHasItsOwnDownloadAndDelete() {
        controller.reload()
        val before = reads
        controller.downloadGenreMood()
        controller.deleteGenreMood()
        assertEquals(1, genreMoodDownloads)
        assertEquals(1, genreMoodDeletes)
        assertEquals(0, downloads)
        assertEquals(0, deletes)
        assertEquals(before + 2, reads)
    }

    @Test
    fun aRefusedDialogIsCountedWhenTheFixComesBack() {
        val music = StepStatus(SetupStep.READ_MEDIA_AUDIO, false, Fix.RequestPermission("p"))
        steps = listOf(music)
        val launched = mutableListOf<Fix>()
        controller.fix(music) { launched += it }
        assertEquals(listOf(music.fix), launched)
        controller.fixReturned()
        assertEquals(listOf(SetupStep.READ_MEDIA_AUDIO), refusals)
        assertTrue(controller.state.value != null)
    }
}
