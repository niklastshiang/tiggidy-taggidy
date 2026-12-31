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
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsPropertyKey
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
        ButtonWeight.LEVEL -> ButtonLook(colors.primaryContainer, colors.onPrimaryContainer)
        ButtonWeight.FINAL -> ButtonLook(colors.error, colors.onError)
        ButtonWeight.ASKS -> ButtonLook(Color.Transparent, colors.error)
        ButtonWeight.QUIET -> ButtonLook(Color.Transparent, card?.ink ?: colors.primary)
    }

/** The app's button: round ends that go to 16 dp corners while pressed. */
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
    val quiet = weight == ButtonWeight.QUIET
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = size.height),
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        colors =
            if (quiet) ButtonDefaults.textButtonColors(contentColor = look.content)
            else ButtonDefaults.buttonColors(look.container, look.content),
        contentPadding = PaddingValues(horizontal = if (quiet) 14.dp else 24.dp, vertical = 8.dp),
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
    }
}

/**
 * Two buttons that share a row (SPEC-buttons, 2 and 5): [main] right and [other] left, equally wide
 * when they are [level]; with large letters one above the other, [main] on top.
 */
@Composable
fun ButtonPair(
    main: @Composable (Modifier) -> Unit,
    other: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    level: Boolean = false,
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
            other(if (level) Modifier.weight(1f) else Modifier)
            main(Modifier.weight(1f))
        }
    }
}

private const val LINE = 1.35f
private const val LARGE_LETTERS = 1.3f

/**
 * One or two buttons at the end of a card or a dialog, as wide as their words: [main] right and
 * [other] left; with large letters one above the other, [main] on top.
 */
@Composable
fun ButtonsAtEnd(
    main: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    other: (@Composable () -> Unit)? = null,
) {
    Row(modifier) {
        main()
        other?.invoke()
    }
}
