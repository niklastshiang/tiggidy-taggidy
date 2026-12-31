package ng.tshia.tiggidytaggidy.shell.parts

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.theme.LocalNunito

/** The sizes a hero title tries, largest first (SPEC-expressive-look, 1). */
internal val HeroSteps: List<TextUnit> = listOf(45.sp, 40.sp, 34.sp)

private val InnerCorner = 6.dp

/** The corners of one segmented row: [top] and [bottom], each for both of its sides. */
data class RowCorners(val top: Dp, val bottom: Dp)

/**
 * The corners of row [index] of [count] in a group of segmented rows (SPEC-expressive-look, 3):
 * [outer] where the group begins and ends, 6 dp between rows.
 */
fun segmentedCorners(index: Int, count: Int, outer: Dp = 28.dp): RowCorners =
    RowCorners(
        top = if (index == 0) outer else InnerCorner,
        bottom = if (index == count - 1) outer else InnerCorner,
    )

/** [segmentedCorners] as a shape. */
fun segmentedShape(index: Int, count: Int, outer: Dp = 28.dp): Shape =
    segmentedCorners(index, count, outer).let {
        RoundedCornerShape(it.top, it.top, it.bottom, it.bottom)
    }

/**
 * Whether animations may run (SPEC-expressive-look, 7): not when the system's "remove animations"
 * is on, which sets the animator duration scale to 0.
 */
fun motionAllowed(context: Context): Boolean =
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) > 0f

/**
 * A screen's title as hero type: in `primary`, on at most two lines, in the largest of [steps] that
 * fits the width without a word broken in two; when none does, the largest that fits; when none
 * fits, the smallest with an ellipsis. The title of an [explicit] song has the "E" behind its last
 * word, and a title that does not fit is cut before it.
 */
@Composable
fun HeroText(
    text: String,
    modifier: Modifier = Modifier,
    steps: List<TextUnit> = HeroSteps,
    weight: Int = 800,
    explicit: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val spoken = stringResource(R.string.explicit_mark)
    val measurer = rememberTextMeasurer()
    val family = LocalNunito.current
    BoxWithConstraints(modifier) {
        val style = { size: TextUnit ->
            TextStyle(
                fontSize = size,
                lineHeight = size * HERO_LINE,
                fontWeight = FontWeight(weight),
                fontFamily = family,
                letterSpacing = (-0.02).em,
            )
        }
        val titled = { title: String ->
            if (explicit) withMark(title, spoken) else AnnotatedString(title)
        }
        val measured = { title: String, size: TextUnit ->
            val whole = titled(title)
            measurer.measure(
                whole,
                style(size),
                maxLines = HERO_LINES,
                constraints = Constraints(maxWidth = constraints.maxWidth),
                placeholders =
                    if (explicit) {
                        val start = whole.length - spoken.length
                        listOf(AnnotatedString.Range(markPlace(size), start, whole.length))
                    } else {
                        emptyList()
                    },
            )
        }
        // Too tall for two lines: the next size down.
        val fits = { title: String, size: TextUnit -> !measured(title, size).didOverflowHeight }
        val fitting =
            steps.firstOrNull {
                val layout = measured(text, it)
                !layout.didOverflowHeight && !layout.breaksAWord()
            } ?: steps.firstOrNull { fits(text, it) }
        val size = fitting ?: steps.last()
        val cut = fitting == null && explicit
        Text(
            titled(if (cut) cutToFit(text) { fits(it, size) } else text),
            Modifier.semantics {
                heading()
                // A screen reader still reads the whole title.
                if (cut) contentDescription = titled(text).text
            },
            color = colors.primary,
            style = style(size),
            maxLines = HERO_LINES,
            overflow = TextOverflow.Ellipsis,
            inlineContent =
                mapOf(
                    MARK to
                        InlineTextContent(markPlace(size)) {
                            // The title itself says it.
                            ExplicitMark(
                                size * MARK_SIZE,
                                colors.primary,
                                colors.background,
                                spoken = null,
                            )
                        },
                ),
        )
    }
}

/** Whether a line ends inside a word. */
internal fun TextLayoutResult.breaksAWord(): Boolean {
    val text = layoutInput.text.text
    return (0 until lineCount - 1).any {
        val end = getLineEnd(it)
        end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter()
    }
}

/** [title] with the place of the "E" behind its last word, on the same line as that word. */
private fun withMark(title: String, spoken: String): AnnotatedString = buildAnnotatedString {
    append(title)
    append('\u00A0')
    appendInlineContent(MARK, spoken)
}

private fun markPlace(size: TextUnit) =
    Placeholder(size * MARK_SIZE, size * MARK_SIZE, PlaceholderVerticalAlign.TextCenter)

/** The longest start of [text] that [fits] with an ellipsis. */
internal fun cutToFit(text: String, fits: (String) -> Boolean): String {
    fun start(length: Int): String {
        // Not between the two halves of one character.
        val whole = if (length > 0 && text[length - 1].isHighSurrogate()) length - 1 else length
        return text.take(whole).trimEnd() + "…"
    }
    var (low, high) = 0 to text.length
    while (low < high) {
        val middle = (low + high + 1) / 2
        if (fits(start(middle))) low = middle else high = middle - 1
    }
    return start(low)
}

private const val MARK = "explicit"
private const val MARK_SIZE = 0.67f

private const val HERO_LINES = 2
private const val HERO_LINE = 1.12f

/**
 * A card's main action (SPEC-expressive-look, 4): 56 dp high with 28 dp corners that go to 16 dp
 * while pressed.
 */
@Composable
fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
    icon: Painter? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val target = if (pressed) 16.dp else 28.dp
    val corner by
        if (motionAllowed(LocalContext.current)) {
            animateDpAsState(target, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner")
        } else {
            rememberUpdatedState(target)
        }
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp),
        shape = RoundedCornerShape(corner),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        contentPadding = PaddingValues(horizontal = 26.dp),
        interactionSource = interaction,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, Modifier.padding(end = 8.dp).size(20.dp))
        }
        Text(text, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight(650))
    }
}
