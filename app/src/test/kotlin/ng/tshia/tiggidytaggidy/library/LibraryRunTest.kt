package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private class CountingSource(private val count: Int) : MediaSource {
    var refreshes = 0

    override fun volumes() = setOf("external_primary")

    override fun generation(volume: String) = 10L

    override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> {
        refreshes++
        if (generation != null && generation >= 10L) return emptyList()
        return (1..count).map {
            MediaRow(
                Uri.parse("content://media/external/audio/media/$it"),
                "Music/",
                "track$it.mp3",
                "audio/mpeg",
                1_000L * it,
                it.toLong(),
                false,
            )
        }
    }

    override fun exists(uri: Uri) = true
}

/**
 * A media index that follows generations: every change of a row moves the volume's generation, and
 * a query returns the rows modified above the one asked for.
 */
private class ChangingSource(private val ids: List<Int>) : MediaSource {
    private var generation = 10L
    private val modified = ids.associateWith { 10L }.toMutableMap()

    /** Moves [id]'s row, as a write to the file does. */
    fun touch(id: Int) {
        generation++
        modified[id] = generation
    }

    override fun volumes() = setOf("external_primary")

    override fun generation(volume: String) = generation

    override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> =
        ids.filter { generation == null || modified.getValue(it) > generation }
            .map {
                MediaRow(
                    Uri.parse("content://media/external/audio/media/$it"),
                    "Music/",
                    "track$it.mp3",
                    "audio/mpeg",
                    1_000L * it,
                    it.toLong(),
                    false,
                )
            }

    override fun exists(uri: Uri) = true
}

private class RecordingSink(val answers: (Song) -> SinkResult = { SinkResult.DONE }) : SongSink {
    val seen = mutableListOf<String>()

    override suspend fun process(song: Song): SinkResult {
        seen += song.displayName
        return answers(song)
    }
}

private class RecordingProgress : Progress {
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

private fun SongQueue.skippedSong(name: String) =
    Song(
        Uri.parse(
            "content://media/external/audio/media/${name.removePrefix("track").substringBefore('.')}",
        ),
        "Music/",
        name,
        "audio/mpeg",
        0,
        0,
    )

@RunWith(RobolectricTestRunner::class)
class LibraryRunTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "run-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue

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

    private fun state(vararg missing: Requirement) =
        PermissionState(Requirement.entries.associateWith { it !in missing }, false)

    private var clock = 0L
    private val progress = RecordingProgress()

    private fun run(
        source: MediaSource,
        sink: SongSink,
        permissions: PermissionState = state(),
        pluggedIn: () -> Boolean = { true },
        cutoffMs: Long = 1_000L,
        exists: (Uri) -> Boolean = { true },
        includeBacklog: Boolean = true,
        batteryPercent: () -> Int = { 100 },
        takeBack: (Song) -> Unit = {},
        newRun: () -> Unit = {},
        moreToDo: () -> Collection<Uri> = { emptyList() },
        sweep: suspend (() -> Boolean) -> Unit = {},
    ) =
        LibraryRun(
            MediaIndex(source, queue),
            queue,
            sink,
            exists,
            { permissions },
            pluggedIn,
            { WorkBudget({ clock }, cutoffMs) },
            progress,
            { includeBacklog },
            batteryPercent = batteryPercent,
            takeBack = takeBack,
            newRun = newRun,
            moreToDo = moreToDo,
            sweep = sweep,
        )

    private fun songOf(id: Int) = queue.skippedSong("track$id.mp3")

    @Test
    fun missingPermissionTouchesNothing() = runBlocking {
        val source = CountingSource(2)
        val sink = RecordingSink()
        val outcome =
            run(source, sink, state(Requirement.MANAGE_MEDIA, Requirement.READ_MEDIA_AUDIO)).run()
        assertEquals(
            RunOutcome.PermissionMissing(
                listOf(Requirement.READ_MEDIA_AUDIO, Requirement.MANAGE_MEDIA),
            ),
            outcome,
        )
        assertEquals(0, source.refreshes)
        assertEquals(0, queue.queuedCount())
        assertNull(queue.storedGeneration("external_primary"))
        assertEquals(emptyList<String>(), sink.seen)
    }

    @Test
    fun unpluggedOnlyFillsTheQueue() = runBlocking {
        val sink = RecordingSink()
        val outcome = run(CountingSource(3), sink, pluggedIn = { false }).run()
        assertEquals(RunOutcome.QueuedOnly, outcome)
        assertEquals(3, queue.queuedCount())
        assertEquals(emptyList<String>(), sink.seen)
    }

    @Test
    fun pluggedHandsSongsOverInQueueOrderAndMarksThemDone() = runBlocking {
        val sink = RecordingSink()
        val outcome = run(CountingSource(3), sink).run()
        assertEquals(RunOutcome.HandedOver(3, StopReason.EMPTY), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3", "track3.mp3"), sink.seen)
        assertEquals(0, queue.queuedCount())
    }

    @Test
    fun aSinkThatDoesNotFinishStopsTheRun() = runBlocking {
        val sink = RecordingSink { SinkResult.NOT_READY }
        val outcome = run(CountingSource(3), sink).run()
        assertEquals(RunOutcome.HandedOver(0, StopReason.SINK_NOT_READY), outcome)
        assertEquals(listOf("track1.mp3"), sink.seen)
        // Still queued, but set aside: the next run starts behind it.
        assertEquals(QueueState.QUEUED, queue.state(songOf(1)))
        assertEquals("track2.mp3", queue.next(1).single().displayName)
    }

    @Test
    fun aSongThatIsNeverReadyDoesNotKeepTheOthersWaiting() = runBlocking {
        // Review of release 3, finding 2: one song a service always refuses ended every run.
        val sink = RecordingSink {
            if (it.displayName == "track1.mp3") SinkResult.NOT_READY else SinkResult.DONE
        }
        run(CountingSource(4), sink).run()
        val second = run(CountingSource(4), sink).run()
        assertEquals(RunOutcome.HandedOver(3, StopReason.EMPTY), second)
        for (id in 2..4) assertEquals(QueueState.DONE, queue.state(songOf(id)))
        assertEquals(QueueState.SKIPPED, queue.state(songOf(1)))
        // It is tried again in the next run, not for ever in this one.
        assertEquals(2, sink.seen.count { it == "track1.mp3" })
    }

    @Test
    fun afterAFinishedSongThreeThatAreNotReadyInARowEndTheRun() = runBlocking {
        val sink = RecordingSink {
            if (it.displayName == "track1.mp3") SinkResult.DONE else SinkResult.NOT_READY
        }
        val outcome = run(CountingSource(6), sink).run()
        assertEquals(RunOutcome.HandedOver(1, StopReason.SINK_NOT_READY), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3", "track3.mp3", "track4.mp3"), sink.seen)
    }

    @Test
    fun aFinishedSongStartsTheCountOfSongsNotReadyOver() = runBlocking {
        val done = setOf("track1.mp3", "track4.mp3")
        val sink = RecordingSink {
            if (it.displayName in done) SinkResult.DONE else SinkResult.NOT_READY
        }
        val outcome = run(CountingSource(6), sink).run()
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), outcome)
        assertEquals(6, sink.seen.size)
    }

    @Test
    fun aSkippedSongIsMarkedSkippedAndTheRunContinues() = runBlocking {
        val sink = RecordingSink {
            if (it.displayName == "track2.mp3") SinkResult.SKIPPED else SinkResult.DONE
        }
        val outcome = run(CountingSource(3), sink).run()
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3", "track3.mp3"), sink.seen)
        assertEquals(0, queue.queuedCount())
        assertEquals(QueueState.SKIPPED, queue.state(queue.skippedSong("track2.mp3")))
        // Every song that ended counts, the skipped one too (SPEC-status 2a).
        assertEquals(
            listOf(
                "looking(0,true)",
                "update(0,3)",
                "update(1,3)",
                "update(2,3)",
                "update(3,3)",
                "clear",
            ),
            progress.events,
        )
    }

    @Test
    fun aSkippedSongIsQueuedAgainAtTheNextRunNotInTheSameOne() = runBlocking {
        val sink = RecordingSink {
            if (it.displayName == "track1.mp3") SinkResult.SKIPPED else SinkResult.DONE
        }
        val source = CountingSource(2)
        run(source, sink).run()
        assertEquals(listOf("track1.mp3", "track2.mp3"), sink.seen)
        val second = RecordingSink()
        val outcome = run(source, second).run()
        assertEquals(RunOutcome.HandedOver(1, StopReason.EMPTY), outcome)
        assertEquals(listOf("track1.mp3"), second.seen)
        assertEquals(QueueState.DONE, queue.state(queue.skippedSong("track1.mp3")))
    }

    @Test
    fun aDoneSongWithMoreToDoIsHandedOverAgain() = runBlocking {
        val source = CountingSource(3)
        run(source, RecordingSink()).run()
        val second = RecordingSink()
        val outcome = run(source, second, moreToDo = { listOf(songOf(2).uri) }).run()
        assertEquals(RunOutcome.HandedOver(1, StopReason.EMPTY), outcome)
        assertEquals(listOf("track2.mp3"), second.seen)
        assertEquals(QueueState.DONE, queue.state(songOf(2)))
    }

    @Test
    fun aDoneSongWithMoreToDoWaitsInTheQueueWithoutPower() = runBlocking {
        val source = CountingSource(2)
        run(source, RecordingSink()).run()
        val more = { listOf(songOf(2).uri) }
        val outcome = run(source, RecordingSink(), pluggedIn = { false }, moreToDo = more).run()
        assertEquals(RunOutcome.QueuedOnly, outcome)
        assertEquals(QueueState.QUEUED, queue.state(songOf(2)))
        assertEquals(1, queue.queuedCount())
    }

    @Test
    fun aContinuationDoesNotQueueDoneSongsAgain() = runBlocking {
        val source = CountingSource(2)
        run(source, RecordingSink()).run()
        val second = RecordingSink()
        run(source, second, moreToDo = { listOf(songOf(2).uri) }).run(continuation = true)
        assertEquals(emptyList<String>(), second.seen)
        assertEquals(QueueState.DONE, queue.state(songOf(2)))
    }

    @Test
    fun aContinuationDoesNotQueueSkippedSongsAgain() = runBlocking {
        val skipping = RecordingSink {
            if (it.displayName == "track1.mp3") SinkResult.SKIPPED else SinkResult.DONE
        }
        val source = CountingSource(2)
        run(source, skipping).run()
        val second = RecordingSink()
        val outcome = run(source, second).run(continuation = true)
        assertEquals(RunOutcome.HandedOver(0, StopReason.EMPTY), outcome)
        assertEquals(emptyList<String>(), second.seen)
        assertEquals(QueueState.SKIPPED, queue.state(queue.skippedSong("track1.mp3")))
    }

    @Test
    fun followUpsReachTheSongsBehindMoreSkippedSongsThanOneRunHandles() = runBlocking {
        // Two songs the sink always skips, then three it finishes; a run has room for three songs.
        val source = CountingSource(5)
        val seen = mutableListOf<String>()
        val ticking = SongSink {
            clock += 400L
            seen += it.displayName
            if (it.displayName in listOf("track1.mp3", "track2.mp3")) SinkResult.SKIPPED
            else SinkResult.DONE
        }
        val first = run(source, ticking).run()
        assertEquals(RunOutcome.HandedOver(1, StopReason.BUDGET), first)
        clock = 0L
        val second = run(source, ticking).run(continuation = true)
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), second)
        assertEquals(
            listOf("track1.mp3", "track2.mp3", "track3.mp3", "track4.mp3", "track5.mp3"),
            seen,
        )
        assertEquals(0, queue.queuedCount())
    }

    @Test
    fun skippedSongsAreRequeuedBeforeThePlugCheck() = runBlocking {
        run(CountingSource(1), RecordingSink { SinkResult.SKIPPED }).run()
        assertEquals(0, queue.queuedCount())
        val outcome = run(CountingSource(1), RecordingSink(), pluggedIn = { false }).run()
        assertEquals(RunOutcome.QueuedOnly, outcome)
        assertEquals(1, queue.queuedCount())
    }

    @Test
    fun stopsStartingSongsWhenTheBudgetRunsOut() = runBlocking {
        val sink = RecordingSink()
        val ticking = SongSink {
            clock += 400L
            sink.process(it)
        }
        val outcome = run(CountingSource(5), ticking).run()
        assertEquals(RunOutcome.HandedOver(3, StopReason.BUDGET), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3", "track3.mp3"), sink.seen)
        assertEquals(2, queue.queuedCount())
        assertEquals("track4.mp3", queue.next(1).single().displayName)
    }

    @Test
    fun aManualRunHandsSongsOverUnpluggedToo() = runBlocking {
        val sink = RecordingSink()
        val outcome = run(CountingSource(3), sink, pluggedIn = { false }).run(manual = true)
        assertEquals(RunOutcome.HandedOver(3, StopReason.EMPTY), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3", "track3.mp3"), sink.seen)
    }

    @Test
    fun aManualRunDoesNotStopBetweenSongsWhenUnplugged() = runBlocking {
        var plugged = true
        val sink = RecordingSink()
        val unplugging = SongSink {
            plugged = false
            sink.process(it)
        }
        val outcome = run(CountingSource(3), unplugging, pluggedIn = { plugged }).run(manual = true)
        assertEquals(RunOutcome.HandedOver(3, StopReason.EMPTY), outcome)
        assertEquals(3, sink.seen.size)
    }

    private fun inQueue(vararg ids: Int, generation: Long) =
        queue.enqueue(
            "external_primary",
            ids.map {
                Song(media(it), "Music/", "track$it.mp3", "audio/mpeg", 1_000L * it, it.toLong())
            },
            generation,
        )

    @Test
    fun xCountsDoneAndSkippedAndYIsWhatCanStillBeTaken() = runBlocking {
        // 1 done, 2 skipped, 3 waits for a grant, 4 is gone, 5 done: only 1, 2 and 5 are x; the
        // two that leave the work take their place out of y (SPEC-status 2a).
        val sink = RecordingSink {
            when (it.displayName) {
                "track2.mp3" -> SinkResult.SKIPPED
                "track3.mp3" -> SinkResult.WAITS
                else -> SinkResult.DONE
            }
        }
        run(CountingSource(5), sink, exists = { it != media(4) }).run()
        assertEquals(
            listOf(
                "looking(0,true)",
                "update(0,5)",
                "update(1,5)",
                "update(2,5)",
                "update(2,4)",
                "update(2,3)",
                "update(3,3)",
                "clear",
            ),
            progress.events,
        )
    }

    @Test
    fun theBacklogAndTheSongsSetAsideAreNotInYWhileTheyAreOutOfTheRunsReach() = runBlocking {
        inQueue(1, 2, generation = 5) // the first rows of a volume are the backlog
        inQueue(3, 4, generation = 6) // later ones are new
        queue.setAside(listOf(queue.all().first { it.uri == media(4) }))
        val sink = RecordingSink()
        run(CountingSource(0), sink, includeBacklog = false).run()
        assertEquals(listOf("track3.mp3", "track4.mp3"), sink.seen)
        // Song 4 is set aside at the start, comes back with the first finished song (the system
        // works), and y counts it from then on; the backlog (1 and 2) never counts.
        assertEquals(
            listOf("looking(0,true)", "update(0,1)", "update(1,2)", "update(2,2)", "clear"),
            progress.events,
        )
    }

    @Test
    fun aSongThatArrivesDuringTheRunRaisesY() = runBlocking {
        inQueue(1, generation = 5)
        val sink = SongSink {
            if (it.displayName == "track1.mp3") inQueue(2, generation = 6)
            SinkResult.DONE
        }
        run(CountingSource(0), sink).run()
        assertEquals(
            listOf("looking(0,true)", "update(0,1)", "update(1,2)", "update(2,2)", "clear"),
            progress.events,
        )
    }

    @Test
    fun anIoErrorOfASongThatIsSetAsideDoesNotCountButOneAfterASongWasFinishedDoes() = runBlocking {
        // 1 and 2 end in an I/O error before any song was finished, 3 is done (so they stay
        // skipped and count from then on), 4 ends in an I/O error of its own.
        val sink = RecordingSink {
            if (it.displayName == "track3.mp3") SinkResult.DONE else SinkResult.IO_ERROR
        }
        run(CountingSource(4), sink).run()
        assertEquals(
            listOf(
                "looking(0,true)",
                "update(0,4)",
                "update(0,3)",
                "update(0,2)",
                "update(3,4)",
                "update(4,4)",
                "clear",
            ),
            progress.events,
        )
    }

    @Test
    fun theNotificationComesAtTheStartOfARunWhoseSongsAllEndSkipped() = runBlocking {
        run(CountingSource(2), RecordingSink { SinkResult.SKIPPED }).run()
        assertEquals(
            listOf("looking(0,true)", "update(0,2)", "update(1,2)", "update(2,2)", "clear"),
            progress.events,
        )
    }

    @Test
    fun anUnpluggedRunThatOnlyQueuesPostsNoNotification() = runBlocking {
        val sink = RecordingSink()
        run(CountingSource(2), sink, pluggedIn = { false }).run()
        assertEquals(emptyList<String>(), sink.seen)
        // The card may say it looks (no notification: the run hands nothing over).
        assertEquals(listOf("looking(0,false)", "clear"), progress.events)
    }

    @Test
    fun anUnreadableQueueGivesNoNumbersAndTheRunGoesOn() = runBlocking {
        val sink = RecordingSink()
        val outcome =
            LibraryRun(
                    MediaIndex(CountingSource(2), queue),
                    queue,
                    sink,
                    { true },
                    { state() },
                    { true },
                    { WorkBudget({ clock }, 1_000L) },
                    progress,
                    handOverCount = { error("queue down") },
                )
                .run()
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), outcome)
        assertEquals(
            listOf(
                "looking(0,true)",
                "looking(0,true)",
                "looking(1,true)",
                "looking(2,true)",
                "clear",
            ),
            progress.events,
        )
    }

    @Test
    fun withNothingToHandOverTheNumbersAreNeverZeroOfZero() = runBlocking {
        run(CountingSource(0), RecordingSink()).run()
        assertEquals(listOf("looking(0,true)", "looking(0,true)", "clear"), progress.events)
    }

    @Test
    fun aContinuationGoesOnWhereTheStretchWas() = runBlocking {
        inQueue(1, 2, generation = 5)
        val sink = RecordingSink()
        LibraryRun(
                MediaIndex(CountingSource(0), queue),
                queue,
                sink,
                { true },
                { state() },
                { true },
                { WorkBudget({ clock }, 1_000L) },
                progress,
                stretchDone = { 7 },
            )
            .run(continuation = true)
        assertEquals(
            listOf("looking(7,true)", "update(7,9)", "update(8,9)", "update(9,9)", "clear"),
            progress.events,
        )
    }

    @Test
    fun aMissingNotificationPermissionDoesNotStopTheRun() = runBlocking {
        val sink = RecordingSink()
        val outcome = run(CountingSource(2), sink, state(Requirement.POST_NOTIFICATIONS)).run()
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), outcome)
        assertEquals(2, sink.seen.size)
    }

    @Test
    fun theOutcomeNamesOnlyThePermissionsThatBlockWhenNotificationsAreMissingToo() = runBlocking {
        val source = CountingSource(2)
        val outcome =
            run(
                    source,
                    RecordingSink(),
                    state(Requirement.POST_NOTIFICATIONS, Requirement.MANAGE_MEDIA),
                )
                .run()
        assertEquals(RunOutcome.PermissionMissing(listOf(Requirement.MANAGE_MEDIA)), outcome)
        assertEquals(0, source.refreshes)
    }

    @Test
    fun theFirstScanOfTheAppAlsoReadsWithoutTheNotificationPermission() = runBlocking {
        val source = CountingSource(2)
        val songs = run(source, RecordingSink(), state(Requirement.POST_NOTIFICATIONS)).refresh()
        assertEquals(2, songs?.size)
        assertEquals(1, source.refreshes)
    }

    @Test
    fun aManualRunStillObeysThePermissionsAndTheBudget() = runBlocking {
        val missing = state(Requirement.MANAGE_MEDIA)
        val sink = RecordingSink()
        val denied = run(CountingSource(1), sink, permissions = missing, pluggedIn = { false })
        assertEquals(RunOutcome.PermissionMissing(missing.missing), denied.run(manual = true))
        assertEquals(emptyList<String>(), sink.seen)
    }

    @Test
    fun aManualRunUnpluggedStopsBetweenSongsAtTwentyPercentOrLess() = runBlocking {
        // Read once at the start and before every song.
        val levels = mutableListOf(80, 80, 21, 20)
        val sink = RecordingSink()
        val outcome =
            run(
                    CountingSource(4),
                    sink,
                    pluggedIn = { false },
                    batteryPercent = { levels.removeAt(0) },
                )
                .run(manual = true)
        assertEquals(RunOutcome.HandedOver(2, StopReason.UNPLUGGED), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3"), sink.seen)
        assertEquals(2, queue.queuedCount())
    }

    @Test
    fun aManualRunThatStartsUnpluggedAtALowChargeOnlyFillsTheQueue() = runBlocking {
        val sink = RecordingSink()
        val outcome =
            run(CountingSource(2), sink, pluggedIn = { false }, batteryPercent = { 20 })
                .run(manual = true)
        assertEquals(RunOutcome.QueuedOnly, outcome)
        assertEquals(emptyList<String>(), sink.seen)
        assertEquals(2, queue.queuedCount())
    }

    @Test
    fun theChargeIsNotReadWhilePluggedInOrInAnAutomaticRun() = runBlocking {
        var reads = 0
        val level = {
            reads++
            5
        }
        run(CountingSource(2), RecordingSink(), pluggedIn = { true }, batteryPercent = level)
            .run(manual = true)
        run(CountingSource(2), RecordingSink(), pluggedIn = { false }, batteryPercent = level)
            .run(manual = false)
        assertEquals(0, reads)
    }

    @Test
    fun anAutomaticRunStaysPluggedInOnly() = runBlocking {
        val sink = RecordingSink()
        val outcome = run(CountingSource(2), sink, pluggedIn = { false }).run(manual = false)
        assertEquals(RunOutcome.QueuedOnly, outcome)
        assertEquals(emptyList<String>(), sink.seen)
    }

    @Test
    fun unpluggingBetweenSongsStopsAfterTheCurrentOne() = runBlocking {
        var plugged = true
        val sink = RecordingSink()
        val unplugging = SongSink {
            plugged = false
            sink.process(it)
        }
        val outcome = run(CountingSource(3), unplugging, pluggedIn = { plugged }).run()
        assertEquals(RunOutcome.HandedOver(1, StopReason.UNPLUGGED), outcome)
        assertEquals(listOf("track1.mp3"), sink.seen)
        assertEquals(2, queue.queuedCount())
        assertEquals("track2.mp3", queue.next(1).single().displayName)
    }

    @Test
    fun reportsProgressAfterEachSongAndClearsOnce() = runBlocking {
        run(CountingSource(3), RecordingSink()).run()
        assertEquals(
            listOf(
                "looking(0,true)",
                "update(0,3)",
                "update(1,3)",
                "update(2,3)",
                "update(3,3)",
                "clear",
            ),
            progress.events,
        )
    }

    @Test
    fun aSinkThatDoesNotFinishStillClearsProgress() = runBlocking {
        run(CountingSource(2), RecordingSink { SinkResult.NOT_READY }).run()
        assertEquals(listOf("looking(0,true)", "update(0,2)", "clear"), progress.events)
    }

    @Test
    fun aSongThatThrowsIsSkippedAndTheRunGoesOnWithTheNext() = runBlocking {
        val seen = mutableListOf<String>()
        val sink = SongSink {
            seen += it.displayName
            if (it.displayName == "track1.mp3") error("boom")
            SinkResult.DONE
        }
        val outcome = run(CountingSource(2), sink).run()
        assertEquals(RunOutcome.HandedOver(1, StopReason.EMPTY), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3"), seen)
        assertEquals(QueueState.SKIPPED, queue.state(queue.skippedSong("track1.mp3")))
        assertEquals(0, queue.queuedCount())
        assertEquals(
            listOf("looking(0,true)", "update(0,2)", "update(1,2)", "update(2,2)", "clear"),
            progress.events,
        )
    }

    @Test
    fun threeSongsInARowWithAnIoErrorEndTheRunAndTheirAttemptsAreTakenBack() = runBlocking {
        val sink = RecordingSink { SinkResult.IO_ERROR }
        val takenBack = mutableListOf<String>()
        val outcome = run(CountingSource(5), sink, takeBack = { takenBack += it.displayName }).run()
        assertEquals(RunOutcome.HandedOver(0, StopReason.SINK_NOT_READY), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3", "track3.mp3"), sink.seen)
        assertEquals(listOf("track1.mp3", "track2.mp3", "track3.mp3"), takenBack)
        // All three are set aside: still queued, but the next run starts behind them.
        assertEquals(QueueState.QUEUED, queue.state(songOf(1)))
        assertEquals(QueueState.QUEUED, queue.state(songOf(2)))
        assertEquals("track4.mp3", queue.next(1).first().displayName)
        // The songs set aside leave the work: they were never counted as ended, and y falls.
        assertEquals(
            listOf("looking(0,true)", "update(0,5)", "update(0,4)", "update(0,3)", "clear"),
            progress.events,
        )
    }

    @Test
    fun threeSongsWithALastingIoErrorDoNotKeepTheSongsBehindThemWaitingForEver() = runBlocking {
        val sink = RecordingSink {
            if (it.displayName in setOf("track1.mp3", "track2.mp3", "track3.mp3")) {
                SinkResult.IO_ERROR
            } else {
                SinkResult.DONE
            }
        }
        for (i in 1..4) run(CountingSource(5), sink).run()
        assertEquals("track4.mp3 was handed over in four runs", true, "track4.mp3" in sink.seen)
    }

    @Test
    fun aRunThatMayHandOverIsANewRunAndAContinuationOrAnUnpluggedOneIsNot() = runBlocking {
        var runs = 0
        val sink = RecordingSink()
        run(CountingSource(2), sink, newRun = { runs++ }).run()
        assertEquals(1, runs)
        run(CountingSource(2), sink, newRun = { runs++ }).run(continuation = true)
        assertEquals(1, runs)
        run(CountingSource(2), sink, pluggedIn = { false }, newRun = { runs++ }).run()
        assertEquals(1, runs)
        run(CountingSource(2), sink, pluggedIn = { false }, newRun = { runs++ }).run(manual = true)
        assertEquals(2, runs)
        run(CountingSource(2), sink, state(Requirement.MANAGE_MEDIA), newRun = { runs++ }).run()
        assertEquals(2, runs)
    }

    private val lasting = setOf("track1.mp3", "track2.mp3", "track3.mp3")

    @Test
    fun onceASongIsFinishedTheSongsSetAsideComeBackAndTheirErrorsAreTheirOwn() = runBlocking {
        val sink = RecordingSink {
            if (it.displayName in lasting) SinkResult.IO_ERROR else SinkResult.DONE
        }
        val takenBack = mutableListOf<String>()
        run(CountingSource(5), sink, takeBack = { takenBack += it.displayName }).run()
        sink.seen.clear()
        val second = run(CountingSource(5), sink, takeBack = { takenBack += it.displayName }).run()
        // Behind the three first; the first finished song brings them back, they fail again,
        // and this time the run goes on and nothing is taken back.
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), second)
        assertEquals(
            listOf("track4.mp3", "track1.mp3", "track2.mp3", "track3.mp3", "track5.mp3"),
            sink.seen,
        )
        assertEquals(lasting.toList(), takenBack)
        for (id in 1..3) assertEquals(QueueState.SKIPPED, queue.state(songOf(id)))
        assertEquals(0, queue.returnSetAside())
    }

    @Test
    fun withNothingElseQueuedTheSongsSetAsideAreTriedAgainOncePerRun() = runBlocking {
        val sink = RecordingSink { SinkResult.IO_ERROR }
        val takenBack = mutableListOf<String>()
        run(CountingSource(3), sink, takeBack = { takenBack += it.displayName }).run()
        val second = run(CountingSource(3), sink, takeBack = { takenBack += it.displayName }).run()
        assertEquals(RunOutcome.HandedOver(0, StopReason.SINK_NOT_READY), second)
        assertEquals(lasting.toList() + lasting.toList(), sink.seen)
        assertEquals(lasting.toList() + lasting.toList(), takenBack)
        assertEquals(emptyList<Song>(), queue.next(1))
        assertEquals(3, queue.returnSetAside())
    }

    @Test
    fun afterAFinishedSongThreeIoErrorsInARowDoNotEndTheRun() = runBlocking {
        val sink = RecordingSink {
            if (it.displayName == "track1.mp3") SinkResult.DONE else SinkResult.IO_ERROR
        }
        val takenBack = mutableListOf<String>()
        val outcome = run(CountingSource(5), sink, takeBack = { takenBack += it.displayName }).run()
        assertEquals(RunOutcome.HandedOver(1, StopReason.EMPTY), outcome)
        assertEquals(5, sink.seen.size)
        assertEquals(emptyList<String>(), takenBack)
        assertEquals(0, queue.returnSetAside())
    }

    @Test
    fun aSongThatIsNotAnIoErrorBreaksTheRowAndTheCountStartsOver() = runBlocking {
        val sink = RecordingSink {
            if (it.displayName in setOf("track3.mp3", "track6.mp3")) SinkResult.DONE
            else SinkResult.IO_ERROR
        }
        val takenBack = mutableListOf<String>()
        val outcome = run(CountingSource(6), sink, takeBack = { takenBack += it.displayName }).run()
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), outcome)
        assertEquals(emptyList<String>(), takenBack)
        assertEquals(6, sink.seen.size)
    }

    @Test
    fun theRowOfIoErrorsIsCountedPerRun() = runBlocking {
        val sink = RecordingSink { SinkResult.IO_ERROR }
        val takenBack = mutableListOf<String>()
        run(CountingSource(2), sink, takeBack = { takenBack += it.displayName }).run()
        run(CountingSource(2), sink, takeBack = { takenBack += it.displayName }).run()
        assertEquals(emptyList<String>(), takenBack)
    }

    @Test
    fun aCancelledRunClearsProgressAndLeavesTheSongQueued() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val sink = SongSink {
            entered.complete(Unit)
            CompletableDeferred<Unit>().await()
            SinkResult.DONE
        }
        val job = launch { run(CountingSource(2), sink).run() }
        entered.await()
        job.cancelAndJoin()
        assertEquals(listOf("looking(0,true)", "update(0,2)", "clear"), progress.events)
        assertEquals(2, queue.queuedCount())
    }

    private fun media(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    @Test
    fun aGoneSongIsRemovedNeverHandedOverAndTheNextOneIsHandedOver() = runBlocking {
        val sink = RecordingSink()
        val outcome = run(CountingSource(3), sink, exists = { it != media(2) }).run()
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), outcome)
        assertEquals(listOf("track1.mp3", "track3.mp3"), sink.seen)
        assertEquals(0, queue.queuedCount())
        assertNull(queue.state(queue.skippedSong("track2.mp3")))
        assertEquals(QueueState.DONE, queue.state(queue.skippedSong("track3.mp3")))
        assertEquals(
            listOf(
                "looking(0,true)",
                "update(0,3)",
                "update(1,3)",
                "update(1,2)",
                "update(2,2)",
                "clear",
            ),
            progress.events,
        )
    }

    @Test
    fun aRunWhereEverySongIsGoneEndsEmptyWithNothingDone() = runBlocking {
        val sink = RecordingSink()
        val outcome = run(CountingSource(3), sink, exists = { false }).run()
        assertEquals(RunOutcome.HandedOver(0, StopReason.EMPTY), outcome)
        assertEquals(emptyList<String>(), sink.seen)
        assertEquals(0, queue.queuedCount())
        assertNull(queue.state(queue.skippedSong("track1.mp3")))
    }

    @Test
    fun aGoneSongIsStillCheckedAgainstTheBudgetAndPlugStateOfTheNextTurn() = runBlocking {
        var plugged = true
        val outcome =
            run(
                    CountingSource(3),
                    RecordingSink(),
                    pluggedIn = { plugged },
                    exists = {
                        plugged = false
                        false
                    },
                )
                .run()
        assertEquals(RunOutcome.HandedOver(0, StopReason.UNPLUGGED), outcome)
        assertEquals(2, queue.queuedCount())
    }

    @Test
    fun aFailingExistsCheckPropagatesAndLeavesTheSongQueued() {
        val sink = RecordingSink()
        val failure = runCatching {
            runBlocking { run(CountingSource(2), sink, exists = { error("index down") }).run() }
        }
        assertEquals("index down", failure.exceptionOrNull()?.message)
        assertEquals(emptyList<String>(), sink.seen)
        assertEquals(2, queue.queuedCount())
        assertEquals(QueueState.QUEUED, queue.state(queue.skippedSong("track1.mp3")))
        assertEquals(listOf("looking(0,true)", "update(0,2)", "clear"), progress.events)
    }

    @Test
    fun runsNeverOverlap() = runBlocking {
        var inside = 0
        var maxInside = 0
        val gate = CompletableDeferred<Unit>()
        val sink = SongSink {
            inside++
            maxInside = maxOf(maxInside, inside)
            gate.await()
            inside--
            SinkResult.DONE
        }
        val first = async { run(CountingSource(1), sink).run() }
        val second = async { run(CountingSource(1), sink).run() }
        // Let both start: the second waits for the lock while the first sits in the sink.
        repeat(20) { yield() }
        gate.complete(Unit)
        listOf(first, second).awaitAll()
        assertEquals(1, maxInside)
    }

    @Test
    fun aChangedDoneSongIsLookedAtOnceAndTheAppsOwnWriteDoesNotLoop() = runBlocking {
        val source = ChangingSource(listOf(1))
        var lyrics = false
        var writes = 0
        var processed = 0
        val sink = SongSink {
            processed++
            if (!lyrics) {
                lyrics = true
                writes++
                source.touch(1)
            }
            SinkResult.DONE
        }
        run(source, sink).run()
        assertEquals(1, processed)
        assertEquals(QueueState.DONE, queue.state(songOf(1)))
        // The write moved the generation: the second run reads the song again, writes nothing.
        run(source, sink).run()
        assertEquals(2, processed)
        assertEquals(1, writes)
        assertEquals(QueueState.DONE, queue.state(songOf(1)))
        // The generation did not move again: the third run finds nothing.
        val third = run(source, sink).run()
        assertEquals(RunOutcome.HandedOver(0, StopReason.EMPTY), third)
        assertEquals(2, processed)
        assertEquals(1, writes)
        assertEquals(0, queue.queuedCount())
    }

    @Test
    fun aChangedDoneSongIsQueuedAgainWhileUnpluggedAndHandedOverWhenPlugged() = runBlocking {
        val source = ChangingSource(listOf(1))
        val sink = RecordingSink()
        run(source, sink).run()
        source.touch(1)
        val unplugged = run(source, sink, pluggedIn = { false }).run()
        assertEquals(RunOutcome.QueuedOnly, unplugged)
        assertEquals(QueueState.QUEUED, queue.state(songOf(1)))
        assertEquals(1, sink.seen.size)
        run(source, sink).run()
        assertEquals(2, sink.seen.size)
        assertEquals(QueueState.DONE, queue.state(songOf(1)))
    }

    @Test
    fun aChangedExistingSongStaysQueuedWithoutTheExistingSongsSetting() = runBlocking {
        val source = ChangingSource(listOf(1))
        val sink = RecordingSink()
        run(source, sink).run()
        source.touch(1)
        val outcome = run(source, sink, includeBacklog = false).run()
        assertEquals(RunOutcome.HandedOver(0, StopReason.EMPTY), outcome)
        assertEquals(1, sink.seen.size)
        assertEquals(QueueState.QUEUED, queue.state(songOf(1)))
        assertEquals(Origin.BACKLOG, queue.origin(songOf(1)))
    }

    @Test
    fun aGoneSongTakesItsMemoryRowWithIt() = runBlocking {
        remember(1)
        remember(2)
        val sink = RecordingSink { SinkResult.SKIPPED }
        run(CountingSource(2), sink, exists = { it.lastPathSegment == "2" }).run()
        assertNull(queue.state(songOf(1)))
        assertEquals(listOf("content://media/external/audio/media/2"), memoryUris())
    }

    @Test
    fun aRunDropsMemoryRowsOfSongsTheQueueDoesNotKnow() = runBlocking {
        remember(77)
        remember(1)
        run(CountingSource(1), RecordingSink()).run()
        assertEquals(listOf("content://media/external/audio/media/1"), memoryUris())
    }

    private fun remember(id: Int) {
        db.writableDatabase.execSQL(
            "INSERT INTO pipeline (uri, size, date_modified, generation_modified, outcome) " +
                "VALUES ('content://media/external/audio/media/$id', 1, 1, 1, 'failed')",
        )
    }

    private fun memoryUris(): List<String> =
        db.readableDatabase.rawQuery("SELECT uri FROM pipeline ORDER BY uri", null).use {
            buildList { while (it.moveToNext()) add(it.getString(0)) }
        }

    @Test
    fun theSweepRunsOnceAfterTheChargerCheckAndBeforeAnySongIsHandedOver() = runBlocking {
        val events = mutableListOf<String>()
        val outcome =
            run(
                    CountingSource(2),
                    object : SongSink {
                        override suspend fun process(song: Song): SinkResult {
                            events += song.displayName
                            return SinkResult.DONE
                        }
                    },
                    sweep = { events += "sweep" },
                )
                .run()
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), outcome)
        assertEquals(listOf("sweep", "track1.mp3", "track2.mp3"), events)
    }

    @Test
    fun theSweepGoesOnInAContinuationAsWellAndNeverWhereTheRunHandsNothingOver() = runBlocking {
        var sweeps = 0
        run(CountingSource(1), RecordingSink(), sweep = { sweeps++ }).run(continuation = true)
        assertEquals(1, sweeps)
        // Unplugged: the run only fills the queue; a missing permission touches nothing.
        run(CountingSource(1), RecordingSink(), pluggedIn = { false }, sweep = { sweeps++ }).run()
        run(
                CountingSource(1),
                RecordingSink(),
                state(Requirement.MANAGE_MEDIA),
                sweep = { sweeps++ },
            )
            .run()
        assertEquals(1, sweeps)
        // The owner's "Work on songs now" works unplugged while the charge allows it.
        run(CountingSource(1), RecordingSink(), pluggedIn = { false }, sweep = { sweeps++ })
            .run(manual = true)
        assertEquals(2, sweeps)
    }

    @Test
    fun theSweepIsToldWhenItMustStopTheChargerGoneOrTheBudgetSpent() = runBlocking {
        var plugged = true
        val answers = mutableListOf<Boolean>()
        run(
                CountingSource(1),
                RecordingSink(),
                pluggedIn = { plugged },
                sweep = { mayContinue ->
                    answers += mayContinue()
                    plugged = false
                    answers += mayContinue()
                    plugged = true
                    clock = 10_000L
                    answers += mayContinue()
                },
            )
            .run()
        assertEquals(listOf(true, false, false), answers)
    }

    @Test
    fun aSweepThatFailsIsLoggedAndTheSongsAreStillHandedOver() = runBlocking {
        val sink = RecordingSink()
        val outcome =
            run(CountingSource(2), sink, sweep = { error("the database cannot be read") }).run()
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), outcome)
        assertEquals(2, sink.seen.size)
    }

    @Test
    fun aSongWithoutAGrantWaitsAndDoesNotEndTheRunNorCountAsSkippedOrFailed() = runBlocking {
        // The 2nd and 4th of five have no write grant (SPEC-write-grants 3): nothing is done for
        // them, the other three are finished, and the run ends as one that emptied its queue.
        val waiting = setOf("track2.mp3", "track4.mp3")
        val sink = RecordingSink {
            if (it.displayName in waiting) SinkResult.WAITS else SinkResult.DONE
        }
        val outcome = run(CountingSource(5), sink).run()
        assertEquals(RunOutcome.HandedOver(3, StopReason.EMPTY), outcome)
        for (id in listOf(1, 3, 5)) assertEquals(QueueState.DONE, queue.state(songOf(id)))
        for (id in listOf(2, 4)) {
            assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(songOf(id)))
        }
        // Each song was handed over once: a waiting one is not tried again in the same run.
        assertEquals(5, sink.seen.size)
        assertEquals(0, queue.queuedCount())
        assertEquals(setOf(songOf(2).uri, songOf(4).uri), queue.waitingUris())
    }

    @Test
    fun aSongThatWaitsBeforeAnySongWasFinishedDoesNotStopTheRunAsOneNotReadyDoes() = runBlocking {
        val sink = RecordingSink {
            if (it.displayName == "track1.mp3") SinkResult.WAITS else SinkResult.DONE
        }
        val outcome = run(CountingSource(3), sink).run()
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3", "track3.mp3"), sink.seen)
    }

    @Test
    fun aRunOfSongsThatAllWaitEndsEmptyAndTheNextRunLeavesThemAlone() = runBlocking {
        val sink = RecordingSink { SinkResult.WAITS }
        assertEquals(RunOutcome.HandedOver(0, StopReason.EMPTY), run(CountingSource(3), sink).run())
        assertEquals(3, queue.waitingUris().size)
        val again = RecordingSink()
        assertEquals(
            RunOutcome.HandedOver(0, StopReason.EMPTY),
            run(CountingSource(3), again).run(),
        )
        assertEquals(emptyList<String>(), again.seen)
        assertEquals(3, queue.waitingUris().size)
    }

    @Test
    fun theSongsThatWaitedGoThroughTheSinkWhenTheyAreBackInTheQueue() = runBlocking {
        run(CountingSource(2), RecordingSink { SinkResult.WAITS }).run()
        queue.returnWaiting(queue.waitingUris())
        val sink = RecordingSink()
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), run(CountingSource(2), sink).run())
        assertEquals(listOf("track1.mp3", "track2.mp3"), sink.seen)
    }

    @Test
    fun aSongThatWaitsDoesNotCountForOrAgainstTheNotReadyStreak() = runBlocking {
        // One song was finished, then: not ready, waits, not ready, not ready. Three not ready in
        // a row end the run; the waiting song between them neither counts nor starts the count
        // over.
        val answers =
            mapOf(
                "track1.mp3" to SinkResult.DONE,
                "track2.mp3" to SinkResult.NOT_READY,
                "track3.mp3" to SinkResult.WAITS,
                "track4.mp3" to SinkResult.NOT_READY,
                "track5.mp3" to SinkResult.NOT_READY,
                "track6.mp3" to SinkResult.DONE,
            )
        val sink = RecordingSink { answers.getValue(it.displayName) }
        val outcome = run(CountingSource(6), sink).run()
        assertEquals(RunOutcome.HandedOver(1, StopReason.SINK_NOT_READY), outcome)
        assertEquals(5, sink.seen.size)
    }

    @Test
    fun aSongThatWaitsDoesNotCountForOrAgainstTheIoErrorStreak() = runBlocking {
        val answers =
            mapOf(
                "track1.mp3" to SinkResult.IO_ERROR,
                "track2.mp3" to SinkResult.WAITS,
                "track3.mp3" to SinkResult.IO_ERROR,
                "track4.mp3" to SinkResult.IO_ERROR,
                "track5.mp3" to SinkResult.DONE,
            )
        val sink = RecordingSink { answers.getValue(it.displayName) }
        var takenBack = 0
        val outcome = run(CountingSource(5), sink, takeBack = { takenBack++ }).run()
        assertEquals(RunOutcome.HandedOver(0, StopReason.SINK_NOT_READY), outcome)
        assertEquals(3, takenBack)
        assertEquals(4, sink.seen.size)
    }

    @Test
    fun aSongThatWaitsIsNeverHandedBackToTheSinkByTheRetryOfSetAsideSongs() = runBlocking {
        // Nothing was finished and the queue is empty after the waiting song: the run tries the
        // songs set aside once; a waiting song is not one of them.
        val sink = RecordingSink { SinkResult.WAITS }
        run(CountingSource(1), sink).run()
        assertEquals(listOf("track1.mp3"), sink.seen)
    }

    /** Songs 1 to 3, and song 9 as well once it is [later]. */
    private class ArrivingSource : MediaSource {
        var later = false
        var fails = false

        override fun volumes() = setOf("external_primary")

        override fun generation(volume: String) = if (later) 11L else 10L

        override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> {
            check(!fails) { "the media index is away" }
            val ids = if (generation == null) listOf(1, 2, 3) else listOf(9).filter { later }
            return ids.map {
                MediaRow(
                    Uri.parse("content://media/external/audio/media/$it"),
                    "Music/",
                    "track$it.mp3",
                    "audio/mpeg",
                    1_000L,
                    it.toLong(),
                    false,
                )
            }
        }

        override fun exists(uri: Uri) = true
    }

    @Test
    fun anAppThatOpensDuringARunSeesANewSongBeforeTheRunIsOver() = runBlocking {
        val source = ArrivingSource()
        var look: kotlinx.coroutines.Deferred<List<Song>?>? = null
        val answered = mutableListOf<Boolean>()
        val sink = SongSink {
            if (look == null) {
                source.later = true
                look = async { run(source, RecordingSink()).refresh() }
            }
            repeat(20) { yield() }
            answered += look!!.isCompleted
            SinkResult.DONE
        }
        run(source, sink).run()
        // Not during the first song, but before the second; the run takes the new song along.
        assertEquals(listOf(false, true, true, true), answered)
        assertEquals(listOf("track9.mp3"), look!!.await()!!.map { it.displayName })
    }

    @Test
    fun anUpdateForTheAppThatFailsDuringARunIsDoneAfterItAndTheRunGoesOn() = runBlocking {
        val source = ArrivingSource()
        var look: kotlinx.coroutines.Deferred<List<Song>?>? = null
        var songs = 0
        val sink = SongSink {
            if (++songs == 1) {
                source.later = true
                source.fails = true
                look = async { run(source, RecordingSink()).refresh() }
                repeat(20) { yield() }
            } else {
                source.fails = false
            }
            SinkResult.DONE
        }
        run(source, sink).run()
        assertEquals(3, songs)
        assertEquals(listOf("track9.mp3"), look!!.await()!!.map { it.displayName })
    }
}
