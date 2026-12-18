package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import java.io.File
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.owner.askAcceptAll
import ng.tshia.tiggidytaggidy.shell.songsWithSuggestions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A genre that MusicBrainz gave and the file does not have (SPEC-suggestions 3, genre-mood-11) is
 * kept as a suggestion of the kind that differs, from what `genre-mood` remembers for the file's
 * stamp, with no request of its own: never ticked, never taken by "Accept all".
 */
@RunWith(RobolectricTestRunner::class)
class GenreDiffersTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val declined = Declined(db)
    private val identities = IdentityMemory(db)
    private val genres = GenreMoodMemory(db)
    private val index = SongIndex(db)

    private val differs by lazy {
        TagDiffers(identities, suggestions, declined, genres, index::get) { index.all() }
    }

    @After fun tearDown() = db.close()

    /** A song whose tags say the genre "Shoegaze" (the rows of the tests). */
    private fun song(id: Int = 1, genre: String? = "Shoegaze", codec: Codec? = null): IndexedSong {
        val row =
            TestRows.complete(id).let {
                it.copy(
                    genre = genre,
                    file = if (codec == null) it.file else it.file.copy(codec = codec),
                )
            }
        index.put(row)
        SongQueue(db)
            .enqueue("v", listOf(Song(row.uri, "Music/", "s$id.mp3", "audio/mpeg", 1, 1)), 1)
        return row
    }

    private fun musicbrainz(vararg names: String) =
        Field.found(names.toList(), GenreSource.MUSICBRAINZ)

    private fun genreRow(uri: Uri) = suggestions.all(uri).filter { it.item == SuggestionItem.GENRE }

    @Test
    fun aGenreThatMusicBrainzGaveAndTheFileDoesNotHaveIsKeptAsADifferenceAndIsNotTicked() {
        val row = song()
        genres.remember(row.uri, row.stamp, genre = musicbrainz("Dream Pop", "Noise Pop"))
        assertTrue(differs.sync(row.uri))
        val kept = genreRow(row.uri).single()
        assertEquals(SuggestionKind.DIFFERS, kept.kind)
        assertFalse(kept.ticked)
        assertEquals("Shoegaze", kept.before)
        assertEquals("""["Dream Pop","Noise Pop"]""", kept.after)
        assertEquals("musicbrainz", kept.source)
        assertEquals(row.stamp, kept.stamp)
        // The rows of the other items are none of it.
        assertEquals(1, suggestions.all(row.uri).size)
    }

    @Test
    fun nothingIsKeptWhereNothingDiffersOrTheMemoryIsNotMusicBrainzsAnswer() {
        val spelt = song(1, genre = "dream-pop")
        genres.remember(spelt.uri, spelt.stamp, genre = musicbrainz("Dream Pop"))
        val agrees = song(2, genre = "Shoegaze; Dream Pop")
        genres.remember(agrees.uri, agrees.stamp, genre = musicbrainz("Dream Pop"))
        val gap = song(3, genre = null)
        genres.remember(gap.uri, gap.stamp, genre = musicbrainz("Dream Pop"))
        val top = song(4, genre = "Electronic")
        genres.remember(top.uri, top.stamp, genre = musicbrainz("Hardstyle"))
        val heard = song(5)
        genres.remember(
            heard.uri,
            heard.stamp,
            genre = Field.found(listOf("Dream Pop"), GenreSource.HEARD),
        )
        val written = song(6)
        genres.remember(
            written.uri,
            written.stamp,
            genre = Field(FieldState.Written, listOf("Dream Pop"), GenreSource.MUSICBRAINZ),
        )
        val asked = song(7)
        genres.remember(asked.uri, asked.stamp, genre = Field.asked())
        val fresh = song(8)
        val other = song(9, codec = Codec.OTHER)
        genres.remember(other.uri, other.stamp, genre = musicbrainz("Dream Pop"))
        val behind = song(10)
        genres.remember(
            behind.uri,
            behind.stamp.copy(size = behind.stamp.size + 1),
            genre = musicbrainz("Dream Pop"),
        )
        differs.syncAll()
        val all = listOf(spelt, agrees, gap, top, heard, written, asked, fresh, other, behind)
        // The start does not look at every song; the song view's judging does.
        all.forEach { differs.sync(it.uri) }
        for (row in all) {
            assertEquals("${row.uri}", emptyList<Suggestion>(), genreRow(row.uri))
        }
    }

    @Test
    fun aNoIsNotAskedAgainAsLongAsTheFileSaysTheSameAndAnotherAnswerIsANewQuestion() {
        val row = song()
        genres.remember(row.uri, row.stamp, genre = musicbrainz("Dream Pop"))
        declined.decline(row.uri, SuggestionItem.GENRE, """["Dream Pop"]""", "Shoegaze")
        differs.syncAll()
        assertEquals(emptyList<Suggestion>(), genreRow(row.uri))
        genres.remember(row.uri, row.stamp, genre = musicbrainz("Noise Pop"))
        differs.sync(row.uri)
        assertEquals("""["Noise Pop"]""", genreRow(row.uri).single().after)
    }

    @Test
    fun aRowThatFillsOrMendsTheGenreStaysWhereItIs() {
        val row = song()
        val mends =
            Suggestion(
                row.uri,
                row.stamp,
                SuggestionItem.GENRE,
                SuggestionKind.MENDS,
                "Rock",
                """["Dream Pop"]""",
                "musicbrainz",
                true,
            )
        suggestions.put(mends)
        genres.remember(row.uri, row.stamp, genre = musicbrainz("Noise Pop"))
        assertFalse(differs.sync(row.uri))
        assertEquals(listOf(mends), genreRow(row.uri))
    }

    @Test
    fun syncingAgainChangesNothingAndTheRowGoesWhenTheMemoryNoLongerSaysIt() {
        val row = song()
        genres.remember(row.uri, row.stamp, genre = musicbrainz("Dream Pop"))
        assertTrue(differs.sync(row.uri))
        val first = genreRow(row.uri)
        assertFalse(differs.sync(row.uri))
        assertEquals(first, genreRow(row.uri))
        // The genre is in the file by now (written by the app): nothing differs.
        genres.markWritten(row.uri, row.stamp, genre = true)
        assertTrue(differs.sync(row.uri))
        assertEquals(emptyList<Suggestion>(), genreRow(row.uri))
    }

    @Test
    fun theIdentityIsNoBusinessOfTheGenreRowAndAnUnfollowedMemoryTakesNoRowAway() {
        val row = song()
        genres.remember(row.uri, row.stamp, genre = musicbrainz("Dream Pop"))
        identities.remember(row.uri, row.stamp, Recalled.NotFound(1u, 20_000))
        differs.sync(row.uri)
        assertEquals(1, genreRow(row.uri).size)
        // The index names a stamp the genre memory has not followed to: nothing is deleted on it.
        val next =
            row.copy(stamp = row.stamp.copy(generationModified = row.stamp.generationModified + 1))
        Suggestions.moveRows(db, row.uri, row.stamp, next.stamp)
        index.put(next)
        assertFalse(differs.sync(row.uri))
        assertEquals(listOf(next.stamp), genreRow(row.uri).map { it.stamp })
    }

    @Test
    fun theListAndTheCardAreTheSameRowsAndAcceptAllNeverTakesOne() {
        val row = song()
        genres.remember(row.uri, row.stamp, genre = musicbrainz("Dream Pop"))
        differs.sync(row.uri)
        assertEquals(setOf(row.uri), songsWithSuggestions(index.all(), suggestions))
        val plan = askAcceptAll(suggestions)
        assertEquals(0, plan.songs.size)
        assertEquals(1, plan.onlyDiffers)
    }

    @Test
    fun theSyncOfTheStartFindsTheSongsByTheirGenreMemoryAndTellsTheListOnce() {
        val rows = (1..3).map { song(it) }
        rows.forEach { genres.remember(it.uri, it.stamp, genre = musicbrainz("Dream Pop")) }
        var told = 0
        assertEquals(3, differs.syncAll { told++ })
        assertEquals(1, told)
        assertEquals(0, differs.syncAll { told++ })
        rows.forEach { assertEquals(1, genreRow(it.uri).size) }
    }

    @Test
    fun withoutAGenreMemoryTheGenreIsNotJudged() {
        val row = song()
        genres.remember(row.uri, row.stamp, genre = musicbrainz("Dream Pop"))
        val without =
            TagDiffers(identities, suggestions, declined, null, index::get) { index.all() }
        assertFalse(without.sync(row.uri))
        assertEquals(0, without.syncAll())
    }
}
