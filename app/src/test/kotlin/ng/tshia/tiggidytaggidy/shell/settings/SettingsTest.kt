package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.LibraryWorkerFactory
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.library.existingSongsStore
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class SettingsTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun store() = settingsStore(context)

    @Test
    fun defaultsAreEveryItemOnWeekAndTheLibraryDefaults() {
        val settings = store()
        assertEquals(BarItem.entries, settings.barItems)
        assertTrue(BarItem.entries.all(settings::isOnBar))
        assertTrue(settings.lyricsWanted)
        assertEquals(Grouping.WEEK, settings.grouping)
        assertEquals(Grouping.WEEK, Grouping.DEFAULT)
        assertTrue(settings.workOnExisting)
        assertFalse(settings.checkLyrics)
        assertEquals(CheckInterval.DEFAULT, settings.interval)
    }

    @Test
    fun aDroppedItemIsLeftOutOfTheBarList() {
        val settings = store()
        settings.setOnBar(BarItem.BPM, false)
        assertFalse(settings.isOnBar(BarItem.BPM))
        assertEquals(BarItem.entries - BarItem.BPM, settings.barItems)
        settings.setOnBar(BarItem.BPM, true)
        assertEquals(BarItem.entries, settings.barItems)
    }

    @Test
    fun everyItemHasItsOwnSwitch() {
        val settings = store()
        BarItem.entries.forEach { dropped ->
            settings.setOnBar(dropped, false)
            assertEquals(BarItem.entries - dropped, settings.barItems)
            settings.setOnBar(dropped, true)
        }
    }

    @Test
    fun lyricsWantedFollowsTheSyncedLyricsSwitch() {
        val settings = store()
        settings.setOnBar(BarItem.SYNCED_LYRICS, false)
        assertFalse(settings.lyricsWanted)
        settings.setOnBar(BarItem.SYNCED_LYRICS, true)
        assertTrue(settings.lyricsWanted)
    }

    @Test
    fun groupingRoundTripsAndUnknownReadsAsDefault() {
        val settings = store()
        Grouping.entries.forEach {
            settings.grouping = it
            assertEquals(it, settings.grouping)
        }
        context
            .getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit()
            .putString("grouping", "YEAR")
            .commit()
        assertEquals(Grouping.DEFAULT, settings.grouping)
    }

    @Test
    fun coverQualityDefaultsToNiceRoundTripsAndUnknownReadsAsDefault() {
        val settings = store()
        assertEquals(CoverQuality.NICE, settings.coverQuality)
        assertEquals(CoverQuality.NICE, CoverQuality.DEFAULT)
        assertEquals(listOf(600, 800, 1000), CoverQuality.entries.map { it.minPx })
        CoverQuality.entries.forEach {
            settings.coverQuality = it
            assertEquals(it, settings.coverQuality)
            assertEquals(it, settings.snapshot().coverQuality)
        }
        context
            .getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit()
            .putString("cover_quality", "HUGE")
            .commit()
        assertEquals(CoverQuality.DEFAULT, settings.coverQuality)
    }

    @Test
    fun coloursDefaultToTheAppSchemeRoundTripAndUnknownReadsAsDefault() {
        val settings = store()
        assertEquals(ColourSource.APP, settings.colours)
        assertEquals(ColourSource.APP, ColourSource.DEFAULT)
        ColourSource.entries.forEach {
            settings.colours = it
            assertEquals(it, settings.colours)
        }
        context
            .getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit()
            .putString("colours", "NEON")
            .commit()
        assertEquals(ColourSource.DEFAULT, settings.colours)
    }

    @Test
    fun everythingSurvivesANewStoreObject() {
        val first = store()
        first.setOnBar(BarItem.MOOD, false)
        first.grouping = Grouping.MONTH
        first.coverQuality = CoverQuality.EPIC
        first.colours = ColourSource.MATERIAL_YOU
        first.workOnExisting = false
        first.checkLyrics = true
        first.interval = CheckInterval.HOUR_4
        val second = store()
        assertEquals(BarItem.entries - BarItem.MOOD, second.barItems)
        assertEquals(Grouping.MONTH, second.grouping)
        assertEquals(CoverQuality.EPIC, second.coverQuality)
        assertEquals(ColourSource.MATERIAL_YOU, second.colours)
        assertFalse(second.workOnExisting)
        assertTrue(second.checkLyrics)
        assertEquals(CheckInterval.HOUR_4, second.interval)
    }

    @Test
    fun existingSongsAndIntervalLiveInTheLibraryStores() {
        val settings = store()
        settings.workOnExisting = false
        settings.interval = CheckInterval.HOUR_1
        assertFalse(existingSongsStore(context).workOnExisting)
        assertEquals(CheckInterval.HOUR_1, checkIntervalStore(context).interval)
        existingSongsStore(context).workOnExisting = true
        checkIntervalStore(context).interval = CheckInterval.HOUR_4
        assertTrue(settings.workOnExisting)
        assertEquals(CheckInterval.HOUR_4, settings.interval)
    }

    @Test
    fun droppingLyricsReachesThePipelineOfTheWorkerFactoryAtOnce() = runBlocking {
        val sink = LibraryWorkerFactory(context).currentSink()
        val song =
            Song(
                Uri.parse("content://media/external/audio/media/1"),
                "Download/",
                "song1.mp3",
                "audio/mpeg",
                180_000L,
                1L,
            )
        // Wanted: the pipeline tries to open the (missing) file and says so. Skipped either way.
        assertEquals(SinkResult.SKIPPED, sink.process(song))
        assertEquals(1, openAttempts())
        // Dropped, on the same sink: skipped before the file is opened or LRCLIB is asked.
        store().setOnBar(BarItem.SYNCED_LYRICS, false)
        assertEquals(SinkResult.SKIPPED, sink.process(song))
        assertEquals(1, openAttempts())
        store().setOnBar(BarItem.SYNCED_LYRICS, true)
        assertEquals(SinkResult.SKIPPED, sink.process(song))
        assertEquals(2, openAttempts())
    }

    private fun openAttempts() =
        ShadowLog.getLogsForTag("TiggidyPipeline").count { "cannot open song1.mp3" in it.msg }
}
