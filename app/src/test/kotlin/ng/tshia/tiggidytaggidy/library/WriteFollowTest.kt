package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Completeness
import ng.tshia.tiggidytaggidy.pipeline.GatedLibrary
import ng.tshia.tiggidytaggidy.pipeline.SelfOutcome
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.pipeline.settledFollow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What a write does between its end and the moving of what waits for its song's stamp
 * (SPEC-suggestions, "Review of phase 2, races"; SPEC-library, "Writing"): the follow runs while
 * the song is still held and its safety row still there; a second holder is refused meanwhile; a
 * death or a failure of the follow is settled at the next start. No test sleeps: the interleavings
 * are forced with latches in the follow callback.
 */
@RunWith(RobolectricTestRunner::class)
class WriteFollowTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val dbName = "follow-test-${System.nanoTime()}.db"
    private val dbs = mutableListOf<QueueDatabase>()
    private lateinit var safety: File
    private lateinit var song: File
    private lateinit var files: ContentFiles
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private lateinit var s1: FileStamp
    private lateinit var s2: FileStamp

    @Before
    fun setUp() {
        safety = File(folder.root, "safety")
        song = folder.newFile("a.mp3")
        song.writeBytes(ByteArray(200_000) { (it * 7).toByte() })
        files = ContentFiles(mutableMapOf(uri to song))
        s1 = FileStamp(song.length(), 1, 1)
        s2 = FileStamp(song.length() + APPENDED, 1, 1)
    }

    @After
    fun tearDown() {
        dbs.forEach { it.close() }
        context.deleteDatabase(dbName)
    }

    private fun db() = QueueDatabase(context, dbName).also { dbs += it }

    private fun guard(
        active: ActiveWrites = ActiveWrites(),
        settled: (SafetyRow, FileStamp) -> Unit = { _, _ -> },
        inspect: (ParcelFileDescriptor) -> ng.tshia.tiggidytaggidy.core.SongDetails = {
            fixedDetails
        },
        judge: (ParcelFileDescriptor) -> Completeness = { Completeness.UNKNOWN },
        checksum: (ParcelFileDescriptor) -> String = { sha256(channelOf(it)) },
        moved: (Uri, FileStamp, FileStamp) -> Unit = { _, _, _ -> },
    ) =
        WriteGuard(
            SafetyCopies(safety) { Long.MAX_VALUE },
            SafetyRows(db()),
            inspect,
            null,
            active,
            judge = judge,
            checksum = checksum,
            settled = settled,
            moved = moved,
        )

    private fun library(guard: WriteGuard, on: MediaFiles = files) =
        MediaLibrary(on, { _, _ -> }, guard, settle = {}, pause = {})

    private fun rows() = SafetyRows(db()).writing()

    private fun appendOnly(descriptor: ParcelFileDescriptor) {
        java.io.FileOutputStream(descriptor.fileDescriptor).channel.apply {
            position(size())
            write(java.nio.ByteBuffer.wrap(ByteArray(APPENDED.toInt()) { 5 }))
        }
    }

    private fun result(at: FileStamp = s1, edit: (ParcelFileDescriptor) -> Unit = ::appendOnly) =
        SongResult(Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1), at, edit)

    private fun write(library: MediaLibrary, r: SongResult = result()) = runBlocking {
        library.write(listOf(r))
    }

    private fun copiesLeft() = SafetyCopies(safety) { Long.MAX_VALUE }.names().toList()

    private fun following() = SafetyRows(db()).following()

    private fun assertNothingLeft() {
        assertEquals(emptyList<SafetyRow>(), rows())
        assertEquals(emptyList<String>(), copiesLeft())
        assertEquals(emptyList<SafetyRow>(), following())
    }

    private fun sha(file: File) = java.io.FileInputStream(file).channel.use { sha256(it) }

    /** The media index that shows the old stamp of every song until [shown], and counts reads. */
    private inner class LateIndex(val inner: ContentFiles = files) : MediaFiles by inner {
        var shown = false
        var reads = 0
        val before = mutableMapOf<Uri, FileStamp?>()

        override fun stamp(uri: Uri): FileStamp? =
            if (shown) inner.stamp(uri) else before.getOrPut(uri) { inner.stamp(uri) }

        override fun openRead(uri: Uri): ParcelFileDescriptor {
            reads++
            return inner.openRead(uri)
        }
    }

    private fun suggestions() = Suggestions(db(), File(folder.root, "suggestions"))

    private fun genre(at: FileStamp) =
        Suggestion(uri, at, SuggestionItem.GENRE, SuggestionKind.FILLS, null, "[]", null, true)

    @Test
    fun theFollowRunsWhileTheSongIsStillHeldAndItsSafetyRowIsStillThere() {
        val live = ActiveWrites()
        val seen = mutableListOf<List<Any?>>()
        val outcome =
            write(
                library(
                    guard(live) { u, before, after ->
                        seen += listOf(u, before, after, live.hasUri(u), rows().size)
                    },
                ),
            )
        assertEquals(WriteResult.WRITTEN, outcome.results.getValue(uri))
        assertEquals(listOf(listOf<Any?>(uri, s1, s2, true, 1)), seen)
        // After the follow the song is free and nothing is left.
        assertFalse(live.hasUri(uri))
        assertNothingLeft()
    }

    @Test
    fun aCopyThatWentBackAfterAFailedCheckIsFollowedInsideTheClaimToo() {
        var generation = 1L
        val moving =
            object : MediaFiles by files {
                override fun stamp(uri: Uri): FileStamp? =
                    files.stamp(uri)?.copy(generationModified = generation)
            }
        val live = ActiveWrites()
        val seen = mutableListOf<List<Any?>>()
        val outcome =
            write(
                library(
                    guard(live) { u, before, after ->
                        seen += listOf(u, before, after, live.hasUri(u), rows().size)
                    },
                    moving,
                ),
                result(s1) { descriptor ->
                    appendOnly(descriptor)
                    generation = 2
                    error("the edit fails after damaging the file")
                },
            )
        assertEquals(WriteResult.FAILED, outcome.results.getValue(uri))
        assertEquals(
            listOf(listOf<Any?>(uri, s1, FileStamp(s1.size, 1, 2), true, 1)),
            seen,
        )
        assertNothingLeft()
    }

    @Test
    fun aSecondHolderIsRefusedWhileTheFollowIsPendingAndTheStaleOneFindsTheRowsMoved() {
        val live = ActiveWrites()
        val reached = CountDownLatch(1)
        val proceed = CountDownLatch(1)
        val rowsDb = db()
        val rows = Suggestions(rowsDb, File(folder.root, "suggestions"))
        rows.put(genre(s1))
        val gate =
            GatedLibrary(
                library(
                    guard(live) { u, before, after ->
                        reached.countDown()
                        // Held exactly between the write and its follow.
                        check(proceed.await(WAIT_S, TimeUnit.SECONDS)) { "not let go" }
                        Suggestions.moveRows(rowsDb, u, before, after)
                    },
                ),
                { WriteMode.AUTOMATIC },
                SuggestionPlans(rows, Declined(rowsDb)) { null },
                live::whileIdle,
            )
        var first: SelfOutcome? = null
        val a = Thread { first = runBlocking { gate.write(listOf(result())) } }
        a.start()
        assertTrue(
            "the follow did not run while the song was held",
            reached.await(WAIT_S, TimeUnit.SECONDS),
        )

        // B holds the old stamp and tries its own write: refused, nothing dropped, rows untouched.
        val second = runBlocking { gate.write(listOf(result(s1))) }
        assertEquals(WriteResult.NO_ROOM, second.outcome.results.getValue(uri))
        // An undo of the song is busy too.
        assertFalse(live.claimUndo(uri))
        // The manual gate's check of the same song is refused as well.
        var ran = false
        assertFalse(live.whileIdle(uri) { ran = true })
        assertFalse(ran)

        proceed.countDown()
        a.join()
        assertEquals(WriteResult.WRITTEN, first?.outcome?.results?.getValue(uri))
        assertEquals(setOf(SuggestionItem.GENRE), rows.of(uri, s2).map { it.item }.toSet())

        // Now the stale holder gets its turn: CHANGED, and it drops only its own stamp's rows.
        val third = runBlocking { gate.write(listOf(result(s1))) }
        assertEquals(WriteResult.CHANGED, third.outcome.results.getValue(uri))
        assertEquals(setOf(SuggestionItem.GENRE), rows.of(uri, s2).map { it.item }.toSet())
    }

    /** What a process that dies after a passed check leaves: the row with its copy and checksum. */
    private fun leaveTheStateOfADeath() {
        val dying = guard()
        val descriptor = checkNotNull(files.openWrite(uri))
        val ticket = checkNotNull(dying.begin(uri, descriptor, s1))
        appendOnly(descriptor)
        ticket.edited(descriptor)
        descriptor.close()
    }

    @Test
    fun aDeathBetweenTheWriteAndTheFollowIsSettledByTheNextStartWhichMovesTheRows() {
        val before = suggestions()
        before.put(genre(s1))
        leaveTheStateOfADeath()
        // The safety row and its copy are still there: it is what the next start settles.
        assertEquals(1, rows().size)
        assertEquals(1, copiesLeft().size)
        assertEquals(setOf(SuggestionItem.GENRE), before.of(uri, s1).map { it.item }.toSet())

        // The new process: fresh objects on the same database and files.
        runBlocking { guard(settled = settledFollow(db())).restoreInterrupted(files) }
        assertNothingLeft()
        val after = suggestions()
        assertEquals(setOf(SuggestionItem.GENRE), after.of(uri, s2).map { it.item }.toSet())
        assertEquals(emptySet<SuggestionItem>(), after.of(uri, s1).map { it.item }.toSet())
        // A second settling finds nothing and moves nothing.
        runBlocking { guard(settled = settledFollow(db())).restoreInterrupted(files) }
        assertEquals(setOf(SuggestionItem.GENRE), after.of(uri, s2).map { it.item }.toSet())
    }

    @Test
    fun aFollowThatThrowsAnErrorLeavesOnlyTheSmallRowAndTheSongFree() {
        val live = ActiveWrites()
        val before = suggestions()
        before.put(genre(s1))
        val died = runCatching {
            write(library(guard(live, moved = { _, _, _ -> throw Error("killed") })))
        }
        assertTrue(died.exceptionOrNull() is Error)
        assertFalse(live.hasUri(uri))
        assertEquals(emptyList<SafetyRow>(), rows())
        assertEquals(emptyList<String>(), copiesLeft())
        assertEquals(listOf(s1), following().map { it.stamp })
        runBlocking { guard(settled = settledFollow(db())).restoreInterrupted(files) }
        assertEquals(emptyList<SafetyRow>(), following())
        assertEquals(setOf(SuggestionItem.GENRE), suggestions().of(uri, s2).map { it.item }.toSet())
    }

    @Test
    fun aFollowThatThrowsLeavesOnlyTheSmallRowForTheSettlingAndFreesTheSong() {
        val live = ActiveWrites()
        val told = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()
        val outcome =
            write(library(guard(live, moved = { _, _, _ -> throw IllegalStateException("db") })))
        // The write itself went through; the copy is not needed for a good write.
        assertEquals(WriteResult.WRITTEN, outcome.results.getValue(uri))
        assertFalse(live.hasUri(uri))
        assertEquals(emptyList<SafetyRow>(), rows())
        assertEquals(emptyList<String>(), copiesLeft())
        assertEquals(1, following().size)
        // This process settles it at its next restore.
        runBlocking {
            guard(live, settled = { row, after -> told += Triple(row.uri, row.stamp, after) })
                .restoreInterrupted(files)
        }
        assertEquals(listOf(Triple(uri, s1, s2)), told)
        assertNothingLeft()
    }

    @Test
    fun aWriteThatTheMediaIndexDoesNotShowInTimeLeavesOnlyTheSmallRowForTheNextSettling() {
        val late = LateIndex()
        val live = ActiveWrites()
        val told = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()
        val outcome = write(library(guard(live), late))
        assertEquals(WriteResult.WRITTEN, outcome.results.getValue(uri))
        // Not held any more; no copy, no copy-back row; one small row says a follow is pending.
        assertFalse(live.hasUri(uri))
        assertEquals(emptyList<SafetyRow>(), rows())
        assertEquals(emptyList<String>(), copiesLeft())
        val pending = following().single()
        assertEquals(s1, pending.stamp)
        assertEquals("", pending.copy)
        assertEquals(sha(song), pending.shaAfter)
        late.shown = true
        runBlocking {
            guard(live, settled = { row, after -> told += Triple(row.uri, row.stamp, after) })
                .restoreInterrupted(late)
        }
        assertEquals(listOf(Triple(uri, s1, s2)), told)
        assertNothingLeft()
    }

    @Test
    fun aFileThatIsGoneAfterTheWriteLeavesNothingToSettle() {
        var gone = false
        val index =
            object : MediaFiles by files {
                override fun stamp(uri: Uri): FileStamp? = if (gone) null else files.stamp(uri)
            }
        val outcome =
            write(
                library(guard(), index),
                result { descriptor ->
                    appendOnly(descriptor)
                    gone = true
                },
            )
        assertEquals(WriteResult.WRITTEN, outcome.results.getValue(uri))
        assertNothingLeft()
    }

    @Test
    fun aCheckThatBlowsUpLeavesNoRegistrationAndTheRowForTheNextSettling() {
        val live = ActiveWrites()
        var looks = 0
        val failed = runCatching {
            write(
                library(
                    guard(
                        live,
                        inspect = { if (looks++ == 0) fixedDetails else throw Error("boom") },
                    ),
                ),
            )
        }
        assertTrue(failed.exceptionOrNull() is Error)
        // The song is free for the next settling of this process; its row and copy stay.
        assertFalse(live.hasUri(uri))
        assertEquals(1, rows().size)
        runBlocking { guard(live).restoreInterrupted(files) }
        assertNothingLeft()
    }

    @Test
    fun aDescriptorThatFailsToCloseAfterAPassedCheckLeavesNoRegistration() {
        val live = ActiveWrites()
        val failing =
            object : MediaFiles by files {
                override fun openWrite(uri: Uri): ParcelFileDescriptor? =
                    files.openWrite(uri)?.let { real ->
                        object : ParcelFileDescriptor(real) {
                            override fun close() {
                                super.close()
                                throw java.io.IOException("close")
                            }
                        }
                    }
            }
        val failed = runCatching { write(library(guard(live), failing)) }
        assertTrue(failed.exceptionOrNull() is java.io.IOException)
        assertFalse(live.hasUri(uri))
        // The check had passed: the write was good, only its follow is left to the settling.
        assertEquals(emptyList<SafetyRow>(), rows())
        assertEquals(emptyList<String>(), copiesLeft())
        val told = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()
        runBlocking {
            guard(live, settled = { row, after -> told += Triple(row.uri, row.stamp, after) })
                .restoreInterrupted(files)
        }
        assertEquals(listOf(Triple(uri, s1, s2)), told)
        assertNothingLeft()
    }

    @Test
    fun aWriteWhoseFollowDidRunLeavesNothingForTheNextStartToDo() {
        val told = mutableListOf<Any>()
        write(library(guard()))
        runBlocking { guard(settled = { row, _ -> told += row }).restoreInterrupted(files) }
        assertEquals(emptyList<Any>(), told)
    }

    @Test
    fun lateWritesLeaveNoCopiesAndOneSmallRowPerSongAndTheNextWriteStillGetsItsRoom() {
        val others =
            (2..3).associate {
                Uri.parse("content://media/external/audio/media/$it") to
                    folder.newFile("s$it.mp3").also { f -> f.writeBytes(song.readBytes()) }
            }
        val all = ContentFiles((mapOf(uri to song) + others).toMutableMap())
        val late = LateIndex(all)
        // Room for one copy at a time: a copy that stays would starve the next write.
        val room =
            SafetyCopies(safety) {
                SafetyCopies.RESERVE_BYTES + song.length() + 1000 -
                    (safety.listFiles()?.sumOf { it.length() } ?: 0L)
            }
        val g =
            WriteGuard(
                room,
                SafetyRows(db()),
                { fixedDetails },
                null,
                ActiveWrites(),
                judge = { Completeness.UNKNOWN },
            )
        for (u in all.songs.keys) {
            val r = SongResult(Song(u, "Music/", "a.mp3", "audio/mpeg", 1, 1), s1, ::appendOnly)
            assertEquals(WriteResult.WRITTEN, write(library(g, late), r).results.getValue(u))
        }
        assertEquals(emptyList<String>(), copiesLeft())
        assertEquals(emptyList<SafetyRow>(), rows())
        assertEquals(all.songs.keys, following().map { it.uri }.toSet())
        assertEquals(3, following().size)
    }

    @Test
    fun anIndexThatIsStillLateAtTheNextSettlingKeepsTheRowAndALaterSettlingFollows() {
        val late = LateIndex()
        val told = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()
        write(library(guard(), late))
        val opens = files.opened.size
        val reads = late.reads
        val bytes = song.readBytes().toList()
        repeat(2) {
            runBlocking {
                guard(settled = { row, after -> told += Triple(row.uri, row.stamp, after) })
                    .restoreInterrupted(late)
            }
        }
        // Nothing to follow yet: the row stays, the file is not read (the stamp says enough) nor
        // written.
        assertEquals(1, following().size)
        assertEquals(emptyList<Any>(), told)
        assertEquals(reads, late.reads)
        assertEquals(opens, files.opened.size)
        assertEquals(bytes, song.readBytes().toList())
        late.shown = true
        runBlocking {
            guard(settled = { row, after -> told += Triple(row.uri, row.stamp, after) })
                .restoreInterrupted(late)
        }
        assertEquals(listOf(Triple(uri, s1, s2)), told)
        assertEquals(opens, files.opened.size)
        assertNothingLeft()
    }

    @Test
    fun aFileChangedByAnotherProgramWhileARowWaitsIsNeverWrittenToAndTheRowGoes() {
        val late = LateIndex()
        val told = mutableListOf<Any>()
        write(library(guard(), late))
        // Someone else changes the file; the index shows its new stamp.
        song.appendBytes(ByteArray(777) { 9 })
        val theirs = song.readBytes().toList()
        val opens = files.opened.size
        late.shown = true
        runBlocking { guard(settled = { row, _ -> told += row }).restoreInterrupted(late) }
        assertEquals(emptyList<Any>(), told)
        assertEquals(theirs, song.readBytes().toList())
        assertEquals(opens, files.opened.size)
        assertNothingLeft()
    }

    @Test
    fun aFileThatIsGoneWhileARowWaitsTakesTheRowWithIt() {
        val late = LateIndex()
        write(library(guard(), late))
        song.delete()
        late.shown = true
        runBlocking { guard().restoreInterrupted(late) }
        assertNothingLeft()
    }

    @Test
    fun aSecondWriteWhileTheIndexIsStillLateKeepsOneRowAndTheRowsEndAtTheLastStamp() {
        val late = LateIndex()
        val rowsDb = db()
        suggestions().put(genre(s1))
        val g = { guard(moved = { u, b, a -> Suggestions.moveRows(rowsDb, u, b, a) }) }
        assertEquals(WriteResult.WRITTEN, write(library(g(), late)).results.getValue(uri))
        assertEquals(WriteResult.WRITTEN, write(library(g(), late)).results.getValue(uri))
        // Two late writes in a row: still one small row, at the first stamp, with the last
        // checksum.
        val pending = following().single()
        assertEquals(s1, pending.stamp)
        assertEquals(sha(song), pending.shaAfter)
        assertEquals(emptyList<String>(), copiesLeft())
        late.shown = true
        val s3 = FileStamp(song.length(), 1, 1)
        runBlocking { guard(settled = settledFollow(db())).restoreInterrupted(late) }
        assertEquals(setOf(SuggestionItem.GENRE), suggestions().of(uri, s3).map { it.item }.toSet())
        assertNothingLeft()
    }

    @Test
    fun aSecondWriteAfterTheIndexCaughtUpFollowsTheRowOfTheFirstToo() {
        val late = LateIndex()
        val rowsDb = db()
        suggestions().put(genre(s1))
        val g = {
            guard(
                settled = settledFollow(db()),
                moved = { u, b, a -> Suggestions.moveRows(rowsDb, u, b, a) },
            )
        }
        write(library(g(), late))
        late.shown = true
        val s2now = checkNotNull(late.stamp(uri))
        assertEquals(
            WriteResult.WRITTEN,
            write(library(g(), late), result(s2now)).results.getValue(uri),
        )
        val s3 = checkNotNull(late.stamp(uri))
        assertEquals(setOf(SuggestionItem.GENRE), suggestions().of(uri, s3).map { it.item }.toSet())
        assertNothingLeft()
    }

    @Test
    fun aFailedCopyBackIsNotFollowedAndALaterSettlingEndsTheRowsAtTheFinalStamp() {
        var generation = 1L
        val moving =
            object : MediaFiles by files {
                override fun stamp(uri: Uri): FileStamp? =
                    files.stamp(uri)?.copy(generationModified = generation)
            }
        suggestions().put(genre(s1))
        val told = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()
        val noWayBack =
            object : SafetyCopies(safety, { Long.MAX_VALUE }) {
                override fun copyBack(name: String, to: ParcelFileDescriptor) = false
            }
        val g =
            WriteGuard(
                noWayBack,
                SafetyRows(db()),
                { fixedDetails },
                null,
                ActiveWrites(),
                judge = { Completeness.UNKNOWN },
                moved = { u, b, a -> told += Triple(u, b, a) },
            )
        val outcome =
            write(
                library(g, moving),
                result(s1) { d ->
                        appendOnly(d)
                        generation = 2
                        error("fails after damaging the file")
                    }
                    .let { it },
            )
        assertEquals(WriteResult.FAILED, outcome.results.getValue(uri))
        // No follow to the middle stamp, nothing handed to the callers as the new stamp.
        assertEquals(emptyList<Any>(), told)
        assertEquals(emptyMap<Uri, FileStamp>(), outcome.after)
        assertEquals(1, rows().size)
        assertEquals(emptyList<SafetyRow>(), following())
        // The next start puts the copy back and follows from the row's stamp to the final one.
        generation = 3
        // The file the failed edit left is cut short: the copy is put back.
        val settling = guard(settled = settledFollow(db()), judge = { Completeness.INCOMPLETE })
        runBlocking { settling.restoreInterrupted(moving) }
        val final = checkNotNull(moving.stamp(uri))
        assertEquals(
            setOf(SuggestionItem.GENRE),
            suggestions().of(uri, final).map { it.item }.toSet(),
        )
        assertEquals(emptySet<SuggestionItem>(), suggestions().of(uri, s1).map { it.item }.toSet())
        assertNothingLeft()
    }

    @Test
    fun aCancelWhileTheNewStampIsAwaitedLeavesOnlyTheSmallRow() {
        val late = LateIndex()
        val live = ActiveWrites()
        val cancelling =
            MediaLibrary(
                late,
                { _, _ -> },
                guard(live),
                settle = { throw kotlinx.coroutines.CancellationException("stop") },
                pause = {},
            )
        val failed = runCatching { write(cancelling) }
        assertTrue(failed.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertFalse(live.hasUri(uri))
        assertEquals(emptyList<SafetyRow>(), rows())
        assertEquals(emptyList<String>(), copiesLeft())
        assertEquals(1, following().size)
        val told = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()
        late.shown = true
        runBlocking {
            guard(settled = { r, a -> told += Triple(r.uri, r.stamp, a) }).restoreInterrupted(late)
        }
        assertEquals(listOf(Triple(uri, s1, s2)), told)
        assertNothingLeft()
    }

    @Test
    fun aCancelDuringTheEditPutsTheFileBackAndLeavesOnlyTheSmallRow() {
        var generation = 1L
        val moving =
            object : MediaFiles by files {
                override fun stamp(uri: Uri): FileStamp? =
                    files.stamp(uri)?.copy(generationModified = generation)
            }
        val bytes = song.readBytes().toList()
        val failed = runCatching {
            write(
                library(guard(), moving),
                result(s1) { d ->
                    appendOnly(d)
                    generation = 2
                    throw kotlinx.coroutines.CancellationException("stop")
                },
            )
        }
        assertTrue(failed.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertEquals(bytes, song.readBytes().toList())
        assertEquals(emptyList<SafetyRow>(), rows())
        assertEquals(emptyList<String>(), copiesLeft())
        val pending = following().single()
        assertEquals(sha(song), pending.shaAfter)
        val told = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()
        runBlocking {
            guard(settled = { r, a -> told += Triple(r.uri, r.stamp, a) })
                .restoreInterrupted(moving)
        }
        assertEquals(listOf(Triple(uri, s1, FileStamp(s1.size, 1, 2))), told)
        assertNothingLeft()
    }

    @Test
    fun aGoodWriteWhoseChecksumCannotBeReadKeepsTheWriteDropsTheCopyAndLeavesNoRow() {
        val live = ActiveWrites()
        val unreadable =
            guard(
                live,
                checksum = { throw java.io.IOException("cannot be read") },
                moved = { _, _, _ -> throw IllegalStateException("db") },
            )
        val outcome = write(library(unreadable))
        // The write stands; with nothing to vouch for the file later, no row waits for a follow.
        assertEquals(WriteResult.WRITTEN, outcome.results.getValue(uri))
        assertEquals(s2.size, song.length())
        assertFalse(live.hasUri(uri))
        assertNothingLeft()
        // The song is free: the next write goes through.
        val next = write(library(guard(live)), result(s2))
        assertEquals(WriteResult.WRITTEN, next.results.getValue(uri))
        assertNothingLeft()
    }

    @Test
    fun aRowThatCannotBeSettledDoesNotStopTheNextWriteAndIsDroppedWhenItEnds() {
        val late = LateIndex()
        write(library(guard(), late))
        late.shown = true
        val s2now = checkNotNull(late.stamp(uri))
        // settled throws every time: the bookkeeping must not stop the write.
        val failing = guard(settled = { _, _ -> throw IllegalStateException("db") })
        val outcome = write(library(failing, late), result(s2now))
        assertEquals(WriteResult.WRITTEN, outcome.results.getValue(uri))
        assertNothingLeft()
    }

    @Test
    fun aFileThatCannotBeReadForSettlingGivesTheWritesOwnResultNotNoRoom() {
        val late = LateIndex()
        write(library(guard(), late))
        late.shown = true
        val s2now = checkNotNull(late.stamp(uri))
        val unreadable =
            object : MediaFiles by late {
                override fun openRead(uri: Uri): ParcelFileDescriptor =
                    throw java.io.IOException("busy")
            }
        // The write's own result: here the caller's stamp is stale, so CHANGED; and the row stays.
        val stale = write(library(guard(), unreadable), result(s1))
        assertEquals(WriteResult.CHANGED, stale.results.getValue(uri))
        assertEquals(1, following().size)
        // A write that goes through ends the row.
        val outcome = write(library(guard(), unreadable), result(s2now))
        assertEquals(WriteResult.WRITTEN, outcome.results.getValue(uri))
        assertNothingLeft()
    }

    private companion object {
        const val APPENDED = 4_000L
        const val WAIT_S = 20L
    }
}
