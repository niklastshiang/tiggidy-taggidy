package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import java.util.concurrent.ConcurrentHashMap
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.duplicates.SoundPrintMemory
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Restarts
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.tempo.TempoMemory

/**
 * What the owner said a song is (SPEC-assign 8), for the file with [stamp]: the match's [identity]
 * (null: only the name), whether the cover is his, and the [tempo] a restore brought back as his
 * (SPEC-backup 13).
 */
data class OwnersWord(
    val stamp: FileStamp,
    val identity: Identity?,
    val ownCover: Boolean,
    val tempo: UInt? = null,
)

/**
 * The owner's last word per song, for as long as the process lives: a turn that had the song when
 * he said it drops at its end what the stores hold for the song, his word with it, or has written
 * over it what it learned about the old file; [forgetForRestart] puts it back. A turn ends with the
 * process, so nothing here needs to outlive it.
 */
class OwnersWords {
    private val words = ConcurrentHashMap<Uri, OwnersWord>()

    fun keep(uri: Uri, word: OwnersWord) {
        words[uri] = word
    }

    fun of(uri: Uri): OwnersWord? = words[uri]

    /**
     * The app changed the file from [before] to [after]: his word goes along; the cover does not
     * with an undo ([withCover] false), which may have put another one back.
     */
    fun follow(uri: Uri, before: FileStamp, after: FileStamp, withCover: Boolean = true) {
        words.computeIfPresent(uri) { _, word ->
            if (word.stamp != before) word
            else word.copy(stamp = after, ownCover = word.ownCover && withCover)
        }
    }

    /** "Start over": the song is looked at from scratch. */
    fun drop(uri: Uri) {
        words.remove(uri)
    }

    companion object {
        /** The app's own. */
        val PROCESS = OwnersWords()
    }
}

/**
 * What a turn with a song drops when the owner's tap put the song back in the queue while the turn
 * went on (review fix F3): the memories "Start over" forgets, and the suggestions that wait; the
 * owner's noes stay, and what he said the song is ([words]) is put back. It runs inside the
 * transaction of the check, on the queue database that holds every store.
 */
fun forgetForRestart(
    context: Context,
    database: QueueDatabase,
    words: OwnersWords = OwnersWords.PROCESS,
): (Uri) -> Unit {
    val memory = PipelineMemory(database)
    val identities = IdentityMemory(database)
    val covers = CoverMemory(database)
    val tempos = TempoMemory(database)
    val loudness = LoudnessMemory(database)
    val qualities = QualityMemory(database)
    val prints = SoundPrintMemory(database)
    val genreMoods = GenreMoodMemory(database)
    val suggestions = suggestionStore(context, database)
    return { uri ->
        memory.forget(uri)
        identities.forget(uri)
        covers.forget(uri)
        tempos.forget(uri)
        loudness.forget(uri)
        prints.forget(uri)
        qualities.forget(uri)
        genreMoods.forget(uri)
        suggestions.forget(uri)
        words.of(uri)?.let { word ->
            word.identity?.let { identities.remember(uri, word.stamp, Recalled.Found(it)) }
            if (word.ownCover) covers.remember(uri, word.stamp, CoverRecalled.KeptByOwner)
            word.tempo?.let { tempos.rememberOwners(uri, word.stamp, it) }
        }
    }
}

/** The check of the real run and service: the queue's counter, the real stores. */
fun restarts(context: Context, database: QueueDatabase): Restarts =
    Restarts(SongQueue(database), forgetForRestart(context, database))
