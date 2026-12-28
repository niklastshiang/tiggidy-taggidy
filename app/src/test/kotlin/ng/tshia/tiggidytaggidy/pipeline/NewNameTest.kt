package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.DeclinedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What follows a name the owner took over with "Use" (SPEC-names 10). */
@RunWith(RobolectricTestRunner::class)
class NewNameTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "new-name-test-${System.nanoTime()}.db"
    private val db = QueueDatabase(context, name)
    private val memory = PipelineMemory(db)
    private val identities = IdentityMemory(db)
    private val covers = CoverMemory(db)
    private val genres = GenreMoodMemory(db)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 200_000L, 1L)
    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val requeued = mutableListOf<Song>()
    private var started = 0
    private val newName =
        NewName(memory, identities, covers, genres, { requeued += it }, { started++ })
    private val identity = Identity("r1", "Song", "Band", null, Via.TEXT, emptyList())

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    @Test
    fun whatWasNotFoundUnderTheOldNameIsForgottenAndAskedAgain() {
        memory.remember(uri, stamp, Memory.NoLyrics(2u, 20_000))
        identities.remember(uri, stamp, Recalled.NotFound(2u, 20_000))
        covers.remember(uri, stamp, CoverRecalled.NoneFound(1u, 20_000))
        newName.written(song, stamp)
        assertEquals(Memory.New, memory.recall(uri, stamp))
        assertEquals(Recalled.New, identities.recall(uri, stamp))
        assertEquals(CoverRecalled.New, covers.recall(uri, stamp))
        assertEquals(listOf(song), requeued)
        assertEquals(1, started)
    }

    @Test
    fun aSongThatWasNotSureIsAskedAgainToo() {
        identities.remember(uri, stamp, Recalled.Unsure("two fit"))
        newName.written(song, stamp)
        assertEquals(Recalled.New, identities.recall(uri, stamp))
        assertEquals(listOf(song), requeued)
    }

    @Test
    fun whatWasFoundStaysAndStartsNoWork() {
        identities.remember(uri, stamp, Recalled.Found(identity))
        covers.remember(uri, stamp, CoverRecalled.Done(null))
        newName.written(song, stamp)
        assertEquals(Recalled.Found(identity), identities.recall(uri, stamp))
        assertEquals(CoverRecalled.Done(null), covers.recall(uri, stamp))
        assertEquals(emptyList<Song>(), requeued)
        assertEquals(0, started)
    }

    @Test
    fun onlyTheLyricsNotFoundAreEnoughToAskAgain() {
        memory.remember(uri, stamp, Memory.NoLyrics(1u, 20_000))
        identities.remember(uri, stamp, Recalled.Found(identity))
        newName.written(song, stamp)
        assertEquals(Memory.New, memory.recall(uri, stamp))
        assertEquals(Recalled.Found(identity), identities.recall(uri, stamp))
        assertEquals(listOf(song), requeued)
    }

    @Test
    fun aGenreMusicBrainzHadNoneForIsAskedAgainAndTheMoodStays() {
        genres.remember(uri, stamp, genre = Field.asked(), mood = Field.found(listOf("Dark")))
        newName.written(song, stamp)
        assertEquals(FieldState.NotYet, genres.recall(uri, stamp).genre.state)
        assertEquals(Field.found(listOf("Dark")), genres.recall(uri, stamp).mood)
        assertEquals(listOf(song), requeued)
        assertEquals(1, started)
    }

    @Test
    fun otherStatesOfTheGenreStayAndStartNoWork() {
        genres.remember(uri, stamp, genre = Field.found(listOf("Techno"), GenreSource.HEARD))
        newName.written(song, stamp)
        assertEquals(FieldState.Found, genres.recall(uri, stamp).genre.state)
        assertEquals(emptyList<Song>(), requeued)
        assertEquals(0, started)
    }

    private fun counted(at: FileStamp, days: Int) {
        memory.beginAttempt(uri, at)
        repeat(days) { memory.countFurtherFailure(uri, at, 20_000L + it) }
        memory.endAttempt(uri)
    }

    private fun furtherFailures(): Int =
        db.readableDatabase
            .rawQuery("SELECT later_failures FROM pipeline WHERE uri = ?", arrayOf(uri.toString()))
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }

    @Test
    fun aNewNameStartsTheCountOfFailedFurtherRequestsOver() {
        counted(stamp, 2)
        newName.written(song, stamp)
        assertEquals(0, furtherFailures())
        // Its day is forgotten too: the failure of the same day counts again.
        memory.beginAttempt(uri, stamp)
        assertEquals(0, memory.countFurtherFailure(uri, stamp, 20_001L))
    }

    @Test
    fun aNewNameStartsNoWorkForASongThatOnlyHadACount() {
        counted(stamp, 2)
        newName.written(song, stamp)
        assertEquals(emptyList<Song>(), requeued)
        assertEquals(0, started)
        assertEquals(Memory.New, memory.recall(uri, stamp))
    }

    @Test
    fun theCountOfAnotherStampIsNotTouchedOnTheWordOfAStampThatMayBeBehind() {
        val newer = stamp.copy(generationModified = 43)
        counted(newer, 2)
        // A caller that still holds the older stamp finds no row of its own.
        newName.written(song, stamp)
        assertEquals(2, furtherFailures())
    }

    @Test
    fun theCountOfTheNewNamesStampStartsOverAlsoOnARememberedMiss() {
        memory.remember(uri, stamp, Memory.NoLyrics(2u, 19_000))
        counted(stamp, 2)
        newName.written(song, stamp)
        // The remembered miss goes (it is forgotten under the old name), the count with its row.
        assertEquals(Memory.New, memory.recall(uri, stamp))
        assertEquals(0, furtherFailures())
    }

    private val queue = SongQueue(db)

    /** The song as the queue holds it after its last run. */
    private fun done() {
        queue.enqueue("external_primary", listOf(song), 1)
        queue.markDone(song)
    }

    private val words = OwnersWords()

    private val assigned =
        AssignedSong(db, memory, identities, covers, genres, queue, words) { started++ }

    @Test
    fun theMatchTheOwnerChoseIsWhatTheAppRemembersAndTheSongStartsOver() {
        done()
        memory.remember(uri, stamp, Memory.NoLyrics(2u, 20_000))
        identities.remember(uri, stamp, Recalled.NotFound(2u, 20_000))
        covers.remember(uri, stamp, CoverRecalled.NoneFound(1u, 20_000))
        assigned.written(song, stamp, identity)
        assertEquals(Recalled.Found(identity), identities.recall(uri, stamp))
        assertEquals(Memory.New, memory.recall(uri, stamp))
        assertEquals(CoverRecalled.New, covers.recall(uri, stamp))
        assertEquals(QueueState.QUEUED, queue.state(song))
        assertEquals(1, queue.requeues(uri))
        assertEquals(1, started)
    }

    @Test
    fun onlyTheNameForgetsWhatWasRecognisedBefore() {
        done()
        identities.remember(uri, stamp, Recalled.Found(identity))
        covers.remember(uri, stamp, CoverRecalled.KeptByOwner)
        assigned.written(song, stamp, null)
        assertEquals(Recalled.New, identities.recall(uri, stamp))
        assertEquals(OwnersWord(stamp, null, ownCover = true), words.of(uri))
        // The owner's own cover is no miss: it stays theirs.
        assertEquals(CoverRecalled.KeptByOwner, covers.recall(uri, stamp))
        assertEquals(QueueState.QUEUED, queue.state(song))
        assertEquals(1, started)
    }

    @Test
    fun whatHeTookTheTickFromIsHisNoAsLongAsTheFileSaysNothingThere() {
        done()
        val noes =
            listOf(
                DeclinedLine(SuggestionItem.ALBUM, "Randnotizen", ""),
                DeclinedLine(SuggestionItem.COVER, null, ""),
            )
        assigned.written(song, stamp, identity, noes)
        val declined = Declined(db)
        assertTrue(declined.holds(uri, SuggestionItem.ALBUM, ""))
        assertTrue(declined.holds(uri, SuggestionItem.COVER, ""))
        assertFalse(declined.holds(uri, SuggestionItem.YEAR, ""))
        assertFalse(declined.holds(uri, SuggestionItem.ALBUM, "Another"))
    }

    @Test
    fun hisWordGoesAlongWithEveryWriteOfTheFileItIsFor() {
        val later = stamp.copy(generationModified = 43)
        words.keep(uri, OwnersWord(stamp, identity, ownCover = true))
        words.follow(uri, later, stamp.copy(generationModified = 44))
        assertEquals(OwnersWord(stamp, identity, ownCover = true), words.of(uri))
        words.follow(uri, stamp, later)
        assertEquals(OwnersWord(later, identity, ownCover = true), words.of(uri))
        // An undo may have put another cover back.
        words.follow(uri, later, stamp, withCover = false)
        assertEquals(OwnersWord(stamp, identity, ownCover = false), words.of(uri))
        words.drop(uri)
        assertNull(words.of(uri))
    }
}
