package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongRouteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val row = TestRows.bare(1).copy(title = "Teardrop")
    private val entry = Song(row.uri, "Music/", "file1.mp3", "audio/mpeg", 1L, 1L)
    private val retried = mutableListOf<Song>()
    private var backs = 0
    private var memory: Memory = Memory.Failed

    private val controller by lazy {
        SongController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            uri = row.uri,
            sources = SongSources({ row }, { entry }, { false }, { SettingsSnapshot() }),
            builder = SongStateBuilder { _: Uri, _: FileStamp -> memory },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song): ByteArray? = null
                },
            decode = { _, _ -> null },
            starter = { song, _ ->
                retried += song
                memory = Memory.New
                StartedOver.Done()
            },
        )
    }

    @Test
    fun theSongIsReadWhenTheScreenComesToTheFrontAndStartOverReachesTheController() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SongRoute(controller, onBack = { backs++ }, onTop = true)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Failed").assertExists()
        compose.onNodeWithTag(SONG_MORE).performClick()
        compose.onNodeWithTag(SONG_START_OVER).performClick()
        // The question comes first: nothing is forgotten before it is confirmed.
        assertEquals(emptyList<Song>(), retried)
        compose.onNodeWithTag(SONG_START_OVER_CONFIRM).performClick()
        compose.waitForIdle()
        assertEquals(listOf(entry), retried)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }
}
