package ng.tshia.tiggidytaggidy.shell.list

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.text.TextLayoutResult
import java.io.File
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import ng.tshia.tiggidytaggidy.shell.parts.CardItem
import ng.tshia.tiggidytaggidy.shell.parts.CardSide
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The dialog of "Undo the last run" with real glyph widths (CLAUDE.md, layouts that depend on text
 * widths; SPEC-changes-shown 15): one song, three, 800, long titles, no artist, a gone song, no
 * details, while the list is being read, at font scale 1.0 and 2.0, in both languages. The sentence
 * and the buttons stay on the screen, only the rows that are on screen are composed, and the
 * pictures go to `app/build/pictures/app-shell-142/` for the eye.
 */
abstract class LastRunDialogScreenCases(private val lang: String, private val scale: Float) {
    @get:Rule val compose = createComposeRule()

    private val res = RuntimeEnvironment.getApplication().resources

    @Before
    fun fontScale() {
        // Set on the system's configuration: a dialog is a window of its own, and a density given
        // from outside does not reach it (the pictures of the legend showed no difference).
        RuntimeEnvironment.setFontScale(scale)
    }

    private class Look(val songs: Int, val rows: List<RunRow>?, val dark: Boolean)

    private var look by mutableStateOf<Look?>(null)
    private var set = false
    private var confirmed = 0
    private var dismissed = 0

    private fun uri(n: Int) = Uri.parse("content://media/external/audio/media/$n")

    private fun items(vararg item: ChangeItem) =
        CardBody.Items(item.map { CardItem(it, CardSide.Empty, CardSide.Empty) })

    private fun row(
        n: Int,
        title: String? = "Song %04d".format(n),
        artist: String? = "Artist $n",
        body: CardBody = items(ChangeItem.COVER, ChangeItem.LYRICS, ChangeItem.GENRE),
        gone: Boolean = false,
    ) = RunRow(uri(n), title, artist, body, gone)

    private fun show(songs: Int, rows: List<RunRow>?, dark: Boolean = false) {
        look = Look(songs, rows, dark)
        if (!set) {
            set = true
            compose.setContent {
                val now = look ?: return@setContent
                TiggidyTheme(darkTheme = now.dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        LastRunDialog(
                            now.songs,
                            now.rows,
                            onConfirm = { confirmed++ },
                            onDismiss = { dismissed++ },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val _ = fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    private fun sentence(n: Int) = res.getQuantityString(R.plurals.last_run_text, n, n)

    private fun confirmText() = res.getString(R.string.last_run_confirm)

    private fun cancelText() = res.getString(R.string.list_cancel)

    private fun picture(name: String, dark: Boolean) {
        val image = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-142").apply { mkdirs() }
        val suffix = (if (dark) "dark" else "light") + (if (scale > 1f) "-scale2" else "")
        File(dir, "$lang-$name-$suffix.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 200)
    }

    /** The sentence and both buttons are on the screen, the text whole. */
    private fun frameIsWhole(songs: Int) {
        compose.onNodeWithText(sentence(songs)).assertIsDisplayed()
        assertFalse(
            "the sentence is cut",
            compose.onNodeWithText(sentence(songs)).layout().hasVisualOverflow,
        )
        compose.onNodeWithText(confirmText()).assertIsDisplayed()
        compose.onNodeWithText(cancelText()).assertIsDisplayed()
        val dialog = compose.onNode(isDialog()).fetchSemanticsNode().boundsInRoot
        val screen = res.displayMetrics.heightPixels
        assertTrue("the dialog is inside the screen", dialog.top >= 0f && dialog.bottom <= screen)
    }

    /** Shows the dialog, checks the frame and [check], and draws it light and dark. */
    private fun every(name: String, songs: Int, rows: List<RunRow>?, check: () -> Unit) {
        show(songs, rows)
        frameIsWhole(songs)
        check()
        picture(name, dark = false)
        show(songs, rows, dark = true)
        picture(name, dark = true)
    }

    @Test
    fun oneSongShowsOneRowWithWhatChanged() {
        val changed =
            when (lang) {
                "de" -> "Geändert: Cover, Songtext, Genre"
                else -> "Changed: cover, lyrics, genre"
            }
        every("one", 1, listOf(row(1))) {
            compose.onNodeWithText("Song 0001").assertIsDisplayed()
            compose.onNodeWithText("Artist 1").assertIsDisplayed()
            compose.onNodeWithText(changed).assertIsDisplayed()
            assertEquals(1, compose.onAllNodesWithTag("run_row").fetchSemanticsNodes().size)
        }
    }

    @Test
    fun threeSongsShowThreeRowsAndAnyKindOfBody() {
        val rows =
            listOf(
                row(1),
                row(2, body = CardBody.NoDetails, artist = null),
                row(3, body = CardBody.NothingVisible),
            )
        every("three", 3, rows) {
            compose
                .onNodeWithText(res.getString(R.string.last_run_row_no_details))
                .assertIsDisplayed()
            compose
                .onNodeWithText(res.getString(R.string.song_undo_nothing_visible))
                .assertIsDisplayed()
            assertEquals(3, compose.onAllNodesWithTag("run_row").fetchSemanticsNodes().size)
        }
    }

    @Test
    fun aSongWithoutAnArtistHasNoArtistLine() {
        show(1, listOf(row(1, artist = null)))
        compose.onNodeWithText("Song 0001").assertIsDisplayed()
        assertEquals(
            0,
            compose.onAllNodes(hasText("Artist", substring = true)).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun aSongWhoseFileIsGoneSaysSoWithoutATitle() {
        val gone = row(2, title = null, artist = null, body = CardBody.NoDetails, gone = true)
        every("gone", 2, listOf(row(1), gone)) {
            compose.onNodeWithText(res.getString(R.string.last_run_row_gone)).assertIsDisplayed()
        }
    }

    @Test
    fun aLongTitleAndALongArtistWrapAndAreWhole() {
        val title =
            "Eine sehr lange Überschrift eines Songs der in keine Zeile passt ".repeat(2).trim()
        val artist = "Der Interpret mit einem ebenfalls sehr langen Namen und noch mehr dazu"
        every("long", 1, listOf(row(1, title = title, artist = artist))) {
            assertFalse(
                "the title is cut",
                compose.onNodeWithText(title).layout().hasVisualOverflow,
            )
            assertFalse(
                "the artist is cut",
                compose.onNodeWithText(artist).layout().hasVisualOverflow,
            )
        }
    }

    @Test
    fun eightHundredSongsComposeOnlyTheRowsOnTheScreenAndScrollToTheLast() {
        val rows = (1..800).map { row(it) }
        every("many", 800, rows) {
            val composed = compose.onAllNodesWithTag("run_row").fetchSemanticsNodes().size
            assertTrue("only the visible rows are composed: $composed", composed in 1..40)
            compose.onNodeWithTag("run_list").performScrollToIndex(799)
            compose.onNodeWithText("Song 0800").assertIsDisplayed()
            frameIsWhole(800)
            compose.onNodeWithTag("run_list").performScrollToIndex(0)
        }
    }

    @Test
    fun whileTheSongsAreReadTheLineSaysSoAndTheDialogCannotBeConfirmed() {
        every("loading", 3, null) {
            compose.onNodeWithText(res.getString(R.string.last_run_loading)).assertIsDisplayed()
            compose.onNodeWithText(confirmText()).assertIsNotEnabled()
            compose.onNodeWithText(cancelText()).assertIsEnabled()
        }
    }

    @Test
    fun anEmptyListAfterAFailedReadLeavesTheSentenceAndTheButtons() {
        show(3, emptyList())
        frameIsWhole(3)
        compose.onNodeWithText(confirmText()).assertIsEnabled()
        assertEquals(0, compose.onAllNodesWithTag("run_row").fetchSemanticsNodes().size)
    }

    @Test
    fun theButtonsDoWhatTheySay() {
        show(1, listOf(row(1)))
        compose.onNodeWithText(cancelText()).performClick()
        assertEquals(1, dismissed)
        compose.onNodeWithText(confirmText()).performClick()
        assertEquals(1, confirmed)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class LastRunDialogScreenEnglishTest : LastRunDialogScreenCases("en", 1f)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class LastRunDialogScreenEnglishLargeTest : LastRunDialogScreenCases("en", 2f)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class LastRunDialogScreenGermanTest : LastRunDialogScreenCases("de", 1f)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class LastRunDialogScreenGermanLargeTest : LastRunDialogScreenCases("de", 2f)
