package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private class FakeSource : MediaSource {
    val generations = mutableMapOf<String, Long>()
    val rows = mutableMapOf<String, List<MediaRow>>()
    val queriedAbove = mutableListOf<Long?>()
    var onQuery: () -> Unit = {}

    /** The URIs the media store still holds; null: it cannot tell. */
    var held: Set<Uri>? = null
    var presentThrows: RuntimeException? = null
    val presentAsked = mutableListOf<List<Uri>>()

    override fun present(uris: List<Uri>): Set<Uri>? {
        presentAsked += uris
        presentThrows?.let { throw it }
        return held?.let { h -> uris.filter { it in h }.toSet() }
    }

    override fun volumes(): Set<String> = generations.keys

    override fun generation(volume: String): Long = generations.getValue(volume)

    override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> {
        queriedAbove += generation
        onQuery()
        return rows[volume].orEmpty()
    }

    override fun exists(uri: Uri) = true
}

@RunWith(RobolectricTestRunner::class)
class MediaIndexTest {
    private val primary = "external_primary"
    private val sdCard = "1234-abcd"
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "index-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue
    private val source = FakeSource()
    private lateinit var index: MediaIndex

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
        index = MediaIndex(source, queue)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun row(
        id: Int,
        generation: Long,
        path: String = "Music/",
        mime: String = "audio/mpeg",
        pending: Boolean = false,
        stamp: FileStamp? = null,
    ) =
        MediaRow(
            Uri.parse("content://media/external/audio/media/$id"),
            path,
            "track$id.mp3",
            mime,
            1_000L * id,
            generation,
            pending,
            stamp,
        )

    private fun song(id: Int, generation: Long) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/",
            "track$id.mp3",
            "audio/mpeg",
            1_000L * id,
            generation,
        )

    @Test
    fun firstRefreshQueuesInScopeRowsAsBacklog() {
        source.generations[primary] = 7
        source.rows[primary] = listOf(row(1, 3), row(2, 7, path = "Download/"))
        index.refresh()
        assertEquals(listOf(null), source.queriedAbove)
        assertEquals(7L, queue.storedGeneration(primary))
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 3)))
        assertEquals(2, queue.queuedCount())
    }

    @Test
    fun outOfScopeAndPendingRowsAreNotQueued() {
        source.generations[primary] = 7
        source.rows[primary] =
            listOf(
                row(1, 3),
                row(2, 3, path = "Podcasts/"),
                row(3, 3, mime = "audio/wav"),
                row(4, 3, pending = true),
            )
        index.refresh()
        assertEquals(listOf(1), queue.next(10).map { it.uri.lastPathSegment!!.toInt() })
        assertNull(queue.state(song(4, 3)))
    }

    @Test
    fun rowPendingInRunOneAndFinishedInRunTwoIsNew() {
        source.generations[primary] = 5
        source.rows[primary] = listOf(row(1, 2), row(2, 3, pending = true))
        index.refresh()
        assertEquals(1, queue.queuedCount())

        source.generations[primary] = 9
        source.rows[primary] = listOf(row(2, 3))
        index.refresh()
        assertEquals(listOf(null, 5L), source.queriedAbove)
        assertEquals(Origin.NEW, queue.origin(song(2, 3)))
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 2)))
        assertEquals(9L, queue.storedGeneration(primary))
    }

    @Test
    fun aDoneSongKeepingItsOwnWritesStampIsNotQueuedAgainButAForeignChangeIs() {
        val own = FileStamp(5_000, 1_700_000_000, 80)
        source.generations[primary] = 5
        source.rows[primary] = listOf(row(1, 3), row(2, 3))
        index.refresh()
        queue.markDone(song(1, 3))
        queue.markDone(song(2, 3))
        queue.keep(song(1, 3).uri, own)
        queue.keep(song(2, 3).uri, own)

        source.generations[primary] = 9
        source.rows[primary] =
            listOf(row(1, 3, stamp = own), row(2, 3, stamp = own.copy(generationModified = 90)))
        index.refresh()
        assertEquals(QueueState.DONE, queue.state(song(1, 3)))
        assertEquals(QueueState.QUEUED, queue.state(song(2, 3)))
    }

    @Test
    fun generationReadBeforeTheQueryIsStored() {
        source.generations[primary] = 5
        source.rows[primary] = listOf(row(1, 5))
        source.onQuery = { source.generations[primary] = 6 }
        index.refresh()
        assertEquals(5L, queue.storedGeneration(primary))
    }

    @Test
    fun volumesAreIndependent() {
        source.generations[primary] = 5
        source.rows[primary] = listOf(row(1, 5))
        index.refresh()
        source.generations[sdCard] = 2
        source.rows[sdCard] = listOf(row(2, 2))
        source.generations[primary] = 6
        source.rows[primary] = emptyList()
        index.refresh()
        assertEquals(Origin.BACKLOG, queue.origin(song(2, 2)))
        assertEquals(6L, queue.storedGeneration(primary))
        assertEquals(2L, queue.storedGeneration(sdCard))
    }

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    private fun rowNamed(id: Int, generation: Long, name: String, path: String) =
        row(id, generation, path = path).copy(displayName = name)

    private fun firstFill() {
        source.generations[primary] = 5
        source.rows[primary] = listOf(row(1, 3), row(2, 4))
        index.refresh()
    }

    @Test
    fun aKnownSongRenamedOrMovedInScopeTakesItsNewFolderAndName() {
        firstFill()
        source.generations[primary] = 9
        source.rows[primary] = listOf(rowNamed(1, 9, "renamed.mp3", "Download/Mixes/"))
        val changes = index.refresh()
        val now = queue.all().single { it.uri == uri(1) }
        assertEquals("Download/Mixes/", now.relativePath)
        assertEquals("renamed.mp3", now.displayName)
        assertEquals(listOf("renamed.mp3"), changes.songs.map { it.displayName })
        assertEquals(emptyList<Uri>(), changes.gone)
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 3)))
        // The other song is as it was.
        assertEquals("track2.mp3", queue.all().single { it.uri == uri(2) }.displayName)
    }

    @Test
    fun aKnownSongMovedOutOfScopeLeavesTheQueueTheMemoryAndIsReportedGone() {
        firstFill()
        val memory = PipelineMemoryProbe(db)
        memory.remember(uri(1))
        source.generations[primary] = 9
        source.rows[primary] = listOf(row(1, 9, path = "Podcasts/"), row(2, 9, mime = "audio/wav"))
        val changes = index.refresh()
        assertEquals(listOf(uri(1), uri(2)), changes.gone)
        assertEquals(emptyList<Song>(), changes.songs)
        assertNull(queue.state(song(1, 3)))
        assertNull(queue.state(song(2, 4)))
        assertEquals(0, queue.queuedCount())
        assertEquals(0, memory.rows())
        assertEquals(9L, queue.storedGeneration(primary))
    }

    @Test
    fun aSongOutOfScopeThatTheQueueNeverKnewIsNotReportedGone() {
        source.generations[primary] = 5
        source.rows[primary] = listOf(row(1, 3, path = "Podcasts/"), row(2, 3, mime = "audio/wav"))
        assertEquals(IndexChanges(emptyList(), emptyList()), index.refresh())
    }

    @Test
    fun aKnownSongThatIsPendingForNowStaysWhereItIs() {
        firstFill()
        source.generations[primary] = 9
        // Another app is rewriting the file: pending is no move out of scope.
        source.rows[primary] = listOf(row(1, 9, pending = true))
        val changes = index.refresh()
        assertEquals(emptyList<Uri>(), changes.gone)
        assertEquals(QueueState.QUEUED, queue.state(song(1, 3)))
    }

    @Test
    fun aSongThatComesBackIntoScopeIsNewAgain() {
        firstFill()
        source.generations[primary] = 9
        source.rows[primary] = listOf(row(1, 9, path = "Podcasts/"))
        index.refresh()
        source.generations[primary] = 12
        source.rows[primary] = listOf(row(1, 12))
        val changes = index.refresh()
        assertTrue(changes.songs.single().uri == uri(1))
        assertEquals(Origin.NEW, queue.origin(song(1, 3)))
    }

    private fun mine(id: Int, volume: String = primary) =
        Uri.parse("content://media/$volume/audio/media/$id")

    private fun mineSong(id: Int, volume: String = primary) =
        Song(mine(id, volume), "Music/", "track$id.mp3", "audio/mpeg", 1_000L * id, 3)

    private fun queued(vararg ids: Int, volume: String = primary) {
        queue.enqueue(volume, ids.map { mineSong(it, volume) }, 7)
        source.generations[volume] = 7
    }

    @Test
    fun aRowForAFileThatIsGoneLeavesTheQueueInEveryStateAndIsReported() {
        queued(1, 2, 3, 4, 5)
        queue.markDone(mineSong(1))
        queue.markSkipped(mineSong(2))
        queue.markDone(mineSong(3))
        queue.markWaiting(mineSong(4)) // a row that waits for its grant
        source.held = setOf(mine(3))
        val changes = index.refresh()
        assertEquals(setOf(mine(1), mine(2), mine(4), mine(5)), changes.gone.toSet())
        for (id in listOf(1, 2, 4, 5)) assertNull(queue.state(mineSong(id)))
        assertEquals(QueueState.DONE, queue.state(mineSong(3)))
    }

    @Test
    fun theMediaStoreIsAskedAfterThisRefreshHasQueuedItsRows() {
        source.generations[primary] = 7
        source.rows[primary] =
            listOf(
                MediaRow(mine(9), "Music/", "t.mp3", "audio/mpeg", 1, 5, false),
            )
        source.held = setOf(mine(9))
        index.refresh()
        assertEquals(listOf(listOf(mine(9))), source.presentAsked)
        assertEquals(QueueState.QUEUED, queue.state(mineSong(9)))
    }

    @Test
    fun aMediaStoreThatCannotTellEmptiesNothing() {
        queued(1, 2)
        queue.markDone(mineSong(1))
        source.held = null
        assertEquals(emptyList<Uri>(), index.refresh().gone)
        assertEquals(QueueState.DONE, queue.state(mineSong(1)))
        assertEquals(QueueState.QUEUED, queue.state(mineSong(2)))
    }

    @Test
    fun aMediaStoreThatThrowsEmptiesNothingAndTheRefreshStillEnds() {
        queued(1, 2)
        source.presentThrows = SecurityException("no permission")
        assertEquals(emptyList<Uri>(), index.refresh().gone)
        assertEquals(2, queue.all().size)
    }

    @Test
    fun anAnswerThatHoldsNoneOfThemIsTrustedOnlyWhenTheMediaStoreAnswered() {
        queued(1, 2)
        source.held = emptySet()
        assertEquals(setOf(mine(1), mine(2)), index.refresh().gone.toSet())
        assertEquals(0, queue.all().size)
    }

    @Test
    fun aMediaStoreThatHoldsNoneOfManyQueuedSongsIsNotBelieved() {
        // The shape of a store that shows the app nothing (permission, scope, scan): no row goes.
        queued(1, 2, 3, 4, 5, 6)
        queue.markDone(mineSong(1))
        source.held = emptySet()
        assertEquals(emptyList<Uri>(), index.refresh().gone)
        assertEquals(6, queue.all().size)
        assertEquals(QueueState.DONE, queue.state(mineSong(1)))
    }

    @Test
    fun manyGoneAtOnceAreBelievedWhenSomeOfTheQueueIsSeen() {
        // The measured case: most rows gone, some still there.
        queued(1, 2, 3, 4, 5, 6, 7)
        source.held = setOf(mine(7))
        assertEquals(6, index.refresh().gone.size)
        assertEquals(listOf(mine(7)), queue.all().map { it.uri })
    }

    @Test
    fun aRowOfAVolumeThatIsNotMountedStaysAndIsNotAsked() {
        queued(1, volume = primary)
        queue.enqueue(sdCard, listOf(mineSong(2, sdCard)), 7)
        source.held = emptySet()
        index.refresh()
        assertNull(queue.state(mineSong(1)))
        assertEquals(QueueState.QUEUED, queue.state(mineSong(2, sdCard)))
        assertTrue(source.presentAsked.flatten().none { it == mine(2, sdCard) })
    }
}

/** Reads and writes `pipeline`'s rows by their table, as the queue and the memory share a file. */
private class PipelineMemoryProbe(private val db: QueueDatabase) {
    fun remember(uri: Uri) {
        db.writableDatabase.execSQL(
            "INSERT INTO pipeline (uri, size, date_modified, generation_modified, outcome) " +
                "VALUES ('$uri', 1, 2, 3, 'waiting')",
        )
    }

    fun rows(): Int =
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM pipeline", null).use {
            it.moveToFirst()
            it.getInt(0)
        }
}
