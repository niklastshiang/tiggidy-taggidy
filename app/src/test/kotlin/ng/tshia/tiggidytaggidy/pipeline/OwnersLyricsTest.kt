package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import java.io.File
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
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
    fun aSuggestionForTheLyricsEndsWithTheSaveWhateverItsStampAndTheOthersStay() {
        val folder = File(RuntimeEnvironment.getApplication().cacheDir, "own-suggestions")
        val suggestions = Suggestions(db, folder)
        fun keep(id: Int, at: FileStamp, item: SuggestionItem) =
            suggestions.put(
                Suggestion(
                    song(id).uri,
                    at,
                    item,
                    SuggestionKind.FILLS,
                    null,
                    "x",
                    "test",
                    ticked = true,
                ),
            )
        SongQueue(db).enqueue("external_primary", listOf(song(1), song(2)), 10)
        val older = FileStamp(4, 5, 6)
        keep(1, stamp, SuggestionItem.LYRICS)
        keep(1, older, SuggestionItem.LYRICS)
        keep(1, stamp, SuggestionItem.ALBUM)
        keep(2, stamp, SuggestionItem.LYRICS)
        texts.save(song(1).uri, "one")
        assertEquals(listOf(SuggestionItem.ALBUM), suggestions.all(song(1).uri).map { it.item })
        assertEquals(listOf(SuggestionItem.LYRICS), suggestions.all(song(2).uri).map { it.item })
        folder.deleteRecursively()
    }

    @Test
    fun aTextGoesWithItsSong() {
        save(1, "one")
        SongQueue(db).remove(song(1))
        assertFalse(texts.has(song(1).uri))
    }
}
