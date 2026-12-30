package ng.tshia.tiggidytaggidy.pipeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class AfterRunTest {
    private val notice =
        object : BatteryNotice {
            override fun show(waiting: Int, forGenre: Int) = Unit

            override fun clear() = Unit
        }

    @Test
    fun theServiceStartsOnlyWhenEverythingIsInPlace() {
        // (songs waiting, exempt, plugged in, models ready, started)
        val table =
            listOf(
                listOf(0, true, true, true, false),
                listOf(2, false, true, true, false),
                listOf(2, true, false, true, false),
                listOf(2, true, true, false, false),
                listOf(2, true, true, true, true),
            )
        for ((waiting, exempt, plugged, ready, started) in table) {
            var starts = 0
            val step =
                AfterRun(
                    BatteryCheck({ waiting as Int }, { exempt as Boolean }, notice),
                    { plugged as Boolean },
                    { ready as Boolean },
                    { starts++ },
                )
            val case = "$waiting $exempt $plugged $ready"
            assertEquals(case, started, step.run())
            assertEquals(case, if (started as Boolean) 1 else 0, starts)
        }
    }

    @Test
    fun aManualRunStartsTheServiceUnpluggedAndSaysSo() {
        // (songs waiting, exempt, plugged in, models ready, started)
        val table =
            listOf(
                listOf(0, true, false, true, false),
                listOf(2, false, false, true, false),
                listOf(2, true, false, false, false),
                listOf(2, true, false, true, true),
                listOf(2, true, true, true, true),
            )
        for ((waiting, exempt, plugged, ready, started) in table) {
            val manuals = mutableListOf<Boolean>()
            val step =
                AfterRun(
                    BatteryCheck({ waiting as Int }, { exempt as Boolean }, notice),
                    { plugged as Boolean },
                    { ready as Boolean },
                    { manuals += it },
                )
            val case = "$waiting $exempt $plugged $ready"
            assertEquals(case, started, step.run(manual = true))
            assertEquals(
                case,
                if (started as Boolean) listOf(true) else emptyList<Boolean>(),
                manuals,
            )
        }
    }

    @Test
    fun anOwnTextStartsTheServiceUnpluggedUntilTheChargeIsLow() {
        // (own texts, exempt, plugged in, percent, started)
        val table =
            listOf(
                listOf(1, true, false, 21, true),
                listOf(1, true, false, 20, false),
                listOf(1, true, true, 5, true),
                listOf(1, false, true, 100, false),
                listOf(0, true, true, 100, false),
            )
        for ((own, exempt, plugged, percent, started) in table) {
            val manuals = mutableListOf<Boolean>()
            val step =
                AfterRun(
                    BatteryCheck({ 0 }, { exempt as Boolean }, notice),
                    { plugged as Boolean },
                    { false },
                    { manuals += it },
                    lyricsWanted = { false },
                    ownTexts = { own as Int },
                    batteryPercent = { percent as Int },
                )
            val case = "$own $exempt $plugged $percent"
            assertEquals(case, started, step.run())
            assertEquals(
                case,
                if (started as Boolean) listOf(false) else emptyList<Boolean>(),
                manuals,
            )
        }
    }

    @Test
    fun anAutomaticRunStaysPluggedInOnlyAndStartsNotManual() {
        val manuals = mutableListOf<Boolean>()
        val unplugged =
            AfterRun(BatteryCheck({ 2 }, { true }, notice), { false }, { true }, { manuals += it })
        assertFalse(unplugged.run())
        assertEquals(emptyList<Boolean>(), manuals)
        val plugged =
            AfterRun(BatteryCheck({ 2 }, { true }, notice), { true }, { true }, { manuals += it })
        assertTrue(plugged.run())
        assertEquals(listOf(false), manuals)
    }

    @Test
    fun aManualRunStillDoesNothingWhileLyricsAreDropped() {
        var starts = 0
        val step =
            AfterRun(
                BatteryCheck({ 2 }, { true }, notice),
                { false },
                { true },
                { starts++ },
                lyricsWanted = { false },
            )
        assertFalse(step.run(manual = true))
        assertEquals(0, starts)
    }

    @Test
    fun missingModelsAreLogged() {
        AfterRun(BatteryCheck({ 1 }, { true }, notice), { true }, { false }, {}).run()
        assertTrue(
            ShadowLog.getLogsForTag("TiggidyPipeline").any { it.msg.contains("model files") },
        )
    }

    @Test
    fun withoutTheLyricsModelsASongThatWaitsForBothIsStillHeardForItsGenre() {
        // (plugged in, manual, songs to hear, started)
        val table =
            listOf(
                listOf(true, false, 1, true),
                listOf(true, true, 1, true),
                listOf(false, true, 1, false),
                listOf(true, false, 0, false),
            )
        for ((plugged, manual, hear, started) in table) {
            // Counted once, with the alignment: the battery's state has nothing to hear.
            val step =
                AfterRun(
                    BatteryCheck({ 1 }, { true }, notice, { 0 }),
                    { plugged as Boolean },
                    { false },
                    {},
                    toHear = { hear as Int },
                )
            assertEquals("$plugged $manual $hear", started, step.run(manual as Boolean))
        }
    }

    @Test
    fun aRefusedStartIsLoggedAndNotThrown() {
        val step =
            AfterRun(
                BatteryCheck({ 1 }, { true }, notice),
                { true },
                { true },
                { throw IllegalStateException("not allowed") },
            )
        assertFalse(step.run())
        assertTrue(
            ShadowLog.getLogsForTag("TiggidyPipeline").any { it.msg.contains("not allowed") },
        )
    }

    @Test
    fun aRefusedStartIsToldToTheJournalWithTheRunsKindAndNothingElseIsRefused() {
        val refusals = mutableListOf<Boolean>()
        fun step(start: (Boolean) -> Unit) =
            AfterRun(
                BatteryCheck({ 1 }, { true }, notice),
                { true },
                { true },
                start,
                refused = { refusals += it },
            )
        assertFalse(step { throw IllegalStateException("not allowed") }.run(manual = true))
        assertFalse(step { throw IllegalStateException("not allowed") }.run())
        assertEquals(listOf(true, false), refusals)
        assertTrue(step {}.run())
        // Not started for want of anything to do, models or the plug: no refusal, no row.
        assertFalse(
            AfterRun(
                    BatteryCheck({ 0 }, { true }, notice),
                    { true },
                    { true },
                    { error("not expected") },
                    refused = { refusals += it },
                )
                .run(),
        )
        assertEquals(listOf(true, false), refusals)
    }

    @Test
    fun aJournalThatFailsDoesNotChangeWhatARefusedStartAnswers() {
        val step =
            AfterRun(
                BatteryCheck({ 1 }, { true }, notice),
                { true },
                { true },
                { throw IllegalStateException("not allowed") },
                refused = { error("disk full") },
            )
        assertFalse(step.run())
    }

    private data class Case(
        val align: Int,
        val hear: Int,
        val exempt: Boolean,
        val plugged: Boolean,
        val manual: Boolean,
        val ready: Boolean,
        val lyrics: Boolean,
        val started: Boolean,
    )

    @Test
    fun songsToHearForTheirGenreStartTheServiceWithoutLyricsOrTheirModels() {
        val table =
            listOf(
                Case(0, 2, true, true, false, false, false, true),
                Case(0, 2, true, true, true, false, false, true),
                Case(0, 2, true, true, false, true, true, true),
                // The genre is heard only while plugged in, a manual run too.
                Case(0, 2, true, false, false, true, true, false),
                Case(0, 2, true, false, true, true, true, false),
                Case(0, 2, false, true, false, true, true, false),
                Case(0, 0, true, true, false, true, false, false),
                // Songs to align and to hear: either one is enough, each by its own rules.
                Case(3, 2, true, false, true, true, true, true),
                Case(3, 2, true, false, false, true, true, false),
                Case(3, 2, true, true, false, false, true, true),
                Case(3, 2, true, false, true, false, true, false),
                Case(3, 0, true, true, false, false, true, false),
                Case(3, 2, true, true, false, true, false, true),
                Case(3, 0, true, true, false, true, false, false),
            )
        for (case in table) {
            val manuals = mutableListOf<Boolean>()
            val step =
                AfterRun(
                    BatteryCheck({ case.align }, { case.exempt }, notice, { case.hear }),
                    { case.plugged },
                    { case.ready },
                    { manuals += it },
                    lyricsWanted = { case.lyrics },
                )
            assertEquals("$case", case.started, step.run(manual = case.manual))
            assertEquals(
                "$case",
                if (case.started) listOf(case.manual) else emptyList<Boolean>(),
                manuals,
            )
        }
    }
}
