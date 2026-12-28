package ng.tshia.tiggidytaggidy.shell

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/** Every text on the screen is drawn whole: not too high, not too wide, no word broken in two. */
internal fun SemanticsNodeInteractionsProvider.assertNothingCut() {
    val texts =
        onAllNodes(
                SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
                useUnmergedTree = true,
            )
            .fetchSemanticsNodes()
    assertTrue(texts.isNotEmpty())
    for (node in texts) {
        val results = mutableListOf<TextLayoutResult>()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val layout = results.single()
        val text = layout.layoutInput.text.text
        assertFalse("\"$text\" is too high", layout.didOverflowHeight)
        for (line in 0 until layout.lineCount) {
            // Its width, not its end: a centred text is laid out here in the room it could have
            // had.
            val width = layout.getLineRight(line) - layout.getLineLeft(line)
            val room = layout.size.width
            // One pixel: the ends of a centred line are rounded, each by itself.
            assertTrue("\"$text\" is too wide: $width in $room", width <= room + 1)
            val end = layout.getLineEnd(line)
            val broken = end < text.length && text[end - 1].isLetter() && text[end].isLetter()
            assertFalse("\"$text\" is broken inside a word", broken)
        }
    }
}
