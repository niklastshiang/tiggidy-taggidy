package ng.tshia.tiggidytaggidy.library

import android.os.ParcelFileDescriptor
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.core.replaceBasicTags
import ng.tshia.tiggidytaggidy.core.replaceSyncedLyrics
import ng.tshia.tiggidytaggidy.core.writeBasicTags
import ng.tshia.tiggidytaggidy.core.writeBpm
import ng.tshia.tiggidytaggidy.core.writeCover
import ng.tshia.tiggidytaggidy.core.writeExplicit
import ng.tshia.tiggidytaggidy.core.writeGenre
import ng.tshia.tiggidytaggidy.core.writeMood
import ng.tshia.tiggidytaggidy.core.writeNames
import ng.tshia.tiggidytaggidy.core.writeOwnPlainLyrics
import ng.tshia.tiggidytaggidy.core.writeOwnSyncedLyrics
import ng.tshia.tiggidytaggidy.core.writePlainLyrics
import ng.tshia.tiggidytaggidy.core.writeSyncedLyrics
import ng.tshia.tiggidytaggidy.core.writeTrackGain

/**
 * The edit of [song] (whose MIME type is not consulted) that carries [lines]: the LRC text in the
 * file's lyrics field (`USLT`, `LYRICS` or `©lyr`, and a `SYLT` frame as well for an MP3), written
 * by the core through the open descriptor (the caller keeps it; `MediaLibrary` closes it). The
 * format is the core's to recognise, not the MIME type's. A `TagsException` from the core
 * propagates, so `MediaLibrary` reports `FAILED` for the song (an unsupported format included).
 */
fun syncedLyricsEdit(lines: List<TimedLine>): (ParcelFileDescriptor) -> Unit = { descriptor ->
    writeSyncedLyrics(descriptor.fd, lines)
}

/**
 * Lyrics the song has, in another wording: they come in place of the old ones, where those stand
 * (SPEC-lyrics-cleanup 13).
 */
sealed interface ReplacedLyrics {
    /** [lines] in place of the synced lyrics; those without a start stay without one. */
    data class Synced(val lines: List<TimedLine>) : ReplacedLyrics

    /** [text] in place of the plain lyrics. */
    data class Plain(val text: String) : ReplacedLyrics
}

/** The edit that puts [lyrics] in the place of the song's own; errors as in [syncedLyricsEdit]. */
fun replacedLyricsEdit(lyrics: ReplacedLyrics): (ParcelFileDescriptor) -> Unit = { descriptor ->
    when (lyrics) {
        is ReplacedLyrics.Synced -> replaceSyncedLyrics(descriptor.fd, lyrics.lines)
        is ReplacedLyrics.Plain -> writePlainLyrics(descriptor.fd, lyrics.text)
    }
}

/**
 * The edit that makes [lyrics], the owner's own text, the song's only lyrics (SPEC-own-lyrics 10):
 * what other lyrics the file held goes; errors as in [syncedLyricsEdit].
 */
fun ownLyricsEdit(lyrics: ReplacedLyrics): (ParcelFileDescriptor) -> Unit = { descriptor ->
    when (lyrics) {
        is ReplacedLyrics.Synced -> writeOwnSyncedLyrics(descriptor.fd, lyrics.lines)
        is ReplacedLyrics.Plain -> writeOwnPlainLyrics(descriptor.fd, lyrics.text)
    }
}

/**
 * The one edit of a song that carries what the job found for it in a run (SPEC-cover rule 8), or
 * what the owner changed in one visit (SPEC-explicit 5): [lines] as synced lyrics, the [basic] tags
 * (only into empty fields, the core's rule), the [cover] as the chosen picture, the [explicit] mark
 * set or removed, the tempo [bpm] in place of the one there and the [names] in place of the song's
 * own (first, so that [basic] finds them there), the [genres] and the [moods] each as one value in
 * place of the song's own (SPEC-genre-mood 7), each through the core; a null part is left as it is.
 * The [replacing] tags (album, year, track number only) come in place of the song's own; the
 * [trackGain] is the loudness (SPEC-more-tags 7). A `TagsException` propagates, as in
 * [syncedLyricsEdit], and the copy goes back over the file.
 */
fun songEdit(
    lines: List<TimedLine>?,
    basic: BasicTags?,
    cover: ByteArray?,
    explicit: Boolean? = null,
    bpm: UInt? = null,
    names: NewNames? = null,
    genres: List<String>? = null,
    moods: List<String>? = null,
    replacing: BasicTags? = null,
    trackGain: TrackGain? = null,
): (ParcelFileDescriptor) -> Unit = { descriptor ->
    names?.let { writeNames(descriptor.fd, it.title, it.artist) }
    lines?.let { writeSyncedLyrics(descriptor.fd, it) }
    basic?.let { writeBasicTags(descriptor.fd, it) }
    // The album, year and track number the owner took over a difference (SPEC-suggestions 3).
    replacing?.let { replaceBasicTags(descriptor.fd, it) }
    cover?.let { writeCover(descriptor.fd, it) }
    explicit?.let { writeExplicit(descriptor.fd, it) }
    bpm?.let { writeBpm(descriptor.fd, it) }
    genres?.let { writeGenre(descriptor.fd, it) }
    moods?.let { writeMood(descriptor.fd, it) }
    trackGain?.let { writeTrackGain(descriptor.fd, it) }
}
