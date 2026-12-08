package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.Candidates
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The row "Explicit" and what leaving the song view writes of it (SPEC-explicit 4 and 5). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongExplicitTest {
    @get:Rule val compose = createComposeRule()

    private var row = TestRows.complete(1)
    private val entry = Song(row.uri, "Music/", "file1.flac", "audio/flac", 1L, 1L)
    private val kept = mutableListOf<OwnersChoice>()
    private val before = Candidate.BeforeApp(byteArrayOf(2))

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
            candidates = { _, _ -> Candidates(listOf(before), null) },
            pictureSize = { null },
            keep = { choice, _ -> kept += choice },
        )
    }

    private fun show() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) { SongRoute(controller, onBack = {}, onTop = true) }
        }
        compose.waitForIdle()
    }

    private fun switch() = compose.onNode(isToggleable())

    private fun leave() = compose.runOnIdle { controller.leave() }

    @Test
    fun theSwitchShowsWhatTheFileSays() {
        row = row.copy(explicit = true)
        show()
        switch().assertIsOn().assertHeightIsAtLeast(64.dp)
        compose.onNodeWithText("Used when you leave").assertDoesNotExist()
        leave()
        assertEquals(emptyList<OwnersChoice>(), kept)
    }

    @Test
    fun switchingItOnIsWrittenOnceWhenTheOwnerLeaves() {
        show()
        switch().assertIsOff().performClick()
        switch().assertIsOn()
        compose.onNodeWithText("Used when you leave").assertExists()
        assertEquals(emptyList<OwnersChoice>(), kept)
        leave()
        leave()
        assertEquals(listOf(OwnersChoice(null, true)), kept)
    }

    @Test
    fun switchingItOffIsWrittenToo() {
        row = row.copy(explicit = true)
        show()
        switch().performClick()
        leave()
        assertEquals(listOf(OwnersChoice(null, false)), kept)
    }

    @Test
    fun switchingBackCancelsIt() {
        show()
        switch().performClick()
        switch().performClick()
        compose.onNodeWithText("Used when you leave").assertDoesNotExist()
        leave()
        assertEquals(emptyList<OwnersChoice>(), kept)
    }

    @Test
    fun comingBackFromTheBackgroundWritesNothingAndKeepsTheSwitch() {
        show()
        switch().performClick()
        compose.runOnIdle { controller.show(1080) }
        switch().assertIsOn()
        assertEquals(emptyList<OwnersChoice>(), kept)
    }

    @Test
    fun aMarkTheFileGotInTheMeantimeIsNotWrittenAgain() {
        show()
        switch().performClick()
        row = row.copy(explicit = true)
        compose.runOnIdle { controller.show(1080) }
        compose.onNodeWithText("Used when you leave").assertDoesNotExist()
        leave()
        assertEquals(emptyList<OwnersChoice>(), kept)
    }

    @Test
    fun theCoverShownAndTheMarkAreOneChoice() {
        compose.runOnUiThread {
            controller.show(1080)
            controller.loadSwipe(1080)
            controller.settle(1)
            controller.setExplicit(true)
            controller.leave()
        }
        assertEquals(listOf(OwnersChoice(before, true)), kept)
    }

    @Test
    fun aFileTheAppCannotWriteHasNoSwitch() {
        row = row.copy(explicit = true, file = row.file.copy(codec = Codec.OTHER))
        show()
        switch().assertDoesNotExist()
    }

    @Test
    fun theRowStandsBeforeTheCover() {
        show()
        fun top(text: String) =
            compose
                .onNodeWithText(text, useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
                .top
        assertTrue(top("BPM") < top("Explicit"))
        assertTrue(top("Explicit") < top("Cover"))
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanLineIsWholeBesideTheSwitch() {
        show()
        switch().performClick()
        val line =
            compose
                .onNodeWithText(
                    "Wird übernommen, wenn du die Ansicht verlässt",
                    useUnmergedTree = true,
                )
                .fetchSemanticsNode()
        compose.onNodeWithText("Explizit").assertExists()
        // One line of 18 sp: it does not wrap.
        assertEquals(36f, line.boundsInRoot.height, 1f)
    }
}
