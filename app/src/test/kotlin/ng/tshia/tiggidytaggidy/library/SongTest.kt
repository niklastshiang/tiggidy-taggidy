package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SongTest {
    private val uri = Uri.parse("content://media/external/audio/media/42")
    private val song = Song(uri, "Music/Album/", "track.mp3", "audio/mpeg", 180_000L, 7L)

    @Test
    fun holdsItsFields() {
        assertEquals(uri, song.uri)
        assertEquals("Music/Album/", song.relativePath)
        assertEquals("track.mp3", song.displayName)
        assertEquals("audio/mpeg", song.mimeType)
        assertEquals(180_000L, song.durationMs)
        assertEquals(7L, song.generationAdded)
    }

    @Test
    fun equalFieldsMakeEqualSongs() {
        assertEquals(song, Song(uri, "Music/Album/", "track.mp3", "audio/mpeg", 180_000L, 7L))
    }

    @Test
    fun copyChangesOnlyTheGivenField() {
        val moved = song.copy(generationAdded = 8L)
        assertEquals(8L, moved.generationAdded)
        assertEquals(song.uri, moved.uri)
        assertNotEquals(song, moved)
    }
}
