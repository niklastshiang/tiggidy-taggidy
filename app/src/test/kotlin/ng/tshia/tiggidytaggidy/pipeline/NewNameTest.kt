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
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import org.junit.After
import org.junit.Assert.assertEquals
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
}
