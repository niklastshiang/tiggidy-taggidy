package ng.tshia.tiggidytaggidy.library

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import ng.tshia.tiggidytaggidy.debug.DebugSongSink
import ng.tshia.tiggidytaggidy.debug.debugSinkSwitch
import ng.tshia.tiggidytaggidy.pipeline.Pipeline
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VariantSinkTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun noVariantSinkWhileTheSwitchIsOff() {
        assertNull(variantSongSink(app))
    }

    @Test
    fun theDebugSinkWhenTheSwitchIsOn() {
        debugSinkSwitch(app).on = true
        assertTrue(variantSongSink(app) is DebugSongSink)
    }

    @Test
    fun theFactoryPicksTheSinkAtEachWorkerCreation() {
        val factory = LibraryWorkerFactory(app)
        assertTrue(factory.currentSink() is Pipeline)
        debugSinkSwitch(app).on = true
        assertTrue(factory.currentSink() is DebugSongSink)
        debugSinkSwitch(app).on = false
        assertTrue(factory.currentSink() is Pipeline)
    }
}
