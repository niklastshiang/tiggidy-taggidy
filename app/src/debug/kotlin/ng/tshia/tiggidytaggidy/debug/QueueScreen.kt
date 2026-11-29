package ng.tshia.tiggidytaggidy.debug

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import ng.tshia.tiggidytaggidy.library.MediaIndex
import ng.tshia.tiggidytaggidy.library.MediaStoreSource
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue

/** Debug screen: fills the queue from the media index and lists it. */
class QueueDebugActivity : ComponentActivity() {
    private var songs by mutableStateOf(emptyList<Song>())
    private var origins by mutableStateOf(emptyMap<Song, Origin?>())
    private var permitted by mutableStateOf(true)
    private lateinit var queue: SongQueue
    private lateinit var index: MediaIndex

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        queue = SongQueue(QueueDatabase(this))
        index = MediaIndex(MediaStoreSource(this), queue)
        setContent {
            MaterialTheme {
                if (permitted) {
                    QueueScreen(songs, { origins[it] }, ::refresh)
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

    private companion object {
        const val LIMIT = 500
    }
}

/** The queue as a list: a refresh button, the count, and one row per song. */
@Composable
fun QueueScreen(songs: List<Song>, origins: (Song) -> Origin?, onRefresh: () -> Unit) {
    Surface {
        Column(Modifier.padding(16.dp)) {
            Button(onClick = onRefresh) { Text("Refresh") }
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
