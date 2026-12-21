package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The store of suggestions (SPEC-suggestions 1, 5, 13, library-29): a row per song and item for a
 * stamp, covers as files, and no harm from a death between a file and its row.
 */
@RunWith(RobolectricTestRunner::class)
class SuggestionsTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val dir by lazy { File(folder.root, "suggestions") }
    private val store by lazy { Suggestions(db, dir) }
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val other = Uri.parse("content://media/external/audio/media/2")
    private val stamp = FileStamp(10, 20, 30)
    private val later = FileStamp(11, 21, 31)

    @After fun tearDown() = db.close()

    private fun suggestion(
        item: SuggestionItem,
        after: String = "x",
        stamp: FileStamp = this.stamp,
        uri: Uri = this.uri,
        kind: SuggestionKind = SuggestionKind.FILLS,
        ticked: Boolean = true,
    ) = Suggestion(uri, stamp, item, kind, null, after, "test", ticked)

    private fun pictures() = dir.listFiles().orEmpty().map { it.name }

    @Test
    fun everyFieldOfASuggestionComesBackAsItWasKept() {
        val s =
            Suggestion(
                uri,
                stamp,
                SuggestionItem.YEAR,
                SuggestionKind.DIFFERS,
                "1999",
                "2001",
                "musicbrainz",
                ticked = false,
            )
        store.put(s)
        assertEquals(listOf(s), store.of(uri, stamp))
        assertTrue(store.has(uri, stamp, SuggestionItem.YEAR))
        assertFalse(store.has(uri, stamp, SuggestionItem.ALBUM))
        val bare = suggestion(SuggestionItem.ALBUM).copy(before = null, source = null)
        store.put(bare)
        assertEquals(listOf(bare), store.of(uri, stamp).filter { it.item == SuggestionItem.ALBUM })
    }

    @Test
    fun theItemsComeInTheOrderOfTheItemsAndEverySongHasItsOwn() {
        store.put(suggestion(SuggestionItem.BPM))
        store.put(suggestion(SuggestionItem.NAME))
        store.put(suggestion(SuggestionItem.YEAR, uri = other))
        assertEquals(
            listOf(SuggestionItem.NAME, SuggestionItem.BPM),
            store.of(uri, stamp).map { it.item },
        )
        assertEquals(listOf(SuggestionItem.YEAR), store.of(other, stamp).map { it.item })
    }

    @Test
    fun aSuggestionIsForItsStampAndAnotherStampSeesNoneAndDeletesNone() {
        store.put(suggestion(SuggestionItem.ALBUM))
        assertEquals(emptyList<Suggestion>(), store.of(uri, later))
        assertFalse(store.has(uri, later, SuggestionItem.ALBUM))
        assertFalse(store.remove(uri, later, SuggestionItem.ALBUM))
        assertEquals(0, store.removeAll(uri, later))
        assertEquals(1, store.of(uri, stamp).size)
        assertEquals(1, store.all(uri).size)
    }

    @Test
    fun aLaterPutOfTheSameItemTakesThePlaceOfTheEarlierOne() {
        store.put(suggestion(SuggestionItem.ALBUM, "one"))
        store.put(suggestion(SuggestionItem.ALBUM, "two", stamp = later))
        assertEquals(listOf("two"), store.all(uri).map { it.after })
        assertEquals(emptyList<Suggestion>(), store.of(uri, stamp))
    }

    @Test
    fun removingTakesOneItemOrAllOfAStampOrAllOfASong() {
        store.put(suggestion(SuggestionItem.ALBUM))
        store.put(suggestion(SuggestionItem.YEAR))
        store.put(suggestion(SuggestionItem.TRACK, stamp = later))
        assertTrue(store.remove(uri, stamp, SuggestionItem.ALBUM))
        assertEquals(listOf(SuggestionItem.YEAR), store.of(uri, stamp).map { it.item })
        assertEquals(1, store.removeAll(uri, stamp))
        assertEquals(listOf(SuggestionItem.TRACK), store.all(uri).map { it.item })
        assertEquals(1, store.forget(uri))
        assertEquals(emptyList<Suggestion>(), store.all(uri))
    }

    @Test
    fun theSuggestionsMoveWithTheFileToItsNewStampAndOnlyThoseOfTheOldOne() {
        store.put(suggestion(SuggestionItem.ALBUM))
        store.put(suggestion(SuggestionItem.TRACK, stamp = later))
        val third = FileStamp(12, 22, 32)
        store.follow(uri, stamp, third)
        assertEquals(listOf(SuggestionItem.ALBUM), store.of(uri, third).map { it.item })
        assertEquals(emptyList<Suggestion>(), store.of(uri, stamp))
        assertEquals(listOf(SuggestionItem.TRACK), store.of(uri, later).map { it.item })
    }

    @Test
    fun theSongsWithSuggestionsAreListedWithTheirStamps() {
        store.put(suggestion(SuggestionItem.ALBUM))
        store.put(suggestion(SuggestionItem.TRACK, stamp = later))
        store.put(suggestion(SuggestionItem.TRACK, uri = other))
        assertEquals(mapOf(uri to setOf(stamp, later), other to setOf(stamp)), store.stamps())
    }

    @Test
    fun aCoverIsAFileInTheFolderAndGoesWhenItsSuggestionGoes() {
        val bytes = byteArrayOf(1, 2, 3)
        val kept = store.put(suggestion(SuggestionItem.COVER, "ignored"), bytes)
        assertEquals(listOf(kept.after), pictures())
        assertEquals(kept, store.of(uri, stamp).single())
        assertArrayEquals(bytes, store.cover(kept))
        assertTrue(store.remove(uri, stamp, SuggestionItem.COVER))
        assertEquals(emptyList<String>(), pictures())
        assertNull(store.cover(kept))
    }

    @Test
    fun theNotesOfACoverComeBackMoveWithTheStampAndAreReplacedByTheNextPut() {
        val notes = CoverNotes("release-1", "release-2", listOf(other, Uri.parse("content://x/3")))
        val kept =
            store.put(suggestion(SuggestionItem.COVER).copy(coverNotes = notes), byteArrayOf(1))
        assertEquals(notes, store.of(uri, stamp).single().coverNotes)
        assertEquals(notes, kept.coverNotes)
        store.follow(uri, stamp, later)
        assertEquals(notes, store.of(uri, later).single().coverNotes)
        // A cover with none of the three is a row with no notes, not an empty note.
        store.put(suggestion(SuggestionItem.COVER, stamp = later), byteArrayOf(2))
        assertNull(store.of(uri, later).single().coverNotes)
        store.put(suggestion(SuggestionItem.ALBUM, stamp = later))
        assertNull(store.of(uri, later).single { it.item == SuggestionItem.ALBUM }.coverNotes)
    }

    @Test
    fun aNewCoverTakesTheOldFileAwayAndTheSongsGoingTakesItsFiles() {
        val first = store.put(suggestion(SuggestionItem.COVER), byteArrayOf(1))
        val second = store.put(suggestion(SuggestionItem.COVER), byteArrayOf(2))
        assertEquals(listOf(second.after), pictures())
        assertArrayEquals(byteArrayOf(2), store.cover(second))
        assertNull(store.cover(first))
        store.put(suggestion(SuggestionItem.COVER, uri = other), byteArrayOf(3))
        store.forget(uri)
        assertEquals(1, pictures().size)
        store.removeAll(other, stamp)
        assertEquals(emptyList<String>(), pictures())
    }

    @Test
    fun onlyACoverComesWithAPictureAndEveryCoverDoes() {
        assertThrows(IllegalArgumentException::class.java) {
            store.put(suggestion(SuggestionItem.COVER))
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.put(suggestion(SuggestionItem.ALBUM), byteArrayOf(1))
        }
    }

    @Test
    fun aFileWithoutARowIsSweptAndAFileWithItsRowIsNot() {
        // The process died after the picture's file and before its row, or after the row's end and
        // before the old file went.
        val kept = store.put(suggestion(SuggestionItem.COVER), byteArrayOf(1))
        File(dir, "orphan.pic").writeBytes(byteArrayOf(9))
        File(dir, "half.pic.tmp").writeBytes(byteArrayOf(9))
        store.sweep()
        assertEquals(listOf(kept.after), pictures())
        assertEquals(kept, store.of(uri, stamp).single())
    }

    @Test
    fun aSweepBetweenThePicturesFileAndItsRowOfAPlanLeavesThePictureAlone() {
        // putAll writes the pictures before it takes the lock; a sweep (the start of a job run, of
        // the service) that comes in that gap sees a file without a row. The check of the stamp
        // runs after the files and before the rows, so the sweep is called there (the lock is
        // reentrant on this thread; the lock does not keep a sweep out of the gap, whose thread
        // would have run before the plan took it).
        val plan = listOf(suggestion(SuggestionItem.COVER) to byteArrayOf(1, 2, 3))
        var sweptWith = emptyList<String>()
        val kept =
            store.putAll(plan) {
                sweptWith = pictures()
                store.sweep()
                true
            }
        assertTrue(kept)
        // The picture was in the folder when the sweep ran, and is still there with its row.
        assertEquals(1, sweptWith.size)
        assertEquals(sweptWith, pictures())
        val row = store.of(uri, stamp).single()
        assertEquals(sweptWith.single(), row.after)
        assertEquals(listOf(1, 2, 3), File(dir, row.after).readBytes().map { it.toInt() })
        // Once the row is in, the name is the row's: an orphan next to it still goes.
        File(dir, "orphan.pic").writeBytes(byteArrayOf(9))
        store.sweep()
        assertEquals(listOf(row.after), pictures())
    }

    @Test
    fun aPlanThatStopsOrFailsHandsItsNamesBackToTheSweep() {
        val stopped = listOf(suggestion(SuggestionItem.COVER) to byteArrayOf(1))
        assertFalse(store.putAll(stopped) { false })
        assertEquals(emptyList<String>(), pictures())
        // A leftover of the same kind (a death between file and row) is swept as before.
        File(dir, "dead.pic").writeBytes(byteArrayOf(9))
        File(dir, "dead2.pic.tmp").writeBytes(byteArrayOf(9))
        store.sweep()
        assertEquals(emptyList<String>(), pictures())
    }

    @Test
    fun aRowWithoutItsFileIsDroppedWhenReadAndHarmsNothing() {
        val kept = store.put(suggestion(SuggestionItem.COVER), byteArrayOf(1))
        store.put(suggestion(SuggestionItem.ALBUM))
        File(dir, kept.after).delete()
        assertEquals(listOf(SuggestionItem.ALBUM), store.of(uri, stamp).map { it.item })
        assertFalse(store.has(uri, stamp, SuggestionItem.COVER))
        assertEquals(1, store.all(uri).size)
        // Taking it away again, and sweeping, are harmless too.
        assertFalse(store.remove(uri, stamp, SuggestionItem.COVER))
        store.sweep()
        assertEquals(listOf(SuggestionItem.ALBUM), store.all(uri).map { it.item })
    }

    @Test
    fun aPutThatCannotWriteItsRowLeavesNoFileBehind() {
        db.writableDatabase.execSQL("DROP TABLE suggestions")
        assertThrows(RuntimeException::class.java) {
            store.put(suggestion(SuggestionItem.COVER), byteArrayOf(1))
        }
        assertEquals(emptyList<String>(), pictures())
    }
}
