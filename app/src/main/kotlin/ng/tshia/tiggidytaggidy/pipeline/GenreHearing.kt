package ng.tshia.tiggidytaggidy.pipeline

import ng.tshia.tiggidytaggidy.core.GenreException
import ng.tshia.tiggidytaggidy.core.hearGenres
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Song

/**
 * A song the service is to hear for its genre, with the stamp and the [origin] its index row has.
 */
data class SongToHear(val song: Song, val stamp: FileStamp, val origin: Origin)

/**
 * What the service's loop needs to hear genres (SPEC-genre-mood 3, 4, 9): the songs [toHear] says
 * are due, [stillDue] (whether one of them still is, read cheaply for one song), the genre's
 * [memory], the MAEST file ([modelPath], null while it is not ready) and the ear itself ([listen],
 * `hear_genres` in the app).
 */
class GenreHearing(
    private val toHear: (includeBacklog: Boolean) -> List<SongToHear>,
    private val stillDue: (SongToHear) -> Boolean,
    val memory: GenreMoodMemory,
    private val modelPath: () -> String?,
    private val listen: (fd: Int, model: String) -> List<String> = ::hearGenres,
) {
    /** The songs to hear now, new before existing; none while the MAEST file is not ready. */
    fun pending(includeBacklog: Boolean): List<SongToHear> =
        if (modelPath() == null) emptyList() else toHear(includeBacklog)

    /** Whether [song], read from the list earlier, still qualifies: its row and memory as now. */
    fun stillToHear(song: SongToHear): Boolean = stillDue(song)

    /**
     * The genres of the song open as [fd], best first; throws [GenreException]. It stands back
     * behind the app (SPEC-quick-open 4).
     */
    fun hear(fd: Int): List<String> {
        val model = modelPath() ?: throw GenreException.Model("the genre model is not ready")
        return behindTheApp { listen(fd, model) }
    }
}
