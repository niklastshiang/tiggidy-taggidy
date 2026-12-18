package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.LookedUp
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Where a text's width decides the layout (CLAUDE.md, lesson of 2026-12-03): on a narrow screen at
 * twice the font size, in German, the menu button stays clear of the back button and on the screen,
 * the small sign stands beside the card's title and inside the card, and the longest note fits the
 * screen's width. Native graphics, so that the text is measured as on the phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w320dp-h2400dp-xhdpi")
class SongLookupLayoutTest : SongSuggestionsBase() {
    private fun inside(inner: DpRect, outer: DpRect) =
        inner.left >= outer.left &&
            inner.right <= outer.right &&
            inner.top >= outer.top &&
            inner.bottom <= outer.bottom

    private fun apart(a: DpRect, b: DpRect) =
        a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top

    @Test
    fun theMenuButtonIsOnTheScreenAndClearOfTheBackButtonAtDoubleFontSize() {
        lookup = { LookedUp.NothingToSuggest }
        show(fontScale = 2f)
        val screen = compose.onRoot().getBoundsInRoot()
        val menu = compose.onNodeWithTag(SONG_MORE).getBoundsInRoot()
        val back = compose.onNodeWithContentDescription("Zurück").getBoundsInRoot()
        assertTrue("menu $menu on $screen", inside(menu, screen))
        assertTrue("menu $menu and back $back apart", apart(menu, back))
    }

    @Test
    fun theSignStandsBesideTheTitleInsideTheCardAtDoubleFontSize() {
        waiting += listOf(year())
        settings = SettingsSnapshot(writeMode = WriteMode.AUTOMATIC)
        show(fontScale = 2f)
        val card = compose.onNodeWithTag(SUGGESTIONS_CARD).getBoundsInRoot()
        val sign = compose.onNodeWithTag(SUGGESTIONS_SIGN).getBoundsInRoot()
        val title = compose.onNodeWithText("Vorschläge").getBoundsInRoot()
        assertTrue("sign $sign inside card $card", inside(sign, card))
        assertTrue("sign $sign clear of title $title", apart(sign, title))
        assertTrue("the sign is not squeezed: $sign", sign.right - sign.left >= 20.dp)
    }

    @Test
    fun theLongestNoteFitsTheScreenAtDoubleFontSize() {
        lookup = { LookedUp.Busy }
        show(fontScale = 2f)
        compose.onNodeWithTag(SONG_MORE).performClick()
        compose.onNodeWithTag(SONG_LOOK).performClick()
        compose.waitForIdle()
        controller.lookJob?.let { runBlocking { it.join() } }
        compose.waitForIdle()
        val screen = compose.onRoot().getBoundsInRoot()
        val note = compose.onNodeWithTag(SONG_LOOK_NOTE).getBoundsInRoot()
        assertTrue("note $note on $screen", inside(note, screen))
        // The sentence is not cut: it takes the height that its lines need (more than one line).
        assertTrue("note $note is several lines high", note.bottom - note.top > 90.dp)
    }
}
