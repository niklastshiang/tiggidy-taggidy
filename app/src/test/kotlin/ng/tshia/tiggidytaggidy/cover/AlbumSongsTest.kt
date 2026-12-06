package ng.tshia.tiggidytaggidy.cover

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The album's other songs, from the index (SPEC-cover rule 4, decision 2). */
@RunWith(RobolectricTestRunner::class)
class AlbumSongsTest {
    private fun identity(group: String) =
        Identity("r", "t", "a", Release("x-$group", group, "LP", null, null), Via.TEXT, emptyList())

    private val song = TestRows.complete(1).copy(album = "Album", albumArtist = "Band")

    @Test
    fun songsWithTheSameAlbumAndAlbumArtistComparedNormalised() {
        val rows =
            listOf(
                song,
                TestRows.complete(2).copy(album = "ALBUM", albumArtist = "band"),
                TestRows.complete(3).copy(album = "Other", albumArtist = "Band"),
                TestRows.complete(4).copy(album = "Album", albumArtist = "Someone"),
            )
        val album = AlbumSongs({ rows }, { _, _ -> null })
        assertEquals(listOf(TestRows.uri(2)), album.of(song, null))
    }

    @Test
    fun aSongWithoutAnAlbumHasNoAlbumSongs() {
        val bare = song.copy(album = null)
        val album =
            AlbumSongs({ listOf(bare, TestRows.complete(2).copy(album = null)) }, { _, _ -> null })
        assertEquals(emptyList<Uri>(), album.of(bare, null))
    }

    @Test
    fun whenBothAreRecognisedTheReleaseGroupMustAgree() {
        val rows =
            listOf(
                song,
                TestRows.complete(2).copy(album = "Album", albumArtist = "Band"),
                TestRows.complete(3).copy(album = "Album", albumArtist = "Band"),
                TestRows.complete(4).copy(album = "Album", albumArtist = "Band"),
            )
        val groups = mapOf(TestRows.uri(2) to "g", TestRows.uri(3) to "deluxe")
        val album = AlbumSongs({ rows }, { uri, _ -> groups[uri]?.let { identity(it) } })
        assertEquals(
            listOf(TestRows.uri(2), TestRows.uri(4)),
            album.of(song, identity("g")),
        )
        assertEquals(
            listOf(TestRows.uri(2), TestRows.uri(3), TestRows.uri(4)),
            album.of(song, null),
        )
    }
}
