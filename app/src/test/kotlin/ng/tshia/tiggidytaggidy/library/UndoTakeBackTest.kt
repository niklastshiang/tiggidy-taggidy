package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import ng.tshia.tiggidytaggidy.sineFlacBytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Taking a write back (SPEC-undo, 3 and 4); the writes are the real core's. */
@RunWith(RobolectricTestRunner::class)
class UndoTakeBackTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-take-back").toFile()
    private val db = QueueDatabase(context, null)
    private val queue = SongQueue(db)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val file = File(dir, "a.mp3")
    private var copyRoom = Long.MAX_VALUE
    private val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
    private val copies = SafetyCopies(File(dir, "safety")) { copyRoom }
    private var clock = 1_000L
    private val steps = UndoSteps(db) { clock }
    private val rows = SafetyRows(db)

    /** The song as a real file whose stamp moves with every change, and an `.lrc` in memory. */
    private inner class Disk : MediaFiles by ContentFiles(mutableMapOf(uri to file)) {
        var lrc: String? = null
        var lrcIsOurs = true
        private val lrcUri = Uri.parse("content://media/external/file/900")

        override fun stamp(uri: Uri): FileStamp? =
            file
                .takeIf { it.exists() }
                ?.let {
                    FileStamp(it.length(), it.readBytes().contentHashCode().toLong(), 1)
                }

        override fun findLrc(placement: LrcPlacement): LrcFile? = lrc?.let {
            LrcFile(lrcUri, lrcIsOurs)
        }

        override fun createLrc(placement: LrcPlacement, text: String): Uri? {
            lrc = text
            return lrcUri
        }

        override fun updateLrc(uri: Uri, text: String) {
            lrc = text
        }

        override fun readLrc(uri: Uri): String? = lrc

        override fun deleteLrc(uri: Uri) {
            lrc = null
        }
    }

    private val disk = Disk()

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private fun write(lines: List<TimedLine>, lrc: String) = runBlocking {
        val library =
            MediaLibrary(
                disk,
                queue,
                WriteGuard(
                    copies,
                    rows,
                    ::inspectWithCore,
                    active = ActiveWrites(),
                    undo = UndoStore(parts, steps),
                ),
                settle = {},
            )
        val result = SongResult(song, disk.stamp(uri)!!, syncedLyricsEdit(lines), lrc, lines)
        assertEquals(WriteResult.WRITTEN, library.write(listOf(result)).results.getValue(uri))
    }

    private fun taker(active: ActiveWrites = ActiveWrites()) =
        UndoTaker(disk, steps, parts, copies, rows, queue, active, settle = {})

    private val moves = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()

    private fun movingTaker() =
        UndoTaker(
            disk,
            steps,
            parts,
            copies,
            rows,
            queue,
            ActiveWrites(),
            settle = {},
            moved = { uri, before, after -> moves += Triple(uri, before, after) },
        )

    private fun takeBack() = runBlocking { taker().takeBack(song) }

    @Test
    fun anUndoWhileAPendingFollowWaitsWorksAndTheRowThenEndsWithoutAWrite() {
        file.writeBytes(silentMp3Bytes())
        val original = file.readBytes()
        val old = disk.stamp(uri)
        var late = true
        val index =
            object : MediaFiles by disk {
                override fun stamp(uri: Uri): FileStamp? = if (late) old else disk.stamp(uri)
            }
        val library =
            MediaLibrary(
                index,
                queue,
                WriteGuard(
                    copies,
                    rows,
                    ::inspectWithCore,
                    active = ActiveWrites(),
                    undo = UndoStore(parts, steps),
                ),
                settle = {},
            )
        val result = SongResult(song, old!!, syncedLyricsEdit(one), "[00:01.00]one", one)
        assertEquals(
            WriteResult.WRITTEN,
            runBlocking { library.write(listOf(result)) }.results.getValue(uri),
        )
        assertEquals(1, rows.following().size)
        assertEquals(emptyList<SafetyRow>(), rows.writing())

        // The small row does not stand in the undo's way.
        assertEquals(TakeBackResult.TAKEN_BACK, takeBack().result)
        assertArrayEquals(original, file.readBytes())

        // The file is not the one the row knows any more: the row goes, nothing is written.
        late = false
        val told = mutableListOf<Any>()
        val guard =
            WriteGuard(
                copies,
                rows,
                ::inspectWithCore,
                active = ActiveWrites(),
                settled = { row, _ -> told += row },
            )
        runBlocking { guard.restoreInterrupted(disk) }
        // The undo gave the very bytes and so the very stamp back: nothing to follow, the row
        // waits.
        assertEquals(emptyList<Any>(), told)
        assertArrayEquals(original, file.readBytes())
        assertEquals(1, rows.following().size)
        // Once the file has another stamp it is not the one the row knows: the row goes, no write.
        file.appendBytes(ByteArray(5) { 1 })
        val theirs = file.readBytes()
        runBlocking { guard.restoreInterrupted(disk) }
        assertEquals(emptyList<Any>(), told)
        assertArrayEquals(theirs, file.readBytes())
        assertEquals(emptyList<SafetyRow>(), rows.following())
    }

    private val one = listOf(TimedLine(1_000u, "one"))
    private val two = listOf(TimedLine(1_000u, "one"), TimedLine(2_000u, "two, another line"))

    private fun leftovers() =
        File(dir, "safety").list().orEmpty().toList() + File(dir, "undo").list().orEmpty().toList()

    @Test
    fun takeBackLeavesTheCoverSwitchesAlone() {
        // SPEC-says-what-it-does 23 (CLAUDE.md "Triggers"): the app's own undo is no owner's
        // change.
        val settings = ng.tshia.tiggidytaggidy.shell.settings.settingsStore(context)
        settings.coverFill = false
        settings.coverImprove = true
        val prefs = context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
        val before = prefs.all.toMap()
        val touched = mutableListOf<String?>()
        val listener =
            android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                touched += key
            }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        assertEquals(TakeBackResult.TAKEN_BACK, takeBack().result)
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        assertEquals(emptyList<String?>(), touched)
        assertEquals(before, prefs.all.toMap())
        assertEquals(
            ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches(fill = false, improve = true),
            ng.tshia.tiggidytaggidy.shell.settings.settingsStore(context).coverSwitches,
        )
    }

    @Test
    fun aWriteTakenBackGivesTheFileByteForByteAndItsLrcGoes() {
        for (bytes in listOf(silentMp3Bytes(), minimalFlacBytes())) {
            file.writeBytes(bytes)
            write(one, "[00:01.00]one")
            assertFalse(bytes.contentEquals(file.readBytes()))
            val taken = takeBack()
            assertEquals(TakeBackResult.TAKEN_BACK, taken.result)
            assertEquals(bytes.toList(), file.readBytes().toList())
            assertNull(disk.lrc)
            assertNull(steps.newest(uri))
            assertEquals(emptyList<String>(), leftovers())
            assertEquals(emptyList<SafetyRow>(), rows.writing())
            assertEquals(disk.stamp(uri), taken.after)
        }
    }

    /**
     * The system's side of the grant: a request gives it, after which the file opens for writing.
     */
    private inner class Granting(var has: Boolean) : MediaFiles by disk {
        val requests = mutableListOf<List<Uri>>()

        override fun requestWriteAccess(uris: List<Uri>) {
            requests += uris
            has = true
        }

        override fun hasWriteGrant(uris: List<Uri>): Set<Uri> =
            if (has) uris.toSet() else emptySet()

        override fun openWrite(uri: Uri) = if (has) disk.openWrite(uri) else null
    }

    private fun takerOver(files: MediaFiles, visible: Boolean, waits: MutableList<Long>) =
        UndoTaker(
            files,
            steps,
            parts,
            copies,
            rows,
            queue,
            ActiveWrites(),
            settle = {},
            grants = GrantTaker(files, { visible }) { waits += it },
        )

    @Test
    fun theOwnersUndoGetsItsGrantFromTheTakerOnTheTapAndSendsOneRequest() = runBlocking {
        val original = silentMp3Bytes()
        file.writeBytes(original)
        write(one, "[00:01.00]one")
        val system = Granting(has = false)
        val taken = takerOver(system, visible = true, waits = mutableListOf()).takeBack(song)
        assertEquals(TakeBackResult.TAKEN_BACK, taken.result)
        assertEquals(listOf(listOf(uri)), system.requests)
        assertEquals(original.toList(), file.readBytes().toList())
    }

    @Test
    fun anUndoWithoutAWindowAndWithoutAGrantSendsNothingWaitsNowhereAndKeepsItsStep() =
        runBlocking {
            file.writeBytes(silentMp3Bytes())
            write(one, "[00:01.00]one")
            val written = file.readBytes()
            val system = Granting(has = false)
            val waits = mutableListOf<Long>()
            val taken = takerOver(system, visible = false, waits = waits).takeBack(song)
            assertEquals(TakeBackResult.FAILED, taken.result)
            assertEquals(emptyList<List<Uri>>(), system.requests)
            assertEquals(emptyList<Long>(), waits)
            assertEquals(written.toList(), file.readBytes().toList())
            assertEquals(uri, steps.newest(uri)?.uri)
            assertEquals(emptyList<SafetyRow>(), rows.writing())
        }

    @Test
    fun anUndoOfASongThatHasItsGrantAlreadySendsNoRequestAtAll() = runBlocking {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        val system = Granting(has = true)
        assertEquals(
            TakeBackResult.TAKEN_BACK,
            takerOver(system, visible = true, waits = mutableListOf()).takeBack(song).result,
        )
        assertEquals(emptyList<List<Uri>>(), system.requests)
    }

    @Test
    fun twoWritesAreTakenBackOneAfterTheOther() {
        val original = silentMp3Bytes()
        file.writeBytes(original)
        write(one, "[00:01.00]one")
        val between = file.readBytes()
        write(two, "[00:01.00]one\n[00:02.00]two")
        assertEquals(TakeBackResult.TAKEN_BACK, takeBack().result)
        assertEquals(between.toList(), file.readBytes().toList())
        assertEquals("[00:01.00]one", disk.lrc)
        assertEquals(TakeBackResult.TAKEN_BACK, takeBack().result)
        assertEquals(original.toList(), file.readBytes().toList())
        assertNull(disk.lrc)
        assertEquals(TakeBackResult.NOTHING, takeBack().result)
    }

    @Test
    fun theWrapUpCountsAWriteUntilItIsTakenBackAndKeepsItWhenTheFileWasChangedOutside() {
        // SPEC-wrap-up 4 and the table of 5, over the real write and the real undo.
        val day = java.time.LocalDate.ofEpochDay(0)
        val counted = { WrapCounts(db).between(day.minusDays(2), day.plusDays(2)) }
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        assertEquals(mapOf(WrapKind.LYRICS to 1), counted())
        assertEquals(TakeBackResult.TAKEN_BACK, takeBack().result)
        assertEquals(emptyMap<WrapKind, Int>(), counted())
        write(two, "[00:01.00]one\n[00:02.00]two")
        file.appendBytes(ByteArray(5) { 1 })
        assertEquals(TakeBackResult.CHANGED_OUTSIDE, takeBack().result)
        assertEquals(mapOf(WrapKind.LYRICS to 1), counted())
    }

    @Test
    fun aTakeBackNamesTheTimeOfTheStepItTookBack() {
        file.writeBytes(silentMp3Bytes())
        clock = 1_000
        write(one, "[00:01.00]one")
        clock = 2_000
        write(two, "[00:01.00]one\n[00:02.00]two")
        assertEquals(2_000L, takeBack().writtenAt)
        assertEquals(1_000L, takeBack().writtenAt)
        assertNull(takeBack().writtenAt)
    }

    @Test
    fun aFileChangedOutsideIsLeftAsItIsAndEveryStepOfItGoes() {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        write(two, "[00:01.00]one\n[00:02.00]two")
        val theirs = file.readBytes().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        file.writeBytes(theirs)
        assertEquals(TakeBackResult.CHANGED_OUTSIDE, takeBack().result)
        assertEquals(theirs.toList(), file.readBytes().toList())
        assertEquals(emptyList<UndoStep>(), steps.all())
        assertEquals(emptyList<String>(), leftovers())
        // The `.lrc` is not touched either.
        assertEquals("[00:01.00]one\n[00:02.00]two", disk.lrc)
    }

    @Test
    fun anUndoThatWentThroughButWasNotBookedIsSeenByTheChecksum() {
        val original = silentMp3Bytes()
        file.writeBytes(original)
        write(one, "[00:01.00]one")
        // The process died after the file was written back: the step is still there.
        file.writeBytes(original)
        val taken = takeBack()
        assertEquals(TakeBackResult.TAKEN_BACK, taken.result)
        assertEquals(original.toList(), file.readBytes().toList())
        assertNull(steps.newest(uri))
        assertNull(disk.lrc)
    }

    @Test
    fun anUndoThatDiedWhileWritingIsFinishedAtTheNextStartAndBookedAtTheNextTap() = runBlocking {
        val original = silentMp3Bytes()
        file.writeBytes(original)
        write(one, "[00:01.00]one")
        // What a dead undo leaves: the file before as the song's safety copy with its row, and
        // a fragment where the song was.
        val name = copies.newName()
        copies.file(name).also { it.parentFile!!.mkdirs() }.writeBytes(original)
        rows.begin(uri, name, disk.stamp(uri)!!)
        file.writeBytes(original.copyOf(100))
        WriteGuard(copies, rows, ::inspectWithCore, active = ActiveWrites())
            .restoreInterrupted(disk)
        assertEquals(original.toList(), file.readBytes().toList())
        assertEquals(TakeBackResult.TAKEN_BACK, taker().takeBack(song).result)
        assertNull(steps.newest(uri))
        assertNull(disk.lrc)
        assertEquals(emptyList<String>(), leftovers())
    }

    /**
     * A copy whose writing back dies after [percent] of the file, as a killed process leaves it.
     */
    private inner class DyingCopies(private val percent: Int) :
        SafetyCopies(File(dir, "safety"), { Long.MAX_VALUE }) {
        override fun copyBack(name: String, to: android.os.ParcelFileDescriptor): Boolean {
            val bytes = file(name).readBytes()
            java.io.FileOutputStream(to.fileDescriptor).channel.apply {
                truncate(0)
                write(java.nio.ByteBuffer.wrap(bytes, 0, bytes.size * percent / 100), 0)
            }
            throw Error("killed")
        }
    }

    /** The restore of a new process ([active]: of the same one), on the real core. */
    private fun restoreAtTheNextStart(active: ActiveWrites = ActiveWrites()) = runBlocking {
        WriteGuard(copies, rows, ::inspectWithCore, active = active).restoreInterrupted(disk)
    }

    @Test
    fun anUndoOfAFlacThatDiedWhileWritingTheFileBackEndsAsTheFileBefore() {
        // The reviewer's case: the undo truncates the song and streams the file before into it;
        // the process dies with 60 % written. The rest has the STREAMINFO of the whole song.
        val original = sineFlacBytes()
        file.writeBytes(original)
        write(two, "[00:01.00]one\n[00:02.00]two")
        val written = file.readBytes()
        val dying =
            UndoTaker(disk, steps, parts, DyingCopies(60), rows, queue, ActiveWrites(), {}, {})
        assertTrue(runCatching { runBlocking { dying.takeBack(song) } }.exceptionOrNull() is Error)
        assertEquals(original.size * 60 / 100, file.length().toInt())
        assertTrue(steps.newest(uri) != null)

        restoreAtTheNextStart()
        assertArrayEquals(original, file.readBytes())
        // The tap books what the start finished.
        assertEquals(TakeBackResult.TAKEN_BACK, takeBack().result)
        assertArrayEquals(original, file.readBytes())
        assertNull(steps.newest(uri))
        assertNull(disk.lrc)
        assertEquals(emptyList<String>(), leftovers())
        assertFalse(written.contentEquals(original))
    }

    @Test
    fun aTapWhileASafetyRowOfTheSongIsOpenSettlesItFirstOrKeepsTheSteps() {
        val original = sineFlacBytes()
        file.writeBytes(original)
        write(one, "[00:01.00]one")
        val dying =
            UndoTaker(disk, steps, parts, DyingCopies(60), rows, queue, ActiveWrites(), {}, {})
        val _ = runCatching { runBlocking { dying.takeBack(song) } }
        val fragment = file.readBytes()
        // The start could not settle it (no write access then): the row is still open.
        val unsettled = UndoTaker(disk, steps, parts, copies, rows, queue, ActiveWrites(), {}, {})
        assertEquals(TakeBackResult.BUSY, runBlocking { unsettled.takeBack(song) }.result)
        assertArrayEquals(fragment, file.readBytes())
        assertTrue(steps.newest(uri) != null)

        val settling =
            UndoTaker(
                disk,
                steps,
                parts,
                copies,
                rows,
                queue,
                ActiveWrites(),
                {},
                settleWrites = { restoreAtTheNextStart() },
            )
        assertEquals(TakeBackResult.TAKEN_BACK, runBlocking { settling.takeBack(song) }.result)
        assertArrayEquals(original, file.readBytes())
        assertNull(steps.newest(uri))
        assertEquals(emptyList<SafetyRow>(), rows.writing())
    }

    /**
     * The system's grant for a song whose repair waits: the file opens for writing only with it.
     */
    private inner class RepairNeedsGrant(var has: Boolean) : MediaFiles by disk {
        val requests = mutableListOf<List<Uri>>()

        override fun requestWriteAccess(uris: List<Uri>) {
            requests += uris
            has = true
        }

        override fun hasWriteGrant(uris: List<Uri>): Set<Uri> =
            if (has) uris.toSet() else emptySet()

        override fun openWrite(uri: Uri) = if (has) disk.openWrite(uri) else null
    }

    private fun diedWhileWritingTheUndo(original: ByteArray) {
        file.writeBytes(original)
        write(one, "[00:01.00]one")
        val dying =
            UndoTaker(disk, steps, parts, DyingCopies(60), rows, queue, ActiveWrites(), {}, {})
        val _ = runCatching { runBlocking { dying.takeBack(song) } }
    }

    @Test
    fun anUndoOfASongWhoseRepairWaitsForAGrantTakesTheGrantFirstAndIsNotBusy() = runBlocking {
        val original = sineFlacBytes()
        diedWhileWritingTheUndo(original)
        val system = RepairNeedsGrant(has = false)
        val guard = WriteGuard(copies, rows, ::inspectWithCore, active = ActiveWrites())
        val taker =
            UndoTaker(
                system,
                steps,
                parts,
                copies,
                rows,
                queue,
                ActiveWrites(),
                settle = {},
                settleWrites = { guard.restoreInterrupted(system) },
                grants = GrantTaker(system, { true }) {},
            )
        assertEquals(TakeBackResult.TAKEN_BACK, taker.takeBack(song).result)
        // One request, from the tap, before the repair; the repair itself sent none.
        assertEquals(listOf(listOf(uri)), system.requests)
        assertArrayEquals(original, file.readBytes())
        assertEquals(emptyList<SafetyRow>(), rows.writing())
    }

    @Test
    fun anUndoWhoseRepairWaitsAndCannotGetAGrantSaysFailedNotBusyAndKeepsEverything() =
        runBlocking {
            diedWhileWritingTheUndo(sineFlacBytes())
            val fragment = file.readBytes()
            val system = RepairNeedsGrant(has = false)
            val guard = WriteGuard(copies, rows, ::inspectWithCore, active = ActiveWrites())
            val taker =
                UndoTaker(
                    system,
                    steps,
                    parts,
                    copies,
                    rows,
                    queue,
                    ActiveWrites(),
                    settle = {},
                    settleWrites = { guard.restoreInterrupted(system) },
                    grants = GrantTaker(system, { false }) {},
                )
            assertEquals(TakeBackResult.FAILED, taker.takeBack(song).result)
            assertEquals(emptyList<List<Uri>>(), system.requests)
            assertArrayEquals(fragment, file.readBytes())
            assertTrue(steps.newest(uri) != null)
            assertEquals(1, rows.writing().size)
        }

    @Test
    fun aStartWhileAnUndoBuildsTheFileBeforeDoesNotDeleteIt() {
        val original = silentMp3Bytes()
        file.writeBytes(original)
        write(one, "[00:01.00]one")
        val safety = File(dir, "safety")
        var start: Thread? = null
        var finishedBeforeTheRow = false
        // The start and the undo are of one process: they share its live writes.
        val live = ActiveWrites()
        // The start of the job or the service comes when the file before is built and its row
        // is not written yet: the undo asks for the song's stamp in between.
        val watched =
            object : MediaFiles by disk {
                override fun stamp(uri: Uri): FileStamp? {
                    if (
                        start == null &&
                            safety.list().orEmpty().isNotEmpty() &&
                            rows.writing().isEmpty()
                    ) {
                        start =
                            Thread { restoreAtTheNextStart(live) }
                                .also {
                                    it.start()
                                    it.join(500)
                                    finishedBeforeTheRow = !it.isAlive
                                }
                    }
                    return disk.stamp(uri)
                }
            }
        val taker = UndoTaker(watched, steps, parts, copies, rows, queue, live, {}, {})
        val result = runBlocking { taker.takeBack(song) }
        start!!.join()
        assertEquals(TakeBackResult.TAKEN_BACK, result.result)
        assertArrayEquals(original, file.readBytes())
        assertEquals(emptyList<String>(), leftovers())
        assertFalse(finishedBeforeTheRow)
    }

    @Test
    fun theMemoryLearnsOfTheUndoBeforeTheFileIsWrittenAndOnlyWhenItWillBe() {
        val original = sineFlacBytes()
        file.writeBytes(original)
        write(one, "[00:01.00]one")
        val written = file.readBytes()
        val told = mutableListOf<Pair<Uri, Boolean>>()
        fun taker(copies: SafetyCopies) =
            UndoTaker(
                disk,
                steps,
                parts,
                copies,
                rows,
                queue,
                ActiveWrites(),
                {},
                {},
                takingBack = { told += it to file.readBytes().contentEquals(written) },
            )
        // No room, a file changed outside: nothing is written, the memory is not told.
        copyRoom = 0
        assertEquals(TakeBackResult.NO_ROOM, runBlocking { taker(copies).takeBack(song) }.result)
        copyRoom = Long.MAX_VALUE
        assertEquals(emptyList<Pair<Uri, Boolean>>(), told)

        // The process dies while the file is written back: the memory knew before.
        val _ = runCatching { runBlocking { taker(DyingCopies(60)).takeBack(song) } }
        assertEquals(listOf(uri to true), told)

        file.writeBytes(written + byteArrayOf(1))
        rows.writing().forEach { rows.delete(it.id) }
        told.clear()
        assertEquals(
            TakeBackResult.CHANGED_OUTSIDE,
            runBlocking { taker(copies).takeBack(song) }.result,
        )
        assertEquals(emptyList<Pair<Uri, Boolean>>(), told)
    }

    @Test
    fun aRunThatStartsDuringAnUndoOfTheSameSongLeavesItForALaterRun() {
        val original = silentMp3Bytes()
        file.writeBytes(original)
        write(one, "[00:01.00]one")
        // One process: the run's library and the undo share its live writes.
        val live = ActiveWrites()
        val library =
            MediaLibrary(
                disk,
                queue,
                WriteGuard(
                    copies,
                    rows,
                    ::inspectWithCore,
                    active = live,
                    undo = UndoStore(parts, steps),
                ),
                settle = {},
            )
        var during: WriteResult? = null
        // The run reaches the song while the undo is reading the song's stamp.
        val watched =
            object : MediaFiles by disk {
                override fun stamp(uri: Uri): FileStamp? {
                    if (during == null) {
                        val result =
                            SongResult(song, disk.stamp(uri)!!, syncedLyricsEdit(two), null, two)
                        during = runBlocking {
                            library.write(listOf(result)).results.getValue(uri)
                        }
                    }
                    return disk.stamp(uri)
                }
            }
        val taker = UndoTaker(watched, steps, parts, copies, rows, queue, live, {}, {})
        assertEquals(TakeBackResult.TAKEN_BACK, runBlocking { taker.takeBack(song) }.result)
        // Skipped as when the room is short: tried again in a later run.
        assertEquals(WriteResult.NO_ROOM, during)
        assertArrayEquals(original, file.readBytes())
        assertEquals(emptyList<UndoStep>(), steps.all())
        // The undo is over: the next write goes through.
        assertEquals(
            WriteResult.WRITTEN,
            runBlocking {
                library
                    .write(
                        listOf(
                            SongResult(song, disk.stamp(uri)!!, syncedLyricsEdit(two), null, two),
                        ),
                    )
                    .results
                    .getValue(uri)
            },
        )
    }

    @Test
    fun withoutRoomForTheFileBeforeNothingChanges() {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        val written = file.readBytes()
        copyRoom = 0
        assertEquals(TakeBackResult.NO_ROOM, takeBack().result)
        assertEquals(written.toList(), file.readBytes().toList())
        assertTrue(steps.newest(uri) != null)
        copyRoom = Long.MAX_VALUE
        assertEquals(TakeBackResult.TAKEN_BACK, takeBack().result)
    }

    @Test
    fun aPartThatDoesNotGiveTheFileBeforeLeavesTheSongAloneAndGoes() {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        val written = file.readBytes()
        val part = parts.file(steps.newest(uri)!!.part!!)
        // (The part of an MP3 that had no tag is empty: a byte too many spoils it.)
        part.appendBytes(byteArrayOf(1))
        assertEquals(TakeBackResult.FAILED, takeBack().result)
        assertEquals(written.toList(), file.readBytes().toList())
        assertNull(steps.newest(uri))
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test
    fun aForeignLrcIsNeverTouched() {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        // Since the write someone replaced the app's file by their own.
        disk.lrc = "[00:05.00]theirs"
        disk.lrcIsOurs = false
        assertEquals(TakeBackResult.TAKEN_BACK, takeBack().result)
        assertEquals("[00:05.00]theirs", disk.lrc)
    }

    @Test
    fun aSongThatIsBeingWrittenIsNotTakenBack() {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        val written = file.readBytes()
        val active = ActiveWrites().also { it.add(7, uri) }
        assertEquals(TakeBackResult.BUSY, runBlocking { taker(active).takeBack(song) }.result)
        assertEquals(written.toList(), file.readBytes().toList())
    }

    @Test
    fun aSongWithoutWriteAccessIsNotTakenBackAndKeepsItsStep() {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        val locked =
            object : MediaFiles by disk {
                override fun openWrite(uri: Uri) = null
            }
        val taker = UndoTaker(locked, steps, parts, copies, rows, queue, ActiveWrites(), {}, {})
        assertEquals(TakeBackResult.FAILED, runBlocking { taker.takeBack(song) }.result)
        assertTrue(steps.newest(uri) != null)
    }

    @Test
    fun theStampAfterAnUndoIsKeptAsTheAppsOwnSoTheSongIsNotNewAgain() {
        file.writeBytes(silentMp3Bytes())
        queue.enqueue("external_primary", listOf(song), 1)
        queue.markDone(song)
        write(one, "[00:01.00]one")
        val taken = takeBack()
        assertEquals(disk.stamp(uri), queue.keptStamp(uri))
        assertEquals(taken.after, queue.keptStamp(uri))
        // The media index reports the row as modified: with the kept stamp it is the app's own.
        queue.enqueue("external_primary", listOf(song), 2, mapOf(uri to disk.stamp(uri)!!))
        assertEquals(QueueState.DONE, queue.state(song))
        // A change from outside makes it new again.
        file.appendBytes(byteArrayOf(1))
        queue.enqueue("external_primary", listOf(song), 3, mapOf(uri to disk.stamp(uri)!!))
        assertEquals(QueueState.QUEUED, queue.state(song))
    }

    @Test
    fun anUndoTellsTheStampsBeforeAndAfterItSoTheMemoryOfTheSongGoesAlong() = runBlocking {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        val before = disk.stamp(uri)!!
        movingTaker().takeBack(song)
        assertEquals(listOf(Triple(uri, before, disk.stamp(uri)!!)), moves)
        assertFalse(before == disk.stamp(uri))
    }

    @Test
    fun anUndoThatChangesNothingMovesNoMemory() = runBlocking {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        file.appendBytes(byteArrayOf(1))
        assertEquals(TakeBackResult.CHANGED_OUTSIDE, movingTaker().takeBack(song).result)
        assertEquals(emptyList<Any>(), moves)
    }

    @Test
    fun aStepOfTheLrcAloneTakesOnlyTheLrcBack() {
        file.writeBytes(silentMp3Bytes())
        val untouched = file.readBytes()
        disk.lrc = "[00:01.00]one"
        UndoStore(parts, steps).recordLrc(uri, null, LrcChange.CREATED, null)
        assertEquals(TakenBack(TakeBackResult.TAKEN_BACK, disk.stamp(uri), 1_000L), takeBack())
        assertNull(disk.lrc)
        assertEquals(untouched.toList(), file.readBytes().toList())
        assertNull(steps.newest(uri))
    }

    private val second =
        Song(
            Uri.parse("content://media/external/audio/media/2"),
            "Music/",
            "b.mp3",
            "audio/mpeg",
            1,
            1,
        )

    /** A step of [of] without a part, as a write of its `.lrc` alone leaves it. */
    private fun lrcStep(of: Song) =
        UndoStore(parts, steps).recordLrc(of.uri, null, LrcChange.CREATED, null)

    private fun songOf(uri: Uri) = listOf(song, second).firstOrNull { it.uri == uri }

    @Test
    fun theRunCounterGoesUpAndAStepMakesItsRunTheLastRun() {
        assertEquals(0L, steps.counter(UndoSteps.RUN))
        steps.nextRun()
        steps.nextRun()
        assertEquals(2L, steps.counter(UndoSteps.RUN))
        assertEquals(0L, steps.counter(UndoSteps.LAST_RUN))
        lrcStep(song)
        assertEquals(2L, steps.counter(UndoSteps.LAST_RUN))
        steps.nextRun()
        // A run that wrote nothing is not the last run.
        assertEquals(2L, steps.counter(UndoSteps.LAST_RUN))
    }

    @Test
    fun theLastRunIsTakenBackAndTheRunBeforeItIsNotOfferedAfterwards() = runBlocking {
        file.writeBytes(silentMp3Bytes())
        val original = file.readBytes()
        steps.nextRun()
        write(one, "[00:01.00]one")
        val afterFirstRun = file.readBytes()
        steps.nextRun()
        write(two, "[00:01.00]one\n[00:02.00]two")
        lrcStep(second)
        assertEquals(2, taker().songsOfLastRun())
        val result = taker().takeBackLastRun(::songOf)
        assertEquals(2, result.takenBack)
        assertEquals(0, result.not)
        assertEquals(setOf(uri, second.uri), result.after.keys)
        assertEquals(afterFirstRun.toList(), file.readBytes().toList())
        // The first run's step is still there, but that run is not the last one.
        assertEquals(1, steps.all().size)
        assertEquals(0, taker().songsOfLastRun())
        assertEquals(LastRunTakenBack(0, 0, emptyMap()), taker().takeBackLastRun(::songOf))
        // It can still be taken back for the song alone.
        assertEquals(TakeBackResult.TAKEN_BACK, taker().takeBack(song).result)
        assertEquals(original.toList(), file.readBytes().toList())
    }

    @Test
    fun aSongOfTheLastRunThatCannotBeTakenBackIsCountedAndTheOthersStillGo() = runBlocking {
        file.writeBytes(silentMp3Bytes())
        steps.nextRun()
        write(one, "[00:01.00]one")
        lrcStep(second)
        file.appendBytes(byteArrayOf(1))
        val result = taker().takeBackLastRun(::songOf)
        assertEquals(1, result.takenBack)
        assertEquals(1, result.not)
        // A song the queue no longer knows is one that could not be taken back.
        lrcStep(second)
        assertEquals(LastRunTakenBack(0, 1, emptyMap()), taker().takeBackLastRun { null })
    }

    @Test
    fun nothingIsTakenBackWhileARunOrTheAlignmentIsAtWork() = runBlocking {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        val written = file.readBytes()
        val busy =
            UndoTaker(disk, steps, parts, copies, rows, queue, ActiveWrites(), {}, {}) { true }
        assertEquals(TakeBackResult.BUSY, busy.takeBack(song).result)
        assertEquals(LastRunTakenBack(0, 1, emptyMap()), busy.takeBackLastRun(::songOf))
        assertEquals(written.toList(), file.readBytes().toList())
        assertEquals(1, steps.all().size)
    }

    @Test
    fun stepsOfAGoneSongGoButOnlyWhileTheAppCanSeeItsSongs() {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        val store = UndoStore(parts, steps)
        val files = ContentFiles(mutableMapOf(uri to file))
        store.sweep(files)
        assertEquals(1, steps.all().size)
        file.delete()
        files.visible = false
        store.sweep(files)
        assertEquals(1, steps.all().size)
        files.visible = true
        store.sweep(files)
        assertEquals(emptyList<UndoStep>(), steps.all())
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test
    fun aPartWithoutAStepAndAStepWithoutItsPartGo() {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        write(two, "[00:01.00]one\n[00:02.00]two")
        val store = UndoStore(parts, steps)
        val stray = parts.file("stray.part").also { it.writeBytes(byteArrayOf(1, 2, 3)) }
        parts.delete(steps.newest(uri)!!.part!!)
        store.sweep(ContentFiles(mutableMapOf(uri to file)))
        assertFalse(stray.exists())
        // The newer step lost its part: it goes, and with it the older one, which could only
        // be reached through it.
        assertEquals(emptyList<UndoStep>(), steps.all())
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test
    fun theOwnerCanDeleteAllUndoDataAndSeeTheRoomItTakes() {
        file.writeBytes(silentMp3Bytes())
        write(one, "[00:01.00]one")
        write(two, "[00:01.00]one\n[00:02.00]two")
        val store = UndoStore(parts, steps)
        // The room counts the parts and the change records of the steps (SPEC-changes-shown 10).
        val ofParts = File(dir, "undo").listFiles()!!.sumOf { it.length() }
        assertTrue(ofParts > 0)
        assertTrue(steps.changesBytes() > 0)
        assertEquals(ofParts + steps.changesBytes(), store.bytes())
        store.clear()
        assertEquals(0L, store.bytes())
        assertEquals(emptyList<UndoStep>(), steps.all())
        assertEquals(TakeBackResult.NOTHING, takeBack().result)
    }
}
