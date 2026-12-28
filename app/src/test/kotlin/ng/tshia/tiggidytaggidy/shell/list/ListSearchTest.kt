package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.clickTopLeft
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The search in the list's screen (SPEC-long-list 3 to 5 and 15). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class ListSearchTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val opened = mutableListOf<Uri>()
    private val search = ListSearch()
    private var state by mutableStateOf(searchable())
    private var onTop by mutableStateOf(true)
    private var shown by mutableStateOf(true)

    /** Two new songs and forty more, and something above them. */
    private fun searchable(): ListState {
        val rows =
            listOf(row(1, "Numb", "Linkin Park"), row(2, "Halo", "Beyoncé")) +
                (3..42).map { row(it, "Song $it") }
        return mainState()
            .copy(
                notices = listOf(notice(SetupStep.BATTERY)),
                newSongs = listOf(SongGroup(GroupLabel.LastWeek, rows)),
                songs = rows.map { ListedSong(it, foldForSearch("${it.title}\n${it.artist}")) },
            )
    }

    private fun show() = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            if (shown) {
                ListScreen(
                    state,
                    { null },
                    onOpenSong = { opened += it },
                    onOpenSettings = {},
                    onToggleFilter = {},
                    onToggleExisting = {},
                    onFix = {},
                    onCancel = {},
                    onStartSync = {},
                    onTop = onTop,
                    search = search,
                )
            }
        }
    }

    private fun field() = compose.onNodeWithContentDescription("Title, artist or album")

    private fun open() = compose.onNodeWithContentDescription("Search").performClick()

    private fun back() {
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun theButtonOpensTheFieldWithTheFocusAndTheListStays() {
        show()
        open()
        field().assertIsFocused()
        compose.onNodeWithText("Your songs").assertDoesNotExist()
        compose.onNodeWithText("Last week").assertIsDisplayed()
        compose.onNodeWithText("Timing lyrics").assertExists()
    }

    @Test
    fun everyLetterChangesTheHitsAndTheirNumber() {
        show()
        open()
        field().performTextInput("n")
        compose.onNodeWithText("42 songs").assertExists()
        field().performTextInput("u")
        compose.onNodeWithText("1 song").assertExists()
        compose.onNodeWithText("Numb").assertExists()
        compose.onNodeWithText("Halo").assertDoesNotExist()
        field().performTextReplacement("beyonce")
        compose.onNodeWithText("Halo").assertExists()
        compose.onNodeWithText("Numb").assertDoesNotExist()
    }

    @Test
    fun theHitsStandAloneWithoutGroupsNoticesCardAndFold() {
        show()
        open()
        field().performTextInput("park")
        for (text in listOf("Last week", "Timing lyrics", "Battery setting needed")) {
            compose.onNodeWithText(text).assertDoesNotExist()
        }
        compose.onNodeWithText("Existing songs").assertDoesNotExist()
        compose.onNodeWithContentDescription("Only songs with gaps").assertIsDisplayed()
    }

    @Test
    fun aBlankTextSearchesForNothing() {
        show()
        open()
        field().performTextInput("  ")
        compose.onNodeWithText("Last week").assertIsDisplayed()
    }

    @Test
    fun theNumberOfHitsIsAHeadingThatIsAnnounced() {
        show()
        open()
        field().performTextInput("park")
        val announced =
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        compose.onNodeWithText("1 song").assert(isHeading()).assert(announced)
        field().performTextReplacement("parkk")
        compose
            .onNodeWithText("“parkk” isn’t playing tonight")
            .assert(isHeading())
            .assert(announced)
    }

    @Test
    fun withoutAHitTheFilterIsNamedOnlyWhileItIsOn() {
        show()
        open()
        field().performTextInput("parkk ")
        compose.onNodeWithText("“parkk” isn’t playing tonight").assertIsDisplayed()
        val filter = "“Only gaps” is on, so songs that meet the bar are not searched."
        compose.onNodeWithText(filter).assertDoesNotExist()
        compose.runOnUiThread { state = state.copy(onlyMissing = true) }
        compose.onNodeWithText(filter).assertIsDisplayed()
    }

    @Test
    fun theCrossClosesTheSearchAndTheListIsWhereItWas() {
        show()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        compose.onNodeWithText("Song 33").assertIsDisplayed()
        open()
        field().performTextInput("park")
        compose.onNodeWithContentDescription("Close the search").performClick()
        assertNull(search.typed)
        compose.onNodeWithText("Your songs").assertIsDisplayed()
        compose.onNodeWithText("Song 33").assertIsDisplayed()
    }

    @Test
    fun backClosesTheSearchAndOnlyWhileTheListIsOnTop() {
        // What back does elsewhere in the app: there before the search, so asked after it.
        var elsewhere = 0
        compose.runOnUiThread {
            compose.activity.onBackPressedDispatcher.addCallback(
                object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() {
                        elsewhere++
                    }
                },
            )
        }
        show()
        open()
        field().performTextInput("park")
        compose.runOnUiThread { onTop = false }
        back()
        assertEquals("park", search.typed)
        assertEquals(1, elsewhere)
        compose.runOnUiThread { onTop = true }
        back()
        assertNull(search.typed)
        assertEquals(1, elsewhere)
    }

    @Test
    fun aHitOpensItsSongTheTextStaysAndTheKeyboardGoes() {
        show()
        open()
        field().performTextInput("park")
        compose.onNodeWithText("Numb").clickTopLeft()
        assertEquals(listOf(TestRows.uri(1)), opened)
        field().assertIsNotFocused()
        assertEquals("park", search.typed)
    }

    @Test
    fun theKeyboardsSearchKeyPutsTheKeyboardAway() {
        show()
        open()
        field().performTextInput("park")
        field().performImeAction()
        field().assertIsNotFocused()
        compose.onNodeWithText("Numb").assertIsDisplayed()
    }

    @Test
    fun aScreenBuiltAgainKeepsTheTextAndDoesNotCallTheKeyboard() {
        show()
        open()
        field().performTextInput("park")
        compose.runOnUiThread { shown = false }
        compose.waitForIdle()
        compose.runOnUiThread { shown = true }
        field().assertTextEquals("park")
        field().assertIsNotFocused()
        compose.onNodeWithText("Numb").assertIsDisplayed()
    }

    @Test
    fun anotherTextStartsAtItsFirstHit() {
        show()
        open()
        field().performTextInput("song")
        compose.onNode(hasScrollToNodeAction()).performScrollToIndex(30)
        compose.onNodeWithText("Song 33").assertIsDisplayed()
        field().performTextReplacement("son")
        compose.onNodeWithText("Song 3").assertIsDisplayed()
    }
}
