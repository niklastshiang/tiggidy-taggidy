package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** A library that must not be touched. */
private object Untouched : Library {
    override fun openForReading(song: Song): OpenedSong = error("opened ${song.displayName}")

    override suspend fun write(batch: List<SongResult>): WriteOutcome = error("wrote")
}

private class Recorded : AlignmentNotice {
    val events = mutableListOf<String>()

    override fun aligning(title: String, n: Int, m: Int, uri: String) {
        events += "aligning($title,$n,$m)"
    }

    override fun hearing(title: String, n: Int, m: Int, uri: String) {
        events += "hearing($title,$n,$m)"
    }

    override fun progress(done: Int, total: Int) {
        events += "progress($done,$total)"
    }

    override fun modelProblem(reason: String) {
        events += "model($reason)"
    }

    override fun batteryLow(waiting: Int) {
        events += "batteryLow($waiting)"
    }

    override fun clear() {
        events += "clear"
    }
}

/** SPEC-pipeline, "For app-shell". */
@RunWith(RobolectricTestRunner::class)
class ForAppShellTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "for-app-shell-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: PipelineMemory

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = PipelineMemory(db)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        AlignmentProgress.set(null)
    }

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Download/",
            "song$id.mp3",
            "audio/mpeg",
            180_000L,
            id.toLong(),
        )

    private val stamp = FileStamp(1_000, 1_700_000_000, 42)

    private fun names(songs: List<WaitingSong>) = songs.map { it.song.displayName }

    @Test
    fun newSongsWaitBeforeExistingOnesAndExistingOnesCanBeLeftOut() {
        val queue = SongQueue(db)
        queue.enqueue("external_primary", listOf(song(1), song(2)), 2) // the backlog
        queue.enqueue("external_primary", listOf(song(3)), 3) // new
        memory.remember(song(1).uri, stamp, Memory.Waiting("a"))
        memory.remember(song(2).uri, stamp, Memory.Waiting("b"))
        memory.remember(song(3).uri, stamp, Memory.Waiting("c"))
        assertEquals(listOf("song3.mp3", "song1.mp3", "song2.mp3"), names(memory.waiting()))
        assertEquals(listOf("song3.mp3"), names(memory.waiting(includeBacklog = false)))
    }

    @Test
    fun forgetMakesTheSongNewAndTakesItOffTheWaitingList() {
        SongQueue(db).enqueue("external_primary", listOf(song(1), song(2)), 2)
        memory.remember(song(1).uri, stamp, Memory.Failed)
        memory.remember(song(2).uri, stamp, Memory.Waiting("text"))
        memory.forget(song(1).uri)
        memory.forget(song(2).uri)
        memory.forget(song(9).uri) // unknown: nothing happens
        assertEquals(Memory.New, memory.recall(song(1).uri, stamp))
        assertEquals(Memory.New, memory.recall(song(2).uri, stamp))
        assertEquals(emptyList<WaitingSong>(), memory.waiting())
    }

    @Test
    fun withLyricsDroppedTheSongIsSkippedUntouched() = runBlocking {
        var asked = 0
        val pipeline =
            Pipeline(
                gated(Untouched),
                { _, _, _, _, _ -> error("asked LRCLIB").also { asked++ } },
                memory,
                lyricsWanted = { false },
            )
        assertEquals(SinkResult.SKIPPED, pipeline.process(song(1)))
        assertEquals(0, asked)
    }

    @Test
    fun withLyricsDroppedTheServiceDoesNotStart() {
        var starts = 0
        val notice =
            object : BatteryNotice {
                override fun show(waiting: Int, forGenre: Int) = Unit

                override fun clear() = Unit
            }
        val step =
            AfterRun(
                BatteryCheck({ 2 }, { true }, notice),
                { true },
                { true },
                { starts++ },
                lyricsWanted = { false },
            )
        assertFalse(step.run())
        assertEquals(0, starts)
    }

    @Test
    fun thePublishingNoticePublishesAndPassesEverythingOn() {
        val inner = Recorded()
        val notice = PublishingNotice(inner)
        assertNull(AlignmentProgress.now.value)
        notice.aligning("Song", 1, 3, "content://song/1")
        assertEquals(
            AligningNow("Song", 1, 3, 0, 0, "content://song/1"),
            AlignmentProgress.now.value,
        )
        notice.progress(4, 10)
        assertEquals(
            AligningNow("Song", 1, 3, 4, 10, "content://song/1"),
            AlignmentProgress.now.value,
        )
        notice.modelProblem("missing")
        notice.batteryLow(2)
        notice.clear()
        assertNull(AlignmentProgress.now.value)
        notice.progress(1, 2) // after clear: nothing to update
        assertNull(AlignmentProgress.now.value)
        assertEquals(
            listOf(
                "aligning(Song,1,3)",
                "progress(4,10)",
                "model(missing)",
                "batteryLow(2)",
                "clear",
                "progress(1,2)",
            ),
            inner.events,
        )
    }

    @Test
    fun hearingPublishesItsKind() {
        val inner = Recorded()
        val notice = PublishingNotice(inner)
        notice.aligning("Song", 1, 3, "content://song/1")
        assertEquals(AligningKind.ALIGNING, AlignmentProgress.now.value?.kind)
        notice.hearing("Other", 2, 3, "content://song/2")
        assertEquals(
            AligningNow("Other", 2, 3, 0, 0, "content://song/2", AligningKind.HEARING),
            AlignmentProgress.now.value,
        )
        // The numbers that follow keep the kind of the song they are for.
        notice.progress(1, 2)
        assertEquals(
            AligningNow("Other", 2, 3, 1, 2, "content://song/2", AligningKind.HEARING),
            AlignmentProgress.now.value,
        )
        assertEquals(
            listOf("aligning(Song,1,3)", "hearing(Other,2,3)", "progress(1,2)"),
            inner.events,
        )
        notice.clear()
        assertNull(AlignmentProgress.now.value)
    }
}
