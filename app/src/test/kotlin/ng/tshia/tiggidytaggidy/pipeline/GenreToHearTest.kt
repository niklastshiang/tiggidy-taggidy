package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Which songs the service hears for their genre (SPEC-genre-mood 1, 3, 8, 9). */
@RunWith(RobolectricTestRunner::class)
class GenreToHearTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val memory = GenreMoodMemory(db)
    private val identity =
        Identity(
            "rec-1",
            "Song",
            "Band",
            Release("rel-1", "grp-1", "LP", 1990u, 3u),
            Via.TEXT,
            emptyList(),
        )

    private var bar = setOf(BarItem.SUBGENRE)
    private var recalled: Recalled = Recalled.New
    private var aloneUris = emptySet<Uri>()
    private val rows = mutableListOf<IndexedSong>()

    private val due =
        GenreMoodDue(
            memory,
            { _, _ -> recalled },
            { rows },
            { uri, _ -> uri in aloneUris },
            { bar },
            { true },
            { null },
        )

    @After fun tearDown() = db.close()

    private fun row(id: Int, origin: Origin = Origin.NEW, added: Long = 1_700_000_000L) =
        TestRows.bare(id, added, origin).also { rows += it }

    private fun hear(includeBacklog: Boolean = true) = due.toHear(includeBacklog).map { it.uri }

    private fun uri(id: Int) = TestRows.uri(id)

    @Test
    fun aSongMusicBrainzHadNoGenreForIsHeard() {
        val song = row(1)
        memory.remember(song.uri, song.stamp, genre = Field.asked())
        assertEquals(listOf(uri(1)), hear())
    }

    @Test
    fun aSongNotYetAskedIsHeardOnlyWhenIdentifyDidNotRecogniseIt() {
        row(1)
        val cases =
            listOf(
                Recalled.New to false,
                Recalled.Found(identity) to false,
                Recalled.NotFound(1u, 20_000) to true,
                Recalled.Unsure("two songs") to true,
            )
        for ((answer, heard) in cases) {
            recalled = answer
            assertEquals("$answer", if (heard) listOf(uri(1)) else emptyList<Uri>(), hear())
        }
    }

    @Test
    fun aSongWhoseGenreIsFoundWrittenOrCannotBeHeardIsNotHeard() {
        recalled = Recalled.NotFound(1u, 20_000)
        val fields =
            listOf(
                Field.found(listOf("Hardstyle"), GenreSource.HEARD),
                Field.found(listOf("Hardstyle"), GenreSource.HEARD),
                Field.cannotBeHeard(),
                Field.nothingHeard(),
            )
        for ((i, field) in fields.withIndex()) {
            val song = row(i + 1)
            memory.remember(song.uri, song.stamp, genre = field)
            if (i == 1) memory.markWritten(song.uri, song.stamp, genre = true)
        }
        assertEquals(emptyList<Uri>(), hear())
    }

    @Test
    fun aSongWhoseGenreTheBarDoesNotMissIsNotHeard() {
        recalled = Recalled.NotFound(1u, 20_000)
        rows += TestRows.bare(1).copy(genre = "Hardstyle")
        rows += TestRows.bare(2).copy(genre = "Electronic")
        assertEquals(listOf(uri(2)), hear())
    }

    @Test
    fun nothingIsHeardWhileSubgenreIsNotOnTheBar() {
        recalled = Recalled.NotFound(1u, 20_000)
        row(1)
        bar = setOf(BarItem.MOOD)
        assertEquals(emptyList<Uri>(), hear())
    }

    @Test
    fun aSongLeftAloneIsNotHeard() {
        recalled = Recalled.NotFound(1u, 20_000)
        row(1)
        row(2)
        aloneUris = setOf(uri(1))
        assertEquals(listOf(uri(2)), hear())
    }

    @Test
    fun newSongsComeBeforeExistingOnesAndExistingOnesNeedTheSetting() {
        recalled = Recalled.NotFound(1u, 20_000)
        row(1, Origin.BACKLOG, added = 10)
        row(2, Origin.NEW, added = 30)
        row(3, Origin.NEW, added = 20)
        row(4, Origin.BACKLOG, added = 5)
        assertEquals(listOf(uri(3), uri(2), uri(4), uri(1)), hear())
        assertEquals(listOf(uri(3), uri(2)), hear(includeBacklog = false))
    }

    @Test
    fun afterTheServicesWriteTheSongIsNeitherHeardNorTakenUpByTheJob() {
        // SPEC-genre-mood 15: the heard genre is written, the memory went along to the new stamp
        // and the index row shows the genre now.
        recalled = Recalled.NotFound(1u, 20_000)
        val before = row(1)
        val after = before.stamp.copy(size = before.stamp.size + 40, generationModified = 43)
        memory.remember(
            before.uri,
            before.stamp,
            genre = Field.found(listOf("Hardstyle"), GenreSource.HEARD),
        )
        assertEquals(emptyList<Uri>(), hear())
        assertEquals(listOf(uri(1)), due.songs())
        memory.follow(before.uri, before.stamp, after)
        memory.markWritten(before.uri, after, genre = true)
        rows.clear()
        rows += before.copy(stamp = after, genre = "Hardstyle")
        assertEquals(emptyList<Uri>(), hear())
        assertEquals(emptyList<Uri>(), due.songs())
    }
}
