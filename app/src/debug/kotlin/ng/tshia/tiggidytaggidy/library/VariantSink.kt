package ng.tshia.tiggidytaggidy.library

import android.content.Context
import ng.tshia.tiggidytaggidy.debug.DebugSongSink
import ng.tshia.tiggidytaggidy.debug.debugSinkSwitch

/** The debug sink while the debug switch is on, else null (the regular sink takes the songs). */
fun variantSongSink(context: Context): SongSink? =
    if (debugSinkSwitch(context).on) {
        DebugSongSink(
            MediaLibrary(
                MediaStoreFiles(context),
                SongQueue(QueueDatabase.shared(context)),
                writeGuard(context),
            ),
        )
    } else {
        null
    }
