package ng.tshia.tiggidytaggidy.library

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.StorageVolumeBuilder

/** Makes the primary external volume known to the shadowed StorageManager. */
fun addPrimaryVolume(context: Context) {
    val primary =
        StorageVolumeBuilder(
                "primary",
                File("/storage/emulated/0"),
                "Internal storage",
                Process.myUserHandle(),
                Environment.MEDIA_MOUNTED,
            )
            .setIsPrimary(true)
            .build()
    shadowOf(context.getSystemService(StorageManager::class.java)).addStorageVolume(primary)
}

/** Answers the audio query and the generation call the way the media provider does. */
class FakeMediaProvider : ContentProvider() {
    var queryUri: Uri? = null
    var queryArgs: Bundle? = null
    var projection: Array<String>? = null
    var cursorRows: List<Array<Any?>> = emptyList()
    var answersWithoutCursor = false

    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        queryArgs: Bundle?,
        cancellationSignal: CancellationSignal?,
    ): Cursor? {
        queryUri = uri
        this.queryArgs = queryArgs
        this.projection = projection
        if (answersWithoutCursor) return null
        val cursor = MatrixCursor(projection!!)
        cursorRows.forEach { cursor.addRow(it) }
        return cursor
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? = query(uri, projection, Bundle(), null)

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle =
        Bundle().apply { putLong(Intent.EXTRA_INDEX, 7L) }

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
class MediaStoreSourceTest {
    private lateinit var provider: FakeMediaProvider
    private lateinit var source: MediaStoreSource

    @Before
    fun register() {
        provider = Robolectric.setupContentProvider(FakeMediaProvider::class.java, "media")
        val context: Context = ApplicationProvider.getApplicationContext()
        addPrimaryVolume(context)
        source = MediaStoreSource(context)
    }

    @Test
    fun volumesIncludeThePrimaryVolume() {
        assertTrue(MediaStore.VOLUME_EXTERNAL_PRIMARY in source.volumes())
    }

    @Test
    fun generationComesFromTheMediaProvider() {
        assertEquals(7L, source.generation(MediaStore.VOLUME_EXTERNAL_PRIMARY))
    }

    @Test
    fun rowsAreMappedWithNullColumnsAsEmptyOrZero() {
        provider.cursorRows =
            listOf(
                arrayOf(
                    5L,
                    "Music/",
                    "a.mp3",
                    "audio/mpeg",
                    1234L,
                    3L,
                    0,
                    4_000L,
                    1_700_000_000L,
                    21L,
                ),
                arrayOf(6L, null, null, null, null, 4L, 1, 0L, 0L, 0L),
            )
        val rows = source.rowsModifiedAbove("v2", null)
        assertEquals(
            MediaStore.Audio.Media.getContentUri("v2").buildUpon().appendPath("5").build(),
            rows[0].uri,
        )
        assertEquals(
            MediaRow(
                rows[0].uri,
                "Music/",
                "a.mp3",
                "audio/mpeg",
                1234L,
                3L,
                false,
                FileStamp(4_000L, 1_700_000_000L, 21L),
            ),
            rows[0],
        )
        assertEquals(
            MediaRow(rows[1].uri, "", "", "", 0L, 4L, true, FileStamp(0L, 0L, 0L)),
            rows[1],
        )
    }

    @Test
    fun queryAsksForAllRowsIncludingPendingWhenNoGenerationIsGiven() {
        source.rowsModifiedAbove("v2", null)
        val args = provider.queryArgs!!
        assertEquals(MediaStore.MATCH_INCLUDE, args.getInt(MediaStore.QUERY_ARG_MATCH_PENDING))
        assertEquals(null, args.getString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION))
        assertEquals(MediaStore.Audio.Media.getContentUri("v2"), provider.queryUri)
        assertEquals(
            listOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.RELATIVE_PATH,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.GENERATION_ADDED,
                MediaStore.Audio.Media.IS_PENDING,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_MODIFIED,
                MediaStore.Audio.Media.GENERATION_MODIFIED,
            ),
            provider.projection!!.toList(),
        )
    }

    @Test
    fun queryFiltersByGenerationModifiedWhenAGenerationIsGiven() {
        source.rowsModifiedAbove("v2", 12L)
        val args = provider.queryArgs!!
        assertEquals(
            "${MediaStore.Audio.Media.GENERATION_MODIFIED} > ?",
            args.getString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION),
        )
        assertEquals(
            listOf("12"),
            args
                .getStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS)!!
                .toList(),
        )
    }

    private val itemUri =
        MediaStore.Audio.Media.getContentUri("v2").buildUpon().appendPath("5").build()

    @Test
    fun existsIsTrueWhenTheRowIsThereAndAsksForIdIncludingPending() {
        provider.cursorRows = listOf(arrayOf(5L))
        assertTrue(source.exists(itemUri))
        assertEquals(itemUri, provider.queryUri)
        assertEquals(listOf(MediaStore.Audio.Media._ID), provider.projection!!.toList())
        assertEquals(
            MediaStore.MATCH_INCLUDE,
            provider.queryArgs!!.getInt(MediaStore.QUERY_ARG_MATCH_PENDING),
        )
    }

    @Test
    fun existsIsFalseWhenNoRowIsThere() {
        provider.cursorRows = emptyList()
        assertFalse(source.exists(itemUri))
    }

    @Test
    fun existsFailsOnAMissingCursorInsteadOfLookingGone() {
        provider.answersWithoutCursor = true
        assertThrows(IllegalStateException::class.java) { source.exists(itemUri) }
    }

    @Test
    fun aMissingCursorFailsInsteadOfLookingLikeAnEmptyLibrary() {
        // An empty result would let MediaIndex store the new generation and lose older rows.
        provider.answersWithoutCursor = true
        assertThrows(IllegalStateException::class.java) { source.rowsModifiedAbove("v2", 12L) }
    }

    @Test
    fun presentAnswersWithTheRowsTheMediaStoreHoldsAndSaysCannotTellWithoutACursor() {
        val kept =
            MediaStore.Audio.Media.getContentUri("external_primary")
                .buildUpon()
                .appendPath("2")
                .build()
        val gone =
            MediaStore.Audio.Media.getContentUri("external_primary")
                .buildUpon()
                .appendPath("3")
                .build()
        provider.cursorRows = listOf(arrayOf<Any?>(2L), arrayOf<Any?>(99L))
        assertEquals(setOf(kept), source.present(listOf(kept, gone)))
        // A song in the bin counts as there: its row comes back when it is restored.
        assertEquals(
            MediaStore.MATCH_INCLUDE,
            provider.queryArgs!!.getInt(MediaStore.QUERY_ARG_MATCH_TRASHED),
        )
        // Pending rows count as there.
        assertEquals(
            MediaStore.MATCH_INCLUDE,
            provider.queryArgs!!.getInt(MediaStore.QUERY_ARG_MATCH_PENDING),
        )
        provider.answersWithoutCursor = true
        assertEquals(null, source.present(listOf(kept)))
    }
}
