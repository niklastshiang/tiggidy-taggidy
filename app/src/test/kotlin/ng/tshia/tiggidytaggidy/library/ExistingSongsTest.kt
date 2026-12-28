package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A media index of [count] songs `track1.mp3` …, all in `Music/`; song `n` was last modified at
 * generation `n`.
 */
private class Tracks(var count: Int) : MediaSource {
    /** Rows that were moved or renamed: id to (folder, name); [touched] ones are reported again. */
    var moved = emptyMap<Int, Pair<String, String>>()
    var touched = emptySet<Int>()

    override fun volumes() = setOf("external_primary")

    override fun generation(volume: String) = count.toLong()

    override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> =
        (1..count)
            .filter { it > (generation ?: 0L) || it in touched }
            .map {
                MediaRow(
                    Uri.parse("content://media/external/audio/media/$it"),
                    moved[it]?.first ?: "Music/",
                    moved[it]?.second ?: "track$it.mp3",
                    "audio/mpeg",
                    1_000L,
                    it.toLong(),
                    false,
                )
            }

    override fun exists(uri: Uri) = true
}

private class Heard : RowListener {
    val calls = mutableListOf<Pair<List<String>, List<String>>>()

    override suspend fun rowsChanged(changed: List<Song>, gone: List<Uri>) {
        calls += changed.map { it.displayName } to gone.map { it.lastPathSegment!! }
    }
}

private object SilentProgress : Progress {
    override fun update(done: Int, total: Int) = Unit

    override fun clear() = Unit
}

/** SPEC-library-existing-songs: the setting, the row listener and the refresh from the app. */
@RunWith(RobolectricTestRunner::class)
class ExistingSongsTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "existing-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue
    private val seen = mutableListOf<String>()
    private val sink = SongSink {
        seen += it.displayName
        SinkResult.DONE
    }

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun run(
        source: MediaSource,
        includeBacklog: Boolean = true,
        rows: RowListener = RowListener.NONE,
        pluggedIn: Boolean = true,
        complete: Boolean = true,
        exists: (Uri) -> Boolean = { true },
        songSink: SongSink = sink,
    ) =
        LibraryRun(
            MediaIndex(source, queue),
            queue,
            songSink,
            exists,
            {
                PermissionState(
                    Requirement.entries.associateWith {
                        complete || it != Requirement.MANAGE_MEDIA
                    },
                    false,
                )
            },
            { pluggedIn },
            { WorkBudget({ 0L }, 60_000L) },
            SilentProgress,
            { includeBacklog },
            rows,
        )

    @Test
    fun theSettingIsOnByDefaultAndRoundTrips() {
        val prefs = context.getSharedPreferences("existing-test", Context.MODE_PRIVATE)
        val store = ExistingSongsStore(prefs)
        assertTrue(store.workOnExisting)
        store.workOnExisting = false
        assertFalse(ExistingSongsStore(prefs).workOnExisting)
        store.workOnExisting = true
        assertTrue(store.workOnExisting)
        assertTrue(existingSongsStore(context).workOnExisting)
    }

    @Test
    fun offHandsOverOnlyNewSongsAndKeepsTheBacklogQueued() = runBlocking {
        val source = Tracks(2)
        run(source, pluggedIn = false).run() // the first fill: two backlog songs
        source.count = 3 // track3 is new
        val outcome = run(source, includeBacklog = false).run()
        assertEquals(RunOutcome.HandedOver(1, StopReason.EMPTY), outcome)
        assertEquals(listOf("track3.mp3"), seen)
        assertEquals(2, queue.queuedCount())
        assertEquals(emptyList<Song>(), queue.next(10, includeBacklog = false))
    }

    @Test
    fun onAgainTheBacklogFollowsTheNewSongs() = runBlocking {
        val source = Tracks(2)
        run(source, pluggedIn = false).run()
        source.count = 3
        run(source, includeBacklog = false).run()
        run(source, includeBacklog = true).run()
        assertEquals(listOf("track3.mp3", "track1.mp3", "track2.mp3"), seen)
        assertEquals(0, queue.queuedCount())
    }

    @Test
    fun theListenerHearsChangedRowsAlsoWhenUnplugged() = runBlocking {
        val heard = Heard()
        run(Tracks(2), rows = heard, pluggedIn = false).run()
        assertEquals(listOf(listOf("track1.mp3", "track2.mp3") to emptyList<String>()), heard.calls)
    }

    @Test
    fun theListenerHearsAMovedSongAsChangedAndOneThatLeftTheScopeAsGone() = runBlocking {
        val heard = Heard()
        val source = Tracks(2)
        run(source, rows = heard, pluggedIn = false).run()
        heard.calls.clear()
        source.moved =
            mapOf(1 to ("Download/" to "renamed.mp3"), 2 to ("Podcasts/" to "track2.mp3"))
        source.count = 4 // a change moves the volume's generation; rows 3 and 4 are new
        source.touched = setOf(1, 2)
        run(source, rows = heard, pluggedIn = false).run()
        assertEquals(
            listOf(listOf("renamed.mp3", "track3.mp3", "track4.mp3") to listOf("2")),
            heard.calls,
        )
        assertEquals(
            listOf("renamed.mp3", "track3.mp3", "track4.mp3"),
            queue.all().map { it.displayName }.sorted(),
        )
    }

    @Test
    fun theListenerHearsNothingWhenNothingChanged() = runBlocking {
        val heard = Heard()
        run(Tracks(0), rows = heard).run()
        assertEquals(emptyList<Pair<List<String>, List<String>>>(), heard.calls)
    }

    @Test
    fun theListenerHearsAGoneSong() = runBlocking {
        val heard = Heard()
        run(Tracks(1), rows = heard, exists = { false }).run()
        assertEquals(
            listOf(
                listOf("track1.mp3") to emptyList(),
                emptyList<String>() to listOf("1"),
            ),
            heard.calls,
        )
        assertEquals(0, queue.queuedCount())
    }

    @Test
    fun aThrowingListenerDoesNotStopTheRun() = runBlocking {
        val failing = RowListener { _, _ -> error("boom") }
        val outcome = run(Tracks(2), rows = failing).run()
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), outcome)
    }

    @Test
    fun aCancelledListenerCancelsTheRun() {
        val cancelling = RowListener { _, _ ->
            throw kotlinx.coroutines.CancellationException("stop")
        }
        val failure = runCatching { runBlocking { run(Tracks(1), rows = cancelling).run() } }
        assertTrue(failure.exceptionOrNull() is kotlinx.coroutines.CancellationException)
    }

    @Test
    fun refreshQueuesAndTellsWithoutHandingOver() = runBlocking {
        val heard = Heard()
        val songs = run(Tracks(2), rows = heard).refresh()
        assertEquals(listOf("track1.mp3", "track2.mp3"), songs?.map { it.displayName })
        assertEquals(2, queue.queuedCount())
        assertEquals(emptyList<String>(), seen)
        assertEquals(1, heard.calls.size)
    }

    @Test
    fun refreshWithoutPermissionDoesNothing() = runBlocking {
        assertNull(run(Tracks(2), complete = false).refresh())
        assertEquals(0, queue.queuedCount())
    }
}
