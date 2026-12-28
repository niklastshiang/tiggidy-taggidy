package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What a chain without the measuring steps still does for their memories. */
@RunWith(RobolectricTestRunner::class)
class FollowingExtrasTest {
    private val song = Song(TestRows.uri(1), "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val before = FileStamp(1_000, 1, 1)
    private val after = FileStamp(1_200, 2, 2)
    private val told = mutableListOf<FileStamp?>()
    private val followed = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()
    private val pending = PendingExtras { ExtrasFound.Nothing }

    private val others =
        object : SongExtras {
            override fun wanted() = false

            override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?) = pending

            override fun written(
                song: Song,
                before: FileStamp,
                after: FileStamp?,
                found: ExtrasFound.Write?,
            ) {
                told += after
            }
        }

    private fun follow(uri: Uri, from: FileStamp, to: FileStamp) {
        followed += Triple(uri, from, to)
    }

    private val extras = FollowingExtras(others, ::follow)

    @Test
    fun theAppsWriteMovesTheMemoriesAlongAndTheOthersAreToldAsWell() {
        extras.written(song, before, after, null)
        assertEquals(listOf<FileStamp?>(after), told)
        assertEquals(listOf(Triple(song.uri, before, after)), followed)
    }

    @Test
    fun withoutAStampAfterTheWriteNothingIsMoved() {
        extras.written(song, before, null, null)
        assertEquals(listOf<FileStamp?>(null), told)
        assertEquals(emptyList<Triple<Uri, FileStamp, FileStamp>>(), followed)
    }

    @Test
    fun everythingElseIsTheOthersAnswer() {
        assertFalse(extras.wanted())
        assertSame(pending, extras.read(song, before, 7))
    }
}
