package ng.tshia.tiggidytaggidy.shell

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput

/** Matches a node whose click action carries [label], the text a screen reader says for it. */
internal fun hasClickLabel(label: String) =
    SemanticsMatcher("has click label $label") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

/**
 * Taps the corner of a row, away from its strip: the centre of a row now lies on the strip's own
 * tap target ("What the marks mean"), so a tap there would not open the song. Not the very corner:
 * rows and cards are rounded, and a touch outside the rounding does not reach them.
 */
internal fun SemanticsNodeInteraction.clickTopLeft() = performTouchInput {
    click(Offset(width / 4f, 8f))
}
