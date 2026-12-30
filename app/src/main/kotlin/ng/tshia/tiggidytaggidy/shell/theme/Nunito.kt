package ng.tshia.tiggidytaggidy.shell.theme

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
 * The app's font (SPEC-rounder-font). The theme gives it to every text; a text style built from
 * scratch, outside the theme's styles, names it itself, or it is measured in another font than it
 * is drawn in.
 */
val Nunito: FontFamily = FontFamily(NunitoWeights.map(::nunito))

/**
 * Nunito in [weight]. The place on the file's axis has to be named: without it Compose draws the
 * file's own default, its thinnest weight.
 */
private fun nunito(weight: Int): Font =
    Font(
        R.font.nunito,
        FontWeight(weight),
        FontStyle.Normal,
        FontLoadingStrategy.Blocking,
        FontVariation.Settings(FontVariation.weight(weight)),
    )
