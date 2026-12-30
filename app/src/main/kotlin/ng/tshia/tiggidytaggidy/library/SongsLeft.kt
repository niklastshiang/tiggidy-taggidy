package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.util.Log
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.canWriteNow
import ng.tshia.tiggidytaggidy.pipeline.genreMoodDue
import ng.tshia.tiggidytaggidy.pipeline.loudnessDue
import ng.tshia.tiggidytaggidy.pipeline.maestPath
import ng.tshia.tiggidytaggidy.pipeline.ownTextsWaiting
import ng.tshia.tiggidytaggidy.pipeline.qualityDue
import ng.tshia.tiggidytaggidy.pipeline.tempoDue
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * How many songs are left, in the groups of the run journal (SPEC-status 9); a group that cannot be
 * read is null. "Waiting for the app" is the queue's songs that wait for a grant (no check per
 * song: Claude's choice, library-34); the card's own count is read elsewhere. The job's row and the
 * service's row count the same way.
 */
fun songsLeftNow(context: Context, db: QueueDatabase): JournalCounts {
    val backlog = existingSongsStore(context).workOnExisting
    val queue = SongQueue(db)
    val asleep by lazy { queue.waitingUris() }
    fun read(what: String, count: () -> Int): Int? =
        try {
            count()
        } catch (e: Exception) {
            Log.w("TiggidyLibrary", "$what could not be counted for the journal: $e", e)
            null
        }
    val lyrics = settingsStore(context).lyricsWanted
    val memory = PipelineMemory(db)
    return JournalCounts(
        queued =
            read("queued") { queue.toHandOver(backlog) + queue.networkWaitingUris(backlog).size },
        toAlign =
            read("to align") {
                val own = ownTextsWaiting(context, db).size
                if (lyrics) {
                    val canWrite = canWriteNow(context)
                    own +
                        memory.waiting(backlog).count { canWrite(it.song) } +
                        memory.aligned(backlog).count { canWrite(it.song) }
                } else {
                    own
                }
            },
        toCheck =
            read("to check") {
                if (lyrics) {
                    val canWrite = canWriteNow(context)
                    memory.checks(backlog).count { canWrite(it.song) }
                } else {
                    0
                }
            },
        tempo = read("tempo") { (tempoDue(context, db).songs(backlog) - asleep).size },
        quality = read("quality") { (qualityDue(db).songs(backlog) - asleep).size },
        genreMood =
            read("genre and mood") {
                val due = genreMoodDue(context, db)
                (due.songs(backlog) - asleep).size +
                    (if (maestPath(context) != null) {
                        due.toHear(backlog).count { it.uri !in asleep }
                    } else {
                        0
                    })
            },
        setAside = read("set aside") { queue.setAsideCount() },
        waitingForTheApp = read("waiting for the app") { asleep.size },
        loudness = read("loudness") { (loudnessDue(context, db).songs(backlog) - asleep).size },
    )
}
