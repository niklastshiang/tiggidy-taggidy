package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import ng.tshia.tiggidytaggidy.shell.Destination
import ng.tshia.tiggidytaggidy.shell.Navigator
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the tap on the notification does to the screens (app-shell-77), apart from the activity. */
@RunWith(RobolectricTestRunner::class)
class SuggestionTapRuleTest {
    private val left = mutableListOf<Uri>()
    private var looked = 0

    private fun tap(finished: Boolean, navigator: Navigator) =
        showSuggestionsList(finished, navigator, { left += it }, { looked++ })

    @Test
    fun fromAnotherScreenTheListIsTheOnlyOneAndTheFilterIsOn() {
        val navigator =
            Navigator(
                listOf(
                    Destination.List,
                    Destination.Song(TestRows.uri(1)),
                    Destination.Song(TestRows.uri(2)),
                    Destination.Settings,
                ),
            )
        assertTrue(tap(true, navigator))
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
        assertEquals(listOf(TestRows.uri(1), TestRows.uri(2)), left)
        assertEquals(1, looked)
    }

    @Test
    fun fromTheListItStaysTheListWithTheFilterOn() {
        val navigator = Navigator(listOf(Destination.List))
        assertTrue(tap(true, navigator))
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
        assertEquals(emptyList<Uri>(), left)
        assertEquals(1, looked)
    }

    @Test
    fun beforeTheSetupIsFinishedNothingChanges() {
        val navigator = Navigator(listOf(Destination.Setup))
        assertFalse(tap(false, navigator))
        assertEquals(listOf<Destination>(Destination.Setup), navigator.entries)
        assertEquals(0, looked)
        assertEquals(emptyList<Uri>(), left)
    }
}
