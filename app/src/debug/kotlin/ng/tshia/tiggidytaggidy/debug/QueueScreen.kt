package ng.tshia.tiggidytaggidy.debug

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.probeAudio
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.MediaIndex
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.MediaStoreSource
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.rewriteFirstByte
import ng.tshia.tiggidytaggidy.library.writeGuard

/** Debug screen: fills the queue from the media index and lists it. */
class QueueDebugActivity : ComponentActivity() {
    private var songs by mutableStateOf(emptyList<Song>())
    private var origins by mutableStateOf(emptyMap<Song, Origin?>())
    private var permitted by mutableStateOf(true)
    private lateinit var queue: SongQueue
    private lateinit var index: MediaIndex
    private var testWriteResult by mutableStateOf<String?>(null)
    private var probeLines by mutableStateOf(emptyList<String>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        queue = SongQueue(QueueDatabase(this))
        index = MediaIndex(MediaStoreSource(this), queue)
        setContent {
            MaterialTheme {
                if (permitted) {
                    QueueScreen(
                        songs,
                        { origins[it] },
                        ::refresh,
                        ::testWrite,
                        testWriteResult,
                        ::probe,
                        probeLines,
                    )
                } else {
                    Surface { Text("READ_MEDIA_AUDIO missing") }
                }
            }
        }
        refresh()
    }

    private fun refresh() {
        permitted =
            checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (!permitted) return
        Thread {
            index.refresh()
            val next = queue.next(LIMIT)
            val found = next.associateWith(queue::origin)
            runOnUiThread {
                songs = next
                origins = found
            }
        }
            .start()
    }

    private fun testWrite() {
        Thread {
            val result = runBlocking {
                runTestWrite(
                    queue.next(1).firstOrNull(),
                    MediaLibrary(
                        MediaStoreFiles(this@QueueDebugActivity),
                        queue,
                        writeGuard(this@QueueDebugActivity),
                    ),
                )
            }
            runOnUiThread { testWriteResult = result }
        }
            .start()
    }

    private fun probe() {
        Thread {
            val library =
                MediaLibrary(
                    MediaStoreFiles(this@QueueDebugActivity),
                    queue,
                    writeGuard(this@QueueDebugActivity),
                )
            val lines =
                probeTestSongs(queue.next(LIMIT)) { song ->
                    library.openForReading(song).use { probeAudio(it.descriptor.fd) }
                } + peakMemoryLine(runCatching { File("/proc/self/status").readText() }.getOrNull())
            lines.forEach { Log.i("TiggidyAudio", it) }
            runOnUiThread { probeLines = lines }
        }
            .start()
    }

    private companion object {
        const val LIMIT = 500
    }
}

/**
 * Rewrites the first byte of [song] through [library] and names the result; the queue state does
 * not change.
 */
suspend fun runTestWrite(song: Song?, library: Library): String {
    if (song == null) return "Test write: no queued song"
    return try {
        val stamp = library.openForReading(song).use { it.stamp }
        val outcome = library.write(listOf(SongResult(song, stamp, ::rewriteFirstByte, lrc = null)))
        "Test write: ${outcome.results.getValue(song.uri)}"
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        "Test write: error (${e.message})"
    }
}

/** The queue as a list: refresh and test-write buttons, the count, and one row per song. */
@Composable
fun QueueScreen(
    songs: List<Song>,
    origins: (Song) -> Origin?,
    onRefresh: () -> Unit,
    onTestWrite: () -> Unit = {},
    testWriteResult: String? = null,
    onProbeAudio: () -> Unit = {},
    probeLines: List<String> = emptyList(),
) {
    Surface {
        Column(Modifier.safeDrawingPadding().padding(16.dp)) {
            Button(onClick = onRefresh) { Text("Refresh") }
            Button(onClick = onTestWrite) { Text("Test write (first song)") }
            if (testWriteResult != null) Text(testWriteResult)
            Button(onClick = onProbeAudio) { Text("Probe audio (test files)") }
            probeLines.forEach { Text(it) }
            Text("${songs.size} songs queued")
            if (songs.isEmpty()) Text("Queue is empty")
            LazyColumn {
                items(songs) { song ->
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text(song.displayName)
                        Text("${song.relativePath} - ${origins(song)}")
                    }
                }
            }
        }
    }
}
