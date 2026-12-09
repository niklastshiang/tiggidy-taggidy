package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.core.SuggestionKind
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The card with another name, "Use" and "Keep" (SPEC-names 8; drawing `release5/Main.dc.html`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongNameTest {
    @get:Rule val compose = createComposeRule()

    private var row =
        TestRows.complete(1).copy(title = "Concrete Sumer", artist = "The Placeholder")
    private val entry = Song(row.uri, "Music/", "file1.flac", "audio/flac", 1L, 1L)
    private val suggestion =
        Suggestion("Concrete Summer", "The Placeholders", SuggestionKind.MISSPELT)
    private var recalled: Recalled = Recalled.NotFound(1u, 20_000, suggestion)
    private val keptNames = mutableSetOf<Triple<Uri, String, String>>()
    private val written = mutableListOf<OwnersChoice>()
    private val question = "Is this “Concrete Summer” by The Placeholders?"

    private val controller by lazy {
        SongController(
            scope = CoroutineScope(Dispatchers.Main.immediate),
            io = Dispatchers.Main.immediate,
            uri = row.uri,
            sources = SongSources({ row }, { entry }, { false }, { SettingsSnapshot() }),
            builder =
                SongStateBuilder(
                    identity = { _, _ -> recalled },
                    kept = { uri, title, artist -> Triple(uri, title, artist) in keptNames },
                ) { _: Uri, _: FileStamp ->
                    Memory.New
                },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song) = null
                },
            decode = { _, _ -> ImageBitmap(1, 1) },
            retry = {},
            keep = { choice, _ -> written += choice },
            keepName = { uri, title, artist -> keptNames += Triple(uri, title, artist) },
        )
    }

    private fun show() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) { SongRoute(controller, onBack = {}, onTop = true) }
        }
        compose.waitForIdle()
    }

    private fun leave() = compose.runOnIdle { controller.leave() }

    @Test
    fun aSongWithASuggestionAsksWhetherItIsThatOne() {
        show()
        compose.onNodeWithText("Check the name").assertExists()
        compose.onNodeWithText(question).assertExists()
        compose
            .onNodeWithText(
                "MusicBrainz knows the song by this name; it is spelt alike and just as long.",
            )
            .assertExists()
        compose.onNodeWithText("Use").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Keep").assertHeightIsAtLeast(48.dp)
        // The heading and the tags' card both say it.
        compose.onAllNodesWithText("Concrete Sumer").assertCountEquals(2)
        leave()
        assertEquals(emptyList<OwnersChoice>(), written)
    }

    @Test
    fun theCardSaysWhyForEachKind() {
        recalled = Recalled.NotFound(1u, 20_000, suggestion.copy(kind = SuggestionKind.SWAPPED))
        show()
        compose
            .onNodeWithText(
                "MusicBrainz knows the song by this name; title and artist seem to be swapped.",
            )
            .assertExists()
    }

    @Test
    fun aSongHeardUnderAnotherNameSaysSo() {
        recalled =
            Recalled.Found(
                Identity(
                    "r1",
                    "Concrete Summer",
                    "The Placeholders",
                    null,
                    Via.FINGERPRINT,
                    emptyList(),
                ),
            )
        show()
        compose.onNodeWithText(question).assertExists()
        compose
            .onNodeWithText(
                "The song sounds like this recording at MusicBrainz; its tags name another.",
            )
            .assertExists()
    }

    @Test
    fun useShowsTheNameAtOnceAndWritesItOnLeaving() {
        show()
        compose.onNodeWithText("Use").performClick()
        compose.onNodeWithText("Concrete Summer").assertExists()
        compose.onNodeWithText("The Placeholders").assertExists()
        compose.onNodeWithText("Used when you leave").assertExists()
        compose.onNodeWithText(question).assertDoesNotExist()
        assertEquals(emptyList<OwnersChoice>(), written)
        leave()
        val names = NewNames("Concrete Summer", "The Placeholders")
        assertEquals(listOf(OwnersChoice(names = names)), written)
        assertEquals(emptySet<Any>(), keptNames)
    }

    @Test
    fun keepIsRememberedForTheSongsOwnNameAndTheCardGoes() {
        show()
        compose.onNodeWithText("Keep").performClick()
        compose.waitForIdle()
        assertEquals(setOf(Triple(row.uri, "Concrete Sumer", "The Placeholder")), keptNames)
        compose.onNodeWithText(question).assertDoesNotExist()
        // The heading and the tags' card both say it.
        compose.onAllNodesWithText("Concrete Sumer").assertCountEquals(2)
        leave()
        assertEquals(emptyList<OwnersChoice>(), written)
    }

    @Test
    fun aKeptNameIsNotAskedAgain() {
        keptNames += Triple(row.uri, "Concrete Sumer", "The Placeholder")
        show()
        compose.onNodeWithText(question).assertDoesNotExist()
    }

    @Test
    fun aSongWithoutASuggestionHasNoCard() {
        recalled = Recalled.NotFound(1u, 20_000)
        show()
        compose.onNodeWithText("Check the name").assertDoesNotExist()
    }

    @Test
    fun aFileTheAppCannotWriteHasNoCard() {
        row = row.copy(file = row.file.copy(codec = Codec.OTHER))
        show()
        compose.onNodeWithText("Check the name").assertDoesNotExist()
    }
}
