package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.ContentFiles
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyCopies
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.UndoParts
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.UndoStore
import ng.tshia.tiggidytaggidy.library.UndoTaker
import ng.tshia.tiggidytaggidy.library.WriteGuard
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.inspectWithCore
import ng.tshia.tiggidytaggidy.library.songEdit
import ng.tshia.tiggidytaggidy.library.syncedLyricsEdit
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardState
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The card for what the app really wrote (SPEC-changes-shown 3, 5, 11; CLAUDE.md "Test inputs"):
 * the writes are the real library's over a real MP3, the record is the one it keeps, the card is
 * read by the real taker and drawn. Showing it writes nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class UndoCardRealWriteTest {
    @get:Rule val compose = createComposeRule()

    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-card-real").toFile()
    private val db = QueueDatabase(context, null)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val song = Song(uri, "Music/", "a.audio", "audio/mpeg", 1, 1)
    private val file = File(dir, "a.audio")
    private val steps = UndoSteps(db)
    private val rows = SafetyRows(db)
    private val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
    private val copies = SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE }

    private val disk =
        object : MediaFiles by ContentFiles(mutableMapOf(uri to file)) {
            override fun stamp(uri: Uri): FileStamp? =
                file
                    .takeIf { it.exists() }
                    ?.let { FileStamp(it.length(), it.readBytes().contentHashCode().toLong(), 1) }
        }

    private val taker =
        UndoTaker(disk, steps, parts, copies, rows, SongQueue(db), ActiveWrites(), {}, {})

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private fun inspect(descriptor: ParcelFileDescriptor): SongDetails = inspectWithCore(descriptor)

    private fun write(result: SongResult): WriteResult = runBlocking {
        MediaLibrary(
                disk,
                SongQueue(db),
                WriteGuard(
                    copies,
                    rows,
                    ::inspect,
                    active = ActiveWrites(),
                    undo = UndoStore(parts, steps),
                ),
                settle = {},
            )
            .write(listOf(result))
            .results
            .getValue(uri)
    }

    private fun jpeg(side: Int, color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        return ByteArrayOutputStream()
            .also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            .toByteArray()
    }

    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_000u, "two"))

    private fun everything(): Map<String, List<List<String?>>> =
        db.readableDatabase
            .rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata'",
                null,
            )
            .use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
            .associateWith { table ->
                db.readableDatabase.rawQuery("SELECT * FROM $table ORDER BY 1", null).use { c ->
                    generateSequence { if (c.moveToNext()) c else null }
                        .map { row -> (0 until c.columnCount).map { row.getString(it) } }
                        .toList()
                }
            }

    private fun wrote(
        edit: (ParcelFileDescriptor) -> Unit,
        lyrics: List<TimedLine>? = null,
        cover: ByteArray? = null,
        names: NewNames? = null,
    ) {
        val result =
            SongResult(song, disk.stamp(uri)!!, edit, lyrics = lyrics, cover = cover, names = names)
        assertEquals(WriteResult.WRITTEN, write(result))
    }

    @Test
    fun whatTheAppReallyWroteIsOnTheCardAsBeforeAndAfter() {
        file.writeBytes(silentMp3Bytes())
        val red = jpeg(300, Color.RED)
        val names = NewNames("Real title", "Real artist")
        wrote(songEdit(null, null, red, names = names), cover = red, names = names)
        wrote(syncedLyricsEdit(lines), lyrics = lines)
        val before = everything()
        val card = UndoCardState.of(taker.cardOf(uri)!!)
        // The newest step only: its lyrics, not the names and the cover of the step before.
        assertEquals(
            listOf(ng.tshia.tiggidytaggidy.library.ChangeItem.LYRICS),
            (card.body as CardBody.Items).items.map { it.item },
        )
        assertEquals(1, card.earlier!!.count)
        compose.setContent { TiggidyTheme { UndoCard(card.writtenAt, card, null, null) {} } }
        compose.onNodeWithText("Before: none").assertExists()
        compose.onNodeWithText("After: 2 lines, 2 timed").assertExists()
        compose.onAllNodesWithText("earlier change", substring = true).assertCountEquals(1)
        compose.onAllNodesWithText("Real title", substring = true).assertCountEquals(0)
        // Reading and drawing the card changed no row of any table.
        assertEquals(before, everything())
    }

    @Test
    fun theCoverOfARealWriteShowsItsTwoPicturesWithTheirSizes() {
        file.writeBytes(silentMp3Bytes())
        val red = jpeg(300, Color.RED)
        wrote(songEdit(null, null, red), cover = red)
        val green = jpeg(200, Color.GREEN)
        wrote(songEdit(null, null, green), cover = green)
        val card = UndoCardState.of(taker.cardOf(uri)!!)
        compose.setContent { TiggidyTheme { UndoCard(card.writtenAt, card, null, null) {} } }
        compose
            .onNodeWithContentDescription("Cover before, 300\u00A0×\u00A0300\u00A0px")
            .assertExists()
        compose
            .onNodeWithContentDescription("Cover after, 200\u00A0×\u00A0200\u00A0px")
            .assertExists()
        assertTrue(
            compose
                .onAllNodesWithText("300\u00A0×\u00A0300\u00A0px")
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
    }
}
