package ng.tshia.tiggidytaggidy.library

import android.content.res.Resources
import android.net.Uri
import androidx.annotation.PluralsRes
import ng.tshia.tiggidytaggidy.R

/** Why a song is in a run, in the order the card names them (SPEC-why-again 3). */
enum class RunReason(@PluralsRes val text: Int) {
    /** The app has not worked on the song before. */
    FIRST_TIME(R.plurals.run_reason_first),

    /** LRCLIB had no lyrics, and the day to ask again is here. */
    LYRICS_AGAIN(R.plurals.run_reason_lyrics),

    /** The tempo, the loudness, the mood or the quality is still to be measured. */
    MEASURE(R.plurals.run_reason_measure),

    /** A tag, the genre or the cover is still to be looked for, or a name to be cleaned. */
    LOOK_UP(R.plurals.run_reason_look_up),

    /** Everything else: a file that changed, a service that did not answer. */
    AGAIN(R.plurals.run_reason_again),
}

/** The songs each reason holds for; a song may be in several sets and counts for the first. */
class RunReasonSets(
    private val firstTime: Set<Uri>,
    private val lyricsAgain: Set<Uri>,
    private val measure: Set<Uri>,
    private val lookUp: Set<Uri>,
) {
    /** How many of [songs] are there for which reason; a reason without a song is left out. */
    fun count(songs: Collection<Uri>): Map<RunReason, Int> =
        songs.groupingBy(::reasonOf).eachCount().toSortedMap()

    private fun reasonOf(song: Uri): RunReason =
        when (song) {
            in firstTime -> RunReason.AGAIN
            in lyricsAgain -> RunReason.LYRICS_AGAIN
            in measure -> RunReason.MEASURE
            in lookUp -> RunReason.LOOK_UP
            else -> RunReason.FIRST_TIME
        }
}

/** "3 songs for the first time · 40 songs to measure"; null without a reason. */
fun reasonsText(resources: Resources, reasons: Map<RunReason, Int>): String? =
    reasons.entries
        .joinToString(" · ") { (reason, songs) ->
            resources.getQuantityString(reason.text, songs, songs)
        }
        .ifEmpty { null }
