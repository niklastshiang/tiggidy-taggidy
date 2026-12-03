package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.LastRunTakenBack
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory

/**
 * "Take back the last run" (SPEC-undo, 5, 9 and 11): takes the last run's writes back ([take],
 * which is given the song of a URI), has `pipeline` remember every song that went back, so it is
 * left alone, and reads those songs into the index again ([reindex]).
 */
class LastRunUndo(
    private val take: suspend ((Uri) -> Song?) -> LastRunTakenBack,
    private val songs: () -> List<Song>,
    private val memory: PipelineMemory,
    private val reindex: suspend (Song) -> Unit,
) {
    /** Takes the last run back and says how many songs went back and how many could not. */
    suspend fun takeBack(): LastRunResult {
        val known = songs().associateBy { it.uri }
        val taken = take { known[it] }
        for ((uri, after) in taken.after) {
            after?.let { memory.rememberTakenBack(uri, it) }
            known[uri]?.let { reindex(it) }
        }
        return LastRunResult(taken.takenBack, taken.not)
    }
}
