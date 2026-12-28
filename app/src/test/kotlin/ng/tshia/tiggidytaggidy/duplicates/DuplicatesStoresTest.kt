package ng.tshia.tiggidytaggidy.duplicates

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.KeptPair
import ng.tshia.tiggidytaggidy.core.Sound
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SongQueue
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What is kept of the duplicates (SPEC-duplicates, "Data"). That a fingerprint goes along in every
 * path that writes the file is in `TempoMemoryTest`, with the other memories.
 */
@RunWith(RobolectricTestRunner::class)
class DuplicatesStoresTest {
    private val db = QueueDatabase(RuntimeEnvironment.getApplication(), null)
    private val prints = SoundPrintMemory(db)
    private val kept = KeptDuplicates(db)
    private val trashed = TrashedFiles(db)
    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val written = FileStamp(1_200, 1_700_000_100, 43)

    @After fun tearDown() = db.close()

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    private fun file(id: Int) = TrashedFile(uri(id), "Song $id", null, "Music/$id.mp3")

    @Test
    fun aFingerprintHoldsForTheFileAsItWas() {
        prints.remember(uri(1), stamp, byteArrayOf(1, 2, 3, 4))
        prints.remember(uri(2), stamp, null)
        val sounds = prints.sounds((1..3).associate { uri(it) to stamp })
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), (sounds[uri(1)] as Sound.Print).bytes)
        assertEquals(Sound.None, sounds[uri(2)])
        assertEquals(Sound.NotYet, sounds[uri(3)])
        assertTrue(prints.knows(uri(2), stamp))
        for (other in
            listOf(
                stamp.copy(size = 1),
                stamp.copy(dateModified = 1),
                stamp.copy(generationModified = 1),
            )) {
            assertFalse(prints.knows(uri(1), other))
            assertEquals(Sound.NotYet, prints.sounds(mapOf(uri(1) to other))[uri(1)])
        }
    }

    @Test
    fun aFingerprintGoesAlongFromTheStampItHoldsAndFromNoOther() {
        prints.remember(uri(1), stamp, null)
        prints.follow(uri(1), stamp, written)
        assertTrue(prints.knows(uri(1), written))
        prints.follow(uri(1), stamp, FileStamp(5, 5, 5))
        assertTrue(prints.knows(uri(1), written))
        prints.forget(uri(1))
        assertFalse(prints.knows(uri(1), written))
    }

    @Test
    fun everyTwoOfTheKeptFilesAreAPairOnceAndCanBeAskedAboutAgain() {
        kept.keep(listOf(uri(3), uri(1), uri(2)))
        kept.keep(listOf(uri(1), uri(2)))
        fun pair(a: Int, b: Int) = KeptPair("${uri(a)}", "${uri(b)}")
        assertEquals(listOf(pair(1, 2), pair(1, 3), pair(2, 3)), kept.all())
        kept.askAgain(pair(1, 3))
        assertEquals(listOf(pair(1, 2), pair(2, 3)), kept.all())
    }

    @Test
    fun aFileIsAskedForThenDoneAndTheNewestIsFirst() {
        trashed.ask(listOf(file(1), file(2)), 100)
        trashed.ask(listOf(file(3)), 200)
        assertEquals(listOf(file(3), file(2), file(1)), trashed.all().map { it.file })
        assertTrue(trashed.all().none { it.done })
        val row = trashed.all().last()
        trashed.done(row.id)
        assertEquals(row.copy(done = true), trashed.all().last())
        // Asked for once more: the old row said what is not so any more.
        trashed.ask(listOf(file(1)), 300)
        assertEquals(listOf(file(1), file(3), file(2)), trashed.all().map { it.file })
        assertFalse(trashed.all().first().done)
    }

    @Test
    fun onlyAFileThatIsBackHasTheVolumesReadAgain() {
        val queue = SongQueue(db)
        queue.enqueue("external_primary", emptyList(), 1)
        trashed.ask(listOf(file(1), file(2)), 100)
        val (second, first) = trashed.all()
        trashed.drop(second.id)
        assertEquals(0, queue.rereads("external_primary"))
        trashed.back(first.id)
        assertEquals(1, queue.rereads("external_primary"))
        // A second tap finds no row, and marks nothing.
        trashed.back(first.id)
        assertEquals(1, queue.rereads("external_primary"))
        assertEquals(emptyList<TrashedRow>(), trashed.all())
    }
}
