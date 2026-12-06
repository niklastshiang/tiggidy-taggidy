package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
    private val row = TestRows.complete(1)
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
                Candidate.PickPicture,
                Candidate.SearchCov("Josh Woodward", "Dirty Wings"),
            ),
            null,
        )
    private val picked = mutableMapOf<Uri, ByteArray>()
    private val kept = mutableListOf<Candidate>()

    private val controller by lazy {
        SongController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            uri = row.uri,
            sources = SongSources({ row }, { entry }, { false }, { SettingsSnapshot() }),
            builder = SongStateBuilder { _: Uri, _: FileStamp -> Memory.New },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song) = byteArrayOf(1)
                },
            decode = { bytes, _ -> bitmapOf(bytes) },
            retry = {},
            hueOf = { it.width * 10 },
            candidates = { row, inFile ->
                loads += row to inFile
                found
            },
            readPicture = { picked[it] },
            pictureSize = { CoverSize(it[0] * 100, it[0] * 100) },
            keepCover = { kept += it },
        )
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
        assertEquals(5, pages.size)
        // The first page is the file's cover as the screen already shows it.
        assertNull(pages[0].candidate)
        assertSame(controller.cover.value, pages[0].image)
        assertTrue(pages[1].candidate is Candidate.BeforeApp)
        assertSame(bitmapOf(byteArrayOf(2)), pages[1].image)
        assertEquals(CoverSize(200, 200), pages[1].size)
        assertTrue(pages[2].candidate is Candidate.FromArchive)
        assertSame(bitmapOf(byteArrayOf(3)), pages[2].image)
        assertEquals(Candidate.PickPicture, pages[3].candidate)
        assertNull(pages[3].image)
        assertTrue(pages[4].candidate is Candidate.SearchCov)
        assertNull(controller.swipe.value!!.note)
    }

    @Test
    fun theArchivesNoteIsPassedOn() {
        found = Candidates(listOf(Candidate.PickPicture), ArchiveNote.OFFLINE)
        controller.show(1080)
        controller.loadSwipe(1080)
        assertEquals(ArchiveNote.OFFLINE, controller.swipe.value!!.note)
    }

    @Test
    fun theColoursFollowThePageTheSwipeSettlesOn() {
        controller.show(1080)
        // The file's cover decodes to a bitmap 2 px wide: hue 20.
        assertEquals(20, controller.coverHue.value)
        controller.loadSwipe(1080)
        controller.settle(2)
        assertEquals(40, controller.coverHue.value)
        // A tile has the app's colours.
        controller.settle(3)
        assertNull(controller.coverHue.value)
        controller.settle(0)
        assertEquals(20, controller.coverHue.value)
    }

    @Test
    fun aPictureFromAFileComesBeforeTheTileAndReplacesAnEarlierOne() {
        controller.show(1080)
        controller.loadSwipe(1080)
        val first = Uri.parse("content://media/picker/1")
        val second = Uri.parse("content://media/picker/2")
        picked[first] = byteArrayOf(7)
        picked[second] = byteArrayOf(8)
        controller.picked(first, 1080)
        var pages = controller.swipe.value!!.pages
        assertEquals(6, pages.size)
        assertTrue(pages[3].candidate is Candidate.OwnPicture)
        assertSame(bitmapOf(byteArrayOf(7)), pages[3].image)
        assertEquals(Candidate.PickPicture, pages[4].candidate)
        // It is shown, so the colours are its own.
        assertEquals(80, controller.coverHue.value)
        controller.picked(second, 1080)
        pages = controller.swipe.value!!.pages
        assertEquals(6, pages.size)
        assertSame(bitmapOf(byteArrayOf(8)), pages[3].image)
    }

    @Test
    fun aPictureThatCannotBeReadChangesNothing() {
        controller.show(1080)
        controller.loadSwipe(1080)
        controller.picked(Uri.parse("content://media/picker/gone"), 1080)
        assertEquals(5, controller.swipe.value!!.pages.size)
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
    }

    @Test
    fun leavingWithTheFilesCoverATileOrNoSwipeKeepsNothing() {
        controller.show(1080)
        controller.leave()
        controller.loadSwipe(1080)
        // Swiped to another cover and back again.
        controller.settle(1)
        controller.settle(0)
        controller.leave()
        controller.settle(3)
        controller.leave()
        assertEquals(emptyList<Candidate>(), kept)
    }
}
