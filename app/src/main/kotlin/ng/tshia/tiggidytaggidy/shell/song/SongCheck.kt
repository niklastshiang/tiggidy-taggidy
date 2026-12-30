package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.Reason
import ng.tshia.tiggidytaggidy.shell.RED_DAMAGE_PLACES
import ng.tshia.tiggidytaggidy.shell.isDamaged
import ng.tshia.tiggidytaggidy.shell.list.currentLocale

/** One line the song view says about the deep check (SPEC-quality-check, rules 2, 3 and 7). */
internal sealed interface CheckFinding {
    /** The spectrum ends at [hz], as an MP3 at [likeKbps] kbit/s does. */
    data class Cutoff(val hz: Int, val likeKbps: Int) : CheckFinding

    data class Damaged(val places: Int) : CheckFinding

    data object Unreadable : CheckFinding

    data object NoneFound : CheckFinding

    data object NoneFoundUnmeasured : CheckFinding

    data object NotYet : CheckFinding

    data object CannotBeChecked : CheckFinding

    /** The grey card: its headline says that it is not measured, this line when it will be. */
    data object AtTheCharger : CheckFinding
}

/**
 * The cutoff that reads "typical of" (red): the reason names the MP3 bitrate its edge is typical
 * of, and the core gives 128 for its red rule and 192 for its yellow one; this only tells the two
 * apart, the thresholds stay in the core.
 */
private const val TYPICAL_LIKE_KBPS = 128

/**
 * The lines the deep check gives for this song, each finding on its own: what the core's reasons
 * name (cutoff, damage, unreadable) in their order, else the state of the check.
 */
internal fun QualityView.checkFindings(): List<CheckFinding> {
    if (awaitsMeasuring) return listOf(CheckFinding.AtTheCharger)
    if (cannotBeChecked) return listOf(CheckFinding.CannotBeChecked)
    val checked = deepCheck as? DeepCheck.Checked ?: return listOf(CheckFinding.NotYet)
    // A red light for damage says it in one sentence of its own (`cannotChange`): the findings that
    // only say the same (unreadable, ten or more damaged places) stay out of the card.
    val sayingItAlready = cannotChange() == R.string.song_quality_damaged_cannot_change
    val found = reasons.mapNotNull {
        when (it) {
            is Reason.LowCutoff -> CheckFinding.Cutoff(it.hz.toInt(), it.likeKbps.toInt())
            is Reason.Damaged ->
                if (sayingItAlready && it.places >= RED_DAMAGE_PLACES) null
                else CheckFinding.Damaged(it.places.toInt())
            Reason.Unreadable -> if (sayingItAlready) null else CheckFinding.Unreadable
            else -> null
        }
    }
    if (found.isEmpty() && sayingItAlready) return emptyList()
    return found.ifEmpty {
        listOf(
            // A Vorbis file's cutoff is not measured by design (SPEC-quality-check, rule 7).
            if (checked.cutoffHz == null && details.codec != Codec.VORBIS)
                CheckFinding.NoneFoundUnmeasured
            else CheckFinding.NoneFound,
        )
    }
}

/**
 * What the app cannot change about a red light (SPEC-standings 17): the damaged variant for ten or
 * more damaged places and for a file that cannot be read, the low-quality one for any other red.
 * Null for green and yellow.
 */
internal fun QualityView.cannotChange(): Int? {
    if (light != Light.RED) return null
    return if (isDamaged(light, reasons)) R.string.song_quality_damaged_cannot_change
    else R.string.song_quality_cannot_change
}

/** The line's words. */
@Composable
internal fun CheckFinding.text(): String =
    when (this) {
        is CheckFinding.Cutoff ->
            stringResource(
                if (likeKbps <= TYPICAL_LIKE_KBPS) R.string.song_check_cutoff_red
                else R.string.song_check_cutoff_yellow,
                formatCutoffKilohertz(hz, currentLocale()),
                likeKbps,
            )
        is CheckFinding.Damaged ->
            pluralStringResource(R.plurals.song_check_damaged, places, places)
        CheckFinding.Unreadable -> stringResource(R.string.song_check_unreadable)
        CheckFinding.NoneFound -> stringResource(R.string.song_check_none)
        CheckFinding.NoneFoundUnmeasured -> stringResource(R.string.song_check_none_unmeasured)
        CheckFinding.NotYet -> stringResource(R.string.song_check_not_yet)
        CheckFinding.CannotBeChecked -> stringResource(R.string.song_check_cannot)
        CheckFinding.AtTheCharger -> stringResource(R.string.song_check_at_the_charger)
    }

/** [hz] in kilohertz with exactly one decimal, written the way [locale] writes numbers. */
fun formatCutoffKilohertz(hz: Int, locale: Locale): String =
    DecimalFormat("0.0", DecimalFormatSymbols(locale))
        .apply { roundingMode = RoundingMode.HALF_UP }
        .format(hz / 1000.0)
