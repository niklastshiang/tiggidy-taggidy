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
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The table of SPEC-write-grants ("As built in the third slice", 2 and 3; CLAUDE.md, "Memories"):
 * what a write at the owner's tap comes to for every state a song can be in before it, in one
 * place: the song's open `writing` row (none, file whole, file damaged), the grant it holds, the
 * window the tap has, what the system answers a request. One real file, the real guard, the real
 * taker, the real queue; the single accept, "Accept all" and the owner's change all end in the same
 * `MediaLibrary.write`. Read per row: the result, the requests sent, the file, the row and the
 * safety copy.
 */
@RunWith(RobolectricTestRunner::class)
class WriteGrantPathsTableTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private enum class Before {
        NO_ROW,
        ROW_FILE_WHOLE,
        ROW_FILE_DAMAGED,
    }

    private class Row(
        val name: String,
        val before: Before,
        val grantHeld: Boolean,
        val window: Boolean,
        val refuses: Boolean = false,
        val opensAnyway: Boolean = false,
        val result: WriteResult,
        val requests: Int,
        /**
         * The file ends as the original; else as the damage the dead write left (or as written).
         */
        val fileBack: Boolean,
        val rowsLeft: Int,
        val written: Boolean = false,
    )

    private val table =
        listOf(
            Row(
                "no row, grant held",
                Before.NO_ROW,
                true,
                true,
                result = WriteResult.WRITTEN,
                requests = 0,
                fileBack = false,
                rowsLeft = 0,
                written = true,
            ),
            Row(
                "no row, grant gone, the tap takes it",
                Before.NO_ROW,
                false,
                true,
                result = WriteResult.WRITTEN,
                requests = 1,
                fileBack = false,
                rowsLeft = 0,
                written = true,
            ),
            Row(
                "no row, grant gone, no window",
                Before.NO_ROW,
                false,
                false,
                result = WriteResult.REFUSED,
                requests = 0,
                fileBack = true,
                rowsLeft = 0,
            ),
            Row(
                "row, file whole, no grant, no window: the row ends, the write is refused",
                Before.ROW_FILE_WHOLE,
                false,
                false,
                result = WriteResult.REFUSED,
                requests = 0,
                fileBack = true,
                rowsLeft = 0,
            ),
            Row(
                "row, file whole, grant held, no window: the row ends, the write goes on",
                Before.ROW_FILE_WHOLE,
                true,
                false,
                result = WriteResult.WRITTEN,
                requests = 0,
                fileBack = false,
                rowsLeft = 0,
                written = true,
            ),
            Row(
                "row, file damaged, grant held",
                Before.ROW_FILE_DAMAGED,
                true,
                true,
                result = WriteResult.CHANGED,
                requests = 0,
                fileBack = true,
                rowsLeft = 0,
            ),
            Row(
                "row, file damaged, the tap takes the grant",
                Before.ROW_FILE_DAMAGED,
                false,
                true,
                result = WriteResult.CHANGED,
                requests = 1,
                fileBack = true,
                rowsLeft = 0,
            ),
            Row(
                "row, file damaged, no window",
                Before.ROW_FILE_DAMAGED,
                false,
                false,
                result = WriteResult.REFUSED,
                requests = 0,
                fileBack = false,
                rowsLeft = 1,
            ),
            Row(
                "row, file damaged, the system refuses",
                Before.ROW_FILE_DAMAGED,
                false,
                true,
                refuses = true,
                result = WriteResult.REFUSED,
                requests = 1,
                fileBack = false,
                rowsLeft = 1,
            ),
            Row(
                "row, file damaged, the file would open anyway, no window",
                Before.ROW_FILE_DAMAGED,
                false,
                false,
                opensAnyway = true,
                result = WriteResult.REFUSED,
                requests = 0,
                fileBack = false,
                rowsLeft = 1,
            ),
        )

    @Test
    fun everyStateOfASongBeforeAWriteAtTheTapEndsAsTheTableSays() {
        for (row in table) {
            val name = "wg-table-${System.nanoTime()}.db"
            val db = QueueDatabase(context, name)
            val dir = Files.createTempDirectory("tiggidy-wg-table").toFile()
            try {
                check(row, db, dir)
            } finally {
                db.close()
                context.deleteDatabase(name)
                dir.deleteRecursively()
            }
        }
    }

    private fun check(row: Row, db: QueueDatabase, dir: File) {
        val uri = Uri.parse("content://media/external/audio/media/1")
        val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
        val file = File(dir, "a.mp3")
        val original = silentMp3Bytes()
        val lines = listOf(TimedLine(1_000u, "one"))
        val queue = SongQueue(db)
        val copies = SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE }
        val rows = SafetyRows(db)
        val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
        val label = row.name
        file.writeBytes(original)

        class Phone : MediaFiles by ContentFiles(mutableMapOf(uri to file)) {
            private val inner = ContentFiles(mutableMapOf(uri to file))
            var has = true
            var refuses = false
            var opensAnyway = false
            val requests = mutableListOf<List<Uri>>()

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
        val phone = Phone()

        fun guard() =
            WriteGuard(
                copies,
                rows,
                ::inspectWithCore,
                active = ActiveWrites(),
                undo = UndoStore(parts, UndoSteps(db) { 1_000L }),
                settled = { r, stamp -> queue.keep(r.uri, stamp) },
            )

        if (row.before != Before.NO_ROW) {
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
            assertTrue(label, died.exceptionOrNull() is Error)
            assertEquals(label, 1, rows.writing().size)
            if (row.before == Before.ROW_FILE_WHOLE) file.writeBytes(original)
        }
        val damaged = file.readBytes()
        phone.has = row.grantHeld
        phone.refuses = row.refuses
        phone.opensAnyway = row.opensAnyway
        val library =
            MediaLibrary(
                phone,
                queue,
                guard(),
                settle = {},
                grants = GrantTaker(phone, { row.window }) {},
            )
        val got = runBlocking {
            library.write(
                listOf(SongResult(song, phone.stamp(uri)!!, syncedLyricsEdit(lines), null, lines)),
            )
        }
        assertEquals(label, row.result, got.results.getValue(uri))
        assertEquals("$label: requests", row.requests, phone.requests.size)
        if (row.fileBack) assertArrayEquals("$label: the file", original, file.readBytes())
        if (!row.fileBack && !row.written)
            assertArrayEquals("$label: the file", damaged, file.readBytes())
        if (row.written) assertTrue("$label: written", !file.readBytes().contentEquals(original))
        assertEquals("$label: open rows", row.rowsLeft, rows.writing().size)
        // The safety copy of a row that stays is the file before, never the damaged file.
        rows.writing().forEach { open ->
            assertArrayEquals("$label: the copy", original, copies.file(open.copy).readBytes())
        }
    }
}
