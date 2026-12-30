package ng.tshia.tiggidytaggidy.library

import android.content.Context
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
 * How many songs have work left that only a charger lets go on (SPEC-status 5 and 7): the one
 * summary the status card counts with, the groups of [workLeft] (queued and set aside, to align or
 * check, tempo, loudness, quality, genre and mood). A song that is in several groups counts once; a
 * song that waits for the app's write grant counts in none (SPEC-write-grants 3). A group that
 * cannot be read throws: the caller takes that as an unknown fact.
 */
fun songsWithWorkLeft(context: Context, db: QueueDatabase): Int {
    val backlog = existingSongsStore(context).workOnExisting
    val queue = SongQueue(db)
    val asleep = queue.waitingUris()
    val memory = PipelineMemory(db)
    val songs = HashSet(queue.queuedWork(backlog))
    if (settingsStore(context).lyricsWanted) {
        val canWrite = canWriteNow(context)
        memory.waiting(backlog).filter { canWrite(it.song) }.mapTo(songs) { it.song.uri }
        memory.aligned(backlog).filter { canWrite(it.song) }.mapTo(songs) { it.song.uri }
        memory.checks(backlog).filter { canWrite(it.song) }.mapTo(songs) { it.song.uri }
    }
    ownTextsWaiting(context, db).mapTo(songs) { it.song.uri }
    songs += tempoDue(context, db).songs(backlog)
    songs += loudnessDue(context, db).songs(backlog)
    songs += qualityDue(db).songs(backlog)
    val due = genreMoodDue(context, db)
    songs += due.songs(backlog)
    if (maestPath(context) != null) due.toHear(backlog).mapTo(songs) { it.uri }
    return (songs - asleep).size
}
