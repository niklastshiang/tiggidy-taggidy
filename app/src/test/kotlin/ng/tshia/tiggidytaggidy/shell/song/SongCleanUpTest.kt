package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.cleanup.SongToClean
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Clean up lyrics" in the lyrics card and its sheet (SPEC-lyrics-cleanup 11 and 15). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class SongCleanUpTest {
    @get:Rule val compose = createComposeRule()

    private val clean = TestRows.complete(1)
    private var row = withLines("Written by Jane Doe", "one", "two", "again12Embed")
    private val entry = Song(clean.uri, "Music/", "file1.flac", "audio/flac", 1L, 1L)
    private val written = mutableListOf<SongToClean>()
    private var answer: WriteResult? = WriteResult.WRITTEN

    private fun withLines(vararg texts: String) =
        clean.copy(
            syncedLines = texts.mapIndexed { i, text -> TimedLine(1000u * i.toUInt(), text) },
        )

    private val controller by lazy {
        SongController(
            scope = CoroutineScope(Dispatchers.Main.immediate),
            io = Dispatchers.Main.immediate,
            uri = row.uri,
            sources = SongSources({ row }, { entry }, { false }, { SettingsSnapshot() }),
            builder = SongStateBuilder { _: Uri, _: FileStamp -> Memory.New },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song) = null
                },
            decode = { _, _ -> ImageBitmap(1, 1) },
            retry = {},
            cleanUp = {
                written += it
                if (answer == WriteResult.WRITTEN) row = withLines("one", "two", "again")
                answer
            },
        )
    }

    private fun show() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) { SongRoute(controller, onBack = {}, onTop = true) }
        }
        compose.waitForIdle()
    }

    private fun open(button: String = "Clean up lyrics") =
        compose.onNodeWithText(button).performScrollTo().performClick()

    /** The lyrics card behind the sheet has the same lines. */
    private fun inSheet(text: String) = compose.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    private fun lines(text: String): Int {
        val layouts = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        return layouts.single().lineCount
    }

    @Test
    fun cleanLyricsHaveNoButton() {
        row = clean
        show()
        compose.onNodeWithText("Clean up lyrics").assertDoesNotExist()
    }

    @Test
    fun theSheetShowsEveryLineBeforeAnythingIsWritten() {
        show()
        compose.onNodeWithText("2 lines have credits or adverts").assertExists()
        compose.onNodeWithText("Clean up lyrics").assertHeightIsAtLeast(48.dp)
        open()
        compose.onNodeWithText("1 line goes").assertIsDisplayed()
        inSheet("Written by Jane Doe").assertIsDisplayed()
        compose.onNodeWithText("1 line changes").assertIsDisplayed()
        inSheet("again12Embed").assertIsDisplayed()
        inSheet("again").assertIsDisplayed()
        compose.onNodeWithText("You can take it back in the song view.").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("1 line goes").assertDoesNotExist()
        assertEquals(emptyList<SongToClean>(), written)
    }

    @Test
    fun cleanUpWritesTheLinesShownAndSaysSo() {
        show()
        open()
        compose.onNodeWithText("Clean up").performClick()
        assertEquals(listOf(2), written.map { it.changes.size })
        compose.onNodeWithText("1 line goes").assertDoesNotExist()
        compose.onNodeWithText("The lyrics are cleaned up.").assertExists()
        compose.onNodeWithText("Clean up lyrics").assertDoesNotExist()
    }

    @Test
    fun takenBackTheLinesAreOfferedAgainAndTheOldResultIsGone() {
        show()
        open()
        compose.onNodeWithText("Clean up").performClick()
        row = withLines("Written by Jane Doe", "one", "two")
        compose.runOnIdle { controller.show(1080) }
        compose.onNodeWithText("1 line has credits or adverts").assertExists()
        compose.onNodeWithText("The lyrics are cleaned up.").assertDoesNotExist()
    }

    @Test
    fun whatCouldNotBeWrittenSaysWhyAndIsOfferedAgain() {
        answer = WriteResult.CHANGED
        show()
        open()
        compose.onNodeWithText("Clean up").performClick()
        compose
            .onNodeWithText(
                "The lyrics could not be cleaned up: the file changed in the meantime.",
            )
            .assertExists()
        compose.onNodeWithText("Clean up lyrics").assertExists()
    }

    @Test
    fun duringOtherWorkItSaysSo() {
        answer = null
        show()
        open()
        compose.onNodeWithText("Clean up").performClick()
        compose
            .onNodeWithText("The app is working on songs right now. Try again afterwards.")
            .assertExists()
    }

    @Test
    fun theButtonsStayOnTheScreenUnderManyLines() {
        val credits = (1..40).map { "Written by Jane Doe $it" }
        row = withLines(*(credits + (1..41).map { "line $it" }).toTypedArray())
        show()
        open()
        compose.onNodeWithText("40 lines go").assertIsDisplayed()
        compose.onNodeWithText("Clean up").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
        inSheet("Written by Jane Doe 40").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Clean up").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theGermanButtonsAreOneLineEach() {
        show()
        compose.onNodeWithText("2 Zeilen mit Credits oder Werbung").assertExists()
        assertEquals(1, lines("Songtext aufräumen"))
        open("Songtext aufräumen")
        compose.onNodeWithText("1 Zeile fällt weg").assertIsDisplayed()
        assertEquals(1, lines("Aufräumen"))
        assertEquals(1, lines("Abbrechen"))
    }
}
