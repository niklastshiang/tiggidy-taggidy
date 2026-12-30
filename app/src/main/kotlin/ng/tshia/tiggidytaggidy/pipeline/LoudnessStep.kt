package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import android.util.Log
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.LoudnessException
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.core.measureLoudness
import ng.tshia.tiggidytaggidy.core.trackGainIsOpen
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.loudness.Measured
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/**
 * The songs whose loudness is still to be measured or written (SPEC-more-tags 9): every row of the
 * index ([allIndexed]) without a loudness and without a measurement, or with one that did not get
 * into the file, while "Loudness" is on the [bar]. A song the job leaves alone ([leftAlone]:
 * failed, or taken back by the owner) is none of them: it would be queued for ever.
 */
class LoudnessDue(
    private val memory: LoudnessMemory,
    private val allIndexed: () -> List<IndexedSong>,
    private val leftAlone: (Uri, FileStamp) -> Boolean,
    private val bar: () -> Set<BarItem>,
    /** Whether an item counts as there: it waits as a suggestion or was declined. */
    private val there: ItemsThere = NOTHING_THERE,
) {
    /** Whether the loudness of the file as it is ([stamp]) is settled by a suggestion or a no. */
    fun isThere(uri: Uri, stamp: FileStamp): Boolean = there(uri, stamp, SuggestionItem.LOUDNESS)

    /** Whether the app is to fill the loudness; read for every song. */
    fun wanted(): Boolean = BarItem.LOUDNESS in bar()

    /** The songs; those that were there before the app only with [includeBacklog]. */
    fun songs(includeBacklog: Boolean = true): List<Uri> =
        if (!wanted()) {
            emptyList()
        } else {
            allIndexed()
                .filter { includeBacklog || it.origin != Origin.BACKLOG }
                .filter { it.trackGain == null }
                .filter { memory.recall(it.uri, it.stamp).isStillWork() }
                .filterNot { leftAlone(it.uri, it.stamp) }
                .filterNot { isThere(it.uri, it.stamp) }
                .map { it.uri }
        }

    /** Not measured, or measured and not in the file yet: the write had no room, or was stopped. */
    private fun Measured.isStillWork() = this == Measured.NotYet || this is Measured.Loudness
}

/**
 * `loudness` in the job (SPEC-more-tags 7 to 11), around the [others] of a song's one write: while
 * the phone is plugged in and "Loudness" is on the bar, a song whose field is empty is measured
 * once, while it is open, and the measurement is remembered at once. It goes into the song's write;
 * a run that could not write it leaves it to the next, which does not measure again. A field with
 * any text is never written. After the app's own write the memory goes along with the file
 * ([written]).
 */
class LoudnessStep(
    private val others: SongExtras,
    private val othersDue: () -> List<Uri>,
    private val due: LoudnessDue,
    private val memory: LoudnessMemory,
    private val pluggedIn: () -> Boolean,
    private val measure: (Int) -> TrackGain? = ::measureLoudness,
    private val isOpen: (Int) -> Boolean = ::trackGainIsOpen,
    /** Is told which step the song is at (SPEC-studio-view 3). */
    private val atWork: SongAtWork = SongAtWork(),
) : SongExtras {

    private fun now() = due.wanted() && pluggedIn()

    override fun wanted(): Boolean = others.wanted() || now()

    /**
     * The songs with work that is due, the others' first; none for its loudness while unplugged.
     */
    fun due(): List<Uri> = (othersDue() + if (pluggedIn()) due.songs() else emptyList()).distinct()

    override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?): PendingExtras? {
        val pending = others.read(song, stamp, fd, names)
        val gain = (if (now()) gainToWrite(song, stamp, fd) else null) ?: return pending
        // A service that did not answer costs the song its part of the write, not the loudness.
        return PendingExtras {
            (pending?.find() ?: ExtrasFound.Nothing).carrying { it.withTrackGain(gain) }
        }
    }

    override fun checkOnly(song: Song, stamp: FileStamp, fd: Int) =
        others.checkOnly(song, stamp, fd)

    /** The gain for the song's empty field, measured now or before; null: nothing to write. */
    private fun gainToWrite(song: Song, stamp: FileStamp, fd: Int): TrackGain? {
        // A waiting suggestion or a no: nothing is measured, and nothing is put in the write again.
        if (due.isThere(song.uri, stamp)) return null
        val remembered = memory.recall(song.uri, stamp)
        // A field with a text is asked first: it costs nothing, and the song is not decoded for it.
        if (remembered is Measured.None || remembered is Measured.Unsupported) return null
        if (!mayFill(song, fd)) {
            // Nothing will ever be written here: settled, or the song would be queued for ever.
            if (remembered == Measured.NotYet) memory.remember(song.uri, stamp, Measured.None)
            return null
        }
        val measured =
            if (remembered != Measured.NotYet) remembered
            else hear(song, fd).also { memory.remember(song.uri, stamp, it) }
        return (measured as? Measured.Loudness)?.gain
    }

    /** Whether the field is empty; not when its tag cannot be walked: the write would refuse it. */
    private fun mayFill(song: Song, fd: Int): Boolean =
        try {
            isOpen(fd)
        } catch (e: TagsException) {
            if (e is TagsException.Io) throw e
            Log.i("TiggidyPipeline", "${song.displayName}: its loudness cannot be filled: $e")
            false
        }

    private fun hear(song: Song, fd: Int): Measured {
        atWork.begin(WorkStep.LOUDNESS)
        val heard = measured(song, fd)
        atWork.end(WorkStep.LOUDNESS, StepState.of(heard is Measured.Loudness, later = null))
        return heard
    }

    private fun measured(song: Song, fd: Int): Measured =
        try {
            measure(fd)?.let { Measured.Loudness(it) } ?: Measured.None
        } catch (e: LoudnessException) {
            Log.i("TiggidyPipeline", "${song.displayName} has no loudness: $e")
            if (e is LoudnessException.Unsupported) Measured.Unsupported else Measured.None
        }

    override fun written(
        song: Song,
        before: FileStamp,
        after: FileStamp?,
        found: ExtrasFound.Write?,
    ) {
        others.written(song, before, after, found)
        if (after != null) memory.follow(song.uri, before, after)
    }
}
