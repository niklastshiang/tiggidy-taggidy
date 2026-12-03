package ng.tshia.tiggidytaggidy.debug

import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SongSink
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.syncedLyricsEdit

internal val TEST_LINES =
    listOf(TimedLine(0u, "Tiggidy Taggidy debug sink"), TimedLine(2000u, "second line"))

internal const val TEST_PREFIX = "tiggidy-test"
private const val TAG = "TiggidySink"

/**
 * Exercises the whole library path (background write, `.lrc`, Music/) before `pipeline` exists. It
 * acts only on files whose name starts with [TEST_PREFIX]; on any other song it stops the run
 * without opening or writing anything, so a real library is never touched.
 */
class DebugSongSink(private val library: Library) : SongSink {

    override suspend fun process(song: Song): SinkResult {
        if (!song.displayName.startsWith(TEST_PREFIX)) {
            Log.i(
                TAG,
                "debug sink: not a test file, stopping: ${song.relativePath}${song.displayName}",
            )
            return SinkResult.NOT_READY
        }
        val stamp =
            try {
                library.openForReading(song).use { it.stamp }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                Log.i(TAG, "debug sink: gone: ${song.displayName}: ${e.message}")
                return SinkResult.SKIPPED
            }
        val outcome =
            library.write(
                listOf(
                    SongResult(
                        song,
                        stamp,
                        syncedLyricsEdit(TEST_LINES),
                        lrc = formatLrc(TEST_LINES),
                    ),
                ),
            )
        val written = outcome.results.getValue(song.uri)
        Log.i(TAG, "debug sink: ${song.displayName}: $written, lrc ${outcome.lrc[song.uri]}")
        return when (written) {
            WriteResult.WRITTEN -> SinkResult.DONE
            WriteResult.CHANGED,
            WriteResult.GONE -> SinkResult.SKIPPED
            WriteResult.REFUSED,
            WriteResult.FAILED,
            WriteResult.UNSUPPORTED,
            WriteResult.NO_ROOM -> SinkResult.NOT_READY
        }
    }
}
