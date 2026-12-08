package ng.tshia.tiggidytaggidy.shell

import androidx.compose.runtime.saveable.SaverScope
import androidx.core.net.toUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NavigationTest {
    private val song = Destination.Song("content://media/external/audio/media/7".toUri())

    @Test
    fun theSetupIsTheStartUntilItIsFinished() {
        assertEquals(Destination.Setup, startDestination(setupFinished = false))
        assertEquals(Destination.List, startDestination(setupFinished = true))
    }

    @Test
    fun openingPutsAScreenOnTopAndBackTakesItOff() {
        val navigator = Navigator(listOf(Destination.List))
        assertEquals(Destination.List, navigator.current)
        assertFalse(navigator.canGoBack)
        assertNull(navigator.previous)
        navigator.open(song)
        assertEquals(song, navigator.current)
        assertEquals(Destination.List, navigator.previous)
        assertTrue(navigator.canGoBack)
        assertTrue(navigator.back())
        assertEquals(Destination.List, navigator.current)
        assertNull(navigator.previous)
    }

    @Test
    fun theFirstEntryIsNeverPopped() {
        val navigator = Navigator(listOf(Destination.List))
        assertFalse(navigator.back())
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
    }

    @Test
    fun resetThrowsTheStackAway() {
        val navigator = Navigator(listOf(Destination.Setup))
        navigator.open(Destination.Settings)
        navigator.reset(Destination.List)
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
        assertFalse(navigator.canGoBack)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aStackNeedsAFirstEntry() {
        Navigator(emptyList())
    }

    @Test
    fun theStackSurvivesSavingAndRestoring() {
        val navigator = Navigator(listOf(Destination.Setup))
        navigator.open(Destination.List)
        navigator.open(song)
        navigator.open(Destination.Settings)
        navigator.open(Destination.CleanUp)
        navigator.open(Destination.Licences)
        navigator.open(Destination.Licence("lofty 0.25.5"))
        val saved = with(Navigator.Saver) { SaverScope { true }.save(navigator) }
        val restored = Navigator.Saver.restore(saved!!)!!
        assertEquals(navigator.entries, restored.entries)
    }

    @Test
    fun anUnknownSavedEntryReadsAsTheList() {
        val restored = Navigator.Saver.restore(listOf("setup", "nonsense"))!!
        assertEquals(listOf(Destination.Setup, Destination.List), restored.entries)
    }
}
