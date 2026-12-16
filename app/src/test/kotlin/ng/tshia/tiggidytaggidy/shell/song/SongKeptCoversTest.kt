package ng.tshia.tiggidytaggidy.shell.song

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.ArchiveNote
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.Candidates
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.Kept
import ng.tshia.tiggidytaggidy.cover.KeptCovers
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.pipeline.extrasFollow
import ng.tshia.tiggidytaggidy.pipeline.undoFollow
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The covers the swipe found stay for the song (SPEC-cover 13, from release 6 on): a song opened
 * again shows them at once, and the app's own writes, a change from outside and leaving act on them
 * as the spec says. Each controller is a new visit to the song; the store lives on between them.
 */
@RunWith(RobolectricTestRunner::class)
class SongKeptCoversTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "kept-covers-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var folder: File
    private lateinit var store: CoversFound

    /** One byte per picture; its hash is a number seeded by it, so only equal bytes match. */
    private val hash = { bytes: ByteArray ->
        java.util.Random(bytes[0].toLong()).nextLong().toULong()
    }

    private var row = TestRows.complete(1)
    private val song = Song(row.uri, "Music/", "file1.flac", "audio/flac", 1L, 1L)

    /** The cover in the file, and the one before the app. */
    private var inFile: ByteArray? = byteArrayOf(1)
    private var before: ByteArray? = null
    private var archive = listOf(archived(3), archived(4))
    private var note: ArchiveNote? = null
    private var loads = 0
    private val picked = mutableMapOf<Uri, ByteArray>()
    private val pick = Uri.parse("content://media/picker/1")
    private val kept = mutableListOf<Candidate>()

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        folder = File(context.filesDir, "kept-covers-${System.nanoTime()}")
        store = CoversFound(db, folder, hash) { it }
    }

    private val job = SupervisorJob()

    @After
    fun cleanUp() {
        // The controller's own coroutines end before the database goes.
        runBlocking { job.cancelAndJoin() }
        db.close()
        context.deleteDatabase(name)
        folder.deleteRecursively()
    }

    private fun archived(n: Int) =
        Candidate.FromArchive(byteArrayOf(n.toByte()), "release/r$n", "Album $n", 2000 + n, false)

    private fun bitmapOf(bytes: ByteArray): ImageBitmap =
        Bitmap.createBitmap(1 + bytes[0], 1, Bitmap.Config.ARGB_8888).asImageBitmap()

    /** A new visit: a controller of its own over the same database and folder. */
    private fun visit(
        io: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Unconfined,
        keptIn: KeptCovers = store,
    ) =
        SongController(
            scope = CoroutineScope(Dispatchers.Unconfined + job),
            io = io,
            uri = row.uri,
            sources = SongSources({ row }, { song }, { false }, { SettingsSnapshot() }),
            builder = SongStateBuilder { _: Uri, _: FileStamp -> Memory.New },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song) = inFile
                },
            decode = { bytes, _ -> bitmapOf(bytes) },
            retry = {},
            hueOf = { it.width * 10 },
            candidates = { _, file ->
                loads++
                val list =
                    listOfNotNull(
                        file?.let { Candidate.InFile(it) },
                        before?.let { Candidate.BeforeApp(it) },
                    ) + archive
                Candidates(list, note)
            },
            readPicture = { picked[it] },
            pictureSize = { CoverSize(it[0] * 100, it[0] * 100) },
            keep = { choice, _ -> kept += choice.cover!! },
            kept = keptIn,
            beforeApp = { before },
            hashOf = hash,
        )

    /** The app's own write put [cover] in the file: its stamp moves and the memories go along. */
    private fun appWrites(cover: ByteArray?, follow: (Uri, FileStamp, FileStamp) -> Unit) {
        val old = row.stamp
        row =
            row.copy(
                stamp = FileStamp(old.size + 1, old.dateModified + 1, old.generationModified + 1),
            )
        inFile = cover
        follow(row.uri, old, row.stamp)
    }

    private fun SongController.swiped(): SongController {
        show(1080)
        loadSwipe(1080)
        return this
    }

    private fun List<SwipePage>.names() = map {
        when (val c = it.candidate) {
            null -> "file"
            is Candidate.BeforeApp -> "before${c.bytes[0]}"
            is Candidate.FromArchive -> "archive${c.preview[0]}"
            is Candidate.Earlier -> "earlier${c.bytes[0]}"
            is Candidate.OwnPicture -> "own${c.bytes[0]}"
            is Candidate.InFile -> "infile"
        }
    }

    @Test
    fun aSongOpenedAgainShowsTheCoversFoundAtOnceWithoutAskingTheArchive() {
        visit().swiped()
        assertEquals(1, loads)
        val again = visit()
        again.show(1080)
        assertEquals(listOf("file", "archive3", "archive4"), again.swipe.value!!.pages.names())
        assertNull(again.swipe.value!!.note)
        // The first swipe of this visit does not search again.
        again.loadSwipe(1080)
        assertEquals(1, loads)
    }

    @Test
    fun theViewOpensOnTheFilesCoverAndLeavingFromThereWritesNothing() {
        visit().swiped()
        val again = visit()
        again.show(1080)
        assertEquals(null, again.swipe.value!!.pages[0].candidate)
        again.leave()
        assertEquals(emptyList<Candidate>(), kept)
        // Nor does the song opened and left a third time change what is kept.
        val third = visit()
        third.show(1080)
        third.leave()
        assertEquals(emptyList<Candidate>(), kept)
        assertEquals(listOf("file", "archive3", "archive4"), third.swipe.value!!.pages.names())
    }

    @Test
    fun aCoverChosenOnLeavingBecomesTheFilesAndTheOneItHadStaysAmongThem() {
        val first = visit().swiped()
        first.settle(1)
        first.leave()
        assertEquals(listOf(3.toByte()), kept.map { (it as Candidate.FromArchive).preview[0] })
        appWrites(byteArrayOf(3)) { u, b, a -> extrasFollow(db)(u, b, a) }
        val again = visit()
        again.show(1080)
        // The archive's front that is in the file now is the first page only; the old one stays.
        assertEquals(listOf("file", "archive4", "earlier1"), again.swipe.value!!.pages.names())
    }

    @Test
    fun aCoverWrittenTwiceKeepsEveryCoverTheFileHad() {
        val first = visit().swiped()
        first.settle(1)
        first.leave()
        appWrites(byteArrayOf(3)) { u, b, a -> extrasFollow(db)(u, b, a) }
        val second = visit()
        second.show(1080)
        second.settle(1)
        second.leave()
        appWrites(byteArrayOf(4)) { u, b, a -> extrasFollow(db)(u, b, a) }
        val third = visit()
        third.show(1080)
        assertEquals(listOf("file", "archive3", "earlier1"), third.swipe.value!!.pages.names())
    }

    @Test
    fun theCoverBeforeTheAppIsReadAgainAtEveryOpeningNotKept() {
        before = byteArrayOf(2)
        visit().swiped()
        val same = visit()
        same.show(1080)
        assertEquals(
            listOf("file", "before2", "archive3", "archive4"),
            same.swipe.value!!.pages.names(),
        )
        before = byteArrayOf(9)
        val other = visit()
        other.show(1080)
        assertEquals(
            listOf("file", "before9", "archive3", "archive4"),
            other.swipe.value!!.pages.names(),
        )
        before = null
        val none = visit()
        none.show(1080)
        assertEquals(listOf("file", "archive3", "archive4"), none.swipe.value!!.pages.names())
    }

    @Test
    fun theCoverInTheFileIsReadAgainAtEveryOpeningAndAFileWithoutOneHasNoFirstPicture() {
        visit().swiped()
        val again = visit()
        again.show(1080)
        assertEquals(2, again.swipe.value!!.pages[0].image!!.width)
        // An undo or a change that left no cover at all.
        appWrites(null) { u, b, a -> undoFollow(db)(u, b, a) }
        val bare = visit()
        bare.show(1080)
        assertNull(bare.swipe.value!!.pages[0].image)
        assertTrue(bare.swipe.value!!.pages.size > 1)
    }

    @Test
    fun theAppsOwnWritesDoNotDropTheCovers() {
        // "Triggers": the lyrics written by the job or the service, the undo, are no outside
        // change.
        visit().swiped()
        appWrites(byteArrayOf(1)) { u, b, a -> extrasFollow(db)(u, b, a) }
        appWrites(byteArrayOf(1)) { u, b, a -> undoFollow(db)(u, b, a) }
        val again = visit()
        again.show(1080)
        assertEquals(listOf("file", "archive3", "archive4"), again.swipe.value!!.pages.names())
        assertEquals(1, loads)
    }

    @Test
    fun aChangeFromOutsideHidesTheCoversAndTheNextSwipeSearchesAgain() {
        visit().swiped()
        val old = row.stamp
        store.remember(row.uri, old, listOf(Kept(archived(5))))
        row = row.copy(stamp = FileStamp(99, 99, 99))
        val again = visit()
        again.show(1080)
        assertNull(again.swipe.value)
        // Not shown, and not deleted at the opening: they go with Retry and "Delete undo data".
        assertEquals(1, store.recall(row.uri, old).size)
        assertEquals(emptyList<Any>(), store.recall(row.uri, row.stamp))
        again.loadSwipe(1080)
        assertEquals(2, loads)
        assertEquals(listOf("file", "archive3", "archive4"), again.swipe.value!!.pages.names())
    }

    @Test
    fun aPictureTheOwnerPickedStaysAsTheLastPageWithItsSize() {
        picked[pick] = byteArrayOf(7)
        val first = visit().swiped()
        first.picked(pick, 1080)
        val again = visit()
        again.show(1080)
        val pages = again.swipe.value!!.pages
        assertEquals(listOf("file", "archive3", "archive4", "own7"), pages.names())
        assertEquals(CoverSize(700, 700), pages.last().size)
        // The swipe does not follow a pick that was made in an earlier visit.
        assertEquals(0, again.swipe.value!!.picks)
    }

    @Test
    fun aPictureTheOwnerPickedBeforeAnySwipeIsKeptWithTheCandidates() {
        picked[pick] = byteArrayOf(7)
        val first = visit()
        first.show(1080)
        first.picked(pick, 1080)
        val again = visit()
        again.show(1080)
        assertEquals(
            listOf("file", "archive3", "archive4", "own7"),
            again.swipe.value!!.pages.names(),
        )
    }

    @Test
    fun aPictureKeptAloneMeetsTheCandidatesAtTheFirstSwipe() {
        // The archive stopped: nothing of it is kept, the pick is, and the next swipe asks again.
        note = ArchiveNote.UNREACHABLE
        archive = emptyList()
        picked[pick] = byteArrayOf(7)
        val first = visit()
        first.show(1080)
        first.picked(pick, 1080)
        archive = listOf(archived(3))
        note = null
        val again = visit()
        again.show(1080)
        assertEquals(listOf("file", "own7"), again.swipe.value!!.pages.names())
        again.loadSwipe(1080)
        assertEquals(2, loads)
        assertEquals(listOf("file", "archive3", "own7"), again.swipe.value!!.pages.names())
    }

    @Test
    fun whatTheArchiveFoundBeforeItStoppedIsNotKept() {
        note = ArchiveNote.UNREACHABLE
        visit().swiped()
        val again = visit()
        again.show(1080)
        assertNull(again.swipe.value)
        again.loadSwipe(1080)
        assertEquals(2, loads)
    }

    @Test
    fun aKeptCoverCanBeChosenAndWrittenLikeAFoundOne() {
        visit().swiped()
        val again = visit()
        again.show(1080)
        again.settle(2)
        again.leave()
        assertEquals("release/r4", (kept.single() as Candidate.FromArchive).path)
    }

    @Test
    fun theFilesCoverThatIsNotAmongTheKeptOnesIsKeptWhenTheSongIsOpened() {
        visit().swiped()
        // The job put another cover in the file; the owner then writes one from the swipe.
        appWrites(byteArrayOf(8)) { u, b, a -> extrasFollow(db)(u, b, a) }
        val again = visit()
        again.show(1080)
        again.settle(1)
        again.leave()
        appWrites(byteArrayOf(3)) { u, b, a -> extrasFollow(db)(u, b, a) }
        val third = visit()
        third.show(1080)
        assertEquals(
            listOf("file", "archive4", "earlier1", "earlier8"),
            third.swipe.value!!.pages.names(),
        )
    }

    /** A store whose [open] waits at [gate]: a restore that is slow. */
    private class Gated(
        private val inner: KeptCovers,
        val gate: java.util.concurrent.CountDownLatch,
    ) : KeptCovers by inner {
        /** Counted down when the restore is inside [open]. */
        val entered = java.util.concurrent.CountDownLatch(1)

        override fun open(uri: Uri, stamp: FileStamp): List<Kept> {
            entered.countDown()
            gate.await(10, java.util.concurrent.TimeUnit.SECONDS)
            return inner.open(uri, stamp)
        }
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.nanoTime() + 10_000_000_000L
        while (!done()) {
            check(System.nanoTime() < until) { "waited for $what" }
            Thread.sleep(5)
        }
    }

    @Test
    fun aSwipeDuringASlowRestoreLosesNoKeptCover() {
        // Two writes leave the archive's fronts and an earlier cover kept.
        val first = visit().swiped()
        first.settle(1)
        first.leave()
        appWrites(byteArrayOf(3)) { u, b, a -> extrasFollow(db)(u, b, a) }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(3)
        try {
            val gate = java.util.concurrent.CountDownLatch(1)
            val gated = Gated(store, gate)
            val slow = visit(pool.asCoroutineDispatcher(), gated)
            slow.show(1080)
            // The swipe comes while the restore is provably inside the store's open.
            assertTrue(gated.entered.await(10, java.util.concurrent.TimeUnit.SECONDS))
            slow.loadSwipe(1080)
            gate.countDown()
            // Whoever shows the pages last has done its keeping before.
            waitFor("the pages") { slow.swipe.value != null }
            val kept = store.recall(row.uri, row.stamp)
            assertEquals(
                listOf("archive3", "archive4", "earlier1"),
                kept.map {
                    when (val c = it.candidate) {
                        is Candidate.FromArchive -> "archive${c.preview[0]}"
                        is Candidate.Earlier -> "earlier${c.bytes[0]}"
                        else -> "other"
                    }
                },
            )
            assertEquals(listOf("file", "archive4", "earlier1"), slow.swipe.value!!.pages.names())
        } finally {
            pool.shutdown()
            assertTrue(pool.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS))
        }
    }

    @Test
    fun aViewBuiltWithTheOldStampLosesNoKeptCoverThatFollowedAWrite() {
        // The covers follow a write before the song is indexed again: the view still holds the old
        // stamp (app-shell-68).
        picked[pick] = byteArrayOf(7)
        val first = visit().swiped()
        first.picked(pick, 1080)
        val old = row.stamp
        appWrites(byteArrayOf(3)) { u, b, a -> extrasFollow(db)(u, b, a) }
        val written = row.stamp
        row = row.copy(stamp = old)
        visit().show(1080)
        assertEquals(
            listOf("archive3", "archive4", "earlier1", "own7"),
            store.recall(row.uri, written).map {
                when (val c = it.candidate) {
                    is Candidate.FromArchive -> "archive${c.preview[0]}"
                    is Candidate.Earlier -> "earlier${c.bytes[0]}"
                    is Candidate.OwnPicture -> "own${c.bytes[0]}"
                    else -> "other"
                }
            },
        )
    }

    @Test
    fun aPictureTheOwnerPicksDuringASlowRestoreLosesNoKeptCover() {
        // The pick that arrives with the view's first build (app-shell-69): the earlier cover and
        // the archive's fronts are kept first, then the restore is held at its gate.
        val first = visit().swiped()
        first.settle(1)
        first.leave()
        appWrites(byteArrayOf(3)) { u, b, a -> extrasFollow(db)(u, b, a) }
        picked[pick] = byteArrayOf(7)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(3)
        try {
            val gate = java.util.concurrent.CountDownLatch(1)
            val gated = Gated(store, gate)
            val slow = visit(pool.asCoroutineDispatcher(), gated)
            slow.show(1080)
            assertTrue(gated.entered.await(10, java.util.concurrent.TimeUnit.SECONDS))
            slow.picked(pick, 1080)
            // Unfixed, the pick shows its page at once; fixed, it waits for the restore.
            val shown = System.nanoTime() + 500_000_000L
            while (slow.swipe.value == null && System.nanoTime() < shown) Thread.sleep(5)
            gate.countDown()
            waitFor("the pages") {
                val names = slow.swipe.value?.pages?.names().orEmpty()
                "own7" in names && "archive4" in names
            }
            assertEquals(
                listOf("archive3", "archive4", "earlier1", "own7"),
                store.recall(row.uri, row.stamp).map {
                    when (val c = it.candidate) {
                        is Candidate.FromArchive -> "archive${c.preview[0]}"
                        is Candidate.Earlier -> "earlier${c.bytes[0]}"
                        is Candidate.OwnPicture -> "own${c.bytes[0]}"
                        else -> "other"
                    }
                },
            )
            assertEquals(
                listOf("file", "archive4", "earlier1", "own7"),
                slow.swipe.value!!.pages.names(),
            )
        } finally {
            pool.shutdown()
            assertTrue(pool.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS))
        }
    }

    @Test
    fun anArchiveThatWasNotAskedToTheEndKeepsWhatWasKeptOfItBefore() {
        // Its only front is in the file now, so the restore has no page to show and the first
        // swipe asks the archive again: offline, with an empty answer and a note.
        archive = listOf(archived(3))
        visit().swiped()
        appWrites(byteArrayOf(3)) { u, b, a -> extrasFollow(db)(u, b, a) }
        note = ArchiveNote.UNREACHABLE
        archive = emptyList()
        val again = visit()
        again.show(1080)
        again.loadSwipe(1080)
        assertEquals(2, loads)
        val names =
            store.recall(row.uri, row.stamp).map { (it.candidate as? Candidate.FromArchive)?.path }
        assertEquals(listOf("release/r3"), names.filterNotNull())
    }
}
