package ng.tshia.tiggidytaggidy.shell.wrapup

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.screenLocale

/** The weights the pages use (`NunitoTest` reads the sources for others). */
internal val WrapWeights = listOf(700, 800, 900, 1000)

/**
 * Nunito in the heavy weights of the pages. They are pictures: the setting for the thickness of the
 * app's texts does not change them.
 */
internal val WrapFamily: FontFamily =
    FontFamily(
        WrapWeights.map {
            Font(
                R.font.nunito,
                FontWeight(it),
                FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(it)),
            )
        },
    )

/** The words of the pages in the screen's language and with the phone's clock. */
@Composable
internal fun rememberWrapWords(): WrapWords {
    val context: Context = LocalContext.current
    val locale = screenLocale
    val hours24 = DateFormat.is24HourFormat(context)
    return remember(locale, hours24) {
        WrapWords(locale, hours24, DateFormat.getBestDateTimePattern(locale, "dMMMM"))
    }
}
