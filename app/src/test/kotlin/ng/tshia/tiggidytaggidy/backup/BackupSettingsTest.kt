package ng.tshia.tiggidytaggidy.backup

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.settings.CoverLimit
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality
import ng.tshia.tiggidytaggidy.shell.settings.Grouping
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The settings in a backup (SPEC-backup 1, 7, 8 and 11). */
@RunWith(RobolectricTestRunner::class)
class BackupSettingsTest {
    private val old = Phone(RuntimeEnvironment.getApplication())
    private val new = Phone(RuntimeEnvironment.getApplication())

    @After
    fun tearDown() {
        old.database.close()
        new.database.close()
    }

    private fun move() {
        for ((name, value) in new.settings.known(old.settings.read())) new.settings.set(name, value)
    }

    @Test
    fun everySettingArrivesAsItWas() {
        with(old.store) {
            for (item in BarItem.entries) setOnBar(item, !isOnBar(item))
            coverFill = false
            coverImprove = false
            coverQuality = CoverQuality.HUGE
            coverShrink = true
            coverLimit = CoverLimit.PX_2000
            grouping = Grouping.DAY
            colours = ColourSource.OWN
            colourBlock = 3
            textThickness = TextThickness.BOLD
            workOnExisting = !workOnExisting
            checkLyrics = true
            manualMetered = true
            lookupsMetered = true
            modelsMetered = true
            newsWanted = false
            interval = CheckInterval.WEEK_1
            writeMode = WriteMode.MANUAL
        }
        val differs = new.settings.read().filter { it != entry(it.key) }.keys
        assertEquals("the test turns every setting", old.settings.read().keys, differs)
        move()
        assertEquals(old.settings.read(), new.settings.read())
        assertEquals(old.store.barItems, new.store.barItems)
        assertEquals(CheckInterval.WEEK_1, new.store.interval)
        assertEquals(WriteMode.MANUAL, new.store.writeMode)
    }

    @Test
    fun theTwoCoverSwitchesAreNotMixedUp() {
        old.store.coverFill = false
        move()
        assertFalse(new.store.coverFill)
        assertTrue(new.store.coverImprove)
    }

    @Test
    fun theDownloadsFollowARestoredSwitchForMobileData() {
        val seen = mutableListOf<Boolean>()
        val settings = BackupSettings(new.store, { seen += new.store.modelsMetered }) {}
        settings.set("models_mobile_data", "true")
        settings.set("mobile_data", "true")
        assertEquals(listOf(true), seen)
    }

    private fun entry(name: String) = old.settings.read().entries.first { it.key == name }

    /** The names are part of the file's form: a name that goes makes older backups say less. */
    @Test
    fun theNamesStayAsTheyAreInTheFiles() {
        val names =
            "bar_title bar_artist bar_album bar_album_artist bar_year bar_track_number " +
                "bar_disc_number bar_subgenre bar_mood bar_synced_lyrics bar_bpm bar_loudness " +
                "bar_quality"
        val expected = names.split(" ").toSet()
        assertEquals(expected, old.settings.read().keys.filter { it.startsWith("bar_") }.toSet())
    }

    @Test
    fun whatIsNotKnownLeavesThePhonesSetting() {
        val wanted =
            mapOf(
                "grouping" to "decade",
                "colour_block" to "4000",
                "news" to "perhaps",
                "sleep_timer" to "true",
                "check_lyrics" to "true",
            )
        assertEquals(mapOf("check_lyrics" to "true"), new.settings.known(wanted))
        val before = new.settings.read()
        for ((name, value) in wanted - "check_lyrics") new.settings.set(name, value)
        assertEquals(before, new.settings.read())
        assertNull(new.settings.now("sleep_timer"))
    }

    @Test
    fun theModeIsTheLastToChange() {
        assertEquals("write_mode", old.settings.known(old.settings.read()).keys.last())
    }

    @Test
    fun aModeHeldBackIsStillTheOwnersInABackup() {
        old.store.writeMode = WriteMode.AUTOMATIC
        assertTrue(old.store.holdMode())
        assertEquals(WriteMode.MANUAL, old.store.writeMode)
        assertEquals("automatic", old.settings.now("write_mode"))
        old.store.releaseMode()
        assertEquals(WriteMode.AUTOMATIC, old.store.writeMode)
        assertFalse(old.store.modeHeld)
    }

    @Test
    fun theOwnersOwnTapEndsTheHolding() {
        for (tapped in WriteMode.entries) {
            old.store.holdMode()
            old.store.writeMode = tapped
            assertFalse(old.store.modeHeld)
            old.store.releaseMode()
            assertEquals(tapped, old.store.writeMode)
        }
    }

    @Test
    fun aRestoredSwitchForMobileDataIsFollowedByTheRunThatWaits() {
        var followed = 0
        val settings = BackupSettings(new.store, { followed++ }) { new.store.interval = it }
        settings.set("news", "false")
        assertEquals(0, followed)
        settings.set("mobile_data", "true")
        settings.set("mobile_data_lookups", "true")
        assertEquals(2, followed)
        assertTrue(new.store.manualMetered)
        assertTrue(new.store.lookupsMetered)
    }
}
