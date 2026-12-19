package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The sweep of the undo data (SPEC-undo 7) over the real [MediaStoreFiles] and the test's fake
 * provider: the steps and parts of a song go only when the file is known to be gone (SPEC-write-
 * grants, "R7" and its second review), never on a stamp that is missing for another reason. The
 * fake models the provider's documented trash rule; what the real provider answers needs a phone.
 */
@RunWith(RobolectricTestRunner::class)
class UndoSweepGoneTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-sweep-gone").toFile()
    private val db = QueueDatabase(context, null)
    private lateinit var provider: FakeFileProvider
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val file = File(dir, "a.mp3")
    private val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
    private val copies = SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE }
    private val steps = UndoSteps(db)
    private val rows = SafetyRows(db)
    private val store = UndoStore(parts, steps)
    private val lines = listOf(TimedLine(1_000u, "one"))

    /** The song as a real file whose stamp moves with every change. */
    private val disk =
        object : MediaFiles by ContentFiles(mutableMapOf(uri to file)) {
            override fun stamp(uri: Uri): FileStamp? =
                file
                    .takeIf { it.exists() }
                    ?.let {
                        FileStamp(it.length(), it.readBytes().contentHashCode().toLong(), 1)
                    }
        }

    /** What the sweep sees: the stamp and "gone" from the real query over the fake provider. */
    private val phone: MediaFiles by lazy {
        val real = MediaStoreFiles(context) { known }
        object : MediaFiles by disk {
            override fun stamp(uri: Uri): FileStamp? = real.stamp(uri)

            override fun isGone(uri: Uri): Boolean = real.isGone(uri)
        }
    }
    private lateinit var original: ByteArray

    /** The songs the app knows (the queue, in production). */
    private var known: List<Uri> = emptyList()

    /** [n] other known songs, ids 10 up; the store holds the first [held] of them. */
    private fun knowOthers(n: Int, held: Int = n, volume: String = "external") {
        known = (10 until 10 + n).map { Uri.parse("content://media/$volume/audio/media/$it") }
        provider.idRows = provider.idRows.orEmpty() + (10L until 10L + held)
    }

    @Before
    fun aSongWithAStep() {
        provider = Robolectric.setupContentProvider(FakeFileProvider::class.java, "media")
        original = silentMp3Bytes()
        file.writeBytes(original)
        val library =
            MediaLibrary(
                disk,
                { _, _ -> },
                WriteGuard(
                    copies,
                    rows,
                    ::inspectWithCore,
                    active = ActiveWrites(),
                    undo = UndoStore(parts, steps),
                ),
                settle = {},
            )
        val result = SongResult(song, disk.stamp(uri)!!, syncedLyricsEdit(lines), null, lines)
        assertEquals(
            WriteResult.WRITTEN,
            runBlocking { library.write(listOf(result)) }.results.getValue(uri),
        )
        assertNotNull(steps.newest(uri))
        provider.row = arrayOf(file.length(), 1L, 1L)
    }

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private fun kept() {
        assertNotNull(steps.newest(uri))
        assertTrue(parts.names().isNotEmpty())
    }

    @Test
    fun aSongInTheTrashKeepsItsStepsAndPartsAndIsTakenBackWhenItComesBack() {
        provider.idRows = listOf(1L)
        knowOthers(5)
        provider.trashedIds = setOf(1L)
        store.sweep(phone)
        kept()
        // Restored from the trash: "Take back" still gives the file as it was.
        provider.trashedIds = emptySet()
        store.sweep(phone)
        kept()
        val taker =
            UndoTaker(disk, steps, parts, copies, rows, SongQueue(db), ActiveWrites(), settle = {})
        assertEquals(TakeBackResult.TAKEN_BACK, runBlocking { taker.takeBack(song) }.result)
        assertEquals(original.toList(), file.readBytes().toList())
    }

    @Test
    fun aMediaStoreThatAnswersNoCursorKeepsThem() {
        knowOthers(5)
        provider.noCursor = true
        store.sweep(phone)
        kept()
    }

    @Test
    fun aMediaStoreThatShowsTheAppNothingKeepsThem() {
        knowOthers(8, held = 0)
        provider.row = null
        provider.idRows = emptyList()
        store.sweep(phone)
        kept()
    }

    @Test
    fun aVolumeThatIsNotMountedKeepsThem() {
        val card = Uri.parse("content://media/1234-abcd/audio/media/1")
        val cardSong = Song(card, "Music/", "a.mp3", "audio/mpeg", 1, 1)
        steps.add(card, null, null, null, LrcChange.NONE to null, 1)
        provider.row = null
        provider.idRows = emptyList()
        knowOthers(6, volume = "1234-abcd")
        store.sweep(phone)
        assertNotNull(steps.newest(card))
        assertEquals(card, cardSong.uri)
    }

    @Test
    fun aSongReallyDeletedLosesItsStepsAndPartsWhenFiveOrMoreOtherKnownSongsAreAllHeld() {
        provider.row = null
        provider.idRows = emptyList()
        knowOthers(5)
        store.sweep(phone)
        assertNull(steps.newest(uri))
        assertEquals(emptyList<String>(), parts.names().toList())
    }

    @Test
    fun aStoreThatIsOnlyPartlyFilledKeepsThem() {
        provider.row = null
        provider.idRows = emptyList()
        knowOthers(8, held = 1)
        store.sweep(phone)
        kept()
    }

    @Test
    fun fewerThanFiveOtherKnownSongsKeepThemEvenWhenTheStoreHoldsThemAll() {
        provider.row = null
        provider.idRows = emptyList()
        knowOthers(4)
        store.sweep(phone)
        kept()
    }

    @Test
    fun aSampleQueryThatFailsKeepsThem() {
        provider.row = null
        provider.idRows = emptyList()
        knowOthers(6)
        provider.queryThrowsAt = 3
        store.sweep(phone)
        kept()
    }

    @Test
    fun songsKnownOnAnotherVolumeDoNotMakeAGoneSong() {
        provider.row = null
        provider.idRows = emptyList()
        knowOthers(6, volume = "1234-abcd")
        store.sweep(phone)
        kept()
    }
}
