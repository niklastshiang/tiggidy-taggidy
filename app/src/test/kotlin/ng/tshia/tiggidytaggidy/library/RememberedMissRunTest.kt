package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.pipeline.Pipeline
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.gated
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class RememberedMissRunTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val queue = SongQueue(db)
    private val memory = PipelineMemory(db)
    private val asked = mutableListOf<String>()

    private val source =
        object : MediaSource {
            override fun volumes() = setOf("external_primary")

            override fun generation(volume: String) = 10L

            override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> =
                if (generation != null && generation >= 10L) emptyList()
                else
                    (1..8).map {
                        MediaRow(
                            TestRows.uri(it),
                            "Music/",
                            "song$it.mp3",
                            "audio/mpeg",
                            1L,
                            it.toLong(),
                            false,
                        )
                    }

            override fun exists(uri: Uri) = true
        }

    private val files =
        object : Library {
            override fun openForReading(song: Song): OpenedSong {
                val file = File(folder.root, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
                return OpenedSong(
                    song,
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
                    TestRows.stamp,
                )
            }

            override suspend fun write(batch: List<SongResult>): WriteOutcome =
                error("nothing may be written")
        }

    private val details =
        SongDetails(
            tags = SongTags("Song", "Band", null, null, 200_000u, LyricsState(null, null, false)),
            albumArtist = null,
            year = null,
            trackNumber = null,
            genre = null,
            mood = null,
            bpm = null,
            cover = null,
            explicit = false,
            file = FileFacts(Codec.MP3, 128u, 44_100u, null, 2u),
        )

    private val pipeline by lazy {
        Pipeline(
            gated(
                files,
                { WriteMode.MANUAL },
                db,
                Suggestions(db, File(folder.root, "suggestions")),
            ),
            { title, _, _, _, _ ->
                asked += title.orEmpty()
                LookupResult.Answer(Found.NotFound)
            },
            memory,
            readTags = { details.tags },
            today = { today },
            lyricsWanted = { lyrics },
        )
    }

    private val progress = ProgressLog()

    private var more: List<Uri> = emptyList()

    private fun runWith(moreToDo: List<Uri>): LibraryRun {
        more = moreToDo
        return run()
    }

    private fun run() =
        LibraryRun(
            MediaIndex(source, queue),
            queue,
            pipeline,
            source::exists,
            { PermissionState(Requirement.entries.associateWith { true }, false) },
            { true },
            { WorkBudget({ 0L }, 60_000L) },
            progress,
            moreToDo = { more },
            notDue = { memory.notDue(today, lyrics) },
            leftAlone = { memory.leftAlone() },
        )

    private var today = 20_000L

    private var lyrics = true

    private val index = SongIndex(db)

    private fun remember(vararg ids: Int, memory: Memory) {
        for (id in ids) this.memory.remember(TestRows.uri(id), TestRows.stamp, memory)
    }

    private fun indexed() {
        for (id in 1..8) index.put(TestRows.bare(id).copy(origin = Origin.NEW))
    }

    @After fun tearDown() = db.close()

    @Before fun open() = indexed()

    @Test
    fun songsWhoseRememberedMissIsNotDueAreNoWorkAndNoPartOfAnyRun() = runBlocking {
        run().run()
        assertEquals(8, asked.size)
        progress.events.clear()
        // Six songs found nothing yesterday, two failed before: none of them is due.
        remember(1, 2, 3, 4, 5, 6, memory = Memory.NoLyrics(1u, 19_999L))
        remember(7, 8, memory = Memory.Failed)
        val outcome = run().run()
        assertEquals(RunOutcome.HandedOver(0, StopReason.EMPTY), outcome)
        assertEquals("nothing is asked again", 8, asked.size)
        assertEquals(
            "no song is taken or counted",
            emptyList<String>(),
            progress.events.filter { it.startsWith("update") },
        )
        assertEquals(0, queue.toHandOver())
        assertEquals(0, songsLeftNow(context, db).queued)
    }

    @Test
    fun aMissComesBackWhenItsDayIsHere() = runBlocking {
        run().run()
        remember(1, 2, memory = Memory.NoLyrics(1u, 19_999L))
        run().run()
        assertEquals(8, asked.size)
        asked.clear()
        today = 19_999L + 7
        run().run()
        assertEquals(listOf("Song", "Song"), asked)
    }

    @Test
    fun aSongWithOtherWorkIsKeptEvenWhenItsMissIsNotDue() = runBlocking {
        run().run()
        remember(1, memory = Memory.NoLyrics(1u, 19_999L))
        val outcome = runWith(moreToDo = listOf(TestRows.uri(1))).run()
        assertEquals(RunOutcome.HandedOver(0, StopReason.EMPTY), outcome)
        assertEquals(1, progress.events.count { it == "update(1,1)" })
    }

    private fun updates() = progress.events.filter { it.startsWith("update") }

    /** Every song has lyrics that only the service can go on with (SPEC-why-again 1). */
    private fun lyricsWaitForTheService() {
        remember(1, 2, 3, 6, 7, 8, memory = Memory.Waiting("la la"))
        remember(4, 5, memory = Memory.WaitingOther("la la", 1u))
        for (id in listOf(5, 6)) {
            val lines = listOf(TimedLine(1_000u, "la la"))
            assertTrue(memory.keepAligned(TestRows.uri(id), TestRows.stamp, lines))
        }
    }

    @Test
    fun songsWhoseLyricsWaitForTheirTimesAreNoPartOfAnyRun() = runBlocking {
        run().run()
        lyricsWaitForTheService()
        progress.events.clear()
        assertEquals(RunOutcome.HandedOver(0, StopReason.EMPTY), run().run())
        assertEquals("no song is taken or counted", emptyList<String>(), updates())
        assertEquals(0, queue.toHandOver())
        assertEquals("the service still has them all", 8, memory.toAlign())
    }

    @Test
    fun aSongThatWaitsForItsTimesIsWorkAgainWithOtherWorkOrWhenItsFileChanged() = runBlocking {
        run().run()
        lyricsWaitForTheService()
        index.put(TestRows.bare(2).copy(stamp = TestRows.stamp.copy(size = 7)))
        progress.events.clear()
        runWith(moreToDo = listOf(TestRows.uri(1))).run()
        assertEquals("update(0,2)", updates().first())
        assertEquals("update(2,2)", updates().last())
    }

    @Test
    fun withoutLyricsOnTheBarNoSongComesBackForThemAndEveryOneDoesOnceTheyAre() = runBlocking {
        lyrics = false
        run().run()
        progress.events.clear()
        run().run()
        assertEquals(emptyList<String>(), updates())
        lyrics = true
        run().run()
        assertEquals(8, asked.size)
    }

    @Test
    fun anAttemptThatThrewIsMadeAgainWithoutLyricsOnTheBar() {
        memory.beginAttempt(TestRows.uri(1), TestRows.stamp)
        assertEquals(
            (2..8).map(TestRows::uri).toSet(),
            memory.notDue(today, lyricsWanted = false),
        )
    }

    @Test
    fun aMissIsDueOnItsDayAndNotBeforeNorAfterTheThird() {
        remember(1, memory = Memory.NoLyrics(1u, today - 7))
        remember(2, memory = Memory.NoLyrics(1u, today - 6))
        remember(3, memory = Memory.NoLyrics(2u, today - 30))
        remember(4, memory = Memory.NoLyrics(3u, today - 300))
        remember(5, memory = Memory.Failed)
        assertEquals(setOf(TestRows.uri(1), TestRows.uri(3)), memory.missesDue(today))
    }
}

/** Review fix F15 (SPEC-status): a song the job leaves alone is no work, whatever else is due. */
@RunWith(RobolectricTestRunner::class)
class LeftAloneRunTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val queue = SongQueue(db)
    private val memory = PipelineMemory(db)
    private val index = SongIndex(db)
    private val asked = mutableListOf<String>()
    private val progress = ProgressLog()
    private var more: List<Uri> = emptyList()
    private var waits: Set<Uri> = emptySet()

    private val source =
        object : MediaSource {
            override fun volumes() = setOf("external_primary")

            override fun generation(volume: String) = 10L

            override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> =
                if (generation != null && generation >= 10L) emptyList()
                else
                    (1..5).map {
                        MediaRow(
                            TestRows.uri(it),
                            "Music/",
                            "song$it.mp3",
                            "audio/mpeg",
                            1L,
                            it.toLong(),
                            false,
                        )
                    }

            override fun exists(uri: Uri) = true
        }

    private val files =
        object : Library {
            override fun openForReading(song: Song): OpenedSong {
                val file = File(folder.root, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
                return OpenedSong(
                    song,
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
                    TestRows.stamp,
                )
            }

            override suspend fun write(batch: List<SongResult>): WriteOutcome =
                error("nothing may be written")
        }

    private val details =
        SongDetails(
            tags = SongTags("Song", "Band", null, null, 200_000u, LyricsState(null, null, false)),
            albumArtist = null,
            year = null,
            trackNumber = null,
            genre = null,
            mood = null,
            bpm = null,
            cover = null,
            explicit = false,
            file = FileFacts(Codec.MP3, 128u, 44_100u, null, 2u),
        )

    private val pipeline by lazy {
        Pipeline(
            gated(
                files,
                { WriteMode.MANUAL },
                db,
                Suggestions(db, File(folder.root, "suggestions")),
            ),
            { title, _, _, _, _ ->
                asked += title.orEmpty()
                LookupResult.Answer(Found.NotFound)
            },
            memory,
            readTags = { details.tags },
            today = { 20_000L },
        )
    }

    private fun run() =
        LibraryRun(
            MediaIndex(source, queue),
            queue,
            { song -> if (song.uri in waits) SinkResult.WAITS else pipeline.process(song) },
            source::exists,
            { PermissionState(Requirement.entries.associateWith { true }, false) },
            { true },
            { WorkBudget({ 0L }, 60_000L) },
            progress,
            moreToDo = { more },
            notDue = { memory.notDue(20_000L) },
            leftAlone = { memory.leftAlone() },
        )

    private fun song(id: Int) = queue.all().first { it.uri == TestRows.uri(id) }

    @Before
    fun open() {
        for (id in 1..5) index.put(TestRows.bare(id).copy(origin = Origin.NEW))
    }

    @After fun tearDown() = db.close()

    private fun firstRun() = runBlocking {
        run().run()
        progress.events.clear()
        asked.clear()
    }

    private fun updates() = progress.events.filter { it.startsWith("update") }

    @Test
    fun aFailedSongWithOtherWorkIsNotTakenCountedOrEndedAgain() = runBlocking {
        firstRun()
        memory.remember(TestRows.uri(4), TestRows.stamp, Memory.Failed)
        memory.remember(TestRows.uri(5), TestRows.stamp, Memory.Failed)
        more = listOf(TestRows.uri(4), TestRows.uri(5))
        val outcome = run().run()
        assertEquals(RunOutcome.HandedOver(0, StopReason.EMPTY), outcome)
        assertEquals(emptyList<String>(), updates())
        assertEquals(0, queue.toHandOver())
        assertEquals(QueueState.SKIPPED, queue.state(song(4)))
    }

    @Test
    fun aSongTheOwnerTookBackIsNotTakenAgainWhenItIsDoneAndHasOtherWork() = runBlocking {
        firstRun()
        queue.markDone(song(3))
        memory.rememberTakenBack(TestRows.uri(3), TestRows.stamp)
        more = listOf(TestRows.uri(3))
        run().run()
        assertEquals(emptyList<String>(), updates())
        assertEquals(QueueState.DONE, queue.state(song(3)))
    }

    @Test
    fun aQueuedSongThatFailedBeforeIsNoWorkEither() = runBlocking {
        firstRun()
        queue.requeue(song(2))
        memory.remember(TestRows.uri(2), TestRows.stamp, Memory.Failed)
        run().run()
        assertEquals(emptyList<String>(), updates())
        assertEquals(QueueState.SKIPPED, queue.state(song(2)))
        assertEquals(0, queue.toHandOver())
    }

    @Test
    fun aChangedFileIsWorkAgain() = runBlocking {
        firstRun()
        memory.remember(TestRows.uri(1), TestRows.stamp, Memory.Failed)
        more = listOf(TestRows.uri(1))
        run().run()
        assertEquals(emptyList<String>(), updates())
        // The file changed: the index has another stamp than the memory.
        index.put(
            TestRows.bare(1).copy(origin = Origin.NEW, stamp = FileStamp(2_000, 1_700_000_100, 43)),
        )
        run().run()
        assertEquals(listOf("update(0,1)", "update(1,1)"), updates())
    }

    @Test
    fun theLastValueBeforeTheEndIsTheFullCountWhateverEnded() = runBlocking {
        waits = setOf(TestRows.uri(2))
        memory.remember(TestRows.uri(4), TestRows.stamp, Memory.Failed)
        more = listOf(TestRows.uri(4))
        val outcome = run().run()
        // Song 2 waits for a grant and leaves the work; song 4 is left alone: three songs ended.
        assertEquals(RunOutcome.HandedOver(0, StopReason.EMPTY), outcome)
        assertEquals("update(3,3)", updates().last())
        for (event in updates()) {
            val (x, y) =
                event.removePrefix("update(").removeSuffix(")").split(",").map(String::toInt)
            assertTrue("$event: x is never more than y", x <= y)
        }
        assertEquals("clear", progress.events.last())
    }
}

private class ProgressLog : Progress {
    val events = mutableListOf<String>()

    override fun looking(done: Int, handsOver: Boolean) {
        events += "looking($done,$handsOver)"
    }

    override fun update(done: Int, total: Int) {
        events += "update($done,$total)"
    }

    override fun clear() {
        events += "clear"
    }
}
