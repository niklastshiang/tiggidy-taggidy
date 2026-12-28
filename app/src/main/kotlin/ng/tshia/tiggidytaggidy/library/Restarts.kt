package ng.tshia.tiggidytaggidy.library

import android.net.Uri

/**
 * The check that a run's or the alignment service's turn with a song does not override the owner's
 * "Start over" or "Suggest it after all" (SPEC-standings 10, 15, part D, review fix F3). [seen] is
 * read when the turn begins; [settle] and [SongQueue.end] compare it when the turn ends. When the
 * owner's tap put the song back in the queue meanwhile, [discard] drops what the turn remembered
 * for it, in the transaction of the check, so that the next look starts from what the tap left.
 */
class Restarts(private val queue: SongQueue, private val discard: (Uri) -> Unit) {
    /** The counter of the song at [uri] now; null when the queue does not know it. */
    fun seen(uri: Uri): Int? = queue.requeues(uri)

    /** Ends [song]'s turn with [state] unless the owner's tap came in between; false then. */
    fun end(song: Song, state: QueueState, seen: Int?): Boolean =
        queue.end(song, state, seen, discard)

    /** Ends a turn that sets no state; false when the owner's tap came in between. */
    fun settle(uri: Uri, seen: Int?): Boolean = queue.settle(uri, seen, discard)
}
