package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeRecord
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.ChangedItem
import ng.tshia.tiggidytaggidy.library.RunSong
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The rows of the dialog of "Undo the last run": title, artist, order, the gone and the empty. */
@RunWith(RobolectricTestRunner::class)
class LastRunRowsTest {
    private fun uri(n: Int) = Uri.parse("content://media/external/audio/media/$n")

    private fun song(n: Int, name: String = "file$n.mp3") =
        Song(uri(n), "Music/", name, "audio/mpeg", 1000, 1)

    private fun indexed(n: Int, title: String?, artist: String?, name: String = "file$n.mp3") =
        TestRows.complete(n).copy(displayName = name, title = title, artist = artist)

    private val year =
        ChangeRecord(listOf(ChangedItem(ChangeItem.YEAR, null, ChangeValue.Number(1))))

    private fun runSong(n: Int, record: ChangeRecord? = year, known: Boolean = true) =
        RunSong(uri(n), 100, record, known)

    private fun rows(
        songs: List<RunSong>,
        indexed: List<IndexedSong>,
        known: List<Song> =
            songs.filter { it.known }.map { song(it.uri.lastPathSegment!!.toInt()) },
    ) = runRows(songs, known.associateBy { it.uri }, indexed.associateBy { it.uri })

    @Test
    fun theRowsAreOrderedByTitleWithoutRegardToCaseThenArtistThenUri() {
        val list =
            rows(
                listOf(runSong(1), runSong(2), runSong(3), runSong(4), runSong(5)),
                listOf(
                    indexed(1, "beta", "Z"),
                    indexed(2, "Alpha", "B"),
                    indexed(3, "alpha", "A"),
                    indexed(4, "Beta", "Z"),
                    indexed(5, "Ärger", null),
                ),
            )
        // "Alpha" and "alpha" tie on the title and are told apart by the artist; "beta" and "Beta"
        // tie on both and are told apart by the uri; the umlaut sorts with its letter.
        assertEquals(listOf(3, 2, 5, 1, 4).map { uri(it) }, list.map { it.uri })
    }

    @Test
    fun theOrderIsTheSameWhateverOrderTheStepsComeIn() {
        val songs = (1..6).map { runSong(it) }
        val data = (1..6).map { indexed(it, "t${7 - it}", null) }
        assertEquals(6, rows(songs, data).size)
        assertEquals(rows(songs, data), rows(songs.reversed(), data))
    }

    @Test
    fun aSongWithoutATitleHasItsFileNameAndABlankArtistIsNone() {
        val list = rows(listOf(runSong(1)), listOf(indexed(1, " ", "  ", name = "track07.mp3")))
        assertEquals("track07.mp3", list.single().title)
        assertEquals(null, list.single().artist)
    }

    @Test
    fun aSongTheIndexDoesNotHoldHasTheNameTheQueueKnows() {
        val list = rows(listOf(runSong(1)), emptyList(), known = listOf(song(1, "queue.mp3")))
        assertEquals("queue.mp3", list.single().title)
    }

    @Test
    fun aSongWhoseFileIsGoneIsLastWithNoTitle() {
        val list =
            rows(
                listOf(runSong(1, known = false), runSong(2), runSong(3, known = false)),
                listOf(indexed(1, "Aaa", null), indexed(2, "Zzz", null)),
            )
        assertEquals(listOf(uri(2), uri(1), uri(3)), list.map { it.uri })
        assertEquals(listOf(false, true, true), list.map { it.gone })
        assertEquals(listOf("Zzz", null, null), list.map { it.title })
    }

    @Test
    fun whatTheRunChangedComesFromTheRecordAndNoRecordIsNoDetails() {
        val list =
            rows(
                listOf(
                    runSong(1),
                    runSong(2, record = null),
                    runSong(3, record = ChangeRecord(emptyList())),
                    runSong(4, record = ChangeRecord(emptyList(), beforeRead = false)),
                ),
                (1..4).map { indexed(it, "t$it", null) },
            )
        assertTrue(list[0].body is CardBody.Items)
        assertEquals(CardBody.NoDetails, list[1].body)
        assertEquals(CardBody.NothingVisible, list[2].body)
        assertEquals(CardBody.NoDetails, list[3].body)
    }

    @Test
    fun noStepsGiveNoRowsAndHundredsGiveEveryRowOnce() {
        assertEquals(emptyList<RunRow>(), rows(emptyList(), emptyList()))
        val songs = (1..800).map { runSong(it) }
        val list = rows(songs, (1..800).map { indexed(it, "Song $it", "Artist") })
        assertEquals(800, list.size)
        assertEquals(800, list.map { it.uri }.toSet().size)
    }
}
