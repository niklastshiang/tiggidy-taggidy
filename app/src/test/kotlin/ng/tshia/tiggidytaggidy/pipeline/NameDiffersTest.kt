package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import java.io.File
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Suggestion as Heard
import ng.tshia.tiggidytaggidy.core.SuggestionKind as HeardKind
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.NamesKept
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
 * A swapped, misspelt or by-sound name (SPEC-names 6) is kept as a suggestion of the item name that
 * differs, from what identify remembers, with no request of its own (SPEC-names 8, app-shell-74).
 */
@RunWith(RobolectricTestRunner::class)
class NameDiffersTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val declined = Declined(db)
    private val identities = IdentityMemory(db)
    private val index = SongIndex(db)

    private val differs by lazy {
        NameDiffers(identities, suggestions, declined, index::get) { index.all() }
    }

    @After fun tearDown() = db.close()

    /** A song whose tags say "Band" as title and "Song" as artist. */
    private fun song(id: Int = 1, codec: Codec? = null): IndexedSong {
        val row =
            TestRows.complete(id).copy(title = "Band", artist = "Song").let {
                if (codec == null) it else it.copy(file = it.file.copy(codec = codec))
            }
        index.put(row)
        SongQueue(db)
            .enqueue("v", listOf(Song(row.uri, "Music/", "s$id.mp3", "audio/mpeg", 1, 1)), 1)
        return row
    }

    private val swapped = Heard("Song", "Band", HeardKind.SWAPPED)
    private val notFound = Recalled.NotFound(1u, 20_000, swapped)
    private val heard =
        Recalled.Found(Identity("r", "Song", "Band", null, Via.FINGERPRINT, emptyList()))

    private fun tidy(row: IndexedSong) =
        Suggestion(
            row.uri,
            row.stamp,
            SuggestionItem.NAME,
            SuggestionKind.MENDS,
            null,
            """{"names":["Band",null]}""",
            "cleaning",
            true,
        )

    private fun nameRows(row: IndexedSong) =
        suggestions.of(row.uri, row.stamp).filter { it.item == SuggestionItem.NAME }

    @Test
    fun aSwappedNameIsKeptAsANameThatDiffersAndIsNotTicked() {
        val row = song()
        identities.remember(row.uri, row.stamp, notFound)
        differs.sync(row.uri)
        val kept = nameRows(row).single()
        assertEquals(SuggestionKind.DIFFERS, kept.kind)
        assertFalse(kept.ticked)
        assertEquals("""{"names":["Song","Band"]}""", kept.after)
        assertEquals(Declined.nameSaid("Band", "Song"), kept.before)
        assertEquals("musicbrainz", kept.source)
        assertEquals(row.stamp, kept.stamp)
    }

    @Test
    fun aNameHeardByItsSoundIsKeptWithItsOwnSource() {
        val row = song()
        identities.remember(row.uri, row.stamp, heard)
        differs.sync(row.uri)
        val kept = nameRows(row).single()
        assertEquals(SuggestionKind.DIFFERS, kept.kind)
        assertEquals("heard", kept.source)
    }

    @Test
    fun nothingIsKeptWithoutAnythingToSuggestOrForAFileThatCannotBeWritten() {
        val none = song(1)
        identities.remember(none.uri, none.stamp, Recalled.NotFound(1u, 20_000))
        val unsure = song(2)
        identities.remember(unsure.uri, unsure.stamp, Recalled.Unsure("two fit"))
        val fresh = song(3)
        val other = song(4, codec = Codec.OTHER)
        identities.remember(other.uri, other.stamp, notFound)
        // Heard under the name its tags have: mere spelling.
        val same = song(5).copy(title = "song", artist = "BAND").also(index::put)
        identities.remember(same.uri, same.stamp, heard)
        differs.syncAll()
        for (row in listOf(none, unsure, fresh, other, same)) {
            assertEquals("${row.uri}", emptyList<Suggestion>(), nameRows(row))
        }
    }

    @Test
    fun aNameTheOwnerKeptSinceReleaseFiveStaysANoAndAFreshNoToo() {
        val kept = song(1)
        identities.remember(kept.uri, kept.stamp, notFound)
        NamesKept(db).keep(kept.uri, "Band", "Song")
        val noed = song(2)
        identities.remember(noed.uri, noed.stamp, notFound)
        declined.decline(
            noed.uri,
            SuggestionItem.NAME,
            """{"names":["Song","Band"]}""",
            Declined.nameSaid("Band", "Song"),
        )
        differs.syncAll()
        assertEquals(emptyList<Suggestion>(), nameRows(kept))
        assertEquals(emptyList<Suggestion>(), nameRows(noed))
    }

    @Test
    fun whatIsRememberedForAnotherStampOfTheFileIsNotItsSuggestion() {
        val row = song()
        identities.remember(row.uri, row.stamp.copy(size = row.stamp.size + 1), notFound)
        differs.sync(row.uri)
        assertEquals(emptyList<Suggestion>(), nameRows(row))
    }

    @Test
    fun theSuggestionsOfReleaseSixAppearWithoutANewLookup() {
        val rows = (1..3).map { song(it) }
        rows.forEach { identities.remember(it.uri, it.stamp, notFound) }
        differs.syncAll()
        rows.forEach { assertEquals(SuggestionKind.DIFFERS, nameRows(it).single().kind) }
    }

    @Test
    fun syncingAgainChangesNothingAndLeavesATidyingUpOfTheSameNameAlone() {
        val row = song()
        identities.remember(row.uri, row.stamp, notFound)
        differs.sync(row.uri)
        val first = nameRows(row).single()
        differs.sync(row.uri)
        assertEquals(listOf(first), nameRows(row))
        // The manual mode's tidying up of the name took the place of the row: it stays.
        suggestions.put(tidy(row))
        differs.sync(row.uri)
        assertEquals(listOf(tidy(row)), nameRows(row))
    }

    @Test
    fun whenTheSongIsIdentifiedAnewTheRowFollowsTheMemory() {
        val row = song()
        identities.remember(row.uri, row.stamp, notFound)
        differs.sync(row.uri)
        // Searched again: nothing like it this time.
        identities.remember(row.uri, row.stamp, Recalled.NotFound(2u, 20_007))
        differs.sync(row.uri)
        assertEquals(emptyList<Suggestion>(), nameRows(row))
        // A tidying up is not a name that differs: it is not taken away.
        suggestions.put(tidy(row))
        differs.sync(row.uri)
        assertEquals(listOf(tidy(row)), nameRows(row))
    }

    @Test
    fun theListsLineAndTheCardAreTheSameRows() {
        val row = song()
        identities.remember(row.uri, row.stamp, notFound)
        differs.sync(row.uri)
        assertEquals(setOf(row.uri), songsWithSuggestions(index.all(), suggestions))
        // A no (the card's "Decline all", or a kept name): the row goes, the song no longer counts,
        // and the next sync does not bring it back.
        val taken = nameRows(row).single()
        declined.decline(
            row.uri,
            SuggestionItem.NAME,
            taken.after,
            Declined.nameSaid("Band", "Song"),
        )
        suggestions.remove(row.uri, row.stamp, SuggestionItem.NAME)
        differs.syncAll()
        assertEquals(emptySet<android.net.Uri>(), songsWithSuggestions(index.all(), suggestions))
    }

    @Test
    fun aNameThatDiffersIsNeverTakenByAcceptAll() {
        val row = song()
        identities.remember(row.uri, row.stamp, notFound)
        differs.sync(row.uri)
        val plan = askAcceptAll(suggestions)
        assertEquals(0, plan.songs.size)
        assertEquals(1, plan.onlyDiffers)
    }

    @Test
    fun aSongGoneFromTheIndexKeepsNoRow() {
        val row = song()
        identities.remember(row.uri, row.stamp, notFound)
        differs.sync(row.uri)
        assertEquals(1, suggestions.all(row.uri).size)
        val other = TestRows.uri(77)
        differs.sync(other)
        assertEquals(emptyList<Suggestion>(), suggestions.all(other))
    }

    @Test
    fun aSyncTellsWhetherItChangedAnyRow() {
        val row = song()
        identities.remember(row.uri, row.stamp, notFound)
        assertTrue(differs.sync(row.uri))
        assertFalse(differs.sync(row.uri))
        identities.remember(row.uri, row.stamp, Recalled.NotFound(2u, 20_007))
        assertTrue(differs.sync(row.uri))
        assertFalse(differs.sync(row.uri))
    }

    @Test
    fun theSyncOfTheStartTellsTheListOnceWhenItChangedSomething() {
        val rows = (1..3).map { song(it) }
        rows.forEach { identities.remember(it.uri, it.stamp, notFound) }
        var told = 0
        differs.syncAll { told++ }
        assertEquals(1, told)
        differs.syncAll { told++ }
        assertEquals(1, told)
    }

    /**
     * A [NameDiffers] that lets [between] happen where the row is stored, as another thread would.
     */
    private fun racing(between: () -> Unit): NameDiffers {
        var calls = 0
        return NameDiffers(
            identities,
            suggestions,
            declined,
            { uri ->
                if (++calls == 2) between()
                index.get(uri)
            },
        ) {
            index.all()
        }
    }

    @Test
    fun aNoThatArrivesWhileTheRowIsStoredIsNotOverwritten() {
        val row = song()
        identities.remember(row.uri, row.stamp, notFound)
        racing {
                declined.decline(
                    row.uri,
                    SuggestionItem.NAME,
                    """{"names":["Song","Band"]}""",
                    Declined.nameSaid("Band", "Song"),
                )
            }
            .sync(row.uri)
        assertEquals(emptyList<Suggestion>(), nameRows(row))
    }

    @Test
    fun aNameRowThatArrivesWhileTheRowIsStoredIsNotOverwritten() {
        val row = song()
        identities.remember(row.uri, row.stamp, notFound)
        racing { suggestions.put(tidy(row)) }.sync(row.uri)
        assertEquals(listOf(tidy(row)), nameRows(row))
    }

    @Test
    fun aJudgingBetweenTheMoveOfTheRowsAndTheFollowOfTheIdentityTakesNoRowAway() {
        // The guard moved the rows and the index names the new stamp; the identity is still behind
        // (nothing remembered for the new stamp is no word to delete on).
        val row = song()
        identities.remember(row.uri, row.stamp, notFound)
        assertTrue(differs.sync(row.uri))
        val next = row.stamp.copy(generationModified = row.stamp.generationModified + 1)
        Suggestions.moveRows(db, row.uri, row.stamp, next)
        index.put(row.copy(stamp = next))
        assertFalse(differs.sync(row.uri))
        assertEquals(0, differs.syncAll())
        val kept = suggestions.of(row.uri, next).filter { it.item == SuggestionItem.NAME }
        assertEquals(listOf(SuggestionKind.DIFFERS), kept.map { it.kind })
        // The identity follows: still the one row.
        identities.follow(row.uri, row.stamp, next)
        assertFalse(differs.sync(row.uri))
        assertEquals(1, suggestions.of(row.uri, next).count { it.item == SuggestionItem.NAME })
    }

    @Test
    fun aNameTheOwnerAcceptedDoesNotComeBackBecauseTheMemoryStillSaysIt() {
        // The write put "Song" and "Band" into the file; what is remembered followed it, and still
        // holds the suggestion that was taken: the file says it already, so nothing differs.
        val row = song()
        identities.remember(row.uri, row.stamp, notFound)
        assertTrue(differs.sync(row.uri))
        suggestions.remove(row.uri, row.stamp, SuggestionItem.NAME)
        val written = row.copy(title = "Song", artist = "Band")
        index.put(written)
        identities.remember(written.uri, written.stamp, notFound)
        assertFalse(differs.sync(written.uri))
        assertEquals(0, differs.syncAll())
        assertEquals(emptyList<Suggestion>(), nameRows(written))
    }
}
