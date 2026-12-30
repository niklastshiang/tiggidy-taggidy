package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.QualityException
import ng.tshia.tiggidytaggidy.core.checkAudio
import ng.tshia.tiggidytaggidy.core.soundPrint
import ng.tshia.tiggidytaggidy.duplicates.SoundPrintMemory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/**
 * The songs whose file is still to be checked for damage and fake quality (SPEC-quality-check 1,
 * 6): every row of the index ([allIndexed]) with no verdict for its stamp, a song the job leaves
 * alone (failed, taken back by the owner) included: [QualityStep.checkOnly] settles it, once per
 * stamp (SPEC-quality-check 8). A format that cannot be checked is settled
 * ([Examined.Unsupported]), not due. So is a checked file nobody listened to yet, by [prints]
 * (SPEC-duplicates 9); without them only the check counts.
 */
class QualityDue(
    private val memory: QualityMemory,
    private val allIndexed: () -> List<IndexedSong>,
    private val prints: SoundPrintMemory? = null,
) {
    /** The songs; those that were there before the app only with [includeBacklog]. */
    fun songs(includeBacklog: Boolean = true): List<Uri> =
        allIndexed()
            .filter { includeBacklog || it.origin != Origin.BACKLOG }
            .filter { isDue(memory, prints, it.uri, it.stamp) }
            .map { it.uri }
}

/** Whether the file's check or the listening after it is still to be done. */
private fun isDue(
    memory: QualityMemory,
    prints: SoundPrintMemory?,
    uri: Uri,
    stamp: FileStamp,
): Boolean =
    when (memory.recall(uri, stamp)) {
        Examined.NotYet -> true
        Examined.Unsupported -> false
        is Examined.Done -> prints != null && !prints.knows(uri, stamp)
    }

/**
 * `quality`'s deep check in the job (SPEC-quality-check 1, 6, 7), around the [others] of a song's
 * one write: while the phone is plugged in a song is checked once per file, while it is open, and
 * the verdict is remembered at once. It writes nothing. A format the core cannot check is
 * remembered as such; a file that could not be read stays due for a later run. The memory goes
 * along with the file after the app's own write in `TagsAndCover.written`. A checked file is
 * listened to right after, once, for its fingerprint ([prints], SPEC-duplicates 9).
 */
class QualityStep(
    private val others: SongExtras,
    private val othersDue: () -> List<Uri>,
    private val due: QualityDue,
    private val memory: QualityMemory,
    private val pluggedIn: () -> Boolean,
    private val check: (Int) -> DeepCheck = ::checkAudio,
    private val prints: SoundPrintMemory? = null,
    private val listen: (Int) -> ByteArray? = ::soundPrint,
    /** Is told which step the song is at (SPEC-studio-view 3). */
    private val atWork: SongAtWork = SongAtWork(),
) : SongExtras {

    override fun wanted(): Boolean = others.wanted() || pluggedIn()

    /** The songs with work that is due, the others' first; none for its check while unplugged. */
    fun due(): List<Uri> = (othersDue() + if (pluggedIn()) due.songs() else emptyList()).distinct()

    override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?): PendingExtras? {
        if (pluggedIn() && isDue(memory, prints, song.uri, stamp)) examine(song, stamp, fd)
        return others.read(song, stamp, fd, names)
    }

    /**
     * A song the job leaves alone: while plugged in and with no verdict for its stamp it is
     * checked, and nothing else is done for it. Unlike a song that is not left alone, one that
     * cannot be read or whose check throws is settled as "cannot be checked" for this stamp when
     * the check has ended, and one whose check never comes to an end after the third beginning: the
     * job never reads it for a write, so nothing else would bring it to rest (SPEC-quality-check
     * 8).
     */
    override fun checkOnly(song: Song, stamp: FileStamp, fd: Int) {
        if (!pluggedIn() || !isDue(memory, prints, song.uri, stamp)) return
        // Beginnings are counted per stamp, as the job counts its attempts: the system's ordinary
        // kill within a check costs one, and only the third beginning that came to no end settles
        // the song as "cannot be checked", so that a check that kills the process every time does
        // not do so for ever (SPEC-quality-check 8).
        if (!memory.beginCheck(song.uri, stamp)) {
            Log.w("TiggidyPipeline", "${song.displayName}: the check never came to an end, settled")
            settle(song, stamp)
            memory.endCheck(song.uri)
            return
        }
        try {
            examine(song, stamp, fd)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TiggidyPipeline", "${song.displayName} could not be checked: $e", e)
        }
        // A check that ended without a verdict (unreadable, or it threw) is settled too, as before.
        settle(song, stamp)
        memory.endCheck(song.uri)
    }

    /** What is still open of a song's check is "cannot be checked"; a verdict there stays. */
    private fun settle(song: Song, stamp: FileStamp) {
        if (memory.recall(song.uri, stamp) == Examined.NotYet) {
            memory.rememberUnsupported(song.uri, stamp)
        }
        if (isDue(memory, prints, song.uri, stamp)) prints?.remember(song.uri, stamp, null)
    }

    private fun examine(song: Song, stamp: FileStamp, fd: Int) {
        atWork.begin(WorkStep.QUALITY)
        if (memory.recall(song.uri, stamp) == Examined.NotYet) checkFile(song, stamp, fd)
        // Still due after its check: nobody listened to it.
        val due = memory.recall(song.uri, stamp) is Examined.Done
        if (due && isDue(memory, prints, song.uri, stamp)) listenTo(song, stamp, fd)
        atWork.end(WorkStep.QUALITY, StepState.FOUND)
    }

    private fun listenTo(song: Song, stamp: FileStamp, fd: Int) {
        val print =
            try {
                listen(fd)
            } catch (e: QualityException.Unsupported) {
                Log.i("TiggidyPipeline", "${song.displayName} cannot be listened to: $e")
                null
            } catch (e: QualityException.Io) {
                // Due again in a later run.
                Log.i("TiggidyPipeline", "${song.displayName} could not be read to listen: $e")
                return
            }
        prints?.remember(song.uri, stamp, print)
    }

    private fun checkFile(song: Song, stamp: FileStamp, fd: Int) {
        try {
            val started = System.nanoTime()
            val found = check(fd)
            val ms = (System.nanoTime() - started) / 1_000_000
            Log.i("TiggidyPipeline", "${song.displayName} checked in $ms ms: ${summary(found)}")
            if (found is DeepCheck.Checked) memory.remember(song.uri, stamp, found)
        } catch (e: QualityException.Unsupported) {
            Log.i("TiggidyPipeline", "${song.displayName} cannot be checked: $e")
            memory.rememberUnsupported(song.uri, stamp)
        } catch (e: QualityException.Io) {
            Log.i("TiggidyPipeline", "${song.displayName} could not be read to check: $e")
        }
    }

    override fun written(
        song: Song,
        before: FileStamp,
        after: FileStamp?,
        found: ExtrasFound.Write?,
    ) {
        others.written(song, before, after, found)
        if (after != null) prints?.follow(song.uri, before, after)
    }
}

/** A short line for the log: what the deep check found. */
internal fun summary(found: DeepCheck): String =
    when (found) {
        DeepCheck.NotChecked -> "not checked"
        is DeepCheck.Checked ->
            "cutoff ${found.cutoffHz?.let { "$it Hz" } ?: "none"}, ${found.damaged} damaged, " +
                if (found.unreadable) "unreadable" else "readable"
    }
