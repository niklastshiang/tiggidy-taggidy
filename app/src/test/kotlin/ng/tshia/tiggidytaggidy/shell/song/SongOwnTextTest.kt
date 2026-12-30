package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.pipeline.OwnTextState
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun silent() =
    TestRows.complete(1).copy(lyrics = LyricsStatus.NONE, syncedLines = null, plainText = null)

/** The lyrics card as it is with each state of the owner's text, for the tests of the layout. */
@Composable
internal fun OwnLyricsCards() {
    val offer = OwnTextOffer(open = {}, keep = {}, kept = WriteResult.NO_ROOM)
    Column {
        LyricsCard(songState(silent()), ownText = offer)
        for (state in listOf(OwnTextState.WAITING, OwnTextState.MISFIT, OwnTextState.CANNOT)) {
            LyricsCard(songState(silent(), ownText = state), ownText = offer)
        }
    }
}

/** What the song view offers for a text of the owner's own (SPEC-own-lyrics 1, 9, 12). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongOwnTextTest {
    @get:Rule val compose = createComposeRule()

    private var opened = 0
    private var kept = 0

    private fun show(state: SongState, keeping: Boolean = false, result: WriteResult? = null) =
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SongScreen(
                    state,
                    cover = null,
                    onBack = {},
                    ownText = OwnTextOffer({ opened++ }, { kept++ }, keeping, result),
                )
            }
        }

    @Test
    fun theCardOffersItOnlyWhenNothingElseCanBringLyrics() {
        fun offers(
            memory: Memory = Memory.New,
            queued: Boolean = false,
            own: OwnTextState? = null,
        ) = songState(silent(), memory, queued, ownText = own).offersPasting
        assertTrue(offers())
        assertTrue(offers(Memory.NoLyrics(1u, 20_000)))
        assertTrue(offers(Memory.Failed))
        assertTrue(offers(own = OwnTextState.KEPT))
        assertFalse(offers(queued = true))
        assertFalse(offers(Memory.Waiting("la")))
        assertFalse(offers(own = OwnTextState.WAITING))
        assertFalse(offers(own = OwnTextState.MISFIT))
        assertFalse(offers(own = OwnTextState.CANNOT))
    }

    @Test
    fun theMenuOffersItForEveryOtherSongTheAppCanWrite() {
        assertTrue(songState(teardrop()).offersReplacing)
        assertFalse(songState(silent()).offersReplacing)
        assertFalse(songState(silent(), ownText = OwnTextState.MISFIT).offersReplacing)
        val other = teardrop().let { it.copy(file = it.file.copy(codec = Codec.OTHER)) }
        assertFalse(songState(other).offersReplacing)
        assertFalse(songState(other).offersPasting)
    }

    @Test
    fun aSongWithoutLyricsOpensThePageFromItsCard() {
        show(songState(silent(), Memory.NoLyrics(3u, 20_000)))
        compose.onNodeWithText("Nothing found").assertExists()
        compose.onNodeWithText("Paste lyrics").performScrollTo().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun aSongWithLyricsOpensItFromTheMenu() {
        show(songState(teardrop()))
        compose.onNodeWithText("Paste lyrics").assertDoesNotExist()
        compose.onNodeWithTag(SONG_MORE).performClick()
        compose.onNodeWithText("Replace lyrics").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun aTextThatDoesNotFitIsChangedOrKeptWithoutTimes() {
        show(songState(silent(), ownText = OwnTextState.MISFIT))
        compose.onNodeWithText("Your text does not fit the singing").assertExists()
        compose.onNodeWithText("Change text").performScrollTo().performClick()
        compose.onNodeWithText("Save without times").performScrollTo().performClick()
        assertEquals(1 to 1, opened to kept)
    }

    @Test
    fun whatCouldNotBeSavedIsSaidAndASecondTapWaits() {
        show(
            songState(silent(), ownText = OwnTextState.CANNOT),
            keeping = true,
            result = WriteResult.NO_ROOM,
        )
        compose.onNodeWithText("The phone cannot time your text").assertExists()
        compose.onNodeWithText("The text could not be saved", substring = true).assertExists()
        compose.onNodeWithText("Save without times").assertIsNotEnabled()
    }

    @Test
    fun theOwnersTextIsTheLineAlsoForASongThatMeetsTheBar() {
        val waiting = songState(teardrop(), ownText = OwnTextState.WAITING)
        assertEquals(LyricsLine.OwnWaiting, waiting.lyrics.line)
        assertNull(songState(teardrop(), ownText = OwnTextState.KEPT).lyrics.line)
    }
}
