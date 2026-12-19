package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.Random
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TimedLine
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/**
 * R7 of the review of 2026-12-19 (SPEC-write-grants, "R7: the repair keeps its copy when the file
 * is not known to be gone"): the repair at start over the real [MediaStoreFiles] and the test's
 * fake of the media provider, which leaves trashed rows out of a default query as the provider's
 * documentation says. What it shows: which answers of the stamp's query delete the copy and which
 * do not. What it cannot show: what the real provider answers for a trashed, a pending or an
 * unmounted row; that only a phone shows.
 */
@RunWith(RobolectricTestRunner::class)
class RepairOfATrashedSongTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "repair-trash-${System.nanoTime()}.db"
    private val dbs = mutableListOf<QueueDatabase>()
    private lateinit var provider: FakeFileProvider
    private lateinit var safety: File
    private lateinit var song: File
    private lateinit var original: ByteArray
    private lateinit var disk: ContentFiles
    private val uri = Uri.parse("content://media/external/audio/media/1")

    /** The songs the app knows (the queue, in production). */
    private var known: List<Uri> = emptyList()

    /** [n] other known songs, ids 10 up; the store holds the first [held] of them. */
    private fun knowOthers(n: Int, held: Int = n) {
        known = (10 until 10 + n).map { Uri.parse("content://media/external/audio/media/$it") }
        provider.idRows = provider.idRows.orEmpty() + (10L until 10L + held)
    }

    @Before
    fun setUp() {
        provider = Robolectric.setupContentProvider(FakeFileProvider::class.java, "media")
        safety = File(folder.root, "safety")
        song = folder.newFile("a.mp3")
        original = ByteArray(300_000).also { Random(7).nextBytes(it) }
        song.writeBytes(original)
        disk = ContentFiles(mutableMapOf(uri to song))
    }

    @After
    fun tearDown() {
        dbs.forEach { it.close() }
        context.deleteDatabase(dbName)
    }

    private fun guard(): WriteGuard {
        val db = QueueDatabase(context, dbName).also { dbs += it }
        return WriteGuard(
            SafetyCopies(safety) { Long.MAX_VALUE },
            SafetyRows(db),
            ::byBytes,
            StorageShort(
                context.getSharedPreferences("repair-trash-$dbName", Context.MODE_PRIVATE),
            ),
            ActiveWrites(),
        )
    }

    /** The bytes of the song, on the disk of the test; stamp and "gone" from the real query. */
    private val phone: MediaFiles by lazy {
        val real = MediaStoreFiles(context) { known }
        object : MediaFiles by disk {
            override fun stamp(uri: Uri): FileStamp? = real.stamp(uri)

            override fun isGone(uri: Uri): Boolean = real.isGone(uri)
        }
    }

    private fun byBytes(descriptor: ParcelFileDescriptor): SongDetails {
        val bytes =
            java.io.FileInputStream(descriptor.fileDescriptor).channel.let { channel ->
                val buffer = java.nio.ByteBuffer.allocate(channel.size().toInt())
                channel.read(buffer, 0)
                buffer.array()
            }
        if (bytes.isEmpty() || bytes[0] == 9.toByte()) throw TagsException.Unreadable("damaged")
        return fixedDetails
    }

    /** A write that was killed in the edit: the file is damaged, row and copy are left. */
    private fun killedInTheEdit() {
        val before = rows().size
        val library = MediaLibrary(disk, { _, _ -> }, guard(), settle = {})
        val result =
            SongResult(
                Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1),
                FileStamp(original.size.toLong(), 1, 1),
                { descriptor ->
                    java.io.FileOutputStream(descriptor.fileDescriptor).channel.apply {
                        position(0)
                        write(java.nio.ByteBuffer.wrap(ByteArray(10) { 9 }))
                    }
                    throw Error("killed")
                },
                null,
                null as List<TimedLine>?,
            )
        val _ = runCatching { runBlocking { library.write(listOf(result)) } }
        assertEquals(before + 1, rows().size)
        assertEquals(before + 1, copies().size)
    }

    private fun rows() = SafetyRows(QueueDatabase(context, dbName).also { dbs += it }).writing()

    private fun copies() = SafetyCopies(safety) { Long.MAX_VALUE }.names()

    private fun repair() = runBlocking { guard().restoreInterrupted(phone) }

    @Test
    fun aSongMovedToTheTrashKeepsItsRowAndItsCopyAndIsRepairedWhenItComesBack() {
        killedInTheEdit()
        // The song is in the trash: a default query finds no row, the media store holds it.
        provider.idRows = listOf(1L)
        knowOthers(5)
        provider.trashedIds = setOf(1L)
        provider.row = arrayOf(original.size.toLong(), 1L, 1L)
        repair()
        assertEquals(1, rows().size)
        assertEquals(1, copies().size)
        // Restored from the trash: the next settling puts the copy back.
        provider.trashedIds = emptySet()
        repair()
        assertEquals(emptyList<SafetyRow>(), rows())
        assertEquals(emptyList<String>(), copies())
        assertArrayEquals(original, song.readBytes())
    }

    @Test
    fun aRowThatIsReallyDeletedTakesItsRowAndItsCopyWithIt() {
        killedInTheEdit()
        // The store holds five other songs the app knows, all of them, and none of this one.
        provider.idRows = emptyList()
        knowOthers(5)
        repair()
        assertEquals(emptyList<SafetyRow>(), rows())
        assertEquals(emptyList<String>(), copies())
    }

    @Test
    fun aMediaStoreThatAnswersNothingKeepsRowAndCopy() {
        killedInTheEdit()
        knowOthers(5)
        provider.noCursor = true
        repair()
        assertEquals(1, rows().size)
        assertEquals(1, copies().size)
    }

    @Test
    fun aQueryThatFailsDeletesNothing() {
        killedInTheEdit()
        provider.idRows = emptyList()
        knowOthers(5)
        provider.queryThrows = IllegalStateException("the provider died")
        val _ = runCatching { repair() }
        assertEquals(1, rows().size)
        assertEquals(1, copies().size)
    }

    @Test
    fun aRowOfAVolumeThatIsNotMountedKeepsRowAndCopy() {
        val card = Uri.parse("content://media/1234-abcd/audio/media/1")
        disk = ContentFiles(mutableMapOf(card to song))
        val library = MediaLibrary(disk, { _, _ -> }, guard(), settle = {})
        val _ = runCatching {
            runBlocking {
                library.write(
                    listOf(
                        SongResult(
                            Song(card, "Music/", "a.mp3", "audio/mpeg", 1, 1),
                            FileStamp(original.size.toLong(), 1, 1),
                            { throw Error("killed") },
                            null,
                            null as List<TimedLine>?,
                        ),
                    ),
                )
            }
        }
        assertEquals(1, rows().size)
        addPrimaryVolume(context)
        // The provider answers with no row for the card, as an unmounted volume may.
        provider.idRows = emptyList()
        repair()
        assertEquals(1, rows().size)
        assertEquals(1, copies().size)
    }

    @Test
    fun anEmptyMediaStoreWithKnownSongsKeepsRowAndCopy() {
        killedInTheEdit()
        // A cursor and no rows at all: a media store that shows the app nothing.
        provider.idRows = emptyList()
        knowOthers(8, held = 0)
        repair()
        assertEquals(1, rows().size)
        assertEquals(1, copies().size)
    }

    @Test
    fun aStoreThatIsOnlyPartlyFilledKeepsRowAndCopyAndTheFileIsRepairedWhenItIsComplete() {
        killedInTheEdit()
        // One of eight known songs is shown, this one not yet: the file is there, damaged.
        provider.idRows = emptyList()
        knowOthers(8, held = 1)
        repair()
        assertEquals(1, rows().size)
        assertEquals(1, copies().size)
        // The scan is done: the row of the song is there, and the copy goes back.
        provider.idRows = listOf(1L) + (10L..17L)
        provider.row = arrayOf(original.size.toLong(), 1L, 1L)
        repair()
        assertEquals(emptyList<SafetyRow>(), rows())
        assertArrayEquals(original, song.readBytes())
    }

    @Test
    fun fewerThanFiveOtherKnownSongsKeepRowAndCopyEvenWhenTheStoreHoldsThemAll() {
        killedInTheEdit()
        provider.idRows = emptyList()
        knowOthers(4)
        repair()
        assertEquals(1, rows().size)
        assertEquals(1, copies().size)
    }

    @Test
    fun theDescriptorIsClosedWhenTheStampReadAfterTheOpenThrows() {
        killedInTheEdit()
        var opened: ParcelFileDescriptor? = null
        var stamps = 0
        val files =
            object : MediaFiles by disk {
                override fun stamp(uri: Uri): FileStamp? =
                    if (++stamps == 2) throw IllegalStateException("the index died")
                    else FileStamp(original.size.toLong(), 1, 1)

                override fun openWrite(uri: Uri): ParcelFileDescriptor? =
                    disk.openWrite(uri).also { opened = it }
            }
        runBlocking { guard().restoreInterrupted(files) }
        // The throw ended the row, which stays; the descriptor is not left to the collector.
        assertEquals(1, rows().size)
        assertEquals(false, opened!!.fileDescriptor.valid())
    }

    @Test
    fun aRowWhoseQueryThrowsDoesNotStopTheRepairOfTheRowsAfterIt() {
        val card = Uri.parse("content://media/1234-abcd/audio/media/2")
        val cardFile = folder.newFile("b.mp3").also { it.writeBytes(original) }
        disk = ContentFiles(mutableMapOf(card to cardFile, uri to song))
        val library = MediaLibrary(disk, { _, _ -> }, guard(), settle = {})
        // The first row is the card's, the second the damaged file on the primary volume.
        val _ = runCatching {
            runBlocking {
                library.write(
                    listOf(
                        SongResult(
                            Song(card, "Music/", "b.mp3", "audio/mpeg", 1, 1),
                            FileStamp(original.size.toLong(), 1, 1),
                            { throw Error("killed") },
                            null,
                            null as List<TimedLine>?,
                        ),
                    ),
                )
            }
        }
        assertEquals(1, rows().size)
        killedInTheEdit()
        assertEquals(2, rows().size)
        provider.throwsForVolume = "1234-abcd"
        provider.idRows = listOf(1L, 2L)
        provider.row = arrayOf(original.size.toLong(), 1L, 1L)
        repair()
        // The damaged file was put back, the row that threw is kept untouched.
        assertArrayEquals(original, song.readBytes())
        assertEquals(listOf(card), rows().map { it.uri })
        assertEquals(1, copies().size)
    }

    @Test
    fun aCancellationInTheRepairStillEndsTheLoop() {
        killedInTheEdit()
        val cancelling =
            object : MediaFiles by disk {
                override fun stamp(uri: Uri): FileStamp? =
                    throw kotlinx.coroutines.CancellationException("cancelled")
            }
        var ended = false
        try {
            runBlocking { guard().restoreInterrupted(cancelling) }
        } catch (_: kotlinx.coroutines.CancellationException) {
            ended = true
        }
        assertEquals(true, ended)
        assertEquals(1, rows().size)
        assertEquals(1, copies().size)
    }
}
