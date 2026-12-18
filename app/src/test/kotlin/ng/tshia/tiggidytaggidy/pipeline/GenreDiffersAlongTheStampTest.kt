package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import java.io.File
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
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
import ng.tshia.tiggidytaggidy.shell.owner.memoriesFollow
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
 * The genre that differs (SPEC-suggestions 3, genre-mood-11) along the file's stamp: the app's own
 * write moves the stamp, what is remembered and the rows follow it, and the judging of the new
 * stamp must neither bring back what was accepted nor lose or double what was not (CLAUDE.md,
 * "Triggers" and "Memories"). One table row per path that writes a file, each with the follow
 * functions it really runs, in both orders of the index naming the new stamp and the follow.
 */
@RunWith(RobolectricTestRunner::class)
class GenreDiffersAlongTheStampTest {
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

    private val s0 = TestRows.stamp
    private val s1 = s0.copy(generationModified = s0.generationModified + 1)
    private val s2 = s0.copy(generationModified = s0.generationModified + 2)
    private var next = 1

    private fun withDifference(): IndexedSong {
        val row = song(next++)
        genres.remember(row.uri, s0, genre = musicbrainz("Dream Pop"))
        assertTrue(differs.sync(row.uri))
        assertEquals(1, genreRow(row.uri).size)
        return row
    }

    private class Path(val name: String, val follow: (Uri, FileStamp, FileStamp) -> Unit)

    private val paths =
        listOf(
            Path("owner's write (Accept, own change)") { u, b, a ->
                Suggestions.moveRows(db, u, b, a)
                memoriesFollow(db)(u, b, a)
            },
            Path("the job's write") { u, b, a ->
                Suggestions.moveRows(db, u, b, a)
                SuggestionPlans(suggestions, declined, index::get).follow(u, b, a)
                identities.follow(u, b, a)
                genres.follow(u, b, a)
            },
            Path("the alignment service's write") { u, b, a -> extrasFollow(db)(u, b, a) },
            Path("undo") { u, b, a -> undoFollow(db)(u, b, a) },
        )

    private fun written(
        row: IndexedSong,
        before: FileStamp,
        after: FileStamp,
        path: Path,
        indexFirst: Boolean,
        changed: (IndexedSong) -> IndexedSong = { it },
    ): IndexedSong {
        val moved = changed(row).copy(stamp = after)
        if (indexFirst) index.put(moved)
        path.follow(row.uri, before, after)
        if (!indexFirst) index.put(moved)
        return moved
    }

    @Test
    fun aWriteThatLeftTheGenreAloneCarriesTheRowOnceAndLosesNone() {
        for (path in paths) {
            for (indexFirst in listOf(true, false)) {
                val label = "${path.name}, index first: $indexFirst"
                val row = withDifference()
                val after = written(row, s0, s1, path, indexFirst)
                differs.sync(after.uri)
                differs.syncAll()
                val rows = genreRow(after.uri)
                assertEquals(label, 1, rows.size)
                assertEquals(label, s1, rows.single().stamp)
                assertEquals(label, SuggestionKind.DIFFERS, rows.single().kind)
                assertFalse(label, rows.single().ticked)
                assertFalse(label, differs.sync(after.uri))
                assertEquals(label, 0, differs.syncAll())
                assertEquals(label, rows, genreRow(after.uri))
            }
        }
    }

    @Test
    fun anAcceptedGenreDoesNotComeBackAndAnUndoDoesNotOfferItAgain() {
        for (indexFirst in listOf(true, false)) {
            val row = withDifference()
            // The accept wrote the genre and consumed its row in the same transaction, which also
            // made the answer for the genre the file said then (identify-19, owner, 2026-12-18).
            assertTrue(suggestions.remove(row.uri, s0, SuggestionItem.GENRE))
            declined.decline(row.uri, SuggestionItem.GENRE, "[\"Dream Pop\"]", "Shoegaze")
            val accepted =
                written(row, s0, s1, paths.first(), indexFirst) { it.copy(genre = "Dream Pop") }
            differs.sync(accepted.uri)
            differs.syncAll()
            assertEquals(
                "index first: $indexFirst",
                emptyList<Suggestion>(),
                genreRow(accepted.uri),
            )
            // The undo gives the old genre back: it differs again, but the owner took it back, so
            // it is not offered again.
            val back =
                written(accepted, s1, s2, paths.last(), indexFirst) { it.copy(genre = "Shoegaze") }
            differs.sync(back.uri)
            differs.syncAll()
            assertEquals("index first: $indexFirst", emptyList<Suggestion>(), genreRow(back.uri))
            assertTrue(suggestions.all(back.uri).none { it.stamp != s2 })
        }
    }

    @Test
    fun aJudgingBetweenTheMoveOfTheRowsAndTheFollowOfTheMemoryTakesNoRowAway() {
        val row = withDifference()
        Suggestions.moveRows(db, row.uri, s0, s1)
        index.put(row.copy(stamp = s1))
        val before = genreRow(row.uri)
        assertFalse(differs.sync(row.uri))
        assertEquals(0, differs.syncAll())
        assertEquals(before, genreRow(row.uri))
        genres.follow(row.uri, s0, s1)
        assertFalse(differs.sync(row.uri))
        assertEquals(before, genreRow(row.uri))
    }

    @Test
    fun aJudgingBetweenTheFollowOfTheMemoryAndTheMoveOfTheRowsLeavesOneRowAtTheNewStamp() {
        val row = withDifference()
        genres.follow(row.uri, s0, s1)
        index.put(row.copy(stamp = s1))
        differs.sync(row.uri)
        Suggestions.moveRows(db, row.uri, s0, s1)
        assertEquals(listOf(s1), genreRow(row.uri).map { it.stamp })
    }

    @Test
    fun theJobsOwnWriteOfTheFoundGenreBringsNoRowAndLosesNone() {
        // The file lacked a genre, the job found one at MusicBrainz and wrote it: markWritten.
        val row = song(next++, genre = null)
        genres.remember(row.uri, s0, genre = musicbrainz("Dream Pop"))
        differs.sync(row.uri)
        assertEquals(emptyList<Suggestion>(), genreRow(row.uri))
        val after = written(row, s0, s1, paths[1], true) { it.copy(genre = "Dream Pop") }
        differs.sync(after.uri)
        assertEquals(emptyList<Suggestion>(), genreRow(after.uri))
        genres.markWritten(after.uri, s1, genre = true)
        differs.sync(after.uri)
        differs.syncAll()
        assertEquals(emptyList<Suggestion>(), genreRow(after.uri))
    }
}
