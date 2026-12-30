package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The rows of the texts the owner pasted (SPEC-own-lyrics 4). */
@RunWith(RobolectricTestRunner::class)
class OwnersLyricsTest {
    private val db = QueueDatabase(RuntimeEnvironment.getApplication(), null)
    private val texts = OwnersLyrics(db)
    private val memory = PipelineMemory(db)
    private val stamp = FileStamp(1, 2, 3)

    @After fun close() = db.close()

    private fun song(id: Int): Song {
        val uri = Uri.parse("content://media/external/audio/media/$id")
        return Song(uri, "Music/", "$id.mp3", "audio/mpeg", 1, id.toLong())
    }

    private fun save(id: Int, text: String) {
        SongQueue(db).enqueue("external_primary", listOf(song(id)), 10)
        texts.save(song(id).uri, text)
    }

    @Test
    fun aSavedTextWaitsInTheOrderOfSavingAndEndsWhatWasRememberedOfTheLyrics() {
        save(2, "two")
        memory.remember(song(1).uri, stamp, Memory.Waiting("the app's"))
        save(1, "one")
        assertEquals(listOf("two", "one"), texts.waiting().map { it.text })
        assertEquals(song(2), texts.waiting().first().song)
        assertEquals(Memory.New, memory.recall(song(1).uri, stamp))
        // Changed, it goes to the end: there is one text per song.
        save(2, "two again")
        assertEquals(listOf("one", "two again"), texts.waiting().map { it.text })
    }

    @Test
    fun onlyATextThatWaitsIsWorkButEachOneIsTheOwners() {
        for (state in OwnTextState.entries) {
            save(1, "one")
            texts.settle(song(1).uri, "one", state)
            assertEquals(state.name, state == OwnTextState.WAITING, texts.waiting().isNotEmpty())
            assertTrue(state.name, texts.has(song(1).uri))
            assertEquals(mapOf(song(1).uri to state), texts.states())
        }
    }

    @Test
    fun theAppsTextIsNoWorkForASongWithATextOfTheOwners() {
        save(1, "one")
        // A turn that had the song when the text was pasted stores what it found afterwards.
        memory.remember(song(1).uri, stamp, Memory.Waiting("the app's"))
        assertEquals(0, memory.toAlign())
        texts.written(song(1).uri, "one")
        assertNull(texts.of(song(1).uri))
        assertEquals(Memory.New, memory.recall(song(1).uri, stamp))
    }

    @Test
    fun whatAnAlignmentOfTheOldTextBringsNeverSettlesTheChangedOne() {
        save(1, "old")
        save(1, "new")
        texts.settle(song(1).uri, "old", OwnTextState.MISFIT)
        texts.written(song(1).uri, "old")
        assertFalse(texts.beginAttempt(song(1).uri, "old"))
        assertFalse(texts.isWaiting(song(1).uri, "old"))
        assertEquals(OwnText("new", OwnTextState.WAITING), texts.of(song(1).uri))
    }

    @Test
    fun aTextGoesWithItsSong() {
        save(1, "one")
        SongQueue(db).remove(song(1).uri)
        assertFalse(texts.has(song(1).uri))
    }
}
