package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import android.util.Log
import kotlin.math.roundToInt
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TempoException
import ng.tshia.tiggidytaggidy.core.bpmIsOpen
import ng.tshia.tiggidytaggidy.core.measureTempo
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoMemory

/**
 * The songs whose tempo is still to be measured (SPEC-tempo 1, 10): every row of the index
 * ([allIndexed]) without a measurement, while "BPM" is on the [bar]. A song the job leaves alone
 * ([leftAlone]: failed, or taken back by the owner) is none of them: it would be queued for ever.
 */
class TempoDue(
    private val memory: TempoMemory,
    private val allIndexed: () -> List<IndexedSong>,
    private val leftAlone: (Uri, FileStamp) -> Boolean,
    private val bar: () -> Set<BarItem>,
    /** Whether an item counts as there: it waits as a suggestion or was declined (pipeline-27). */
    private val there: ItemsThere = NOTHING_THERE,
) {
    /** Whether the BPM of the file as it is ([stamp]) is settled by a suggestion or a no. */
    fun isThere(uri: Uri, stamp: FileStamp): Boolean = there(uri, stamp, SuggestionItem.BPM)

    /** Whether the app is to fill the BPM; read for every song. */
    fun wanted(): Boolean = BarItem.BPM in bar()

    /** The songs; those that were there before the app only with [includeBacklog]. */
    fun songs(includeBacklog: Boolean = true): List<Uri> =
        if (!wanted()) {
            emptyList()
        } else {
            allIndexed()
                .filter { includeBacklog || it.origin != Origin.BACKLOG }
                .filter { memory.recall(it.uri, it.stamp).heard == Heard.NotYet }
                .filterNot { leftAlone(it.uri, it.stamp) }
                .filterNot { isThere(it.uri, it.stamp) }
                .map { it.uri }
        }
}

/**
 * `tempo` in the job (SPEC-tempo 1 to 3, 7, 8), around the [others] of a song's one write: while
 * the phone is plugged in and "BPM" is on the bar, a song is measured once, while it is open, and
 * the measurement is remembered at once. A field that is empty or holds a range gets it in the
 * song's write; a run that could not write it leaves it to the next, which does not measure again.
 * A field with a value is never written here. After the app's own write the memory goes along with
 * the file ([written]).
 */
class TempoStep(
    private val others: SongExtras,
    private val othersDue: () -> List<Uri>,
    private val due: TempoDue,
    private val memory: TempoMemory,
    private val pluggedIn: () -> Boolean,
    private val measure: (Int) -> Double? = ::measureTempo,
    private val isOpen: (Int) -> Boolean = ::bpmIsOpen,
    /** Is told which step the song is at (SPEC-studio-view 3). */
    private val atWork: SongAtWork = SongAtWork(),
) : SongExtras {

    private fun now() = due.wanted() && pluggedIn()

    override fun wanted(): Boolean = others.wanted() || now()

    /** The songs with work that is due, the others' first; none for its tempo while unplugged. */
    fun due(): List<Uri> = (othersDue() + if (pluggedIn()) due.songs() else emptyList()).distinct()

    override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?): PendingExtras? {
        val pending = others.read(song, stamp, fd, names)
        val bpm = (if (now()) bpmToWrite(song, stamp, fd) else null) ?: return pending
        // A service that did not answer costs the song its part of the write, not the tempo.
        return PendingExtras {
            (pending?.find() ?: ExtrasFound.Nothing).carrying { it.withBpm(bpm) }
        }
    }

    /** The tempo for the song's open field, measured now or before; null: nothing to write. */
    private fun bpmToWrite(song: Song, stamp: FileStamp, fd: Int): UInt? {
        // A waiting suggestion or a no: nothing is measured, and nothing is put in the write again.
        if (due.isThere(song.uri, stamp)) return null
        val remembered = memory.recall(song.uri, stamp).heard
        val heard =
            if (remembered != Heard.NotYet) remembered
            else hear(song, fd).also { memory.remember(song.uri, stamp, it) }
        if (heard !is Heard.Measured || !mayFill(song, fd)) return null
        return heard.bpm.roundToInt().toUInt()
    }

    /**
     * Whether the field has no value or a range; not when its tag cannot be walked: the write would
     * refuse it.
     */
    private fun mayFill(song: Song, fd: Int): Boolean =
        try {
            isOpen(fd)
        } catch (e: TagsException) {
            if (e is TagsException.Io) throw e
            Log.i("TiggidyPipeline", "${song.displayName}: its BPM cannot be filled: $e")
            false
        }

    private fun hear(song: Song, fd: Int): Heard {
        atWork.begin(WorkStep.BPM)
        val heard = measured(song, fd)
        atWork.end(WorkStep.BPM, StepState.of(heard is Heard.Measured, later = null))
        return heard
    }

    private fun measured(song: Song, fd: Int): Heard =
        try {
            measure(fd)?.let { Heard.Measured(it) } ?: Heard.NoTempo
        } catch (e: TempoException) {
            Log.i("TiggidyPipeline", "${song.displayName} has no tempo: $e")
            if (e is TempoException.Unsupported) Heard.Unsupported else Heard.NoTempo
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
