package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import ng.tshia.tiggidytaggidy.R

/** The test tag of the "E". */
internal const val EXPLICIT_MARK = "explicit-mark"

/**
 * The "E" behind an explicit song's title (SPEC-explicit 3): a box [size] high that grows with the
 * text, the letter in [content] on [container]. A screen reader says [spoken] where it stands, and
 * nothing when that is null.
 */
@Composable
internal fun ExplicitMark(
    size: TextUnit,
    container: Color,
    content: Color,
    spoken: String? = stringResource(R.string.explicit_mark),
) {
    Box(
        Modifier.size(with(LocalDensity.current) { size.toDp() })
            .background(container, RoundedCornerShape(percent = 26))
            .clearAndSetSemantics {
                if (spoken != null) text = AnnotatedString(spoken)
                testTag = EXPLICIT_MARK
            },
        Alignment.Center,
    ) {
        Text(
            "E",
            color = content,
            fontSize = size * LETTER,
            lineHeight = size,
            fontWeight = FontWeight(800),
            letterSpacing = 0.em,
        )
    }
}

private const val LETTER = 0.67f
