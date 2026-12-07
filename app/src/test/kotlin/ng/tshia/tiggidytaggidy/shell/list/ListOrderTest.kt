package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.shell.settings.ListOrder
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The switch and the list in A–Z, with real glyph widths (SPEC-long-list 9 to 14). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class ListOrderTest {
    @get:Rule val compose = createComposeRule()

    private val rows = List(40) { row(it, "Song $it", "Artist") }
    private val byTime =
        mainState()
            .copy(
                progress = null,
                existing = emptyExisting,
                newSongs = listOf(SongGroup(GroupLabel.LastWeek, rows)),
                songs = rows.map { ListedSong(it, foldForSearch(it.title)) },
            )
    private val byName =
        byTime.copy(
            newSongs = emptyList(),
            existing = ExistingPart(true, ExistingSummary(3, 3, null), emptyList()),
            letters = listOf(LetterGroup('A', rows), LetterGroup(OTHER, listOf(row(50, "99")))),
        )
    private var state by mutableStateOf(byTime)
    private val chosen = mutableListOf<ListOrder>()

    @Composable
    private fun Screen() =
        TiggidyTheme(darkTheme = false) {
            ListScreen(
                state,
                { null },
                onOpenSong = {},
                onOpenSettings = {},
                onToggleFilter = {},
                onToggleExisting = {},
                onFix = {},
                onCancel = {},
                onStartSync = {},
                onOrder = {
                    chosen += it
                    state = if (it == ListOrder.NAME) byName else byTime
                },
            )
        }

    private fun scrollTo(index: Int) =
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index)

    @Test
    fun theSwitchSaysTheOrderAndChangesIt() {
        compose.setContent { Screen() }
        compose.onNodeWithText("By time").assertIsOn().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("A–Z").assertIsOff().performClick()
        compose.onNodeWithText("A–Z").assertIsOn()
        compose.onNodeWithText("By time").assertIsOff()
        // The chosen one is not switched off by another tap.
        compose.onNodeWithText("A–Z").performClick()
        assertEquals(listOf(ListOrder.NAME), chosen)
    }

    @Test
    fun inAtoZThereAreLettersAndNoGroupsByTime() {
        state = byName
        compose.setContent { Screen() }
        compose.onNodeWithText("A").assertIsDisplayed().assert(isHeading())
        compose.onNodeWithText("Song 0").assertIsDisplayed()
        compose.onNodeWithText("Last week").assertDoesNotExist()
        scrollTo(43)
        compose.onNodeWithText("99").assertIsDisplayed()
        compose
            .onNodeWithContentDescription("Digits, signs and other scripts")
            .assertIsDisplayed()
            .assert(isHeading())
        compose.onNodeWithText("Existing songs").assertDoesNotExist()
    }

    @Test
    fun switchingGoesToTheTopBothWays() {
        compose.setContent { Screen() }
        scrollTo(30)
        compose.onNodeWithText("A–Z").performClick()
        compose.onNodeWithText("Song 0").assertIsDisplayed()
        scrollTo(30)
        compose.onNodeWithText("By time").performClick()
        compose.onNodeWithText("Song 0").assertIsDisplayed()
    }

    @Test
    fun aNewStateAndARebuiltScreenKeepThePlaceInAtoZ() {
        state = byName
        val restoring = StateRestorationTester(compose)
        restoring.setContent { Screen() }
        scrollTo(30)
        compose.onNodeWithText("Song 30").assertIsDisplayed()
        compose.runOnUiThread { state = byName.copy(storageShort = true) }
        compose.onNodeWithText("Song 30").assertIsDisplayed()
        restoring.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Song 30").assertIsDisplayed()
    }

    @Test
    fun anotherOrderStartsAtTheFirstHit() {
        compose.setContent { Screen() }
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithContentDescription("Title, artist or album").performTextInput("song")
        scrollTo(30)
        compose.onNodeWithText("A–Z").performClick()
        compose.onNodeWithText("Song 0").assertIsDisplayed()
    }

    private fun theSwitchAndTheFilterShareARow(filter: String, time: String) {
        compose.setContent { Screen() }
        val left = compose.onNodeWithText(time).getBoundsInRoot()
        val right = compose.onNodeWithContentDescription(filter).getBoundsInRoot()
        assertTrue("$right is beside $left", right.top < left.bottom && right.left > left.right)
        assertTrue("$right ends on the screen", right.right <= 412.dp)
    }

    @Test
    fun theSwitchAndTheFilterShareARowInEnglish() =
        theSwitchAndTheFilterShareARow("Only songs that miss something", "By time")

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theSwitchAndTheFilterShareARowInGerman() =
        theSwitchAndTheFilterShareARow("Nur Songs mit Lücken", "Nach Zeit")
}
