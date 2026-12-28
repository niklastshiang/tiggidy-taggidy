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
    /** Takes back one given run if it is still the last; null when it is not. */
    private val takeRun: suspend (Long, (Uri) -> Song?) -> LastRunTakenBack? = { _, _ -> null },
    /** A song that was left out since: taken back all the same (SPEC-leave-out 5). */
    private val leftOut: (Uri) -> Song? = { null },
) {
    /** Takes the last run back and says how many songs went back and how many could not. */
    suspend fun takeBack(): LastRunResult {
        val known = songs().associateBy { it.uri }
        return result(take { known[it] ?: leftOut(it) }, known)
    }

    /**
     * Takes back run [run] only, and only if it is still the last run: null (nothing touched) when
     * another run came in since the owner was asked.
     */
    suspend fun takeBackRun(run: Long): LastRunResult? {
        val known = songs().associateBy { it.uri }
        val taken = takeRun(run) { known[it] ?: leftOut(it) } ?: return null
        return result(taken, known)
    }

    private suspend fun result(taken: LastRunTakenBack, known: Map<Uri, Song>): LastRunResult {
        for ((uri, after) in taken.after) {
            after?.let { memory.rememberTakenBack(uri, it) }
            known[uri]?.let { reindex(it) }
        }
        return LastRunResult(taken.takenBack, taken.not)
    }
}
