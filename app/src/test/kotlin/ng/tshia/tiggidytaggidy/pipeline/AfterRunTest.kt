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
            override fun show(waiting: Int) = Unit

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
}
