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
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLog

private class FakeFiles(private val folder: TemporaryFolder) : MediaFiles {
    val stamps = mutableMapOf<Uri, FileStamp?>()
    val requests = mutableListOf<List<Uri>>()
    val opened = mutableListOf<ParcelFileDescriptor>()

    /** The songs the app has no write grant for; a request gives it, when [grantsOnRequest]. */
    val withoutGrant = mutableSetOf<Uri>()
    var grantsOnRequest = true

    /** Number of failed "rw" tries per URI before one succeeds; null means never. */
    val refusals = mutableMapOf<Uri, Int?>()
    val tries = mutableMapOf<Uri, Int>()

    /** What [findLrc] answers per display name; absent means no such file. */
    val lrcFound = mutableMapOf<String, LrcFile>()

    /** What [createLrc] answers; null means the media store renamed the row. */
    var lrcCreated: Uri? = Uri.parse("content://media/external/file/900")
    var lrcFailure: Exception? = null
    val calls = mutableListOf<String>()
    val placements = mutableListOf<LrcPlacement>()
    val texts = mutableListOf<String>()

    override fun stamp(uri: Uri): FileStamp? = stamps[uri]

    override fun canSee(): Boolean = true

    override fun openRead(uri: Uri): ParcelFileDescriptor =
        open(uri, ParcelFileDescriptor.MODE_READ_ONLY)

    override fun requestWriteAccess(uris: List<Uri>) {
        requests += uris
        if (grantsOnRequest) withoutGrant.removeAll(uris.toSet())
    }

    override fun hasWriteGrant(uris: List<Uri>): Set<Uri> =
        uris.filterNot(withoutGrant::contains).toSet()

    /** Throws this from [openWrite] before anything else, as the media provider does. */
    var openFailure: Exception? = null

    override fun openWrite(uri: Uri): ParcelFileDescriptor? {
        openFailure?.let { throw it }
        val tried = tries.merge(uri, 1, Int::plus)!!
        val refusedTimes = if (uri in refusals) refusals[uri] else 0
        if (refusedTimes == null || tried <= refusedTimes) return null
        return open(uri, ParcelFileDescriptor.MODE_READ_WRITE)
    }

    override fun findLrc(placement: LrcPlacement): LrcFile? {
        calls += "find"
        placements += placement
        lrcFailure?.let { if (lrcFailureAt == "find") throw it }
        return lrcFound[placement.displayName]
    }

    override fun createLrc(placement: LrcPlacement, text: String): Uri? {
        calls += "create"
        placements += placement
        texts += text
        lrcFailure?.let { if (lrcFailureAt == "create") throw it }
        return lrcCreated
    }

    override fun updateLrc(uri: Uri, text: String) {
        calls += "update:$uri"
        texts += text
        lrcFailure?.let { if (lrcFailureAt == "update") throw it }
    }

    var lrcFailureAt = ""

    private fun open(uri: Uri, mode: Int): ParcelFileDescriptor {
        val file = folder.newFile()
        return ParcelFileDescriptor.open(file, mode).also { opened += it }
    }
}

@RunWith(RobolectricTestRunner::class)
class MediaLibraryTest {
    @get:Rule val folder = TemporaryFolder()

    private val files by lazy { FakeFiles(folder) }
    private val waits = mutableListOf<Long>()
    private var visible = true
    private val kept = mutableMapOf<Uri, FileStamp?>()
    private val settles = mutableListOf<Long>()
    private val keeper = WrittenStamps { uri, stamp -> kept[uri] = stamp }
    private val guard by lazy {
        WriteGuard(
            SafetyCopies(File(folder.root, "safety")) { Long.MAX_VALUE },
            SafetyRows(QueueDatabase(RuntimeEnvironment.getApplication(), null)),
            { fixedDetails },
            active = ActiveWrites(),
        )
    }
    private val library by lazy {
        MediaLibrary(
            files,
            keeper,
            guard,
            settle = { settles += it },
            grants = GrantTaker(files, { visible }) { waits += it },
        )
    }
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

    private fun result(
        id: Int,
        at: FileStamp = stamp,
        lrc: String? = null,
        edit: (ParcelFileDescriptor) -> Unit = {},
    ) = SongResult(song(id), at, edit, lrc)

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
    fun oneRequestCoversTheWholeBatchOfSongsWithoutAGrant() = runBlocking {
        present(1, 2, 3)
        files.withoutGrant += listOf(song(1).uri, song(2).uri, song(3).uri)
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
        assertEquals(emptyList<Long>(), waits)
    }

    private val afterWrite = FileStamp(130, 201, 301)

    @Test
    fun afterAWriteTheStampAsTheWriteLeftItIsKept() = runBlocking {
        present(1)
        val outcome = library.write(listOf(result(1) { files.stamps[song(1).uri] = afterWrite }))
        assertEquals(WriteResult.WRITTEN, outcome.results.getValue(song(1).uri))
        assertEquals(mapOf<Uri, FileStamp?>(song(1).uri to afterWrite), kept)
        assertEquals(emptyList<Long>(), settles)
    }

    @Test
    fun theStampIsReadAfterTheDescriptorIsClosed() = runBlocking {
        present(1)
        var open: Boolean? = null
        val spy =
            object : MediaFiles by files {
                override fun stamp(uri: Uri): FileStamp? {
                    open = files.opened.any { !closed(it) }
                    return files.stamp(uri)
                }
            }
        MediaLibrary(spy, keeper, guard, settle = {}).write(listOf(result(1)))
        assertEquals(false, open)
    }

    @Test
    fun aStampThatNeedsAMomentToChangeIsWaitedFor() = runBlocking {
        present(1)
        var polls = 0
        val late =
            MediaLibrary(
                files,
                keeper,
                guard,
                settle = {
                    settles += it
                    if (++polls == 2) files.stamps[song(1).uri] = afterWrite
                },
            )
        late.write(listOf(result(1)))
        assertEquals(listOf(250L, 250L), settles)
        assertEquals(mapOf<Uri, FileStamp?>(song(1).uri to afterWrite), kept)
    }

    @Test
    fun aStampThatDoesNotChangeKeepsNothingAndClearsAnOlderOne() = runBlocking {
        present(1)
        kept[song(1).uri] = FileStamp(1, 1, 1)
        library.write(listOf(result(1)))
        assertEquals(listOf(250L, 250L, 250L), settles)
        assertEquals(mapOf<Uri, FileStamp?>(song(1).uri to null), kept)
    }

    @Test
    fun aSongThatVanishesAfterTheWriteKeepsNothing() = runBlocking {
        present(1)
        library.write(listOf(result(1) { files.stamps[song(1).uri] = null }))
        assertEquals(mapOf<Uri, FileStamp?>(song(1).uri to null), kept)
    }

    @Test
    fun nothingIsKeptForSongsThatWereNotWritten() = runBlocking {
        files.stamps[song(1).uri] = stamp.copy(size = 1)
        files.stamps[song(2).uri] = null
        present(3, 4)
        files.refusals[song(3).uri] = null
        library.write(
            listOf(result(1), result(2), result(3), result(4) { error("the edit failed") }),
        )
        // A failed edit may have touched the file (the copy was written back over it): that is the
        // app's own doing too, so the stamp is kept (null: the file did not move) like a write's.
        assertEquals(mapOf<Uri, FileStamp?>(song(4).uri to null), kept)
    }

    @Test
    fun theDefaultSettleReallyWaits() = runBlocking {
        present(1)
        val start = System.nanoTime()
        MediaLibrary(files, keeper, guard).write(listOf(result(1)))
        assertTrue(System.nanoTime() - start >= 700_000_000L)
        assertEquals(mapOf<Uri, FileStamp?>(song(1).uri to null), kept)
    }

    @Test
    fun anOwnWriteIsNotQueuedAgainByTheNextRunButAForeignChangeAfterItIs() = runBlocking {
        val queueDb = QueueDatabase(RuntimeEnvironment.getApplication(), null)
        val queue = SongQueue(queueDb)
        val uri = song(1).uri
        val known = song(1)
        queue.enqueue("external_primary", listOf(known), 5)
        present(1)
        MediaLibrary(files, queue, guard, settle = {})
            .write(listOf(result(1) { files.stamps[uri] = afterWrite }))
        queue.markDone(known)

        fun media(stamp: FileStamp) =
            object : MediaSource {
                override fun volumes() = setOf("external_primary")

                override fun generation(volume: String) = 9L

                override fun rowsModifiedAbove(volume: String, generation: Long?) =
                    listOf(
                        MediaRow(
                            uri,
                            known.relativePath,
                            known.displayName,
                            known.mimeType,
                            known.durationMs,
                            known.generationAdded,
                            false,
                            stamp,
                        ),
                    )

                override fun exists(uri: Uri) = true
            }
        MediaIndex(media(afterWrite), queue).refresh()
        assertEquals(QueueState.DONE, queue.state(known))
        MediaIndex(media(afterWrite.copy(generationModified = 400)), queue).refresh()
        assertEquals(QueueState.QUEUED, queue.state(known))
        queueDb.close()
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
    fun aFileDeletedBeforeItIsOpenedForWritingIsGoneNotAnError() = runBlocking {
        present(1, 2)
        files.openFailure = java.io.FileNotFoundException("no such file")
        // The file is gone: the media index no longer has a row for it.
        files.stamps[song(1).uri] = null
        val outcome = library.write(listOf(result(1, lrc = "[00:01.00] la")))
        assertEquals(mapOf(song(1).uri to WriteResult.GONE), outcome.results)
        assertEquals(emptyMap<Uri, LrcResult>(), outcome.lrc)
        assertEquals(emptyList<Long>(), waits)
        assertEquals(emptyMap<Uri, FileStamp?>(), kept)
    }

    @Test
    fun aFileThatCannotBeOpenedThoughItsRowIsStillThereIsAnErrorOfThatSong() {
        present(1)
        files.openFailure = java.io.FileNotFoundException("open failed: EIO")
        val failure =
            assertThrows(java.io.FileNotFoundException::class.java) {
                runBlocking { library.write(listOf(result(1))) }
            }
        assertEquals("open failed: EIO", failure.message)
    }

    @Test
    fun refusedWhenTheOpenFindsNoGrantAfterOneTryAndNoPause() = runBlocking {
        present(1)
        files.refusals[song(1).uri] = null
        var edits = 0
        val outcome = library.write(listOf(result(1) { edits++ }))
        assertEquals(mapOf(song(1).uri to WriteResult.REFUSED), outcome.results)
        assertEquals(1, files.tries[song(1).uri])
        assertEquals(emptyList<Long>(), waits)
        assertEquals(0, edits)
        // Nothing was touched: no copy, no row, no kept stamp.
        assertEquals(emptyMap<Uri, FileStamp?>(), kept)
        assertTrue(files.opened.isEmpty())
    }

    @Test
    fun aRefusalIsNotTriedAgainWhenTheGrantComesLater() = runBlocking {
        present(1)
        files.refusals[song(1).uri] = 2
        val outcome = library.write(listOf(result(1)))
        assertEquals(mapOf(song(1).uri to WriteResult.REFUSED), outcome.results)
        assertEquals(1, files.tries[song(1).uri])
    }

    @Test
    fun withoutAWindowAWriteSendsNoRequestAndIsRefused() = runBlocking {
        present(1)
        visible = false
        files.withoutGrant += song(1).uri
        files.refusals[song(1).uri] = null
        val outcome = library.write(listOf(result(1)))
        assertEquals(mapOf(song(1).uri to WriteResult.REFUSED), outcome.results)
        assertEquals(emptyList<List<Uri>>(), files.requests)
        assertEquals(emptyList<Long>(), waits)
    }

    @Test
    fun theDefaultTakerSendsNothingWhileNoActivityIsStarted() = runBlocking {
        present(1)
        files.withoutGrant += song(1).uri
        files.refusals[song(1).uri] = null
        MediaLibrary(files, keeper, guard).write(listOf(result(1)))
        assertEquals(emptyList<List<Uri>>(), files.requests)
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

    private val own = LrcFile(Uri.parse("content://media/external/file/5"), ownedByApp = true)
    private val foreign = LrcFile(Uri.parse("content://media/external/file/6"), ownedByApp = false)

    @Test
    fun noLrcWorkWhenTheSongHasNoLrc() = runBlocking {
        present(1)
        val outcome = library.write(listOf(result(1)))
        assertEquals(emptyMap<Uri, LrcResult>(), outcome.lrc)
        assertEquals(emptyList<String>(), files.calls)
    }

    @Test
    fun aMissingLrcIsCreatedWithItsPlacementAndText() = runBlocking {
        present(1)
        val outcome = library.write(listOf(result(1, lrc = "[00:01.00]hi")))
        assertEquals(mapOf(song(1).uri to LrcResult.CREATED), outcome.lrc)
        assertEquals(mapOf(song(1).uri to WriteResult.WRITTEN), outcome.results)
        assertEquals(listOf("find", "create"), files.calls)
        assertEquals(listOf(lrcPlacement(song(1)), lrcPlacement(song(1))), files.placements)
        assertEquals(listOf("[00:01.00]hi"), files.texts)
    }

    @Test
    fun anLrcOfTheAppIsUpdated() = runBlocking {
        present(1)
        files.lrcFound["t1.lrc"] = own
        val outcome = library.write(listOf(result(1, lrc = "new")))
        assertEquals(mapOf(song(1).uri to LrcResult.UPDATED), outcome.lrc)
        assertEquals(listOf("find", "update:${own.uri}"), files.calls)
        assertEquals(listOf("new"), files.texts)
    }

    @Test
    fun aForeignLrcIsNeverTouched() = runBlocking {
        present(1)
        files.lrcFound["t1.lrc"] = foreign
        val outcome = library.write(listOf(result(1, lrc = "new")))
        assertEquals(mapOf(song(1).uri to LrcResult.KEPT_FOREIGN), outcome.lrc)
        assertEquals(listOf("find"), files.calls)
    }

    @Test
    fun aRenamedCreateCountsAsForeign() = runBlocking {
        present(1)
        files.lrcCreated = null
        val outcome = library.write(listOf(result(1, lrc = "new")))
        assertEquals(mapOf(song(1).uri to LrcResult.KEPT_FOREIGN), outcome.lrc)
        assertEquals(listOf("find", "create"), files.calls)
    }

    @Test
    fun aFailingLrcIsLoggedKeepsTheTagResultAndTheBatchGoesOn() = runBlocking {
        present(1, 2)
        files.lrcFailure = java.io.IOException("full")
        files.lrcFailureAt = "create"
        files.lrcFound["t2.lrc"] = own
        val outcome = library.write(listOf(result(1, lrc = "a"), result(2, lrc = "b")))
        assertEquals(
            mapOf(song(1).uri to WriteResult.WRITTEN, song(2).uri to WriteResult.WRITTEN),
            outcome.results,
        )
        assertEquals(
            mapOf(song(1).uri to LrcResult.FAILED, song(2).uri to LrcResult.UPDATED),
            outcome.lrc,
        )
        val log = ShadowLog.getLogsForTag("TiggidyLibrary").single()
        assertEquals(Log.WARN, log.type)
        assertTrue(log.msg, log.msg.contains(song(1).uri.toString()))
        assertTrue(log.msg, log.msg.contains("full"))
    }

    @Test
    fun anEditThatThrowsATagsExceptionIsFailed() = runBlocking {
        present(1)
        val outcome =
            library.write(
                listOf(result(1) { throw ng.tshia.tiggidytaggidy.core.TagsException.Io("x") }),
            )
        assertEquals(mapOf(song(1).uri to WriteResult.FAILED), outcome.results)
    }

    @Test
    fun anEditTheCoreRefusesIsUnsupportedAndTheLrcIsStillWritten() = runBlocking {
        present(1)
        val outcome =
            library.write(
                listOf(
                    result(1, lrc = "a") {
                        throw ng.tshia.tiggidytaggidy.core.TagsException.Unsupported("a field")
                    },
                ),
            )
        assertEquals(mapOf(song(1).uri to WriteResult.UNSUPPORTED), outcome.results)
        assertEquals(mapOf(song(1).uri to LrcResult.CREATED), outcome.lrc)
        assertEquals(listOf("a"), files.texts)
        // The file was not written, so no stamp of an own write is kept.
        assertTrue(kept.isEmpty())
    }

    @Test
    fun aFailingFindOrUpdateIsFailedToo() = runBlocking {
        present(1)
        files.lrcFailure = java.io.IOException("x")
        files.lrcFailureAt = "find"
        assertEquals(
            mapOf(song(1).uri to LrcResult.FAILED),
            library.write(listOf(result(1, lrc = "a"))).lrc,
        )
        files.lrcFound["t1.lrc"] = own
        files.lrcFailureAt = "update"
        assertEquals(
            mapOf(song(1).uri to LrcResult.FAILED),
            library.write(listOf(result(1, lrc = "a"))).lrc,
        )
    }

    @Test
    fun cancellationInLrcWorkPropagates() {
        present(1)
        files.lrcFailure = CancellationException("stop")
        files.lrcFailureAt = "find"
        assertThrows(CancellationException::class.java) {
            runBlocking { library.write(listOf(result(1, lrc = "a"))) }
        }
    }

    @Test
    fun noLrcWorkUnlessTheTagsWereWritten() = runBlocking {
        files.stamps[song(1).uri] = stamp.copy(size = 1) // CHANGED
        files.stamps[song(2).uri] = null // GONE
        present(3, 4)
        files.refusals[song(3).uri] = null // REFUSED
        val outcome =
            library.write(
                listOf(
                    result(1, lrc = "a"),
                    result(2, lrc = "a"),
                    result(3, lrc = "a"),
                    result(4, lrc = "a") { throw java.io.IOException("disk") }, // FAILED,
                ),
            )
        assertEquals(
            listOf(
                WriteResult.CHANGED,
                WriteResult.GONE,
                WriteResult.REFUSED,
                WriteResult.FAILED,
            ),
            outcome.results.values.toList(),
        )
        assertEquals(emptyMap<Uri, LrcResult>(), outcome.lrc)
        assertEquals(emptyList<String>(), files.calls)
    }

    @Test
    fun aSongLeftOutMeanwhileIsNotOpenedAndTheOthersAreWritten() = runBlocking {
        present(1, 2)
        val out =
            object : WrittenStamps {
                override fun keep(uri: Uri, stamp: FileStamp?) = keeper.keep(uri, stamp)

                override fun leftOut(song: Song) = song == song(1)
            }
        val edited = mutableListOf<Int>()
        val outcome =
            MediaLibrary(files, out, guard, settle = {})
                .write(listOf(result(1) { edited += 1 }, result(2) { edited += 2 }))
        assertEquals(WriteResult.CHANGED, outcome.results.getValue(song(1).uri))
        assertEquals(WriteResult.WRITTEN, outcome.results.getValue(song(2).uri))
        assertEquals(listOf(2), edited)
        assertEquals(1, files.opened.size)
    }
}
