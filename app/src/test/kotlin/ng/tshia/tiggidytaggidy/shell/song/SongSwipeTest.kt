package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.ArchiveNote
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.Candidates
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The cover swipe's state in the song's controller (SPEC-cover 12 and 14, expressive-look 15). */
@RunWith(RobolectricTestRunner::class)
class SongSwipeTest {
    private var snapshot = SettingsSnapshot()
    private var row = TestRows.complete(1)
    private val entry = Song(row.uri, "Music/", "file1.flac", "audio/flac", 1L, 1L)

    /** Each picture is one byte; its decoded bitmap and its hue are told by that byte. */
    private val bitmaps = mutableMapOf<Byte, ImageBitmap>()

    private fun bitmapOf(bytes: ByteArray) =
        bitmaps.getOrPut(bytes[0]) {
            Bitmap.createBitmap(1 + bytes[0], 1, Bitmap.Config.ARGB_8888).asImageBitmap()
        }

    private val loads = mutableListOf<Pair<IndexedSong, ByteArray?>>()
    private var found =
        Candidates(
            listOf(
                Candidate.InFile(byteArrayOf(1)),
                Candidate.BeforeApp(byteArrayOf(2)),
                Candidate.FromArchive(byteArrayOf(3), "release/r", "Dirty Wings", 2007, false),
            ),
            null,
        )
    /** Holds the candidates back, as a slow network does. */
    private var wait: CompletableDeferred<Unit>? = null
    private val undecodable = mutableSetOf<Byte>()
    private val picked = mutableMapOf<Uri, ByteArray>()
    private val first = Uri.parse("content://media/picker/1")
    private val second = Uri.parse("content://media/picker/2")
    private val kept = mutableListOf<Candidate>()
    private val keptPictures = mutableListOf<ImageBitmap?>()

    private val controller by lazy {
        SongController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            uri = row.uri,
            sources = SongSources({ row }, { entry }, { false }, { snapshot }),
            builder = SongStateBuilder { _: Uri, _: FileStamp -> Memory.New },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song) = byteArrayOf(1)
                },
            decode = { bytes, _ -> if (bytes[0] in undecodable) null else bitmapOf(bytes) },
            retry = {},
            hueOf = { it.width * 10 },
            candidates = { row, inFile ->
                loads += row to inFile
                wait?.await()
                found
            },
            readPicture = { picked[it] },
            pictureSize = { CoverSize(it[0] * 100, it[0] * 100) },
            keep = { choice, picture ->
                kept += choice.cover!!
                keptPictures += picture
            },
        )
    }

    @Test
    fun ignoresBothSwitches() {
        // SPEC-says-what-it-does 19: the owner's own swipe is not gated by either cover switch.
        snapshot =
            SettingsSnapshot(
                barItems =
                    ng.tshia.tiggidytaggidy.core.BarItem.entries -
                        ng.tshia.tiggidytaggidy.core.BarItem.COVER,
                coverFill = false,
                coverImprove = false,
            )
        controller.show(1080)
        controller.loadSwipe(1080)
        assertEquals(3, controller.swipe.value!!.pages.size)
        controller.settle(2)
        controller.leave()
        assertTrue(kept.single() is Candidate.FromArchive)
    }

    @Test
    fun theCandidatesAreLoadedAtTheFirstSwipeOnlyAndOnce() {
        controller.show(1080)
        assertNull(controller.swipe.value)
        assertEquals(0, loads.size)
        controller.loadSwipe(1080)
        controller.loadSwipe(1080)
        assertEquals(1, loads.size)
        assertEquals(row.uri, loads[0].first.uri)
        assertEquals(1.toByte(), loads[0].second!![0])
    }

    @Test
    fun thePagesAreTheFilesCoverThenTheOthersInTheirOrder() {
        controller.show(1080)
        controller.loadSwipe(1080)
        val pages = controller.swipe.value!!.pages
        assertEquals(3, pages.size)
        // The first page is the file's cover as the screen already shows it.
        assertNull(pages[0].candidate)
        assertSame(controller.cover.value, pages[0].image)
        assertTrue(pages[1].candidate is Candidate.BeforeApp)
        assertSame(bitmapOf(byteArrayOf(2)), pages[1].image)
        assertEquals(CoverSize(200, 200), pages[1].size)
        assertTrue(pages[2].candidate is Candidate.FromArchive)
        assertSame(bitmapOf(byteArrayOf(3)), pages[2].image)
        assertNull(controller.swipe.value!!.note)
    }

    @Test
    fun theFirstPageFollowsAFileThatChanged() {
        controller.show(1080)
        controller.loadSwipe(1080)
        row = TestRows.bare(1).copy(stamp = FileStamp(9, 9, 9))
        controller.show(1080)
        val pages = controller.swipe.value!!.pages
        assertNull(pages[0].image)
        assertEquals(3, pages.size)
    }

    @Test
    fun theArchivesNoteIsPassedOn() {
        found = Candidates(emptyList(), ArchiveNote.UNREACHABLE)
        controller.show(1080)
        controller.loadSwipe(1080)
        assertEquals(ArchiveNote.UNREACHABLE, controller.swipe.value!!.note)
        // A picked picture does not take the line away.
        picked[first] = byteArrayOf(7)
        controller.picked(first, 1080)
        assertEquals(ArchiveNote.UNREACHABLE, controller.swipe.value!!.note)
    }

    @Test
    fun aCandidateThatCannotBeDecodedIsNoPage() {
        undecodable += 2
        controller.show(1080)
        controller.loadSwipe(1080)
        val pages = controller.swipe.value!!.pages
        assertEquals(2, pages.size)
        assertTrue(pages[1].candidate is Candidate.FromArchive)
    }

    @Test
    fun theColoursFollowThePageTheSwipeSettlesOn() {
        controller.show(1080)
        // The file's cover decodes to a bitmap 2 px wide: hue 20.
        assertEquals(20, controller.coverHue.value)
        controller.loadSwipe(1080)
        controller.settle(2)
        assertEquals(40, controller.coverHue.value)
        controller.settle(0)
        assertEquals(20, controller.coverHue.value)
    }

    @Test
    fun thePageThatLoadsKeepsTheColoursAndIsNothingToKeep() {
        wait = CompletableDeferred()
        controller.show(1080)
        controller.loadSwipe(1080)
        controller.settle(1)
        assertEquals(20, controller.coverHue.value)
        controller.leave()
        assertEquals(emptyList<Candidate>(), kept)
    }

    @Test
    fun aPictureFromAFileComesLastAndReplacesAnEarlierOne() {
        controller.show(1080)
        controller.loadSwipe(1080)
        picked[first] = byteArrayOf(7)
        picked[second] = byteArrayOf(8)
        controller.picked(first, 1080)
        var view = controller.swipe.value!!
        assertEquals(4, view.pages.size)
        assertTrue(view.pages[3].candidate is Candidate.OwnPicture)
        assertSame(bitmapOf(byteArrayOf(7)), view.pages[3].image)
        assertEquals(1, view.picks)
        // It is shown, so the colours are its own.
        assertEquals(80, controller.coverHue.value)
        controller.picked(second, 1080)
        view = controller.swipe.value!!
        assertEquals(4, view.pages.size)
        assertSame(bitmapOf(byteArrayOf(8)), view.pages[3].image)
        assertEquals(2, view.picks)
        assertEquals(90, controller.coverHue.value)
        controller.leave()
        assertEquals(8.toByte(), (kept.single() as Candidate.OwnPicture).bytes[0])
    }

    @Test
    fun aPictureFromAFileBeforeTheFirstSwipeIsShownAtOnceAndTheCandidatesComeBeforeIt() {
        val slow = CompletableDeferred<Unit>()
        wait = slow
        picked[first] = byteArrayOf(7)
        controller.show(1080)
        controller.picked(first, 1080)
        assertEquals(1, loads.size)
        assertEquals(2, controller.swipe.value!!.pages.size)
        assertEquals(80, controller.coverHue.value)
        val _ = slow.complete(Unit)
        val view = controller.swipe.value!!
        assertEquals(4, view.pages.size)
        assertTrue(view.pages[1].candidate is Candidate.BeforeApp)
        assertTrue(view.pages[3].candidate is Candidate.OwnPicture)
        // The candidates' arrival is no pick: the pager is not sent anywhere, and what is kept on
        // leaving is still the picture shown.
        assertEquals(1, view.picks)
        assertEquals(80, controller.coverHue.value)
        controller.leave()
        assertTrue(kept.single() is Candidate.OwnPicture)
    }

    @Test
    fun aPictureThatCannotBeReadChangesNothing() {
        controller.show(1080)
        controller.loadSwipe(1080)
        controller.picked(Uri.parse("content://media/picker/gone"), 1080)
        assertEquals(3, controller.swipe.value!!.pages.size)
        assertEquals(0, controller.swipe.value!!.picks)
        assertEquals(20, controller.coverHue.value)
    }

    @Test
    fun leavingWithAnotherCoverShownKeepsItOnce() {
        controller.show(1080)
        controller.loadSwipe(1080)
        controller.settle(2)
        controller.leave()
        controller.leave()
        assertEquals(1, kept.size)
        assertTrue(kept.single() is Candidate.FromArchive)
        // The picture goes along: the list shows it until the file is written.
        assertSame(bitmapOf(byteArrayOf(3)), keptPictures.single())
    }

    @Test
    fun leavingWithoutASwipeKeepsNothing() {
        controller.show(1080)
        controller.leave()
        assertEquals(emptyList<Candidate>(), kept)
    }

    @Test
    fun leavingAfterASwipeBackToTheFilesCoverKeepsNothing() {
        controller.show(1080)
        controller.loadSwipe(1080)
        controller.settle(1)
        controller.settle(0)
        controller.leave()
        assertEquals(emptyList<Candidate>(), kept)
    }
}
