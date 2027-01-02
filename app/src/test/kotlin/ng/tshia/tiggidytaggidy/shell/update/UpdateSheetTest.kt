package ng.tshia.tiggidytaggidy.shell.update

import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import java.time.Duration
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.assertWeight
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import ng.tshia.tiggidytaggidy.update.ChangeKind
import ng.tshia.tiggidytaggidy.update.NewsText
import ng.tshia.tiggidytaggidy.update.ReleaseNews
import ng.tshia.tiggidytaggidy.update.UpdateProblem
import ng.tshia.tiggidytaggidy.update.UpdateWork
import ng.tshia.tiggidytaggidy.update.releaseOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSystemClock

/** News with four points and a long text, for the sheet's tests and pictures. */
internal val SHEET_NEWS =
    ReleaseNews(
        listOf("One", "Two", "Three", "Four").map { NewsText("Point $it", "About $it.") },
        mapOf(
            ChangeKind.NEW to
                listOf(
                    NewsText("The Wrap-Up", "${"A sentence of some length. ".repeat(6)}The end."),
                    NewsText("A record", "In place of every loading sign."),
                ),
            ChangeKind.FIXED to listOf(NewsText("A tap", "Counts once.")),
        ),
    )

/** The sheet of a new version (SPEC-update-sheet 1 to 8). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class UpdateSheetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()
    private val found = releaseOf("99.1")
    private val offered = UpdateState(found = found, news = SHEET_NEWS, open = true)
    private var state by mutableStateOf(offered)
    private val size
        get() = Formatter.formatShortFileSize(compose.activity, found.bytes)

    private fun show() {
        val actions =
            UpdateActions(
                download = { done += "download" },
                cancel = { done += "cancel" },
                install = { done += "install" },
                skip = { done += "skip" },
                allow = { done += "allow" },
            )
        compose.setContent {
            TiggidyTheme(darkTheme = false) { UpdateSheet(state, actions) { done += "closed" } }
        }
        compose.waitForIdle()
    }

    private fun tap(text: String) {
        compose.onNodeWithText(text).assertHeightIsAtLeast(48.dp).performClick()
        compose.waitForIdle()
    }

    private fun says(part: String) = compose.onNode(hasText(part, substring = true)).assertExists()

    private fun saysNot(part: String) =
        compose.onNode(hasText(part, substring = true)).assertDoesNotExist()

    private fun back() {
        compose.runOnUiThread {
            (ShadowDialog.getLatestDialog() as ComponentDialog)
                .onBackPressedDispatcher
                .onBackPressed()
        }
        compose.waitForIdle()
    }

    @Test
    fun itOpensAtItsWholeHeightWithTheVersionItsSizeAndThreePoints() {
        show()
        compose.onNodeWithText("Version 99.1 is here").assertIsDisplayed()
        says("You have ${BuildConfig.VERSION_NAME}. The download is $size.")
        says("Point Three")
        saysNot("Point Four")
        compose.onNodeWithText("View all 3 changes").assertExists()
        compose.onNodeWithText("Download").assertIsDisplayed().assertWeight(ButtonWeight.PREFERRED)
        compose.onNodeWithText("Later").assertIsDisplayed()
        compose.onNodeWithText("Skip").assertIsDisplayed()
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun theFilledPartOfTheRecordIsTheShareOfItsFace() {
        assertEquals("its own rim, not the picture's", 22f / 24, holeAt(0f), 0.001f)
        assertEquals(11f / 24, holeAt(0.75f), 0.001f)
        assertEquals(0f, holeAt(1f), 0f)
        assertEquals("more than announced", 0f, holeAt(1.2f), 0f)
    }

    /** On the phone the tabs slid under the finger, and the sheet grew when the time came. */
    @Test
    fun theSheetKeepsItsHeightFromTabToTabAndWhenTheTimeLeftComes() {
        show()
        compose.onNodeWithText("View all 3 changes").performScrollTo().performClick()
        compose.waitForIdle()
        val tabs = compose.onNodeWithText("Fixed 1").getBoundsInRoot()
        tap("Fixed 1")
        assertEquals(tabs, compose.onNodeWithText("Fixed 1").getBoundsInRoot())
        back()
        state = offered.copy(work = UpdateWork.Queued)
        compose.waitForIdle()
        val title = compose.onNodeWithText("Version 99.1 is downloading").getBoundsInRoot()
        state = offered.copy(work = UpdateWork.Downloading(1, found.bytes))
        compose.waitForIdle()
        val begun = compose.onNodeWithText("Version 99.1 is downloading").getBoundsInRoot()
        assertEquals(title, begun)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        state = offered.copy(work = UpdateWork.Downloading(found.bytes / 2, found.bytes))
        says("left")
        val later = compose.onNodeWithText("Version 99.1 is downloading").getBoundsInRoot()
        assertEquals(title, later)
    }

    @Test
    fun withoutNewsThereIsTheVersionAndNoWayToAList() {
        state = offered.copy(news = null)
        show()
        says("Version 99.1 is here")
        saysNot("change")
        tap("Download")
        assertEquals(listOf("download"), done)
    }

    @Test
    fun laterOnlyClosesAndSkipSkipsAndCloses() {
        show()
        tap("Later")
        assertEquals(listOf("closed"), done)
    }

    @Test
    fun skipSkipsAndCloses() {
        show()
        tap("Skip")
        assertEquals(listOf("skip", "closed"), done)
    }

    @Test
    fun backClosesTheSheet() {
        show()
        back()
        assertEquals(listOf("closed"), done)
    }

    @Test
    fun oneSheetGoesFromTheOfferToTheInstallation() {
        show()
        tap("Download")
        state = offered.copy(work = UpdateWork.Queued)
        says("Version 99.1 is downloading")
        saysNot("Starts as soon as there is internet")
        compose.mainClock.advanceTimeBy(2_100)
        says("Starts as soon as there is internet")
        saysNot("Point One")
        state = offered.copy(work = UpdateWork.Downloading(50_000, found.bytes))
        says("of $size downloaded")
        // What the picture shows is for the eye: the words say it.
        saysNot("25%")
        tap("Cancel")
        state = offered.copy(ready = true)
        says("Ready to install")
        says("Your songs stay as they are")
        tap("Install")
        state = offered.copy(ready = true, work = UpdateWork.Installing)
        says("Version 99.1 is being installed")
        state = offered.copy(ready = true, work = UpdateWork.WaitsForSong)
        says("Waits until the song is written")
        assertEquals("still open", listOf("download", "cancel", "install"), done)
        tap("Close")
        assertEquals("closed", done.last())
    }

    @Test
    fun inTheBackgroundItGoesOnWithoutTheSheet() {
        state = offered.copy(work = UpdateWork.Downloading(1, found.bytes))
        show()
        tap("Keep going in the background")
        assertEquals(listOf("closed"), done)
    }

    @Test
    fun aProblemIsSaidWithTheWayToTryAgain() {
        show()
        for ((problem, text) in
            listOf(
                UpdateProblem.DOWNLOAD to "The download did not work",
                UpdateProblem.NO_SPACE to "too little space",
                UpdateProblem.NOT_OURS to "does not belong to this app",
            )) {
            state = offered.copy(problem = problem)
            says(text)
            tap("Try again")
        }
        assertEquals(List(3) { "download" }, done)
        state = offered.copy(problem = UpdateProblem.INSTALL, ready = true)
        says("Android did not install the update")
        tap("Install")
        assertEquals("install", done.last())
        // GitHub's silence says nothing about a version that was found.
        state = offered.copy(problem = UpdateProblem.NO_ANSWER)
        saysNot("GitHub")
        compose.onNodeWithText("Download").assertExists()
    }

    @Test
    fun withoutAndroidsPermissionTheWayToItComesFirst() {
        state = offered.copy(allowed = false)
        show()
        says("Android wants your permission")
        saysNot("Download")
        tap("Allow installing")
        assertEquals(listOf("allow"), done)
    }

    @Test
    fun everyChangeHasItsTabAndBackLeadsToTheFirstPage() {
        show()
        compose.onNodeWithText("View all 3 changes").performScrollTo().performClick()
        compose.waitForIdle()
        says("New in version 99.1")
        compose.onNodeWithText("New 2").assertIsSelected()
        saysNot("Changed")
        says("The Wrap-Up")
        saysNot("The end.")
        val more = compose.onNode(hasContentDescription("More: The Wrap-Up"))
        more.performScrollTo().performClick()
        says("The end.")
        compose.onNode(hasContentDescription("More", substring = true)).assertDoesNotExist()
        tap("Fixed 1")
        says("Counts once.")
        saysNot("The Wrap-Up")
        back()
        says("Version 99.1 is here")
        assertEquals("the sheet stays", emptyList<String>(), done)
        compose.onNodeWithText("View all 3 changes").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        says("Version 99.1 is here")
        compose.onNodeWithText("View all 3 changes").performScrollTo().performClick()
        compose.waitForIdle()
        tap("Download")
        assertEquals(listOf("download"), done)
        says("Version 99.1 is here")
    }

    @Test
    fun theTitleIsAHeadingThatIsReadOutWhenItChanges() {
        show()
        val title = compose.onNodeWithText("Version 99.1 is here").fetchSemanticsNode().config
        assertTrue(SemanticsProperties.Heading in title)
        assertTrue(SemanticsProperties.LiveRegion in title)
    }

    @Test
    fun aSwipeDownTakesItAwayAtOnce() {
        show()
        compose
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitForIdle()
        assertEquals(listOf("closed"), done)
    }

    @Test
    fun howLongItTakesIsSaidOnceItIsKnown() {
        assertNull("too early", secondsLeft(1_000, 1_000, 1_999))
        assertNull("nothing came", secondsLeft(0, 1_000, 60_000))
        assertEquals(5, secondsLeft(1_000, 1, 2_000))
        assertEquals(10, secondsLeft(1_000, 1_000, 10_000))
        assertEquals(15, secondsLeft(1_000, 1_100, 10_000))
        assertEquals("a day at most", 86_400, secondsLeft(1, Long.MAX_VALUE, 10_000))
    }
}
