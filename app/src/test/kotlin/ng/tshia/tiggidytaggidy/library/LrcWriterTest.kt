package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.provider.MediaStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LrcWriterTest {
    private fun song(
        path: String,
        name: String,
        uri: String = "content://media/external_primary/audio/media/1",
    ) = Song(Uri.parse(uri), path, name, "audio/mpeg", 1, 1)

    @Test
    fun aSongInMusicGetsAnLrcInTheSameFolderOutsideDownloads() {
        val p = lrcPlacement(song("Music/", "a.mp3"))
        assertEquals("Music/", p.relativePath)
        assertEquals("a.lrc", p.displayName)
        assertEquals(false, p.inDownloads)
    }

    @Test
    fun aNestedFolderIsKept() {
        val p = lrcPlacement(song("Music/Artist/Album/", "a.flac"))
        assertEquals("Music/Artist/Album/", p.relativePath)
        assertEquals("a.lrc", p.displayName)
    }

    @Test
    fun downloadsAreRecognisedByThePrefix() {
        assertEquals(true, lrcPlacement(song("Download/", "a.mp3")).inDownloads)
        assertEquals(true, lrcPlacement(song("Download/x/", "a.mp3")).inDownloads)
        assertEquals(false, lrcPlacement(song("Music/Download/", "a.mp3")).inDownloads)
        assertEquals(false, lrcPlacement(song("Downloads2/", "a.mp3")).inDownloads)
    }

    @Test
    fun onlyTheLastExtensionIsReplaced() {
        assertEquals("a.b.lrc", lrcPlacement(song("Music/", "a.b.mp3")).displayName)
    }

    @Test
    fun aNameWithoutDotGetsTheExtensionAppended() {
        assertEquals("track.lrc", lrcPlacement(song("Music/", "track")).displayName)
    }

    @Test
    fun theVolumeComesFromTheSongUri() {
        val sd = song("Music/", "a.mp3", "content://media/0123-4567/audio/media/9")
        assertEquals("0123-4567", lrcPlacement(sd).volume)
        assertEquals(
            MediaStore.VOLUME_EXTERNAL_PRIMARY,
            lrcPlacement(song("Music/", "a.mp3")).volume,
        )
    }

    @Test
    fun aUriOutsideTheMediaStoreFallsBackToThePrimaryVolume() {
        val odd = song("Music/", "a.mp3", "content://other/x/1")
        assertEquals(MediaStore.VOLUME_EXTERNAL_PRIMARY, lrcPlacement(odd).volume)
    }
}
