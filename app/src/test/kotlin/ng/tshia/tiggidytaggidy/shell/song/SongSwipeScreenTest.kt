package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import ng.tshia.tiggidytaggidy.cover.ArchiveNote
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The cover swipe as the song view draws it (SPEC-cover 12 and 14; drawing `Song.dc.html`). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SongSwipeScreenTest {
    @get:Rule val compose = createComposeRule()

    private val picture = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).asImageBitmap()
    private var starts = 0
    private val settled = mutableListOf<Int>()
    private var picks = 0
    private val opened = mutableListOf<String>()
    private val swipe: MutableState<SwipeView?> = mutableStateOf(null)

    private val pages =
        listOf(
            SwipePage(null, picture, CoverSize(1200, 1200)),
            SwipePage(Candidate.BeforeApp(byteArrayOf(2)), picture, CoverSize(3000, 3000)),
            SwipePage(
                Candidate.FromArchive(byteArrayOf(3), "release/r", "Dirty Wings", 2007, false),
                picture,
                null,
            ),
            SwipePage(
                Candidate.FromArchive(
                    byteArrayOf(4),
                    "release-group/s",
                    "Free Sampler",
                    null,
                    true,
                ),
                picture,
                null,
            ),
            SwipePage(Candidate.PickPicture, null, null),
            SwipePage(Candidate.SearchCov("Josh Woodward", "Dirty Wings"), null, null),
        )

    private fun show() {
        val state = songState(teardrop())
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SongScreen(
                    state,
                    picture,
                    onBack = {},
                    onRetry = {},
                    swipe = swipe.value,
                    swipeActions =
                        SwipeActions(
                            start = { starts++ },
                            settle = { settled += it },
                            pick = { picks++ },
                            openCov = { opened += it },
                        ),
                )
            }
        }
    }

    private fun swipeTo(page: Int) {
        repeat(page) {
            compose.onNodeWithTag("cover").performTouchInput { swipeLeft() }
            compose.waitForIdle()
        }
    }

    @Test
    fun beforeTheFirstSwipeTheFilesCoverIsNamed() {
        show()
        compose.onNodeWithText("In the file").assertExists()
        // Under the cover, and in the tags' card.
        compose.onAllNodesWithText("1200 × 1200 px").assertCountEquals(2)
        assertEquals(0, starts)
    }

    @Test
    fun theFirstSwipeAsksForTheCandidates() {
        show()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("cover").performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(100)
        assertEquals(1, starts)
    }

    @Test
    fun eachPageIsNamedAndTheSettledOneIsReported() {
        swipe.value = SwipeView(pages, null)
        show()
        compose.onNodeWithContentDescription("1 of 6").assertExists()
        swipeTo(1)
        compose.onNodeWithText("Before the app").assertExists()
        compose.onNodeWithText("3000 × 3000 px").assertExists()
        swipeTo(1)
        compose.onNodeWithText("Dirty Wings · 2007").assertExists()
        compose.onNodeWithText("Cover Art Archive").assertExists()
        swipeTo(1)
        compose.onNodeWithText("Free Sampler · compilation").assertExists()
        assertEquals(listOf(0, 1, 2, 3), settled)
    }

    @Test
    fun theTilesPickAPictureAndOpenCov() {
        swipe.value = SwipeView(pages, null)
        show()
        swipeTo(4)
        compose.onNodeWithText("Pick a picture from a file").performClick()
        assertEquals(1, picks)
        compose
            .onNodeWithText("Opens the picture picker. A large picture is made 1200 px.")
            .assertExists()
        swipeTo(1)
        compose.onNodeWithText("Search covers on COV").performClick()
        assertEquals(
            listOf("https://covers.musichoarders.xyz/?artist=Josh+Woodward&album=Dirty+Wings"),
            opened,
        )
        compose
            .onNodeWithText(
                "Opens the browser with “Josh Woodward” and “Dirty Wings” filled in. " +
                    "Save a picture there, then pick it from a file.",
            )
            .assertExists()
    }

    @Test
    fun aLineSaysWhyTheArchivesCoversAreMissing() {
        swipe.value = SwipeView(pages.take(1) + pages.takeLast(2), ArchiveNote.OFFLINE)
        show()
        compose.onNodeWithText("No network, so no covers from the archive").assertExists()
        swipe.value = SwipeView(pages.take(1) + pages.takeLast(2), ArchiveNote.NOT_RECOGNISED)
        compose.onNodeWithText("Not recognised, so no covers from the archive").assertExists()
    }

    @Test
    fun anotherCoverShownSaysItIsUsedWhenTheOwnerLeaves() {
        swipe.value = SwipeView(pages, null)
        show()
        compose.onNodeWithText("This cover is used when you leave").assertDoesNotExist()
        swipeTo(2)
        compose.onNodeWithText("This cover is used when you leave").assertExists()
        // A tile is no cover.
        swipeTo(2)
        compose.onNodeWithText("This cover is used when you leave").assertDoesNotExist()
    }
}
