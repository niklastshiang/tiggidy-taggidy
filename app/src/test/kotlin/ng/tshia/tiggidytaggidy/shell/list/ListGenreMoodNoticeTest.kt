package ng.tshia.tiggidytaggidy.shell.list

import android.text.format.Formatter
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.assertWeight
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The notice after the update, "Genre and mood" (SPEC-genre-mood 10; `release5/List.dc.html`, state
 * `notice`, and `ListDe.dc.html`). Native graphics, because the German texts are long and the
 * default mode measures text without real glyph widths.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class ListGenreMoodNoticeTest {
    @get:Rule val compose = createComposeRule()

    private val all = Manifest.GENRE_MOOD.totalSize
    private var notNow = 0
    private var downloads = 0

    private fun show(state: ListState) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                ListScreen(
                    state,
                    ThumbnailLoader { null },
                    onOpenSong = {},
                    onOpenSettings = {},
                    onToggleFilter = {},
                    onToggleExisting = {},
                    onFix = {},
                    onCancel = {},
                    onStartSync = {},
                    onNotNowGenreMood = { notNow++ },
                    onDownloadGenreMood = { downloads++ },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun size() = Formatter.formatShortFileSize(RuntimeEnvironment.getApplication(), all)

    @Test
    fun theNoticeNamesTheModelsTheirSizeAndOffersNotNowAndDownload() {
        show(mainState().copy(genreMoodOffer = all))
        compose.onNodeWithText("Genre and mood").assertExists()
        compose
            .onNodeWithText(
                "To hear genre and mood on the phone, the app downloads three models once: " +
                    "${size()}, only without a data limit.",
            )
            .assertExists()
        compose.onNodeWithText("Not now").assertWeight(ButtonWeight.QUIET)
        compose.onNodeWithText("Download").assertWeight(ButtonWeight.PREFERRED)
        compose.onNodeWithText("Not now").assertHasClickAction().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Download").assertHasClickAction().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun withTheSwitchForMobileDataTheNoticeSaysSo() {
        show(mainState().copy(genreMoodOffer = all, modelsMetered = true))
        compose.onNodeWithText("${size()}, on mobile data too.", substring = true).assertExists()
        compose.onNodeWithText("only without a data limit", substring = true).assertDoesNotExist()
    }

    @Test
    fun notNowAndDownloadEachCallTheirOwnCallback() {
        show(mainState().copy(genreMoodOffer = all))
        compose.onNodeWithText("Not now").performClick()
        assertEquals(1, notNow)
        assertEquals(0, downloads)
        compose.onNodeWithText("Download").performClick()
        assertEquals(1, downloads)
        assertEquals(1, notNow)
    }

    @Test
    fun withoutAnOfferThereIsNoNotice() {
        show(mainState())
        compose.onAllNodesWithText("Genre and mood").assertCountEquals(0)
        compose.onAllNodesWithText("Not now").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanNoticeShowsWholeInsideTheScreen() {
        show(mainState().copy(genreMoodOffer = all))
        compose.onNodeWithText("Genre und Stimmung").assertExists()
        val text =
            "Um Genre und Stimmung auf dem Handy zu hören, lädt die App einmal drei Modelle herunter: " +
                "${size()}, nur ohne Datenlimit."
        val node = compose.onNodeWithText(text, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val layout = results.single()
        assertFalse(layout.isLineEllipsized(layout.lineCount - 1))
        assertEquals(text.length, layout.layoutInput.text.length)
        assertTrue(node.getBoundsInRoot().right <= 412.dp)
        for (button in listOf("Nicht jetzt", "Herunterladen")) {
            val bounds = compose.onNodeWithText(button).getBoundsInRoot()
            assertTrue("$button is cut off: $bounds", bounds.right <= 412.dp && bounds.left >= 0.dp)
        }
    }
}
