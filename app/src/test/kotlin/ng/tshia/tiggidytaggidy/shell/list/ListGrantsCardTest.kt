package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The card "songs could not be unlocked for writing" (SPEC-write-grants, "Found on the phone on
 * 2026-12-18", rule 5): a pass ended and songs still wait for the app. Native graphics, because the
 * German texts are long and the default mode measures text without real glyph widths.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class ListGrantsCardTest {
    @get:Rule val compose = createComposeRule()

    private var tries = 0

    private fun show(state: ListState, fontScale: Float = 1f) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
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
                        onTryGrantsAgain = { tries++ },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun theCardNamesTheNumberSaysWhyAndOffersTryAgain() {
        show(mainState().copy(grantsLeft = 3))
        compose.onNodeWithText("3 songs could not be unlocked for writing").assertExists()
        compose
            .onNodeWithText(
                "Android did not give the app write access. Open the app again, or try now.",
            )
            .assertExists()
        compose
            .onNodeWithText("Try again")
            .assertWeight(ButtonWeight.PREFERRED)
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun oneSongIsSaidInTheSingular() {
        show(mainState().copy(grantsLeft = 1))
        compose.onNodeWithText("1 song could not be unlocked for writing").assertExists()
    }

    @Test
    fun theButtonStartsOnePassPerTap() {
        show(mainState().copy(grantsLeft = 2))
        assertEquals(0, tries)
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, tries)
    }

    @Test
    fun withoutSongsThatWaitThereIsNoCard() {
        show(mainState())
        compose.onAllNodesWithText("Try again").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanCardShowsWholeInsideTheScreen() {
        show(mainState().copy(grantsLeft = 3))
        compose
            .onNodeWithText("3 Songs konnten nicht zum Schreiben freigegeben werden")
            .assertExists()
        val text =
            "Android hat der App keinen Schreibzugriff gegeben. Öffne die App noch einmal oder " +
                "versuche es jetzt."
        val node = compose.onNodeWithText(text, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val layout = results.single()
        assertFalse(layout.isLineEllipsized(layout.lineCount - 1))
        assertEquals(text.length, layout.layoutInput.text.length)
        assertTrue(node.getBoundsInRoot().right <= 412.dp)
        val bounds = compose.onNodeWithText("Nochmal versuchen").getBoundsInRoot()
        assertTrue("the button is cut off: $bounds", bounds.right <= 412.dp && bounds.left >= 0.dp)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanCardSaysOneSongInTheSingular() {
        show(mainState().copy(grantsLeft = 1))
        compose
            .onNodeWithText("1 Song konnte nicht zum Schreiben freigegeben werden")
            .assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanCardAtTheLargestFontStaysInsideTheScreenWithAWholeButton() {
        show(mainState().copy(grantsLeft = 12), fontScale = 2f)
        val title =
            compose.onNodeWithText(
                "12 Songs konnten nicht zum Schreiben freigegeben werden",
                useUnmergedTree = true,
            )
        val button = compose.onNodeWithText("Nochmal versuchen").assertHasClickAction()
        val bounds = button.getBoundsInRoot()
        assertTrue("the button is cut off: $bounds", bounds.right <= 412.dp && bounds.left >= 0.dp)
        assertTrue(title.getBoundsInRoot().right <= 412.dp)
        // No word of the title is broken in the middle: the longest one fits its line.
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            title.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(
                results,
            )
        val layout = results.single()
        val lines =
            (0 until layout.lineCount).map {
                layout.layoutInput.text.text
                    .substring(layout.getLineStart(it), layout.getLineEnd(it))
                    .trim()
            }
        assertTrue("a word is broken: $lines", "freigegeben" in lines.joinToString(" "))
    }
}
