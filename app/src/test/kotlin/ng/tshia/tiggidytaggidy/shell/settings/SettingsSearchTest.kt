package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The search on the settings' screen (SPEC-settings-search 1 to 4 and 6). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsSearchTest {
    @get:Rule val compose = createComposeRule()

    private var state by mutableStateOf(everySetting())
    private var question by mutableStateOf(ModeSwitch())
    private var page by mutableStateOf<SettingsPlace?>(null)
    private val search = SettingsSearch()
    private val modes = mutableListOf<WriteMode>()
    private var confirmed = 0

    private val actions =
        PageActions(
            coverImprove = { state = state.copy(coverImprove = it) },
            coverQuality = { state = state.copy(coverQuality = it) },
            manualMetered = { state = state.copy(manualMetered = it) },
            writeMode = { modes += it },
            confirmModeSwitch = { confirmed++ },
        )

    private fun show() = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            val place = page
            if (place == null) {
                SettingsTiles(
                    state,
                    onOpen = { page = it },
                    details = doing(),
                    search = search,
                    actions = actions,
                    modeSwitch = question,
                )
            } else {
                SettingsPage(
                    place,
                    state,
                    actions,
                    onBack = { page = null },
                    ringed = search.ringed,
                    onRingShown = search::ringShown,
                )
            }
        }
    }

    private fun type(text: String) {
        compose.onNodeWithContentDescription("Search the settings").performClick()
        compose.onNode(hasSetTextAction()).assertIsFocused().performTextInput(text)
    }

    private fun toggle(name: String) = compose.onNode(isToggleable() and hasText(name))

    private val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    @Test
    fun theTilesStayUntilAWordIsTypedAndTheCrossLeadsBackToThem() {
        show()
        compose.onNodeWithContentDescription("Search the settings").performClick()
        compose.onNodeWithText("13 of 14 items count").assertExists()
        // The bar at the bottom is away.
        compose.onAllNodesWithContentDescription("Log").assertCountEquals(0)
        compose.onNode(hasSetTextAction()).performTextInput("cover")
        compose.onAllNodesWithText("13 of 14 items count").assertCountEquals(0)
        compose.onNodeWithContentDescription("Close the search").performClick()
        compose.onNodeWithText("13 of 14 items count").assertExists()
        compose.onNodeWithContentDescription("Log").assertExists()
        assertNull(search.field.typed)
    }

    @Test
    fun aSwitchThatWasFoundSwitchesAndStaysWhenItsTextChanges() {
        show()
        // It stands only in the text for "off" ("Lookups wait").
        type("wait")
        val name = "“Work on songs now” may use mobile data"
        toggle(name).assertIsOff().performClick()
        toggle(name).assertIsOn()
        assertEquals(true, state.manualMetered)
    }

    @Test
    fun aChoiceWorksAndIsOffWithItsReasonWhenTheSwitchItHangsOnIsOff() {
        show()
        type("cover")
        toggle("Huge").performClick()
        assertEquals(CoverQuality.HUGE, state.coverQuality)
        toggle("Improve existing covers").performClick()
        toggle("Huge").assertIsNotEnabled()
        compose.onNodeWithText("Used while “Improve existing covers” is on.").assertExists()
    }

    @Test
    fun theModeAsksItsQuestionFromTheSearchToo() {
        show()
        type("just do it")
        compose.onNodeWithText("Just do it").performClick()
        assertEquals(listOf(WriteMode.AUTOMATIC), modes)
        question = ModeSwitch(question = AcceptAllNumbers(3, 0))
        compose.onNodeWithText("Switch").performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun whatCannotBeUndoneOnlyLeadsToItsPageAndBackLeadsToTheFind() {
        show()
        type("delete undo")
        compose.onNode(button and hasText("Delete undo data")).performClick()
        assertEquals(SettingsPlace.UNDO, page)
        compose.onAllNodesWithText("Delete the undo data?").assertCountEquals(0)
        // The ring is shown for a moment and is gone.
        compose.mainClock.advanceTimeBy(3_000L)
        compose.waitForIdle()
        assertNull(search.ringed)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals("delete undo", search.field.typed)
        compose.onNodeWithText("1 setting").assertExists()
    }

    @Test
    fun aLinkOutOfTheAppIsFoundByWhatPeopleCallItAndOnlyLeadsToItsRow() {
        show()
        type("issue")
        compose.onNodeWithText("1 setting").assertExists()
        compose.onNode(button and hasText("Report a bug")).performClick()
        assertEquals(SettingsPlace.ABOUT, page)
    }

    @Test
    fun theNameOfAPageOpensItAsAWhole() {
        show()
        type("colours")
        compose.onNode(button and hasText("Look")).performClick()
        assertEquals(SettingsPlace.LOOK, page)
        assertNull(search.ringed)
    }

    @Test
    fun whenNothingIsFoundItSaysSoAndWhereSongsAreSearched() {
        show()
        type("recorder")
        compose.onNodeWithText("“recorder” is in no setting").assertExists()
        compose
            .onNodeWithText("You search songs with the magnifying glass on “Songs”.")
            .assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("wi-fi 5g")
        toggle("“Work on songs now” may use mobile data").assertExists()
    }
}
