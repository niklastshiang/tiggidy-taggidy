package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.util.Log
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class SongSinkTest {
    @Test
    fun placeholderLogsTheSongAndDoesNotFinishIt() {
        val song =
            Song(Uri.parse("content://media/audio/1"), "Music/", "a.mp3", "audio/mpeg", 1000, 1)
        val handled = runBlocking { PlaceholderSongSink().process(song) }
        assertFalse(handled)
        val log = ShadowLog.getLogsForTag("TiggidySink").single()
        assertEquals(Log.INFO, log.type)
        assertEquals("reached sink: Music/a.mp3 content://media/audio/1", log.msg)
    }
}
