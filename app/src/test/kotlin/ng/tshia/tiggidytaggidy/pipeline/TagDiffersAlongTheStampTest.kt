package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import java.io.File
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Edition
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.identify.Identifier
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.identify.SearchResult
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
 * The album, year and track number that differ (SPEC-suggestions 3, identify-17) along the file's
 * stamp: the app's own write moves the stamp, what is remembered and the rows follow it, and the
 * judging of the new stamp must neither bring back what was accepted nor lose or double what was
 * not (CLAUDE.md, "Triggers" and "Memories"). One table row per path that writes a file and moves
 * its stamp (SPEC-suggestions, "pipeline-28": the owner's write and change, the job, the alignment
 * service, the undo), each with the follow functions it really runs, in both orders of the index
 * naming the new stamp and the follow; and the window between the rows and the identity.
 */
@RunWith(RobolectricTestRunner::class)
class TagDiffersAlongTheStampTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val declined = Declined(db)
    private val identities = IdentityMemory(db)
    private val index = SongIndex(db)

    private val differs by lazy {
        TagDiffers(identities, suggestions, declined, null, index::get) { index.all() }
    }

    @After fun tearDown() = db.close()

    private val s0 = TestRows.stamp
    private val s1 = s0.copy(generationModified = s0.generationModified + 1)
    private val s2 = s0.copy(generationModified = s0.generationModified + 2)

    /** A song whose tags say album "Album", 1999, track 7. */
    private fun song(id: Int = 1): IndexedSong {
        val row = TestRows.complete(id)
        index.put(row)
        SongQueue(db)
            .enqueue("v", listOf(Song(row.uri, "Music/", "s$id.mp3", "audio/mpeg", 1, 1)), 1)
        return row
    }

    /**
     * MusicBrainz knows the song on "Album" too, of 2001 and its track 3: year and track differ.
     */
    private fun sameAlbum(year: UShort = 2001u, track: UInt = 3u) =
        Identity(
            "r",
            "Title",
            "Artist",
            Release("x", "g", "Album", year, track),
            Via.TEXT,
            emptyList(),
            editions = listOf(Edition(year, track, false)),
        )

    private fun waiting(uri: Uri) = suggestions.all(uri).associateBy { it.item }

    /** The song as remembered, with the rows of the two differences waiting at [s0]. */
    private var next = 1

    private fun withTwoDifferences(): IndexedSong {
        val row = song(next++)
        identities.remember(row.uri, s0, Recalled.Found(sameAlbum()))
        assertTrue(differs.sync(row.uri))
        assertEquals(setOf(SuggestionItem.YEAR, SuggestionItem.TRACK), waiting(row.uri).keys)
        return row
    }

    private class Path(val name: String, val follow: (Uri, FileStamp, FileStamp) -> Unit)

    /** What each path really runs after its write left the file at another stamp. */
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
            },
            Path("the alignment service's write") { u, b, a -> extrasFollow(db)(u, b, a) },
            Path("undo") { u, b, a -> undoFollow(db)(u, b, a) },
        )

    /**
     * The file went from [before] to [after] as [changed] says; the index names the new stamp
     * before the memories follow, or after them.
     */
    private fun written(
        row: IndexedSong,
        before: FileStamp,
        after: FileStamp,
        path: Path,
        indexFirst: Boolean,
        changed: (IndexedSong) -> IndexedSong = { it },
    ): IndexedSong {
        val next = changed(row).copy(stamp = after)
        if (indexFirst) index.put(next)
        path.follow(row.uri, before, after)
        if (!indexFirst) index.put(next)
        return next
    }

    @Test
    fun aWriteThatTouchedNeitherItemCarriesBothRowsOnceAndLosesNone() {
        for (path in paths) {
            for (indexFirst in listOf(true, false)) {
                val label = "${path.name}, index first: $indexFirst"
                val row = withTwoDifferences()
                val after = written(row, s0, s1, path, indexFirst)
                assertFalse(label, differs.sync(after.uri))
                val rows = waiting(after.uri)
                assertEquals(label, setOf(SuggestionItem.YEAR, SuggestionItem.TRACK), rows.keys)
                assertEquals(label, listOf(s1, s1), rows.values.map { it.stamp })
                assertEquals(
                    label,
                    listOf(SuggestionKind.DIFFERS, SuggestionKind.DIFFERS),
                    rows.values.map { it.kind },
                )
                assertEquals(label, listOf(false, false), rows.values.map { it.ticked })
                // Judged again and again, nothing moves.
                assertFalse(label, differs.sync(after.uri))
                assertEquals(label, 0, differs.syncAll())
                assertEquals(label, rows, waiting(after.uri))
            }
        }
    }

    @Test
    fun anAcceptedYearDoesNotComeBackAndTheOtherDifferenceIsCarriedOnce() {
        val path = paths.first()
        for (indexFirst in listOf(true, false)) {
            val row = withTwoDifferences()
            // The accept wrote the year and consumed its row in the same transaction.
            assertTrue(suggestions.remove(row.uri, s0, SuggestionItem.YEAR))
            val after = written(row, s0, s1, path, indexFirst) { it.copy(year = 2001u.toUShort()) }
            // The follow itself carried the row; no judging was needed for that.
            assertEquals(listOf(s1), suggestions.all(after.uri).map { it.stamp })
            assertFalse("index first: $indexFirst", differs.sync(after.uri))
            assertEquals(0, differs.syncAll())
            val rows = suggestions.all(after.uri)
            assertEquals(
                "index first: $indexFirst",
                listOf(SuggestionItem.TRACK),
                rows.map { it.item },
            )
            assertEquals(listOf(s1), rows.map { it.stamp })
        }
    }

    @Test
    fun afterAnUndoTheOtherDifferenceIsCarriedOnceAndNoRowIsLeftAtAnOldStamp() {
        val undo = paths.last()
        for (indexFirst in listOf(true, false)) {
            val row = withTwoDifferences()
            assertTrue(suggestions.remove(row.uri, s0, SuggestionItem.YEAR))
            val accepted =
                written(row, s0, s1, paths.first(), indexFirst) { it.copy(year = 2001u.toUShort()) }
            // The undo gives the file back as it was: the year is the old one again.
            val back =
                written(accepted, s1, s2, undo, indexFirst) { it.copy(year = 1999u.toUShort()) }
            // The follow itself carried the other row to the stamp the undo left.
            assertEquals(
                "index first: $indexFirst: carried by the follow",
                listOf(SuggestionItem.TRACK to s2),
                suggestions.all(back.uri).map { it.item to it.stamp },
            )
            differs.sync(back.uri)
            differs.syncAll()
            val rows = suggestions.all(back.uri)
            assertTrue("index first: $indexFirst", rows.all { it.stamp == s2 })
            assertEquals(
                "index first: $indexFirst: the other difference, once",
                1,
                rows.count { it.item == SuggestionItem.TRACK },
            )
            assertTrue(rows.all { it.kind == SuggestionKind.DIFFERS && !it.ticked })
            assertEquals(rows.map { it.item }.toSet().size, rows.size)
        }
    }

    private val s3 = s0.copy(generationModified = s0.generationModified + 3)

    /**
     * identify-19 (owner, 2026-12-18, "2. nein, nicht vorschlagen"): the year the owner accepted
     * and took back is not offered again, whichever write of the app moves the stamp after that
     * (the answer is kept by what the file said, not by its stamp, so no path can lose it). The
     * accept's own answer is the one `AcceptSuggestions` makes (`AcceptSuggestionsTest`); here it
     * is given as it makes it.
     */
    @Test
    fun aYearTakenBackIsNotOfferedAgainAfterAnyWriteButAChangeFromOutsideIsJudgedAfresh() {
        val undo = paths.last()
        for (later in paths) {
            for (indexFirst in listOf(true, false)) {
                val label = "then ${later.name}, index first: $indexFirst"
                val row = withTwoDifferences()
                // The accept: the year written and its row consumed, with the answer for the file's
                // year of then (1999), in the same transaction.
                assertTrue(suggestions.remove(row.uri, s0, SuggestionItem.YEAR))
                declined.decline(row.uri, SuggestionItem.YEAR, "2001", "1999")
                val accepted =
                    written(row, s0, s1, paths.first(), indexFirst) {
                        it.copy(year = 2001u.toUShort())
                    }
                differs.sync(accepted.uri)
                // The undo: the file says 1999 again.
                val back =
                    written(accepted, s1, s2, undo, indexFirst) { it.copy(year = 1999u.toUShort()) }
                differs.sync(back.uri)
                differs.syncAll()
                assertFalse(label, suggestions.all(back.uri).any { it.item == SuggestionItem.YEAR })
                // Another write of the app, which leaves the year alone.
                val later3 = written(back, s2, s3, later, indexFirst)
                differs.sync(later3.uri)
                differs.syncAll()
                assertFalse(label, suggestions.all(back.uri).any { it.item == SuggestionItem.YEAR })
                // Somebody else changes the year: the file says another one, judged afresh.
                index.put(later3.copy(year = 1980u.toUShort()))
                differs.sync(later3.uri)
                assertTrue(label, suggestions.all(back.uri).any { it.item == SuggestionItem.YEAR })
            }
        }
    }

    @Test
    fun retryBringsAYearTakenBackAnew() {
        val row = withTwoDifferences()
        assertTrue(suggestions.remove(row.uri, s0, SuggestionItem.YEAR))
        declined.decline(row.uri, SuggestionItem.YEAR, "2001", "1999")
        differs.sync(row.uri)
        assertFalse(suggestions.all(row.uri).any { it.item == SuggestionItem.YEAR })
        declined.forget(row.uri)
        differs.sync(row.uri)
        assertTrue(suggestions.all(row.uri).any { it.item == SuggestionItem.YEAR })
    }

    @Test
    fun aJudgingBetweenTheMoveOfTheRowsAndTheFollowOfTheIdentityTakesNoRowAway() {
        val row = withTwoDifferences()
        // The guard moved the rows and the index names the new stamp; the identity is still behind.
        Suggestions.moveRows(db, row.uri, s0, s1)
        index.put(row.copy(stamp = s1))
        val before = waiting(row.uri)
        assertFalse(differs.sync(row.uri))
        assertEquals(0, differs.syncAll())
        assertEquals(before, waiting(row.uri))
        assertEquals(setOf(SuggestionItem.YEAR, SuggestionItem.TRACK), before.keys)
        // The identity follows: still the same rows, none lost, none doubled.
        identities.follow(row.uri, s0, s1)
        assertFalse(differs.sync(row.uri))
        assertEquals(before, waiting(row.uri))
    }

    @Test
    fun aJudgingBetweenTheFollowOfTheIdentityAndTheMoveOfTheRowsLeavesOneRowAtTheNewStamp() {
        val row = withTwoDifferences()
        identities.follow(row.uri, s0, s1)
        index.put(row.copy(stamp = s1))
        differs.sync(row.uri)
        Suggestions.moveRows(db, row.uri, s0, s1)
        val rows = suggestions.all(row.uri)
        assertEquals(2, rows.size)
        assertEquals(listOf(s1, s1), rows.map { it.stamp })
        assertEquals(setOf(SuggestionItem.YEAR, SuggestionItem.TRACK), rows.map { it.item }.toSet())
    }

    @Test
    fun aSongRememberedAsNotFoundOrUnsureAtItsStampStillLosesItsRows() {
        for (now in listOf(Recalled.NotFound(1u, 20_000), Recalled.Unsure("two fit"))) {
            val row = withTwoDifferences()
            identities.remember(row.uri, s0, now)
            assertTrue("$now", differs.sync(row.uri))
            assertEquals("$now", emptyMap<SuggestionItem, Suggestion>(), waiting(row.uri))
        }
    }

    // ---- the job's identify step (ExtrasWiring: answered = answeredSyncs(differs)) ----------

    private fun details() =
        SongDetails(
            tags =
                SongTags(
                    "Title",
                    "Artist",
                    "Album",
                    null,
                    200_000u,
                    LyricsState(null, null, false),
                ),
            albumArtist = null,
            year = 1999u,
            trackNumber = 7u,
            genre = null,
            mood = null,
            bpm = null,
            cover = null,
            explicit = false,
            file = FileFacts(Codec.MP3, 128u, 44_100u, null, 2u),
        )

    @Test
    fun theIdentifyStepSyncsTheSongItAnsweredAndNoOther() {
        val answered = song(next++)
        val other = song(next++)
        // Another song was remembered with a difference earlier and not judged yet.
        identities.remember(other.uri, other.stamp, Recalled.Found(sameAlbum()))
        val names = NameDiffers(identities, suggestions, declined, index::get) { index.all() }
        val identifier =
            Identifier(
                search = { _, _ -> SearchResult.Answer(Choice.Match(sameAlbum())) },
                memory = identities,
                today = { 20_000L },
                answered = answeredSyncs(Differs(names, differs)),
            )
        val song = Song(answered.uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
        identifier.identify(song, answered.stamp, details())
        assertEquals(
            setOf(SuggestionItem.YEAR, SuggestionItem.TRACK),
            suggestions.all(answered.uri).map { it.item }.toSet(),
        )
        assertEquals(emptyList<Suggestion>(), suggestions.all(other.uri))
    }
}
