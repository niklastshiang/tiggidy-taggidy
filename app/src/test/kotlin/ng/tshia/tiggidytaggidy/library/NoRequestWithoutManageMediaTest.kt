package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.shell.owner.AppOpen
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * SPEC-write-grants, "R4" (app-shell-98): without the permission to manage media a write request
 * makes the system show its own dialog. What the app runs by itself (the job, the alignment loop
 * and service, the indexer, the sweep) sends nothing then; the owner's own tap may (the song view's
 * writes, "Look for suggestions", clean-up, the undo). One real file, the real guard, the real
 * library with the taker the wiring builds, a window of the app visible all the time (`AppOpen`),
 * so that the permission is the only reason nothing is sent.
 */
@RunWith(RobolectricTestRunner::class)
class NoRequestWithoutManageMediaTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "no-request-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private val dir = Files.createTempDirectory("tiggidy-no-request").toFile()
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val file = File(dir, "a.mp3")
    private val original = silentMp3Bytes()
    private val lines = listOf(TimedLine(1_000u, "one"))

    /** The phone: a file that opens for writing only with a grant, a request that gives one. */
    private inner class Phone : MediaFiles by ContentFiles(mutableMapOf(uri to file)) {
        private val inner = ContentFiles(mutableMapOf(uri to file))
        var has = false
        var manage = false
        val requests = mutableListOf<List<Uri>>()

        override fun stamp(uri: Uri): FileStamp? =
            file
                .takeIf { it.exists() }
                ?.let { FileStamp(it.length(), it.readBytes().contentHashCode().toLong(), 1) }

        override fun canManageMedia() = manage

        override fun requestWriteAccess(uris: List<Uri>) {
            requests += uris
            has = true
        }

        override fun hasWriteGrant(uris: List<Uri>): Set<Uri> =
            if (has) uris.toSet() else emptySet()

        override fun openWrite(uri: Uri): ParcelFileDescriptor? =
            if (has) inner.openWrite(uri) else null
    }

    private val phone = Phone()

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        file.writeBytes(original)
        AppOpen.started()
    }

    @After
    fun cleanUp() {
        AppOpen.stopped()
        db.close()
        context.deleteDatabase(name)
        dir.deleteRecursively()
    }

    private fun library(atTheTap: Boolean): MediaLibrary {
        val queue = SongQueue(db)
        val guard =
            WriteGuard(
                SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE },
                SafetyRows(db),
                ::inspectWithCore,
                active = ActiveWrites(),
                undo =
                    UndoStore(
                        UndoParts(File(dir, "undo")) { Long.MAX_VALUE },
                        UndoSteps(db) { 1_000L },
                    ),
                settled = { r, stamp -> queue.keep(r.uri, stamp) },
            )
        return MediaLibrary(phone, queue, guard, settle = {}, atTheTap = atTheTap)
    }

    private fun write(library: MediaLibrary): WriteResult = runBlocking {
        library
            .write(
                listOf(SongResult(song, phone.stamp(uri)!!, syncedLyricsEdit(lines), null, lines)),
            )
            .results
            .getValue(uri)
    }

    @Test
    fun aWriteTheAppRunsByItselfSendsNothingAndTheSongIsWrittenOnceThePermissionIsBack() {
        // The job, the alignment loop and service, the indexer and the sweep all build
        // their library without the flag (the source test below holds that).
        val byItself = library(atTheTap = false)
        assertEquals(WriteResult.REFUSED, write(byItself))
        assertEquals(emptyList<List<Uri>>(), phone.requests)
        // Nothing was copied, nothing written, no row left: the song waits as it does with no
        // window.
        assertArrayEquals(original, file.readBytes())
        assertEquals(0, SafetyRows(db).writing().size)

        // The owner gives the permission back and the app is open: the next write takes the grant.
        phone.manage = true
        assertEquals(WriteResult.WRITTEN, write(byItself))
        assertEquals(1, phone.requests.size)
        assertFalse(file.readBytes().contentEquals(original))
    }

    @Test
    fun aWriteAtTheOwnersTapStillSendsItsRequestWithoutThePermission() {
        assertEquals(WriteResult.WRITTEN, write(library(atTheTap = true)))
        assertEquals(1, phone.requests.size)
    }

    @Test
    fun withThePermissionAWriteByItselfStillSendsItsRequest() {
        phone.manage = true
        assertEquals(WriteResult.WRITTEN, write(library(atTheTap = false)))
        assertEquals(1, phone.requests.size)
    }

    private fun songs(count: Int) =
        (1..count).map { Uri.parse("content://media/external/audio/media/$it") }

    @Test
    fun theGrantsAtTheTapOfAcceptAllAreNotRequestedWithoutThePermissionAndNothingIsShown() {
        // The window is visible (AppOpen), so the permission is the only reason. The songs stay
        // without a grant: the run ends NO_WRITE_ACCESS and its suggestions wait (AcceptAllTest).
        val store = GrantStore()
        store.manageMedia = false
        takeGrantsAtTheTap(store, songs(3))
        assertEquals(emptyList<List<Uri>>(), store.requests)
        assertEquals(emptySet<Uri>(), store.granted)
    }

    @Test
    fun theGrantsAtTheTapOfAcceptAllAreRequestedWithThePermission() {
        val store = GrantStore()
        val all = songs(3)
        takeGrantsAtTheTap(store, all)
        assertEquals(listOf(all), store.requests)
        assertEquals(all.toSet(), store.granted)
    }

    @Test
    fun theGrantsAtTheTapSendNothingWhenNoWindowIsVisibleEither() {
        AppOpen.stopped()
        val store = GrantStore()
        takeGrantsAtTheTap(store, songs(2))
        assertEquals(emptyList<List<Uri>>(), store.requests)
        AppOpen.started()
    }

    @Test
    fun theCallersAreClassifiedAsTheSpecSaysAndTheDefaultIsTheCautiousOne() {
        val tap = Regex("atTheTap = true")
        val named = { path: String, regex: Regex -> regex.findAll(sourceOf(path)).count() }
        // The owner's tap: the song view (the owner's own change and its accept), "Accept all" (its
        // accepting only: the grants at its tap are taken by a taker that is not at the tap, so
        // that nothing is sent without the permission), "Look for suggestions", clean-up, the undo.
        assertEquals(2, named("shell/song/SongWiring.kt", tap))
        assertEquals(1, named("shell/owner/AcceptAllWiring.kt", tap))
        assertEquals(1, named("shell/owner/AcceptAllWiring.kt", Regex("atTheTap = false")))
        assertEquals(1, named("shell/cleanup/CleanUpWiring.kt", tap))
        assertEquals(1, named("library/UndoTaker.kt", tap))
        assertEquals(0, named("library/GrantTaker.kt", tap))
        assertEquals(1, named("pipeline/LookupWiring.kt", tap))
        // By itself: the job, the alignment service, the indexer and the visible pass never name
        // the flag, so they get the default, which sends nothing without the permission.
        for (path in
            listOf(
                "library/LibraryWorker.kt",
                "pipeline/AlignmentService.kt",
                "pipeline/AlignmentLoop.kt",
                "shell/index/IndexWiring.kt",
                "shell/owner/GrantPass.kt",
            )) {
            assertFalse(path, sourceOf(path).contains("atTheTap"))
        }
        assertTrue(
            sourceOf("library/GrantTaker.kt").contains("private val atTheTap: Boolean = false"),
        )
        assertTrue(sourceOf("library/Library.kt").contains("atTheTap: Boolean = false"))
    }

    private fun sourceOf(path: String): String =
        listOf(File("src/main/kotlin"), File("app/src/main/kotlin"))
            .first { it.isDirectory }
            .resolve("ng/tshia/tiggidytaggidy/$path")
            .readText()
}
