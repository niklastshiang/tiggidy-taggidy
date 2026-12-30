package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.fillableItems
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.LibraryWorkerFactory
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.library.existingSongsStore
import ng.tshia.tiggidytaggidy.shell.setup.BarChoice
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourChoice
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun defaultsAreEveryItemButTheThreeOfRelease10OnWeekAndTheLibraryDefaults() {
        val settings = store()
        val off = setOf(BarItem.ALBUM_ARTIST, BarItem.DISC_NUMBER, BarItem.LOUDNESS)
        assertEquals(BarItem.entries - off, settings.barItems)
        assertEquals(off, BarItem.entries.filterNot(settings::isOnBar).toSet())
        assertTrue(settings.lyricsWanted)
        assertEquals(Grouping.WEEK, settings.grouping)
        assertEquals(Grouping.WEEK, Grouping.DEFAULT)
        assertTrue(settings.workOnExisting)
        assertFalse(settings.checkLyrics)
        assertEquals(CheckInterval.DEFAULT, settings.interval)
    }

    @Test
    fun theWriteModeIsAutomaticByDefaultAlsoAfterAnUpdateFromRelease6() {
        // Release 6's preferences have every other setting and no write mode, and its setup was
        // finished (an installation whose setup is not finished is manual until it chooses).
        ng.tshia.tiggidytaggidy.shell.setup.setupStore(context).finished = true
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        prefs.edit().clear().putString("grouping", "DAY").putBoolean("check_lyrics", true).commit()
        assertEquals(WriteMode.AUTOMATIC, store().writeMode)
        assertEquals(WriteMode.AUTOMATIC, WriteMode.DEFAULT)
    }

    @Test
    fun theWriteModeIsKeptAndReadAgainForEveryWriteWithoutARestart() {
        val first = store()
        first.writeMode = WriteMode.MANUAL
        assertEquals(WriteMode.MANUAL, first.writeMode)
        assertEquals(WriteMode.MANUAL, store().writeMode)
        first.writeMode = WriteMode.AUTOMATIC
        assertEquals(WriteMode.AUTOMATIC, store().writeMode)
    }

    @Test
    fun aWriteModeThisBuildDoesNotKnowReadsAsManualSoNothingIsWrittenWithoutConsent() {
        context
            .getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit()
            .putString("write_mode", "SOMETHING_LATER")
            .commit()
        assertEquals(WriteMode.MANUAL, store().writeMode)
    }

    @Test
    fun aDroppedItemIsLeftOutOfTheBarList() {
        val settings = store()
        settings.setOnBar(BarItem.BPM, false)
        assertFalse(settings.isOnBar(BarItem.BPM))
        assertEquals(atFirst - BarItem.BPM, settings.barItems)
        settings.setOnBar(BarItem.BPM, true)
        assertEquals(atFirst, settings.barItems)
    }

    private val new = listOf(BarItem.ALBUM_ARTIST, BarItem.DISC_NUMBER, BarItem.LOUDNESS)
    private val atFirst = BarItem.entries - new.toSet()

    @Test
    fun theItemsOfReleaseTenAreOffUntilTheOwnerSwitchesThemOn() {
        val settings = store()
        assertEquals(atFirst, settings.barItems)
        assertEquals(atFirst, SettingsSnapshot().barItems)
        assertEquals(atFirst.toSet(), BarChoice.DEFAULT.items)
        new.forEach { settings.setOnBar(it, true) }
        assertEquals(BarItem.entries, store().barItems)
        new.forEach { settings.setOnBar(it, false) }
        assertEquals(atFirst, store().barItems)
    }

    @Test
    fun everyItemHasItsOwnSwitch() {
        val settings = store()
        new.forEach { settings.setOnBar(it, true) }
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
    fun theThicknessOfTheTextsRoundTripsAndUnknownReadsAsDefault() {
        val settings = store()
        assertEquals(TextThickness.MEDIUM, settings.textThickness)
        TextThickness.entries.forEach {
            settings.textThickness = it
            assertEquals(it, settings.textThickness)
        }
        context
            .getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit()
            .putString("text_thickness", "HEAVY")
            .commit()
        assertEquals(TextThickness.DEFAULT, settings.textThickness)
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
        assertEquals(listOf(500, 800, 1000), CoverQuality.entries.map { it.minPx })
        CoverQuality.entries.forEach {
            settings.coverQuality = it
            assertEquals(it, settings.coverQuality)
            assertEquals(it, settings.snapshot().coverQuality)
        }
        context
            .getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit()
            .putString("cover_quality", "LOVELY")
            .commit()
        assertEquals(CoverQuality.DEFAULT, settings.coverQuality)
    }

    @Test
    fun theStoredNamesOfEarlierStepsReadAsTheHugeStepAndNothingIsWrittenBack() {
        val settings = store()
        for (old in listOf("EPIC", "SHARP")) {
            prefs().edit().putString("cover_quality", old).commit()
            assertEquals(old, CoverQuality.HUGE, settings.coverQuality)
            assertEquals(old, 1000, settings.coverQuality.minPx)
            assertEquals(old, CoverQuality.HUGE, settings.snapshot().coverQuality)
            assertEquals(old, prefs().getString("cover_quality", null))
        }
    }

    @Test
    fun aStepChosenBeforeReleaseTenKeepsItsNameAndGetsItsNewSize() {
        val settings = store()
        for ((stored, px) in listOf("OKAY" to 500, "NICE" to 800, "HUGE" to 1000)) {
            prefs().edit().putString("cover_quality", stored).commit()
            assertEquals(stored, settings.coverQuality.name)
            assertEquals(stored, px, settings.coverQuality.minPx)
            assertEquals(stored, prefs().getString("cover_quality", null))
        }
    }

    private fun prefs() = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    @Test
    fun coloursDefaultToTheOriginalStyleRoundTripAndUnknownReadsAsDefault() {
        val settings = store()
        assertEquals(ColourSource.ORIGINAL, settings.colours)
        assertEquals(ColourSource.ORIGINAL, ColourSource.DEFAULT)
        ColourSource.entries.forEach {
            settings.colours = it
            assertEquals(it, settings.colours)
        }
        prefs().edit().putString("colour_source", "NEON").commit()
        assertEquals(ColourSource.DEFAULT, settings.colours)
    }

    @Test
    fun theOwnColoursBlockDefaultsToVioletRoundTripsAndStaysWhenTheSourceChanges() {
        val settings = store()
        assertEquals(ColourBlocks.VIOLET, settings.colourBlock)
        for (block in 0 until ColourBlocks.COUNT) {
            settings.colourBlock = block
            assertEquals(block, settings.colourBlock)
            assertEquals(block, settings.snapshot().colourBlock)
        }
        settings.colourBlock = 4
        settings.colours = ColourSource.OWN
        settings.colours = ColourSource.MATERIAL_YOU
        settings.colours = ColourSource.ORIGINAL
        assertEquals(4, settings.colourBlock)
        settings.colours = ColourSource.OWN
        assertEquals(4, settings.colourBlock)
        assertEquals(ColourChoice(ColourSource.OWN, 4), settings.snapshot().colourChoice)
    }

    @Test
    fun aStoredBlockOutsideTheRangeIsBroughtBackIntoIt() {
        val settings = store()
        prefs().edit().putInt("colour_block", 99).commit()
        assertEquals(ColourBlocks.COUNT - 1, settings.colourBlock)
        prefs().edit().putInt("colour_block", -1).commit()
        assertEquals(0, settings.colourBlock)
    }

    private fun migrated(stored: String?): SettingsStore {
        prefs().edit().clear().apply { if (stored != null) putString("colours", stored) }.commit()
        return store()
    }

    @Test
    fun theEarlierBuildsStoredValuesAreMigratedToTheNewChoices() {
        val table =
            mapOf(
                "APP" to (ColourSource.ORIGINAL to ColourBlocks.VIOLET),
                "MATERIAL_YOU" to (ColourSource.MATERIAL_YOU to ColourBlocks.VIOLET),
                "BLUE" to (ColourSource.OWN to 8),
                "TEAL" to (ColourSource.OWN to 6),
                "GREEN" to (ColourSource.OWN to 4),
                "ORANGE" to (ColourSource.OWN to 1),
                "GRAPHITE" to (ColourSource.OWN to 8),
                "NEON" to (ColourSource.ORIGINAL to ColourBlocks.VIOLET),
            )
        for ((stored, expected) in table) {
            val settings = migrated(stored)
            assertEquals(stored, expected.first, settings.colours)
            assertEquals(stored, expected.second, settings.colourBlock)
            assertFalse(stored, prefs().contains("colours"))
        }
    }

    @Test
    fun aMigratedChoiceIsStoredOnceSoLaterChangesAreNotUndone() {
        val first = migrated("TEAL")
        first.colours = ColourSource.ORIGINAL
        val second = store()
        assertEquals(ColourSource.ORIGINAL, second.colours)
        assertEquals(6, second.colourBlock)
        second.colours = ColourSource.OWN
        assertEquals(6, store().colourBlock)
    }

    @Test
    fun aChoiceAlreadyMadeWithTheNewControlWinsOverALeftoverOldValue() {
        prefs()
            .edit()
            .clear()
            .putString("colours", "BLUE")
            .putString("colour_source", "MATERIAL_YOU")
            .putInt("colour_block", 2)
            .commit()
        val settings = store()
        assertEquals(ColourSource.MATERIAL_YOU, settings.colours)
        assertEquals(2, settings.colourBlock)
        assertFalse(prefs().contains("colours"))
    }

    @Test
    fun everythingSurvivesANewStoreObject() {
        val first = store()
        first.setOnBar(BarItem.MOOD, false)
        first.setOnBar(BarItem.LOUDNESS, true)
        first.grouping = Grouping.MONTH
        first.coverQuality = CoverQuality.HUGE
        first.colours = ColourSource.OWN
        first.colourBlock = 7
        first.workOnExisting = false
        first.checkLyrics = true
        first.interval = CheckInterval.HOUR_4
        val second = store()
        val off = setOf(BarItem.ALBUM_ARTIST, BarItem.DISC_NUMBER, BarItem.MOOD)
        assertEquals(BarItem.entries - off, second.barItems)
        assertEquals(Grouping.MONTH, second.grouping)
        assertEquals(CoverQuality.HUGE, second.coverQuality)
        assertEquals(ColourSource.OWN, second.colours)
        assertEquals(7, second.colourBlock)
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
    fun coversAreNotMadeSmallerUntilTheOwnerSaysSo() {
        val settings = store()
        assertFalse(settings.coverShrink)
        assertNull(settings.coverMaxSide)
        assertNull(SettingsSnapshot().coverMaxSide)
        // The size is kept while the switch is off, and means nothing.
        settings.coverLimit = CoverLimit.PX_1500
        assertNull(settings.coverMaxSide)
        assertNull(settings.snapshot().coverMaxSide)
        settings.coverShrink = true
        assertEquals(1500u, store().coverMaxSide)
        assertEquals(1500u, store().snapshot().coverMaxSide)
        prefs().edit().putString("cover_limit", "PX_9").commit()
        assertEquals(CoverLimit.DEFAULT, settings.coverLimit)
        assertEquals(listOf(1200, 1500, 2000), CoverLimit.entries.map { it.maxPx })
    }

    @Test
    fun droppingItemsReachesThePipelineOfTheWorkerFactoryAtOnce() = runBlocking {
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
        // Lyrics dropped, the cover still wanted: the file is opened for the cover.
        store().setOnBar(BarItem.SYNCED_LYRICS, false)
        assertEquals(SinkResult.SKIPPED, sink.process(song))
        assertEquals(2, openAttempts())
        // Nothing the job fills left on the bar: skipped before the file is opened.
        for (item in fillableItems()) store().setOnBar(item, false)
        assertEquals(SinkResult.SKIPPED, sink.process(song))
        assertEquals(2, openAttempts())
        store().setOnBar(BarItem.SYNCED_LYRICS, true)
        assertEquals(SinkResult.SKIPPED, sink.process(song))
        assertEquals(3, openAttempts())
    }

    private fun openAttempts() =
        ShadowLog.getLogsForTag("TiggidyPipeline").count { "cannot open song1.mp3" in it.msg }
}
