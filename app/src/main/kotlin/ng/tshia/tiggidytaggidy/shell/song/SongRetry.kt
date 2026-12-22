package ng.tshia.tiggidytaggidy.shell.song

import androidx.work.ExistingWorkPolicy
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.tempo.TempoMemory

/**
 * Start over, once called Retry (SPEC-app-shell, *Rules*; SPEC-standings D): clears the song's
 * memory in `pipeline`, `identify`, `cover`, `tempo`, `quality` and `genre-mood` and drops the
 * covers the swipe found (SPEC-identify rule 8, SPEC-cover rules 11 and 13, SPEC-tempo rule 10,
 * SPEC-genre-mood 11, SPEC-quality-check 5), queues it again in `library`'s queue (its origin
 * stays, so new songs still go before existing ones) and starts a one-time run at once, with the
 * job's own constraints. The owner's noes stay. The song then reads "queued" until that run has
 * handled it. The screen offers it only where [SongState.rememberedMisses].
 */
class SongRetry(
    private val memory: PipelineMemory,
    private val identities: IdentityMemory,
    private val covers: CoverMemory,
    private val tempos: TempoMemory,
    private val qualities: QualityMemory,
    private val genreMoods: GenreMoodMemory,
    private val coversFound: CoversFound,
    private val suggestions: Suggestions,
    private val queue: SongQueue,
    private val scheduler: LibraryScheduler,
) {
    /** Retries [song]. */
    fun retry(song: Song) {
        memory.forget(song.uri)
        identities.forget(song.uri)
        covers.forget(song.uri)
        tempos.forget(song.uri)
        qualities.forget(song.uri)
        genreMoods.forget(song.uri)
        coversFound.drop(song.uri)
        // The suggestions go and are brought anew; the owner's noes stay (SPEC-standings 20,
        // SPEC-suggestions 9): a no is taken back only by the owner's tap on that item.
        suggestions.forget(song.uri)
        queue.requeue(song)
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
    }
}
