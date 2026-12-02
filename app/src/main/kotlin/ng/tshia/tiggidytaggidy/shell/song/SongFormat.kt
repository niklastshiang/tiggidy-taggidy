package ng.tshia.tiggidytaggidy.shell.song

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import ng.tshia.tiggidytaggidy.core.TimedLine

/** A lyric line as the screen lists it: its [startMs] (null: no time) and its [text]. */
data class LyricLine(val startMs: Long?, val text: String)

/**
 * The lines of a song's lyrics part: the synced lines (timed and untimed) when the song has them,
 * else the plain text split into lines, all without a time; empty when there is neither.
 */
fun lyricLines(synced: List<TimedLine>?, plain: String?): List<LyricLine> =
    when {
        synced != null -> synced.map { LyricLine(it.startMs?.toLong(), it.text) }
        plain != null -> plain.lines().filter { it.isNotBlank() }.map { LyricLine(null, it) }
        else -> emptyList()
    }

/** A line's time as "0:39.2" (minutes, seconds, tenths). */
fun formatLineTime(ms: Long): String {
    val tenths = ms / 100
    return "%d:%02d.%d".format(Locale.ROOT, tenths / 600, tenths % 600 / 10, tenths % 10)
}

/** A song's length as "5:31" (rounded to the second). */
fun formatDuration(ms: Long): String {
    val seconds = (ms + 500) / 1000
    return "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)
}

/** [hz] in kilohertz with at most one decimal, written the way [locale] writes numbers. */
fun formatKilohertz(hz: Int, locale: Locale): String =
    DecimalFormat("0.#", DecimalFormatSymbols(locale)).format(hz / 1000.0)

/**
 * The name of a file format for the song's details: the app's seven MIME types by name, anything
 * else as the MIME type itself.
 */
fun formatName(mimeType: String): String =
    when (mimeType.lowercase()) {
        "audio/mpeg" -> "MP3"
        "audio/flac" -> "FLAC"
        "audio/ogg" -> "Ogg"
        "audio/opus" -> "Opus"
        "audio/mp4" -> "MP4"
        "audio/x-m4a" -> "M4A"
        "audio/aac" -> "AAC"
        else -> mimeType
    }
