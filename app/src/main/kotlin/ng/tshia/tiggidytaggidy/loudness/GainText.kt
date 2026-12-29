package ng.tshia.tiggidytaggidy.loudness

import java.util.Locale
import kotlin.math.abs
import ng.tshia.tiggidytaggidy.core.TrackGain

/**
 * A track gain of [hundredths] of a decibel as the screens say it, in the [locale]'s digits: "−6.5
 * dB", "+1.2 dB". The unit reads the same in every language.
 */
fun gainText(hundredths: Int, locale: Locale = Locale.getDefault()): String {
    val size = String.format(locale, "%.1f", abs(hundredths) / HUNDREDTHS)
    val sign =
        when {
            // Rounded to nothing: a zero has no sign.
            abs(hundredths) < SAID -> ""
            hundredths < 0 -> "−"
            else -> "+"
        }
    return "$sign$size dB"
}

/** The gain as a suggestion keeps it: the hundredths of a decibel, then the peak's millionths. */
fun TrackGain.asSuggested(): String = "$gain $peak"

/** The gain [asSuggested] kept; null for a text that is none. */
fun suggestedGain(text: String): TrackGain? {
    val parts = text.split(' ')
    if (parts.size != 2) return null
    return TrackGain(parts[0].toIntOrNull() ?: return null, parts[1].toUIntOrNull() ?: return null)
}

private const val HUNDREDTHS = 100.0

/** The smallest gain that is said as another than zero, in hundredths of a decibel. */
private const val SAID = 5
