package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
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
 * check, tempo, loudness, quality, genre and mood) and those that wait for a network. A song that
 * is in several groups counts once; a song that waits for the app's write grant counts in none
 * (SPEC-write-grants 3). A group that cannot be read throws: the caller takes that as an unknown
 * fact.
 */
fun songsWithWorkLeft(context: Context, db: QueueDatabase): Int {
    val backlog = existingSongsStore(context).workOnExisting
    val queue = SongQueue(db)
    val asleep = queue.waitingUris()
    val songs = HashSet(queue.queuedWork(backlog))
    songs += queue.networkWaitingUris(backlog)
    songs += phonesOwnWork(context, db, backlog, withoutLookups = false)
    return (songs - asleep).size
}

/**
 * How many of the songs that wait for a network also have work only a charger lets go on, which
 * needs no lookup (SPEC-work-offline 7). Without a song that waits nothing else is read.
 */
fun networkAndChargerWork(context: Context, db: QueueDatabase): Int {
    val backlog = existingSongsStore(context).workOnExisting
    val waiting = SongQueue(db).networkWaitingUris(backlog)
    if (waiting.isEmpty()) return 0
    val own = phonesOwnWork(context, db, backlog, withoutLookups = true)
    return waiting.count { it in own }
}

/**
 * The songs with lyrics to time or to check, a tempo, a loudness or a quality to measure, a genre
 * or a mood to find; [withoutLookups]: without the genres MusicBrainz is still to be asked for.
 */
private fun phonesOwnWork(
    context: Context,
    db: QueueDatabase,
    backlog: Boolean,
    withoutLookups: Boolean,
): Set<Uri> {
    val memory = PipelineMemory(db)
    val songs = HashSet<Uri>()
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
    songs += due.songs(backlog, withoutLookups = withoutLookups)
    if (maestPath(context) != null) due.toHear(backlog).mapTo(songs) { it.uri }
    return songs
}
