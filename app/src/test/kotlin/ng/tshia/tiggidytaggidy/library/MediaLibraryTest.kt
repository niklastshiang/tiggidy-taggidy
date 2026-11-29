package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

private class FakeFiles(private val folder: TemporaryFolder) : MediaFiles {
    val stamps = mutableMapOf<Uri, FileStamp?>()
    val requests = mutableListOf<List<Uri>>()
    val opened = mutableListOf<ParcelFileDescriptor>()

    /** Number of failed "rw" tries per URI before one succeeds; null means never. */
    val refusals = mutableMapOf<Uri, Int?>()
    val tries = mutableMapOf<Uri, Int>()

    override fun stamp(uri: Uri): FileStamp? = stamps[uri]

    override fun openRead(uri: Uri): ParcelFileDescriptor =
        open(uri, ParcelFileDescriptor.MODE_READ_ONLY)

    override fun requestWriteAccess(uris: List<Uri>) {
        requests += uris
    }

    override fun openWrite(uri: Uri): ParcelFileDescriptor? {
        val tried = tries.merge(uri, 1, Int::plus)!!
        val refusedTimes = if (uri in refusals) refusals[uri] else 0
        if (refusedTimes == null || tried <= refusedTimes) return null
        return open(uri, ParcelFileDescriptor.MODE_READ_WRITE)
    }

    private fun open(uri: Uri, mode: Int): ParcelFileDescriptor {
        val file = folder.newFile()
        return ParcelFileDescriptor.open(file, mode).also { opened += it }
    }
}

@RunWith(RobolectricTestRunner::class)
class MediaLibraryTest {
    @get:Rule val folder = TemporaryFolder()

    private val files by lazy { FakeFiles(folder) }
    private val pauses = mutableListOf<Long>()
    private val library by lazy { MediaLibrary(files) { pauses += it } }
    private val stamp = FileStamp(100, 200, 300)

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/",
            "t$id.mp3",
            "audio/mpeg",
            1,
            1,
        )

    private fun result(id: Int, at: FileStamp = stamp, edit: (ParcelFileDescriptor) -> Unit = {}) =
        SongResult(song(id), at, edit)

    private fun present(vararg ids: Int) = ids.forEach { files.stamps[song(it).uri] = stamp }

    private fun closed(fd: ParcelFileDescriptor) = runCatching {
        fd.fileDescriptor.valid()
    }
        .getOrDefault(false)
        .not()

    @Test
    fun anEmptyBatchRequestsNothing() = runBlocking {
        assertEquals(WriteOutcome(emptyMap()), library.write(emptyList()))
        assertEquals(emptyList<List<Uri>>(), files.requests)
    }

    @Test
    fun oneRequestCoversTheWholeBatch() = runBlocking {
        present(1, 2, 3)
        library.write(listOf(result(1), result(2), result(3)))
        assertEquals(listOf(listOf(song(1).uri, song(2).uri, song(3).uri)), files.requests)
    }

    @Test
    fun aSongWithUnchangedStampIsEditedAndWritten() = runBlocking {
        present(1)
        var edited: ParcelFileDescriptor? = null
        val outcome = library.write(listOf(result(1) { edited = it }))
        assertEquals(mapOf(song(1).uri to WriteResult.WRITTEN), outcome.results)
        assertSame(files.opened.single(), edited)
        assertTrue(closed(files.opened.single()))
        assertEquals(emptyList<Long>(), pauses)
    }

    @Test
    fun aChangedStampIsNotEditedAndTheDescriptorIsClosed() = runBlocking {
        val variants =
            listOf(
                stamp.copy(size = 1),
                stamp.copy(dateModified = 1),
                stamp.copy(generationModified = 1),
            )
        for ((i, now) in variants.withIndex()) {
            files.stamps[song(i).uri] = now
        }
        var edits = 0
        val outcome = library.write(variants.indices.map { result(it) { edits++ } })
        assertEquals(
            variants.indices.associate { song(it).uri to WriteResult.CHANGED },
            outcome.results,
        )
        assertEquals(0, edits)
        assertTrue(files.opened.all(::closed))
    }

    @Test
    fun aGoneSongIsReportedGoneAndItsDescriptorClosed() = runBlocking {
        files.stamps[song(1).uri] = null
        var edits = 0
        val outcome = library.write(listOf(result(1) { edits++ }))
        assertEquals(mapOf(song(1).uri to WriteResult.GONE), outcome.results)
        assertEquals(0, edits)
        assertTrue(closed(files.opened.single()))
    }

    @Test
    fun refusedWhenNeverOpenedAfterTenTriesAndNinePauses() = runBlocking {
        present(1)
        files.refusals[song(1).uri] = null
        var edits = 0
        val outcome = library.write(listOf(result(1) { edits++ }))
        assertEquals(mapOf(song(1).uri to WriteResult.REFUSED), outcome.results)
        assertEquals(10, files.tries[song(1).uri])
        assertEquals(List(9) { 1000L }, pauses)
        assertEquals(0, edits)
    }

    @Test
    fun theDefaultPauseReallyWaitsOneSecond() = runBlocking {
        present(1)
        files.refusals[song(1).uri] = 1
        val start = System.nanoTime()
        val outcome = MediaLibrary(files).write(listOf(result(1)))
        assertEquals(mapOf(song(1).uri to WriteResult.WRITTEN), outcome.results)
        assertTrue(System.nanoTime() - start >= 900_000_000L)
    }

    @Test
    fun opensOnTheThirdTry() = runBlocking {
        present(1)
        files.refusals[song(1).uri] = 2
        val outcome = library.write(listOf(result(1)))
        assertEquals(mapOf(song(1).uri to WriteResult.WRITTEN), outcome.results)
        assertEquals(3, files.tries[song(1).uri])
        assertEquals(listOf(1000L, 1000L), pauses)
    }

    @Test
    fun aFailingEditIsLoggedAndTheBatchGoesOn() = runBlocking {
        present(1, 2)
        var second = false
        val outcome =
            library.write(
                listOf(
                    result(1) { throw java.io.IOException("disk") },
                    result(2) { second = true },
                ),
            )
        assertEquals(
            mapOf(song(1).uri to WriteResult.FAILED, song(2).uri to WriteResult.WRITTEN),
            outcome.results,
        )
        assertTrue(second)
        assertTrue(files.opened.all(::closed))
        val log = ShadowLog.getLogsForTag("TiggidyLibrary").single()
        assertEquals(Log.WARN, log.type)
        assertTrue(log.msg, log.msg.contains(song(1).uri.toString()))
        assertTrue(log.msg, log.msg.contains("disk"))
    }

    @Test
    fun cancellationInAnEditPropagatesAndClosesTheDescriptor() {
        present(1)
        assertThrows(CancellationException::class.java) {
            runBlocking { library.write(listOf(result(1) { throw CancellationException("stop") })) }
        }
        assertTrue(closed(files.opened.single()))
    }

    @Test
    fun openForReadingReturnsTheStampAndADescriptor() {
        present(1)
        val opened = library.openForReading(song(1))
        assertEquals(song(1), opened.song)
        assertEquals(stamp, opened.stamp)
        assertFalse(closed(opened.descriptor))
        opened.close()
        assertTrue(closed(opened.descriptor))
    }

    @Test
    fun openForReadingFailsForAGoneSong() {
        files.stamps[song(1).uri] = null
        assertThrows(IllegalStateException::class.java) { library.openForReading(song(1)) }
        assertEquals(emptyList<ParcelFileDescriptor>(), files.opened)
    }

    @Test
    fun rewriteFirstByteKeepsTheContent() {
        val file = folder.newFile().apply { writeBytes(byteArrayOf(5, 6, 7)) }
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE)
            .use(::rewriteFirstByte)
        assertEquals(listOf<Byte>(5, 6, 7), file.readBytes().toList())
    }

    @Test
    fun rewriteFirstByteOnAnEmptyFileWritesNothing() {
        val file: File = folder.newFile()
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE)
            .use(::rewriteFirstByte)
        assertEquals(0L, file.length())
    }
}
