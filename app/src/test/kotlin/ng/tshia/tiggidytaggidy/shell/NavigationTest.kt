package ng.tshia.tiggidytaggidy.shell

import androidx.compose.runtime.saveable.SaverScope
import androidx.core.net.toUri
import ng.tshia.tiggidytaggidy.shell.settings.SettingsPlace
import ng.tshia.tiggidytaggidy.shell.wrapup.showWrapUp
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
    fun thePlacesOfTheBarNeverPileUpAndBackLeadsToTheList() {
        val navigator = Navigator(listOf(Destination.List))
        navigator.showPlace(Destination.Log)
        navigator.showPlace(Destination.Settings)
        navigator.open(Destination.SettingsPage(SettingsPlace.LOOK))
        navigator.showPlace(Destination.Log)
        assertEquals(listOf(Destination.List, Destination.Log), navigator.entries)
        navigator.showPlace(Destination.Log)
        assertEquals(listOf(Destination.List, Destination.Log), navigator.entries)
        navigator.back()
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
    }

    @Test
    fun thePlaceOfTheListIsShownByLeavingWhatIsAboveIt() {
        val navigator = Navigator(listOf(Destination.List))
        navigator.showPlace(Destination.Settings)
        navigator.showPlace(Destination.List)
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
    }

    @Test
    fun theLogAndEveryPageOfTheSettingsAreSavedAndRestored() {
        val navigator = Navigator(listOf(Destination.List))
        navigator.open(Destination.Log)
        SettingsPlace.entries.forEach { navigator.open(Destination.SettingsPage(it)) }
        val saved = with(Navigator.Saver) { SaverScope { true }.save(navigator) }
        assertEquals(navigator.entries, Navigator.Saver.restore(saved!!)!!.entries)
    }

    @Test
    fun aPageThisVersionDoesNotHaveReadsAsTheTiles() {
        val restored = Navigator.Saver.restore(listOf("list", "settings:GONE"))!!
        assertEquals(listOf(Destination.List, Destination.Settings), restored.entries)
    }

    @Test
    fun anUnknownSavedEntryReadsAsTheList() {
        val restored = Navigator.Saver.restore(listOf("setup", "nonsense"))!!
        assertEquals(listOf(Destination.Setup, Destination.List), restored.entries)
    }

    @Test
    fun thePagesOfTheDuplicatesAreSavedAndRestored() {
        val navigator =
            Navigator(
                listOf(Destination.List, Destination.Duplicates, Destination.WhichStays(song.uri)),
            )
        val saved = with(Navigator.Saver) { SaverScope { true }.save(navigator) }
        assertEquals(navigator.entries, Navigator.Saver.restore(saved!!)!!.entries)
    }

    @Test
    fun thePageForTheOwnersTextIsSavedAndRestoredWithItsSong() {
        val navigator = Navigator(listOf(Destination.List, song, Destination.OwnText(song.uri)))
        val saved = with(Navigator.Saver) { SaverScope { true }.save(navigator) }
        assertEquals(navigator.entries, Navigator.Saver.restore(saved!!)!!.entries)
    }

    @Test
    fun thePageToAssignASongIsSavedAndRestoredWithItsSong() {
        val navigator = Navigator(listOf(Destination.List, song, Destination.Assign(song.uri)))
        val saved = with(Navigator.Saver) { SaverScope { true }.save(navigator) }
        assertEquals(navigator.entries, Navigator.Saver.restore(saved!!)!!.entries)
    }

    @Test
    fun thePagesOfTheWrapUpAreSavedAndRestored() {
        val navigator = Navigator(listOf(Destination.List, Destination.Log, Destination.WrapUp))
        val saved = with(Navigator.Saver) { SaverScope { true }.save(navigator) }
        assertEquals(navigator.entries, Navigator.Saver.restore(saved!!)!!.entries)
    }

    @Test
    fun theTapOnTheWrapUpsNotificationOpensItOverTheSongsOnce() {
        val left = mutableListOf<Any>()
        val setup = Navigator(listOf(Destination.Setup))
        assertFalse(showWrapUp(setupFinished = false, setup) { left += it })
        assertEquals(listOf<Destination>(Destination.Setup), setup.entries)
        val navigator = Navigator(listOf(Destination.List, song))
        repeat(2) { assertTrue(showWrapUp(setupFinished = true, navigator) { left += it }) }
        assertEquals(listOf(Destination.List, Destination.WrapUp), navigator.entries)
        assertEquals(listOf<Any>(song.uri), left)
    }
}
