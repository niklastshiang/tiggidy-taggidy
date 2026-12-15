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
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The covers the swipe found, kept per song and file (SPEC-cover 13, from release 6 on). */
@RunWith(RobolectricTestRunner::class)
class CoversFoundTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "found-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var folder: File
    private lateinit var found: CoversFound

    private val prepared = mutableListOf<Int>()

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        folder = File(context.filesDir, "found-test-${System.nanoTime()}")
        found = built()
    }

    /** One byte per picture; its hash is that byte; "preparing" a picture appends a 0. */
    private fun built() =
        CoversFound(
            db,
            folder,
            hashOf = { it[0].toULong() },
            prepare = {
                prepared += it[0].toInt()
                it + 0
            },
        )

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        folder.deleteRecursively()
    }

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val written = FileStamp(1_200, 1_700_000_100, 43)

    private fun archive(n: Int, compilation: Boolean = false) =
        Kept(
            Candidate.FromArchive(
                byteArrayOf(n.toByte()),
                "release/r$n",
                "Album $n",
                2000 + n,
                compilation,
            ),
        )

    private fun earlier(n: Int) =
        Kept(Candidate.Earlier(byteArrayOf(n.toByte())), width = 900, height = 800)

    private fun own(n: Int) =
        Kept(Candidate.OwnPicture(byteArrayOf(n.toByte())), width = 3000, height = 2000)

    private fun List<Kept>.names() = map {
        when (val c = it.candidate) {
            is Candidate.FromArchive -> "archive${c.preview[0]}"
            is Candidate.Earlier -> "earlier${c.bytes[0]}"
            is Candidate.OwnPicture -> "own${c.bytes[0]}"
            else -> "other"
        }
    }

    private fun files() = folder.listFiles()?.size ?: 0

    @Test
    fun deletingAllForgetsEveryCoverOfEverySongWithItsFilesAndRows() {
        found.remember(uri(1), stamp, listOf(archive(1), earlier(2)))
        found.add(uri(1), stamp, Kept(Candidate.OwnPicture(byteArrayOf(3))))
        found.remember(uri(2), stamp, listOf(archive(4)))
        assertTrue(files() > 0)
        found.deleteAll()
        assertEquals(0, files())
        assertEquals(0L, found.bytes())
        assertEquals(emptyList<Kept>(), found.open(uri(1), stamp))
        assertEquals(emptyList<Kept>(), found.open(uri(2), stamp))
        // The table is empty, not only the songs read: a row would name a file again.
        found.remember(uri(3), stamp, listOf(archive(5)))
        assertEquals(1, files())
    }

    @Test
    fun theCoversComeBackInTheSwipesOrderWithTheirFacts() {
        found.remember(
            uri(1),
            stamp,
            listOf(archive(3, compilation = true), archive(4), earlier(5)),
        )
        found.add(uri(1), stamp, own(6))
        val kept = found.recall(uri(1), stamp)
        assertEquals(listOf("archive3", "archive4", "earlier5", "own6"), kept.names())
        val first = kept[0].candidate as Candidate.FromArchive
        assertEquals("release/r3", first.path)
        assertEquals("Album 3", first.title)
        assertEquals(2003, first.year)
        assertTrue(first.compilation)
        assertEquals(3uL, kept[0].hash)
        assertNull(kept[0].width)
        assertEquals(900, kept[2].width)
        assertEquals(800, kept[2].height)
        assertEquals(3000, kept[3].width)
    }

    @Test
    fun nothingIsRecalledForAnotherSongOrAnotherFile() {
        found.remember(uri(1), stamp, listOf(archive(3)))
        assertEquals(emptyList<Kept>(), found.recall(uri(2), stamp))
        assertEquals(emptyList<Kept>(), found.recall(uri(1), written))
        // Recalling only looks: the rows are still there for the stamp they were found for.
        assertEquals(listOf("archive3"), found.recall(uri(1), stamp).names())
    }

    @Test
    fun theThumbnailsAreFilesInTheFolderNamedByTheRowAndCountedInBytes() {
        found.remember(uri(1), stamp, listOf(archive(3), archive(4)))
        found.add(uri(1), stamp, own(6))
        assertEquals(3, files())
        val names =
            db.readableDatabase.rawQuery("SELECT thumbnail FROM covers_found", null).use {
                generateSequence { if (it.moveToNext()) it.getString(0) else null }.toSet()
            }
        assertEquals(folder.list()!!.toSet(), names)
        // The archive's front as it was fetched; the owner's pick in the version a write uses.
        assertEquals(1L + 1 + 2, found.bytes())
        assertArrayEquals(byteArrayOf(6, 0), found.recall(uri(1), stamp).last().candidate.bytesOf())
        assertEquals(listOf(6), prepared)
    }

    private fun Candidate.bytesOf() =
        when (this) {
            is Candidate.OwnPicture -> bytes
            is Candidate.Earlier -> bytes
            is Candidate.FromArchive -> preview
            else -> byteArrayOf()
        }

    @Test
    fun theCoversSurviveARestartOfTheApp() {
        found.remember(uri(1), stamp, listOf(archive(3)))
        found.add(uri(1), stamp, own(6))
        db.close()
        db = QueueDatabase(context, name)
        assertEquals(listOf("archive3", "own6"), built().recall(uri(1), stamp).names())
    }

    @Test
    fun theAppsOwnWriteMovesTheCoversWithTheStampAndNoOtherDoes() {
        found.remember(uri(1), stamp, listOf(archive(3)))
        found.follow(uri(1), FileStamp(5, 5, 5), FileStamp(6, 6, 6))
        assertEquals(listOf("archive3"), found.recall(uri(1), stamp).names())
        found.follow(uri(1), stamp, written)
        assertEquals(listOf("archive3"), found.recall(uri(1), written).names())
        assertEquals(emptyList<Kept>(), found.recall(uri(1), stamp))
        found.follow(uri(2), stamp, written)
        assertEquals(1, files())
    }

    @Test
    fun openingWithAnOldStampShowsNothingAndDeletesNothing() {
        // The index row can be behind the file: the rows followed a write, the stamp is the old
        // one.
        found.remember(uri(1), stamp, listOf(archive(3), earlier(4)))
        found.add(uri(1), stamp, own(6))
        found.remember(uri(2), stamp, listOf(archive(5)))
        found.follow(uri(1), stamp, written)
        val before = files()
        assertEquals(emptyList<Kept>(), found.open(uri(1), stamp))
        assertEquals(before, files())
        assertEquals(listOf("archive3", "earlier4", "own6"), found.recall(uri(1), written).names())
        assertEquals(listOf("archive5"), found.open(uri(2), stamp).names())
    }

    @Test
    fun theRowsOfAChangedFileStayInTheRoomUntilDropOrDeleteAll() {
        found.remember(uri(1), stamp, listOf(archive(3), archive(4)))
        found.remember(uri(2), stamp, listOf(archive(5)))
        assertEquals(emptyList<Kept>(), found.open(uri(1), written))
        assertEquals(3, files())
        assertEquals(3L, found.bytes())
        // Of every stamp: a change from outside, then a write of the app, leaves two.
        found.remember(uri(1), written, listOf(archive(6)))
        assertEquals(4, files())
        found.drop(uri(1))
        assertEquals(1, files())
        assertEquals(1L, found.bytes())
        found.deleteAll()
        assertEquals(0, files())
    }

    @Test
    fun openingGivesTheCoversOfTheFileAsItIs() {
        found.remember(uri(1), stamp, listOf(archive(3)))
        assertEquals(listOf("archive3"), found.open(uri(1), stamp).names())
        assertEquals(1, files())
    }

    @Test
    fun dropForgetsOneSongOnly() {
        found.remember(uri(1), stamp, listOf(archive(3)))
        found.add(uri(1), stamp, own(6))
        found.remember(uri(2), stamp, listOf(archive(4)))
        found.drop(uri(1))
        assertEquals(emptyList<Kept>(), found.recall(uri(1), stamp))
        assertEquals(listOf("archive4"), found.recall(uri(2), stamp).names())
        assertEquals(1, files())
        assertEquals(1L, found.bytes())
    }

    @Test
    fun rememberingAgainReplacesTheArchivesAndEarlierCoversButNotThePick() {
        found.remember(uri(1), stamp, listOf(archive(3), earlier(5)))
        found.add(uri(1), stamp, own(6))
        found.remember(uri(1), stamp, listOf(archive(4)))
        assertEquals(listOf("archive4", "own6"), found.recall(uri(1), stamp).names())
        assertEquals(2, files())
    }

    @Test
    fun aSecondPickTakesTheFirstOnesPlaceAndAnEarlierCoverComesBeforeIt() {
        found.add(uri(1), stamp, own(6))
        found.add(uri(1), stamp, earlier(5))
        found.add(uri(1), stamp, own(7))
        found.add(uri(1), stamp, archive(3))
        assertEquals(listOf("archive3", "earlier5", "own7"), found.recall(uri(1), stamp).names())
        assertEquals(3, files())
    }

    @Test
    fun aPictureThatCannotBePreparedIsNotKept() {
        val refusing = CoversFound(db, folder, { it[0].toULong() }, prepare = { null })
        refusing.add(uri(1), stamp, own(6))
        refusing.add(uri(1), stamp, earlier(5))
        assertEquals(emptyList<Kept>(), refusing.recall(uri(1), stamp))
        assertEquals(0, files())
    }

    @Test
    fun aFileNoRowNamesIsRemovedWithTheNextChange() {
        found.remember(uri(1), stamp, listOf(archive(3)))
        File(folder, "left-by-a-crash").writeBytes(byteArrayOf(1, 2, 3))
        found.remember(uri(2), stamp, listOf(archive(4)))
        assertEquals(2, files())
        assertEquals(2L, found.bytes())
    }

    @Test
    fun aRowWhoseFileIsGoneIsNotRecalled() {
        found.remember(uri(1), stamp, listOf(archive(3), archive(4)))
        folder.listFiles()!!.first().delete()
        assertEquals(1, found.recall(uri(1), stamp).size)
    }

    @Test
    fun aCallerHoldingTheOldStampLosesNothingKeptForTheStampTheRowsMovedTo() {
        found.remember(uri(1), stamp, listOf(archive(3), earlier(5)))
        found.add(uri(1), stamp, own(6))
        // The job wrote the file meanwhile and the rows followed.
        found.follow(uri(1), stamp, written)
        // A caller that still holds the old stamp keeps something.
        found.add(uri(1), stamp, own(7))
        found.remember(uri(1), stamp, listOf(archive(4)))
        assertEquals(
            listOf("archive3", "earlier5", "own6"),
            found.recall(uri(1), written).names(),
        )
    }

    @Test
    fun aRememberThatFailsHalfwayLeavesWhatWasKeptBefore() {
        found.remember(uri(1), stamp, listOf(archive(3)))
        val failing =
            CoversFound(
                db,
                folder,
                { if (it[0] == 9.toByte()) error("no hash") else it[0].toULong() },
            ) {
                it
            }
        assertThrows(IllegalStateException::class.java) {
            failing.remember(uri(1), stamp, listOf(archive(4), archive(9)))
        }
        assertEquals(listOf("archive3"), found.recall(uri(1), stamp).names())
        assertEquals(1, files())
    }

    @Test
    fun aPictureWhoseFileCouldNotBeMovedIntoPlaceGetsNoRow() {
        val stuck =
            CoversFound(
                db,
                folder,
                { it[0].toULong() },
                rename = { _, _ -> false },
                prepare = { it },
            )
        stuck.remember(uri(1), stamp, listOf(archive(3)))
        val rows =
            db.readableDatabase.rawQuery("SELECT COUNT(*) FROM covers_found", null).use {
                it.moveToFirst()
                it.getInt(0)
            }
        assertEquals(0, rows)
        assertEquals(0, files())
    }
}
