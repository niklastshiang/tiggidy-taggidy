package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Restarts
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.tempo.TempoMemory

/**
 * What a turn with a song drops when the owner's tap put the song back in the queue while the turn
 * went on (review fix F3): the memories "Start over" forgets, and the suggestions that wait; the
 * owner's noes stay. It runs inside the transaction of the check, on the queue database that holds
 * every store.
 */
fun forgetForRestart(context: Context, database: QueueDatabase): (Uri) -> Unit {
    val memory = PipelineMemory(database)
    val identities = IdentityMemory(database)
    val covers = CoverMemory(database)
    val tempos = TempoMemory(database)
    val loudness = LoudnessMemory(database)
    val qualities = QualityMemory(database)
    val genreMoods = GenreMoodMemory(database)
    val suggestions = suggestionStore(context, database)
    return { uri ->
        memory.forget(uri)
        identities.forget(uri)
        covers.forget(uri)
        tempos.forget(uri)
        loudness.forget(uri)
        qualities.forget(uri)
        genreMoods.forget(uri)
        suggestions.forget(uri)
    }
}

/** The check of the real run and service: the queue's counter, the real stores. */
fun restarts(context: Context, database: QueueDatabase): Restarts =
    Restarts(SongQueue(database), forgetForRestart(context, database))
