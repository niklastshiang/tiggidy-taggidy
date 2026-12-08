package ng.tshia.tiggidytaggidy.shell.cleanup

import androidx.annotation.StringRes
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.WriteResult

/** Why a song's lyrics were not cleaned up, in the words the owner's other writes use. */
@get:StringRes
internal val WriteResult.why: Int
    get() =
        when (this) {
            WriteResult.CHANGED -> R.string.cover_change_why_changed
            WriteResult.GONE -> R.string.cover_change_why_gone
            WriteResult.REFUSED -> R.string.cover_change_why_refused
            WriteResult.NO_ROOM -> R.string.cover_change_why_room
            WriteResult.UNSUPPORTED -> R.string.cover_change_why_unsupported
            WriteResult.WRITTEN,
            WriteResult.FAILED -> R.string.cover_change_why_failed
        }
