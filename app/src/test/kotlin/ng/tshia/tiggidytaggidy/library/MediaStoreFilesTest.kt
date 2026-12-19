package ng.tshia.tiggidytaggidy.library

import android.app.Application
import android.app.PendingIntent
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentUris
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
import org.junit.Assert.assertFalse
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
    var insertResult: Uri? = null
    val inserts = mutableListOf<Pair<Uri, ContentValues>>()
    val deletes = mutableListOf<Uri>()
    val updates = mutableListOf<Pair<Uri, ContentValues>>()
    var queryUri: Uri? = null
    var selection: String? = null
    var selectionArgs: List<String>? = null

    /** The ids of the audio rows the store holds; an id query answers with the ones asked for. */
    var idRows: List<Long>? = null

    /**
     * The ids of rows in the trash: the way the media provider documents it, a default query leaves
     * them out (the stamp's) and only a query with `MATCH_TRASHED` set to include shows them. This
     * is the provider as its documentation says it is, not the real provider.
     */
    var trashedIds: Set<Long> = emptySet()

    /**
     * The ids of pending rows: as documented, a default query of an app leaves them out, and a
     * query with `MATCH_PENDING` set to include shows them.
     */
    var pendingIds: Set<Long> = emptySet()

    /**
     * A volume (the first path segment) whose queries throw, as the provider does for one it lacks.
     */
    var throwsForVolume: String? = null
    val queries = mutableListOf<Pair<String?, List<String>>>()
    val queryBundles = mutableListOf<Bundle?>()

    /** The arguments of the query that is being answered; null for a query without a bundle. */
    private var currentBundle: Bundle? = null
    var queryThrows: RuntimeException? = null

    /** The Nth query of the test throws (1 is the first). */
    var queryThrowsAt: Int? = null

    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        queryArgs: Bundle?,
        cancellationSignal: android.os.CancellationSignal?,
    ): Cursor? {
        queryBundles += queryArgs
        currentBundle = queryArgs
        try {
            return super.query(uri, projection, queryArgs, cancellationSignal)
        } finally {
            currentBundle = null
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? {
        this.projection = projection
        queryUri = uri
        this.selection = selection
        this.selectionArgs = selectionArgs?.toList()
        queries += selection to selectionArgs?.toList().orEmpty()
        queryThrows?.let { throw it }
        if (uri.pathSegments.firstOrNull() == throwsForVolume) {
            throw IllegalArgumentException("Unknown volume")
        }
        if (queryThrowsAt == queries.size) throw IllegalStateException("the provider died")
        if (noCursor) return null
        val cursor = MatrixCursor(projection!!)
        val held = idRows
        val withTrashed =
            currentBundle?.getInt(MediaStore.QUERY_ARG_MATCH_TRASHED) == MediaStore.MATCH_INCLUDE
        val withPending =
            currentBundle?.getInt(MediaStore.QUERY_ARG_MATCH_PENDING) == MediaStore.MATCH_INCLUDE
        val itemId = uri.lastPathSegment?.toLongOrNull()
        if (held != null && projection.toList() == listOf(MediaStore.MediaColumns._ID)) {
            val asked = selectionArgs?.toSet().orEmpty()
            // "_id != ?" asks for any other row; "_id IN (...)" for the rows asked for.
            val others = selection?.contains("!=") == true
            held
                .filter {
                    (it.toString() in asked) != others &&
                        (withTrashed || it !in trashedIds) &&
                        (withPending || it !in pendingIds)
                }
                .forEach { cursor.addRow(arrayOf<Any?>(it)) }
        } else if (
            (!withTrashed && itemId in trashedIds) || (!withPending && itemId in pendingIds)
        ) {
            // A default query for an item in the trash, or a pending one, finds no row.
        } else {
            row?.let { cursor.addRow(it) }
        }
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

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        inserts += uri to ContentValues(values)
        return insertResult
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int {
        deletes += uri
        return 1
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?,
    ): Int {
        updates += uri to ContentValues(values)
        return 1
    }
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

    private fun item(id: Int, volume: String = "external") =
        Uri.parse("content://media/$volume/audio/media/$id")

    @Test
    fun aRowInTheTrashIsLeftOutOfTheStampButIsNotGone() {
        provider.idRows = listOf(5L)
        provider.trashedIds = setOf(5L)
        provider.row = arrayOf(11L, 22L, 33L)
        assertNull(files.stamp(uri))
        assertFalse(files.isGone(uri))
        // The question is asked with the trashed and the pending rows included.
        val asked = provider.queryBundles.last()!!
        assertEquals(MediaStore.MATCH_INCLUDE, asked.getInt(MediaStore.QUERY_ARG_MATCH_TRASHED))
        assertEquals(MediaStore.MATCH_INCLUDE, asked.getInt(MediaStore.QUERY_ARG_MATCH_PENDING))
    }

    @Test
    fun aRowThatIsReallyDeletedIsGone() {
        provider.idRows = listOf(6L)
        assertNull(files.stamp(uri))
        assertTrue(files.isGone(uri))
    }

    @Test
    fun aRowThatIsThereIsNotGone() {
        provider.idRows = listOf(5L)
        provider.row = arrayOf(11L, 22L, 33L)
        assertFalse(files.isGone(uri))
    }

    @Test
    fun aPendingRowThatTheDefaultStampQueryDoesNotShowIsNotGone() {
        // As documented, a default query leaves a pending row out; only the question that
        // includes pending rows sees it. Without that flag this test fails: the row would be gone.
        provider.idRows = listOf(5L, 6L)
        provider.pendingIds = setOf(5L)
        provider.row = arrayOf(11L, 22L, 33L)
        assertNull(files.stamp(uri))
        assertFalse(files.isGone(uri))
        assertEquals(
            MediaStore.MATCH_INCLUDE,
            provider.queryBundles.last()!!.getInt(MediaStore.QUERY_ARG_MATCH_PENDING),
        )
    }

    @Test
    fun aMediaStoreThatShowsTheAppNoOtherSongIsNotBelievedWhenItHoldsNoRowOfThisOne() {
        // The state of a scan after an update or a rebuilt media database: a cursor and no rows.
        provider.idRows = emptyList()
        assertFalse(files.isGone(uri))
        // Only a song in the trash, or only a pending one, is no demonstration either.
        provider.idRows = listOf(7L, 8L)
        provider.trashedIds = setOf(7L)
        provider.pendingIds = setOf(8L)
        assertFalse(files.isGone(uri))
    }

    @Test
    fun oneSongReallyDeletedAmongOthersThatAreThereIsGone() {
        provider.idRows = listOf(6L, 7L)
        assertTrue(files.isGone(uri))
    }

    @Test
    fun goneIsNeverSaidWhenTheMediaStoreCannotTell() {
        provider.idRows = emptyList()
        provider.noCursor = true
        assertFalse(files.isGone(uri))
        provider.noCursor = false
        provider.queryThrows = IllegalArgumentException("Unknown URL")
        assertFalse(files.isGone(uri))
        provider.queryThrows = SecurityException("no")
        assertFalse(files.isGone(uri))
    }

    @Test
    fun aRowOfAVolumeThatIsNotMountedIsNeverGoneAndIsNotAsked() {
        addPrimaryVolume(context)
        provider.idRows = emptyList()
        val card = item(5, "1234-abcd")
        provider.queries.clear()
        assertFalse(files.isGone(card))
        assertTrue(provider.queries.isEmpty())
        // The mounted volume answers, with another song there.
        provider.idRows = listOf(6L)
        assertTrue(files.isGone(item(5, MediaStore.VOLUME_EXTERNAL_PRIMARY)))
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

    private fun media(id: Int, volume: String = "external_primary") =
        Uri.parse("content://media/$volume/audio/media/$id")

    @Test
    fun presentAsksOneQueryPerChunkOfFiveHundredIdsAndAnswersWithTheRowsThatAreThere() {
        provider.idRows = (1L..1200L step 2).toList()
        val all = (1..1200).map { media(it) }
        val answer = files.present(all)!!
        assertEquals(all.filterIndexed { i, _ -> i % 2 == 0 }.toSet(), answer)
        assertEquals(3, provider.queries.size)
        assertTrue(
            provider.queries.all { (selection, args) ->
                args.size <= 500 && selection!!.contains("IN (")
            },
        )
        // The grant request of a trashed song would be refused: it is not asked for.
        assertTrue(
            provider.queryBundles.all { !it!!.containsKey(MediaStore.QUERY_ARG_MATCH_TRASHED) },
        )
        // A song that was being written has a pending row: it is there.
        assertTrue(
            provider.queryBundles.all {
                it!!.getInt(MediaStore.QUERY_ARG_MATCH_PENDING) == MediaStore.MATCH_INCLUDE
            },
        )
    }

    @Test
    fun presentAsksTheCollectionOfEachVolumeForItsOwnIds() {
        provider.idRows = listOf(1L)
        files.present(listOf(media(1), media(2, "1234-abcd")))
        assertEquals(2, provider.queries.size)
    }

    @Test
    fun presentOfNothingAsksNothing() {
        assertEquals(emptySet<Uri>(), files.present(emptyList()))
        assertTrue(provider.queries.isEmpty())
    }

    @Test
    fun presentCannotTellWithoutACursorOrWhenTheQueryThrows() {
        provider.idRows = listOf(1L)
        provider.noCursor = true
        assertNull(files.present(listOf(media(1))))
        provider.noCursor = false
        provider.queryThrows = SecurityException("no")
        assertNull(files.present(listOf(media(1))))
        provider.queryThrows = IllegalArgumentException("Unknown URL")
        assertNull(files.present(listOf(media(1))))
    }

    @Test
    fun aChunkThatFailsMakesTheWholeAnswerUnknownNotAShortList() {
        provider.idRows = (1L..600L).toList()
        provider.queryThrowsAt = 2
        assertNull(files.present((1..600).map { media(it) }))
    }

    @Test
    fun aUriThatIsNoMediaRowIsNeverClaimedGone() {
        provider.idRows = emptyList()
        val odd = Uri.parse("content://media/external_primary/audio/media/abc")
        assertEquals(setOf(odd), files.present(listOf(odd)))
    }

    @Test
    fun hasWriteGrantCountsAFailingCheckForOneUriAsNoGrantForItAndAsksTheOthers() {
        val second = Uri.parse("content://media/external/audio/media/6")
        val third = Uri.parse("content://media/external/audio/media/7")
        val asking =
            object : android.content.ContextWrapper(context) {
                override fun checkUriPermission(uri: Uri, pid: Int, uid: Int, flags: Int): Int =
                    when (uri) {
                        uri5 -> throw SecurityException("gone")
                        second -> throw IllegalArgumentException("Invalid Uri")
                        else -> android.content.pm.PackageManager.PERMISSION_GRANTED
                    }

                private val uri5 = Uri.parse("content://media/external/audio/media/5")
            }
        assertEquals(
            setOf(third),
            MediaStoreFiles(asking).hasWriteGrant(listOf(uri, second, third)),
        )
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
    fun hasWriteGrantAsksTheSystemForEachUriAndKeepsNoTableOfItsOwn() {
        val second = Uri.parse("content://media/external/audio/media/6")
        val system = mutableSetOf<Uri>()
        val asked = mutableListOf<List<Any>>()
        // The system's answer is a fake that records what it was asked (Robolectric says yes to
        // everything).
        val asking =
            object : android.content.ContextWrapper(context) {
                override fun checkUriPermission(uri: Uri, pid: Int, uid: Int, flags: Int): Int {
                    asked += listOf(uri, pid, uid, flags)
                    return if (uri in system) {
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    } else {
                        android.content.pm.PackageManager.PERMISSION_DENIED
                    }
                }
            }
        val real = MediaStoreFiles(asking)
        assertEquals(emptySet<Uri>(), real.hasWriteGrant(listOf(uri, second)))
        system += second
        assertEquals(setOf(second), real.hasWriteGrant(listOf(uri, second)))
        system.clear()
        // The answer is the system's of this moment: a grant that is gone is not remembered.
        assertEquals(emptySet<Uri>(), real.hasWriteGrant(listOf(uri, second)))
        assertEquals(6, asked.size)
        assertEquals(
            listOf(
                uri,
                android.os.Process.myPid(),
                android.os.Process.myUid(),
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            ),
            asked.first(),
        )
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
        // Not what a song that is gone looks like (`MediaLibrary.openForReading` throws an
        // IllegalStateException for that, the provider a FileNotFoundException): the file may only
        // be unavailable for now.
        val failure = assertThrows(java.io.IOException::class.java) { files.openRead(uri) }
        assertFalse(failure is java.io.FileNotFoundException)
    }

    @Test
    fun aSongThatCannotBeOpenedForNowIsLeftForALaterRunAndOnlyAGoneOneIsGone() {
        val db = QueueDatabase(context, null)
        val dir = folder.newFolder("suggestions")
        val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 5)
        val guard =
            WriteGuard(
                SafetyCopies(File(folder.root, "safety")) { Long.MAX_VALUE },
                SafetyRows(db),
                ::inspectWithCore,
            )
        val gate =
            ng.tshia.tiggidytaggidy.pipeline.GatedLibrary(
                MediaLibrary(files, { _, _ -> }, guard, settle = {}),
                { WriteMode.MANUAL },
                ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans(
                    Suggestions(db, dir),
                    Declined(db),
                ) {
                    null
                },
            )
        val plan = {
            SongResult(
                song,
                FileStamp(11, 22, 33),
                { error("no edit runs in the manual mode") },
                basic = ng.tshia.tiggidytaggidy.core.BasicTags(null, null, "Album", 1999u, null),
            )
        }
        try {
            // The index shows the song, the provider gives no descriptor for now.
            provider.row = arrayOf(11L, 22L, 33L)
            provider.openReturnsNull = true
            val busy = kotlinx.coroutines.runBlocking { gate.write(listOf(plan())) }
            assertEquals(WriteResult.NO_ROOM, busy.outcome.results.getValue(uri))
            assertEquals(emptySet<Uri>(), busy.stored)

            // The index does not show the song: it is gone.
            provider.row = null
            val gone = kotlinx.coroutines.runBlocking { gate.write(listOf(plan())) }
            assertEquals(WriteResult.GONE, gone.outcome.results.getValue(uri))
        } finally {
            db.close()
        }
    }

    private val placement = LrcPlacement("Music/Album/", "song.lrc", false)
    private val created = Uri.parse("content://media/external_primary/file/77")
    private val filesCollection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    @Test
    fun findLrcQueriesByNameAndPathAndReadsTheOwner() {
        provider.row = arrayOf(42L, context.packageName)
        val found = files.findLrc(placement)!!
        assertEquals(ContentUris.withAppendedId(filesCollection, 42L), found.uri)
        assertTrue(found.ownedByApp)
        assertEquals(filesCollection, provider.queryUri)
        assertEquals(
            listOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.OWNER_PACKAGE_NAME),
            provider.projection!!.toList(),
        )
        assertEquals(
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            provider.selection,
        )
        assertEquals(listOf("song.lrc", "Music/Album/"), provider.selectionArgs)
    }

    @Test
    fun findLrcSeesAForeignOwnerAsNotOwned() {
        provider.row = arrayOf(42L, "com.other.app")
        assertFalse(files.findLrc(placement)!!.ownedByApp)
        provider.row = arrayOf(42L, null)
        assertFalse(files.findLrc(placement)!!.ownedByApp)
    }

    @Test
    fun findLrcReturnsNullWithoutRowOrCursor() {
        assertNull(files.findLrc(placement))
        provider.noCursor = true
        assertNull(files.findLrc(placement))
    }

    @Test
    fun findLrcUsesTheVolumeOfThePlacement() {
        val other = placement.copy(volume = "0123-4567")
        files.findLrc(other)
        assertEquals(MediaStore.Files.getContentUri("0123-4567"), provider.queryUri)
    }

    @Test
    fun createLrcInMusicUsesFilesWithLrcMimeAndPendingThenWritesAndClears() {
        provider.insertResult = created
        provider.row = arrayOf("song.lrc")
        assertEquals(created, files.createLrc(placement, "[00:01.00]Grüße €"))
        val (collection, values) = provider.inserts.single()
        assertEquals(filesCollection, collection)
        assertEquals("song.lrc", values.getAsString(MediaStore.MediaColumns.DISPLAY_NAME))
        assertEquals("Music/Album/", values.getAsString(MediaStore.MediaColumns.RELATIVE_PATH))
        assertEquals("application/lrc", values.getAsString(MediaStore.MediaColumns.MIME_TYPE))
        assertEquals(1, values.getAsInteger(MediaStore.MediaColumns.IS_PENDING))
        assertEquals("wt", provider.lastMode)
        assertEquals("[00:01.00]Grüße €", provider.file!!.readText(Charsets.UTF_8))
        val (updated, cleared) = provider.updates.single()
        assertEquals(created, updated)
        assertEquals(0, cleared.getAsInteger(MediaStore.MediaColumns.IS_PENDING))
        assertEquals(emptyList<Uri>(), provider.deletes)
    }

    @Test
    fun createLrcInDownloadsUsesTheDownloadsCollection() {
        provider.insertResult = created
        provider.row = arrayOf("song.lrc")
        val inDownloads = LrcPlacement("Download/", "song.lrc", true)
        assertEquals(created, files.createLrc(inDownloads, "x"))
        val (collection, values) = provider.inserts.single()
        assertEquals(
            MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            collection,
        )
        assertEquals("application/lrc", values.getAsString(MediaStore.MediaColumns.MIME_TYPE))
        assertEquals(1, values.getAsInteger(MediaStore.MediaColumns.IS_PENDING))
    }

    @Test
    fun createLrcUsesTheVolumeOfThePlacement() {
        provider.insertResult = created
        provider.row = arrayOf("song.lrc")
        files.createLrc(placement.copy(volume = "0123-4567"), "x")
        assertEquals(MediaStore.Files.getContentUri("0123-4567"), provider.inserts.single().first)
        files.createLrc(
            LrcPlacement("Download/", "song.lrc", true, "0123-4567"),
            "x",
        )
        assertEquals(MediaStore.Downloads.getContentUri("0123-4567"), provider.inserts.last().first)
    }

    @Test
    fun aRenamedRowIsDeletedAndNothingIsWritten() {
        provider.insertResult = created
        provider.row = arrayOf("song (1).lrc")
        assertNull(files.createLrc(placement, "text"))
        assertEquals(listOf(created), provider.deletes)
        assertNull(provider.lastMode)
        assertEquals(emptyList<Pair<Uri, ContentValues>>(), provider.updates)
    }

    @Test
    fun aMissingReadBackIsTreatedAsRenamed() {
        provider.insertResult = created
        assertNull(files.createLrc(placement, "text"))
        assertEquals(listOf(created), provider.deletes)
    }

    @Test
    fun anInsertWithoutUriMeansNoFile() {
        assertNull(files.createLrc(placement, "text"))
        assertEquals(emptyList<Uri>(), provider.deletes)
    }

    @Test
    fun aFailedWriteDeletesThePendingRowAndRethrows() {
        provider.insertResult = created
        provider.row = arrayOf("song.lrc")
        provider.refuseOpen = true
        assertThrows(SecurityException::class.java) { files.createLrc(placement, "text") }
        assertEquals(listOf(created), provider.deletes)
        assertEquals(emptyList<Pair<Uri, ContentValues>>(), provider.updates)
    }

    @Test
    fun noStreamFromTheProviderDeletesThePendingRowAndFails() {
        provider.insertResult = created
        provider.row = arrayOf("song.lrc")
        provider.openReturnsNull = true
        assertThrows(IllegalStateException::class.java) { files.createLrc(placement, "text") }
        assertEquals(listOf(created), provider.deletes)
    }

    @Test
    fun updateLrcTruncatesAndWritesUtf8() {
        provider.file!!.writeText("a much longer old text", Charsets.UTF_8)
        files.updateLrc(created, "new ü")
        assertEquals("wt", provider.lastMode)
        assertEquals("new ü", provider.file!!.readText(Charsets.UTF_8))
    }

    @Test
    fun updateLrcFailsWhenTheProviderGivesNoStream() {
        provider.openReturnsNull = true
        assertThrows(IllegalStateException::class.java) { files.updateLrc(created, "x") }
    }
}
