package ng.tshia.tiggidytaggidy.cover

import android.content.Context
import android.net.Uri
import java.io.File
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What `cover` remembers per song and file (rule 11), and the cover before the app (rule 9). */
@RunWith(RobolectricTestRunner::class)
class CoverMemoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "cover-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: CoverMemory
    private lateinit var folder: File
    private lateinit var before: BeforeCovers

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = CoverMemory(db)
        folder = File(context.filesDir, "covers-test-${System.nanoTime()}")
        before = BeforeCovers(folder)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        folder.deleteRecursively()
    }

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val written = FileStamp(1_200, 1_700_000_100, 43)

    @Test
    fun eachOutcomeIsRecalledForTheFileAsItWas() {
        val outcomes =
            listOf(
                CoverRecalled.Done(replaced = null),
                CoverRecalled.Done(replaced = "Hits (1999)"),
                CoverRecalled.StandIn("Hits (1999)"),
                CoverRecalled.NoneFound(1u, 20_000),
                CoverRecalled.FromAnotherRelease("Hits (1999)"),
                CoverRecalled.KeptByOwner,
            )
        for (outcome in outcomes) {
            memory.remember(uri(1), stamp, outcome)
            assertEquals(outcome, memory.recall(uri(1), stamp))
        }
        assertEquals(CoverRecalled.New, memory.recall(uri(1), stamp.copy(size = 1)))
        assertEquals(CoverRecalled.New, memory.recall(uri(2), stamp))
    }

    @Test
    fun onlyAStandInIsNamedAsOneWhateverTheStamp() {
        assertNull(memory.standIn(uri(1)))
        memory.remember(uri(1), stamp, CoverRecalled.Done("Hits (1999)"))
        assertNull(memory.standIn(uri(1)))
        memory.remember(uri(1), stamp, CoverRecalled.StandIn("Hits (1999)"))
        memory.follow(uri(1), stamp, written)
        assertEquals("Hits (1999)", memory.standIn(uri(1)))
        assertNull(memory.standIn(uri(2)))
    }

    @Test
    fun theAppsOwnWriteMovesTheMemoryWithTheStamp() {
        memory.remember(uri(1), stamp, CoverRecalled.Done(null))
        memory.follow(uri(1), stamp, written)
        assertEquals(CoverRecalled.Done(null), memory.recall(uri(1), written))
        memory.follow(uri(1), stamp, FileStamp(5, 5, 5))
        assertEquals(CoverRecalled.Done(null), memory.recall(uri(1), written))
    }

    @Test
    fun aDoneCoverRemembersTheSizesItWasDoneForAndTheyMoveAlong() {
        val sizes = DoneFor(800u, 1500u)
        memory.remember(uri(1), stamp, CoverRecalled.Done("Hits (1999)"), sizes)
        assertEquals(sizes, memory.doneFor(uri(1), stamp))
        assertEquals(CoverRecalled.Done("Hits (1999)"), memory.recall(uri(1), stamp))
        memory.follow(uri(1), stamp, written)
        assertEquals(sizes, memory.doneFor(uri(1), written))
        assertEquals(DoneFor.UNKNOWN, memory.doneFor(uri(1), stamp))
        // A row from before release 10 has no sizes, and the numbers of a miss are none.
        db.writableDatabase.execSQL("UPDATE cover SET misses = 0, last_day = 0")
        assertEquals(DoneFor.UNKNOWN, memory.doneFor(uri(1), written))
        memory.remember(uri(1), stamp, CoverRecalled.NoneFound(2u, 20_000))
        assertEquals(DoneFor.UNKNOWN, memory.doneFor(uri(1), stamp))
        assertEquals(CoverRecalled.NoneFound(2u, 20_000), memory.recall(uri(1), stamp))
        // A stand-in may be over the limit, too; without a limit there is none to remember.
        val unlimited = DoneFor(800u, null)
        memory.remember(uri(1), stamp, CoverRecalled.StandIn("Hits (1999)"), unlimited)
        assertEquals(unlimited, memory.doneFor(uri(1), stamp))
    }

    @Test
    fun retryForgetsTheSong() {
        memory.remember(uri(1), stamp, CoverRecalled.KeptByOwner)
        memory.forget(uri(1))
        assertEquals(CoverRecalled.New, memory.recall(uri(1), stamp))
        memory.remember(uri(1), stamp, CoverRecalled.KeptByOwner)
        memory.remember(uri(1), stamp, CoverRecalled.New)
        assertEquals(CoverRecalled.New, memory.recall(uri(1), stamp))
    }

    @Test
    fun theCoverBeforeTheAppIsKeptOnlyTheFirstTime() {
        before.keep(uri(1), byteArrayOf(1, 2, 3))
        before.keep(uri(1), byteArrayOf(9))
        assertArrayEquals(byteArrayOf(1, 2, 3), before.get(uri(1)))
        assertNull(before.get(uri(2)))
        assertEquals(3L, before.bytes())
    }

    @Test
    fun aSongWithoutACoverBeforeTheAppKeepsNothing() {
        before.keep(uri(1), null)
        assertNull(before.get(uri(1)))
        assertEquals(0L, before.bytes())
    }

    @Test
    fun theCoverBeforeTheAppGoesForOneSongOrAll() {
        before.keep(uri(1), byteArrayOf(1))
        before.keep(uri(2), byteArrayOf(2, 2))
        before.delete(uri(1))
        assertNull(before.get(uri(1)))
        assertEquals(2L, before.bytes())
        before.deleteAll()
        assertNull(before.get(uri(2)))
        assertEquals(0L, before.bytes())
    }
}
