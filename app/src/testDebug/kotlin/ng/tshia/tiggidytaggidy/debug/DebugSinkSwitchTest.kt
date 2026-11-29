package ng.tshia.tiggidytaggidy.debug

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DebugSinkSwitchTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun isOffByDefaultAndRoundTrips() {
        val switch = debugSinkSwitch(app)
        assertFalse(switch.on)
        switch.on = true
        assertTrue(debugSinkSwitch(app).on)
        switch.on = false
        assertFalse(debugSinkSwitch(app).on)
    }

    @Test
    fun livesInTheLibraryPreferencesUnderDebugSink() {
        debugSinkSwitch(app).on = true
        val prefs = app.getSharedPreferences("library", Context.MODE_PRIVATE)
        assertEquals(true, prefs.getBoolean("debug_sink", false))
    }
}
