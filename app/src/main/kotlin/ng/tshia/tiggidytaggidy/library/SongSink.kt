package ng.tshia.tiggidytaggidy.library

import android.util.Log

/** Where the library hands a song to be processed; `pipeline` implements it. */
fun interface SongSink {
    /** True when the song is finished (the run marks it done); false when it was not handled. */
    suspend fun process(song: Song): Boolean
}

/** Stands in until `pipeline` exists: logs the song and leaves it queued. */
class PlaceholderSongSink : SongSink {
    override suspend fun process(song: Song): Boolean {
        Log.i("TiggidySink", "reached sink: ${song.relativePath}${song.displayName} ${song.uri}")
        return false
    }
}
