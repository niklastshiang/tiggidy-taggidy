package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import java.io.File
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Edition
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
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
 * An album, a year or a track number that MusicBrainz knows otherwise than the file
 * (SPEC-suggestions 3, identify-17) is kept as a suggestion of the kind that differs, from what
 * identify remembers, with no request of its own.
 */
@RunWith(RobolectricTestRunner::class)
class TagDiffersTest {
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

    /** A song whose tags say album "Album", 1999, track 7 (the rows of the tests). */
    private fun song(id: Int = 1, codec: Codec? = null): IndexedSong {
        val row =
            TestRows.complete(id).let {
                if (codec == null) it else it.copy(file = it.file.copy(codec = codec))
            }
        index.put(row)
        SongQueue(db)
            .enqueue("v", listOf(Song(row.uri, "Music/", "s$id.mp3", "audio/mpeg", 1, 1)), 1)
        return row
    }

    private fun release(title: String, year: UShort?, track: UInt?) =
        Release("x", "g", title, year, track)

    private fun edition(year: UShort?, track: UInt?, later: Boolean = false) =
        Edition(year, track, later)

    /** The song is "Album" on MusicBrainz too, of 2001 and its track 7: only the year differs. */
    private fun sameAlbum(
        year: UShort? = 2001u,
        track: UInt? = 7u,
        editions: List<Edition> = listOf(edition(year, track)),
    ) =
        Recalled.Found(
            Identity(
                "r",
                "Title",
                "Artist",
                release("Album", year, track),
                Via.TEXT,
                emptyList(),
                editions = editions,
            ),
        )

    /** The song is on "Other Album" there, and nowhere on one named "Album". */
    private val otherAlbum =
        Recalled.Found(
            Identity(
                "r",
                "Title",
                "Artist",
                null,
                Via.TEXT,
                emptyList(),
                ownAlbum = release("Other Album", 2000u, 3u),
            ),
        )

    private fun rows(row: IndexedSong) =
        suggestions
            .of(row.uri, row.stamp)
            .filter {
                it.item in setOf(SuggestionItem.ALBUM, SuggestionItem.YEAR, SuggestionItem.TRACK)
            }
            .associateBy { it.item }

    @Test
    fun aYearOnTheSameAlbumThatDiffersIsKeptAsADifferenceAndIsNotTicked() {
        val row = song()
        identities.remember(row.uri, row.stamp, sameAlbum())
        assertTrue(differs.sync(row.uri))
        val kept = rows(row).getValue(SuggestionItem.YEAR)
        assertEquals(setOf(SuggestionItem.YEAR), rows(row).keys)
        assertEquals(SuggestionKind.DIFFERS, kept.kind)
        assertFalse(kept.ticked)
        assertEquals("1999", kept.before)
        assertEquals("2001", kept.after)
        assertEquals("musicbrainz", kept.source)
        assertEquals(row.stamp, kept.stamp)
    }

    @Test
    fun aTrackNumberOnTheSameAlbumThatDiffersIsKept() {
        val row = song()
        identities.remember(row.uri, row.stamp, sameAlbum(year = 1999u, track = 3u))
        differs.sync(row.uri)
        val kept = rows(row).getValue(SuggestionItem.TRACK)
        assertEquals(setOf(SuggestionItem.TRACK), rows(row).keys)
        assertEquals(SuggestionKind.DIFFERS, kept.kind)
        assertFalse(kept.ticked)
        assertEquals("7", kept.before)
        assertEquals("3", kept.after)
    }

    @Test
    fun anAlbumThatNamesNoReleaseOfTheSongIsKeptAsADifferenceToo() {
        val row = song()
        identities.remember(row.uri, row.stamp, otherAlbum)
        differs.sync(row.uri)
        val kept = rows(row).getValue(SuggestionItem.ALBUM)
        assertEquals(setOf(SuggestionItem.ALBUM), rows(row).keys)
        assertEquals(SuggestionKind.DIFFERS, kept.kind)
        assertFalse(kept.ticked)
        assertEquals("Album", kept.before)
        assertEquals("Other Album", kept.after)
        assertEquals("musicbrainz", kept.source)
    }

    @Test
    fun nothingIsKeptWithoutAnythingThatDiffersOrForAFileThatCannotBeWritten() {
        val same = song(1)
        identities.remember(same.uri, same.stamp, sameAlbum(year = 1999u, track = 7u))
        val notFound = song(2)
        identities.remember(notFound.uri, notFound.stamp, Recalled.NotFound(1u, 20_000))
        val unsure = song(3)
        identities.remember(unsure.uri, unsure.stamp, Recalled.Unsure("two fit"))
        val fresh = song(4)
        val other = song(5, codec = Codec.OTHER)
        identities.remember(other.uri, other.stamp, sameAlbum())
        // Remembered by release 6: no editions, so nothing is known of the others.
        val old = song(6)
        identities.remember(old.uri, old.stamp, sameAlbum(editions = emptyList()))
        differs.syncAll()
        for (row in listOf(same, notFound, unsure, fresh, other, old)) {
            assertEquals("${row.uri}", emptyMap<SuggestionItem, Suggestion>(), rows(row))
        }
    }

    @Test
    fun whatIsRememberedForAnotherStampOfTheFileIsNotItsSuggestion() {
        val row = song()
        identities.remember(row.uri, row.stamp.copy(size = row.stamp.size + 1), sameAlbum())
        differs.sync(row.uri)
        assertEquals(emptyMap<SuggestionItem, Suggestion>(), rows(row))
    }

    @Test
    fun aNoIsNotAskedAgainAsLongAsTheFileSaysTheSame() {
        val row = song()
        identities.remember(row.uri, row.stamp, sameAlbum())
        declined.decline(row.uri, SuggestionItem.YEAR, "2001", "1999")
        differs.syncAll()
        assertEquals(emptyMap<SuggestionItem, Suggestion>(), rows(row))
        // Another value is a new question; the no was for 2001.
        identities.remember(row.uri, row.stamp, sameAlbum(year = 2002u))
        differs.sync(row.uri)
        assertEquals("2002", rows(row).getValue(SuggestionItem.YEAR).after)
    }

    @Test
    fun aRowThatFillsOrMendsTheItemStaysWhereItIs() {
        val row = song()
        val fills =
            Suggestion(
                row.uri,
                row.stamp,
                SuggestionItem.YEAR,
                SuggestionKind.FILLS,
                null,
                "2001",
                "musicbrainz",
                true,
            )
        suggestions.put(fills)
        identities.remember(row.uri, row.stamp, sameAlbum(year = 2005u))
        assertFalse(differs.sync(row.uri))
        assertEquals(fills, rows(row).getValue(SuggestionItem.YEAR))
    }

    @Test
    fun syncingAgainChangesNothingAndTheRowFollowsTheMemoryWhenItChanges() {
        val row = song()
        identities.remember(row.uri, row.stamp, sameAlbum())
        assertTrue(differs.sync(row.uri))
        val first = rows(row)
        assertFalse(differs.sync(row.uri))
        assertEquals(first, rows(row))
        // Searched again: the year is the file's now.
        identities.remember(row.uri, row.stamp, sameAlbum(year = 1999u))
        assertTrue(differs.sync(row.uri))
        assertEquals(emptyMap<SuggestionItem, Suggestion>(), rows(row))
        assertFalse(differs.sync(row.uri))
    }

    @Test
    fun theThreeItemsAreKeptTogetherAndTakenAwayTogetherWhenNoneDiffers() {
        val row = song()
        val both = sameAlbum(year = 2001u, track = 3u)
        identities.remember(row.uri, row.stamp, both)
        differs.sync(row.uri)
        assertEquals(setOf(SuggestionItem.YEAR, SuggestionItem.TRACK), rows(row).keys)
        identities.remember(row.uri, row.stamp, Recalled.NotFound(1u, 20_000))
        differs.sync(row.uri)
        assertEquals(emptyMap<SuggestionItem, Suggestion>(), rows(row))
    }

    @Test
    fun theListAndTheCardAreTheSameRowsAndAcceptAllNeverTakesOne() {
        val row = song()
        identities.remember(row.uri, row.stamp, sameAlbum(track = 3u))
        differs.sync(row.uri)
        assertEquals(setOf(row.uri), songsWithSuggestions(index.all(), suggestions))
        val plan = askAcceptAll(suggestions)
        assertEquals(0, plan.songs.size)
        assertEquals(1, plan.onlyDiffers)
    }

    @Test
    fun theSyncOfTheStartFindsTheSongsAndTellsTheListOnceWhenItChangedSomething() {
        val rows = (1..3).map { song(it) }
        rows.forEach { identities.remember(it.uri, it.stamp, sameAlbum()) }
        var told = 0
        assertEquals(3, differs.syncAll { told++ })
        assertEquals(1, told)
        assertEquals(0, differs.syncAll { told++ })
        assertEquals(1, told)
        rows.forEach { assertEquals(setOf(SuggestionItem.YEAR), rows(it).keys) }
    }

    @Test
    fun aSongGoneFromTheIndexKeepsNoRow() {
        val row = song()
        identities.remember(row.uri, row.stamp, sameAlbum())
        differs.sync(row.uri)
        assertEquals(1, suggestions.all(row.uri).size)
        val other: Uri = TestRows.uri(77)
        differs.sync(other)
        assertEquals(emptyList<Suggestion>(), suggestions.all(other))
    }

    /**
     * A [TagDiffers] that lets [between] happen where the rows are stored, as another thread would.
     */
    private fun racing(between: () -> Unit): TagDiffers {
        var calls = 0
        return TagDiffers(
            identities,
            suggestions,
            declined,
            null,
            { uri ->
                if (++calls == 2) between()
                index.get(uri)
            },
        ) {
            index.all()
        }
    }

    @Test
    fun aNoThatArrivesWhileTheRowsAreStoredIsNotOverwritten() {
        val row = song()
        identities.remember(row.uri, row.stamp, sameAlbum())
        racing { declined.decline(row.uri, SuggestionItem.YEAR, "2001", "1999") }.sync(row.uri)
        assertEquals(emptyMap<SuggestionItem, Suggestion>(), rows(row))
    }

    @Test
    fun aRowThatArrivesWhileTheRowsAreStoredIsNotOverwritten() {
        val row = song()
        identities.remember(row.uri, row.stamp, sameAlbum())
        val fills =
            Suggestion(
                row.uri,
                row.stamp,
                SuggestionItem.YEAR,
                SuggestionKind.MENDS,
                "1999",
                "2002",
                "musicbrainz",
                true,
            )
        racing { suggestions.put(fills) }.sync(row.uri)
        assertEquals(fills, rows(row).getValue(SuggestionItem.YEAR))
    }
}
