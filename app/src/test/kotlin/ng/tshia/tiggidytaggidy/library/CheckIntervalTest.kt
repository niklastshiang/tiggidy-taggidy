package ng.tshia.tiggidytaggidy.library

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CheckIntervalTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("check-interval-test", Context.MODE_PRIVATE)

    @Test
    fun minutesAndDefault() {
        assertEquals(
            listOf(15L, 30L, 60L, 120L, 240L),
            CheckInterval.entries.map { it.minutes },
        )
        assertEquals(CheckInterval.MIN_15, CheckInterval.DEFAULT)
    }

    @Test
    fun missingValueGivesTheDefault() {
        assertEquals(CheckInterval.DEFAULT, CheckIntervalStore(prefs).interval)
    }

    @Test
    fun roundTripForEveryInterval() {
        val store = CheckIntervalStore(prefs)
        CheckInterval.entries.forEach {
            store.interval = it
            assertEquals(it, store.interval)
        }
    }

    @Test
    fun unknownStoredValueGivesTheDefault() {
        prefs.edit().putString("check_interval", "WEEKLY").commit()
        assertEquals(CheckInterval.DEFAULT, CheckIntervalStore(prefs).interval)
    }

    @Test
    fun valueSurvivesANewStoreOnTheSamePrefs() {
        CheckIntervalStore(prefs).interval = CheckInterval.HOUR_4
        assertEquals(CheckInterval.HOUR_4, CheckIntervalStore(prefs).interval)
    }

    @Test
    fun factoryUsesTheLibraryPrefs() {
        checkIntervalStore(context).interval = CheckInterval.HOUR_2
        assertEquals(CheckInterval.HOUR_2, checkIntervalStore(context).interval)
        assertEquals(
            "HOUR_2",
            context.getSharedPreferences("library", Context.MODE_PRIVATE).all.values.single(),
        )
    }
}
