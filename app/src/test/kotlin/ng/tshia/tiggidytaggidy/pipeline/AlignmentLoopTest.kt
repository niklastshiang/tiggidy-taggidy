package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import ng.tshia.tiggidytaggidy.core.Aligned
import ng.tshia.tiggidytaggidy.core.AlignedLine
import ng.tshia.tiggidytaggidy.core.GenreException
import ng.tshia.tiggidytaggidy.core.LyricsException
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.ManageMediaPhone
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Restarts
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.appGrantTaker
import ng.tshia.tiggidytaggidy.library.guardOver
import ng.tshia.tiggidytaggidy.lyrics.CancelHandle
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.ModelStore
import ng.tshia.tiggidytaggidy.shell.owner.AppOpen
import ng.tshia.tiggidytaggidy.shell.owner.GrantPass
import ng.tshia.tiggidytaggidy.shell.owner.SongsWaitingForTheApp
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLog

private val STAMP = FileStamp(10, 20, 30)
private const val DAY = 20_000L

private class Files(private val folder: File) : Library {
    var stamp = STAMP
    var openFails = false
    var outcome = WriteResult.WRITTEN
    var writeFails: Exception? = null
    val batches = mutableListOf<SongResult>()

    override fun openForReading(song: Song): OpenedSong {
        check(!openFails) { "gone" }
        val file = File(folder, song.displayName).apply { writeBytes(byteArrayOf(1)) }
        return OpenedSong(
            song,
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
            stamp,
        )
    }

    override suspend fun write(batch: List<SongResult>): WriteOutcome {
        batches += batch
        writeFails?.let { throw it }
        meanwhile()
        val uri = batch.single().song.uri
        val restored = stampAfterRestore
        val written = stampAfterWrite
        if (outcome == WriteResult.WRITTEN && written != null) {
            stamp = written
            return WriteOutcome(mapOf(uri to outcome), after = mapOf(uri to written))
        }
        if (outcome != WriteResult.WRITTEN && restored != null) {
            return WriteOutcome(mapOf(uri to outcome), after = mapOf(uri to restored))
        }
        return WriteOutcome(mapOf(uri to outcome))
    }

    /** What happens while the file is written. */
    var meanwhile: suspend () -> Unit = {}

    /** The stamp the file has after a write that went through; null: it does not move. */
    var stampAfterWrite: FileStamp? = null

    /** The stamp the file has after the copy went back over it; null: it does not move. */
    var stampAfterRestore: FileStamp? = null
}

private class Notices : AlignmentNotice {
    val calls = mutableListOf<String>()
    val uris = mutableListOf<String>()

    override fun aligning(title: String, n: Int, m: Int, uri: String) {
        calls += "aligning $title $n/$m"
        uris += uri
    }

    override fun hearing(title: String, n: Int, m: Int, uri: String) {
        calls += "hearing $title $n/$m"
        uris += uri
    }

    override fun progress(done: Int, total: Int) {
        calls += "progress $done/$total"
    }

    override fun modelProblem(reason: String) {
        calls += "model $reason"
    }

    override fun batteryLow(waiting: Int) {
        calls += "batteryLow $waiting"
    }

    override fun clear() {
        calls += "clear"
    }
}

@RunWith(RobolectricTestRunner::class)
class AlignmentLoopTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "loop-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: PipelineMemory
    private lateinit var files: Files
    private val notices = Notices()
    private val cancel = CancelHandle()
    private var plugged = mutableListOf(true, true, true, true)
    private val aligned = mutableListOf<String>()
    private var failure: Exception? = null
    private var library: Library? = null

    private var result =
        Aligned(listOf(AlignedLine("one", 1_000u, 0.9), AlignedLine("two", null, 0.1)), 0.5f)
    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(null, "two"))

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = PipelineMemory(db)
        files = Files(folder.root)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Download/",
            "song$id.mp3",
            "audio/mpeg",
            1,
            id.toLong(),
        )

    private fun waiting(vararg ids: Int) {
        SongQueue(db).enqueue("external_primary", ids.map(::song), 10)
        ids.forEach { memory.remember(song(it).uri, STAMP, Memory.Waiting("text $it")) }
    }

    private var level = mutableListOf<Int>()
    private val levelsRead = mutableListOf<Int>()

    private var backlog = true

    private var titles: Map<String, String> = emptyMap()

    @Test
    fun theNoticeNamesTheSongsTitleAndTheFileOnlyWhenThereIsNone() {
        // Owner, 2026-12-04: the progress card named the file, the row below it the song.
        waiting(1, 2, 3)
        titles = mapOf(song(1).uri.toString() to "Let It In", song(2).uri.toString() to " ")
        run()
        assertEquals(
            listOf("aligning Let It In 1/3", "aligning song2 2/3", "aligning song3 3/3"),
            notices.calls.filter { it.startsWith("aligning") },
        )
    }

    @Test
    fun theNoticeNamesTheSongBeingAlignedByItsUri() {
        // SPEC-expressive-look, 6: the song's own screen shows that it is the one being aligned.
        waiting(1, 2)
        run()
        assertEquals(listOf(song(1).uri.toString(), song(2).uri.toString()), notices.uris)
    }

    private fun run(manual: Boolean = false, onAlign: (String) -> Unit = {}): LoopEnd =
        runBlocking {
            loop(manual, onAlign).run()
        }

    private var genre: GenreHearing? = null
    private var alignWanted = true
    private var note: String? = null
    private var mode = WriteMode.AUTOMATIC

    /** The songs the app may write to now; null: every song (the system's answer, per song). */
    private var granted: Set<Uri>? = null
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }

    private fun loop(manual: Boolean = false, onAlign: (String) -> Unit = {}) =
        AlignmentLoop(
            gated(
                library ?: files,
                { mode },
                db,
                suggestions,
                grants = { song -> granted?.contains(song.uri) ?: true },
            ),
            memory,
            { fd, hint, text, progress, _ ->
                check(fd >= 0 && hint == "audio/mpeg")
                aligned += text
                onAlign(text)
                progress.step(1u, 2u)
                note?.let(progress::note)
                failure?.let { throw it }
                result
            },
            { plugged.removeFirstOrNull() ?: true },
            notices,
            cancel,
            { DAY },
            includeBacklog = { backlog },
            batteryPercent = {
                (level.removeFirstOrNull() ?: 100).also { levelsRead += it }
            },
            manual = manual,
            titleOf = { titles[it.uri.toString()] },
            genre = genre,
            alignWanted = { alignWanted },
            restarts = Restarts(SongQueue(db), forgetForRestart(context, db)),
            ownTexts = own,
        )

    private val pasted by lazy { OwnersLyrics(db) }
    private val ownWritten = mutableListOf<Pair<String, List<TimedLine>>>()
    private var noRoom = false

    /** The real rows; only the write is a fake. */
    private val own =
        object : OwnTexts {
            override fun waiting() = pasted.waiting()

            override fun has(song: Song) = pasted.has(song.uri)

            override fun begin(own: OwnTextSong) = pasted.beginAttempt(own.song.uri, own.text)

            override fun end(own: OwnTextSong) = pasted.endAttempt(own.song.uri, own.text)

            override fun settle(own: OwnTextSong, state: OwnTextState) =
                pasted.settle(own.song.uri, own.text, state)

            override suspend fun write(
                own: OwnTextSong,
                stamp: FileStamp,
                lines: List<TimedLine>,
            ): Boolean {
                assertEquals(files.stamp, stamp)
                if (!noRoom) {
                    ownWritten += own.text to lines
                    pasted.written(own.song.uri, own.text)
                }
                return noRoom
            }
        }

    private fun paste(id: Int, text: String) {
        SongQueue(db).enqueue("external_primary", listOf(song(id)), 10)
        pasted.save(song(id).uri, text)
    }

    @Test
    fun theOwnersTextIsTimedFirstAlsoWhileThePhoneIsUnplugged() {
        waiting(1)
        paste(2, "his")
        plugged = mutableListOf(false, false)
        assertEquals(LoopEnd.UNPLUGGED, run())
        assertEquals(listOf("his"), aligned)
        assertEquals(listOf("his" to lines), ownWritten)
        assertEquals(null, pasted.of(song(2).uri))
        assertEquals(emptyList<SongResult>(), files.batches)
    }

    @Test
    fun theOwnersTextWaitsWhenTheChargeIsLowAndGoesOnPluggedIn() {
        paste(1, "his")
        plugged = mutableListOf(false)
        level = mutableListOf(20)
        assertEquals(LoopEnd.BATTERY_LOW, run())
        assertTrue("batteryLow 1" in notices.calls)
        assertEquals(emptyList<String>(), aligned)
        level = mutableListOf(20)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(listOf("his"), aligned)
    }

    @Test
    fun timesHeBroughtAlongAreTakenWithoutTheModel() {
        paste(1, "[00:01.00] one\n[00:02.50] two")
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(emptyList<String>(), aligned)
        assertEquals(
            listOf(TimedLine(1_000u, "one"), TimedLine(2_500u, "two")),
            ownWritten.single().second,
        )
    }

    @Test
    fun aTextOfHisThatCannotBeTimedIsKeptAndSaysWhy() {
        val table =
            listOf(
                Triple(LyricsException.LowAgreement(), OwnTextState.MISFIT, LoopEnd.EMPTY),
                Triple(LyricsException.LowConfidence(), OwnTextState.MISFIT, LoopEnd.EMPTY),
                Triple(LyricsException.NoText(), OwnTextState.CANNOT, LoopEnd.EMPTY),
                Triple(LyricsException.TooLong(), OwnTextState.CANNOT, LoopEnd.EMPTY),
                Triple(LyricsException.Audio("bad"), OwnTextState.CANNOT, LoopEnd.EMPTY),
                Triple(LyricsException.Model("gone"), OwnTextState.WAITING, LoopEnd.MODEL),
                Triple(LyricsException.Cancelled(), OwnTextState.WAITING, LoopEnd.CANCELLED),
            )
        for ((error, state, end) in table) {
            paste(1, "his")
            failure = error
            val case = error.javaClass.simpleName
            assertEquals(case, end, run())
            assertEquals(case, OwnText("his", state), pasted.of(song(1).uri))
        }
        assertEquals(emptyList<Any>(), ownWritten)
    }

    @Test
    fun aTextOfHisThatBreaksTheModelEveryTimeIsTriedThreeTimes() {
        paste(1, "his")
        failure = IllegalStateException("broken")
        repeat(3) {
            run()
            assertEquals(OwnTextState.WAITING, pasted.of(song(1).uri)?.state)
        }
        run()
        assertEquals(3, aligned.size)
        assertEquals(OwnText("his", OwnTextState.CANNOT), pasted.of(song(1).uri))
    }

    @Test
    fun withoutRoomForTheSafetyCopyTheLoopEndsAndHisTextWaits() {
        paste(1, "his")
        paste(2, "his too")
        noRoom = true
        assertEquals(LoopEnd.NOT_READY, run())
        assertEquals(listOf("his"), aligned)
        assertEquals(2, pasted.waiting().size)
    }

    @Test
    fun aTextPastedWhileTheAppsOwnIsAlignedIsTheOneThatIsWritten() {
        waiting(1)
        var first = true
        assertEquals(
            LoopEnd.EMPTY,
            run(
                onAlign = {
                    if (first) paste(1, "his")
                    first = false
                },
            ),
        )
        assertEquals(emptyList<SongResult>(), files.batches)
        assertEquals(listOf("text 1", "his"), aligned)
        assertEquals(listOf("his" to lines), ownWritten)
    }

    @Test
    fun aMissOfTheAppsTextIsNotRememberedOverTheTextHePastedMeanwhile() {
        waiting(1)
        failure = LyricsException.LowAgreement()
        run(onAlign = { if (it == "text 1") paste(1, "his") })
        assertEquals(Memory.New, recall(1))
        assertEquals(OwnText("his", OwnTextState.MISFIT), pasted.of(song(1).uri))
    }

    private fun recall(id: Int) = memory.recall(song(id).uri, STAMP)

    /** What the owner's tap does to a song's memory and place: forgets, and queues (counted). */
    private fun ownerStartsOver(id: Int) {
        db.writableDatabase.beginTransaction()
        try {
            memory.forget(song(id).uri)
            SongQueue(db).requeueIn(db.writableDatabase, song(id).uri)
            db.writableDatabase.setTransactionSuccessful()
        } finally {
            db.writableDatabase.endTransaction()
        }
    }

    @Test
    fun aTapThatComesWhileTheServiceAlignsASongIsNotUndoneByWhatTheServiceRemembersAfterIt() {
        waiting(1)
        failure = LyricsException.NoText()
        assertEquals(LoopEnd.EMPTY, run(onAlign = { ownerStartsOver(1) }))
        // The "nothing found" the loop stored for the file as it was is not put back over what
        // the tap forgot: the next look starts from nothing.
        assertEquals(Memory.New, recall(1))
        assertEquals(1, SongQueue(db).requeues(song(1).uri))
    }

    @Test
    fun aSongNoTapTouchedKeepsWhatTheServiceRemembers() {
        waiting(1)
        failure = LyricsException.NoText()
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.NoLyrics(1u, DAY), recall(1))
    }

    private fun waitingOther(misses: UInt, agreement: Float) {
        SongQueue(db).enqueue("external_primary", listOf(song(1)), 10)
        memory.remember(song(1).uri, STAMP, Memory.WaitingOther("text 1", misses))
        result = Aligned(result.lines, agreement)
    }

    @Test
    fun theTextOfAnotherVersionThatFitsIsWritten() {
        waitingOther(1u, 0.6f)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(formatLrc(lines), files.batches.single().lrc)
        assertEquals(Memory.New, recall(1))
    }

    @Test
    fun theTextOfAnotherVersionBelowItsFloorIsAMissMoreAndNotWritten() {
        // 0.59 would do for a text of the song itself (SPEC-lyrics-wider-search 5, 6).
        waitingOther(1u, 0.59f)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(emptyList<SongResult>(), files.batches)
        assertEquals(Memory.NoLyrics(2u, DAY), recall(1))
    }

    @Test
    fun theTextOfAnotherVersionThatDoesNotFitAtAllKeepsTheCountToo() {
        waitingOther(0u, 1f)
        failure = LyricsException.LowAgreement()
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.NoLyrics(1u, DAY), recall(1))
    }

    @Test
    fun nothingWaitingEndsAtOnce() {
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(listOf("clear"), notices.calls)
    }

    @Test
    fun waitingSongsAreAlignedOneAtATimeAndWrittenWithTheirUntimedLines() {
        waiting(1, 2)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(listOf("text 1", "text 2"), aligned)
        assertEquals(listOf(song(1), song(2)), files.batches.map { it.song })
        assertEquals(formatLrc(lines), files.batches.first().lrc)
        assertEquals(STAMP, files.batches.first().stamp)
        assertEquals(Memory.New, recall(1))
        assertEquals(emptyList<WaitingSong>(), memory.waiting())
        assertEquals(
            listOf(
                "aligning song1 1/2",
                "progress 1/2",
                "aligning song2 2/2",
                "progress 1/2",
                "clear",
            ),
            notices.calls,
        )
    }

    @Test
    fun aNoteOfTheCoreReachesTheLog() {
        waiting(1)
        note = "cores: 2 threads on CPUs 4,5 (mask 30)"
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(
            1,
            ShadowLog.getLogsForTag("TiggidyPipeline").count { it.msg == note },
        )
    }

    @Test
    fun everyFinishedSongTellsTheOpenScreens() {
        waiting(1, 2)
        var ended = 0
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { RunSignal.ended.collect { ended++ } }
        run()
        scope.cancel()
        assertEquals(2, ended)
    }

    @Test
    fun unpluggingStopsBetweenSongs() {
        waiting(1, 2)
        plugged = mutableListOf(true, false)
        assertEquals(LoopEnd.UNPLUGGED, run())
        assertEquals(listOf("text 1"), aligned)
        assertEquals(Memory.Waiting("text 2"), recall(2))
    }

    @Test
    fun anAutomaticLoopNeverLooksAtTheChargeAndStopsWhenUnplugged() {
        waiting(1, 2)
        plugged = mutableListOf(true, false)
        assertEquals(LoopEnd.UNPLUGGED, run(manual = false))
        assertEquals(emptyList<Int>(), levelsRead)
        assertEquals(listOf("text 1"), aligned)
    }

    @Test
    fun aManualLoopGoesOnUnpluggedUntilNoSongWaits() {
        waiting(1, 2, 3)
        plugged = mutableListOf(false, false, false, false)
        level = mutableListOf(80, 79, 78, 77)
        assertEquals(LoopEnd.EMPTY, run(manual = true))
        assertEquals(listOf("text 1", "text 2", "text 3"), aligned)
        assertEquals(emptyList<WaitingSong>(), memory.waiting())
        // The charge is read before each song, and once more before the loop sees nothing waits.
        assertEquals(listOf(80, 79, 78, 77), levelsRead)
    }

    @Test
    fun aManualLoopStopsBeforeASongWhenTheChargeIsTwentyOrLessAndUnplugged() {
        waiting(1, 2, 3)
        plugged = mutableListOf(false, false, false)
        level = mutableListOf(21, 20)
        assertEquals(LoopEnd.BATTERY_LOW, run(manual = true))
        assertEquals(listOf("text 1"), aligned)
        assertEquals(Memory.Waiting("text 2"), recall(2))
        assertEquals(Memory.Waiting("text 3"), recall(3))
        assertEquals(listOf("batteryLow 2", "clear"), notices.calls.takeLast(2))
    }

    @Test
    fun theLowBatteryNoticeCountsOnlyTheSongsThatStillWait() {
        waiting(1, 2, 3)
        plugged = mutableListOf(false, false)
        level = mutableListOf(50, 10)
        assertEquals(LoopEnd.BATTERY_LOW, run(manual = true))
        assertEquals(1, notices.calls.count { it.startsWith("batteryLow") })
        assertEquals("batteryLow 2", notices.calls.single { it.startsWith("batteryLow") })
    }

    @Test
    fun noOtherEndRaisesTheLowBatteryNotice() {
        waiting(1)
        assertEquals(LoopEnd.EMPTY, run(manual = true))
        waiting(2)
        plugged = mutableListOf(false)
        assertEquals(LoopEnd.UNPLUGGED, run(manual = false))
        assertEquals(0, notices.calls.count { it.startsWith("batteryLow") })
    }

    @Test
    fun aManualLoopThatStartsWithALowChargeAlignsNothing() {
        waiting(1)
        plugged = mutableListOf(false)
        level = mutableListOf(5)
        assertEquals(LoopEnd.BATTERY_LOW, run(manual = true))
        assertEquals(emptyList<String>(), aligned)
    }

    @Test
    fun pluggedInTheChargeDoesNotMatterAndIsNotRead() {
        waiting(1, 2)
        plugged = mutableListOf(true, true, true)
        level = mutableListOf(3, 3, 3)
        assertEquals(LoopEnd.EMPTY, run(manual = true))
        assertEquals(listOf("text 1", "text 2"), aligned)
        assertEquals(emptyList<Int>(), levelsRead)
    }

    @Test
    fun aManualLoopStillStopsOnCancel() {
        waiting(1, 2)
        plugged = mutableListOf(false, false)
        assertEquals(LoopEnd.CANCELLED, run(manual = true) { cancel.cancel() })
        assertEquals(listOf("text 1"), aligned)
    }

    @Test
    fun aSongThatGetsItsTextDuringTheRunIsAlignedInTheSameManualRunUnplugged() {
        waiting(1)
        plugged = mutableListOf(false, false, false)
        // While song 1 is aligned, the job's lookups hand song 2 over as waiting.
        val end =
            run(manual = true) { text ->
                if (text == "text 1") waiting(2)
            }
        assertEquals(LoopEnd.EMPTY, end)
        assertEquals(listOf("text 1", "text 2"), aligned)
    }

    @Test
    fun cancelStopsBeforeTheNextSong() {
        waiting(1)
        cancel.cancel()
        assertEquals(LoopEnd.CANCELLED, run())
        assertEquals(emptyList<String>(), aligned)
    }

    @Test
    fun aChangedFileIsHandedBackToTheJob() {
        waiting(1)
        files.stamp = STAMP.copy(size = 11)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(emptyList<String>(), aligned)
        assertEquals(Memory.New, recall(1))
    }

    @Test
    fun aSongThatCannotBeOpenedStaysWaitingAndIsTriedOncePerLoop() {
        waiting(1)
        files.openFails = true
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.Waiting("text 1"), recall(1))
    }

    @Test
    fun noTextCountsAsNothingFoundAndAudioAsAFailedFile() {
        waiting(1)
        failure = LyricsException.NoText()
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.NoLyrics(1u, DAY), recall(1))

        waiting(2)
        failure = LyricsException.Audio("cannot decode")
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.Failed, recall(2))
    }

    @Test
    fun aSongThatIsTooLongIsAFailedFileLikeAudioAndWritesNothing() {
        waiting(1)
        failure = LyricsException.TooLong()
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.Failed, recall(1))
        assertEquals(0, files.batches.size)
    }

    @Test
    fun lowConfidenceCountsAsNothingFoundAndWritesNothing() {
        waiting(1)
        failure = LyricsException.LowConfidence()
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.NoLyrics(1u, DAY), recall(1))
        assertEquals(0, files.batches.size)
    }

    @Test
    fun lowAgreementCountsAsNothingFoundAndWritesNothing() {
        waiting(1)
        failure = LyricsException.LowAgreement()
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.NoLyrics(1u, DAY), recall(1))
        assertEquals(0, files.batches.size)
    }

    @Test
    fun aModelProblemStopsTheLoopWithANotice() {
        waiting(1, 2)
        failure = LyricsException.Model("mms.onnx missing")
        assertEquals(LoopEnd.MODEL, run())
        assertEquals(listOf("text 1"), aligned)
        assertEquals(true, "model mms.onnx missing" in notices.calls)
        assertEquals(Memory.Waiting("text 1"), recall(1))
    }

    @Test
    fun aModelErrorInTheMiddleOfASongLeavesItWaiting() {
        // A session that cannot be opened again (SPEC-lyrics-speed 8). It is no fault of the song:
        // however often it comes, the song's attempts are not used up.
        waiting(1)
        failure = LyricsException.Model("the session could not be opened")
        repeat(4) { assertEquals(LoopEnd.MODEL, run()) }
        assertEquals(4, aligned.size)
        assertEquals(Memory.Waiting("text 1"), recall(1))
        assertEquals(1, memory.toAlign())
        failure = null
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.New, recall(1))
        assertEquals(1, files.batches.size)
    }

    /**
     * The lyrics' model files as [names] on the disk, and whether the service would align with them
     * (its own reading, `AlignmentService`); the folder is the test's.
     */
    private fun modelsReady(vararg names: String): Boolean {
        val models = File(folder.root, "models").also { it.mkdirs() }
        names.forEach { File(models, it).writeText("x") }
        val prefs = context.getSharedPreferences("loop-models", Context.MODE_PRIVATE)
        return ModelStore(models, prefs).state().values.all { it == FileState.Ready }
    }

    private fun startsTheService(): Boolean {
        val none =
            object : BatteryNotice {
                override fun show(waiting: Int, forGenre: Int) = Unit

                override fun clear() = Unit
            }
        return AfterRun(
                BatteryCheck({ memory.toAlign() }, { true }, none),
                { true },
                { alignWanted },
                {},
            )
            .run()
    }

    @Test
    fun aWaitingSongStaysWaitingWithoutTheNewFileAndIsAlignedAfterTheDownload() {
        // After the update: the aligner is there, the new separator is not (SPEC-lyrics-speed 14).
        waiting(1)
        checking(2)
        alignWanted = modelsReady("mms.onnx", "mms_vocab.json", "htdemucs.onnx")
        assertEquals(false, startsTheService())
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(emptyList<String>(), aligned)
        assertEquals(Memory.Waiting("text 1"), recall(1))
        assertEquals(1, memory.checks().size)
        assertEquals(2, memory.toAlign())

        // The library run after the download starts the service, and both are done (15).
        alignWanted = modelsReady("htd_16k.onnx")
        assertEquals(true, startsTheService())
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(2, aligned.size)
        assertEquals(Memory.New, recall(1))
        assertEquals(0, memory.toAlign())
    }

    @Test
    fun alignedLinesWaitForTheNewFileBeforeTheyAreWritten() {
        waiting(1)
        memory.keepAligned(song(1).uri, STAMP, lines)
        alignWanted = modelsReady("mms.onnx", "mms_vocab.json")
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(0, files.batches.size)
        assertEquals(lines, memory.aligned().single().lines)

        alignWanted = modelsReady("htd_16k.onnx")
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(formatLrc(lines), files.batches.single().lrc)
        // Written as they were aligned before the update, not aligned again.
        assertEquals(emptyList<String>(), aligned)
    }

    @Test
    fun anUpdateAlignsNoFinishedSongAgain() {
        // Songs the old model finished: written, without lyrics, failed (SPEC-lyrics-speed 18).
        SongQueue(db).enqueue("external_primary", listOf(song(1), song(2), song(3)), 10)
        memory.remember(song(1).uri, STAMP, Memory.New)
        memory.remember(song(2).uri, STAMP, Memory.NoLyrics(1u, DAY))
        memory.remember(song(3).uri, STAMP, Memory.Failed)
        alignWanted = modelsReady("mms.onnx", "mms_vocab.json", "htd_16k.onnx")
        assertEquals(0, memory.toAlign())
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(emptyList<String>(), aligned)
        assertEquals(Memory.NoLyrics(1u, DAY), recall(2))
        assertEquals(Memory.Failed, recall(3))
    }

    @Test
    fun aCancelInsideTheAlignmentStopsTheLoop() {
        waiting(1, 2)
        failure = LyricsException.Cancelled()
        assertEquals(LoopEnd.CANCELLED, run())
        assertEquals(Memory.Waiting("text 1"), recall(1))
    }

    @Test
    fun aFailedWriteIsRememberedUnderTheStampTheFileHasAfterItsCopyWentBack() {
        waiting(1)
        files.outcome = WriteResult.FAILED
        files.stampAfterRestore = FileStamp(10, 25, 35)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.Failed, memory.recall(song(1).uri, FileStamp(10, 25, 35)))
    }

    @Test
    fun aLoopThatIsStoppedDuringAWriteStillRemembersIt() = runBlocking {
        for (start in listOf({ waiting(1) }, { checking(1) })) {
            start()
            alignedEarlier(5_000u)
            files.batches.clear()
            val run =
                launch(start = CoroutineStart.LAZY) {
                    val _ = loop().run()
                }
            files.meanwhile = {
                run.cancel()
                yield()
            }
            run.join()
            assertEquals(1, files.batches.size)
            assertEquals(emptyList<WaitingSong>(), memory.waiting())
            assertEquals(emptyList<CheckSong>(), memory.checks())
        }
    }

    @Test
    fun aSongWhoseCopyWentBackForWantOfRoomStillWaitsWithItsText() {
        waiting(1)
        files.outcome = WriteResult.NO_ROOM
        files.stampAfterRestore = FileStamp(10, 25, 35)
        assertEquals(LoopEnd.NOT_READY, run())
        assertEquals(
            Memory.Waiting("text 1"),
            memory.recall(song(1).uri, FileStamp(10, 25, 35)),
        )
    }

    @Test
    fun aCheckWhoseCopyWentBackForWantOfRoomIsStillToBeMade() {
        alignedEarlier(5_000u)
        checking(1)
        files.outcome = WriteResult.NO_ROOM
        files.stampAfterRestore = FileStamp(10, 25, 35)
        assertEquals(LoopEnd.NOT_READY, run())
        assertEquals(FileStamp(10, 25, 35), memory.checks().single().stamp)
    }

    @Test
    fun everyWriteResultMapsToWhatTheLoopNeeds() {
        // (write result, how the loop ends, what is remembered)
        val table =
            listOf(
                Triple(WriteResult.CHANGED, LoopEnd.EMPTY, Memory.New),
                Triple(WriteResult.GONE, LoopEnd.EMPTY, Memory.New),
                Triple(WriteResult.FAILED, LoopEnd.EMPTY, Memory.Failed),
                Triple(WriteResult.UNSUPPORTED, LoopEnd.EMPTY, Memory.Failed),
                // No grant at the open: the aligned lines are kept, the loop goes on.
                Triple(WriteResult.REFUSED, LoopEnd.EMPTY, Memory.Waiting("one\ntwo")),
                Triple(WriteResult.NO_ROOM, LoopEnd.NOT_READY, Memory.Waiting("text 1")),
            )
        for ((written, end, remembered) in table) {
            memory.remember(song(1).uri, STAMP, Memory.New)
            waiting(1)
            files.outcome = written
            assertEquals("$written", end, run())
            assertEquals("$written", remembered, recall(1))
        }
    }

    // One song never stops the others (SPEC-pipeline).

    @Test
    fun aSongWhoseAlignmentThrowsIsSkippedAndTheLoopGoesOnWithTheNext() {
        waiting(1, 2)
        failure = IllegalStateException("panic in the core")
        val end =
            run(
                onAlign = { text ->
                    if (text == "text 2") failure = null
                },
            )
        assertEquals(LoopEnd.EMPTY, end)
        assertEquals(listOf("text 1", "text 2"), aligned)
        assertEquals(Memory.Waiting("text 1"), recall(1))
        assertEquals(Memory.New, recall(2))
        assertEquals(listOf(song(2)), files.batches.map { it.song })
    }

    @Test
    fun aSongThatThrowsInThreeLoopsIsFailedAndNotAlignedAgain() {
        waiting(1)
        failure = IllegalStateException("panic in the core")
        repeat(2) {
            assertEquals(LoopEnd.EMPTY, run())
            assertEquals(Memory.Waiting("text 1"), recall(1))
        }
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.Failed, recall(1))
        assertEquals(3, aligned.size)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(3, aligned.size)
    }

    @Test
    fun aSongFoundWithThreeCountedAttemptsIsFailedAndNotAligned() {
        waiting(1, 2)
        // The process died three times while it aligned song 1.
        repeat(3) { memory.beginAttempt(song(1).uri, STAMP) }
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(listOf("text 2"), aligned)
        assertEquals(Memory.Failed, recall(1))
        assertEquals(Memory.New, recall(2))
    }

    @Test
    fun aCheckFoundWithThreeCountedAttemptsIsFailedToo() {
        checking(1)
        repeat(3) { memory.beginAttempt(song(1).uri, STAMP) }
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(emptyList<String>(), aligned)
        assertEquals(emptyList<CheckSong>(), memory.checks())
        assertEquals(Memory.Failed, recall(1))
    }

    @Test
    fun aWriteThatThrowsIsCaughtForThatSong() {
        waiting(1, 2)
        files.writeFails = java.io.FileNotFoundException("deleted meanwhile")
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(listOf("text 1", "text 2"), aligned)
        assertEquals(Memory.Waiting("text 1"), recall(1))
        assertEquals(Memory.Waiting("text 2"), recall(2))
    }

    @Test
    fun aCheckThatThrowsIsCaughtForThatSongToo() {
        checking(1, 2)
        failure = IllegalStateException("odd")
        alignedEarlier(0u)
        val end = run(onAlign = { if (aligned.size == 2) failure = null })
        assertEquals(LoopEnd.EMPTY, end)
        assertEquals(2, aligned.size)
        // The first one threw and stays to be checked; the second was checked.
        assertEquals(listOf(song(1)), memory.checks().map { it.song })
    }

    @Test
    fun cancellingIsNotAnErrorAndCountsForNothing() {
        waiting(1)
        failure = CancellationException("cancelled")
        repeat(4) { assertThrows(CancellationException::class.java) { run() } }
        assertEquals(Memory.Waiting("text 1"), recall(1))
        failure = null
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.New, recall(1))
    }

    @Test
    fun passingConditionsNeverParkASong() {
        waiting(1)
        files.openFails = true
        repeat(5) { assertEquals(LoopEnd.EMPTY, run()) }
        files.openFails = false
        files.outcome = WriteResult.NO_ROOM
        repeat(5) { assertEquals(LoopEnd.NOT_READY, run()) }
        failure = LyricsException.Model("mms.onnx missing")
        repeat(5) { assertEquals(LoopEnd.MODEL, run()) }
        failure = LyricsException.Cancelled()
        repeat(5) { assertEquals(LoopEnd.CANCELLED, run()) }
        assertEquals(Memory.Waiting("text 1"), recall(1))
        failure = null
        files.outcome = WriteResult.WRITTEN
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(Memory.New, recall(1))
    }

    // Write grants (SPEC-write-grants 3, and its second slice): a song without a grant is not
    // aligned, keeps what it has, is not counted, and ends nothing.

    @Test
    fun aGrantMissingAtTheWriteSendsNoRequestWithoutManageMediaTheLinesAreKeptAndWrittenAfterAPass() {
        // R4 (SPEC-write-grants): the loop's check of the grant says yes (a grant that went
        // between that check and the write), the real default library has no grant and no
        // permission to manage media: no request, the lines are kept, counted as waiting, and
        // written by the next loop once the permission is back and a pass took the grant.
        val s = song(1)
        val file =
            File(folder.newFolder("real"), "song1.mp3").apply { writeBytes(silentMp3Bytes()) }
        val original = file.readBytes()
        val phone = ManageMediaPhone(s.uri, file)
        val queue = SongQueue(db)
        queue.enqueue("external_primary", listOf(s), 10)
        memory.remember(s.uri, phone.stamp(s.uri)!!, Memory.Waiting("text 1"))
        library =
            MediaLibrary(phone, queue, guardOver(db, folder.newFolder("guard"), queue), settle = {})
        val waiting =
            SongsWaitingForTheApp(
                queue,
                memory,
                SafetyRows(db),
                phone::hasWriteGrant,
                { WriteMode.AUTOMATIC },
            )
        AppOpen.started()
        try {
            assertEquals(LoopEnd.EMPTY, run())
            assertEquals(emptyList<List<Uri>>(), phone.requests)
            assertArrayEquals(original, file.readBytes())
            assertEquals(lines, memory.aligned().single().lines)
            assertEquals(setOf(s.uri), waiting.uris())

            phone.manage = true
            val pass =
                GrantPass(
                    songs = { listOf(s.uri) },
                    taker = appGrantTaker(phone),
                    queue = queue,
                    mayAsk = { phone.manage },
                    startRun = {},
                )
            runBlocking { pass.run() }
            assertEquals(listOf(listOf(s.uri)), phone.requests)
            assertEquals(emptySet<Uri>(), waiting.uris())

            assertEquals(LoopEnd.EMPTY, run())
            assertFalse(file.readBytes().contentEquals(original))
            assertEquals(emptyList<AlignedSong>(), memory.aligned())
            assertEquals(1, aligned.size)
        } finally {
            AppOpen.stopped()
        }
    }

    private fun grantTo(vararg ids: Int) {
        granted = ids.map { song(it).uri }.toSet()
    }

    @Test
    fun aSongWithoutAGrantIsNotAlignedKeepsItsTextAndEndsNothingForTheOthers() {
        waiting(1, 2, 3)
        grantTo(1, 3)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(listOf("text 1", "text 3"), aligned)
        assertEquals(listOf(song(1), song(3)), files.batches.map { it.song })
        // It keeps its text, its place and its row, and was neither tried nor counted.
        assertEquals(Memory.Waiting("text 2"), recall(2))
        assertEquals(listOf(song(2)), memory.waiting().map { it.song })
        // The progress counts only the songs that are really aligned.
        assertEquals(
            listOf("aligning song1 1/2", "aligning song3 2/2"),
            notices.calls.filter { it.startsWith("aligning") },
        )
    }

    @Test
    fun withNoGrantAtAllNothingIsAlignedAndTheLoopEndsEmptyWithoutAProgress() {
        waiting(1, 2)
        checking(3)
        grantTo()
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(emptyList<String>(), aligned)
        assertEquals(emptyList<SongResult>(), files.batches)
        assertEquals(listOf("clear"), notices.calls)
        assertEquals(2, memory.waiting().size)
        assertEquals(1, memory.checks().size)
        assertEquals(0, memory.toAlign(canWrite = { song -> song.uri in granted.orEmpty() }))
        assertEquals(3, memory.toAlign())
    }

    @Test
    fun aGrantTakenWhileTheLoopRunsIsSeenForTheNextSong() {
        waiting(1, 2)
        grantTo(1)
        val end = run(onAlign = { text -> if (text == "text 1") grantTo(1, 2) })
        assertEquals(LoopEnd.EMPTY, end)
        assertEquals(listOf("text 1", "text 2"), aligned)
        assertEquals(Memory.New, recall(2))
    }

    @Test
    fun theManualModeNeedsNoGrantBecauseItWritesNothing() {
        mode = WriteMode.MANUAL
        waiting(1)
        grantTo()
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(listOf("text 1"), aligned)
        assertEquals(1, suggestions.of(song(1).uri, STAMP).size)
    }

    @Test
    fun aGrantThatGoesWhileTheModelWorksKeepsTheAlignedLinesAndNothingIsAlignedTwice() {
        waiting(1, 2)
        grantTo(1, 2)
        // The grant of song 1 goes during its alignment: the lines are kept, song 2 goes on.
        assertEquals(LoopEnd.EMPTY, run(onAlign = { if (it == "text 1") grantTo(2) }))
        assertEquals(listOf("text 1", "text 2"), aligned)
        assertEquals(listOf(song(2)), files.batches.map { it.song })
        // Kept in pipeline's memory under the file's stamp and its place: the lines, no text.
        val kept = memory.aligned().single()
        assertEquals(song(1), kept.song)
        assertEquals(STAMP, kept.stamp)
        assertEquals(lines, kept.lines)
        assertEquals(Memory.Waiting("one\ntwo"), recall(1))
        assertEquals(emptyList<WaitingSong>(), memory.waiting())
        // Without a grant the kept song is no work, and no alignment is made again.
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(2, aligned.size)
        assertEquals(1, memory.aligned().size)
        // Kept lines are work for the service (it writes them) only while the app may write.
        assertEquals(0, memory.toAlign(canWrite = { false }))
        assertEquals(1, memory.toAlign(canWrite = { true }))
        // With the grant it is only written: the lines go out as they were aligned.
        grantTo(1, 2)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(2, aligned.size)
        assertEquals(listOf(song(2), song(1)), files.batches.map { it.song })
        assertEquals(formatLrc(lines), files.batches.last().lrc)
        assertEquals(lines, files.batches.last().lyrics)
        assertEquals(STAMP, files.batches.last().stamp)
        assertEquals(emptyList<AlignedSong>(), memory.aligned())
        assertEquals(Memory.New, recall(1))
    }

    @Test
    fun aWriteRefusedForWantOfAGrantKeepsTheLinesAndTheLoopGoesOn() {
        waiting(1, 2)
        files.outcome = WriteResult.REFUSED
        val end = run(onAlign = { if (it == "text 2") files.outcome = WriteResult.WRITTEN })
        assertEquals(LoopEnd.EMPTY, end)
        assertEquals(listOf("text 1", "text 2"), aligned)
        assertEquals(lines, memory.aligned().single().lines)
        assertEquals(Memory.New, recall(2))
        files.outcome = WriteResult.WRITTEN
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(2, aligned.size)
        assertEquals(Memory.New, recall(1))
    }

    @Test
    fun theLinesKeptForAFileThatChangedMeanwhileAreNotKept() {
        waiting(1)
        grantTo(1)
        files.stamp = STAMP
        val end =
            run(
                onAlign = {
                    grantTo()
                    // The file changed from outside while the model worked.
                    memory.remember(song(1).uri, FileStamp(11, 21, 31), Memory.New)
                },
            )
        assertEquals(LoopEnd.EMPTY, end)
        assertEquals(emptyList<AlignedSong>(), memory.aligned())
    }

    @Test
    fun aKeptResultOfAFileThatChangedIsInertAndSettleForgetsIt() {
        waiting(1)
        grantTo(1)
        run(onAlign = { grantTo() })
        val moved = FileStamp(11, 21, 31)
        // The app's own write moves what is kept along; another stamp reads as new.
        assertEquals(Memory.New, memory.recall(song(1).uri, moved))
        memory.follow(song(1).uri, STAMP, moved)
        assertEquals(moved, memory.aligned().single().stamp)
        // The job finds the song done: what is remembered of it goes, as for a waiting text.
        memory.settle(song(1).uri, moved)
        assertEquals(emptyList<AlignedSong>(), memory.aligned())
    }

    @Test
    fun theOwnersCleanUpOfLyricsGoesThroughKeptLinesToo() {
        waiting(1)
        grantTo(1)
        run(onAlign = { grantTo() })
        memory.cleanUp(
            song(1).uri,
            STAMP,
            { it },
            { kept -> kept.map { TimedLine(it.startMs, "X") } },
        )
        assertEquals(lines.map { TimedLine(it.startMs, "X") }, memory.aligned().single().lines)
    }

    @Test
    fun aCheckWhoseReplacementCannotBeWrittenForWantOfAGrantKeepsTheReplacement() {
        alignedEarlier(5_000u)
        checking(1)
        grantTo(1)
        val end = run(onAlign = { grantTo() })
        assertEquals(LoopEnd.EMPTY, end)
        assertEquals(1, aligned.size)
        assertEquals(emptyList<CheckSong>(), memory.checks())
        val kept = memory.aligned().single()
        assertEquals(song(1), kept.song)
        grantTo(1)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(1, aligned.size)
        assertEquals(kept.lines, files.batches.single().lyrics)
        assertEquals(Memory.New, recall(1))
        assertEquals(emptyList<AlignedSong>(), memory.aligned())
    }

    @Test
    fun linesKeptForAnOlderFileLeaveTheRowOfTheNewerFileAlone() {
        waiting(1)
        val newer = FileStamp(11, 21, 31)
        // The file changed and the job found new text for it: its row is the newer one now.
        memory.remember(song(1).uri, newer, Memory.Waiting("new text"))
        assertEquals(false, memory.keepAligned(song(1).uri, STAMP, lines))
        assertEquals(Memory.Waiting("new text"), memory.recall(song(1).uri, newer))
        assertEquals(emptyList<AlignedSong>(), memory.aligned())
    }

    @Test
    fun aReplacementWhoseWriteIsRefusedForWantOfAGrantIsKeptAndWrittenLater() {
        alignedEarlier(5_000u)
        checking(1)
        files.outcome = WriteResult.REFUSED
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(1, aligned.size)
        assertEquals(emptyList<CheckSong>(), memory.checks())
        val kept = memory.aligned().single()
        assertEquals(song(1), kept.song)
        files.outcome = WriteResult.WRITTEN
        assertEquals(LoopEnd.EMPTY, run())
        // Written without aligning again.
        assertEquals(1, aligned.size)
        assertEquals(kept.lines, files.batches.last().lyrics)
        assertEquals(Memory.New, recall(1))
        assertEquals(emptyList<AlignedSong>(), memory.aligned())
    }

    @Test
    fun aSongWithoutAGrantIsNotHeardForItsGenreAndAHeardOneWhoseWriteIsRefusedEndsNothing() {
        hearing(1, 2)
        grantTo(2)
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(1, hearCalls)
        assertEquals(listOf(song(2)), files.batches.map { it.song })
        assertEquals(FieldState.NotYet, heardState(1).state)
        // A grant that goes between the hearing and the write: the names are remembered, the
        // job writes them later, and the loop is not ended for the others.
        hearing(3)
        grantTo(3)
        files.outcome = WriteResult.REFUSED
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(Field.found(names, GenreSource.HEARD), heardState(3))
    }

    // The check of LRCLIB's synced lyrics (SPEC-pipeline, "Checking LRCLIB's synced lyrics").

    private val theirs = listOf(TimedLine(10_000u, "one"), TimedLine(20_000u, "two"))

    private fun checking(vararg ids: Int, queue: Boolean = true) {
        if (queue) SongQueue(db).enqueue("external_primary", ids.map(::song), 10)
        ids.forEach { memory.rememberCheck(song(it).uri, STAMP, theirs) }
    }

    /** The alignment of [theirs] [early] milliseconds before LRCLIB's starts. */
    private fun alignedEarlier(early: UInt) {
        result =
            Aligned(
                theirs.map { AlignedLine(it.text, it.startMs!! - early, 0.9) },
                0.9f,
            )
    }

    @Test
    fun aCheckAlignsLrclibsTextAndKeepsTheLyricsWhenTheMedianIsSmall() {
        checking(1)
        alignedEarlier(700u)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(listOf("one\ntwo"), aligned)
        assertEquals(0, files.batches.size)
        assertEquals(emptyList<CheckSong>(), memory.checks())
        assertEquals(Memory.New, recall(1))
        assertEquals(listOf("aligning song1 1/1", "progress 1/2", "clear"), notices.calls)
    }

    @Test
    fun aCheckReplacesTheLyricsWithTheAlignmentsStartsWhenTheMedianIsLarge() {
        checking(1)
        alignedEarlier(2_900u)
        assertEquals(LoopEnd.EMPTY, run())
        val new = listOf(TimedLine(7_100u, "one"), TimedLine(17_100u, "two"))
        val written = files.batches.single()
        assertEquals(song(1), written.song)
        assertEquals(STAMP, written.stamp)
        assertEquals(formatLrc(new), written.lrc)
        assertEquals(emptyList<CheckSong>(), memory.checks())
        assertEquals(Memory.New, recall(1))
    }

    @Test
    fun songsWaitingForTheirFirstLyricsComeBeforeTheChecks() {
        checking(1)
        waiting(2)
        alignedEarlier(0u)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(listOf("text 2", "one\ntwo"), aligned)
        assertEquals(
            listOf("aligning song2 1/2", "progress 1/2", "aligning song1 2/2", "progress 1/2"),
            notices.calls.dropLast(1),
        )
    }

    @Test
    fun newSongsAreCheckedBeforeExistingOnesAndExistingOnesOnlyWithTheSetting() {
        val queue = SongQueue(db)
        queue.enqueue("external_primary", listOf(song(1)), 1)
        queue.enqueue("external_primary", listOf(song(2)), 2)
        checking(1, 2, queue = false)
        alignedEarlier(0u)
        backlog = false
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(1, aligned.size)
        assertEquals(listOf(song(1)), memory.checks().map { it.song })

        backlog = true
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(2, aligned.size)
        assertEquals(emptyList<CheckSong>(), memory.checks())
    }

    @Test
    fun anUnsureAlignmentWritesNothingAndTheCheckIsOver() {
        val unsure =
            listOf(
                LyricsException.NoText(),
                LyricsException.LowConfidence(),
                LyricsException.LowAgreement(),
                LyricsException.Audio("cannot decode"),
                LyricsException.TooLong(),
            )
        for (error in unsure) {
            checking(1)
            failure = error
            assertEquals("$error", LoopEnd.EMPTY, run())
            assertEquals("$error", emptyList<CheckSong>(), memory.checks())
            // Nothing is remembered against the song: its lyrics are fine as they are.
            assertEquals("$error", Memory.New, recall(1))
        }
        assertEquals(0, files.batches.size)
    }

    @Test
    fun aChangedOrGoneFileIsNotCheckedAndTheCheckIsOver() {
        checking(1, 2)
        files.stamp = STAMP.copy(size = 11)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(emptyList<String>(), aligned)
        assertEquals(emptyList<CheckSong>(), memory.checks())

        checking(1, queue = false)
        files.stamp = STAMP
        files.openFails = true
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(emptyList<String>(), aligned)
        assertEquals(emptyList<CheckSong>(), memory.checks())
        assertEquals(0, files.batches.size)
    }

    @Test
    fun aModelProblemOrACancelEndsTheLoopAndLeavesTheCheckForNextTime() {
        checking(1, 2)
        failure = LyricsException.Model("mms.onnx missing")
        assertEquals(LoopEnd.MODEL, run())
        assertEquals(true, "model mms.onnx missing" in notices.calls)
        assertEquals(2, memory.checks().size)

        failure = LyricsException.Cancelled()
        assertEquals(LoopEnd.CANCELLED, run())
        assertEquals(2, memory.checks().size)
    }

    @Test
    fun unpluggingAndCancelLeaveTheChecksAlone() {
        checking(1, 2)
        alignedEarlier(0u)
        plugged = mutableListOf(true, false)
        assertEquals(LoopEnd.UNPLUGGED, run())
        assertEquals(1, memory.checks().size)

        cancel.cancel()
        assertEquals(LoopEnd.CANCELLED, run())
        assertEquals(1, memory.checks().size)
    }

    @Test
    fun everyWriteResultOfAReplaceMapsToWhatTheLoopNeeds() {
        // (write result, how the loop ends, whether the check stays)
        val table =
            listOf(
                Triple(WriteResult.WRITTEN, LoopEnd.EMPTY, false),
                Triple(WriteResult.CHANGED, LoopEnd.EMPTY, false),
                Triple(WriteResult.GONE, LoopEnd.EMPTY, false),
                Triple(WriteResult.FAILED, LoopEnd.EMPTY, false),
                Triple(WriteResult.UNSUPPORTED, LoopEnd.EMPTY, false),
                Triple(WriteResult.NO_ROOM, LoopEnd.NOT_READY, true),
            )
        alignedEarlier(5_000u)
        for ((written, end, stays) in table) {
            memory.remember(song(1).uri, STAMP, Memory.New)
            checking(1)
            files.outcome = written
            assertEquals("$written", end, run())
            assertEquals("$written", stays, memory.checks().isNotEmpty())
            assertEquals("$written", Memory.New, recall(1))
        }
    }

    // The manual mode (SPEC-suggestions 5): the three writes of the service are kept as
    // suggestions.

    @Test
    fun inTheManualModeAnAlignedSongIsKeptAsASuggestionAndItsTextIsDoneWith() {
        mode = WriteMode.MANUAL
        waiting(1)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(emptyList<SongResult>(), files.batches)
        assertEquals(Memory.New, recall(1))
        assertEquals(emptyList<WaitingSong>(), memory.waiting())
        val kept = suggestions.of(song(1).uri, STAMP).single()
        assertEquals(SuggestionItem.LYRICS, kept.item)
        assertEquals("aligned", kept.source)
        assertEquals(
            lines,
            SuggestionPlans.plannedOf(listOf(kept)) { null }.lines,
        )
    }

    @Test
    fun inTheManualModeALyricsCheckThatWouldReplaceKeepsLrclibsLyricsAndTheReplacementAsASuggestion() {
        mode = WriteMode.MANUAL
        checking(1)
        alignedEarlier(2_900u)
        assertEquals(LoopEnd.EMPTY, run())
        assertEquals(emptyList<SongResult>(), files.batches)
        assertEquals(emptyList<CheckSong>(), memory.checks())
        assertEquals(Memory.New, recall(1))
        assertEquals(
            listOf(SuggestionItem.LYRICS),
            suggestions.of(song(1).uri, STAMP).map { it.item },
        )
    }

    @Test
    fun inTheManualModeAHeardGenreIsAskedOfNoFileAndWaitsAsASuggestion() {
        mode = WriteMode.MANUAL
        hearing(1)
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(emptyList<SongResult>(), files.batches)
        val kept = suggestions.of(song(1).uri, STAMP).single()
        assertEquals(SuggestionItem.GENRE, kept.item)
        assertEquals("heard", kept.source)
        assertEquals(names, SuggestionPlans.plannedOf(listOf(kept)) { null }.genres)
        // Not marked as written: the file does not hold it.
        assertEquals(FieldState.Found, heardState(1).state)
    }

    @Test
    fun theLowBatteryNoticeCountsTheChecksToo() {
        checking(1, 2)
        waiting(3)
        plugged = mutableListOf(false)
        level = mutableListOf(20)
        assertEquals(LoopEnd.BATTERY_LOW, run(manual = true))
        assertEquals(listOf("batteryLow 3", "clear"), notices.calls.takeLast(2))
    }

    // The genre heard in the service (SPEC-genre-mood 3, 4, 8, 9, 13, 15).

    private val after = FileStamp(11, 21, 31)
    private val names = listOf("Hardstyle", "Frenchcore")
    private val order = mutableListOf<String>()
    private var maestReady = true
    private var toHear = emptyList<SongToHear>()
    private var listening: () -> List<String> = { names }
    private var hearCalls = 0

    private fun genreMemory() = GenreMoodMemory(db)

    private var listReads = 0
    private val noLongerDue = mutableSetOf<Uri>()

    private fun hearing(vararg ids: Int) = hearingOf(ids.map { it to Origin.NEW })

    private fun hearingOf(rows: List<Pair<Int, Origin>>) {
        toHear = rows.map { (id, origin) -> SongToHear(song(id), STAMP, origin) }
        genre =
            GenreHearing(
                // As the job's list leaves a failed song alone.
                {
                    listReads++
                    toHear.filter { memory.recall(it.song.uri, it.stamp) != Memory.Failed }
                },
                { it.song.uri !in noLongerDue },
                genreMemory(),
                { if (maestReady) "maest.onnx" else null },
                { fd, model ->
                    check(fd >= 0 && model == "maest.onnx")
                    hearCalls++
                    order += "hear"
                    listening()
                },
            )
        library = FollowingLibrary(files, extrasFollow(db))
    }

    private fun runGenre(manual: Boolean = false) = run(manual) { order += "align $it" }

    private fun heardState(id: Int, stamp: FileStamp = STAMP) =
        genreMemory().recall(song(id).uri, stamp).genre

    @Test
    fun songsToHearComeFirstOneAtATimeThenTheWaitingOnesAreAligned() {
        waiting(1)
        hearing(2, 3)
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(listOf("hear", "hear", "align text 1"), order)
        assertEquals(
            listOf("hearing song2 1/3", "hearing song3 2/3", "aligning song1 3/3"),
            notices.calls.filter { it.startsWith("hearing") || it.startsWith("aligning") },
        )
        assertEquals(
            listOf(song(2).uri, song(3).uri, song(1).uri).map { it.toString() },
            notices.uris,
        )
        assertEquals(listOf(song(2), song(3), song(1)), files.batches.map { it.song })
        val written = files.batches.first()
        assertEquals(names, written.genres)
        assertNull(written.lrc)
        assertNull(written.lyrics)
        assertEquals(STAMP, written.stamp)
    }

    @Test
    fun aHeardGenreIsRememberedBeforeItIsWrittenAndIsWrittenAfterwards() {
        hearing(1)
        files.stampAfterWrite = after
        var during: Field? = null
        files.meanwhile = { during = heardState(1) }
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(Field.found(names, GenreSource.HEARD), during)
        assertEquals(Field(FieldState.Written, names, GenreSource.HEARD), heardState(1, after))
    }

    @Test
    fun aWaitingSongHeardInTheSameLoopKeepsItsTextAndIsAlignedUnderTheNewStamp() {
        // SPEC-genre-mood 15: the app's own write does not take the song's lyrics from it.
        waiting(1)
        hearing(1)
        files.stampAfterWrite = after
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(listOf("hear", "align text 1"), order)
        assertEquals(listOf(STAMP, after), files.batches.map { it.stamp })
        assertEquals(names, files.batches.first().genres)
        assertEquals(formatLrc(lines), files.batches.last().lrc)
        assertEquals(emptyList<WaitingSong>(), memory.waiting())
        assertEquals(Memory.New, memory.recall(song(1).uri, after))
        assertEquals(FieldState.Written, heardState(1, after).state)
    }

    @Test
    fun noSongIsHeardWhileUnpluggedEvenInAManualLoopAndTheAlignmentGoesOn() {
        waiting(1)
        hearing(2)
        plugged = mutableListOf(false, false)
        level = mutableListOf(80, 80)
        assertEquals(LoopEnd.EMPTY, runGenre(manual = true))
        assertEquals(listOf("align text 1"), order)
        assertEquals(0, hearCalls)
        assertEquals(emptyList<String>(), notices.calls.filter { it.startsWith("hearing") })
        assertEquals(FieldState.NotYet, heardState(2).state)
    }

    @Test
    fun aManualLoopThatIsPluggedInHearsToo() {
        hearing(1)
        assertEquals(LoopEnd.EMPTY, runGenre(manual = true))
        assertEquals(1, hearCalls)
    }

    @Test
    fun withoutTheMaestFileNoSongIsHeardAndTheAlignmentGoesOn() {
        waiting(1)
        hearing(2)
        maestReady = false
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(listOf("align text 1"), order)
        assertEquals(emptyList<String>(), notices.calls.filter { it.startsWith("hearing") })
        assertEquals(FieldState.NotYet, heardState(2).state)
    }

    @Test
    fun whatTheEarCannotHearIsRememberedForTheSongAndWritesNothing() {
        waiting(5)
        hearing(1, 2, 3, 4)
        val answers =
            ArrayDeque<() -> List<String>>(
                listOf(
                    { throw GenreException.Unsupported("opus") },
                    { throw GenreException.Damaged("no frames") },
                    { throw GenreException.TooShort() },
                    { emptyList() },
                ),
            )
        listening = { answers.removeFirst()() }
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(FieldState.CannotBeHeard, heardState(1).state)
        assertEquals(FieldState.NothingHeard, heardState(2).state)
        assertEquals(FieldState.NothingHeard, heardState(3).state)
        assertEquals(FieldState.NothingHeard, heardState(4).state)
        assertEquals(listOf(song(5)), files.batches.map { it.song })
    }

    @Test
    fun aFailingModelEndsTheListeningButNotTheAlignment() {
        // SPEC-genre-mood 13: nothing is remembered; the other songs of the loop are not heard.
        for ((i, error) in
            listOf(GenreException.Model("maest.onnx"), GenreException.BadAnswer("shape"))
                .withIndex()) {
            val base = 10 * (i + 1)
            waiting(base + 3)
            hearing(base + 1, base + 2)
            listening = { throw error }
            order.clear()
            assertEquals(LoopEnd.EMPTY, runGenre())
            assertEquals(
                "${error.javaClass.simpleName}",
                listOf("hear", "align text ${base + 3}"),
                order,
            )
            assertEquals(FieldState.NotYet, heardState(base + 1).state)
            assertEquals(FieldState.NotYet, heardState(base + 2).state)
        }
    }

    @Test
    fun aSongThatChangedSinceTheJobListedItIsLeftToTheJob() {
        hearing(1)
        files.stamp = after
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(0, hearCalls)
        assertEquals(emptyList<SongResult>(), files.batches)
        assertEquals(FieldState.NotYet, heardState(1).state)
    }

    @Test
    fun aSongThatCannotBeOpenedIsTriedOncePerLoop() {
        hearing(1)
        files.openFails = true
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(0, hearCalls)
    }

    @Test
    fun everyWriteResultOfAHeardGenreMapsToWhatTheLoopNeeds() {
        // (result, end of the loop, the genre's state under the stamp after, the song's memory)
        val table =
            listOf(
                listOf(WriteResult.WRITTEN, LoopEnd.EMPTY, FieldState.Written, Memory.New),
                listOf(WriteResult.CHANGED, LoopEnd.EMPTY, FieldState.NotYet, Memory.New),
                listOf(WriteResult.GONE, LoopEnd.EMPTY, FieldState.NotYet, Memory.New),
                listOf(WriteResult.FAILED, LoopEnd.EMPTY, FieldState.Found, Memory.Failed),
                listOf(WriteResult.UNSUPPORTED, LoopEnd.EMPTY, FieldState.Found, Memory.Failed),
                listOf(WriteResult.REFUSED, LoopEnd.EMPTY, FieldState.Found, Memory.New),
                listOf(WriteResult.NO_ROOM, LoopEnd.NOT_READY, FieldState.Found, Memory.New),
            )
        for ((written, end, state, remembered) in table) {
            genreMemory().forget(song(1).uri)
            memory.forget(song(1).uri)
            files.stamp = STAMP
            hearing(1)
            files.outcome = written as WriteResult
            files.stampAfterWrite = after
            // A write that did not touch the file reports no stamp.
            files.stampAfterRestore = after.takeUnless {
                written == WriteResult.CHANGED || written == WriteResult.GONE
            }
            assertEquals("$written", end, runGenre())
            assertEquals("$written", state, heardState(1, after).state)
            assertEquals("$written", remembered, memory.recall(song(1).uri, after))
        }
    }

    @Test
    fun aSongWhoseGenreCouldNotBeWrittenForWantOfAccessKeepsItsTextUnderTheNewStamp() {
        waiting(1)
        hearing(1)
        files.outcome = WriteResult.NO_ROOM
        files.stampAfterRestore = after
        assertEquals(LoopEnd.NOT_READY, runGenre())
        assertEquals(Memory.Waiting("text 1"), memory.recall(song(1).uri, after))
        assertEquals(emptyList<String>(), aligned)
        assertEquals(Field.found(names, GenreSource.HEARD), heardState(1, after))
    }

    @Test
    fun aSongWhoseHearingThrowsIsSkippedAndThreeLoopsParkIt() {
        hearing(1, 2)
        var first = true
        listening = {
            if (first) {
                first = false
                error("panic in the core")
            }
            names
        }
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(2, hearCalls)
        assertEquals(FieldState.Found, heardState(2).state)
        hearing(1)
        listening = { error("panic in the core") }
        repeat(2) { runGenre() }
        assertEquals(Memory.Failed, recall(1))
        hearCalls = 0
        runGenre()
        assertEquals(0, hearCalls)
    }

    @Test
    fun withoutLyricsOrTheirModelsSongsAreHeardButNotAligned() {
        waiting(1)
        hearing(2)
        alignWanted = false
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(listOf("hear"), order)
        assertEquals(Memory.Waiting("text 1"), recall(1))
    }

    @Test
    fun cancelStopsBeforeTheNextSongToHear() {
        hearing(1, 2)
        listening = {
            cancel.cancel()
            names
        }
        assertEquals(LoopEnd.CANCELLED, runGenre())
        assertEquals(1, hearCalls)
    }

    @Test
    fun theListOfSongsToHearIsReadOnceForTheLoop() {
        hearing(1, 2, 3, 4)
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(4, hearCalls)
        assertEquals(1, listReads)
    }

    @Test
    fun theHeadOfTheListIsCheckedAgainAndASongThatNoLongerQualifiesIsSkipped() {
        hearing(1, 2, 3)
        listening = {
            noLongerDue += song(2).uri
            names
        }
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(listOf(song(1), song(3)), files.batches.map { it.song })
        assertEquals(2, hearCalls)
        assertEquals(FieldState.NotYet, heardState(2).state)
    }

    private fun worked() =
        notices.calls.filter { it.startsWith("hearing") || it.startsWith("aligning") }

    @Test
    fun aNewWaitingSongIsAlignedBeforeAnExistingSongIsHeard() {
        waiting(1)
        waiting(2)
        assertEquals(Origin.NEW, SongQueue(db).origin(song(2)))
        hearingOf(listOf(3 to Origin.BACKLOG))
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(listOf("align text 2", "hear", "align text 1"), order)
    }

    @Test
    fun aNewSongIsHeardBeforeANewWaitingSong() {
        waiting(1)
        waiting(2)
        hearingOf(listOf(3 to Origin.NEW))
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(listOf("hear", "align text 2", "align text 1"), order)
    }

    @Test
    fun anExistingSongIsHeardBeforeAnExistingWaitingSong() {
        waiting(1)
        hearingOf(listOf(3 to Origin.BACKLOG))
        assertEquals(Origin.BACKLOG, SongQueue(db).origin(song(1)))
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(listOf("hear", "align text 1"), order)
    }

    @Test
    fun theChecksComeAfterEveryKindOfHearingAndAligning() {
        waiting(1)
        checking(5)
        waiting(2)
        hearingOf(listOf(3 to Origin.BACKLOG, 4 to Origin.NEW))
        assertEquals(LoopEnd.EMPTY, runGenre())
        assertEquals(
            listOf(
                "hearing song4",
                "aligning song2",
                "hearing song3",
                "aligning song1",
                "aligning song5",
            ),
            worked().map { it.split(" ").take(2).joinToString(" ") },
        )
    }
}
