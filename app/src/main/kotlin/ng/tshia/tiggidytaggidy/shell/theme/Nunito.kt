package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import ng.tshia.tiggidytaggidy.R

/**
 * Every weight a screen asks for. The file holds all of them on one axis, but Compose draws only
 * the weights a family lists and takes the nearest one for any other.
 */
internal val NunitoWeights: List<Int> =
    listOf(400, 500, 550, 600, 650, 680, 700, 720, 750, 760, 780, 800, 820, 850)

/**
 * How thick the app's texts are drawn (SPEC-rounder-font 5): every weight the screens ask for,
 * moved along the font's axis so that titles stay thicker than the text below them.
 */
enum class TextThickness(drawn: (Int) -> Int) {
    LIGHT({ it - 100 }),
    MEDIUM({ it }),

    /**
     * 200 more for plain text (400), because the font hardly grows up to 500; evenly less from
     * there to 100 more for the heaviest title (850), because the axis ends at 1000.
     */
    BOLD({ it + 200 - (it - 400) * 100 / 450 });

    /** The app's font, Nunito, in this thickness. */
    val family: FontFamily = FontFamily(NunitoWeights.map { nunito(it, drawn(it)) })

    companion object {
        /** The thickness before the owner chooses one. */
        val DEFAULT = MEDIUM
    }
}

/**
 * Nunito for the texts that ask for [weight], drawn at [drawn] on the file's axis. The place on the
 * axis has to be named: without it Compose draws the file's own default, its thinnest weight.
 */
private fun nunito(weight: Int, drawn: Int): Font =
    Font(
        R.font.nunito,
        FontWeight(weight),
        FontStyle.Normal,
        FontLoadingStrategy.Blocking,
        FontVariation.Settings(FontVariation.weight(drawn)),
    )

/**
 * The app's font in the chosen thickness. The theme gives it to every text; a text style built from
 * scratch, outside the theme's styles, takes it from here, or it is measured in another font than
 * it is drawn in.
 */
val LocalNunito: ProvidableCompositionLocal<FontFamily> = staticCompositionLocalOf {
    TextThickness.DEFAULT.family
}
