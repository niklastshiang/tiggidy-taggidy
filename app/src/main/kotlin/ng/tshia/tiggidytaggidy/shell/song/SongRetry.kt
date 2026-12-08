package ng.tshia.tiggidytaggidy.shell.song

import androidx.work.ExistingWorkPolicy
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.tempo.TempoMemory

/**
 * Retry (SPEC-app-shell, *Rules*): clears the song's memory in `pipeline`, `identify`, `cover` and
 * `tempo` (SPEC-identify rule 8, SPEC-cover rule 11, SPEC-tempo rule 10), queues it again in
 * `library`'s queue (its origin stays, so new songs still go before existing ones) and starts a
 * one-time run at once, with the job's own constraints. The song then reads "queued" until that run
 * has handled it. The screen offers it only where [SongState.canRetry].
 */
class SongRetry(
    private val memory: PipelineMemory,
    private val identities: IdentityMemory,
    private val covers: CoverMemory,
    private val tempos: TempoMemory,
    private val queue: SongQueue,
    private val scheduler: LibraryScheduler,
) {
    /** Retries [song]. */
    fun retry(song: Song) {
        memory.forget(song.uri)
        identities.forget(song.uri)
        covers.forget(song.uri)
        tempos.forget(song.uri)
        queue.requeue(song)
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
    }
}
