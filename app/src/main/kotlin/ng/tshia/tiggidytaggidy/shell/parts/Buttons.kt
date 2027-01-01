package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** How much a button weighs; the weight alone decides its look (SPEC-buttons, 1). */
enum class ButtonWeight {
    /** The option the app suggests. */
    PREFERRED,

    /** One of several that weigh the same, or a button alone in a row. */
    LEVEL,

    /** What the app cannot bring back. */
    FINAL,

    /** Opens the question before something [FINAL]; nothing happens yet. */
    ASKS,

    /** Leaving without a change. */
    QUIET,
}

/** The weight of a button, for the tests of the places (SPEC-buttons). */
val ButtonWeightKey = SemanticsPropertyKey<ButtonWeight>("ButtonWeight")

/** The two sizes of a button (SPEC-buttons, 4): [FOOT] ends a page or a sheet. */
enum class ButtonSize(val height: Dp, val font: TextUnit) {
    USUAL(48.dp, 15.sp),
    FOOT(56.dp, 16.sp),
}

/** The colours of a coloured card, which its buttons take over (SPEC-buttons, 6). */
data class CardColours(val ground: Color, val ink: Color)

/** What a button is drawn in. */
data class ButtonLook(val container: Color, val content: Color)

/** The look of a button of this [weight], on a coloured [card] or on a plain ground (null). */
fun buttonLook(weight: ButtonWeight, colors: ColorScheme, card: CardColours? = null): ButtonLook =
    when (weight) {
        ButtonWeight.PREFERRED ->
            if (card != null) ButtonLook(card.ink, card.ground)
            else ButtonLook(colors.primary, colors.onPrimary)
        ButtonWeight.LEVEL ->
            if (card != null)
                ButtonLook(card.ink.copy(alpha = SHADE).compositeOver(card.ground), card.ink)
            else ButtonLook(colors.primaryContainer, colors.onPrimaryContainer)
        ButtonWeight.FINAL -> ButtonLook(colors.error, colors.onError)
        ButtonWeight.ASKS -> ButtonLook(Color.Transparent, colors.error)
        ButtonWeight.QUIET -> ButtonLook(Color.Transparent, card?.ink ?: colors.primary)
    }

/**
 * The app's button: round ends that go to 16 dp corners while pressed. An [icon] stands before the
 * words, one [after] them says that they lead on.
 */
@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    weight: ButtonWeight,
    modifier: Modifier = Modifier,
    size: ButtonSize = ButtonSize.USUAL,
    enabled: Boolean = true,
    card: CardColours? = null,
    icon: Painter? = null,
    after: Painter? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val target = if (pressed) 16.dp else size.height / 2
    val corner by
        if (motionAllowed(LocalContext.current)) {
            animateDpAsState(target, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner")
        } else {
            rememberUpdatedState(target)
        }
    val look = buttonLook(weight, MaterialTheme.colorScheme, card)
    val bare = look.container == Color.Transparent
    val side = if (bare) 14.dp else if (size == ButtonSize.FOOT) 16.dp else 24.dp
    Button(
        onClick = onClick,
        modifier =
            modifier.semantics { this[ButtonWeightKey] = weight }.heightIn(min = size.height),
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        colors =
            if (bare) {
                // No corners to see: the ground says that it is held.
                val ground = if (pressed) look.content.copy(alpha = SHADE) else Color.Transparent
                ButtonDefaults.textButtonColors(ground, look.content)
            } else {
                ButtonDefaults.buttonColors(look.container, look.content)
            },
        contentPadding = PaddingValues(horizontal = side, vertical = 8.dp),
        interactionSource = interaction,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, Modifier.padding(end = 8.dp).size(20.dp))
        }
        Text(
            text,
            fontSize = size.font,
            lineHeight = size.font * LINE,
            fontWeight = FontWeight(650),
            textAlign = TextAlign.Center,
        )
        if (after != null) {
            Icon(after, contentDescription = null, Modifier.padding(start = 4.dp).size(18.dp))
        }
    }
}

/**
 * Two buttons that share a row (SPEC-buttons, 2 and 5): [main] right and [other] left, equally wide
 * when they weigh the same ([even]); with large letters one above the other, [main] on top.
 */
@Composable
fun ButtonPair(
    main: @Composable (Modifier) -> Unit,
    other: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    even: Boolean = false,
) {
    if (LocalDensity.current.fontScale > LARGE_LETTERS) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            main(Modifier.fillMaxWidth())
            other(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            other(if (even) Modifier.weight(1f) else Modifier)
            main(Modifier.weight(1f))
        }
    }
}

/**
 * One or two buttons at the end of a card or a dialog, as wide as their words: [main] right and
 * [other] left; with large letters, or when two long names do not fit side by side, one above the
 * other, [main] on top.
 */
@Composable
fun ButtonsAtEnd(
    main: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    other: (@Composable () -> Unit)? = null,
) {
    val large = LocalDensity.current.fontScale > LARGE_LETTERS
    Layout(
        content = {
            main()
            other?.invoke()
        },
        modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val gap = 8.dp.roundToPx()
        val buttons = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val gaps = gap * (buttons.size - 1)
        val width = constraints.maxWidth
        if (large || buttons.sumOf { it.width } + gaps > width) {
            layout(width, buttons.sumOf { it.height } + gaps) {
                var top = 0
                for (button in buttons) {
                    button.placeRelative(width - button.width, top)
                    top += button.height + gap
                }
            }
        } else {
            val height = buttons.maxOf { it.height }
            layout(width, height) {
                var end = width
                for (button in buttons) {
                    button.placeRelative(end - button.width, (height - button.height) / 2)
                    end -= button.width + gap
                }
            }
        }
    }
}

/**
 * The [words] of a row with a [button] at their end; with large letters the button goes under them,
 * because beside it a long word is broken in two. What is no button, like a tick, stays beside them
 * ([under] is false).
 */
@Composable
fun WordsAndButton(
    words: @Composable (Modifier) -> Unit,
    button: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    under: Boolean = true,
) {
    if (under && LocalDensity.current.fontScale > LARGE_LETTERS) {
        Column(modifier, Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.End) {
            words(Modifier.fillMaxWidth())
            button()
        }
    } else {
        Row(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            words(Modifier.weight(1f))
            button()
        }
    }
}

/** How much of the ink a level button's ground on a card has, and a held text button's. */
private const val SHADE = 0.12f
private const val LINE = 1.35f
private const val LARGE_LETTERS = 1.3f
