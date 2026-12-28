package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri

/**
 * The songs whose lyrics are due only because a service did not answer in this run (LRCLIB, or the
 * recognition a song without title or artist waits for): they end `SKIPPED` and nothing is
 * remembered for them, so the job needs to be told that they are work left for the charger
 * (SPEC-pipeline, "A service that does not answer", "When the rest comes"). Held in memory and
 * emptied at the start of a new run, which asks for them again and puts back those that still have
 * no answer: so it never keeps a song, or the job, going for ever.
 */
class LyricsLater {
    private val songs = LinkedHashSet<Uri>()

    /** Notes that [song]'s lyrics are due again for want of an answer. */
    @Synchronized
    fun add(song: Uri) {
        songs.add(song)
    }

    /** The song was worked on again and its lyrics are no longer waiting for an answer. */
    @Synchronized
    fun remove(song: Uri) {
        songs.remove(song)
    }

    /** A new run begins: it asks again, so what was noted before is its to note anew. */
    @Synchronized fun clear() = songs.clear()

    @Synchronized fun isEmpty(): Boolean = songs.isEmpty()

    /** How many songs wait for an answer. */
    @Synchronized fun size(): Int = songs.size
}
