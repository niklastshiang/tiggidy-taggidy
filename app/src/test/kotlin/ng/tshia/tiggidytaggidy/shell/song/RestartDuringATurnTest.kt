package ng.tshia.tiggidytaggidy.shell.song

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.backup.BackupContent
import ng.tshia.tiggidytaggidy.backup.BackupHead
import ng.tshia.tiggidytaggidy.backup.BackupSettings
import ng.tshia.tiggidytaggidy.backup.BackupSong
import ng.tshia.tiggidytaggidy.backup.Restore
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.core.identityToJson
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.duplicates.TrashedFile
import ng.tshia.tiggidytaggidy.duplicates.TrashedFiles
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.AcoustIdKeys
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LibraryRun
import ng.tshia.tiggidytaggidy.library.LrcFile
import ng.tshia.tiggidytaggidy.library.LrcPlacement
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.MediaIndex
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.MediaRow
import ng.tshia.tiggidytaggidy.library.MediaSource
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Progress
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.RunOutcome
import ng.tshia.tiggidytaggidy.library.SafetyCopies
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongSink
import ng.tshia.tiggidytaggidy.library.StopReason
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WorkBudget
import ng.tshia.tiggidytaggidy.library.WriteGuard
import ng.tshia.tiggidytaggidy.library.inspectWithCore
import ng.tshia.tiggidytaggidy.pipeline.AskAgain
import ng.tshia.tiggidytaggidy.pipeline.AssignedSong
import ng.tshia.tiggidytaggidy.pipeline.OwnText
import ng.tshia.tiggidytaggidy.pipeline.OwnTextState
import ng.tshia.tiggidytaggidy.pipeline.OwnersLyrics
import ng.tshia.tiggidytaggidy.pipeline.OwnersWord
import ng.tshia.tiggidytaggidy.pipeline.OwnersWords
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.forgetForRestart
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.duplicates.readBackIn
import ng.tshia.tiggidytaggidy.shell.owner.TakeBack
import ng.tshia.tiggidytaggidy.shell.owner.WayBack
import ng.tshia.tiggidytaggidy.shell.settings.SettingsStore
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * "Start over" and "Suggest it after all" while the job has the song (SPEC-standings 10, 15, part
 * D; review fix F3): the REAL run, queue and stores; the tap comes before the run takes the song,
 * between the take and the end, and after the end. What the run learned for the old state must not
 * be put back over what the tap forgot, and the song must not end as done: it is work left.
 */
@RunWith(RobolectricTestRunner::class)
class RestartDuringATurnTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val queue = SongQueue(db)
    private val memory = PipelineMemory(db)
    private val identities = IdentityMemory(db)
    private val declined = Declined(db)
    private val uri: Uri = Uri.parse("content://media/external/audio/media/1")
    private val song = Song(uri, "Music/", "track1.mp3", "audio/mpeg", 1_000L, 1L)
    private val shown = FileStamp(1_000, 1_700_000_000, 42)
    private val said = "Album"
    private val active = ActiveWrites()
    private var clock = 0L

    private val source =
        object : MediaSource {
            override fun volumes() = setOf("external_primary")

            override fun generation(volume: String) = 10L

            override fun rowsModifiedAbove(volume: String, generation: Long?) =
                if (generation != null) {
                    emptyList()
                } else {
                    listOf(MediaRow(uri, "Music/", "track1.mp3", "audio/mpeg", 1_000L, 1L, false))
                }

            override fun exists(uri: Uri) = true
        }

    private val files =
        object : MediaFiles {
            override fun stamp(uri: Uri): FileStamp? = shown

            override fun canSee() = true

            override fun openRead(uri: Uri): ParcelFileDescriptor {
                val file = File(folder.root, "a.mp3").apply { writeBytes(byteArrayOf(1)) }
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }

            override fun requestWriteAccess(uris: List<Uri>) = Unit

            override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = uris.toSet()

            override fun openWrite(uri: Uri): ParcelFileDescriptor? = null

            override fun findLrc(placement: LrcPlacement): LrcFile? = null

            override fun createLrc(placement: LrcPlacement, text: String): Uri? = null

            override fun updateLrc(uri: Uri, text: String) = Unit

            override fun readLrc(uri: Uri): String? = null
        }

    private val library by lazy {
        MediaLibrary(
            files,
            { _, _ -> },
            WriteGuard(
                SafetyCopies(File(folder.root, "safety")) { Long.MAX_VALUE },
                SafetyRows(db),
                ::inspectWithCore,
            ),
            settle = {},
        )
    }

    private val words = OwnersWords()

    private val startOver by lazy {
        SongRetry(
            library,
            db,
            memory,
            identities,
            CoverMemory(db),
            TempoMemory(db),
            QualityMemory(db),
            GenreMoodMemory(db),
            CoversFound(db, File(folder.root, "found")),
            Suggestions(db, File(folder.root, "suggestions")),
            queue,
            {},
            active::whileIdle,
            words = words,
        )
    }

    private val takeBack by lazy {
        TakeBack(
            library,
            db,
            queue,
            AskAgain(memory, identities, CoverMemory(db), GenreMoodMemory(db)),
            Suggestions(db, File(folder.root, "suggestions")),
            active::whileIdle,
        )
    }

    @After fun tearDown() = db.close()

    /** The owner's taps, both of them, as the tests name them. */
    private enum class Tap {
        START_OVER,
        SUGGEST_AFTER_ALL,
    }

    private suspend fun tap(which: Tap) {
        when (which) {
            Tap.START_OVER -> assertEquals(StartedOver.Done(), startOver.startOver(song, shown))
            Tap.SUGGEST_AFTER_ALL ->
                assertEquals(
                    WayBack.Done(SuggestionItem.ALBUM),
                    takeBack.takeBack(song, shown, SuggestionItem.ALBUM, said),
                )
        }
    }

    /** What the old state's look leaves behind: a remembered miss for the file as it is. */
    private fun rememberTheOldMiss() =
        identities.remember(uri, shown, Recalled.NotFound(1u, 20_000))

    private fun theOldMissIsRemembered() = identities.recall(uri, shown) is Recalled.NotFound

    private val progress =
        object : Progress {
            override fun looking(done: Int, handsOver: Boolean) = Unit

            override fun update(done: Int, total: Int) = Unit

            override fun clear() = Unit
        }

    private fun job(sink: SongSink, cutoffMs: Long = 1_000L) =
        LibraryRun(
            MediaIndex(source, queue),
            queue,
            sink,
            { true },
            { PermissionState(Requirement.entries.associateWith { true }, false) },
            { true },
            { WorkBudget({ clock }, cutoffMs) },
            progress,
            { true },
            restarted = forgetForRestart(context, db, words),
        )

    private fun run(sink: SongSink, cutoffMs: Long = 1_000L): RunOutcome = runBlocking {
        job(sink, cutoffMs).run()
    }

    private fun theSongIsWorkLeft() = queue.next(1).map { it.uri } == listOf(uri)

    private fun forEachTap(body: (Tap) -> Unit) {
        for (which in Tap.entries) {
            db.writableDatabase.execSQL("DELETE FROM songs")
            db.writableDatabase.execSQL("DELETE FROM declined")
            db.writableDatabase.execSQL("DELETE FROM identity")
            db.writableDatabase.execSQL("DELETE FROM generations")
            clock = 0
            declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
            body(which)
        }
    }

    @Test
    fun theTapBeforeTheRunTakesTheSongLeavesTheRunsLookAndItsEndAlone() = forEachTap { which ->
        // The run only fills the queue first (unplugged), so that the owner's tap finds the song.
        run(SongSink { SinkResult.DONE })
        assertEquals(QueueState.DONE, queue.state(song))
        rememberTheOldMiss()
        runBlocking { tap(which) }
        assertEquals(which.name, QueueState.QUEUED, queue.state(song))
        var looks = 0
        // The look that comes after the tap remembers its own answer: that stays.
        run(
            SongSink {
                looks++
                assertTrue(which.name, !theOldMissIsRemembered())
                rememberTheOldMiss()
                SinkResult.DONE
            },
        )
        assertEquals(which.name, 1, looks)
        assertEquals(which.name, QueueState.DONE, queue.state(song))
        assertTrue(which.name, theOldMissIsRemembered())
    }

    @Test
    fun theTapBetweenTheTakeAndTheEndLeavesTheSongQueuedAndWhatTheRunLearnedIsDropped() =
        forEachTap { which ->
            val outcome =
                run(
                    SongSink {
                        rememberTheOldMiss()
                        runBlocking { tap(which) }
                        // The run goes on with what it read before the tap and stores it.
                        rememberTheOldMiss()
                        clock += 2_000
                        SinkResult.DONE
                    },
                )
            outcome as RunOutcome.HandedOver
            assertEquals(which.name, StopReason.BUDGET, outcome.stop)
            assertEquals("not an ended song", 0, outcome.done)
            assertEquals(which.name, QueueState.QUEUED, queue.state(song))
            assertTrue("it is work left", theSongIsWorkLeft())
            assertTrue("the stale miss is not put back", !theOldMissIsRemembered())
            // The next run looks at it again, with nothing remembered.
            var looks = 0
            clock = 0
            run(
                SongSink {
                    looks++
                    assertTrue(which.name, !theOldMissIsRemembered())
                    SinkResult.DONE
                },
            )
            assertEquals(which.name, 1, looks)
            assertEquals(which.name, QueueState.DONE, queue.state(song))
        }

    @Test
    fun theTapBetweenTheTakeAndTheEndMakesTheSameRunLookAgainWhileItHasBudget() =
        forEachTap { which ->
            var looks = 0
            val outcome =
                run(
                    SongSink {
                        looks++
                        if (looks == 1) {
                            rememberTheOldMiss()
                            runBlocking { tap(which) }
                            rememberTheOldMiss()
                        } else {
                            assertTrue(which.name, !theOldMissIsRemembered())
                        }
                        SinkResult.DONE
                    },
                )
            assertEquals(which.name, 2, looks)
            outcome as RunOutcome.HandedOver
            assertEquals(which.name, 1, outcome.done)
            assertEquals(which.name, QueueState.DONE, queue.state(song))
        }

    @Test
    fun aSongThatWentToTheTrashAndCameBackDuringATurnIsNotEndedByIt() {
        // SPEC-duplicates 19: the turn took the song before it went, and ends after it is back.
        var looks = 0
        val outcome =
            run(
                SongSink {
                    looks++
                    if (looks == 1) {
                        rememberTheOldMiss()
                        queue.remove(song)
                        val trashed = TrashedFiles(db)
                        trashed.ask(listOf(TrashedFile(uri, "T", null, "Music/track1.mp3")), 1)
                        trashed.back(trashed.all().single().id)
                        runBlocking { readBackIn(db, source, listOf(uri)) {} }
                        clock += 2_000
                    }
                    SinkResult.DONE
                },
            )
        outcome as RunOutcome.HandedOver
        assertEquals("not an ended song", 0, outcome.done)
        assertEquals(QueueState.QUEUED, queue.state(song))
        assertTrue("it is work left", theSongIsWorkLeft())
        assertTrue("what the old turn learned is gone", !theOldMissIsRemembered())
        assertEquals("no news to the owner", emptySet<Uri>(), queue.unseen())
    }

    @Test
    fun aSongTheRunSkippedOrThatThrewIsLeftQueuedByATapToo() = forEachTap { which ->
        for (answer in
            listOf<suspend () -> SinkResult>(
                { SinkResult.SKIPPED },
                { error("the lookup threw") },
                { SinkResult.NOT_READY },
            )) {
            db.writableDatabase.execSQL("DELETE FROM songs")
            db.writableDatabase.execSQL("DELETE FROM generations")
            declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
            clock = 0
            run(
                SongSink {
                    runBlocking { tap(which) }
                    clock += 2_000
                    answer()
                },
            )
            assertEquals(which.name, QueueState.QUEUED, queue.state(song))
        }
    }

    @Test
    fun theTapAfterTheEndQueuesTheSongForTheNextRun() = forEachTap { which ->
        run(SongSink { SinkResult.DONE })
        assertEquals(QueueState.DONE, queue.state(song))
        runBlocking { tap(which) }
        assertEquals(which.name, QueueState.QUEUED, queue.state(song))
        assertTrue(theSongIsWorkLeft())
    }

    private val match = Identity("r1", "Song", "Band", null, Via.TEXT, emptyList())

    private val written = shown.copy(generationModified = 43)

    /** He says which song it is while the run has it: the file has a new stamp after his write. */
    private fun assign(identity: Identity?, ownCover: Boolean = false) {
        val covers = CoverMemory(db)
        if (ownCover) covers.remember(uri, written, CoverRecalled.KeptByOwner)
        AssignedSong(db, memory, identities, covers, GenreMoodMemory(db), queue, words) {}
            .written(song, written, identity)
    }

    @Test
    fun aMatchChosenWhileTheRunHasTheSongIsStillRememberedWhenTheRunLetsGo() {
        run(
            SongSink {
                assign(match, ownCover = true)
                // The run goes on with the old file and writes over it what it learned there.
                rememberTheOldMiss()
                clock += 2_000
                SinkResult.DONE
            },
        )
        assertEquals(Recalled.Found(match), identities.recall(uri, written))
        assertEquals(CoverRecalled.KeptByOwner, CoverMemory(db).recall(uri, written))
        assertEquals(QueueState.QUEUED, queue.state(song))
        assertTrue(theSongIsWorkLeft())
    }

    @Test
    fun onlyTheNameSaidWhileTheRunHasTheSongLeavesNothingRemembered() {
        words.keep(uri, OwnersWord(written, match, ownCover = false))
        run(
            SongSink {
                assign(identity = null)
                rememberTheOldMiss()
                clock += 2_000
                SinkResult.DONE
            },
        )
        assertEquals(Recalled.New, identities.recall(uri, shown))
        assertEquals(Recalled.New, identities.recall(uri, written))
    }

    @Test
    fun startOverAfterAMatchForgetsTheMatchToo() {
        words.keep(uri, OwnersWord(shown, match, ownCover = false))
        run(
            SongSink {
                runBlocking { tap(Tap.START_OVER) }
                clock += 2_000
                SinkResult.DONE
            },
        )
        assertEquals(null, words.of(uri))
        assertEquals(Recalled.New, identities.recall(uri, shown))
    }

    /** A backup says what the song is, that its cover is his, and its tempo (SPEC-backup 13). */
    private fun restoreABackup() {
        fun prefs(name: String) = context.getSharedPreferences("restart-$name", 0)
        val store =
            SettingsStore(
                prefs("settings"),
                ExistingSongsStore(prefs("library")),
                CheckIntervalStore(prefs("library")),
                setupFinished = { true },
            )
        val media =
            object : MediaSource by source {
                override fun rowsModifiedAbove(volume: String, generation: Long?) =
                    source.rowsModifiedAbove(volume, generation).map { it.copy(stamp = shown) }

                override fun readable() = true
            }
        val said =
            BackupSong(
                song.relativePath,
                song.displayName,
                shown.size,
                song.durationMs,
                identity = identityToJson(match),
                ownCover = true,
                tempo = 90u,
            )
        val settings = BackupSettings(store) {}
        Restore(db, media, store, settings, AcoustIdKeys(prefs("acoustid")), words)
            .restore(BackupHead("12.0", 1), BackupContent(songs = listOf(said)))
    }

    private fun assertRestored() {
        assertEquals(Recalled.Found(match), identities.recall(uri, shown))
        assertEquals(CoverRecalled.KeptByOwner, CoverMemory(db).recall(uri, shown))
        assertEquals(90u, TempoMemory(db).recall(uri, shown).owners)
    }

    @Test
    fun aBackupRestoredBeforeTheRunTakesTheSongIsWhatTheRunFinds() {
        restoreABackup()
        var looks = 0
        run(
            SongSink {
                looks++
                assertRestored()
                SinkResult.DONE
            },
        )
        assertEquals(1, looks)
        assertEquals(QueueState.DONE, queue.state(song))
        assertRestored()
    }

    @Test
    fun aBackupRestoredWhileTheRunHasTheSongIsThereWhenTheRunLetsGo() {
        run(
            SongSink {
                restoreABackup()
                // The run stores what it learned before the restore, over what was restored.
                rememberTheOldMiss()
                CoverMemory(db).remember(uri, shown, CoverRecalled.NoneFound(1u, 20_000))
                clock += 2_000
                SinkResult.DONE
            },
        )
        assertRestored()
        assertEquals(QueueState.QUEUED, queue.state(song))
        assertTrue("it is work left", theSongIsWorkLeft())
    }

    @Test
    fun aBackupRestoredAfterTheEndQueuesTheSongForTheNextRun() {
        run(SongSink { SinkResult.DONE })
        assertEquals(QueueState.DONE, queue.state(song))
        restoreABackup()
        assertRestored()
        assertTrue(theSongIsWorkLeft())
    }

    private val pasted = OwnersLyrics(db)

    /** The run's lookup as it stores a miss: not over a text of the owner's (SPEC-own-lyrics 4). */
    private fun rememberNoLyrics() {
        if (!pasted.has(uri)) memory.remember(uri, shown, Memory.NoLyrics(1u, 20_000))
    }

    private fun hisTextWaits() {
        assertEquals(OwnText("his", OwnTextState.WAITING), pasted.of(uri))
        assertEquals(listOf("his"), pasted.waiting().map { it.text })
        assertEquals(Memory.New, memory.recall(uri, shown))
    }

    @Test
    fun aTextPastedBeforeTheRunTakesTheSongWaitsThroughTheRun() {
        queue.enqueue("external_primary", listOf(song), 10)
        pasted.save(uri, "his")
        run(
            SongSink {
                rememberNoLyrics()
                SinkResult.DONE
            },
        )
        hisTextWaits()
        assertEquals(QueueState.DONE, queue.state(song))
    }

    @Test
    fun aTextPastedWhileTheRunHasTheSongWaitsAfterIt() {
        run(
            SongSink {
                rememberNoLyrics()
                pasted.save(uri, "his")
                rememberNoLyrics()
                SinkResult.DONE
            },
        )
        hisTextWaits()
    }

    @Test
    fun aTextPastedAfterTheEndIsWorkForTheServiceAndOverridesTheMiss() {
        run(
            SongSink {
                rememberNoLyrics()
                SinkResult.DONE
            },
        )
        assertEquals(Memory.NoLyrics(1u, 20_000), memory.recall(uri, shown))
        pasted.save(uri, "his")
        hisTextWaits()
    }

    @Test
    fun startOverForgetsATextThatDidNotFitAndKeepsOneThatWaitsOrWasKept() {
        for (state in OwnTextState.entries) {
            queue.enqueue("external_primary", listOf(song), 10)
            pasted.save(uri, "his")
            pasted.settle(uri, "his", state)
            runBlocking { tap(Tap.START_OVER) }
            val stays = state == OwnTextState.WAITING || state == OwnTextState.KEPT
            assertEquals(state.name, stays, pasted.has(uri))
        }
    }

    @Test
    fun aTapDuringAndAfterATurnThatEndsWaitingForANetworkLeavesTheSongQueued() =
        forEachTap { which ->
            // During it: the run's end does not put the song away (SPEC-work-offline 3).
            run(
                SongSink {
                    runBlocking { tap(which) }
                    clock += 2_000
                    SinkResult.WAITS_FOR_NETWORK
                },
            )
            assertEquals(which.name, QueueState.QUEUED, queue.state(song))
            // After it: the song waits, and the tap takes it out.
            clock = 0
            declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
            run(SongSink { SinkResult.WAITS_FOR_NETWORK })
            assertEquals(which.name, QueueState.WAITING_FOR_NETWORK, queue.state(song))
            runBlocking { tap(which) }
            assertEquals(which.name, QueueState.QUEUED, queue.state(song))
        }
}
