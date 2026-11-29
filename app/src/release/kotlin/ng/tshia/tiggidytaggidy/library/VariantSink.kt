package ng.tshia.tiggidytaggidy.library

import android.content.Context

/** The release build has no variant sink; the library hands songs to the regular one. */
fun variantSongSink(context: Context): SongSink? = null
