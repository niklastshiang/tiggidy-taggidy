package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LrcFile
import ng.tshia.tiggidytaggidy.library.LrcPlacement
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.NoOf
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
import ng.tshia.tiggidytaggidy.pipeline.AskAgain
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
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
 * The owner's way back for one declined item (SPEC-standings 9, 10, 14, 15), over the REAL
 * [MediaLibrary] (with the system's behaviour faked at its boundary: a stamp, gone, changed), the
 * real queue database, noes, memories and queue. Every row of the two tables of the spec is a test:
 * who can hold the file's stamp, and the ways the take-back can end.
 */
@RunWith(RobolectricTestRunner::class)
class TakeBackTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val queue = SongQueue(db)
    private val declined = Declined(db)
    private val identities = IdentityMemory(db)
    private val covers = CoverMemory(db)
    private val index = SongIndex(db)
    private val uri: Uri = TestRows.uri(1)
    private val otherUri: Uri = TestRows.uri(2)
    private val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val shown = FileStamp(1_000, 1_700_000_000, 42)
    private val said = "Album"

    /** The media store as the library meets it: the file's stamp now, or gone. */
    private var fileNow: FileStamp? = shown
    private var openFails = false
    private var writeRequests = 0
    private var openedForWriting = 0

    private val files =
        object : MediaFiles {
            override fun stamp(uri: Uri): FileStamp? = fileNow

            override fun canSee() = true

            override fun openRead(uri: Uri): ParcelFileDescriptor {
                if (openFails) throw IOException("cannot be opened for the moment")
                val file = File(folder.root, "a.mp3").apply { writeBytes(byteArrayOf(1)) }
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

    /** The process's claims: a job, the service, an undo or another tap holds one by claiming. */
    private val active = ActiveWrites()

    private val takeBack by lazy {
        TakeBack(
            library,
            db,
            queue,
            AskAgain(PipelineMemory(db), identities, covers, GenreMoodMemory(db)),
            suggestions,
            active::whileIdle,
            followUp = { followUps() },
            pluggedIn = {
                if (pluggedThrows) error("the plug cannot be read")
                plugged
            },
            leftAlone = pipeline::isLeftAlone,
            judge = { judge() },
        )
    }

    private val pipeline = PipelineMemory(db)

    /** What the judging of a left-alone song does. */
    private var judge: () -> Unit = {}

    /** What the follow-up run does when it is started; counted by its calls. */
    private var followUps: () -> Unit = {}
    private var followUpsStarted = 0
    private var plugged = true
    private var pluggedThrows = false

    @After fun tearDown() = db.close()

    private fun setUp(state: QueueState = QueueState.DONE) {
        queue.enqueue("v", listOf(song), 1)
        queue.enqueue("v", listOf(Song(otherUri, "Music/", "b.mp3", "audio/mpeg", 1, 1)), 1)
        when (state) {
            QueueState.DONE -> queue.markDone(song)
            QueueState.SKIPPED -> queue.markSkipped(song)
            else -> Unit
        }
        index.put(TestRows.complete(1).copy(stamp = shown))
    }

    private fun tap(item: SuggestionItem = SuggestionItem.ALBUM, at: FileStamp = shown): WayBack =
        runBlocking {
            takeBack.takeBack(song, at, item, said)
        }

    private fun noes() = declined.all().map { it.uri to it.item }.toSet()

    private fun nothingChanged(before: Set<Pair<Uri, SuggestionItem>>, label: String) {
        assertEquals("$label: the noes", before, noes())
        assertEquals("$label: the queue", QueueState.DONE, queue.state(song))
        assertEquals("$label: no write request", 0, writeRequests)
        assertEquals("$label: nothing opened for writing", 0, openedForWriting)
    }

    // ---- the ways to end (rule 15) ----

    @Test
    fun done_theNoOfThatItemIsGoneItsMissIsForgottenForTheViewsStampAndTheSongIsQueued() {
        setUp()
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
        declined.decline(uri, SuggestionItem.ALBUM, null, said)
        declined.decline(uri, SuggestionItem.YEAR, "2001", "1999")
        declined.decline(otherUri, SuggestionItem.ALBUM, "Hits", said)
        identities.remember(uri, shown, Recalled.NotFound(1u, 20_000))
        covers.remember(uri, shown, CoverRecalled.NoneFound(1u, 20_000))

        assertEquals(WayBack.Done(SuggestionItem.ALBUM), tap())

        assertEquals(
            "only the other item and the other song keep their no",
            setOf(uri to SuggestionItem.YEAR, otherUri to SuggestionItem.ALBUM),
            noes(),
        )
        assertEquals(Recalled.New, identities.recall(uri, shown))
        assertTrue(
            "another item's miss stays",
            covers.recall(uri, shown) is CoverRecalled.NoneFound,
        )
        assertEquals("the song counts as work left", QueueState.QUEUED, queue.state(song))
        assertEquals("the other song was queued before", 2, queue.queuedCount())
    }

    @Test
    fun alreadyGone_aSecondTapFindsNoNoAndChangesNothingElse() {
        setUp()
        identities.remember(uri, shown, Recalled.NotFound(1u, 20_000))
        declined.decline(uri, SuggestionItem.YEAR, "2001", "1999")
        val before = noes()

        assertEquals(WayBack.AlreadyGone, tap(SuggestionItem.ALBUM))

        nothingChanged(before, "already gone")
        assertTrue(
            "its memory is not touched on the word of a no that is not there",
            identities.recall(uri, shown) is Recalled.NotFound,
        )
    }

    @Test
    fun aNoGivenWhileTheFileSaidSomethingElseIsNotTakenBackOnTheViewsWord() {
        setUp()
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", "a newer file said this")
        val before = noes()

        assertEquals(WayBack.AlreadyGone, tap(SuggestionItem.ALBUM))

        nothingChanged(before, "said another")
    }

    @Test
    fun changed_theFileIsNotWhatTheViewShowedSoNothingIsDeletedOrQueued() {
        setUp()
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
        identities.remember(uri, shown, Recalled.NotFound(1u, 20_000))
        val before = noes()
        fileNow = FileStamp(1_100, 1_700_000_500, 43)

        assertEquals(WayBack.Changed, tap())

        nothingChanged(before, "changed")
        assertTrue(identities.recall(uri, shown) is Recalled.NotFound)
    }

    @Test
    fun gone_aFileThatIsNotThereOrCannotBeOpenedChangesNothing() {
        setUp()
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
        val before = noes()

        fileNow = null
        assertEquals("not in the media store", WayBack.Gone, tap())
        nothingChanged(before, "gone")

        fileNow = shown
        openFails = true
        assertEquals("cannot be opened for the moment", WayBack.Gone, tap())
        nothingChanged(before, "cannot be opened")
    }

    @Test
    fun gone_aSongTheQueueDoesNotKnowEndsGoneAndDeletesNothing() {
        setUp()
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
        identities.remember(uri, shown, Recalled.NotFound(1u, 20_000))
        val before = noes()
        // The file left the queue (a kill after the queue's removal, before the index's).
        queue.remove(song)

        assertEquals(WayBack.Gone, tap())

        assertEquals("the no stays: no look would come", before, noes())
        assertTrue("so does the memory", identities.recall(uri, shown) is Recalled.NotFound)
        assertEquals(null, queue.state(song))
        assertEquals(0, followUpsStarted)
    }

    @Test
    fun busy_aJobAServiceAnUndoOrAnotherTapHoldsTheSongSoNothingIsChanged() {
        setUp()
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
        val before = noes()
        assertTrue(active.claimWrite(uri))

        assertEquals(WayBack.Busy, tap())

        nothingChanged(before, "busy")
        active.releaseWrite(uri)
        assertEquals("the claim is free again", WayBack.Done(SuggestionItem.ALBUM), tap())
    }

    @Test
    fun whatFollowsTheCommitCannotTurnTheNoteIntoAFailure() {
        // Review fix F8: the no is gone and the song is queued, so a plug that cannot be read
        // after the commit still ends Done.
        setUp()
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
        pluggedThrows = true

        assertEquals(WayBack.Done(SuggestionItem.ALBUM), tap())

        assertEquals(QueueState.QUEUED, queue.state(song))
    }

    @Test
    fun noRoom_aDatabaseErrorRollsBackEverythingTheTransactionDid() {
        setUp()
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
        identities.remember(uri, shown, Recalled.NotFound(1u, 20_000))
        val before = noes()
        // The queue's table is unusable: the no is deleted first and the requeue then fails.
        db.writableDatabase.execSQL("ALTER TABLE songs RENAME TO songs_away")

        assertEquals(WayBack.NoRoom, tap())

        assertEquals("the no is back with the rolled back transaction", before, noes())
        assertTrue("so is the memory", identities.recall(uri, shown) is Recalled.NotFound)
        assertEquals(0, writeRequests)
    }

    // ---- what the app does next (rule 12, app-shell-108) ----

    private fun ending(state: QueueState = QueueState.DONE) {
        setUp(state)
        followUps = { followUpsStarted++ }
    }

    @Test
    fun theFollowUpRunIsStartedOnceAfterTheCommitAndNotInsideTheTransaction() {
        ending()
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
        var seen: Triple<Boolean, QueueState?, Int>? = null
        followUps = {
            followUpsStarted++
            seen =
                Triple(
                    db.writableDatabase.inTransaction(),
                    queue.state(song),
                    declined.all().count { it.uri == uri },
                )
        }

        assertEquals(WayBack.Done(SuggestionItem.ALBUM), tap())

        assertEquals(1, followUpsStarted)
        assertEquals(
            "after the commit: no transaction open, the song queued, its no gone",
            Triple(false, QueueState.QUEUED, 0),
            seen,
        )
    }

    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }

    private fun keptSuggestion(item: SuggestionItem) =
        suggestions.put(
            Suggestion(uri, shown, item, SuggestionKind.DIFFERS, "2012", "2009", "test", true),
        )

    @Test
    fun aNoOnASuggestionThatWasKeptSaysSoAndAsksForNoLookAndTheSongStaysQueued() {
        // A no hides a waiting suggestion, it does not delete it (the phone, 2026-12-23: the
        // suggestion "2012 -> 2009" was back at once, the note promised the next run).
        ending()
        keptSuggestion(SuggestionItem.YEAR)
        declined.decline(uri, SuggestionItem.YEAR, "2009", said)

        assertEquals(
            WayBack.Done(SuggestionItem.YEAR, suggestionBack = true),
            tap(SuggestionItem.YEAR),
        )

        assertEquals("nothing has to be looked for: no follow-up run", 0, followUpsStarted)
        assertEquals(
            "the song is still queued, as every tap leaves it",
            QueueState.QUEUED,
            queue.state(song),
        )
        assertTrue(
            "the suggestion is still there",
            suggestions.has(uri, shown, SuggestionItem.YEAR),
        )
    }

    @Test
    fun aNoWhoseSuggestionWasRemovedIsLookedForAgainAndTheNoteSaysNoSuggestionIsBack() {
        ending()
        declined.decline(uri, SuggestionItem.YEAR, "2009", said)

        assertEquals(WayBack.Done(SuggestionItem.YEAR), tap(SuggestionItem.YEAR))

        assertEquals(1, followUpsStarted)
    }

    @Test
    fun aSongTheAppLeavesAloneIsPromisedNoRun() {
        // The run keeps such a song out of the queue (LibraryRun, F15): a promise would be false.
        for (failed in listOf(true, false)) {
            ending()
            followUpsStarted = 0
            if (failed) pipeline.remember(uri, shown, Memory.Failed)
            else pipeline.rememberTakenBack(uri, shown)
            declined.decline(uri, SuggestionItem.COVER, null, said)

            assertEquals(
                "failed: $failed",
                WayBack.Done(SuggestionItem.COVER, leftAlone = true),
                tap(SuggestionItem.COVER),
            )

            assertEquals("no run is asked for", 0, followUpsStarted)
            assertTrue("the no is gone all the same", noes().isEmpty())
        }
    }

    @Test
    fun aDifferenceOfALeftAloneSongIsJudgedAtOnceAndIsBack() {
        ending()
        pipeline.rememberTakenBack(uri, shown)
        declined.decline(uri, SuggestionItem.YEAR, "2009", said)
        judge = { keptSuggestion(SuggestionItem.YEAR) }

        assertEquals(
            WayBack.Done(SuggestionItem.YEAR, suggestionBack = true),
            tap(SuggestionItem.YEAR),
        )

        assertEquals(0, followUpsStarted)
    }

    @Test
    fun aDifferenceOfAnySongIsJudgedAtOnceAndIsBackWhetherOrNotTheViewIsBuiltMeanwhile() {
        // Without the judging here the note depended on a build of the view that judged the song
        // between the commit and the read (CI, 2026-12-30 and 2026-12-31).
        ending()
        declined.decline(uri, SuggestionItem.YEAR, "2009", said)
        var noesThen = -1
        judge = {
            noesThen = noes().size
            keptSuggestion(SuggestionItem.YEAR)
        }

        assertEquals(
            WayBack.Done(SuggestionItem.YEAR, suggestionBack = true),
            tap(SuggestionItem.YEAR),
        )

        assertEquals("judged once the no is gone", 0, noesThen)
        assertEquals("nothing has to be looked for", 0, followUpsStarted)
        assertEquals(QueueState.QUEUED, queue.state(song))
    }

    @Test
    fun aJudgingThatThrowsLeavesTheTapOfAnySongDone() {
        ending()
        declined.decline(uri, SuggestionItem.YEAR, "2009", said)
        judge = { error("cannot be judged") }

        assertEquals(WayBack.Done(SuggestionItem.YEAR), tap(SuggestionItem.YEAR))

        assertEquals("the run looks for it", 1, followUpsStarted)
    }

    @Test
    fun aJudgingThatThrowsLeavesTheTapDone() {
        ending()
        pipeline.rememberTakenBack(uri, shown)
        declined.decline(uri, SuggestionItem.YEAR, "2009", said)
        judge = { error("cannot be judged") }

        assertEquals(
            WayBack.Done(SuggestionItem.YEAR, leftAlone = true),
            tap(SuggestionItem.YEAR),
        )
    }

    @Test
    fun aFailureOfAnotherStateOfTheFileDoesNotLeaveTheSongAlone() {
        ending()
        pipeline.remember(uri, shown.copy(size = shown.size + 1), Memory.Failed)
        declined.decline(uri, SuggestionItem.YEAR, "2009", said)

        assertEquals(WayBack.Done(SuggestionItem.YEAR), tap(SuggestionItem.YEAR))

        assertEquals(1, followUpsStarted)
    }

    @Test
    fun aKeptSuggestionWithAMissThatWasForgottenStillAsksForALook() {
        ending()
        keptSuggestion(SuggestionItem.YEAR)
        declined.decline(uri, SuggestionItem.YEAR, "2009", said)
        identities.remember(uri, shown, Recalled.NotFound(1u, 20_000))

        assertEquals(
            WayBack.Done(SuggestionItem.YEAR, suggestionBack = true),
            tap(SuggestionItem.YEAR),
        )

        assertEquals("a forgotten miss is something to look for", 1, followUpsStarted)
    }

    @Test
    fun anotherNoOfTheSameItemThatStillHoldsKeepsTheSuggestionHidden() {
        ending()
        keptSuggestion(SuggestionItem.YEAR)
        declined.decline(uri, SuggestionItem.YEAR, "2009", said)
        declined.decline(uri, SuggestionItem.YEAR, "2010", said)

        val answer = runBlocking {
            takeBack.takeBack(song, shown, SuggestionItem.YEAR, said, NoOf.Given("2009"))
        }

        assertEquals(
            "the suggestion stays hidden by the other no",
            WayBack.Done(SuggestionItem.YEAR),
            answer,
        )
        assertEquals(1, followUpsStarted)
    }

    @Test
    fun noOtherEndStartsAFollowUpRun() {
        ending()
        // Already gone, changed, gone, busy: nothing was committed, so nothing is asked of the job.
        assertEquals(WayBack.AlreadyGone, tap())
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
        assertEquals(WayBack.Changed, tap(at = shown.copy(size = 1)))
        fileNow = null
        assertEquals(WayBack.Gone, tap())
        fileNow = shown
        assertTrue(active.claimWrite(uri))
        assertEquals(WayBack.Busy, tap())
        active.releaseWrite(uri)
        // No room: the transaction is rolled back.
        db.writableDatabase.execSQL("ALTER TABLE songs RENAME TO songs_away")
        assertEquals(WayBack.NoRoom, tap())
        assertEquals(0, followUpsStarted)
    }

    @Test
    fun aKillBetweenTheCommitAndTheFollowUpLeavesTheSongQueuedForTheNextRun() {
        // What a killed process leaves is what the commit made: the no gone and the song queued.
        // The
        // follow-up call is the only thing missing, and the next run of the job takes the song
        // (CLAUDE.md "Work left": the way back to work is in the commit, not in the call).
        ending()
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
        followUps = {
            throw IllegalStateException("the process ended before the run was asked for")
        }

        val answer = tap()

        assertEquals("the commit stands", WayBack.Done(SuggestionItem.ALBUM), answer)
        assertEquals(QueueState.QUEUED, queue.state(song))
        assertTrue("the next run takes it", song.uri in queue.next(10).map { it.uri })
        assertTrue("it counts as work left", queue.queuedCount() > 0)
        assertEquals(
            emptySet<Pair<Uri, SuggestionItem>>(),
            noes() - (otherUri to SuggestionItem.ALBUM),
        )
    }

    @Test
    fun theNoteSaysTheChargerWhereTheJobWillNotHandTheSongOverUnplugged() {
        // LibraryRun hands songs over only while plugged in (a manual run apart): unplugged, every
        // item waits for the charger, whichever it is. Plugged in, the follow-up run is next.
        for (item in SuggestionItem.entries) {
            for (isPlugged in listOf(true, false)) {
                setUpAgain()
                declined.decline(uri, item, "x", said)
                plugged = isPlugged
                assertEquals(
                    "$item plugged=$isPlugged",
                    WayBack.Done(item, waitsForCharger = !isPlugged),
                    tap(item),
                )
            }
        }
    }

    private fun setUpAgain() {
        db.writableDatabase.execSQL("DELETE FROM songs")
        db.writableDatabase.execSQL("DELETE FROM declined")
        setUp()
    }

    // ---- who can hold the file's stamp at the same time (rule 10): one row, one test ----

    private class Holder(val name: String, val happens: TakeBackTest.() -> Unit, val ends: WayBack)

    @Test
    fun everyHolderOfTheStampMeansNothingIsDeletedOnTheWordOfAViewThatMayBeBehind() {
        setUp()
        val behind = FileStamp(2_000, 1_700_000_900, 44)
        val holders =
            listOf(
                Holder(
                    "the song view's stamp is behind a write",
                    { fileNow = behind },
                    WayBack.Changed,
                ),
                Holder(
                    "the owner's own change moved the stamp",
                    { fileNow = behind },
                    WayBack.Changed,
                ),
                Holder(
                    "an undo, the restore or the swipe moved the stamp",
                    { fileNow = behind },
                    WayBack.Changed,
                ),
                Holder("another app changed the file", { fileNow = behind }, WayBack.Changed),
                Holder(
                    "the job or the service holds the claim",
                    { active.claimWrite(uri) },
                    WayBack.Busy,
                ),
                Holder(
                    "Start over, Accept or Decline all holds the claim",
                    { active.claimWrite(uri) },
                    WayBack.Busy,
                ),
                Holder(
                    "the list reads only: the take-back is the view's tap",
                    {},
                    WayBack.Done(SuggestionItem.ALBUM),
                ),
            )
        for (holder in holders) {
            declined.forget(uri)
            queue.markDone(song)
            fileNow = shown
            active.releaseWrite(uri)
            declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
            holder.happens(this)
            val before = noes()

            assertEquals(holder.name, holder.ends, tap())

            if (holder.ends != WayBack.Done(SuggestionItem.ALBUM))
                nothingChanged(before, holder.name)
        }
    }

    // ---- the tap writes no file, sends no write request, changes no media row (rule 14) ----

    @Test
    fun theTapWritesNoFileSendsNoWriteRequestAndChangesNeitherTheStampNorTheIndexRow() {
        setUp()
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", said)
        val rowBefore = index.get(uri)

        assertEquals(WayBack.Done(SuggestionItem.ALBUM), tap())

        assertEquals(0, writeRequests)
        assertEquals(0, openedForWriting)
        assertEquals(shown, fileNow)
        assertEquals("the index row is the one the app read", rowBefore, index.get(uri))
        assertEquals(QueueState.QUEUED, queue.state(Song(otherUri, "", "", "", 1, 1)))
    }
}
