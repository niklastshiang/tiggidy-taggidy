package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.breaksAWord

/** A page's colours: the ground, three lights that drift over it, and the text's. */
internal class WrapLook(
    val ground: Color,
    val first: Color,
    val second: Color,
    val third: Color,
    val ink: Color,
) {
    /** Whether the text is dark, and so the signs of the status bar over the page. */
    val darkInk: Boolean
        get() = ink != Color.White
}

internal fun lookOf(page: WrapPage): WrapLook =
    when (page) {
        WrapPage.OPENING -> look(0xFF12063B, 0xFFD81B7A, 0xFF6A2BFF, 0xFFC94A17, 0xFFFFFFFF)
        WrapPage.NEW_SONGS -> look(0xFFFF7A45, 0xFFFFC24D, 0xFFFF4F86, 0xFFFF9A3C, 0xFF2B0018)
        WrapPage.HOURS -> look(0xFF0B1042, 0xFF4A1F9E, 0xFF0B1042, 0xFF8A1F8F, 0xFFFFFFFF)
        WrapPage.ACTS -> look(0xFFFFB4D2, 0xFFFFD36B, 0xFFFF9EC7, 0xFFFFC38A, 0xFF45002B)
        WrapPage.SOUND -> look(0xFF3A0A5E, 0xFFA01F86, 0xFF5A14A0, 0xFFC2257A, 0xFFFFFFFF)
        WrapPage.PULSE -> look(0xFFFFD23F, 0xFFFF8F3A, 0xFFFFE37A, 0xFFFFAB3F, 0xFF3A0F00)
        WrapPage.DECADES -> look(0xFF0A2F9C, 0xFF0B6FB0, 0xFF3B2BC4, 0xFF0A4FB8, 0xFFFFFFFF)
        WrapPage.STUDIO -> look(0xFFA8FF9A, 0xFF4BE3B4, 0xFFD8FF8A, 0xFF6DF0C8, 0xFF00361F)
        WrapPage.TOUR -> look(0xFF1A0B2E, 0xFFA01F45, 0xFF4A1470, 0xFFC42A45, 0xFFFFFFFF)
        WrapPage.FINALE -> look(0xFF2B0A57, 0xFFD81B7A, 0xFF5B1FD1, 0xFF0B6FB0, 0xFFFFFFFF)
    }

private fun look(ground: Long, first: Long, second: Long, third: Long, ink: Long) =
    WrapLook(Color(ground), Color(first), Color(second), Color(third), Color(ink))

/** The ground of a page with its three lights, each on its own slow way. */
internal fun Modifier.wrapGround(look: WrapLook, clock: StoryClock): Modifier = drawBehind {
    drawRect(
        Brush.linearGradient(
            listOf(look.ground, look.second),
            start = Offset(size.width * 0.3f, 0f),
            end = Offset(size.width * 0.7f, size.height),
        ),
    )
    fun light(color: Color, x: Float, y: Float, period: Int, back: Boolean) {
        val sway = clock.sway(period).let { if (back) 1 - it else it }
        val away = size.width * 0.29f
        val center =
            Offset(size.width * x + away * (sway - 0.4f), size.height * y + away * (sway - 0.35f))
        val radius = size.width * (0.86f + 0.2f * sway)
        drawCircle(
            Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius),
            radius,
            center,
        )
    }
    light(look.first, 0.97f, 0.83f, 28_000, back = false)
    light(look.second, 0.15f, 0.6f, 38_000, back = true)
    light(look.third, 1.07f, 0.07f, 46_000, back = false)
}

/** Comes in from below as the [index]th thing of the page. */
internal fun Modifier.comesIn(clock: StoryClock, index: Int): Modifier = graphicsLayer {
    val entered = clock.entered(index)
    alpha = entered.coerceIn(0f, 1f)
    translationY = (1 - entered) * 36.dp.toPx()
}

/** Grows out of its middle as the [index]th thing of the page. */
internal fun Modifier.popsUp(clock: StoryClock, index: Int): Modifier = graphicsLayer {
    val entered = clock.entered(index, step = 110, duration = 800).coerceAtLeast(0f)
    scaleX = entered
    scaleY = entered
}

/** Floats a little up and down, each [index] at its own pace. */
internal fun Modifier.floats(clock: StoryClock, index: Int): Modifier = graphicsLayer {
    val sway = clock.sway(8_000 + index * 1_400)
    translationX = (sway - 0.5f) * 11.dp.toPx()
    translationY = (0.5f - sway) * 16.dp.toPx()
}

internal fun wrapStyle(size: TextUnit, weight: Int, tight: Boolean = false) =
    TextStyle(
        fontFamily = WrapFamily,
        fontSize = size,
        lineHeight = size * (if (tight) 1f else 1.35f),
        fontWeight = FontWeight(weight),
        letterSpacing = if (tight) (-0.025).em else 0.em,
    )

/** The small line over a page's title. */
@Composable
internal fun Kick(text: String, look: WrapLook, modifier: Modifier = Modifier) =
    Text(text, modifier, color = look.ink, style = wrapStyle(17.sp, 800))

@Composable
internal fun Body(text: String, look: WrapLook, modifier: Modifier = Modifier) =
    Text(text, modifier, color = look.ink, style = wrapStyle(17.sp, 700))

/** "Did you know?" under a page's numbers, or nothing (SPEC-did-you-know 3, 8). */
@Composable
internal fun Fact(fact: WrapFact?, scene: WrapScene) {
    if (fact == null) return
    val ink = scene.look.ink
    Column(
        Texts.padding(top = 16.dp)
            .comesIn(scene.clock, LAST_IN)
            .drawBehind {
                val x = 2.dp.toPx()
                drawLine(ink, Offset(x, x), Offset(x, size.height - x), 2 * x, StrokeCap.Round)
            }
            .padding(start = 16.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(stringResource(R.string.wrap_fact_title), color = ink, style = wrapStyle(15.sp, 1000))
        Text(stringResource(fact.text), color = ink, style = wrapStyle(15.sp, 700))
    }
}

/** After everything else on its page. */
private const val LAST_IN = 12

/** A page's title: the largest of [sizes] in which no word breaks and [lines] are enough. */
@Composable
internal fun Title(
    text: String,
    look: WrapLook,
    modifier: Modifier = Modifier,
    sizes: List<TextUnit> = TitleSizes,
    lines: Int = 3,
    weight: Int = 900,
) = FitText(text, look.ink, sizes, weight, lines, modifier.semantics { heading() })

private val TitleSizes = listOf(34.sp, 30.sp, 26.sp, 22.sp)

/** [text] in the largest of [sizes] that fits, in the last one with an ellipsis if none does. */
@Composable
internal fun FitText(
    text: String,
    color: Color,
    sizes: List<TextUnit>,
    weight: Int,
    lines: Int,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val style = { size: TextUnit -> wrapStyle(size, weight, tight = true) }
        val size =
            sizes.firstOrNull {
                val layout =
                    measurer.measure(
                        text,
                        style(it),
                        maxLines = lines,
                        constraints = Constraints(maxWidth = constraints.maxWidth),
                    )
                !layout.hasVisualOverflow && !layout.breaksAWord() && !layout.breaksAtAHyphen()
            } ?: sizes.last()
        Text(
            text,
            color = color,
            style = style(size),
            textAlign = align,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Whether a line ends at a hyphen, as "Wrap-Up" would. */
private fun TextLayoutResult.breaksAtAHyphen(): Boolean =
    (0 until lineCount - 1).any { layoutInput.text.text[getLineEnd(it) - 1] == '-' }

/** A large number that is counted up; a screen reader hears [spoken] at once. */
@Composable
internal fun BigNumber(
    n: Int,
    spoken: String,
    look: WrapLook,
    clock: StoryClock,
    words: WrapWords,
    modifier: Modifier = Modifier,
    sizes: List<TextUnit> = NumberSizes,
) {
    val now by remember(clock, n) { derivedStateOf { clock.count(n) } }
    // Sized for the whole number, so that it does not jump while it grows.
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.clearAndSetSemantics { contentDescription = spoken }) {
        val size =
            sizes.firstOrNull {
                measurer.measure(words.number(n), wrapStyle(it, 1000, tight = true)).size.width <=
                    constraints.maxWidth
            } ?: sizes.last()
        Text(
            words.number(now),
            color = look.ink,
            style = wrapStyle(size, 1000, tight = true).copy(letterSpacing = (-0.05).em),
            maxLines = 1,
            softWrap = false,
        )
    }
}

private val NumberSizes = listOf(124.sp, 100.sp, 80.sp, 64.sp)
