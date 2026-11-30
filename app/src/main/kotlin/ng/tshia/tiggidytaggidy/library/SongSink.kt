package ng.tshia.tiggidytaggidy.library

import android.util.Log

/** What a [SongSink] did with a song. */
enum class SinkResult {
    /** The song is finished; the run marks it done. */
    DONE,

    /** The song cannot be processed now (for example changed while read); retried next run. */
    SKIPPED,

    /** The sink cannot take songs yet; the song stays queued and the run ends. */
    NOT_READY,
}

/** Where the library hands a song to be processed; `pipeline` implements it. */
fun interface SongSink {
    /** Handles [song] and says what became of it. */
    suspend fun process(song: Song): SinkResult
}

/**
 * Stood in until `pipeline` existed: logs the song and leaves it queued. Unused since pipeline-3;
 * removing it deletes its test, which the floor guard blocks, so it stays until the owner decides.
 */
class PlaceholderSongSink : SongSink {
    override suspend fun process(song: Song): SinkResult {
        Log.i("TiggidySink", "reached sink: ${song.relativePath}${song.displayName} ${song.uri}")
        return SinkResult.NOT_READY
    }
}
