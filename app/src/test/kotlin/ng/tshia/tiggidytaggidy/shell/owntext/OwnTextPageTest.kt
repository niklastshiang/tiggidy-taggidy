package ng.tshia.tiggidytaggidy.shell.owntext

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.owner.OWN_TEXT_MAX
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The page "Paste lyrics" (SPEC-own-lyrics 2, 3). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h1200dp-xhdpi")
class OwnTextPageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val job = Job()
    private var row = TestRows.complete(1).copy(title = "Papierboote", artist = "Lina Falter")
    private var before: String? = null
    private var keeps = true
    private val saved = mutableListOf<String>()
    private var closed = 0
    private var clipboard: String? = null

    @After fun stop() = job.cancel()

    private fun open() {
        val controller =
            OwnTextController(
                CoroutineScope(Dispatchers.Unconfined + job),
                Dispatchers.Unconfined,
                row.uri,
                OwnTextSources(
                    song = { row },
                    before = { before },
                    save = { _, text -> keeps.also { if (it) saved += text } },
                ),
            )
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                val state by controller.state.collectAsState()
                OwnTextPage(
                    state,
                    onBack = {},
                    onSave = { controller.save(it) { closed++ } },
                    clipboard = { clipboard },
                )
            }
        }
    }

    private fun field() = compose.onNodeWithTag(OWN_TEXT_FIELD)

    private fun save() = compose.onNodeWithTag(OWN_TEXT_SAVE)

    @Test
    fun aTypedTextIsCountedTidiedAndSaved() {
        open()
        compose.onNodeWithText("Papierboote · Lina Falter").assertExists()
        save().assertIsNotEnabled()
        field().performTextReplacement("\n[Chorus]\r\none\r\n\r\ntwo\n")
        compose.onNodeWithText("2 lines.", substring = true).assertExists()
        save().assertIsEnabled().performClick()
        assertEquals(listOf("[Chorus]\none\n\ntwo"), saved)
        assertEquals(1, closed)
    }

    @Test
    fun onlyTheNamesOfPartsAreNoText() {
        open()
        field().performTextReplacement("[Chorus]\n[Verse 1]")
        save().assertIsNotEnabled()
    }

    @Test
    fun theClipboardIsPastedOnATapAndSaysWhenItIsEmpty() {
        open()
        compose.onNodeWithText("Paste from clipboard").performClick()
        compose.onNodeWithText("There is no text on the clipboard.").assertExists()
        clipboard = "one\ntwo\nthree"
        compose.onNodeWithText("Paste from clipboard").performClick()
        compose.onNodeWithText("There is no text on the clipboard.").assertDoesNotExist()
        field().assertTextContains("one\ntwo\nthree")
    }

    @Test
    fun aTextWithTimesIsSavedAsItIs() {
        open()
        field().performTextReplacement("[00:01.00] one\n[00:02.00] two")
        compose.onNodeWithText("The text brings its times along", substring = true).assertExists()
        save().assertTextContains("Save")
    }

    @Test
    fun theTextPastedBeforeIsThereAndWhatIsReplacedIsSaid() {
        before = "one"
        open()
        field().assertTextContains("one")
        compose.onNodeWithText("It replaces the lyrics", substring = true).assertExists()
    }

    @Test
    fun aSongWithoutLyricsReplacesNothing() {
        row = row.copy(lyrics = LyricsStatus.NONE, syncedLines = null, plainText = null)
        open()
        compose.onNodeWithText("It replaces the lyrics", substring = true).assertDoesNotExist()
    }

    @Test
    fun aTextThatIsTooLongIsNotSaved() {
        assertTrue(OwnTextFacts.of("a".repeat(OWN_TEXT_MAX)).canSave)
        val long = OwnTextFacts.of("a".repeat(OWN_TEXT_MAX + 1))
        assertTrue(long.tooLong)
        assertFalse(long.canSave)
    }

    @Test
    fun aTextThatCouldNotBeKeptStaysOnThePage() {
        keeps = false
        open()
        field().performTextReplacement("one")
        save().performClick()
        assertEquals(0, closed)
        field().assertTextContains("one")
        compose.onNodeWithText("The text could not be saved.", substring = true).assertExists()
    }
}
