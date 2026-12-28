package ng.tshia.tiggidytaggidy.shell.song

import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import ng.tshia.tiggidytaggidy.cover.ArchiveNote
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The cover swipe as the song view draws it (SPEC-cover 12 and 14; drawings `Song.dc.html`,
 * `cover-buttons`).
 */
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
    private val covOpened = mutableStateOf(false)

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
        )

    private fun show(row: IndexedSong = teardrop()) {
        val state = songState(row)
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SongScreen(
                    state,
                    picture,
                    onBack = {},
                    swipe = swipe.value,
                    covOpened = covOpened.value,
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
        compose.onNodeWithContentDescription("1 of 5").assertExists()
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
    fun theButtonsStandAtTheEndAndPickAPictureOrOpenCov() {
        swipe.value = SwipeView(pages, null)
        show()
        compose.onNodeWithText("Picture from file").assertDoesNotExist()
        swipeTo(4)
        compose.onNodeWithContentDescription("5 of 5").assertExists()
        compose.onNodeWithText("Picture from file").performClick()
        assertEquals(1, picks)
        compose.onNodeWithText("Covers on COV (browser)").performClick()
        assertEquals(
            listOf("https://covers.musichoarders.xyz/?artist=Massive+Attack&album=Mezzanine"),
            opened,
        )
    }

    @Test
    fun covOpensWithWhatTheTagsHave() {
        show(teardrop().copy(artist = " ", album = null))
        swipeTo(2)
        compose.onNodeWithText("Covers on COV (browser)").performClick()
        assertEquals(listOf("https://covers.musichoarders.xyz/"), opened)
    }

    @Test
    fun theEndChoosesNothing() {
        swipe.value = SwipeView(pages, null)
        show()
        swipeTo(3)
        compose.onNodeWithText("This cover is used when you leave").assertExists()
        swipeTo(1)
        compose.onNodeWithText("This cover is used when you leave").assertDoesNotExist()
        compose.onNodeWithText("The cover in the file stays").assertExists()
        assertEquals(listOf(0, 1, 2, 3, 0), settled)
    }

    @Test
    fun withoutACoverTheEndDoesNotSayThatItStays() {
        show(teardrop().copy(cover = null))
        swipeTo(2)
        compose.onNodeWithText("No cover").assertExists()
        compose.onNodeWithText("The cover in the file stays").assertDoesNotExist()
    }

    @Test
    fun theEndIsThereWhileTheCoversLoadAndStaysWhenTheyArrive() {
        show()
        compose.onNodeWithContentDescription("1 of 3").assertExists()
        swipeTo(2)
        compose.onNodeWithText("Picture from file").assertExists()
        swipe.value = SwipeView(pages, null)
        compose.onNodeWithContentDescription("5 of 5").assertExists()
        compose.onNodeWithText("Picture from file").assertExists()
        assertEquals(0, settled.last())
    }

    @Test
    fun withNoOtherCoverTheEndIsShownBesideTheFiles() {
        show()
        swipeTo(1)
        swipe.value = SwipeView(pages.take(1), ArchiveNote.NOT_RECOGNISED)
        compose.onNodeWithContentDescription("2 of 2").assertExists()
        compose.onNodeWithText("Picture from file").assertExists()
        assertEquals(0, settled.last())
    }

    @Test
    fun onceCovWasOpenedALineSaysHowToGoOnInPlaceOfTheArchives() {
        val goOn = "Saved a picture on COV? Use it with “Picture from file”."
        swipe.value = SwipeView(pages, ArchiveNote.UNREACHABLE)
        show()
        compose.onNodeWithText(goOn).assertDoesNotExist()
        covOpened.value = true
        compose.onNodeWithText(goOn).assertExists()
        compose
            .onNodeWithText("The archive cannot be reached, its covers are missing")
            .assertDoesNotExist()
    }

    @Test
    fun aLineSaysWhyTheArchivesCoversAreMissing() {
        swipe.value = SwipeView(pages.take(1), ArchiveNote.UNREACHABLE)
        show()
        compose
            .onNodeWithText("The archive cannot be reached, its covers are missing")
            .assertExists()
        swipe.value = SwipeView(pages.take(1), ArchiveNote.NOT_RECOGNISED)
        compose.onNodeWithText("Not recognised, so no covers from the archive").assertExists()
    }

    @Test
    fun aPickedPictureIsThereInTheFirstLayoutThatHasItsPage() {
        // Each layout's number of pages and the page it is at: what a frame shows.
        val layouts = mutableListOf<Pair<Int, Int>>()
        swipe.value = SwipeView(pages, null)
        compose.setContent {
            val pager = rememberCoverPager(swipe.value)
            SwipeEffects(pager, swipe.value, SwipeActions(), remember { mutableStateOf(true) })
            HorizontalPager(
                pager,
                Modifier.size(100.dp).layout { measurable, constraints ->
                    layouts += pager.pageCount to pager.currentPage
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                },
            ) {
                Box(Modifier.fillMaxSize())
            }
        }
        compose.waitForIdle()
        val own = Candidate.OwnPicture(byteArrayOf(7))
        swipe.value = SwipeView(pages + SwipePage(own, picture, null), null, picks = 1)
        compose.waitForIdle()
        assertEquals(listOf(5 to 0, 6 to 4), layouts.distinct())
    }

    @Test
    fun aPickedPictureSaysTheSizeItIsMadeSmallerToOnlyWithALimit() {
        val own = SwipePage(Candidate.OwnPicture(byteArrayOf(7)), picture, CoverSize(3000, 2000))
        val both = pages.take(1) + own
        swipe.value = SwipeView(both, null)
        show()
        swipeTo(1)
        compose.onNodeWithText("3000 × 2000 px").assertExists()
        swipe.value = SwipeView(both, null, limit = 1500u)
        compose.onNodeWithText("3000 × 2000 px · used at 1500 px").assertExists()
        swipe.value = SwipeView(both, null, limit = 3000u)
        compose.onNodeWithText("3000 × 2000 px").assertExists()
    }

    @Test
    fun aCoverThatComesInUnderTheOwnerIsChosenByATapOnly() {
        show()
        swipeTo(1)
        swipe.value = SwipeView(pages, null)
        compose.onNodeWithText("Before the app").assertExists()
        compose.onNodeWithText("This cover is used when you leave").assertDoesNotExist()
        compose.onNodeWithText("Tap the cover to use it").assertExists()
        assertEquals(listOf(0), settled)
        compose.onNodeWithTag("cover").performTouchInput { click() }
        compose.onNodeWithText("Tap the cover to use it").assertDoesNotExist()
        compose.onNodeWithText("This cover is used when you leave").assertExists()
        assertEquals(listOf(0, 1), settled)
    }

    @Test
    fun swipingAwayAndBackChoosesTheCoverThatCameInToo() {
        show()
        swipeTo(1)
        swipe.value = SwipeView(pages, null)
        compose.waitForIdle()
        swipeTo(1)
        compose.onNodeWithText("This cover is used when you leave").assertExists()
        compose.onNodeWithTag("cover").performTouchInput { swipeRight() }
        compose.onNodeWithText("Before the app").assertExists()
        compose.onNodeWithText("This cover is used when you leave").assertExists()
        assertEquals(listOf(0, 2, 1), settled)
    }

    @Test
    fun anotherCoverShownSaysItIsUsedWhenTheOwnerLeaves() {
        swipe.value = SwipeView(pages, null)
        show()
        compose.onNodeWithText("This cover is used when you leave").assertDoesNotExist()
        swipeTo(2)
        compose.onNodeWithText("This cover is used when you leave").assertExists()
        compose.onNodeWithTag("cover").performTouchInput { swipeRight() }
        compose.waitForIdle()
        compose.onNodeWithText("This cover is used when you leave").assertExists()
        compose.onNodeWithTag("cover").performTouchInput { swipeRight() }
        compose.waitForIdle()
        compose.onNodeWithText("This cover is used when you leave").assertDoesNotExist()
    }

    // The signs under the cover from release 5 on (SPEC-cover 12, variant B,
    // `docs/drawings/release5/cover-dots.png`).

    private fun signs(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true)

    @Test
    fun beforeTheFirstSwipeTheSignsAreTheCoverAMagnifierAndAPlus() {
        show()
        signs(SIGN_COVER).assertCountEquals(1)
        signs(SIGN_LOOKING).assertCountEquals(1)
        signs(SIGN_END).assertCountEquals(1)
        signs(SIGN_LOADING).assertCountEquals(0)
        signs(SIGN_END_SHOWN).assertCountEquals(0)
        compose.onNodeWithContentDescription("1 of 3").assertExists()
    }

    @Test
    fun whileTheCoversLoadTheMagnifierIsTheMovingShapeAlsoOnAnotherPage() {
        show()
        swipeTo(1)
        signs(SIGN_LOADING).assertCountEquals(1)
        signs(SIGN_LOOKING).assertCountEquals(0)
        swipeTo(1)
        signs(SIGN_LOADING).assertCountEquals(1)
        signs(SIGN_STILL).assertCountEquals(0)
    }

    @Test
    fun withAnimationsRemovedTheShapeStandsStill() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        show()
        swipeTo(1)
        signs(SIGN_STILL).assertCountEquals(1)
        signs(SIGN_LOADING).assertCountEquals(0)
    }

    @Test
    fun theCoversFoundAreOneDotEachAndTheirArrivalMovesNoPage() {
        show()
        swipeTo(1)
        swipe.value = SwipeView(pages, null)
        compose.waitForIdle()
        signs(SIGN_COVER).assertCountEquals(4)
        signs(SIGN_LOADING).assertCountEquals(0)
        signs(SIGN_LOOKING).assertCountEquals(0)
        signs(SIGN_END).assertCountEquals(1)
        compose.onNodeWithContentDescription("2 of 5").assertExists()
    }

    @Test
    fun withNoCoverFoundTheShapeGivesWayToNothing() {
        show()
        swipeTo(2)
        swipe.value = SwipeView(pages.take(1), null)
        compose.waitForIdle()
        signs(SIGN_COVER).assertCountEquals(1)
        signs(SIGN_LOADING).assertCountEquals(0)
        signs(SIGN_END_SHOWN).assertCountEquals(1)
        compose.onNodeWithContentDescription("2 of 2").assertExists()
    }

    @Test
    fun theEndIsAPlusOnAFilledCircleWhileItIsShown() {
        swipe.value = SwipeView(pages, null)
        show()
        signs(SIGN_END).assertCountEquals(1)
        signs(SIGN_END_SHOWN).assertCountEquals(0)
        swipeTo(4)
        signs(SIGN_END).assertCountEquals(0)
        signs(SIGN_END_SHOWN).assertCountEquals(1)
        compose.onNodeWithContentDescription("5 of 5").assertExists()
    }

    @Test
    fun aRotationDuringTheSearchKeepsTheMovingShape() {
        val restore = StateRestorationTester(compose)
        val state = songState(teardrop())
        restore.setContent {
            TiggidyTheme(darkTheme = false) {
                SongScreen(state, picture, onBack = {}, swipe = swipe.value)
            }
        }
        swipeTo(1)
        signs(SIGN_LOADING).assertCountEquals(1)
        restore.emulateSavedInstanceStateRestore()
        signs(SIGN_LOADING).assertCountEquals(1)
        signs(SIGN_LOOKING).assertCountEquals(0)
    }
}
