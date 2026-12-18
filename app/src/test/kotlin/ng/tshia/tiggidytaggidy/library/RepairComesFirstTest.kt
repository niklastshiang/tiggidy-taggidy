package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.pipeline.gated
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A song whose repair waits for a write grant (an open `writing` row, a damaged file, the copy of
 * the file before) is not written over by anyone (SPEC-suggestions, "Release 7, the repair at
 * start"; SPEC-write-grants 4): every write of the app ends in `MediaLibrary.write`, and that
 * settles the song's unfinished write first, with the grant its caller took, or ends without
 * touching anything. The safety copy is never replaced by a copy of the damaged file.
 */
@RunWith(RobolectricTestRunner::class)
class RepairComesFirstTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "repair-first-${System.nanoTime()}.db"
    private val db = QueueDatabase(context, name)
    private val queue = SongQueue(db)
    private val dir = Files.createTempDirectory("tiggidy-repair-first").toFile()
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val file = File(dir, "a.mp3")
    private val original = silentMp3Bytes()
    private val lines = listOf(TimedLine(1_000u, "one"))
    private val copies = SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE }
    private val rows = SafetyRows(db)
    private val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
    private var clock = 1_000L

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        dir.deleteRecursively()
    }

    /** The song as a real file; the system's grant is [has], a request gives it. */
    private inner class Phone(var has: Boolean) :
        MediaFiles by ContentFiles(mutableMapOf(uri to file)) {
        private val inner = ContentFiles(mutableMapOf(uri to file))
        val requests = mutableListOf<List<Uri>>()

        /** The system gives nothing on a request (refused, or the dialog was cancelled). */
        var refuses = false

        /** The file opens for writing although no grant is held (the media provider allows it). */
        var opensAnyway = false

        override fun stamp(uri: Uri): FileStamp? =
            file
                .takeIf { it.exists() }
                ?.let { FileStamp(it.length(), it.readBytes().contentHashCode().toLong(), 1) }

        override fun requestWriteAccess(uris: List<Uri>) {
            requests += uris
            if (!refuses) has = true
        }

        override fun hasWriteGrant(uris: List<Uri>): Set<Uri> =
            if (has) uris.toSet() else emptySet()

        override fun openWrite(uri: Uri): ParcelFileDescriptor? =
            if (has || opensAnyway) inner.openWrite(uri) else null
    }

    private fun guard() =
        WriteGuard(
            copies,
            rows,
            ::inspectWithCore,
            active = ActiveWrites(),
            undo = UndoStore(parts, UndoSteps(db) { clock }),
            settled = { row, stamp -> queue.keep(row.uri, stamp) },
        )

    private fun library(phone: Phone, visible: Boolean) =
        MediaLibrary(phone, queue, guard(), settle = {}, grants = GrantTaker(phone, { visible }) {})

    private fun result(phone: Phone) =
        SongResult(song, phone.stamp(uri)!!, syncedLyricsEdit(lines), null, lines)

    /** A write that dies in the middle: the file is damaged, its row and its copy are left. */
    private fun killedWrite(phone: Phone) {
        file.writeBytes(original)
        val died = runCatching {
            runBlocking {
                MediaLibrary(phone, queue, guard(), settle = {})
                    .write(
                        listOf(
                            SongResult(
                                song,
                                phone.stamp(uri)!!,
                                { d ->
                                    FileOutputStream(d.fileDescriptor).channel.apply {
                                        position(0)
                                        write(ByteBuffer.wrap(ByteArray(64) { 9 }))
                                    }
                                    throw Error("killed")
                                },
                                null,
                                lines,
                            ),
                        ),
                    )
            }
        }
        assertTrue(died.exceptionOrNull() is Error)
        assertEquals(1, rows.writing().size)
        assertFalse(file.readBytes().contentEquals(original))
    }

    private fun copyOfTheFileBefore(): ByteArray =
        copies.file(rows.writing().single().copy).readBytes()

    @Test
    fun aWriteWithTheGrantTakenAtTheTapRepairsTheSongFirstAndDoesNotWriteOverTheDamage() =
        runBlocking {
            val phone = Phone(has = true)
            killedWrite(phone)
            // The grant of the song is gone (a restart of the phone, say): the repair waits.
            phone.has = false
            val got = library(phone, visible = true).write(listOf(result(phone)))
            // The tap took the grant, the repair put the file back, and the edit that was
            // meant for the damaged file is not made: the song changed meanwhile.
            assertEquals(listOf(listOf(uri)), phone.requests)
            assertEquals(WriteResult.CHANGED, got.results.getValue(uri))
            assertArrayEquals(original, file.readBytes())
            assertEquals(emptyList<SafetyRow>(), rows.writing())
        }

    @Test
    fun aWriteWithoutAGrantAndWithoutAWindowTouchesNothingAndKeepsTheRowAndTheCopy() = runBlocking {
        val phone = Phone(has = true)
        killedWrite(phone)
        val damaged = file.readBytes()
        val before = copyOfTheFileBefore()
        val row = rows.writing().single()
        phone.has = false
        val got = library(phone, visible = false).write(listOf(result(phone)))
        assertEquals(WriteResult.REFUSED, got.results.getValue(uri))
        assertEquals(emptyList<List<Uri>>(), phone.requests)
        assertArrayEquals(damaged, file.readBytes())
        assertEquals(listOf(row), rows.writing())
        // The safety copy is still the file before, not a copy of the damaged file.
        assertArrayEquals(original, before)
        assertArrayEquals(original, copyOfTheFileBefore())
        assertEquals(listOf(row.copy), copies.names().toList())
    }

    @Test
    fun aRepairThatCannotRunBecauseTheGrantIsRefusedEndsTheWriteAsRefusedAndTouchesNothing() =
        runBlocking {
            val phone = Phone(has = true)
            killedWrite(phone)
            val damaged = file.readBytes()
            phone.has = false
            phone.refuses = true
            val got = library(phone, visible = true).write(listOf(result(phone)))
            assertEquals(WriteResult.REFUSED, got.results.getValue(uri))
            assertArrayEquals(damaged, file.readBytes())
            assertEquals(1, rows.writing().size)
            assertArrayEquals(original, copyOfTheFileBefore())
        }

    @Test
    fun aRepairThatCannotRunStopsTheWriteEvenWhereTheFileWouldOpenForWriting() = runBlocking {
        val phone = Phone(has = true)
        killedWrite(phone)
        val damaged = file.readBytes()
        phone.has = false
        phone.opensAnyway = true
        val got = library(phone, visible = false).write(listOf(result(phone)))
        // Only the refusal of the unsettled row stops it: the open would have worked, and the
        // damaged file would have become the safety copy.
        assertEquals(WriteResult.REFUSED, got.results.getValue(uri))
        assertArrayEquals(damaged, file.readBytes())
        assertEquals(1, rows.writing().size)
        assertArrayEquals(original, copyOfTheFileBefore())
        assertEquals(1, copies.names().toList().size)
    }

    @Test
    fun anOpenRowWhoseFileIsWholeIsEndedWithoutAGrantAndTheWriteGoesOn() = runBlocking {
        val phone = Phone(has = true)
        killedWrite(phone)
        // The file is whole again (as before the write), only the row and the copy are left.
        file.writeBytes(original)
        val got = library(phone, visible = false).write(listOf(result(phone)))
        assertEquals(WriteResult.WRITTEN, got.results.getValue(uri))
        assertEquals(emptyList<SafetyRow>(), rows.writing())
    }

    @Test
    fun anOpenRowOfAnotherSongIsNotSettledByAWriteOfThisOne() = runBlocking {
        val phone = Phone(has = true)
        killedWrite(phone)
        // A second song with no row writes as usual; the first one's row is not its business.
        val other = File(dir, "b.mp3").apply { writeBytes(original) }
        val otherUri = Uri.parse("content://media/external/audio/media/2")
        val otherSong = Song(otherUri, "Music/", "b.mp3", "audio/mpeg", 1, 1)
        val files =
            object : MediaFiles by phone {
                private val inner = ContentFiles(mutableMapOf(otherUri to other))

                override fun stamp(uri: Uri): FileStamp? =
                    if (uri == otherUri) FileStamp(other.length(), 1, 1) else phone.stamp(uri)

                override fun openWrite(uri: Uri) = inner.openWrite(uri)

                override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = uris.toSet()
            }
        val damaged = file.readBytes()
        val got =
            MediaLibrary(
                    files,
                    queue,
                    guard(),
                    settle = {},
                    grants = GrantTaker(files, { true }) {},
                )
                .write(
                    listOf(
                        SongResult(
                            otherSong,
                            files.stamp(otherUri)!!,
                            syncedLyricsEdit(lines),
                            null,
                            lines,
                        ),
                    ),
                )
        assertEquals(WriteResult.WRITTEN, got.results.getValue(otherUri))
        assertArrayEquals(damaged, file.readBytes())
        assertEquals(1, rows.writing().size)
    }

    @Test
    fun theJobsGateAndTheLoopsGateSayNoToASongWhoseRepairWaitsInTheAutomaticMode() {
        val phone = Phone(has = true)
        killedWrite(phone)
        phone.has = false
        val gate =
            gated(
                library(phone, visible = false),
                { WriteMode.AUTOMATIC },
                grants = { song -> song.uri in phone.hasWriteGrant(listOf(song.uri)) },
            )
        // The job's look-up and the alignment loop ask this before they do anything with a song.
        assertFalse(gate.canWrite(song))
        assertEquals(emptyList<List<Uri>>(), phone.requests)
        assertEquals(1, rows.writing().size)
    }
}
