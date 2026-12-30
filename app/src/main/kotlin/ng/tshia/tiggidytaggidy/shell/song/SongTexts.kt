package ng.tshia.tiggidytaggidy.shell.song

import android.icu.text.ListFormatter
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.util.Locale
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.allSettled
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.isDamaged
import ng.tshia.tiggidytaggidy.shell.list.currentLocale
import ng.tshia.tiggidytaggidy.shell.list.formatter
import ng.tshia.tiggidytaggidy.shell.nameRes

/** The codec's name; the formats are proper names, so only "other" is a resource. */
@Composable
internal fun Codec.label(): String =
    when (this) {
        Codec.MP3 -> "MP3"
        Codec.AAC -> "AAC"
        Codec.VORBIS -> "Vorbis"
        Codec.OPUS -> "Opus"
        Codec.FLAC -> "FLAC"
        Codec.ALAC -> "ALAC"
        Codec.OTHER -> stringResource(R.string.song_codec_other)
    }

@Composable
private fun bitText(bits: Int) = pluralStringResource(R.plurals.song_unit_bit, bits, bits)

@Composable
private fun khzText(hz: Int) =
    stringResource(R.string.song_unit_khz, formatKilohertz(hz, currentLocale()))

@Composable private fun kbpsText(kbps: Int) = stringResource(R.string.song_unit_kbps, kbps)

/** "FLAC 16 bit / 44.1 kHz" or "MP3 128 kbps": the codec, then what the file reported. */
@Composable
internal fun QualityLine.text(): String {
    val rest =
        listOfNotNull(
                bitDepth?.let { bitText(it) },
                sampleRateHz?.let { khzText(it) },
                bitrateKbps?.let { kbpsText(it) },
            )
            .joinToString(" / ")
    return if (rest.isEmpty()) codec.label() else "${codec.label()} $rest"
}

/**
 * The word of the quality card's headline: the light's word, except for a red light that says
 * damaged (SPEC-standings 16): then it is "Damaged", as the row, the strip and the legend say. A
 * file that is not measured yet has no light's word (SPEC-song-status 7).
 */
@Composable
internal fun QualityView.word(): String =
    when {
        awaitsMeasuring -> stringResource(R.string.song_quality_not_measured)
        isDamaged(light, reasons) -> stringResource(R.string.song_quality_damaged)
        else -> light.word()
    }

/** The word of a light: Good, OK or Low. */
@Composable
internal fun Light.word(): String =
    stringResource(
        when (this) {
            Light.GREEN -> R.string.song_quality_good
            Light.YELLOW -> R.string.song_quality_ok
            Light.RED -> R.string.song_quality_low
        },
    )

/**
 * What the lyrics card says: the counts, `pipeline`'s state, or what kind of lyrics the file has.
 */
@Composable
internal fun LyricsView.text(): String {
    val locale = currentLocale()
    val line = line
    return when {
        line != null -> line.cardText(locale)
        kind == LyricsStatus.SYNCED && synced != null ->
            pluralStringResource(
                R.plurals.song_lyrics_counts,
                synced.size,
                synced.size,
                synced.count { it.startMs != null },
            )
        kind == LyricsStatus.INSTRUMENTAL -> stringResource(R.string.song_lyrics_instrumental)
        kind == LyricsStatus.PLAIN || kind == LyricsStatus.SYNCED ->
            stringResource(R.string.song_lyrics_plain)
        else -> stringResource(R.string.song_lyrics_none)
    }
}

@Composable
private fun LyricsLine.cardText(locale: Locale): String =
    when (this) {
        LyricsLine.WaitingForAlignment -> stringResource(R.string.song_lyrics_waiting)
        is LyricsLine.NothingFound ->
            askedAgainOn?.let {
                stringResource(
                    R.string.song_lyrics_nothing_again,
                    it.format(formatter("dMMM", locale)),
                )
            } ?: stringResource(R.string.song_lyrics_nothing)
        LyricsLine.Failed -> stringResource(R.string.song_lyrics_failed)
        LyricsLine.Queued -> stringResource(R.string.song_lyrics_queued)
        LyricsLine.TakenBack -> stringResource(R.string.song_lyrics_taken_back)
        LyricsLine.OwnWaiting -> stringResource(R.string.own_text_waiting)
        LyricsLine.OwnMisfit -> stringResource(R.string.own_text_misfit)
        LyricsLine.OwnCannot -> stringResource(R.string.own_text_cannot)
    }

/**
 * "6 of 7 · meets the bar · cover declined by you" (what [marks] say, in this order, SPEC-standings
 * 5): the count of the items met; what waits for the owner's answer, and then nothing else; "meets
 * the bar" when every item is met or declined; the declined items by name; low quality or one that
 * is not measured yet; what no version can fill. "Meets the bar" is only [spoken]: on the screen
 * the mark beside the line says it (SPEC-song-status 3).
 */
@Composable
internal fun barSummary(marks: List<Mark>, waiting: Int = 0, spoken: Boolean = true): String {
    val locale = currentLocale()
    val met = marks.count { it.state == MarkState.MET }
    val count = stringResource(R.string.song_bar_count, met, marks.size)
    // What waits for the owner's answer is not met yet (SPEC-suggestions 15).
    if (waiting > 0) {
        return "$count · " + pluralStringResource(R.plurals.song_bar_waiting, waiting, waiting)
    }
    @Composable
    fun names(state: MarkState) =
        marks.filter { it.state == state }.map { it.item }.map { stringResource(it.nameRes) }
    val declined = names(MarkState.DECLINED)
    val stuck = names(MarkState.MISSING_NOT_FILLABLE)
    val parts = mutableListOf(count)
    if (spoken && marks.allSettled()) {
        parts += stringResource(R.string.song_bar_meets)
    }
    if (declined.isNotEmpty()) {
        parts +=
            pluralStringResource(
                R.plurals.song_bar_declined,
                declined.size,
                ListFormatter.getInstance(locale).format(declined),
            )
    }
    if (marks.any { it.state == MarkState.LOW_QUALITY }) {
        parts += stringResource(R.string.song_bar_low_quality)
    }
    if (marks.any { it.state == MarkState.DAMAGED }) {
        parts += stringResource(R.string.song_bar_damaged)
    }
    if (marks.any { it.state == MarkState.NOT_MEASURED }) {
        parts += stringResource(R.string.song_bar_not_measured)
    }
    if (stuck.isNotEmpty()) {
        parts +=
            pluralStringResource(
                R.plurals.song_bar_unfillable,
                stuck.size,
                ListFormatter.getInstance(locale).format(stuck),
            )
    }
    return parts.joinToString(" · ")
}

/** The channel count in words: "2 (stereo)". */
@Composable
internal fun channelsText(channels: Int?): String =
    when (channels) {
        null -> stringResource(R.string.song_fact_unknown)
        1 -> stringResource(R.string.song_channels_mono)
        2 -> stringResource(R.string.song_channels_stereo)
        else -> channels.toString()
    }

/** The details the quality card unfolds to, as label and value pairs in the drawing's order. */
@Composable
internal fun FileDetails.facts(): List<Pair<String, String>> {
    val unknown = stringResource(R.string.song_fact_unknown)
    val size = Formatter.formatShortFileSize(LocalContext.current, sizeBytes)
    return listOf(
        stringResource(R.string.song_fact_format) to formatName(format),
        stringResource(R.string.song_fact_codec) to codec.label(),
        stringResource(R.string.song_fact_bitrate) to
            (bitrateKbps?.let { kbpsText(it) } ?: unknown),
        stringResource(R.string.song_fact_sample_rate) to
            (sampleRateHz?.let { khzText(it) } ?: unknown),
        stringResource(R.string.song_fact_bit_depth) to (bitDepth?.let { bitText(it) } ?: unknown),
        stringResource(R.string.song_fact_channels) to channelsText(channels),
        stringResource(R.string.song_fact_duration) to formatDuration(durationMs),
        stringResource(R.string.song_fact_size) to size,
        stringResource(R.string.song_fact_path) to path,
    )
}

/** The day of [epochMs] as the undo card names it: "Dec 3, 2026", "3. Dez. 2026". */
@Composable
internal fun undoDate(epochMs: Long): String =
    java.time.Instant.ofEpochMilli(epochMs)
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalDate()
        .format(formatter("dMMMy", currentLocale()))

/**
 * What the undo card says about the last "Take back change"; a take back is told with the date of
 * the step it took back ([stepAt]), so null when it has none to name.
 */
@Composable
internal fun TakeBackResult.text(stepAt: Long?): String? =
    when (this) {
        TakeBackResult.TAKEN_BACK ->
            stepAt?.let { stringResource(R.string.song_undo_done, undoDate(it)) }
        TakeBackResult.CHANGED_OUTSIDE -> stringResource(R.string.song_undo_changed)
        TakeBackResult.NO_ROOM -> stringResource(R.string.song_undo_no_room)
        TakeBackResult.BUSY -> stringResource(R.string.song_undo_busy)
        TakeBackResult.FAILED,
        TakeBackResult.NOTHING -> stringResource(R.string.song_undo_failed)
    }
