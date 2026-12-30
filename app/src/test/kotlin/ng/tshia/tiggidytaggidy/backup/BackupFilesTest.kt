package ng.tshia.tiggidytaggidy.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import java.io.File
import java.io.FileNotFoundException
import java.time.LocalDate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Writing and reading the file through the system's file picker (SPEC-backup 4, 6). */
@RunWith(RobolectricTestRunner::class)
class BackupFilesTest {
    @get:Rule val folder = TemporaryFolder()

    /** Another app's folder behind the file picker: a cloud, a card, the phone. */
    class Place : ContentProvider() {
        lateinit var file: File
        var refuses: RuntimeException? = null

        /** What a full card or a cloud that gives up leaves of a file. */
        var keeps: Long? = null
        val deleted = mutableListOf<Uri>()

        override fun onCreate() = true

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            refuses?.let { throw it }
            if (mode == "r") {
                keeps?.let { file.writeBytes(file.readBytes().copyOf(it.toInt())) }
                if (!file.exists()) throw FileNotFoundException("$uri")
            }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            if (method == "android:deleteDocument") {
                deleted += checkNotNull(extras).getParcelable("uri", Uri::class.java)!!
            }
            return Bundle()
        }

        override fun query(
            uri: Uri,
            projection: Array<String>?,
            selection: String?,
            selectionArgs: Array<String>?,
            sortOrder: String?,
        ) = null

        override fun getType(uri: Uri) = null

        override fun insert(uri: Uri, values: ContentValues?) = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<String>?,
        ) = 0
    }

    private val context: Context = RuntimeEnvironment.getApplication()
    private val place: Place =
        Robolectric.buildContentProvider(Place::class.java).create("place.test").get()
    private val uri = DocumentsContract.buildDocumentUri("place.test", "backup")
    private val files = BackupFiles(context.contentResolver)
    private val bytes = "a backup".toByteArray()

    @Before
    fun setUp() {
        place.file = File(folder.root, "backup.json")
    }

    @Test
    fun aBackupIsWrittenInThePlaceOfALongerOneAndReadAgain() {
        place.file.writeText("something that was there before and is longer")
        assertTrue(files.write(uri, bytes))
        assertArrayEquals(bytes, files.read(uri))
        assertEquals(emptyList<Uri>(), place.deleted)
    }

    @Test
    fun aBackupThatDidNotArriveWholeIsDeleted() {
        place.keeps = 3
        assertFalse(files.write(uri, bytes))
        assertEquals(listOf(uri), place.deleted)
    }

    @Test
    fun aPlaceThatRefusesIsNoCrash() {
        for (refusal in listOf(SecurityException("no"), IllegalStateException("gone"))) {
            place.refuses = refusal
            assertFalse(files.write(uri, bytes))
            assertNull(files.read(uri))
        }
        place.refuses = null
        assertNull("no such file", files.read(uri))
        assertNull(files.read(Uri.parse("content://nobody/1")))
    }

    @Test
    fun theNameHasTheDay() {
        assertEquals("tiggidy-taggidy-2026-12-28.json", backupName(LocalDate.of(2026, 12, 28)))
    }
}
