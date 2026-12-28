package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import androidx.core.database.sqlite.transaction
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.DeclinedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue

/**
 * The song at [uri] gets a new name: "not recognised", "no cover found" and a genre MusicBrainz was
 * asked for in vain under the old one are forgotten, so that they are asked with the new one
 * (SPEC-names 10, SPEC-genre-mood 11). What was found stays. Says whether anything was forgotten.
 */
fun forgetNameMisses(
    identities: IdentityMemory,
    covers: CoverMemory,
    genres: GenreMoodMemory,
    uri: Uri,
    stamp: FileStamp,
): Boolean {
    val identity = identities.recall(uri, stamp)
    val unknown = identity is Recalled.NotFound || identity is Recalled.Unsure
    if (unknown) identities.forget(uri)
    val noCover = covers.recall(uri, stamp) is CoverRecalled.NoneFound
    if (noCover) covers.forget(uri)
    val noGenre = genres.forgetAskedGenre(uri, stamp)
    return unknown || noCover || noGenre
}

/**
 * What follows a name the owner took over with "Use" (SPEC-names 10): the misses under the old name
 * (the genre's included) are forgotten, "nothing found" of the lyrics too, the count of failed
 * further LRCLIB requests starts over (SPEC-lyrics-artist-fallback 9: the old failures say nothing
 * about the new name), and the song is queued again ([requeue]) and a run started ([start]) when
 * there is something to ask again. The one place where the app's own write starts work, on the
 * owner's tap.
 */
class NewName(
    private val memory: PipelineMemory,
    private val identities: IdentityMemory,
    private val covers: CoverMemory,
    private val genres: GenreMoodMemory,
    private val requeue: (Song) -> Unit,
    private val start: () -> Unit,
) {
    /** [song] has its new name in the file that now has [stamp]. */
    fun written(song: Song, stamp: FileStamp) {
        val noLyrics = memory.recall(song.uri, stamp) is Memory.NoLyrics
        if (noLyrics) memory.forget(song.uri)
        // A song that only holds a count is due anyway: nothing to queue for it.
        memory.resetFurtherFailures(song.uri, stamp)
        val misses = forgetNameMisses(identities, covers, genres, song.uri, stamp)
        if (noLyrics || misses) {
            requeue(song)
            start()
        }
    }
}

/**
 * What follows when the owner said which song it is (SPEC-assign 8): the lyrics' memory goes
 * whatever it says (also that a song failed or was taken back: his word starts it again), the
 * misses under the old name go, and what `identify` remembered gives way to the match he chose, or
 * to nothing when he only typed the name. All of it and the song's place in the queue change in one
 * transaction, counted, so that a run holding the song does not end it for its old name; then a run
 * is asked for ([start]).
 */
class AssignedSong(
    private val database: QueueDatabase,
    private val memory: PipelineMemory,
    private val identities: IdentityMemory,
    private val covers: CoverMemory,
    private val genres: GenreMoodMemory,
    private val queue: SongQueue,
    /** Where a run that has the song at this moment finds his word again when it ends. */
    private val words: OwnersWords,
    private val start: () -> Unit,
) {
    /**
     * [song] is what the owner said in the file that now has [stamp]; [declined] is what he does
     * not want of it.
     */
    fun written(
        song: Song,
        stamp: FileStamp,
        identity: Identity?,
        declined: List<DeclinedLine> = emptyList(),
    ) {
        database.writableDatabase.transaction {
            memory.forget(song.uri)
            forgetNameMisses(identities, covers, genres, song.uri, stamp)
            if (identity == null) identities.forget(song.uri)
            else identities.remember(song.uri, stamp, Recalled.Found(identity))
            for (no in declined) Declined.declineIn(this, song.uri, no.item, no.value, no.fileSaid)
            val ownCover = covers.recall(song.uri, stamp) is CoverRecalled.KeptByOwner
            // Before the counter goes up: a turn that sees it changed finds the word.
            words.keep(song.uri, OwnersWord(stamp, identity, ownCover))
            queue.requeueIn(this, song.uri)
        }
        start()
    }
}
