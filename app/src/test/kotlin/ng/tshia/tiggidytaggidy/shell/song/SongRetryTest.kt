package ng.tshia.tiggidytaggidy.shell.song

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.Kept
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreMoodRecalled
import ng.tshia.tiggidytaggidy.heldWorkManager
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.NamesKept
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.LrcFile
import ng.tshia.tiggidytaggidy.library.LrcPlacement
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.SafetyCopies
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteGuard
import ng.tshia.tiggidytaggidy.library.inspectWithCore
import ng.tshia.tiggidytaggidy.pipeline.OwnTextState
import ng.tshia.tiggidytaggidy.pipeline.OwnersLyrics
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.songsWithSuggestions
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import ng.tshia.tiggidytaggidy.tempo.TempoRecalled
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SongRetryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "retry-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: PipelineMemory
    private lateinit var queue: SongQueue
    private lateinit var manager: WorkManager
    private lateinit var retry: SongRetry
    private lateinit var identities: IdentityMemory
    private lateinit var covers: CoverMemory
    private lateinit var tempos: TempoMemory
    private lateinit var qualities: QualityMemory
    private lateinit var genreMoods: GenreMoodMemory
    private lateinit var found: CoversFound
    private lateinit var folder: File
    private lateinit var suggestions: Suggestions
    private lateinit var declined: Declined

    /** The media store as the library meets it: the file's stamp now, or gone. */
    private var fileNow: FileStamp? = null
    private var openFails = false
    private var plugged = true
    private var pluggedThrows = false
    private var writeRequests = 0
    private var openedForWriting = 0

    private val files =
        object : MediaFiles {
            override fun stamp(uri: Uri): FileStamp? = fileNow

            override fun canSee() = true

            override fun openRead(uri: Uri): ParcelFileDescriptor {
                if (openFails) throw IOException("cannot be opened for the moment")
                val file = File(folder, "a.mp3").apply { writeBytes(byteArrayOf(1)) }
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }

            override fun requestWriteAccess(uris: List<Uri>) {
                writeRequests++
            }

            override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = uris.toSet()

            override fun openWrite(uri: Uri): ParcelFileDescriptor? {
                openedForWriting++
                return null
            }

            override fun findLrc(placement: LrcPlacement): LrcFile? = null

            override fun createLrc(placement: LrcPlacement, text: String): Uri? = null

            override fun updateLrc(uri: Uri, text: String) = Unit

            override fun readLrc(uri: Uri): String? = null
        }

    /** The process's claims: a job, the service, an undo or another tap holds one by claiming. */
    private val active = ActiveWrites()

    private val library by lazy {
        MediaLibrary(
            files,
            { _, _ -> },
            WriteGuard(
                SafetyCopies(File(folder, "safety")) { Long.MAX_VALUE },
                SafetyRows(db),
                ::inspectWithCore,
            ),
            settle = {},
        )
    }

    private val row = TestRows.bare(1, origin = Origin.BACKLOG)
    private val song = Song(row.uri, "Download/", row.displayName, "audio/mpeg", 180_000L, 1L)

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = PipelineMemory(db)
        queue = SongQueue(db)
        manager = heldWorkManager(context)
        identities = IdentityMemory(db)
        covers = CoverMemory(db)
        tempos = TempoMemory(db)
        qualities = QualityMemory(db)
        genreMoods = GenreMoodMemory(db)
        folder = File(context.filesDir, "retry-found-${System.nanoTime()}")
        folder.mkdirs()
        found = CoversFound(db, folder)
        suggestions = Suggestions(db, File(folder, "suggestions"))
        declined = Declined(db)
        retry =
            SongRetry(
                library,
                db,
                memory,
                identities,
                covers,
                tempos,
                qualities,
                genreMoods,
                found,
                suggestions,
                queue,
                { LibraryScheduler(manager).enqueueFollowUp(ExistingWorkPolicy.KEEP) },
                active::whileIdle,
                pluggedIn = {
                    if (pluggedThrows) error("the plug cannot be read")
                    plugged
                },
            )
        fileNow = row.stamp
        queue.enqueue("external_primary", listOf(song), 1)
        queue.markDone(song)
    }

    private fun startOver(at: FileStamp = row.stamp): StartedOver = runBlocking {
        retry.startOver(song, at)
    }

    private fun followUps() =
        manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get()

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        folder.deleteRecursively()
    }

    private fun state() =
        SongStateBuilder(recall = memory::recall)
            .build(row, song, song.uri in queue.queuedUris(), SettingsSnapshot())

    @Test
    fun retryClearsTheMemoryRequeuesTheSongAndStartsOneRun() {
        memory.remember(song.uri, row.stamp, Memory.NoLyrics(1u, 20_000))
        assertTrue(state().rememberedMisses)

        assertEquals(StartedOver.Done(), startOver())

        assertEquals(Memory.New, memory.recall(song.uri, row.stamp))
        assertEquals(QueueState.QUEUED, queue.state(song))
        assertEquals(Origin.BACKLOG, queue.origin(song))
        val work = manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get().single()
        assertFalse(work.state.isFinished)
        val after = state()
        assertEquals(LyricsLine.Queued, after.lyrics.line)
        assertFalse(after.rememberedMisses)
    }

    @Test
    fun aTextSavedWithoutTimesStaysWhileTheFileHoldsItAndGoesOnceThatWasUndone() {
        val texts = OwnersLyrics(db)
        val index = SongIndex(db)
        fun kept(inFile: String?, stamp: FileStamp = row.stamp): Boolean {
            texts.save(song.uri, "one\n\ntwo")
            texts.settle(song.uri, "one\n\ntwo", OwnTextState.KEPT)
            index.put(row.copy(plainText = inFile, stamp = stamp))
            assertEquals(StartedOver.Done(), startOver())
            return texts.has(song.uri)
        }
        assertTrue("the file holds it", kept("one\n\ntwo"))
        assertTrue("only the blank lines and the ends differ", kept("one \r\ntwo\n"))
        assertFalse("undone, no lyrics", kept(null))
        assertFalse("undone, the lyrics before", kept("others"))
        val behind = row.stamp.copy(size = row.stamp.size + 1)
        assertTrue("the index is behind, so nobody can tell", kept(null, behind))
    }

    @Test
    fun busy_aJobAServiceAnUndoOrAnotherTapHoldsTheSongSoNothingIsForgotten() {
        memory.remember(song.uri, row.stamp, Memory.Failed)
        identities.remember(song.uri, row.stamp, Recalled.NotFound(2u, 20_000))
        declined.decline(song.uri, SuggestionItem.ALBUM, "X", "")
        assertTrue(active.claimWrite(song.uri))

        assertEquals(StartedOver.Busy, startOver())

        assertEquals(Memory.Failed, memory.recall(song.uri, row.stamp))
        assertTrue(identities.recall(song.uri, row.stamp) is Recalled.NotFound)
        assertTrue(declined.holds(song.uri, SuggestionItem.ALBUM, null))
        assertEquals(QueueState.DONE, queue.state(song))
        assertTrue("no run is asked for", followUps().isEmpty())
        active.releaseWrite(song.uri)
        assertEquals("the claim is free again", StartedOver.Done(), startOver())
    }

    @Test
    fun changed_aViewThatMayBeBehindForgetsNothingAndQueuesNothing() {
        memory.remember(song.uri, row.stamp, Memory.Failed)
        val behind = row.stamp.copy(size = row.stamp.size + 1)

        // The view's stamp is not the file's (the file changed, or the view is behind).
        assertEquals(StartedOver.Changed, startOver(at = behind))
        fileNow = behind
        assertEquals(StartedOver.Changed, startOver())

        assertEquals(Memory.Failed, memory.recall(song.uri, row.stamp))
        assertEquals(QueueState.DONE, queue.state(song))
        assertTrue(followUps().isEmpty())
    }

    @Test
    fun gone_aFileThatIsNotThereOrCannotBeOpenedChangesNothing() {
        memory.remember(song.uri, row.stamp, Memory.Failed)
        fileNow = null
        assertEquals("not in the media store", StartedOver.Gone, startOver())
        fileNow = row.stamp
        openFails = true
        assertEquals("cannot be opened for the moment", StartedOver.Gone, startOver())

        assertEquals(Memory.Failed, memory.recall(song.uri, row.stamp))
        assertEquals(QueueState.DONE, queue.state(song))
        assertTrue(followUps().isEmpty())
    }

    private fun coverSuggestion() =
        Suggestion(
            song.uri,
            row.stamp,
            SuggestionItem.COVER,
            SuggestionKind.FILLS,
            null,
            "",
            "archive",
            true,
        )

    private fun pictures() = File(folder, "suggestions").listFiles()?.size ?: 0

    @Test
    fun theSuggestedPicturesGoAfterTheCommitAndStayWithTheirRowsWhenTheTransactionRollsBack() {
        suggestions.put(coverSuggestion(), byteArrayOf(1, 2, 3))
        assertEquals(1, pictures())
        memory.remember(song.uri, row.stamp, Memory.Failed)
        // The queue's table is unusable: the suggestions are forgotten first, the requeue fails.
        db.writableDatabase.execSQL("ALTER TABLE songs RENAME TO songs_away")

        assertEquals(StartedOver.NoRoom, startOver())

        // The rows are back with the rollback, and so is the picture they name.
        assertEquals(1, suggestions.all(song.uri).size)
        assertEquals(1, pictures())
        assertTrue(
            suggestions.of(song.uri, row.stamp).single().after.let {
                File(folder, "suggestions/$it").isFile
            },
        )
        db.writableDatabase.execSQL("ALTER TABLE songs_away RENAME TO songs")

        assertEquals(StartedOver.Done(), startOver())

        assertTrue(suggestions.all(song.uri).isEmpty())
        assertEquals("the file goes after the commit", 0, pictures())
    }

    @Test
    fun gone_aSongTheQueueDoesNotKnowForgetsNothingAndPromisesNoLook() {
        memory.remember(song.uri, row.stamp, Memory.Failed)
        identities.remember(song.uri, row.stamp, Recalled.NotFound(1u, 20_000))
        queue.remove(song)
        // remove() dropped the pipeline memory with the row; put it back as a kill between the
        // queue's removal and the rest would leave the other stores.
        identities.remember(song.uri, row.stamp, Recalled.NotFound(1u, 20_000))

        assertEquals(StartedOver.Gone, startOver())

        assertTrue(identities.recall(song.uri, row.stamp) is Recalled.NotFound)
        assertEquals(null, queue.state(song))
        assertTrue("no run is asked for", followUps().isEmpty())
    }

    @Test
    fun whatFollowsTheCommitCannotTurnTheNoteIntoAFailure() {
        // Review fix F8: after the commit the song is queued and the memories are gone, so the
        // note must not say "nothing was changed": a cleanup that throws, or a plug that cannot be
        // read, ends Done.
        memory.remember(song.uri, row.stamp, Memory.Failed)
        db.writableDatabase.execSQL("ALTER TABLE covers_found RENAME TO covers_found_away")
        pluggedThrows = true

        assertEquals(StartedOver.Done(), startOver())

        assertEquals(Memory.New, memory.recall(song.uri, row.stamp))
        assertEquals(QueueState.QUEUED, queue.state(song))
        assertEquals(1, followUps().size)
    }

    @Test
    fun noRoom_aDatabaseErrorRollsBackEverythingTheTransactionDid() {
        memory.remember(song.uri, row.stamp, Memory.Failed)
        identities.remember(song.uri, row.stamp, Recalled.NotFound(1u, 20_000))
        tempos.remember(song.uri, row.stamp, Heard.Measured(98.0))
        // The queue's table is unusable: the memories are forgotten first and the requeue fails.
        db.writableDatabase.execSQL("ALTER TABLE songs RENAME TO songs_away")

        assertEquals(StartedOver.NoRoom, startOver())

        assertEquals(Memory.Failed, memory.recall(song.uri, row.stamp))
        assertTrue(identities.recall(song.uri, row.stamp) is Recalled.NotFound)
        assertEquals(Heard.Measured(98.0), tempos.recall(song.uri, row.stamp).heard)
        assertTrue("no run is asked for", followUps().isEmpty())
    }

    @Test
    fun theTapWritesNothingAndAsksForNoWriteAccessInEitherMode() {
        // "Just do it" writes in the run that follows, for any song, never at the tap: the tap has
        // no write path at all (SPEC-standings 24), so what the system saw is nothing.
        memory.remember(song.uri, row.stamp, Memory.Failed)
        assertEquals(StartedOver.Done(), startOver())
        assertEquals(0, writeRequests)
        assertEquals(0, openedForWriting)
    }

    @Test
    fun aSongInEveryStateOfTheQueueIsWorkLeftAfterwardsAndTheRunIsAskedForOnce() {
        for (state in listOf(QueueState.DONE, QueueState.SKIPPED, QueueState.QUEUED)) {
            db.writableDatabase.execSQL("UPDATE songs SET state = ?", arrayOf(state.name))
            memory.remember(song.uri, row.stamp, Memory.Failed)
            assertEquals(StartedOver.Done(), startOver())
            assertEquals("from $state", QueueState.QUEUED, queue.state(song))
            assertTrue("the next run takes it", song.uri in queue.next(10).map { it.uri })
        }
        assertEquals(1, followUps().size)
    }

    @Test
    fun theFollowUpRunIsAskedForAfterTheCommitNotInsideTheTransactionAndTheNoteSaysTheCharger() {
        var seen: Pair<Boolean, QueueState?>? = null
        // The scheduler is the real one; what it was asked for is read after the call.
        memory.remember(song.uri, row.stamp, Memory.Failed)
        plugged = false
        assertEquals(StartedOver.Done(waitsForCharger = true), startOver())
        seen = db.writableDatabase.inTransaction() to queue.state(song)
        assertEquals(false to QueueState.QUEUED, seen)
        assertEquals(1, followUps().size)
    }

    @Test
    fun aSongTheJobLeftAloneAfterAnUndoIsBroughtBackToWork() {
        // The taken-back write: the job and the service leave the song alone until Start over.
        memory.remember(song.uri, row.stamp, Memory.Failed)
        queue.markSkipped(song)
        assertEquals(StartedOver.Done(), startOver())
        assertEquals(Memory.New, memory.recall(song.uri, row.stamp))
        assertEquals(QueueState.QUEUED, queue.state(song))
        assertEquals(LyricsLine.Queued, state().lyrics.line)
    }

    @Test
    fun retryClearsWhatIdentifyCoverAndTempoRememberToo() {
        identities.remember(song.uri, row.stamp, Recalled.NotFound(2u, 20_000))
        covers.remember(song.uri, row.stamp, CoverRecalled.KeptByOwner)
        tempos.remember(song.uri, row.stamp, Heard.Measured(98.0))
        tempos.rememberOwners(song.uri, row.stamp, 196u)
        startOver()
        assertEquals(TempoRecalled(), tempos.recall(song.uri, row.stamp))
        assertEquals(Recalled.New, identities.recall(song.uri, row.stamp))
        assertEquals(CoverRecalled.New, covers.recall(song.uri, row.stamp))
    }

    @Test
    fun retryMakesTheSongDueForTheDeepCheckAgainAndOnlyThatSong() {
        // SPEC-quality-check 5 and 6: Retry is one of the things that make a song due.
        val other = Uri.parse("content://media/external/audio/media/2")
        val found = DeepCheck.Checked(16_100u, 0u, false)
        qualities.remember(song.uri, row.stamp, found)
        qualities.rememberUnsupported(other, row.stamp)
        startOver()
        assertEquals(Examined.NotYet, qualities.recall(song.uri, row.stamp))
        assertEquals(Examined.Unsupported, qualities.recall(other, row.stamp))
    }

    @Test
    fun retryDropsTheCoversTheSwipeFoundForThatSongOnly() {
        // SPEC-cover 13, from release 6 on: what is kept goes when the owner taps Retry.
        val other = Uri.parse("content://media/external/audio/media/2")
        val front = Kept(Candidate.FromArchive(byteArrayOf(1), "release/r", "LP", 1990, false))
        found.remember(song.uri, row.stamp, listOf(front))
        found.remember(other, row.stamp, listOf(front))
        startOver()
        assertEquals(0, found.recall(song.uri, row.stamp).size)
        assertEquals(1, found.recall(other, row.stamp).size)
        assertEquals(1, folder.listFiles()!!.size)
    }

    @Test
    fun retryClearsWhatGenreMoodRemembersTooAlsoACannotBeHeard() {
        genreMoods.remember(
            song.uri,
            row.stamp,
            genre = Field.cannotBeHeard(),
            mood = Field.found(listOf("Dark")),
        )
        startOver()
        assertEquals(GenreMoodRecalled(), genreMoods.recall(song.uri, row.stamp))
    }

    @Test
    fun aSecondRetryDoesNotStackRuns() {
        memory.remember(song.uri, row.stamp, Memory.Failed)
        startOver()
        memory.remember(song.uri, row.stamp, Memory.Failed)
        startOver()
        assertEquals(
            1,
            manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get().size,
        )
    }

    @Test
    fun aWaitingTextGoesToo() {
        memory.remember(song.uri, row.stamp, Memory.Waiting("la la"))
        startOver()
        assertTrue(memory.waiting().isEmpty())
    }

    @Test
    fun aNameTheOwnerKeptStaysThroughStartOverLikeEveryNo() {
        // Release 8 (SPEC-standings 20, SPEC-suggestions 9): Start over keeps the noes again.
        val kept = NamesKept(db)
        kept.keep(song.uri, "Band", "Song")
        startOver()
        assertTrue(kept.isKept(song.uri, "Band", "Song"))
    }

    @Test
    fun theSuggestionsOfTheSongGoWithStartOverAndItsNoesStay() {
        val other = TestRows.uri(2)
        for (uri in listOf(song.uri, other)) {
            suggestions.put(
                Suggestion(
                    uri,
                    row.stamp,
                    SuggestionItem.BPM,
                    SuggestionKind.FILLS,
                    null,
                    "99",
                    null,
                    true,
                ),
            )
            declined.decline(uri, SuggestionItem.ALBUM, "X", "")
        }
        startOver()
        assertTrue(suggestions.all(song.uri).isEmpty())
        assertTrue(declined.holds(song.uri, SuggestionItem.ALBUM, null))
        assertEquals(1, suggestions.all(other).size)
        assertTrue(declined.holds(other, SuggestionItem.ALBUM, null))
    }

    @Test
    fun retryTakesTheNameThatDiffersOffTheListsLineAndNothingBringsItBack() {
        val index = ng.tshia.tiggidytaggidy.shell.index.SongIndex(db)
        index.put(row.copy(title = "Band", artist = "Song"))
        identities.remember(
            song.uri,
            row.stamp,
            Recalled.NotFound(
                1u,
                20_000,
                ng.tshia.tiggidytaggidy.core.Suggestion(
                    "Song",
                    "Band",
                    ng.tshia.tiggidytaggidy.core.SuggestionKind.SWAPPED,
                ),
            ),
        )
        val differs =
            ng.tshia.tiggidytaggidy.pipeline.NameDiffers(
                identities,
                suggestions,
                declined,
                index::get,
            ) {
                index.all()
            }
        differs.sync(song.uri)
        assertEquals(setOf(song.uri), songsWithSuggestions(index.all(), suggestions))
        startOver()
        // The row went with Retry, the memory too: the line is gone at once, and a sync keeps it
        // so.
        assertEquals(emptySet<Uri>(), songsWithSuggestions(index.all(), suggestions))
        assertFalse(differs.sync(song.uri))
        assertEquals(emptySet<Uri>(), songsWithSuggestions(index.all(), suggestions))
    }
}
