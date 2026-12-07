package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult

/**
 * A [Library] whose writes take the memories of `identify` and `cover` along ([follow], given the
 * stamps before and after), for the alignment service: its write is the app's own and starts
 * neither over (SPEC-identify 8, SPEC-cover 11). The job's write moves them in [TagsAndCover].
 */
class FollowingLibrary(
    private val inner: Library,
    private val follow: (Uri, FileStamp, FileStamp) -> Unit,
) : Library by inner {
    override suspend fun write(batch: List<SongResult>): WriteOutcome {
        val outcome = inner.write(batch)
        for (result in batch) {
            val uri = result.song.uri
            val after = outcome.after[uri] ?: continue
            if (outcome.results[uri] == WriteResult.WRITTEN) follow(uri, result.stamp, after)
        }
        return outcome
    }
}
