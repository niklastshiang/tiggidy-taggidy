package ng.tshia.tiggidytaggidy.duplicates

import android.Manifest
import android.app.Application
import android.app.PendingIntent
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.MediaStore
import ng.tshia.tiggidytaggidy.library.addPrimaryVolume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * Rows of the media store with their state. As documented, a query leaves pending and trashed rows
 * out unless its arguments include them.
 */
class FakeTrashProvider : ContentProvider() {
    enum class Row {
        THERE,
        TRASHED,
        PENDING,
    }

    val rows = mutableMapOf<Long, Row>()
    var answersWithoutCursor = false
    var throws = false
    var called: Pair<String, Bundle?>? = null

    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        queryArgs: Bundle?,
        cancellationSignal: CancellationSignal?,
    ): Cursor? {
        if (throws) throw IllegalArgumentException("Volume not found")
        if (answersWithoutCursor) return null
        fun includes(key: String) = queryArgs?.getInt(key) == MediaStore.MATCH_INCLUDE
        val asked =
            queryArgs?.getStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS).orEmpty().map {
                it.toLong()
            }
        val cursor = MatrixCursor(projection!!)
        for ((id, row) in rows) {
            if (id !in asked) continue
            if (row == Row.TRASHED && !includes(MediaStore.QUERY_ARG_MATCH_TRASHED)) continue
            if (row == Row.PENDING && !includes(MediaStore.QUERY_ARG_MATCH_PENDING)) continue
            cursor.addRow(
                projection.map {
                    when (it) {
                        MediaStore.MediaColumns._ID -> id
                        MediaStore.MediaColumns.IS_TRASHED -> if (row == Row.TRASHED) 1 else 0
                        else -> if (row == Row.PENDING) 1 else 0
                    }
                },
            )
        }
        return cursor
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? = query(uri, projection, Bundle(), null)

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        called = method to extras
        val intent =
            PendingIntent.getActivity(context, 0, Intent("trash"), PendingIntent.FLAG_IMMUTABLE)
        return Bundle().apply { putParcelable("result", intent) }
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

/** What the system's answers about a file are taken for (SPEC-duplicates, "How it can end"). */
@RunWith(RobolectricTestRunner::class)
class MediaStoreTrashTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private lateinit var provider: FakeTrashProvider
    private val trash = MediaStoreTrash(app)

    @Before
    fun register() {
        provider = Robolectric.setupContentProvider(FakeTrashProvider::class.java, "media")
        addPrimaryVolume(app)
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
    }

    private fun uri(id: Int, volume: String = "external_primary") =
        Uri.parse("content://media/$volume/audio/media/$id")

    private fun where(uri: Uri) = trash.where(listOf(uri))[uri]

    @Test
    fun eachStateOfARowIsTold() {
        provider.rows += 1L to FakeTrashProvider.Row.THERE
        provider.rows += 2L to FakeTrashProvider.Row.TRASHED
        provider.rows += 3L to FakeTrashProvider.Row.PENDING
        assertEquals(
            mapOf(
                uri(1) to Whereabouts.THERE,
                uri(2) to Whereabouts.IN_TRASH,
                uri(3) to Whereabouts.UNKNOWN,
                uri(4) to Whereabouts.GONE,
            ),
            trash.where((1..4).map { uri(it) }),
        )
        assertEquals(emptyMap<Uri, Whereabouts>(), trash.where(emptyList()))
    }

    @Test
    fun noCursorAndAnErrorAreNoAnswer() {
        provider.rows += 1L to FakeTrashProvider.Row.THERE
        provider.answersWithoutCursor = true
        assertEquals(Whereabouts.UNKNOWN, where(uri(1)))
        provider.throws = true
        assertEquals(Whereabouts.UNKNOWN, where(uri(1)))
    }

    @Test
    fun withoutThePermissionNothingIsGone() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        assertEquals(Whereabouts.UNKNOWN, where(uri(4)))
    }

    @Test
    fun aVolumeThatIsNotMountedAndAUriThatIsNoRowAreNoAnswer() {
        assertEquals(Whereabouts.UNKNOWN, where(uri(4, "1234-5678")))
        val folder = Uri.parse("content://media/external_primary/audio/media")
        assertEquals(Whereabouts.UNKNOWN, where(folder))
    }

    @Test
    fun aRequestNamesTheFilesAndTheWay() {
        for (into in listOf(true, false)) {
            assertNotNull(trash.request(listOf(uri(1)), into))
            val (method, extras) = checkNotNull(provider.called)
            assertEquals("create_trash_request", method)
            val values = extras?.getParcelable("content_values", ContentValues::class.java)
            val trashed = values?.getAsInteger(MediaStore.MediaColumns.IS_TRASHED)
            assertEquals(if (into) 1 else 0, trashed)
        }
    }
}
