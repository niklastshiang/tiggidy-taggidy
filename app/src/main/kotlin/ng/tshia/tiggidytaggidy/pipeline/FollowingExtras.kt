package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song

/**
 * [others] for a chain without the steps that measure (the owner's "Look for suggestions"): what
 * those steps remember for a file still goes along with the app's write of it ([follow], from the
 * stamp before to the one after), or a song would be measured again (SPEC-more-tags 11).
 */
class FollowingExtras(
    private val others: SongExtras,
    private val follow: (Uri, FileStamp, FileStamp) -> Unit,
) : SongExtras by others {
    override fun written(
        song: Song,
        before: FileStamp,
        after: FileStamp?,
        found: ExtrasFound.Write?,
    ) {
        others.written(song, before, after, found)
        if (after != null) follow(song.uri, before, after)
    }
}
