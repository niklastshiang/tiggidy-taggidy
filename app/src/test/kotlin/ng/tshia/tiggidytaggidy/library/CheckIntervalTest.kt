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
            listOf(15L, 60L, 240L, 720L, 1_440L, 10_080L),
            CheckInterval.entries.map { it.minutes },
        )
        assertEquals(CheckInterval.MIN_15, CheckInterval.DEFAULT)
    }

    @Test
    fun storedNamesOfTheKeptValuesNeverChange() {
        assertEquals(
            listOf("MIN_15", "HOUR_1", "HOUR_4"),
            CheckInterval.entries.take(3).map { it.name },
        )
        assertEquals(
            listOf("HOUR_12", "DAY_1", "WEEK_1"),
            CheckInterval.entries.drop(3).map { it.name },
        )
    }

    @Test
    fun removedStoredNamesReadAsTheDefault() {
        for (removed in listOf("MIN_30", "HOUR_2", "HOUR_8", "DAY_3")) {
            prefs.edit().putString("check_interval", removed).commit()
            assertEquals(CheckInterval.DEFAULT, CheckIntervalStore(prefs).interval)
        }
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
        checkIntervalStore(context).interval = CheckInterval.HOUR_12
        assertEquals(CheckInterval.HOUR_12, checkIntervalStore(context).interval)
        assertEquals(
            "HOUR_12",
            context.getSharedPreferences("library", Context.MODE_PRIVATE).all.values.single(),
        )
    }
}
