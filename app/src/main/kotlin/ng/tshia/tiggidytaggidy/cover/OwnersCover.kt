package ng.tshia.tiggidytaggidy.cover

import android.net.Uri
import android.util.Log
import java.io.IOException
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.songEdit

/** Why the owner's cover was not written. */
enum class NotWrittenWhy {
    /** The archive's picture could not be fetched, or the picture could not be read. */
    NO_PICTURE,
    CHANGED,
    GONE,
    REFUSED,
    FAILED,
    NO_ROOM,
    UNSUPPORTED,
}

/** What became of the cover the owner left the song view with (SPEC-cover 13). */
sealed interface CoverChange {
    data object Changed : CoverChange

    data class NotWritten(val why: NotWrittenWhy) : CoverChange
}

/**
 * Writes the candidate shown when the owner leaves the song view (SPEC-cover rule 13): the
 * archive's 1200 px front, or the picture itself, made smaller when too large (rule 6); the cover
 * the song had is kept as the one before the app (rule 9); one write with its undo step through the
 * library; the song is then the owner's ([CoverRecalled.KeptByOwner]), so the job leaves its cover
 * alone until the file changes from outside or Retry. Blocking parts run on the caller's
 * dispatcher.
 */
class OwnersCover(
    private val archive: CoverArchive,
    private val keepBefore: (Uri, ByteArray?) -> Unit,
    private val remember: (Uri, FileStamp, CoverRecalled) -> Unit,
    /** Writes one song; its result and the stamp after the write, when there is one. */
    private val write: suspend (SongResult) -> Pair<WriteResult, FileStamp?>,
    private val prepare: (ByteArray) -> ByteArray? = Pictures::prepared,
    /**
     * Moves `pipeline`'s and `identify`'s memories to the stamp after the write (SPEC-identify 8),
     * so the app's own write does not make the job start over.
     */
    private val follow: (Uri, FileStamp, FileStamp) -> Unit = { _, _, _ -> },
) {
    /** Writes [candidate] as [song]'s cover; null for the file's own cover. */
    suspend fun keep(
        song: Song,
        stamp: FileStamp,
        current: ByteArray?,
        candidate: Candidate,
    ): CoverChange? {
        val picture =
            when (candidate) {
                is Candidate.BeforeApp -> candidate.bytes
                is Candidate.OwnPicture -> candidate.bytes
                is Candidate.InFile -> return null
                is Candidate.FromArchive ->
                    (archive.full(candidate.path) as? FrontResult.Found)?.bytes
                        ?: return CoverChange.NotWritten(NotWrittenWhy.NO_PICTURE)
            }
        val bytes = prepare(picture) ?: return CoverChange.NotWritten(NotWrittenWhy.NO_PICTURE)
        try {
            keepBefore(song.uri, current)
        } catch (e: IOException) {
            Log.w(TAG, "the cover before cannot be kept, nothing is written: $e")
            return CoverChange.NotWritten(NotWrittenWhy.NO_ROOM)
        }
        val (result, after) =
            try {
                write(SongResult(song, stamp, songEdit(null, null, bytes), cover = bytes))
            } catch (e: IOException) {
                Log.w(TAG, "the owner's cover is not written: $e")
                return CoverChange.NotWritten(NotWrittenWhy.FAILED)
            }
        if (result != WriteResult.WRITTEN) return CoverChange.NotWritten(why(result))
        after?.let {
            follow(song.uri, stamp, it)
            remember(song.uri, it, CoverRecalled.KeptByOwner)
        }
        return CoverChange.Changed
    }

    private fun why(result: WriteResult): NotWrittenWhy =
        when (result) {
            WriteResult.WRITTEN -> NotWrittenWhy.FAILED
            WriteResult.CHANGED -> NotWrittenWhy.CHANGED
            WriteResult.GONE -> NotWrittenWhy.GONE
            WriteResult.REFUSED -> NotWrittenWhy.REFUSED
            WriteResult.FAILED -> NotWrittenWhy.FAILED
            WriteResult.NO_ROOM -> NotWrittenWhy.NO_ROOM
            WriteResult.UNSUPPORTED -> NotWrittenWhy.UNSUPPORTED
        }

    private companion object {
        const val TAG = "TiggidyCover"
    }
}
