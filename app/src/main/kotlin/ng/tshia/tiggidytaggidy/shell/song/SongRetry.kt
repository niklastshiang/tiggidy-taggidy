package ng.tshia.tiggidytaggidy.shell.song

import androidx.work.ExistingWorkPolicy
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.tempo.TempoMemory

/**
 * Retry (SPEC-app-shell, *Rules*): clears the song's memory in `pipeline`, `identify`, `cover`,
 * `tempo`, `quality` and `genre-mood` and drops the covers the swipe found (SPEC-identify rule 8,
 * SPEC-cover rules 11 and 13, SPEC-tempo rule 10, SPEC-genre-mood 11, SPEC-quality-check 5), queues
 * it again in `library`'s queue (its origin stays, so new songs still go before existing ones) and
 * starts a one-time run at once, with the job's own constraints. The song then reads "queued" until
 * that run has handled it. The screen offers it only where [SongState.canRetry].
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
    private val declined: Declined,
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
        // The suggestions and the owner's noes too (SPEC-suggestions 9 and 12): Retry brings the
        // suggestions anew, and a no that outlived it would hide them.
        suggestions.forget(song.uri)
        declined.forget(song.uri)
        queue.requeue(song)
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
    }
}
