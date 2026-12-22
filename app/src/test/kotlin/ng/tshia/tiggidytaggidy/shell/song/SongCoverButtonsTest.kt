package ng.tshia.tiggidytaggidy.shell.song

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.core.app.ActivityOptionsCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.Candidates
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * "Picture from file" and "Search for covers on COV (opens the browser)" with the real pager and
 * the real controller (SPEC-cover 12): who moves the pager, and who brings COV's line up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SongCoverButtonsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val row = teardrop()
    private val entry = Song(row.uri, "Music/", "file1.flac", "audio/flac", 1L, 1L)
    private val candidates = CompletableDeferred<Unit>()
    private val kept = mutableListOf<Candidate>()

    /** What the picture picker answers with; null when the owner closes it. */
    private var answer: Uri? = Uri.parse("content://media/picker/7")

    private val controller by lazy {
        SongController(
            scope = CoroutineScope(Dispatchers.Main.immediate),
            io = Dispatchers.Main.immediate,
            uri = row.uri,
            sources = SongSources({ row }, { entry }, { false }, { SettingsSnapshot() }),
            builder = SongStateBuilder { _: Uri, _: FileStamp -> Memory.New },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song) = byteArrayOf(1)
                },
            decode = { bytes, _ ->
                Bitmap.createBitmap(1 + bytes[0], 1, Bitmap.Config.ARGB_8888).asImageBitmap()
            },
            hueOf = { it.width * 10 },
            candidates = { _, _ ->
                candidates.await()
                Candidates(
                    listOf(
                        Candidate.InFile(byteArrayOf(1)),
                        Candidate.BeforeApp(byteArrayOf(2)),
                        Candidate.FromArchive(byteArrayOf(3), "release/r", "Album", 2007, false),
                    ),
                    null,
                )
            },
            readPicture = { byteArrayOf(it.lastPathSegment!!.toByte()) },
            pictureSize = { CoverSize(it[0] * 100, it[0] * 100) },
            keep = { choice, _ -> kept += choice.cover!! },
        )
    }

    private val picker =
        object : ActivityResultRegistryOwner {
            override val activityResultRegistry =
                object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int,
                        contract: ActivityResultContract<I, O>,
                        input: I,
                        options: ActivityOptionsCompat?,
                    ) {
                        val _ = dispatchResult(requestCode, answer)
                    }
                }
        }

    private val restoration = StateRestorationTester(compose)

    private fun show() {
        restoration.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                TiggidyTheme(darkTheme = false) {
                    SongRoute(controller, onBack = {}, onTop = true)
                }
            }
        }
        compose.waitForIdle()
    }

    /** Taps a button at the end of the swipe, going there first. */
    private fun tap(text: String) {
        repeat(5) {
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()) {
                compose.onNodeWithTag("cover").performTouchInput { swipeLeft() }
                compose.waitForIdle()
            }
        }
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private fun assertShown(name: String, place: String) {
        compose.onNodeWithText(name).assertExists()
        compose.onNodeWithContentDescription(place).assertExists()
    }

    @Test
    fun aPickedPictureIsShownAtOnceAndStaysShownWhenTheCandidatesArrive() {
        show()
        tap("Picture from file")
        assertShown("Your own picture", "2 of 3")
        compose.runOnIdle { candidates.complete(Unit) }
        compose.waitForIdle()
        assertShown("Your own picture", "4 of 5")
        compose.onNodeWithText("700 × 700 px").assertExists()
        assertEquals(80, controller.coverHue.value)
        compose.runOnIdle { controller.leave() }
        assertTrue(kept.single() is Candidate.OwnPicture)
    }

    @Test
    fun aPickFromAnotherPageGoesToThePictureAlsoTheSecondTime() {
        val _ = candidates.complete(Unit)
        show()
        tap("Picture from file")
        assertShown("Your own picture", "4 of 5")
        compose.onNodeWithTag("cover").performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertShown("Album · 2007", "3 of 5")
        answer = Uri.parse("content://media/picker/8")
        tap("Picture from file")
        assertShown("Your own picture", "4 of 5")
        compose.onNodeWithText("800 × 800 px").assertExists()
    }

    @Test
    fun theViewBuiltAgainStaysOnThePageTheOwnerSwipedTo() {
        val _ = candidates.complete(Unit)
        show()
        tap("Picture from file")
        compose.onNodeWithTag("cover").performTouchInput { swipeRight() }
        compose.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        assertShown("Album · 2007", "3 of 5")
    }

    @Test
    fun aClosedPickerChangesNothing() {
        answer = null
        show()
        tap("Picture from file")
        compose.onNodeWithText("The cover in the file stays").assertExists()
        compose.runOnIdle { controller.leave() }
        assertEquals(emptyList<Candidate>(), kept)
    }

    @Test
    fun covOpensInTheBrowserAndItsLineStaysUntilAPictureIsPicked() {
        show()
        compose.onNodeWithText(GO_ON).assertDoesNotExist()
        tap("Search for covers on COV (opens the browser)")
        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals("covers.musichoarders.xyz", started.data?.host)
        compose.onNodeWithText(GO_ON).assertExists()
        // The app closed by the system while the browser is in front: the line is still there.
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(GO_ON).assertExists()
        tap("Picture from file")
        compose.onNodeWithText(GO_ON).assertDoesNotExist()
    }

    @Test
    fun leavingFromTheEndWritesNothingThoughTheWayWentOverOtherCovers() {
        val _ = candidates.complete(Unit)
        show()
        tap("Search for covers on COV (opens the browser)")
        compose.runOnIdle { controller.leave() }
        assertEquals(emptyList<Candidate>(), kept)
    }

    /** Swipes to the page that loads; the covers arrive there. */
    private fun letACoverComeIn() {
        show()
        compose.onNodeWithTag("cover").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        compose.runOnIdle { candidates.complete(Unit) }
        compose.waitForIdle()
        assertShown("Before the app", "2 of 4")
    }

    @Test
    fun leavingWritesNoCoverThatCameInByItself() {
        letACoverComeIn()
        compose.runOnIdle { controller.leave() }
        assertEquals(emptyList<Candidate>(), kept)
    }

    @Test
    fun aTappedCoverStaysChosenWhenTheViewIsBuiltAgain() {
        letACoverComeIn()
        compose.onNodeWithTag("cover").performTouchInput { click() }
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.runOnIdle { controller.leave() }
        assertTrue(kept.single() is Candidate.BeforeApp)
    }

    @Test
    fun aPhoneWithoutABrowserStaysWhereItIsWithoutTheLine() {
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        show()
        tap("Search for covers on COV (opens the browser)")
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        compose.onNodeWithText(GO_ON).assertDoesNotExist()
    }

    private companion object {
        const val GO_ON = "Saved a picture on COV? Use it with “Picture from file”."
    }
}
