package ng.tshia.tiggidytaggidy.shell.assign

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.identify.AssignResult
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The page "Assign song" from its fields to the write (SPEC-assign). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class AssignPageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val job = Job()
    private val searches = mutableListOf<Pair<String, String>>()
    private var answer: AssignResult =
        AssignResult.Answer(
            listOf(
                match(),
                match(
                    "Papierboote (Live)",
                    album = "Live im Hafen",
                    group = "g2",
                    lengthMs = 255_000uL,
                ),
                match("Papierboote", "Die Halbinsel", album = null, lengthMs = 218_000uL),
                match("Without a length", album = "Other notes", lengthMs = null),
            ),
        )
    private val kept = mutableListOf<OwnersChoice>()
    private var used = 0
    private var backs = 0

    private val controller =
        AssignController(
            CoroutineScope(Dispatchers.Unconfined + job),
            Dispatchers.Unconfined,
            TestRows.uri(1),
            AssignSources(
                song = { unnamed() },
                search = { title, artist, _ ->
                    searches += title to artist
                    answer
                },
                front = {
                    if (it == "g1") FrontResult.Found(byteArrayOf(1)) else FrontResult.NoneThere
                },
                decode = { picture() },
                keep = { choice, _, _ -> kept += choice },
            ),
        )

    @After fun stop() = job.cancel()

    private fun open() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                AssignRoute(controller, onBack = { backs++ }, onUsed = { used++ })
            }
        }
    }

    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))

    private fun tap(text: String) = compose.onNodeWithText(text).performClick()

    @Test
    fun theFieldsAreFilledAndASearchShowsWhatFitsAndHowLongItIs() {
        open()
        compose.onNodeWithText("track07_final").assertExists()
        field("Title").performTextReplacement("Papierboote")
        field("Artist").performTextReplacement("Lina Falter")
        tap("Search")
        assertEquals(listOf("Papierboote" to "Lina Falter"), searches)
        compose.onNodeWithText("4 matches at MusicBrainz").assertExists()
        for (text in
            listOf("Randnotizen · 2019", "same length", "33\u00A0s longer", "4\u00A0s shorter")) {
            val shown = compose.onAllNodes(hasText(text)).fetchSemanticsNodes()
            assertTrue("$text is shown", shown.isNotEmpty())
        }
        // The keyboard's key searches as the button does.
        field("Artist").performImeAction()
        assertEquals(2, searches.size)
    }

    @Test
    fun withoutATitleThereIsNoSearch() {
        open()
        field("Title").performTextReplacement(" ")
        compose.onNodeWithText("Search").assertIsNotEnabled()
        field("Title").performImeAction()
        assertEquals(0, searches.size)
    }

    @Test
    fun aPickedMatchListsWhatIsWrittenAndUseWritesIt() {
        open()
        tap("Search")
        tap("Randnotizen · 2019")
        compose.onNodeWithText("This is what the app writes").assertExists()
        compose.onNodeWithText("track07_final → Papierboote").assertIsOn()
        compose.onNodeWithText("empty → Lina Falter").assertIsOn()
        compose.onNodeWithText("none → the one of Randnotizen").assertIsOn()
        compose.onNodeWithText("7 → 3").assertIsOff().performClick().assertIsOn()
        tap("empty → 2019")
        tap("Use")
        assertEquals(1, used)
        val written = kept.single().assigned!!.tags!!
        assertEquals(3u, written.trackNumber)
        assertNull(written.year)
    }

    @Test
    fun withNothingTickedUseIsOffAndAnotherMatchLeadsBack() {
        open()
        tap("Search")
        tap("Randnotizen · 2019")
        compose.onNodeWithText("Use").assertIsEnabled()
        val ticks = compose.onAllNodes(isToggleable())
        for (index in ticks.fetchSemanticsNodes().indices) {
            if (index != TRACK_ROW) ticks[index].performClick()
        }
        compose.onNodeWithText("Use").assertIsNotEnabled()
        tap("Another match")
        compose.onNodeWithText("4 matches at MusicBrainz").assertExists()
        assertEquals(0, used)
    }

    @Test
    fun backFromAMatchLeadsToTheMatchesAndFromThereOut() {
        open()
        tap("Search")
        tap("Randnotizen · 2019")
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("4 matches at MusicBrainz").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun onlyTheNameIsOfferedAfterASearchAndNeedsBoth() {
        answer = AssignResult.Answer(emptyList())
        open()
        compose.onNodeWithText("Use only the name").assertDoesNotExist()
        tap("Search")
        compose.onNodeWithText("No match at MusicBrainz").assertExists()
        compose.onNodeWithText("Use only the name").assertIsNotEnabled()
        field("Artist").performTextReplacement("Lina Falter ")
        tap("Use only the name")
        assertEquals(NewNames("track07_final", "Lina Falter"), kept.single().names)
        assertEquals(1, used)
    }

    @Test
    fun noNetworkSaysSoAndKeepsWhatWasTyped() {
        answer = AssignResult.TryLater("network: down")
        open()
        field("Title").performTextReplacement("Papierboote")
        tap("Search")
        compose
            .onNodeWithText(
                "MusicBrainz cannot be reached right now. Check the network and search again.",
            )
            .assertExists()
        compose.onNodeWithText("Papierboote").assertExists()
    }

    @Test
    fun aMatchThatChangesNothingSaysSo() {
        val nothing = AssignActions({ _, _ -> }, { _, _ -> }, {}, {}, { _, _ -> }, {}, {})
        val same = unnamed().copy(title = "Papierboote", artist = "Lina Falter")
        val state = checkNotNull(controller.state.value).copy(song = same)
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                AssignPage(state.copy(picked = match(album = null)), nothing)
            }
        }
        compose.onNodeWithText("The file says all of this already").assertExists()
        compose.onNodeWithText("Use").assertIsNotEnabled()
    }

    @Test
    fun aRunningSearchShowsThatItRuns() {
        val nothing = AssignActions({ _, _ -> }, { _, _ -> }, {}, {}, { _, _ -> }, {}, {})
        val state = checkNotNull(controller.state.value).copy(search = AssignSearch.Running)
        compose.mainClock.autoAdvance = false
        compose.setContent { TiggidyTheme(darkTheme = false) { AssignPage(state, nothing) } }
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
    }

    private companion object {
        /** The track number, which is the one line that is not ticked from the start. */
        const val TRACK_ROW = 4
    }
}
