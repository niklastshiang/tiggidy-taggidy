package ng.tshia.tiggidytaggidy.library

import android.app.Application
import android.app.PendingIntent
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

/** Answers stamp queries, file opens and write requests the way the media provider does. */
class FakeFileProvider : ContentProvider() {
    var file: File? = null
    var row: Array<Any?>? = null
    var noCursor = false
    var refuseOpen = false
    var openReturnsNull = false
    var pendingIntent: PendingIntent? = null
    var lastMode: String? = null
    var projection: Array<String>? = null
    var calls = mutableListOf<String>()
    var requested: List<Uri> = emptyList()

    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? {
        this.projection = projection
        if (noCursor) return null
        val cursor = MatrixCursor(projection!!)
        row?.let { cursor.addRow(it) }
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        lastMode = mode
        if (refuseOpen) throw SecurityException("no grant")
        if (openReturnsNull) return null
        return ParcelFileDescriptor.open(file!!, ParcelFileDescriptor.parseMode(mode))
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        calls += method
        val clip = extras?.getParcelable("clip_data", ClipData::class.java)
        requested = clip?.let { c -> (0 until c.itemCount).map { c.getItemAt(it).uri } }.orEmpty()
        return Bundle().apply { putParcelable("result", pendingIntent) }
    }

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?,
    ) = 0
}

@RunWith(RobolectricTestRunner::class)
class MediaStoreFilesTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var provider: FakeFileProvider
    private lateinit var files: MediaStoreFiles
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val uri = Uri.parse("content://media/external/audio/media/5")

    @Before
    fun register() {
        provider = Robolectric.setupContentProvider(FakeFileProvider::class.java, "media")
        provider.file = folder.newFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }
        files = MediaStoreFiles(context)
    }

    @Test
    fun stampReadsSizeDatesAndGeneration() {
        provider.row = arrayOf(11L, 22L, 33L)
        assertEquals(FileStamp(11, 22, 33), files.stamp(uri))
        assertEquals(
            listOf(
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.GENERATION_MODIFIED,
            ),
            provider.projection!!.toList(),
        )
    }

    @Test
    fun aMissingRowOrCursorMeansGone() {
        assertNull(files.stamp(uri))
        provider.noCursor = true
        assertNull(files.stamp(uri))
    }

    @Test
    fun openReadOpensReadOnly() {
        files.openRead(uri).use { assertEquals(3L, it.statSize) }
        assertEquals("r", provider.lastMode)
    }

    @Test
    fun openWriteOpensReadWrite() {
        files.openWrite(uri)!!.use { assertEquals(3L, it.statSize) }
        assertEquals("rw", provider.lastMode)
    }

    @Test
    fun openWriteReturnsNullWhenAccessIsRefused() {
        provider.refuseOpen = true
        assertNull(files.openWrite(uri))
    }

    @Test
    fun requestWriteAccessAsksTheProviderAndSendsTheIntent() {
        val second = Uri.parse("content://media/external/audio/media/6")
        provider.pendingIntent =
            PendingIntent.getActivity(context, 0, Intent("grant"), PendingIntent.FLAG_IMMUTABLE)
        files.requestWriteAccess(listOf(uri, second))
        assertEquals(listOf("create_write_request"), provider.calls)
        assertEquals(listOf(uri, second), provider.requested)
        val started = shadowOf(context as Application).nextStartedActivity
        assertEquals("grant", started.action)
    }

    @Test
    fun aFailedSendIsLoggedNotThrown() {
        provider.pendingIntent =
            PendingIntent.getActivity(context, 0, Intent("grant"), PendingIntent.FLAG_IMMUTABLE)
        provider.pendingIntent!!.cancel()
        files.requestWriteAccess(listOf(uri))
        assertTrue(ShadowLog.getLogsForTag("TiggidyLibrary").single().msg.contains("send"))
    }

    @Test
    fun openReadFailsWhenTheProviderGivesNoDescriptor() {
        provider.openReturnsNull = true
        assertThrows(IllegalStateException::class.java) { files.openRead(uri) }
    }
}
