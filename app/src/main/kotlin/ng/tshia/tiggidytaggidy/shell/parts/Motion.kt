package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.unit.dp

/**
 * How far the least filled segment of a strip is filled, 0 to 1; 1 when nothing moves. Semantics
 * for tests only: a screen reader hears the strip's description, which does not change.
 */
val StripFill = SemanticsPropertyKey<Float>("StripFill")

/** Whether a row or card is shown in its "just became done" surface. For tests only. */
val Highlighted = SemanticsPropertyKey<Boolean>("Highlighted")

/** The tag of the cookie mark on a card whose song meets the bar. */
const val DONE_MARK = "done-mark"

/**
 * How far a row or card is pressed, 0 to 1, moving with the fast spatial spring (SPEC-expressive-
 * look, 13); always 0 when the system removes animations.
 */
@Composable
fun pressProgress(interaction: InteractionSource): State<Float> {
    val pressed by interaction.collectIsPressedAsState()
    return if (motionAllowed(LocalContext.current)) {
        animateFloatAsState(
            if (pressed) 1f else 0f,
            MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "press",
        )
    } else {
        rememberUpdatedState(0f)
    }
}

/** How much smaller a pressed row or card is drawn. */
const val PRESS_SHRINK = 0.02f

/** How much rounder the corners of a pressed row or card are. */
val PressCorner = 4.dp
