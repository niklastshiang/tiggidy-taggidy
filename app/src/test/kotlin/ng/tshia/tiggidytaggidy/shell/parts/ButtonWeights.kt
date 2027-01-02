package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert

/** The button has this [weight] (SPEC-buttons 1), which decides its colours. */
fun SemanticsNodeInteraction.assertWeight(weight: ButtonWeight): SemanticsNodeInteraction =
    assert(SemanticsMatcher.expectValue(ButtonWeightKey, weight))
