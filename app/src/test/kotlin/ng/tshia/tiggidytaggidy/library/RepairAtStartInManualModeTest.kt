package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.pipeline.GatedLibrary
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.pipeline.settledFollow
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import ng.tshia.tiggidytaggidy.sineFlacBytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The repair at the start in the manual mode (SPEC-suggestions, "Release 7, review of phase 2: the
 * repair at start"). A write of the app that was interrupted (process killed, battery empty) is
 * settled at the next start by `WriteGuard.restoreInterrupted`, whatever the mode is by then: the
 * owner may have switched to manual in between. The settling puts the song back as it was or leaves
 * a good write alone; it asks for write access only for a file it has to put a copy over, never
 * edits again, never makes a suggestion of what was interrupted, and what it does to a file's stamp
 * is followed like any write of the app's own.
 *
 * Every state is built by running the real write path (the guard, the real core on real MP3 and
 * FLAC files) up to the point where the process dies and stopping there: a real death runs no
 * `finally` block. The next start is a new set of objects over the same database and files.
 */
@RunWith(RobolectricTestRunner::class)
class RepairAtStartInManualModeTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_550u, "two"))
    private val worlds = mutableListOf<World>()

    @After
    fun tearDown() {
        worlds.forEach { it.close() }
        settingsStore(context).writeMode = WriteMode.DEFAULT
    }

    private class Format(val name: String, val bytes: () -> ByteArray)

    private val formats =
        listOf(Format("flac") { sineFlacBytes() }, Format("mp3") { silentMp3Bytes() })

    /** How a copy's way back dies. */
    private enum class Dies {
        AFTER_THE_FILE_IS_EMPTIED,
        HALF_WAY,
        AT_THE_END,
    }

    /** What the file holds when the repair is done. */
    private enum class End {
        AS_BEFORE,
        AS_EDITED,
    }

    /**
     * One state a process can die in: how to build it, what the file is afterwards, whether a copy
     * has to go over the file (the only thing that may ask for write access), how many undo steps
     * the song has, and whether the app's own stamp is told (the file's stamp is not the old one).
     */
    private class Case(
        val name: String,
        val end: End,
        val copyGoesBack: Boolean,
        val steps: Int,
        val stampIsTold: Boolean,
        /** The case writes first (and seeds what waits at the stamp that write left). */
        val afterAWrite: Boolean = false,
        val build: World.() -> Unit,
    )

    /** The media index and the descriptors of the phone, with every request for write access. */
    private class Phone(val song: File) : MediaFiles {
        var generation = 1L
        var granted = true
        var forceBump = false

        /** The index shows the stamp of the moment of [freezeIndex] until [scan]. */
        var late = false
        private var frozen: FileStamp? = null
        val requests = mutableListOf<List<Uri>>()
        val writeOpens = mutableListOf<Uri>()
        var lrcCalls = 0

        override fun stamp(uri: Uri): FileStamp? =
            song
                .takeIf { it.exists() }
                ?.let { FileStamp(it.length(), 1, generation) }
                ?.let { if (late) frozen ?: it else it }

        /** The index is behind from now on: it keeps showing the generation of this moment. */
        fun freezeIndex() {
            frozen = stamp(Uri.EMPTY)
            late = true
        }

        /** The media index catches up. */
        fun scan() {
            late = false
        }

        override fun canSee() = true

        override fun openRead(uri: Uri): ParcelFileDescriptor =
            ParcelFileDescriptor.open(song, ParcelFileDescriptor.MODE_READ_ONLY)

        override fun requestWriteAccess(uris: List<Uri>) {
            requests += uris
        }

        /**
         * The media index learns of a write when its descriptor is closed: a file that differs, or
         * that was written and put back ([forceBump]), has a new generation then.
         */
        override fun openWrite(uri: Uri): ParcelFileDescriptor? {
            if (!granted) return null
            writeOpens += uri
            val at = song.readBytes()
            val real = ParcelFileDescriptor.open(song, ParcelFileDescriptor.MODE_READ_WRITE)
            return object : ParcelFileDescriptor(real) {
                private var closed = false

                override fun close() {
                    super.close()
                    if (closed) return
                    closed = true
                    if (forceBump || !song.readBytes().contentEquals(at)) generation++
                    forceBump = false
                }
            }
        }

        override fun findLrc(placement: LrcPlacement): LrcFile? {
            lrcCalls++
            return null
        }

        override fun createLrc(placement: LrcPlacement, text: String): Uri? {
            lrcCalls++
            return null
        }

        override fun updateLrc(uri: Uri, text: String) {
            lrcCalls++
        }

        override fun deleteLrc(uri: Uri) {
            lrcCalls++
        }
    }

    private fun overwrite(descriptor: ParcelFileDescriptor, bytes: ByteArray) {
        val channel = FileOutputStream(descriptor.fileDescriptor).channel
        channel.truncate(0)
        channel.write(ByteBuffer.wrap(bytes), 0)
        channel.force(true)
    }

    /** A copy whose way back dies as a killed process leaves it. */
    private inner class DyingCopies(private val folder: File, private val dies: Dies) :
        SafetyCopies(folder, { Long.MAX_VALUE }) {
        override fun copyBack(name: String, to: ParcelFileDescriptor): Boolean {
            val bytes = file(name).readBytes()
            when (dies) {
                Dies.AFTER_THE_FILE_IS_EMPTIED -> overwrite(to, ByteArray(0))
                Dies.HALF_WAY -> overwrite(to, bytes.copyOf(bytes.size / 2))
                Dies.AT_THE_END -> check(super.copyBack(name, to))
            }
            throw Error("killed")
        }
    }

    /** One song in one format, its database and its folders; each process opens its own handles. */
    private inner class World(val format: Format) {
        private val root = folder.newFolder()
        private val dbName = "repair-${System.nanoTime()}.db"
        private val handles = mutableListOf<QueueDatabase>()
        val songFile = File(root, "song.${format.name}")
        val safety = File(root, "safety")
        val before: ByteArray = format.bytes()
        val rewritten: ByteArray
        val phone = Phone(songFile)
        val stamp0: FileStamp

        init {
            worlds += this
            // What the edit makes of this file, built on a scratch file.
            val scratch = File(root, "scratch").also { it.writeBytes(before) }
            ParcelFileDescriptor.open(scratch, ParcelFileDescriptor.MODE_READ_WRITE).use {
                syncedLyricsEdit(lines)(it)
            }
            rewritten = scratch.readBytes()
            scratch.delete()
            songFile.writeBytes(before)
            stamp0 = checkNotNull(phone.stamp(uri))
            check(!before.contentEquals(rewritten))
        }

        fun db() = QueueDatabase(context, dbName).also { handles += it }

        fun close() {
            handles.forEach { it.close() }
            context.deleteDatabase(dbName)
        }

        fun suggestions() = Suggestions(db(), File(root, "suggestions"))

        fun undoStore() =
            UndoStore(UndoParts(File(root, "undo")) { Long.MAX_VALUE }, UndoSteps(db()))

        fun steps() = UndoSteps(db()).all().size

        fun copies() = SafetyCopies(safety) { Long.MAX_VALUE }

        /** A process of the app: fresh objects, its own list of live writes. */
        fun guard(
            copies: SafetyCopies = copies(),
            moved: (Uri, FileStamp, FileStamp) -> Unit = { _, _, _ -> },
        ) =
            WriteGuard(
                copies,
                SafetyRows(db()),
                ::inspectWithCore,
                null,
                ActiveWrites(),
                undo = undoStore(),
                settled = { row, after ->
                    told += row to after
                    settledFollow(db())(row, after)
                },
                moved = moved,
            )

        /** Every row the settling told the memories of, with the stamp it told. */
        val told = mutableListOf<Pair<SafetyRow, FileStamp>>()

        /** What the songs wait for and what the owner said, as the app had it before the death. */
        fun seed(at: FileStamp) {
            SongQueue(db()).enqueue("external_primary", listOf(song), 10)
            suggestions()
                .put(
                    Suggestion(
                        uri,
                        at,
                        SuggestionItem.GENRE,
                        SuggestionKind.FILLS,
                        null,
                        "[]",
                        null,
                        true,
                    ),
                )
            Declined(db()).decline(uri, SuggestionItem.ALBUM, "X", "said")
        }

        /** The guard has made its copy and its row, the song is open for writing. */
        fun begun(
            copies: SafetyCopies = copies(),
        ): Triple<WriteGuard, WriteGuard.Ticket, ParcelFileDescriptor> {
            val guard = guard(copies)
            val descriptor = checkNotNull(phone.openWrite(uri))
            val ticket = checkNotNull(guard.begin(uri, descriptor, checkNotNull(phone.stamp(uri))))
            return Triple(guard, ticket, descriptor)
        }

        /** A complete write by the library, which leaves its undo step; the file is [rewritten]. */
        fun written() {
            val library = MediaLibrary(phone, SongQueue(db()), guard(), settle = {}, pause = {})
            val result = SongResult(song, stamp0, syncedLyricsEdit(lines), lyrics = lines)
            assertEquals(
                WriteResult.WRITTEN,
                runBlocking { library.write(listOf(result)) }.results.getValue(uri),
            )
            assertArrayEquals(rewritten, songFile.readBytes())
            seed(checkNotNull(phone.stamp(uri)))
            if (indexBehindAfterTheWrite) phone.freezeIndex()
        }

        /** The index does not show what happens after the write ([written]) until it scans. */
        var indexBehindAfterTheWrite = false

        /** What the settling waited for, in ms: the retries of a refused grant, the media index. */
        val pauses = mutableListOf<Long>()

        /** The next start: new objects over the same database and files; the mode is manual. */
        fun nextStart(mode: WriteMode = WriteMode.MANUAL) {
            phone.requests.clear()
            phone.writeOpens.clear()
            pauses.clear()
            settingsStore(context).writeMode = mode
            runBlocking { guard().restoreInterrupted(phone) { pauses += it } }
            undoStore().sweep(phone)
        }
    }

    private val cases =
        listOf(
            Case("before the edit began", End.AS_BEFORE, false, 0, false) {
                val (_, _, descriptor) = begun()
                descriptor.close()
            },
            Case("in the middle of the edit, the file cut short", End.AS_BEFORE, true, 0, true) {
                val (_, _, descriptor) = begun()
                overwrite(descriptor, rewritten.copyOf(rewritten.size * 60 / 100))
                descriptor.close()
            },
            Case("in the middle of the edit, new start and old end", End.AS_BEFORE, true, 0, true) {
                val (_, _, descriptor) = begun()
                val cut = rewritten.size * 60 / 100
                overwrite(
                    descriptor,
                    rewritten.copyOf(cut) +
                        before.copyOfRange(minOf(cut, before.size), before.size),
                )
                descriptor.close()
            },
            // Owner's decision, 2026-12-16: an edit whose undo step was not kept is put back.
            Case("after the edit, before the check", End.AS_BEFORE, true, 0, true) {
                val (_, ticket, descriptor) = begun()
                syncedLyricsEdit(lines)(descriptor)
                ticket.edited(descriptor)
                descriptor.close()
            },
            Case("after the check, before the undo step is kept", End.AS_BEFORE, true, 0, true) {
                val (guard, ticket, descriptor) = begun()
                syncedLyricsEdit(lines)(descriptor)
                ticket.edited(descriptor)
                check(guard.checks(ticket, descriptor, lines))
                descriptor.close()
            },
            Case(
                "after the check, a part of the step stored, its row not",
                End.AS_BEFORE,
                true,
                0,
                true,
            ) {
                val (guard, ticket, descriptor) = begun()
                syncedLyricsEdit(lines)(descriptor)
                ticket.edited(descriptor)
                check(guard.checks(ticket, descriptor, lines))
                descriptor.close()
                File(songFile.parentFile, "undo").apply {
                    mkdirs()
                    File(this, "orphan.part").writeBytes(ByteArray(10) { 1 })
                }
            },
            Case(
                "a later write died after its edit, an older step of the song is kept",
                End.AS_EDITED,
                true,
                1,
                true,
                true,
            ) {
                written()
                val (_, ticket, descriptor) = begun()
                syncedLyricsEdit(listOf(TimedLine(900u, "later")))(descriptor)
                ticket.edited(descriptor)
                descriptor.close()
            },
            Case("after the check, before the stamp is known", End.AS_EDITED, false, 1, true) {
                val (guard, ticket, descriptor) = begun()
                syncedLyricsEdit(lines)(descriptor)
                ticket.edited(descriptor)
                check(guard.checks(ticket, descriptor, lines))
                checkNotNull(ticket.keepStep(uri, descriptor))
                ticket.passed()
                descriptor.close()
            },
            Case("after the stamp is known, before the follow", End.AS_EDITED, false, 1, true) {
                val (guard, ticket, descriptor) = begun()
                syncedLyricsEdit(lines)(descriptor)
                ticket.edited(descriptor)
                check(guard.checks(ticket, descriptor, lines))
                val step = checkNotNull(ticket.keepStep(uri, descriptor))
                ticket.passed()
                descriptor.close()
                val stamp = checkNotNull(phone.stamp(uri))
                checkNotNull(guard.undo).stampAfter(step, stamp)
                SongQueue(db()).keep(uri, stamp)
            },
            Case("a small row waits for its follow", End.AS_EDITED, false, 1, true) {
                // The follow threw: the write was good, its copy is gone, one small row is left.
                val library =
                    MediaLibrary(
                        phone,
                        SongQueue(db()),
                        guard(moved = { _, _, _ -> throw IllegalStateException("db") }),
                        settle = {},
                        pause = {},
                    )
                val result = SongResult(song, stamp0, syncedLyricsEdit(lines), lyrics = lines)
                runBlocking { library.write(listOf(result)) }
                assertEquals(1, SafetyRows(db()).following().size)
            },
            Case("during the copy-back, the file emptied", End.AS_BEFORE, true, 0, true) {
                copyBackDies(Dies.AFTER_THE_FILE_IS_EMPTIED)
            },
            Case("during the copy-back, half of it written", End.AS_BEFORE, true, 0, true) {
                copyBackDies(Dies.HALF_WAY)
            },
            Case(
                "during the copy-back, all of it written, the row still there",
                End.AS_BEFORE,
                false,
                0,
                true,
            ) {
                copyBackDies(Dies.AT_THE_END)
            },
            Case(
                "an undo, its file before half built, no row yet",
                End.AS_EDITED,
                false,
                1,
                false,
                true,
            ) {
                written()
                safety.mkdirs()
                File(safety, copies().newName()).writeBytes(before.copyOf(before.size / 2))
            },
            Case(
                "an undo, row and copy made, the file untouched",
                End.AS_EDITED,
                false,
                1,
                false,
                true,
            ) {
                written()
                undoDies(Dies.AT_THE_END, untouched = true)
            },
            Case(
                "an undo, during the copy-back, the file emptied",
                End.AS_BEFORE,
                true,
                1,
                true,
                true,
            ) {
                written()
                undoDies(Dies.AFTER_THE_FILE_IS_EMPTIED)
            },
            Case(
                "an undo, during the copy-back, half of it written",
                End.AS_BEFORE,
                true,
                1,
                true,
                true,
            ) {
                written()
                undoDies(Dies.HALF_WAY)
            },
            Case(
                "an undo, all of it written, the row still there",
                End.AS_BEFORE,
                false,
                1,
                true,
                true,
            ) {
                written()
                undoDies(Dies.AT_THE_END)
            },
        )

    /** A failed check puts the copy back, and the process dies while it does. */
    private fun World.copyBackDies(dies: Dies) {
        val (_, ticket, descriptor) = begun(DyingCopies(safety, dies))
        syncedLyricsEdit(lines)(descriptor)
        ticket.edited(descriptor)
        val died = runCatching { ticket.restore(descriptor) }
        assertTrue("${died.exceptionOrNull()}", died.exceptionOrNull() is Error)
        // Written, if only to be put back: the media index shows a new generation.
        phone.forceBump = true
        descriptor.close()
    }

    /** The owner's undo of the write in the file; the process dies as [dies] says. */
    private fun World.undoDies(dies: Dies, untouched: Boolean = false) {
        val steps = UndoSteps(db())
        val taker =
            UndoTaker(
                phone,
                steps,
                UndoParts(File(songFile.parentFile, "undo")) { Long.MAX_VALUE },
                DyingCopies(safety, dies),
                SafetyRows(db()),
                SongQueue(db()),
                ActiveWrites(),
                settle = {},
                pause = {},
                takingBack = { if (untouched) throw Error("killed") },
            )
        phone.forceBump = !untouched
        val died = runCatching { runBlocking { taker.takeBack(song) } }
        assertTrue("${died.exceptionOrNull()}", died.exceptionOrNull() is Error)
    }

    private fun assertRepaired(case: Case, world: World, label: String) {
        val expected = if (case.end == End.AS_BEFORE) world.before else world.rewritten
        assertArrayEquals("$label: the file", expected, world.songFile.readBytes())
        assertEquals(
            "$label: write requests",
            if (case.copyGoesBack) 1 else 0,
            world.phone.requests.size,
        )
        assertEquals(
            "$label: write opens",
            if (case.copyGoesBack) 1 else 0,
            world.phone.writeOpens.size,
        )
        // A step is kept whole (its part with its row) or not at all.
        assertEquals(
            "$label: undo parts",
            case.steps,
            File(world.songFile.parentFile, "undo").list().orEmpty().size,
        )
        assertEquals("$label: no .lrc touched", 0, world.phone.lrcCalls)
        assertEquals("$label: rows", emptyList<SafetyRow>(), SafetyRows(world.db()).writing())
        assertEquals("$label: pending", emptyList<SafetyRow>(), SafetyRows(world.db()).following())
        assertEquals("$label: copies", emptyList<String>(), world.safety.list().orEmpty().toList())
        assertEquals("$label: undo steps", case.steps, world.steps())
        // What the owner said and what waits stayed, nothing new was made of the interruption,
        // and the song's rows are at the stamp the file has now.
        val now = checkNotNull(world.phone.stamp(uri))
        val suggestions = world.suggestions()
        assertEquals(
            "$label: suggestions",
            listOf(SuggestionItem.GENRE),
            suggestions.all(uri).map { it.item },
        )
        assertEquals(
            "$label: suggestions at the stamp now",
            now,
            suggestions.all(uri).single().stamp,
        )
        assertTrue(
            "$label: the no stands",
            Declined(world.db()).isDeclined(uri, SuggestionItem.ALBUM, "X", "said"),
        )
        if (case.stampIsTold) {
            assertEquals(
                "$label: the stamp is the app's own",
                now,
                SongQueue(world.db()).keptStamp(uri),
            )
        }
    }

    @Test
    fun everyStateAnInterruptedWriteCanBeInIsSettledAtTheNextStartInTheManualMode() {
        // Every state of both formats is run; what fails is listed together, not one by one.
        val failures = mutableListOf<String>()
        for (format in formats) {
            for (case in cases) {
                val label = "${format.name}, ${case.name}"
                try {
                    val world = World(format)
                    // What waits for the song is for the stamp the dead process's write began at.
                    if (!case.afterAWrite) world.seed(world.stamp0)
                    case.build(world)
                    world.nextStart()
                    assertRepaired(case, world, label)

                    // A second start finds nothing to do: no file, row or request changes.
                    val bytes = world.songFile.readBytes()
                    val rows = world.suggestions().all(uri)
                    world.nextStart()
                    assertArrayEquals("$label: second start", bytes, world.songFile.readBytes())
                    assertEquals("$label: second start requests", 0, world.phone.requests.size)
                    assertEquals("$label: second start rows", rows, world.suggestions().all(uri))
                } catch (e: AssertionError) {
                    failures += e.message.orEmpty()
                } catch (e: Exception) {
                    failures += "$label: $e"
                }
            }
        }
        assertEquals(emptyList<String>(), failures)
    }

    private fun case(name: String) = cases.single { it.name == name }

    @Test
    fun aGoodFileNeedsNoWriteAccessAndNoWaitingEvenWhenTheGrantIsRefused() {
        for (format in formats) {
            val world = World(format)
            world.seed(world.stamp0)
            case("before the edit began").build(world)
            world.phone.granted = false
            world.nextStart()
            val label = format.name
            // The row and the copy are settled without a grant: nothing to put back.
            assertEquals("$label: rows", emptyList<SafetyRow>(), SafetyRows(world.db()).writing())
            assertEquals(
                "$label: copies",
                emptyList<String>(),
                world.safety.list().orEmpty().toList(),
            )
            assertEquals("$label: requests", 0, world.phone.requests.size)
            assertEquals("$label: nothing waited for", emptyList<Long>(), world.pauses)
            assertArrayEquals("$label: the file", world.before, world.songFile.readBytes())
        }
    }

    @Test
    fun aDamagedFileWhoseGrantIsRefusedKeepsItsRowAndCopyAndIsPutBackAtALaterStart() {
        for (format in formats) {
            val world = World(format)
            world.seed(world.stamp0)
            case("in the middle of the edit, the file cut short").build(world)
            val damaged = world.songFile.readBytes()
            world.phone.granted = false
            world.nextStart()
            val label = format.name
            // Nothing is written, nothing is made of it, and the way back stays open.
            assertArrayEquals("$label: the file", damaged, world.songFile.readBytes())
            assertEquals("$label: row", 1, SafetyRows(world.db()).writing().size)
            assertEquals("$label: copy", 1, world.safety.list().orEmpty().size)
            assertEquals(
                "$label: suggestions",
                listOf(SuggestionItem.GENRE),
                world.suggestions().all(uri).map { it.item },
            )
            world.phone.granted = true
            world.nextStart()
            assertArrayEquals("$label: put back", world.before, world.songFile.readBytes())
            assertEquals("$label: row", emptyList<SafetyRow>(), SafetyRows(world.db()).writing())
        }
    }

    @Test
    fun aFileAnotherProgramChangedAfterTheDeathAndLeftWholeIsLeftAloneAndAsksForNothing() {
        for (format in formats) {
            val world = World(format)
            world.seed(world.stamp0)
            case("before the edit began").build(world)
            // Someone else tags the file meanwhile: a whole file that is neither of the app's.
            ParcelFileDescriptor.open(world.songFile, ParcelFileDescriptor.MODE_READ_WRITE).use {
                syncedLyricsEdit(listOf(TimedLine(500u, "theirs")))(it)
            }
            world.phone.generation++
            val theirs = world.songFile.readBytes()
            world.nextStart()
            val label = format.name
            assertArrayEquals("$label: the file", theirs, world.songFile.readBytes())
            assertEquals("$label: requests", 0, world.phone.requests.size)
            assertEquals("$label: rows", emptyList<SafetyRow>(), SafetyRows(world.db()).writing())
            assertEquals(
                "$label: copies",
                emptyList<String>(),
                world.safety.list().orEmpty().toList(),
            )
            // Not the app's doing: its stamp is not kept, and what waited for the old one stays
            // inert at it (as after any change from outside).
            assertEquals("$label: stamp", null, SongQueue(world.db()).keptStamp(uri))
            assertEquals(
                "$label: rows stay at the old stamp",
                world.stamp0,
                world.suggestions().all(uri).single().stamp,
            )
        }
    }

    @Test
    fun afterTheRepairTheManualGateWritesNothingAndKeepsTheEditAsASuggestion() {
        for (format in formats) {
            val world = World(format)
            world.seed(world.stamp0)
            case("in the middle of the edit, the file cut short").build(world)
            world.nextStart()
            val label = format.name
            assertArrayEquals("$label: repaired", world.before, world.songFile.readBytes())
            val now = checkNotNull(world.phone.stamp(uri))

            // The next run finds the song as it was and plans the edit again: in the manual mode
            // that is a suggestion, and the file is not opened for writing.
            val gate =
                GatedLibrary(
                    MediaLibrary(
                        world.phone,
                        SongQueue(world.db()),
                        world.guard(),
                        settle = {},
                        pause = {},
                    ),
                    { settingsStore(context).writeMode },
                    SuggestionPlans(world.suggestions(), Declined(world.db())) { null },
                )
            world.phone.requests.clear()
            world.phone.writeOpens.clear()
            val outcome = runBlocking {
                gate.write(
                    listOf(
                        SongResult(
                            song,
                            now,
                            { error("no edit runs in the manual mode") },
                            basic = BasicTags(null, null, "Album", 1999u, null),
                        ),
                    ),
                )
            }
            assertEquals(setOf(uri), outcome.stored)
            assertArrayEquals("$label: the file", world.before, world.songFile.readBytes())
            assertEquals("$label: requests", 0, world.phone.requests.size)
            assertEquals("$label: opens", 0, world.phone.writeOpens.size)
            assertEquals(
                "$label: suggestions",
                setOf(SuggestionItem.GENRE, SuggestionItem.ALBUM, SuggestionItem.YEAR),
                world.suggestions().of(uri, now).map { it.item }.toSet(),
            )
            assertEquals("$label: steps", 0, world.steps())
        }
    }

    @Test
    fun aFollowIsNotLostWhenTheMediaIndexIsBehindAtTheStart() {
        val late =
            listOf(
                "after the edit, before the check",
                "after the check, before the stamp is known",
                "an undo, all of it written, the row still there",
                "during the copy-back, the file emptied",
                "an undo, during the copy-back, the file emptied",
                "an undo, during the copy-back, half of it written",
            )
        val failures = mutableListOf<String>()
        for (format in formats) {
            for (name in late) {
                val label = "${format.name}, $name"
                try {
                    val case = case(name)
                    val world = World(format)
                    if (case.afterAWrite) {
                        world.indexBehindAfterTheWrite = true
                    } else {
                        world.seed(world.stamp0)
                        world.phone.freezeIndex()
                    }
                    case.build(world)
                    val expected = if (case.end == End.AS_BEFORE) world.before else world.rewritten

                    // The first start: the index still shows the old stamp. Nothing is told yet,
                    // one small row keeps the follow, no copy is left.
                    world.nextStart()
                    assertArrayEquals("$label: file", expected, world.songFile.readBytes())
                    assertEquals(
                        "$label: requests",
                        if (case.copyGoesBack) 1 else 0,
                        world.phone.requests.size,
                    )
                    assertEquals(
                        "$label: rows",
                        emptyList<SafetyRow>(),
                        SafetyRows(world.db()).writing(),
                    )
                    assertEquals("$label: small row", 1, SafetyRows(world.db()).following().size)
                    assertEquals(
                        "$label: copies",
                        emptyList<String>(),
                        world.safety.list().orEmpty().toList(),
                    )
                    assertEquals("$label: steps", case.steps, world.steps())

                    assertEquals("$label: not told yet", 0, world.told.size)
                    val editedSha = UndoSteps(world.db()).all().firstOrNull()?.shaAfter

                    // The index catches up: the next start follows.
                    world.phone.scan()
                    world.nextStart()
                    assertEquals("$label: told once", 1, world.told.size)
                    if (name.startsWith("an undo")) {
                        // The undo's follow: the row still says what the undo started from.
                        assertEquals(
                            "$label: an undo's row",
                            editedSha,
                            world.told.single().first.shaBefore,
                        )
                    }
                    assertArrayEquals("$label: file after", expected, world.songFile.readBytes())
                    assertEquals("$label: requests after", 0, world.phone.requests.size)
                    assertEquals("$label: writes after", 0, world.phone.writeOpens.size)
                    assertEquals(
                        "$label: pending",
                        emptyList<SafetyRow>(),
                        SafetyRows(world.db()).following(),
                    )
                    val now = checkNotNull(world.phone.stamp(uri))
                    assertEquals("$label: queue", now, SongQueue(world.db()).keptStamp(uri))
                    assertEquals(
                        "$label: suggestions at the new stamp",
                        now,
                        world.suggestions().all(uri).single().stamp,
                    )
                } catch (e: AssertionError) {
                    failures += e.message.orEmpty()
                } catch (e: Exception) {
                    failures += "$label: $e"
                }
            }
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun anEditWhoseUndoStepWasNotKeptIsPutBackInBothModesAndAKeptOneStays() {
        val states =
            listOf(
                "after the edit, before the check",
                "after the check, before the undo step is kept",
            )
        for (mode in WriteMode.entries) {
            for (format in formats) {
                for (name in states) {
                    val label = "${format.name}, $mode, $name"
                    val world = World(format)
                    world.seed(world.stamp0)
                    case(name).build(world)
                    world.nextStart(mode)
                    assertArrayEquals("$label: put back", world.before, world.songFile.readBytes())
                    assertEquals("$label: no step", 0, world.steps())
                    assertEquals(
                        "$label: rows",
                        emptyList<SafetyRow>(),
                        SafetyRows(world.db()).writing(),
                    )
                    assertEquals(
                        "$label: copies",
                        emptyList<String>(),
                        world.safety.list().orEmpty().toList(),
                    )
                    val now = checkNotNull(world.phone.stamp(uri))
                    assertEquals("$label: queue", now, SongQueue(world.db()).keptStamp(uri))
                    assertEquals(
                        "$label: suggestions",
                        now,
                        world.suggestions().all(uri).single().stamp,
                    )
                    assertTrue(
                        "$label: no",
                        Declined(world.db()).isDeclined(uri, SuggestionItem.ALBUM, "X", "said"),
                    )
                    val bytes = world.songFile.readBytes()
                    world.nextStart(mode)
                    assertArrayEquals("$label: second start", bytes, world.songFile.readBytes())
                    assertEquals("$label: second start requests", 0, world.phone.requests.size)
                }
                // The step was kept: the edit stays and can be undone.
                val label = "${format.name}, $mode, step kept"
                val world = World(format)
                world.seed(world.stamp0)
                case("after the check, before the stamp is known").build(world)
                world.nextStart(mode)
                assertArrayEquals("$label: stays", world.rewritten, world.songFile.readBytes())
                assertEquals("$label: step", 1, world.steps())
                val taken = runBlocking {
                    UndoTaker(
                            world.phone,
                            UndoSteps(world.db()),
                            UndoParts(File(world.songFile.parentFile, "undo")) { Long.MAX_VALUE },
                            world.copies(),
                            SafetyRows(world.db()),
                            SongQueue(world.db()),
                            ActiveWrites(),
                            settle = {},
                            pause = {},
                        )
                        .takeBack(song)
                }
                assertEquals(TakeBackResult.TAKEN_BACK, taken.result)
                assertArrayEquals("$label: undone", world.before, world.songFile.readBytes())
            }
        }
    }

    @Test
    fun anUnkeptEditChangedByAnotherProgramMeanwhileIsLeftAlone() {
        for (format in formats) {
            val world = World(format)
            world.seed(world.stamp0)
            case("after the edit, before the check").build(world)
            ParcelFileDescriptor.open(world.songFile, ParcelFileDescriptor.MODE_READ_WRITE).use {
                syncedLyricsEdit(listOf(TimedLine(500u, "theirs")))(it)
            }
            world.phone.generation++
            val theirs = world.songFile.readBytes()
            world.nextStart()
            assertArrayEquals(format.name, theirs, world.songFile.readBytes())
            assertEquals(format.name, 0, world.phone.requests.size)
            assertEquals(format.name, emptyList<SafetyRow>(), SafetyRows(world.db()).writing())
        }
    }

    @Test
    fun anUnkeptEditWithoutAGrantStaysWithRowAndCopyAndIsPutBackAtALaterStart() {
        for (format in formats) {
            val world = World(format)
            world.seed(world.stamp0)
            case("after the edit, before the check").build(world)
            world.phone.granted = false
            world.nextStart()
            val label = format.name
            assertArrayEquals("$label: untouched", world.rewritten, world.songFile.readBytes())
            assertEquals("$label: row", 1, SafetyRows(world.db()).writing().size)
            assertEquals("$label: copy", 1, world.safety.list().orEmpty().size)
            world.phone.granted = true
            world.nextStart()
            assertArrayEquals("$label: put back", world.before, world.songFile.readBytes())
            assertEquals("$label: rows", emptyList<SafetyRow>(), SafetyRows(world.db()).writing())
        }
    }

    @Test
    fun anUnkeptEditWithAShortCopyStaysBecauseTheCopyCannotBeVouchedFor() {
        for (format in formats) {
            val world = World(format)
            world.seed(world.stamp0)
            case("after the edit, before the check").build(world)
            val copy = world.safety.listFiles().orEmpty().single()
            copy.writeBytes(copy.readBytes().copyOf(copy.length().toInt() / 2))
            world.nextStart()
            assertArrayEquals(format.name, world.rewritten, world.songFile.readBytes())
            assertEquals(format.name, 0, world.phone.requests.size)
            assertEquals(format.name, emptyList<SafetyRow>(), SafetyRows(world.db()).writing())
        }
    }

    @Test
    fun anUndoWhoseStepIsGoneIsNeverPutBackAsAnUnkeptEdit() {
        for (format in formats) {
            val world = World(format)
            case("an undo, all of it written, the row still there").build(world)
            // The step is gone (cleared, or swept): the row's copy is what tells an undo's row.
            val steps = UndoSteps(world.db())
            steps.all().forEach { steps.delete(it.id) }
            world.nextStart()
            val label = format.name
            assertArrayEquals(
                "$label: as the undo left it",
                world.before,
                world.songFile.readBytes(),
            )
            assertEquals("$label: requests", 0, world.phone.requests.size)
            assertEquals("$label: rows", emptyList<SafetyRow>(), SafetyRows(world.db()).writing())
        }
    }
}
