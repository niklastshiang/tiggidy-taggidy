package ng.tshia.tiggidytaggidy.debug

import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Song
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QueueScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/Album/",
            "t$id.mp3",
            "audio/mpeg",
            1,
            1,
        )

    @Test
    fun showsCountAndOneRowPerSong() {
        val songs = listOf(song(1), song(2))
        compose.setContent {
            QueueScreen(songs, { if (it == songs[0]) Origin.NEW else Origin.BACKLOG }, {})
        }
        compose.onNodeWithText("2 songs queued").assertExists()
        compose.onNodeWithText("t1.mp3").assertExists()
        compose.onNodeWithText("t2.mp3").assertExists()
        compose.onNodeWithText("Music/Album/ - NEW").assertExists()
        compose.onNodeWithText("Music/Album/ - BACKLOG").assertExists()
    }

    @Test
    fun refreshButtonCallsBack() {
        var calls = 0
        compose.setContent { QueueScreen(emptyList(), { null }, { calls++ }) }
        compose.onNodeWithText("Refresh").performClick()
        assertEquals(1, calls)
    }

    @Test
    fun emptyQueueSaysSo() {
        compose.setContent { QueueScreen(emptyList(), { null }, {}) }
        compose.onNodeWithText("Queue is empty").assertExists()
        compose.onNodeWithText("0 songs queued").assertExists()
    }
}
