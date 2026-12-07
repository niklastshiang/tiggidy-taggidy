package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.library.TakenBack
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.shell.owner.OwnersWrites

/**
 * "Take back change" (SPEC-undo, 9 and 10): takes the newest write of a song back ([take]), has
 * `pipeline` remember that the owner did, so the song is left alone, reads the song into the index
 * again ([reindex]), takes away the list's line about the owner's write ([dropNote]) and tells the
 * open screens ([signal]).
 */
class SongUndo(
    private val take: suspend (Song) -> TakenBack,
    private val memory: PipelineMemory,
    private val reindex: suspend (Song) -> Unit,
    private val signal: () -> Unit = RunSignal::emit,
    private val dropNote: (Uri) -> Unit = OwnersWrites::takenBack,
) {
    /** Takes the newest write of [song] back and says what became of it. */
    suspend fun takeBack(song: Song): TakeBackResult {
        val taken = take(song)
        val changed =
            taken.result == TakeBackResult.TAKEN_BACK ||
                taken.result == TakeBackResult.CHANGED_OUTSIDE
        if (!changed) return taken.result
        if (taken.result == TakeBackResult.TAKEN_BACK) {
            taken.after?.let { memory.rememberTakenBack(song.uri, it) }
            dropNote(song.uri)
        }
        // The step is gone either way, and a file taken back reads differently.
        reindex(song)
        signal()
        return taken.result
    }
}
