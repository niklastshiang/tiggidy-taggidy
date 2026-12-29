package ng.tshia.tiggidytaggidy.cover

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.random.Random
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.CoverRelease
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.OtherGroup
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

/**
 * `Coverer` with a fake archive, real pictures and the real memory (SPEC-cover rules 3–6, 9, 11).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CovererTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "coverer-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: CoverMemory
    private lateinit var folder: File
    private lateinit var before: BeforeCovers
    private val covers = mutableMapOf<Uri, ByteArray>()
    private var today = 20_000L
    private var step = 600u
    private var limit: UInt? = 1200u

    private class FakeArchive : CoverArchive {
        val fronts = mutableMapOf<String, FrontResult>()
        val smalls = mutableMapOf<String, FrontResult>()
        val asked = mutableListOf<String>()

        override fun front(groupId: String, releaseId: String): FrontResult {
            asked += "front $groupId"
            return fronts[groupId] ?: FrontResult.NoneThere
        }

        override fun small(groupId: String): FrontResult {
            asked += "small $groupId"
            return smalls[groupId] ?: FrontResult.NoneThere
        }
    }

    private val archive = FakeArchive()

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = CoverMemory(db)
        folder = File(context.filesDir, "coverer-${System.nanoTime()}")
        before = BeforeCovers(folder)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        folder.deleteRecursively()
    }

    private val coverer by lazy {
        Coverer(
            archive,
            memory,
            before,
            readCover = { covers[it] },
            minSide = { step },
            maxSide = { limit },
            today = { today },
        )
    }

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    private val song = uri(1)
    private val stamp = FileStamp(1_000, 1_700_000_000, 42)

    /** A cover-like picture of [side] px: coarse colour fields, different for each [seed]. */
    private fun cover(seed: Int, side: Int = 1000, width: Int = side): ByteArray {
        val random = Random(seed)
        val fields =
            List(36) { Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)) }
        val bitmap = Bitmap.createBitmap(width, side, Bitmap.Config.ARGB_8888)
        for (y in 0 until side) for (x in 0 until width) {
            bitmap.setPixel(x, y, fields[(y * 6 / side) * 6 + x * 6 / width])
        }
        return ByteArrayOutputStream()
            .also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            .toByteArray()
    }

    private fun sized(side: UInt) = CoverInfo(side, side, "image/jpeg")

    private fun identity(others: List<OtherGroup> = emptyList()) =
        Identity("r", "Song", "Band", Release("x", "g", "LP", 1990u, 1u), Via.TEXT, others)

    private fun other(id: String) = OtherGroup(id, "Hits $id", 1999u, true)

    private fun work(
        current: ByteArray?,
        identity: Identity? = identity(),
        album: List<Uri> = emptyList(),
    ) = coverer.work(song, stamp, current, identity, album)

    @Test
    fun aSongWithoutACoverGetsTheArchivesAndKeepsNothingBefore() {
        val front = cover(1, 1200)
        archive.fronts["g"] = FrontResult.Found(front)
        val result = work(null)
        assertArrayEquals(front, (result as CoverResult.Write).bytes)
        assertNull(result.replaced)
        assertNull(before.get(song))
    }

    @Test
    fun aTooLargeFetchedCoverIsShrunkBeforeItIsWritten() {
        archive.fronts["g"] = FrontResult.Found(cover(1, 1600))
        val written = (work(null) as CoverResult.Write).bytes
        assertEquals(1200u, Pictures.facts(written)?.width)
    }

    @Test
    fun aGoodRightCoverIsKeptAndRemembered() {
        val mine = cover(2, 800)
        archive.smalls["g"] = FrontResult.Found(cover(2, 250))
        assertTrue(work(mine) is CoverResult.Nothing)
        assertEquals(CoverRecalled.Done(null), memory.recall(song, stamp))
        val asked = archive.asked.size
        work(mine)
        assertEquals(asked, archive.asked.size)
    }

    @Test
    fun aCoverDoneForASmallerStepIsWorkedOnForTheLargerOne() {
        val mine = cover(2, 700)
        val front = cover(2, 1200)
        archive.smalls["g"] = FrontResult.Found(cover(2, 250))
        archive.fronts["g"] = FrontResult.Found(front)
        assertTrue(work(mine) is CoverResult.Nothing)
        assertEquals(DoneFor(600u, limit), memory.doneFor(song, stamp))
        assertFalse(coverer.wantsWork(song, stamp, sized(1000u)))
        assertFalse(coverer.wantsWork(song, stamp, sized(700u)))
        step = 800u
        // A cover that reaches the larger step, too, is left alone.
        assertFalse(coverer.wantsWork(song, stamp, sized(1000u)))
        assertTrue(coverer.wantsWork(song, stamp, sized(700u)))
        assertArrayEquals(front, (work(mine) as CoverResult.Write).bytes)
    }

    @Test
    fun aLargerStepWithNothingBetterThereIsAskedForOnce() {
        val mine = cover(2, 700)
        archive.smalls["g"] = FrontResult.Found(cover(2, 250))
        work(mine)
        step = 800u
        assertTrue(work(mine) is CoverResult.Nothing)
        assertEquals(CoverRecalled.NoneFound(1u, today), memory.recall(song, stamp))
        assertFalse(coverer.wantsWork(song, stamp, sized(700u)))
    }

    @Test
    fun aCoverPutInForAWrongOneKeepsItsLineWhenNothingLargerIsThere() {
        val mine = cover(2, 700)
        archive.smalls["g"] = FrontResult.Found(cover(2, 250))
        memory.remember(
            song,
            stamp,
            CoverRecalled.Done("Hits (1999)"),
            doneFor = DoneFor(600u, limit),
        )
        step = 800u
        assertTrue(work(mine) is CoverResult.Nothing)
        assertEquals(CoverRecalled.Done("Hits (1999)"), memory.recall(song, stamp))
        assertEquals(DoneFor(800u, limit), memory.doneFor(song, stamp))
        assertFalse(coverer.wantsWork(song, stamp, sized(700u)))
    }

    @Test
    fun withoutAnAnswerOfTheArchiveACoverDoneForASmallerStepStaysDue() {
        memory.remember(song, stamp, CoverRecalled.Done(null), doneFor = DoneFor(600u, limit))
        step = 800u
        archive.smalls["g"] = FrontResult.TryLater("HTTP 503")
        assertTrue(work(cover(2, 700)) is CoverResult.TryLater)
        assertTrue(coverer.wantsWork(song, stamp, sized(700u)))
    }

    @Test
    fun aWrongCoverIsReplacedAndTheOldOneKept() {
        val mine = cover(3, 800)
        val right = cover(4, 1200)
        archive.smalls["g"] = FrontResult.Found(cover(4, 250))
        archive.smalls["h"] = FrontResult.Found(cover(3, 250))
        archive.fronts["g"] = FrontResult.Found(right)
        val result = work(mine, identity(listOf(other("h"))))
        assertArrayEquals(right, (result as CoverResult.Write).bytes)
        assertEquals("Hits h (1999)", result.replaced)
        assertArrayEquals(mine, before.get(song))
    }

    @Test
    fun aWrongCoverStaysWhenTheRightOneIsMissingAndThatIsRemembered() {
        val mine = cover(3, 800)
        archive.smalls["h"] = FrontResult.Found(cover(3, 250))
        val result = work(mine, identity(listOf(other("h"))))
        assertTrue(result is CoverResult.Nothing)
        assertEquals(CoverRecalled.FromAnotherRelease("Hits h (1999)"), memory.recall(song, stamp))
    }

    @Test
    fun aGoodCoverTooLargeIsShrunkAndTheLargeOneKept() {
        val large = cover(5, 2000)
        val result = work(large, identity = null)
        val written = (result as CoverResult.Write).bytes
        assertEquals(1200u, Pictures.facts(written)?.width)
        assertEquals(CoverOrigin.OWN, result.origin)
        assertArrayEquals(large, before.get(song))
    }

    @Test
    fun withoutALimitNoCoverIsMadeSmaller() {
        limit = null
        val large = cover(5, 2000)
        assertTrue(work(large, identity = null) is CoverResult.Nothing)
        assertEquals(CoverRecalled.Done(null), memory.recall(song, stamp))
        assertEquals(DoneFor(600u, null), memory.doneFor(song, stamp))
        assertFalse(coverer.wantsWork(song, stamp, sized(2000u)))
        val front = cover(1, 1600)
        archive.fronts["g"] = FrontResult.Found(front)
        memory.forget(song)
        assertArrayEquals(front, (work(null) as CoverResult.Write).bytes)
    }

    @Test
    fun aLimitTurnedOnMakesASettledCoverSmallerWithoutTheArchive() {
        val large = cover(5, 2000)
        val settled =
            listOf(
                CoverRecalled.Done(null),
                CoverRecalled.Done("Hits (1999)"),
                CoverRecalled.StandIn("Hits (1999)"),
                CoverRecalled.NoneFound(1u, today),
            )
        for (recalled in settled) {
            memory.remember(song, stamp, recalled, DoneFor(600u, null))
            limit = null
            assertFalse("$recalled", coverer.wantsWork(song, stamp, sized(2000u)))
            limit = 1200u
            assertTrue("$recalled", coverer.wantsWork(song, stamp, sized(2000u)))
            assertFalse("$recalled", coverer.wantsWork(song, stamp, sized(1200u)))
            val written = work(large) as CoverResult.Write
            assertEquals(1200u, Pictures.facts(written.bytes)?.width)
            assertEquals((recalled as? CoverRecalled.Done)?.replaced, written.replaced)
            assertEquals((recalled as? CoverRecalled.StandIn)?.release, written.standIn)
            assertEquals(CoverOrigin.OWN, written.origin)
        }
        assertEquals(emptyList<String>(), archive.asked)
    }

    @Test
    fun aSmallerLimitIsWorkAndALargerOneIsNot() {
        limit = 1500u
        coverer.written(song, stamp, CoverRecalled.Done(null))
        assertFalse(coverer.wantsWork(song, stamp, sized(1500u)))
        limit = 2000u
        assertFalse(coverer.wantsWork(song, stamp, sized(1500u)))
        limit = 1200u
        assertTrue(coverer.wantsWork(song, stamp, sized(1500u)))
    }

    @Test
    fun theAppsOwnWriteIsNotDueAgainWhateverItsSize() {
        step = 800u
        coverer.written(song, stamp, CoverRecalled.Done(null))
        assertFalse(coverer.wantsWork(song, stamp, sized(700u)))
        // Also when the picture stayed over the limit.
        assertFalse(coverer.wantsWork(song, stamp, sized(2000u)))
        coverer.written(song, stamp, CoverRecalled.StandIn("Hits (1999)"))
        assertFalse(coverer.wantsWork(song, stamp, sized(2000u)))
    }

    @Test
    fun aCoverThatCannotBeMadeSmallerIsLookedAtOnce() {
        val unreadable = byteArrayOf(1, 2, 3)
        memory.remember(song, stamp, CoverRecalled.Done(null), DoneFor(1000u, null))
        assertTrue(coverer.wantsWork(song, stamp, sized(2000u)))
        assertTrue(work(unreadable) is CoverResult.Nothing)
        assertFalse(coverer.wantsWork(song, stamp, sized(2000u)))
        // The larger step it was done for is not forgotten over it.
        assertEquals(DoneFor(1000u, 1200u), memory.doneFor(song, stamp))
        assertEquals(emptyList<String>(), archive.asked)
    }

    @Test
    fun theOwnersCoverAndTheOneOfAnotherReleaseAreNotMadeSmaller() {
        for (recalled in
            listOf(CoverRecalled.KeptByOwner, CoverRecalled.FromAnotherRelease("Hits (1999)"))) {
            memory.remember(song, stamp, recalled)
            assertFalse("$recalled", coverer.wantsWork(song, stamp, sized(2000u)))
            assertTrue("$recalled", work(cover(5, 2000)) is CoverResult.Nothing)
        }
    }

    @Test
    fun aSongTakesTheAlbumsAgreedCoverWithoutTheNetwork() {
        val albumCover = cover(6, 1000)
        covers[uri(2)] = albumCover
        covers[uri(3)] = albumCover
        val result = work(null, identity = null, album = listOf(uri(2), uri(3)))
        assertArrayEquals(albumCover, (result as CoverResult.Write).bytes)
        assertEquals(CoverOrigin.ALBUM, result.origin)
        assertEquals(emptyList<String>(), archive.asked)
    }

    /** A picture Android reads and the core does not write. */
    private fun webp(side: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        return ByteArrayOutputStream()
            .also { bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 80, it) }
            .toByteArray()
    }

    @Test
    fun aPictureThatIsNeitherJpegNorPngIsWrittenAsAJpeg() {
        // Review of release 3, finding 1: the album's other songs, or the archive's original.
        covers[uri(2)] = webp(800)
        val fromAlbum = work(null, identity = null, album = listOf(uri(2))) as CoverResult.Write
        assertTrue(Pictures.isWritable(fromAlbum.bytes))
        assertEquals(800u, Pictures.facts(fromAlbum.bytes)?.width)
        covers.clear()
        archive.fronts["g"] = FrontResult.Found(webp(700))
        val fetched = work(null) as CoverResult.Write
        assertTrue(Pictures.isWritable(fetched.bytes))
        assertEquals(700u, Pictures.facts(fetched.bytes)?.width)
        assertEquals(CoverOrigin.ARCHIVE, fetched.origin)
    }

    @Test
    fun nothingFoundIsRememberedAndAskedAgainAfterThirtyDays() {
        assertTrue(work(null) is CoverResult.Nothing)
        assertEquals(CoverRecalled.NoneFound(1u, 20_000), memory.recall(song, stamp))
        val asked = archive.asked.size
        today += 29
        work(null)
        assertEquals(asked, archive.asked.size)
        today += 1
        work(null)
        assertTrue(archive.asked.size > asked)
        assertEquals(CoverRecalled.NoneFound(2u, 20_030), memory.recall(song, stamp))
    }

    @Test
    fun aCoverTheOwnerKeptIsNotTouched() {
        memory.remember(song, stamp, CoverRecalled.KeptByOwner)
        assertTrue(work(cover(5, 3000)) is CoverResult.Nothing)
        assertEquals(emptyList<String>(), archive.asked)
    }

    @Test
    fun noAnswerFromTheArchiveRemembersNothing() {
        archive.fronts["g"] = FrontResult.TryLater("HTTP 503")
        assertEquals(CoverResult.TryLater("HTTP 503"), work(null))
        assertEquals(CoverRecalled.New, memory.recall(song, stamp))
    }

    private fun from(group: String, sameAlbum: Boolean, year: UShort? = 1999u) =
        CoverRelease("r-$group", group, "Title $group", year, sameAlbum, false)

    private fun withoutRelease(vararg releases: CoverRelease) =
        identity().copy(release = null, coverReleases = releases.toList())

    @Test
    fun aSongWithoutAReleaseTakesTheFirstCoverThereIsAndSaysWhereItIsFrom() {
        val releases = withoutRelease(from("lp", true), from("own", false), from("hits", false))
        val front = cover(1, 1200)
        archive.fronts["hits"] = FrontResult.Found(front)
        val last = work(null, releases) as CoverResult.Write
        assertArrayEquals(front, last.bytes)
        assertEquals("Title hits (1999)", last.standIn)
        assertEquals(listOf("front lp", "front own", "front hits"), archive.asked)
        // A picture that cannot be read is none.
        archive.fronts["lp"] = FrontResult.Found(byteArrayOf(1, 2, 3))
        archive.fronts["own"] = FrontResult.Found(front)
        assertEquals("Title own (1999)", (work(null, releases) as CoverResult.Write).standIn)
        val undated = withoutRelease(from("own", false, year = null))
        assertEquals("Title own", (work(null, undated) as CoverResult.Write).standIn)
    }

    @Test
    fun aReleaseTheArchiveHasNoCoverOfGivesWayToTheOthersAndSaysSo() {
        val front = cover(1, 1200)
        archive.fronts["hits"] = FrontResult.Found(front)
        val song =
            identity()
                .copy(
                    coverReleases =
                        listOf(from("lp", true), from("own", false), from("hits", false)),
                )
        val written = work(null, song) as CoverResult.Write
        assertArrayEquals(front, written.bytes)
        assertEquals("Title hits (1999)", written.standIn)
        assertEquals(listOf("front g", "front lp", "front own", "front hits"), archive.asked)
        // The release's own cover comes first and is no stand-in.
        archive.fronts["g"] = FrontResult.Found(cover(2, 1200))
        assertNull((work(null, song) as CoverResult.Write).standIn)
    }

    @Test
    fun theSameAlbumUnderAnotherNameIsNoStandInAndReplacesASmallCover() {
        archive.fronts["lp"] = FrontResult.Found(cover(1, 1200))
        archive.fronts["own"] = FrontResult.Found(cover(2, 1200))
        val same = withoutRelease(from("lp", true), from("own", false))
        assertNull((work(null, same) as CoverResult.Write).standIn)
        assertNull((work(cover(3, 300), same) as CoverResult.Write).standIn)
        archive.asked.clear()
        // A small cover may be the right one: another release's does not take its place.
        assertTrue(work(cover(3, 300), withoutRelease(from("own", false))) is CoverResult.Nothing)
        assertEquals(emptyList<String>(), archive.asked)
    }

    @Test
    fun aSongWithoutAReleaseAndWithoutAnyCoverAtTheArchiveIsRememberedAsNoneFound() {
        val none = withoutRelease(from("lp", true), from("own", false), from("hits", false))
        assertTrue(work(null, none) is CoverResult.Nothing)
        assertEquals(CoverRecalled.NoneFound(1u, 20_000), memory.recall(song, stamp))
    }

    @Test
    fun theAlbumsStandInStaysOneInTheNextSongAndLeavesASmallCoverAlone() {
        val standIn = cover(6, 1000)
        covers[uri(2)] = standIn
        // The stamp the index has may be older than the memory's.
        memory.remember(uri(2), FileStamp(5, 5, 5), CoverRecalled.StandIn("Hits (1999)"))
        val taken = work(null, identity = null, album = listOf(uri(2))) as CoverResult.Write
        assertArrayEquals(standIn, taken.bytes)
        assertEquals("Hits (1999)", taken.standIn)
        val small = work(cover(3, 300), identity = null, album = listOf(uri(2)))
        assertTrue(small is CoverResult.Nothing)
    }

    @Test
    fun aSongNotRecognisedWithoutAnAlbumCoverGetsNothingFromTheArchive() {
        assertTrue(work(null, identity = null) is CoverResult.Nothing)
        assertEquals(emptyList<String>(), archive.asked)
    }
}
