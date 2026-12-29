package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.readCover
import ng.tshia.tiggidytaggidy.core.readSongDetails
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.GrantTaker
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.LrcChange
import ng.tshia.tiggidytaggidy.library.LrcFile
import ng.tshia.tiggidytaggidy.library.LrcPlacement
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.SafetyCopies
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.UndoParts
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.UndoStore
import ng.tshia.tiggidytaggidy.library.UndoTaker
import ng.tshia.tiggidytaggidy.library.WorkBudget
import ng.tshia.tiggidytaggidy.library.WriteGuard
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.appGrantTaker
import ng.tshia.tiggidytaggidy.library.inspectWithCore
import ng.tshia.tiggidytaggidy.library.songEdit
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.minimalM4aBytes
import ng.tshia.tiggidytaggidy.minimalOggVorbisBytes
import ng.tshia.tiggidytaggidy.minimalOpusBytes
import ng.tshia.tiggidytaggidy.minimalWavBytes
import ng.tshia.tiggidytaggidy.pipeline.ExtrasFound
import ng.tshia.tiggidytaggidy.pipeline.PendingExtras
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.SongExtras
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.pipeline.settledFollow
import ng.tshia.tiggidytaggidy.pipeline.undoFollow
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.settings.snapshot
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * "Accept all" (SPEC-suggestions 10, library-32): the numbers before the tap, the run over built
 * files of every format through the real core, the real library and the real index rows, and how it
 * ends. Every test that starts work awaits it; nothing sleeps (the pauses between tries are a
 * parameter of the run).
 */
@RunWith(RobolectricTestRunner::class)
class AcceptAllTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val fleets = mutableListOf<Fleet>()

    @After
    fun tearDown() {
        fleets.forEach { it.close() }
        settingsStore(context).writeMode = WriteMode.DEFAULT
    }

    /** The process dies here: an error, never caught by the run. */
    private class Death : Error("the process died")

    private class Format(val name: String, val codec: Codec, val bytes: () -> ByteArray)

    private val mp3 = Format("mp3", Codec.MP3) { silentMp3Bytes() }
    private val formats =
        listOf(
            mp3,
            Format("flac", Codec.FLAC) { minimalFlacBytes() },
            Format("m4a", Codec.AAC) { minimalM4aBytes() },
            Format("ogg", Codec.VORBIS) { minimalOggVorbisBytes() },
            Format("opus", Codec.OPUS) { minimalOpusBytes() },
        )
    private val wav = Format("wav", Codec.OTHER) { minimalWavBytes() }

    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_550u, "two"))
    private val picture =
        byteArrayOf(-119, 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10) +
            byteArrayOf(0, 0, 0, 13) +
            "IHDR".toByteArray() +
            byteArrayOf(0, 0, 2, 188.toByte(), 0, 0, 2, 188.toByte(), 8, 2, 0, 0, 0, 0)

    private fun sha256(bytes: ByteArray) =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(it)
        }

    private val all = SuggestionItem.entries.toSet()

    /** The media index and the descriptors of the phone, for many songs. */
    private class Phone : MediaFiles {
        val files = mutableMapOf<Uri, File>()
        val generations = mutableMapOf<Uri, Long>()
        var opens = 0L
        var granted: (Uri) -> Boolean = { true }

        /** The permission to manage media (SPEC-write-grants, "R4"). */
        var manage = true

        /** As the system does: a song opens for writing only after a request gave its grant. */
        var needsGrant = false
        val requests = mutableListOf<List<Uri>>()

        override fun canManageMedia() = manage

        val writeOpens = mutableListOf<Uri>()
        val lrcs = mutableMapOf<String, String>()
        private val lrcNames = mutableMapOf<Uri, String>()

        /** Called when a song is opened for writing (a latch, a death, a second writer). */
        var onOpenWrite: (Uri) -> Unit = {}

        override fun stamp(uri: Uri): FileStamp? =
            files[uri]
                ?.takeIf { it.exists() }
                ?.let { FileStamp(it.length(), 1, generations[uri] ?: 1) }

        override fun canSee() = true

        override fun openRead(uri: Uri): ParcelFileDescriptor =
            ParcelFileDescriptor.open(files.getValue(uri), ParcelFileDescriptor.MODE_READ_ONLY)

        /** What the system has given after a request: the owner's tap grants it at once. */
        private val given = mutableSetOf<Uri>()

        override fun requestWriteAccess(uris: List<Uri>) {
            requests += uris
            given += uris
        }

        override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = uris.filter { it in given }.toSet()

        override fun openWrite(uri: Uri): ParcelFileDescriptor? {
            if (!granted(uri)) return null
            if (needsGrant && uri !in given) return null
            val song = files.getValue(uri)
            if (!song.exists()) throw java.io.FileNotFoundException("gone")
            writeOpens += uri
            onOpenWrite(uri)
            val path = song.toPath()
            val marker = java.nio.file.attribute.FileTime.fromMillis(1_000_000_000_000L + ++opens)
            java.nio.file.Files.setLastModifiedTime(path, marker)
            val real = ParcelFileDescriptor.open(song, ParcelFileDescriptor.MODE_READ_WRITE)
            return object : ParcelFileDescriptor(real) {
                private var closed = false

                override fun close() {
                    super.close()
                    if (closed) return
                    closed = true
                    if (java.nio.file.Files.getLastModifiedTime(path) != marker) {
                        generations[uri] = (generations[uri] ?: 1) + 1
                    }
                }
            }
        }

        override fun findLrc(placement: LrcPlacement): LrcFile? =
            lrcs[placement.displayName]?.let {
                LrcFile(
                    lrcNames.entries.first { e -> e.value == placement.displayName }.key,
                    true,
                )
            }

        override fun createLrc(placement: LrcPlacement, text: String): Uri? {
            val uri = Uri.parse("content://media/external/file/" + (lrcNames.size + 1000))
            lrcNames[uri] = placement.displayName
            lrcs[placement.displayName] = text
            return uri
        }

        override fun updateLrc(uri: Uri, text: String) {
            lrcs[lrcNames.getValue(uri)] = text
        }

        override fun readLrc(uri: Uri): String? = lrcNames[uri]?.let { lrcs[it] }

        override fun deleteLrc(uri: Uri) {
            lrcNames.remove(uri)?.let { lrcs.remove(it) }
        }
    }

    private class Told(val song: Song, val after: FileStamp?)

    private class RecordingExtras : SongExtras {
        val written = mutableListOf<Told>()

        override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?): PendingExtras? =
            null

        override fun written(
            song: Song,
            before: FileStamp,
            after: FileStamp?,
            found: ExtrasFound.Write?,
        ) {
            written += Told(song, after)
        }
    }

    /** A library that throws for one song, as an error out of the file system does. */
    private class Throwing(private val inner: Library, private val uri: Uri) : Library {
        override fun openForReading(song: Song) = inner.openForReading(song)

        override suspend fun write(batch: List<SongResult>) =
            if (batch.any { it.song.uri == uri }) error("an error out of the library")
            else inner.write(batch)
    }

    /**
     * Songs of one phone, in one process's files: [count] songs of [formatOf], each with every kind
     * of suggestion, in the index and in the queue.
     */
    private inner class Fleet(val count: Int, formatOf: (Int) -> Format = { mp3 }) {
        val root = folder.newFolder()
        private val dbName = "accept-all-${System.nanoTime()}.db"
        private val handles = mutableListOf<QueueDatabase>()
        val phone = Phone()
        var active = ActiveWrites()
        val db = db()
        val suggestions = Suggestions(db, File(root, "suggestions"))
        val declined = Declined(db)
        val memory = PipelineMemory(db)
        val index = SongIndex(db)
        val queue = SongQueue(db)
        val extras = RecordingExtras()
        val newNames = mutableListOf<Uri>()
        val formats = (0 until count).map(formatOf)
        val songs =
            (0 until count).map {
                Song(uri(it), "Music/", "song$it.${formats[it].name}", "audio/x", 1, 1)
            }
        val before = mutableMapOf<Uri, ByteArray>()
        var reindexed = 0
        var copyRoom = Long.MAX_VALUE
        var lying = false
        var inspects = 0

        /** The index is not read again for these songs after a write (it is behind). */
        val noReindex = mutableSetOf<Uri>()
        var onReindex: (Song) -> Unit = {}
        var onSongOf: (Uri) -> Unit = {}
        var libraryOf: (Library) -> Library = { it }

        init {
            fleets += this
            for (i in 0 until count) {
                val file = File(root, songs[i].displayName)
                file.writeBytes(formats[i].bytes())
                phone.files[uri(i)] = file
                before[uri(i)] = file.readBytes()
            }
            queue.enqueue("v", songs, 1)
            songs.forEach(queue::markDone)
            for (i in 0 until count) {
                index.put(indexRow(i))
                seed(i)
            }
        }

        fun uri(i: Int): Uri = Uri.parse("content://media/external/audio/media/${i + 1}")

        fun stampOf(i: Int): FileStamp = checkNotNull(phone.stamp(uri(i)))

        fun db() = QueueDatabase(context, dbName).also { handles += it }

        fun close() {
            handles.forEach { it.close() }
            context.deleteDatabase(dbName)
        }

        fun indexRow(i: Int): IndexedSong =
            TestRows.bare(i + 1)
                .copy(
                    uri = uri(i),
                    stamp = stampOf(i),
                    displayName = songs[i].displayName,
                    title = "Old Title $i",
                    artist = "Old Artist",
                    album = "Old Album",
                    year = 1990u.toUShort(),
                    trackNumber = 2u,
                    genre = "Old Genre",
                    mood = "Old Mood",
                    bpm = 100u,
                    cover = CoverInfo(300u, 300u, "image/jpeg"),
                    lyrics = LyricsStatus.NONE,
                    file = FileFacts(formats[i].codec, 128u, 44_100u, null, 2u.toUByte()),
                )

        fun result(i: Int, withLyrics: Boolean = true) =
            SongResult(
                songs[i],
                stampOf(i),
                {},
                lrc = if (withLyrics) formatLrc(lines) else null,
                lyrics = if (withLyrics) lines else null,
                basic = BasicTags(null, null, "Album", 1999u.toUShort(), 3u, "Album Artist", 2u),
                cover = picture,
                bpm = 128u,
                names = NewNames("Clean Title $i", "Clean Artist"),
                genres = listOf("Hardstyle"),
                moods = listOf("energetic"),
                sources = mapOf(SuggestionItem.LYRICS to "lrclib"),
                trackGain = TrackGain(-650, 988_553u),
            )

        /** What the job would have kept in the manual mode for song [i]: one row per item. */
        fun seed(i: Int, withLyrics: Boolean = true) {
            SuggestionPlans(suggestions, declined, index::get).store(result(i, withLyrics))
        }

        /** The item of song [i] becomes a difference, ticked or not. */
        fun differs(i: Int, item: SuggestionItem, ticked: Boolean = false) {
            val row = suggestions.of(uri(i), stampOf(i)).first { it.item == item }
            suggestions.put(row.copy(kind = SuggestionKind.DIFFERS, ticked = ticked))
        }

        fun waiting(i: Int, at: FileStamp = stampOf(i)): Set<SuggestionItem> =
            suggestions.of(uri(i), at).map { it.item }.toSet()

        fun noes(i: Int) =
            SuggestionItem.entries.filter { declined.holds(uri(i), it, null) }.toSet()

        fun bytes(i: Int): ByteArray = phone.files.getValue(uri(i)).readBytes()

        fun details(i: Int) =
            ParcelFileDescriptor.open(
                    phone.files.getValue(uri(i)),
                    ParcelFileDescriptor.MODE_READ_ONLY,
                )
                .use { readSongDetails(it.fd) }

        fun cover(i: Int): ByteArray? =
            ParcelFileDescriptor.open(
                    phone.files.getValue(uri(i)),
                    ParcelFileDescriptor.MODE_READ_ONLY,
                )
                .use { readCover(it.fd) }

        /** What the file of song [i] holds of the accepted values. */
        fun held(i: Int): Set<SuggestionItem> {
            val d = details(i)
            return buildSet {
                if (d.tags.title == "Clean Title $i" && d.tags.artist == "Clean Artist")
                    add(SuggestionItem.NAME)
                if (d.tags.album == "Album") add(SuggestionItem.ALBUM)
                if (d.year == 1999.toUShort()) add(SuggestionItem.YEAR)
                if (d.trackNumber == 3u) add(SuggestionItem.TRACK)
                if (cover(i)?.contentEquals(picture) == true) add(SuggestionItem.COVER)
                if (d.tags.lyrics.synced != null) add(SuggestionItem.LYRICS)
                if (d.genre == "Hardstyle") add(SuggestionItem.GENRE)
                if (d.mood == "energetic") add(SuggestionItem.MOOD)
                if (d.bpm == 128u) add(SuggestionItem.BPM)
                if (d.albumArtist == "Album Artist") add(SuggestionItem.ALBUM_ARTIST)
                if (d.discNumber == 2u) add(SuggestionItem.DISC)
                if (d.trackGain == -650) add(SuggestionItem.LOUDNESS)
            }
        }

        fun undoParts() = UndoParts(File(root, "undo")) { Long.MAX_VALUE }

        fun steps() = UndoSteps(db)

        fun guard(): WriteGuard =
            WriteGuard(
                SafetyCopies(File(root, "safety")) { copyRoom },
                SafetyRows(db),
                { d ->
                    inspectWithCore(d).let {
                        if (lying) it.copy(tags = it.tags.copy(title = "lie")) else it
                    }
                },
                null,
                active,
                undo = UndoStore(undoParts(), steps()),
                settled = { r, a -> settledFollow(db)(r, a) },
                moved = { u, b, a -> Suggestions.moveRows(db, u, b, a) },
            )

        /** The library as the sweep's wiring builds it: the default taker, not by the tap. */
        var defaultTaker = false

        fun library(): Library =
            libraryOf(
                if (defaultTaker) MediaLibrary(phone, queue, guard(), settle = {}, atTheTap = false)
                else
                    MediaLibrary(
                        phone,
                        queue,
                        guard(),
                        settle = {},
                        grants = GrantTaker(phone, { true }) {},
                    ),
            )

        fun accepting(): AcceptSuggestions =
            AcceptSuggestions(
                library(),
                suggestions,
                index::get,
                memory,
                extras,
                { false },
                { s, _ -> newNames += s.uri },
                { s ->
                    onReindex(s)
                    if (s.uri !in noReindex) {
                        val now = phone.stamp(s.uri)
                        val row = index.get(s.uri)
                        if (now == null) index.delete(s.uri)
                        else if (row != null) index.put(row.copy(stamp = now))
                    }
                    reindexed++
                },
                { active.hasUri(it) },
                { u, block -> active.whileIdle(u, block) },
                { SafetyRows(db).following(it).isNotEmpty() },
                memoriesFollow(db),
                null,
                kotlinx.coroutines.Dispatchers.IO,
                settle = { u -> guard().settlePending(u, phone) },
            )

        fun store(): AcceptAllStore = AcceptAllStore(File(root, "accept-all"))

        val enqueued = AtomicInteger()

        fun starter() = AcceptAllStarter(store(), steps(), { enqueued.incrementAndGet() })

        fun plan() = askAcceptAll(suggestions, switches)

        /** Begins a run for the plan as it is now. */
        fun begin(plan: AcceptAllPlan = plan()): Long = (starter().start(plan) as Started.Run).run

        val pauses = mutableListOf<Long>()
        var onPause: () -> Unit = {}

        fun runner(
            store: AcceptAllStore = store(),
            progress: AcceptAllProgress = AcceptAllProgress(),
            permitted: () -> Boolean = { true },
            lowBattery: () -> Boolean = { false },
            budget: () -> WorkBudget = { WorkBudget({ 0L }) },
            tell: () -> Unit = {},
            spaceLeft: () -> Long = { 0L },
        ) =
            AcceptAllRun(
                store,
                steps(),
                suggestions,
                accepting(),
                songOf = { uri ->
                    onSongOf(uri)
                    songs.firstOrNull { it.uri == uri }?.takeIf { queue.state(it) != null }
                },
                stampOf = { index.get(it)?.stamp },
                titleOf = { index.get(it)?.title },
                permitted = permitted,
                lowBattery = lowBattery,
                budget = budget,
                pause = {
                    pauses += it
                    onPause()
                },
                progress = progress,
                tell = tell,
                spaceLeft = spaceLeft,
            )

        fun run(runner: AcceptAllRun = runner()): Ran = runBlocking { runner.run() }

        fun taker() =
            UndoTaker(
                phone,
                steps(),
                undoParts(),
                SafetyCopies(File(root, "safety")) { Long.MAX_VALUE },
                SafetyRows(db),
                queue,
                active,
                settle = {},
                takingBack = memory::rememberTakingBack,
                moved = undoFollow(db),
            )

        /** The mode the sweep reads at each write. */
        var mode = WriteMode.AUTOMATIC
        var sweepPermitted = true

        /** The cover switches the plan and the sweep read (review fix F6). */
        var switches = ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches(true, true)

        fun sweeper() =
            AutomaticSweep(
                mode = { mode },
                suggestions = suggestions,
                accepting = accepting(),
                songOf = { uri ->
                    onSongOf(uri)
                    songs.firstOrNull { it.uri == uri }?.takeIf { queue.state(it) != null }
                },
                stampOf = { index.get(it)?.stamp },
                leftAlone = { uri, stamp ->
                    memory.recall(uri, stamp) == ng.tshia.tiggidytaggidy.core.Memory.Failed ||
                        memory.isTakenBack(uri, stamp)
                },
                acceptAllAtWork = { store().unfinished() },
                permitted = { sweepPermitted },
                switches = { switches },
            )

        /** The job's sweep at the start of a run of the job (its run number already counted). */
        fun sweep(mayStartAnother: () -> Boolean = { true }): SweepResult = runBlocking {
            sweeper().sweep(mayStartAnother)
        }

        /** The index row of song [i] as the file is now (after an undo it was behind). */
        fun reindex(i: Int) = index.put(indexRow(i))

        fun takeBackLastRun() = runBlocking {
            taker().takeBackLastRun { u -> songs.firstOrNull { it.uri == u } }
        }

        fun nothingLeftBehind(label: String) {
            assertEquals("$label: safety rows", emptyList<Any>(), SafetyRows(db).writing())
            assertEquals("$label: pending rows", emptyList<Any>(), SafetyRows(db).following())
            assertEquals(
                "$label: copies",
                emptyList<String>(),
                File(root, "safety").list().orEmpty().toList(),
            )
        }
    }

    // ----- the list over a real run -------------------------------------------------------------

    @Test
    fun theListAsksStartsAndShowsTheEndOfARealRunOverBuiltFiles() {
        val f = Fleet(3)
        val progress = AcceptAllProgress()
        val store = f.store()
        val changed = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        val prefs = context.getSharedPreferences("accept-flow", Context.MODE_PRIVATE)
        val job = kotlinx.coroutines.SupervisorJob()
        val scope =
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined + job)
        val controller =
            ng.tshia.tiggidytaggidy.shell.list.ListController(
                scope = scope,
                io = kotlinx.coroutines.Dispatchers.IO,
                sources =
                    ng.tshia.tiggidytaggidy.shell.list.ListSources(
                        songs = { f.index.all() },
                        queued = { emptySet() },
                        settings = {
                            ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot(
                                writeMode = WriteMode.MANUAL,
                            )
                        },
                        steps = { emptyList() },
                        answers = {
                            ng.tshia.tiggidytaggidy.shell.Answers(
                                f.suggestions.waitingKinds(),
                                f.declined.all(),
                            )
                        },
                    ),
                builder =
                    ng.tshia.tiggidytaggidy.shell.list.ListStateBuilder({ _, _ ->
                        ng.tshia.tiggidytaggidy.core.Memory.New
                    }),
                fold = ng.tshia.tiggidytaggidy.shell.settings.FoldStore(prefs),
                aligning = kotlinx.coroutines.flow.MutableStateFlow(null),
                scan = { ng.tshia.tiggidytaggidy.shell.index.ScanResult.DONE },
                cancelAlignment = {},
                synchroniseNow = {},
                recordRefusal = {},
                runs = changed,
                ownersWrites = kotlinx.coroutines.flow.MutableStateFlow(null),
                acceptAll =
                    ng.tshia.tiggidytaggidy.shell.list.AcceptAllDesk(
                        ask = { f.plan() },
                        start = { f.starter().start(it) },
                        cancel = {},
                        dismiss = {
                            store.forget()
                            progress.set(null)
                        },
                        live = progress.now,
                        stored = { store.state() },
                    ),
            )
        fun waitFor(
            what: String,
            until: (ng.tshia.tiggidytaggidy.shell.list.ListState) -> Boolean,
        ) = runBlocking {
            kotlinx.coroutines.withTimeout(60_000) {
                controller.state.filterNotNull().first(until)
            }
        }
        // Three songs wait with fills and mends; the card offers them.
        try {
            val offer = waitFor("the offer") { it.suggestionSongs == 3 && it.offersSuggestions }
            assertEquals(3, offer.writableSongs)
            controller.askAcceptAll()
            val asked = waitFor("the question") { it.accept.question != null }
            assertEquals(AcceptAllNumbers(3, 0), asked.accept.question)
            controller.confirmAcceptAll()
            val begun = waitFor("the run") { it.accept.run != null }
            assertEquals(3, begun.accept.run?.total)
            assertNull(begun.accept.run?.end)
            // The run goes on below the interface; the list shows what the files say.
            assertEquals(
                Ran.Ended(AcceptAllEnd.DONE),
                f.run(f.runner(store = store, progress = progress)),
            )
            changed.tryEmit(Unit)
            val ended =
                waitFor("the end") {
                    it.accept.run?.end == AcceptAllEnd.DONE && it.suggestionSongs == 0
                }
            assertEquals(3, ended.accept.run?.written)
            assertFalse(ended.offersSuggestions)
            for (i in 0 until f.count) assertTrue(f.held(i).isNotEmpty())
            controller.dismissAcceptAll()
            waitFor("the dismissal") { it.accept.run == null }
            assertNull(store.state())
        } finally {
            // Builds and reads still under way on the io pool end before the files and the
            // database are closed.
            runBlocking { job.cancelAndJoin() }
        }
    }

    // ----- the switch back to automatic in the settings, over the real run
    // ------------------------

    @Test
    fun theSwitchBackToAutomaticAsksStartsTheRealRunOverBuiltFilesAndOnlyThenChangesTheMode() {
        val f = Fleet(3)
        val prefs = context.getSharedPreferences("mode-real", Context.MODE_PRIVATE)
        val libraryPrefs = context.getSharedPreferences("mode-real-lib", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val settings =
            ng.tshia.tiggidytaggidy.shell.settings.SettingsStore(
                prefs,
                ng.tshia.tiggidytaggidy.library.ExistingSongsStore(libraryPrefs),
                ng.tshia.tiggidytaggidy.library.CheckIntervalStore(libraryPrefs),
                setupFinished = { true },
            )
        settings.writeMode = WriteMode.MANUAL
        val job = kotlinx.coroutines.SupervisorJob()
        val controller =
            ng.tshia.tiggidytaggidy.shell.settings.SettingsController(
                scope =
                    kotlinx.coroutines.CoroutineScope(
                        kotlinx.coroutines.Dispatchers.Unconfined + job,
                    ),
                io = kotlinx.coroutines.Dispatchers.IO,
                store = settings,
                read = {
                    ng.tshia.tiggidytaggidy.shell.settings.SettingsInput(
                        settings.snapshot(),
                        settings.interval,
                        emptyMap(),
                        false,
                        ng.tshia.tiggidytaggidy.models.Manifest.PINNED,
                        emptyList(),
                    )
                },
                actions =
                    ng.tshia.tiggidytaggidy.shell.settings.SettingsActions(
                        changeInterval = {},
                        download = {},
                        deleteModels = {},
                        askAcceptAll = { f.plan() },
                        startAcceptAll = { f.starter().start(it) },
                        acceptAllAtWork = { f.store().unfinished() },
                    ),
                fixes = ng.tshia.tiggidytaggidy.shell.setup.FixTracker({ emptyList() }, {}),
            )
        fun next(
            until: (ng.tshia.tiggidytaggidy.shell.settings.ModeSwitch) -> Boolean,
        ) = runBlocking {
            kotlinx.coroutines.withTimeout(60_000) { controller.modeSwitch.first(until) }
        }
        try {
            controller.setWriteMode(WriteMode.AUTOMATIC)
            val asked = next { it.question != null }
            assertEquals(AcceptAllNumbers(3, 0), asked.question)
            assertEquals(WriteMode.MANUAL, settings.writeMode)
            for (i in 0 until f.count) assertArrayEquals(f.before.getValue(f.uri(i)), f.bytes(i))
            assertFalse(f.store().unfinished())
            controller.confirmModeSwitch()
            val begun = next { it.note != null }
            assertEquals(
                ng.tshia.tiggidytaggidy.shell.settings.ModeNote(
                    ng.tshia.tiggidytaggidy.shell.settings.ModeNoteKind.STARTED,
                    3,
                ),
                begun.note,
            )
            assertEquals(WriteMode.AUTOMATIC, settings.writeMode)
            assertTrue(f.store().unfinished())
            assertEquals(3, f.store().state()?.total)
            // A switch while the run is at work: to manual the run goes on, back to automatic is
            // refused because that run is the one run.
            controller.setWriteMode(WriteMode.MANUAL)
            assertEquals(
                ng.tshia.tiggidytaggidy.shell.settings.ModeNoteKind.MANUAL_RUN_GOES_ON,
                next { it.note != null }.note?.kind,
            )
            controller.setWriteMode(WriteMode.AUTOMATIC)
            next { it.question != null }
            controller.confirmModeSwitch()
            val refused = next {
                it.question == null &&
                    it.note?.kind == ng.tshia.tiggidytaggidy.shell.settings.ModeNoteKind.RUN_AT_WORK
            }
            assertNull(refused.question)
            assertEquals(WriteMode.MANUAL, settings.writeMode)
            // The one run ends as it would have, and wrote every song once.
            assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
            for (i in 0 until f.count) assertTrue(f.held(i).isNotEmpty())
            assertEquals(3, f.store().state()?.written)
        } finally {
            runBlocking { job.cancelAndJoin() }
        }
    }

    // ----- taking back the run the end card tells about
    // -------------------------------------------

    @Test
    fun theRunOfTheCardIsTakenBackWhileItIsTheLastAndNeverAnotherOne() {
        val f = Fleet(3)
        val run = f.begin()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        val taker = f.taker()
        val songOf = { u: Uri -> f.songs.firstOrNull { it.uri == u } }
        assertEquals(run, taker.lastRunId())
        assertEquals(3, taker.songsOfRun(run))
        // A run of the job comes in later: this one is no longer what "the last run" takes back.
        f.steps().add(f.uri(0), null, null, lrc = LrcChange.NONE to null, run = run + 1)
        assertEquals(run + 1, taker.lastRunId())
        assertNull(taker.songsOfRun(run))
        assertNull(runBlocking { taker.takeBackRun(run, songOf) })
        for (i in 0 until f.count) assertNotEquals(
            f.before.getValue(f.uri(i)).toList(),
            f.bytes(i).toList(),
        )
    }

    @Test
    fun theRunOfTheCardTakesBackEverySongOfItAndGivesTheFilesBack() {
        val f = Fleet(3)
        val run = f.begin()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        val taken = runBlocking {
            f.taker().takeBackRun(run) { u -> f.songs.firstOrNull { it.uri == u } }
        }
        assertEquals(3, taken?.takenBack)
        for (i in 0 until f.count) assertArrayEquals(f.before.getValue(f.uri(i)), f.bytes(i))
    }

    // ----- the numbers before the tap ---------------------------------------------------------

    @Test
    fun theQuestionNamesTheSongsThatWillBeWrittenAndThoseWithOnlyDifferencesApartFromThem() {
        val f = Fleet(7)
        // 0: fills and mends and a difference beside them. 1: only a difference. 2: fills only.
        f.differs(0, SuggestionItem.ALBUM)
        f.differs(0, SuggestionItem.YEAR, ticked = true)
        for (item in all - SuggestionItem.ALBUM) f.suggestions.remove(f.uri(1), f.stampOf(1), item)
        f.differs(1, SuggestionItem.ALBUM)
        // 3: the file changed since (the index holds another stamp): the rows are inert.
        f.phone.generations[f.uri(3)] = 5
        f.index.put(f.indexRow(3))
        // 4: out of scope (no row of the index). 5: gone from the queue. 6: nothing to say.
        f.index.delete(f.uri(4))
        f.queue.remove(f.songs[5])
        f.suggestions.removeAll(f.uri(6), f.stampOf(6))
        val plan = f.plan()
        assertEquals(AcceptAllNumbers(toWrite = 2, onlyDiffers = 1), plan.numbers)
        assertEquals(listOf(f.uri(0), f.uri(2)), plan.songs.map { it.uri })
        // What is confirmed for the first song: its fills and mends, not its differences.
        assertEquals(all - SuggestionItem.ALBUM - SuggestionItem.YEAR, plan.songs[0].items.keys)
        assertEquals(f.stampOf(0), plan.songs[0].stamp)
        assertEquals(all, plan.songs[1].items.keys)
    }

    @Test
    fun theNumberForSwitchingToAutomaticIsTheNumberOfSongsTheRunWouldWrite() {
        val f = Fleet(4)
        f.differs(1, SuggestionItem.ALBUM)
        for (item in all - SuggestionItem.ALBUM) f.suggestions.remove(f.uri(1), f.stampOf(1), item)
        f.queue.remove(f.songs[3])
        val numbers = f.plan().numbers
        assertEquals(2, numbers.toWrite)
        f.begin()
        f.run()
        // Every song that had a fill or a mend in scope was written: exactly that many.
        assertEquals(numbers.toWrite, f.steps().all().size)
    }

    @Test
    fun thePlanForThousandsOfSongsComesFromOneQueryAndNoFileIsOpened() {
        val db = QueueDatabase(context, null)
        try {
            val index = SongIndex(db)
            val queue = SongQueue(db)
            val suggestions = Suggestions(db, File(folder.root, "many"))
            val songs =
                (1..3_000).map { Song(TestRows.uri(it), "Music/", "s$it.mp3", "audio/mpeg", 1, 1) }
            queue.enqueue("v", songs, 1)
            for (batch in songs.chunked(100)) {
                batch.forEach { index.put(TestRows.complete(it.uri.lastPathSegment!!.toInt())) }
                suggestions.putAll(
                    batch.flatMap { song ->
                        listOf(SuggestionItem.ALBUM, SuggestionItem.YEAR, SuggestionItem.BPM).map {
                            Suggestion(
                                song.uri,
                                TestRows.stamp,
                                it,
                                if (it == SuggestionItem.YEAR) SuggestionKind.DIFFERS
                                else SuggestionKind.FILLS,
                                null,
                                "v",
                                null,
                                true,
                            ) to null
                        }
                    },
                ) {
                    true
                }
            }
            // A thousand songs that only differ.
            for (song in songs.take(1_000)) {
                suggestions.remove(song.uri, TestRows.stamp, SuggestionItem.ALBUM)
                suggestions.remove(song.uri, TestRows.stamp, SuggestionItem.BPM)
            }
            val started = System.nanoTime()
            val plan = askAcceptAll(suggestions)
            val ms = (System.nanoTime() - started) / 1_000_000
            assertEquals(AcceptAllNumbers(toWrite = 2_000, onlyDiffers = 1_000), plan.numbers)
            assertTrue("the plan took $ms ms", ms < 5_000)
        } finally {
            db.close()
        }
    }

    // ----- what is written --------------------------------------------------------------------

    @Test
    fun fillsAndMendsOfEverySongInEveryFormatAreWrittenOneStepEachAndADifferenceNeverIs() {
        val f = Fleet(formats.size) { formats[it] }
        for (i in 0 until f.count) {
            // The owner ticked this difference somewhere; the run must not take it.
            f.differs(i, SuggestionItem.ALBUM, ticked = true)
            f.differs(i, SuggestionItem.TRACK)
        }
        val run = f.begin()
        val state = AcceptAllProgress()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run(f.runner(progress = state)))
        val kept = setOf(SuggestionItem.ALBUM, SuggestionItem.TRACK)
        for (i in 0 until f.count) {
            val label = f.formats[i].name
            assertEquals("$label: the file holds what was confirmed", all - kept, f.held(i))
            // The differences wait, at the stamp the file has now, and are no noes.
            assertEquals("$label: they wait", kept, f.waiting(i))
            assertEquals("$label: no noes", emptySet<SuggestionItem>(), f.noes(i))
            assertEquals("$label: one step", 1, f.steps().all().count { it.uri == f.uri(i) })
            assertEquals("$label: .lrc", formatLrc(lines), f.phone.lrcs["song$i.lrc"])
        }
        assertEquals(setOf(run), f.steps().all().map { it.run }.toSet())
        assertEquals(f.count, f.phone.writeOpens.size)
        f.nothingLeftBehind("all formats")
        val end = checkNotNull(state.now.value)
        assertEquals(f.count, end.written)
        assertEquals(emptyMap<SongEnd, Int>(), end.notWritten)
        assertEquals(AcceptAllEnd.DONE, end.end)
        // The undo of the run gives every file back byte for byte.
        val taken = f.takeBackLastRun()
        assertEquals(f.count, taken.takenBack)
        for (i in 0 until f.count) {
            assertArrayEquals("${f.formats[i].name}: undo", f.before.getValue(f.uri(i)), f.bytes(i))
            assertEquals(null, f.phone.lrcs["song$i.lrc"])
        }
    }

    @Test
    fun aSongWithOnlyDifferencesIsNotTouched() {
        val f = Fleet(2)
        for (item in all - SuggestionItem.ALBUM) f.suggestions.remove(f.uri(0), f.stampOf(0), item)
        f.differs(0, SuggestionItem.ALBUM, ticked = true)
        f.begin()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        assertArrayEquals(f.before.getValue(f.uri(0)), f.bytes(0))
        assertEquals(setOf(SuggestionItem.ALBUM), f.waiting(0))
        assertEquals(0, f.steps().all().count { it.uri == f.uri(0) })
        assertEquals(1, f.phone.writeOpens.size)
    }

    @Test
    fun threeHundredSongsAreWrittenOnceEachAsOneRunWithTheTruthAboutHowFarItIs() {
        val f = Fleet(300)
        val run = f.begin()
        val seen = mutableListOf<AcceptAllState>()
        val progress = AcceptAllProgress()
        val ran =
            f.run(
                f.runner(progress = progress, tell = { seen += checkNotNull(progress.now.value) }),
            )
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), ran)
        assertEquals((1..300).toList(), seen.map { it.done })
        assertTrue(seen.all { it.total == 300 })
        val end = checkNotNull(progress.now.value)
        assertEquals(300, end.written)
        assertEquals(300, f.steps().all().size)
        assertEquals(setOf(run), f.steps().all().map { it.run }.toSet())
        assertEquals(300, f.steps().ofLastRun().size)
        assertEquals(end, f.store().state())
        // Every file holds everything; one request for write access per song, none beyond.
        assertTrue((0 until 300).all { f.held(it) == all })
        assertEquals(300, f.phone.requests.size)
    }

    // ----- how far it is, cancel, kill -------------------------------------------------------

    @Test
    fun theSongInHandAndTheCountsAreSeenWhileTheRunGoesOn() {
        val f = Fleet(4)
        f.begin()
        val progress = AcceptAllProgress()
        val inHand = mutableListOf<Pair<Uri?, String?>>()
        f.onSongOf = { inHand += progress.now.value?.inHand to progress.now.value?.title }
        f.run(f.runner(progress = progress))
        assertEquals((0 until 4).map { f.uri(it) to "Old Title $it" }, inHand)
        assertEquals(4, progress.now.value!!.written)
        assertEquals(null, progress.now.value!!.inHand)
    }

    @Test
    fun cancelStopsBetweenTwoSongsAndNeverInTheMiddleOfAWrite() {
        val f = Fleet(8)
        f.begin()
        val store = f.store()
        // The owner taps "Cancel" while the fifth song is being written.
        f.phone.onOpenWrite = { if (it == f.uri(4)) store.requestCancel() }
        val progress = AcceptAllProgress()
        assertEquals(Ran.Ended(AcceptAllEnd.CANCELLED), f.run(f.runner(store, progress)))
        for (i in 0..4) {
            assertEquals("song $i is whole", all, f.held(i))
            assertEquals(1, f.steps().all().count { it.uri == f.uri(i) })
        }
        for (i in 5..7) {
            assertArrayEquals(f.before.getValue(f.uri(i)), f.bytes(i))
            assertEquals(all, f.waiting(i))
        }
        f.nothingLeftBehind("cancel")
        val state = checkNotNull(progress.now.value)
        assertEquals(5, state.written)
        assertEquals(3, state.notReached)
        assertEquals(AcceptAllEnd.CANCELLED, state.end)
        assertFalse(store.unfinished())
        assertEquals(5, f.takeBackLastRun().takenBack)
    }

    @Test
    fun aCancelAskedBeforeTheRunReachesAnySongWritesNothing() {
        val f = Fleet(3)
        f.begin()
        f.store().requestCancel()
        assertEquals(Ran.Ended(AcceptAllEnd.CANCELLED), f.run())
        assertEquals(0, f.phone.writeOpens.size)
        assertEquals(3, f.fleetState().notReached)
    }

    private fun Fleet.fleetState() = checkNotNull(store().state())

    @Test
    fun aProcessKilledBetweenSongsGoesOnWhereItStoppedAndWritesNoSongTwice() {
        val f = Fleet(10)
        f.differs(4, SuggestionItem.ALBUM)
        val run = f.begin()
        var told = 0
        try {
            f.run(f.runner(tell = { if (++told == 4) throw Death() }))
            error("the process should have died")
        } catch (_: Death) {
            // killed after the fourth song's line was kept
        }
        // The next start: new objects over the same files; the song claims of the dead are gone.
        f.active = ActiveWrites()
        val cold = AcceptAllStore(File(f.root, "accept-all"))
        val before = checkNotNull(cold.state())
        assertEquals(4, before.written)
        assertEquals(null, before.end)
        assertTrue(cold.unfinished())
        val opensBefore = f.phone.writeOpens.size
        val progress = AcceptAllProgress()
        assertEquals(
            Ran.Ended(AcceptAllEnd.DONE),
            f.run(f.runner(AcceptAllStore(File(f.root, "accept-all")), progress)),
        )
        assertEquals(6, f.phone.writeOpens.size - opensBefore)
        val end = checkNotNull(progress.now.value)
        assertEquals(10, end.written)
        assertEquals(10, f.steps().all().size)
        assertEquals(setOf(run), f.steps().all().map { it.run }.toSet())
        assertEquals(10, f.takeBackLastRun().takenBack)
    }

    @Test
    fun aProcessKilledAfterAWriteBeforeItsLineIsKeptCountsThatSongOnceAndWritesItNotAgain() {
        for (withDifference in listOf(true, false)) {
            val f = Fleet(5)
            if (withDifference) f.differs(2, SuggestionItem.ALBUM)
            val run = f.begin()
            var reindexes = 0
            f.onReindex = { if (++reindexes == 3) throw Death() }
            try {
                f.run()
                error("the process should have died")
            } catch (_: Death) {
                // the third song is written and its step is kept; its line is not
            }
            f.active = ActiveWrites()
            f.onReindex = {}
            assertEquals(2, checkNotNull(f.store().state()).written)
            val opens = f.phone.writeOpens.size
            val progress = AcceptAllProgress()
            assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run(f.runner(progress = progress)))
            // Two songs are left to write; the third is counted, not written again.
            assertEquals("difference $withDifference", 2, f.phone.writeOpens.size - opens)
            val end = checkNotNull(progress.now.value)
            assertEquals(5, end.written)
            assertEquals(emptyMap<SongEnd, Int>(), end.notWritten)
            assertEquals(5, f.steps().all().size)
            assertEquals(setOf(run), f.steps().all().map { it.run }.toSet())
            assertEquals(5, f.takeBackLastRun().takenBack)
        }
    }

    @Test
    fun aRunWhoseStepsAreTakenBackIsNoCardAndItsRecordGoes() {
        // The take-back ended; the process died before the record was cleared. The next start
        // reads the record: it must not show a card for a run that was taken back.
        val f = Fleet(3)
        f.begin()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        val shown = checkNotNull(f.store().stateUnlessTakenBack(f.steps()::hasStepOfRun))
        assertEquals(3, shown.written)
        assertEquals(3, f.takeBackLastRun().takenBack)
        assertNull(f.store().stateUnlessTakenBack(f.steps()::hasStepOfRun))
        assertNull(f.store().state())
    }

    @Test
    fun aRunThatBeginsWhileTheOldOneIsJudgedKeepsItsRecord() {
        val f = Fleet(2)
        val plan = f.plan()
        val old = f.begin(plan)
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        assertEquals(2, f.takeBackLastRun().takenBack)
        var newer = 0L
        // The undo store is asked after the record was read: a new run begins and ends here (held
        // by the question itself, nothing sleeps).
        val shown =
            f.store().stateUnlessTakenBack { run ->
                assertEquals(old, run)
                newer = f.begin(plan)
                f.store().requestCancel()
                assertEquals(Ran.Ended(AcceptAllEnd.CANCELLED), f.run())
                f.steps().hasStepOfRun(run)
            }
        assertNull(shown)
        assertNotEquals(old, newer)
        // Only the record that was judged goes: the new run keeps its own.
        assertEquals(newer, checkNotNull(f.store().state()).run)
    }

    @Test
    fun aPartlyTakenBackRunKeepsItsRecord() {
        val f = Fleet(3)
        f.begin()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        val taken = runBlocking { f.taker().takeBack(f.songs[0]) }
        assertEquals(ng.tshia.tiggidytaggidy.library.TakeBackResult.TAKEN_BACK, taken.result)
        val shown = checkNotNull(f.store().stateUnlessTakenBack(f.steps()::hasStepOfRun))
        assertEquals(3, shown.written)
        assertNotNull(f.store().state())
    }

    @Test
    fun theLiveCardOfARunWhoseLastSongWasTakenBackOneByOneGoesAtTheNextReading() {
        val f = Fleet(2)
        val progress = AcceptAllProgress()
        f.begin()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run(f.runner(progress = progress)))
        progress.dropIfTakenBack(f.steps()::hasStepOfRun)
        assertEquals(2, checkNotNull(progress.now.value).written)
        for (song in f.songs.take(2)) runBlocking { f.taker().takeBack(song) }
        progress.dropIfTakenBack(f.steps()::hasStepOfRun)
        assertNull(progress.now.value)
    }

    @Test
    fun aRunThatWroteNothingKeepsItsRecordWhileThereAreNoStepsOfIt() {
        // No step is no sign of a take-back when the run wrote nothing.
        val f = Fleet(2)
        f.begin()
        f.store().requestCancel()
        assertEquals(Ran.Ended(AcceptAllEnd.CANCELLED), f.run())
        assertEquals(
            0,
            checkNotNull(f.store().stateUnlessTakenBack(f.steps()::hasStepOfRun)).written,
        )
    }

    @Test
    fun aProcessKilledAtTheOpeningOfASongLeavesItAsItWasAndTheNextStartWritesIt() {
        val f = Fleet(4)
        f.begin()
        var died = false
        f.phone.onOpenWrite = {
            if (it == f.uri(2) && !died) {
                died = true
                throw Death()
            }
        }
        try {
            f.run()
            error("the process should have died")
        } catch (_: Death) {
            // killed
        }
        f.active = ActiveWrites()
        assertArrayEquals(f.before.getValue(f.uri(2)), f.bytes(2))
        assertEquals(2, checkNotNull(f.store().state()).written)
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        assertEquals(4, f.steps().all().size)
        assertEquals(all, f.held(2))
    }

    @Test
    fun theBudgetEndsAPassAndTheNextOneGoesOnWithTheSongsLeft() {
        val f = Fleet(9)
        val run = f.begin()
        var clock = 0L
        f.onSongOf = { clock++ }
        assertEquals(Ran.MoreToDo, f.run(f.runner(budget = { WorkBudget({ clock }, 4L) })))
        assertEquals(4, f.steps().all().size)
        assertTrue(f.store().unfinished())
        clock = 0
        assertEquals(
            Ran.Ended(AcceptAllEnd.DONE),
            f.run(f.runner(budget = { WorkBudget({ clock }, 100L) })),
        )
        assertEquals(9, f.steps().all().size)
        assertEquals(setOf(run), f.steps().all().map { it.run }.toSet())
        assertEquals(9, checkNotNull(f.store().state()).written)
    }

    @Test
    fun aRunThatWasEndedIsNotRunAgainAndNoRunIsNothing() {
        val f = Fleet(2)
        assertEquals(Ran.NoRun, f.run())
        f.begin()
        f.run()
        val opens = f.phone.writeOpens.size
        assertEquals(Ran.NoRun, f.run())
        assertEquals(opens, f.phone.writeOpens.size)
    }

    // ----- beside the job and the service ----------------------------------------------------

    @Test
    fun aSongHeldByTheJobIsTriedAgainLaterInTheRunAndTheOthersAreNotHeldUp() {
        val f = Fleet(5)
        f.begin()
        assertTrue(f.active.claimWrite(f.uri(2)))
        // The job lets the song go while the run waits before its second pass.
        f.onPause = { f.active.releaseWrite(f.uri(2)) }
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        assertEquals(
            listOf(0, 1, 3, 4, 2).map { f.uri(it) },
            f.phone.writeOpens,
        )
        assertEquals(1, f.pauses.size)
        assertTrue((0 until 5).all { f.held(it) == all })
    }

    @Test
    fun aSongThatStaysBusyIsToldAsNotWrittenAfterABoundedNumberOfTriesAndKeepsItsSuggestions() {
        val f = Fleet(5)
        f.begin()
        assertTrue(f.active.claimWrite(f.uri(1)))
        val progress = AcceptAllProgress()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run(f.runner(progress = progress)))
        val state = checkNotNull(progress.now.value)
        assertEquals(4, state.written)
        assertEquals(mapOf(SongEnd.BUSY to 1), state.notWritten)
        assertEquals(AcceptAll.TRIES - 1, f.pauses.size)
        assertArrayEquals(f.before.getValue(f.uri(1)), f.bytes(1))
        assertEquals(all, f.waiting(1))
        assertEquals(emptySet<SuggestionItem>(), f.noes(1))
        // The others were written in the first pass, none waited for it.
        assertEquals(listOf(0, 2, 3, 4).map { f.uri(it) }, f.phone.writeOpens)
    }

    @Test
    fun aSongOfTheRunIsNeverWrittenBesideAJobThatComesToItAndItsOwnSongsMeanwhileAreNotInTheRun() {
        val f = Fleet(6)
        // The last song is the job's: nothing waits for it.
        f.suggestions.removeAll(f.uri(5), f.stampOf(5))
        f.steps().nextRun()
        val run = f.begin()
        val job = f.library()
        var nested = false
        var refused: Set<Uri>? = null
        var jobResult: ng.tshia.tiggidytaggidy.library.WriteOutcome? = null
        f.phone.onOpenWrite = {
            if (it == f.uri(2) && !nested) {
                nested = true
                // The job comes to the very song the run is writing, and to its own song.
                val same = runBlocking { job.write(listOf(f.result(2))) }
                refused = same.claimRefused
                jobResult = runBlocking { job.write(listOf(jobsWrite(f, 5))) }
            }
        }
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        assertEquals(setOf(f.uri(2)), refused)
        assertEquals(
            ng.tshia.tiggidytaggidy.library.WriteResult.WRITTEN,
            jobResult!!.results[f.uri(5)],
        )
        assertEquals("one step for the song held", 1, f.steps().all().count { it.uri == f.uri(2) })
        assertEquals(all, f.held(2))
        // The job's step carries the number it had; the run's carry the run's.
        assertEquals(run, f.steps().all().first { it.uri == f.uri(0) }.run)
        assertNotEquals(run, f.steps().all().first { it.uri == f.uri(5) }.run)
        // "Undo the last run" takes back the run and nothing else.
        val taken = f.takeBackLastRun()
        assertEquals(5, taken.takenBack)
        assertEquals(0, taken.not)
        for (i in 0..4) assertArrayEquals("song $i", f.before.getValue(f.uri(i)), f.bytes(i))
        assertEquals(listOf("Hardstyle"), listOf(f.details(5).genre))
    }

    private fun jobsWrite(f: Fleet, i: Int) =
        SongResult(
            f.songs[i],
            f.stampOf(i),
            songEdit(null, null, null, genres = listOf("Hardstyle")),
            genres = listOf("Hardstyle"),
        )

    @Test
    fun aRunOfTheJobThatBeginsMeanwhileIsALaterRunAndTheLastOne() {
        val f = Fleet(4)
        f.suggestions.removeAll(f.uri(3), f.stampOf(3))
        val run = f.begin()
        val job = f.library()
        var nested = false
        f.phone.onOpenWrite = {
            if (it == f.uri(1) && !nested) {
                nested = true
                f.steps().nextRun()
                runBlocking { job.write(listOf(jobsWrite(f, 3))) }
            }
        }
        f.run()
        assertTrue(f.steps().all().first { it.uri == f.uri(3) }.run > run)
        // The last run is the one that began last: the job's. The run's songs stay written.
        val taken = f.takeBackLastRun()
        assertEquals(1, taken.takenBack)
        assertEquals(all, f.held(0))
        assertEquals(emptyList<String>(), listOfNotNull(f.details(3).genre))
    }

    @Test
    fun theModeSwitchedMeanwhileDoesNotStopTheRun() {
        for (mode in WriteMode.entries) {
            val f = Fleet(4)
            f.begin()
            f.phone.onOpenWrite = { if (it == f.uri(1)) settingsStore(context).writeMode = mode }
            settingsStore(context).writeMode =
                if (mode == WriteMode.MANUAL) WriteMode.AUTOMATIC else WriteMode.MANUAL
            assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
            assertEquals("$mode", 4, f.steps().all().size)
            assertTrue((0 until 4).all { f.held(it) == all })
        }
    }

    // ----- what cannot be written --------------------------------------------------------------

    @Test
    fun everyResultOfAnAcceptedWriteIsToldByNumberAndReasonAndTheSongKeepsWhatItMay() {
        val f = Fleet(12) { if (it == 6) wav else mp3 }
        // 6: a kind of file the core does not write, and no lyrics to place.
        f.suggestions.remove(f.uri(6), f.stampOf(6), SuggestionItem.LYRICS)
        f.index.put(f.indexRow(6))
        val plan = f.plan()
        val run = f.begin(plan)
        // 1: the job holds the song for the whole run.
        assertTrue(f.active.claimWrite(f.uri(1)))
        // 2: the index never learns of the write that moved the rows (it is behind).
        f.phone.generations[f.uri(2)] = 2
        Suggestions.moveRows(f.db, f.uri(2), f.index.get(f.uri(2))!!.stamp, f.stampOf(2))
        f.noReindex += f.uri(2)
        // 3: another program changed the file after the rows were found.
        f.phone.generations[f.uri(3)] = 2
        // 4: the file was deleted.
        f.phone.files.getValue(f.uri(4)).delete()
        // 5: the check after the edit fails; 9: no room; 10: write access is refused.
        val liars = setOf(f.uri(5))
        val poor = setOf(f.uri(9))
        f.phone.granted = { it != f.uri(10) }
        f.onSongOf = {
            f.lying = it in liars
            f.copyRoom = if (it in poor) 0 else Long.MAX_VALUE
        }
        // 7: the rows were replaced by other values after the owner confirmed.
        for (row in f.suggestions.of(f.uri(7), f.stampOf(7))) {
            f.suggestions.put(
                row.copy(after = row.after + "!"),
                if (row.item == SuggestionItem.COVER) picture + 1 else null,
            )
        }
        // 8: the owner accepted this song himself since.
        runBlocking {
            val a = f.accepting()
            val rows = f.suggestions.of(f.uri(8), f.stampOf(8))
            a.accept(f.songs[8], f.stampOf(8), a.sawOf(rows))
        }
        // 11: an error out of the library, before it did anything.
        f.libraryOf = { Throwing(it, f.uri(11)) }
        val progress = AcceptAllProgress()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run(f.runner(progress = progress)))
        val state = checkNotNull(progress.now.value)
        assertEquals(1, state.written)
        assertEquals(
            mapOf(
                SongEnd.BUSY to 1,
                SongEnd.BEHIND to 1,
                SongEnd.FILE_CHANGED to 1,
                SongEnd.GONE to 1,
                SongEnd.FAILED to 1,
                SongEnd.UNSUPPORTED to 1,
                SongEnd.CARD_CHANGED to 1,
                SongEnd.NOTHING_WAITING to 1,
                SongEnd.NO_ROOM to 1,
                SongEnd.REFUSED to 1,
                SongEnd.UNCLEAR to 1,
            ),
            state.notWritten,
        )
        assertEquals(12, state.done)
        // The song that was written is whole; the others are as they were.
        assertEquals(all, f.held(0))
        for (i in listOf(1, 2, 3, 5, 6, 7, 9, 10, 11)) {
            assertArrayEquals("song $i untouched", f.before.getValue(f.uri(i)), f.bytes(i))
        }
        // They keep their suggestions, but for the one whose file somebody else changed (13).
        for (i in listOf(1, 2, 7, 9, 10, 11)) assertTrue(
            "song $i keeps its rows",
            f.waiting(i, f.index.get(f.uri(i))!!.stamp).isNotEmpty() || f.waiting(i).isNotEmpty(),
        )
        assertEquals(
            "changed from outside: the rows of the old stamp go",
            emptySet<SuggestionItem>(),
            f.waiting(3, f.index.get(f.uri(3))!!.stamp),
        )
        assertEquals(
            "the check failed: the rows moved to the stamp the file has",
            all,
            f.waiting(5),
        )
        assertEquals(emptySet<SuggestionItem>(), f.noes(0))
        assertTrue((0..11).all { f.noes(it).isEmpty() })
        f.nothingLeftBehind("results")
        // One step, of this run, for the song that was written; none for the others.
        val ofTheRun = f.steps().all().filter { it.uri != f.uri(8) }
        assertEquals(listOf(run), ofTheRun.map { it.run })
        assertNotEquals(run, f.steps().all().first { it.uri == f.uri(8) }.run)
    }

    @Test
    fun withoutWriteAccessInPlaceNothingIsTriedAndNoRequestIsMade() {
        val f = Fleet(5)
        f.begin()
        val progress = AcceptAllProgress()
        assertEquals(
            Ran.Ended(AcceptAllEnd.NO_WRITE_ACCESS),
            f.run(f.runner(progress = progress, permitted = { false })),
        )
        assertEquals(0, f.phone.requests.size)
        assertEquals(0, f.phone.writeOpens.size)
        val state = checkNotNull(progress.now.value)
        assertEquals(5, state.notReached)
        assertEquals(0, state.done)
        assertTrue((0 until 5).all { f.waiting(it) == all })
    }

    @Test
    fun songsRefusedInARowAreToldOneByOneAsLongAsThePermissionIsThere() {
        val f = Fleet(10)
        f.begin()
        f.phone.granted = { false }
        val progress = AcceptAllProgress()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run(f.runner(progress = progress)))
        val state = checkNotNull(progress.now.value)
        assertEquals(mapOf(SongEnd.REFUSED to 10), state.notWritten)
        for (i in 0 until 10) {
            assertArrayEquals(f.before.getValue(f.uri(i)), f.bytes(i))
            assertEquals(all, f.waiting(i))
            assertEquals(emptySet<SuggestionItem>(), f.noes(i))
        }
        assertEquals(0, f.steps().all().size)
        f.nothingLeftBehind("refused")
    }

    @Test
    fun aSingleRefusalAmongWrittenSongsDoesNotEndTheRun() {
        val f = Fleet(6)
        f.begin()
        f.phone.granted = { it != f.uri(2) && it != f.uri(4) }
        val progress = AcceptAllProgress()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run(f.runner(progress = progress)))
        assertEquals(4, progress.now.value!!.written)
        assertEquals(mapOf(SongEnd.REFUSED to 2), progress.now.value!!.notWritten)
    }

    @Test
    fun noRoomInARowEndsTheRunEarlyAndNoRoomHereAndThereDoesNot() {
        val f = Fleet(10)
        f.begin()
        f.copyRoom = 0
        val progress = AcceptAllProgress()
        assertEquals(Ran.Ended(AcceptAllEnd.NO_ROOM), f.run(f.runner(progress = progress)))
        assertEquals(
            mapOf(SongEnd.NO_ROOM to AcceptAll.STOP_IN_A_ROW),
            progress.now.value!!.notWritten,
        )
        assertEquals(10 - AcceptAll.STOP_IN_A_ROW, progress.now.value!!.notReached)
        assertEquals(0, f.steps().all().size)
        // Here and there: never enough in a row.
        val g = Fleet(9)
        g.begin()
        val poor = setOf(0, 1, 3, 4, 6, 7).map { g.uri(it) }.toSet()
        g.onSongOf = { g.copyRoom = if (it in poor) 0 else Long.MAX_VALUE }
        val p2 = AcceptAllProgress()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), g.run(g.runner(progress = p2)))
        assertEquals(3, p2.now.value!!.written)
        assertEquals(mapOf(SongEnd.NO_ROOM to 6), p2.now.value!!.notWritten)
    }

    @Test
    fun aLowBatteryWithoutAChargerEndsTheRunBetweenTwoSongs() {
        val f = Fleet(8)
        f.begin()
        val progress = AcceptAllProgress()
        val ran = f.run(f.runner(progress = progress, lowBattery = { f.steps().all().size >= 3 }))
        assertEquals(Ran.Ended(AcceptAllEnd.BATTERY_LOW), ran)
        assertEquals(3, progress.now.value!!.written)
        assertEquals(5, progress.now.value!!.notReached)
        assertTrue((3 until 8).all { f.waiting(it) == all })
    }

    // ----- what was confirmed ------------------------------------------------------------------

    @Test
    fun suggestionsThatJoinAfterTheTapAreNotWrittenAndWaitForTheOwner() {
        val f = Fleet(3)
        // Song 0 had no genre suggestion when the question was asked; song 2 had no suggestion.
        f.suggestions.remove(f.uri(0), f.stampOf(0), SuggestionItem.GENRE)
        f.suggestions.removeAll(f.uri(2), f.stampOf(2))
        val plan = f.plan()
        f.begin(plan)
        // After the tap the genre is found for song 0, and song 2 gets suggestions.
        f.seed(2)
        SuggestionPlans(f.suggestions, f.declined, f.index::get)
            .store(
                SongResult(f.songs[0], f.stampOf(0), {}, genres = listOf("Hardstyle")),
            )
        f.run()
        assertEquals(all - SuggestionItem.GENRE, f.held(0))
        assertEquals(setOf(SuggestionItem.GENRE), f.waiting(0))
        assertEquals(emptySet<SuggestionItem>(), f.noes(0))
        assertArrayEquals(f.before.getValue(f.uri(2)), f.bytes(2))
        assertEquals(all, f.waiting(2))
        assertEquals(all, f.held(1))
    }

    @Test
    fun anItemWhoseValueChangedAfterTheTapWaitsAndTheOthersAreWritten() {
        val f = Fleet(2)
        val plan = f.plan()
        f.begin(plan)
        val row = f.suggestions.of(f.uri(0), f.stampOf(0)).first { it.item == SuggestionItem.MOOD }
        f.suggestions.put(row.copy(after = "[\"calm\"]"))
        f.run()
        assertEquals(all - SuggestionItem.MOOD, f.held(0))
        assertEquals(setOf(SuggestionItem.MOOD), f.waiting(0))
        assertEquals(all, f.held(1))
    }

    @Test
    fun aDifferenceThatReplacedAConfirmedFillIsNeverWritten() {
        val f = Fleet(1)
        val plan = f.plan()
        f.begin(plan)
        // The album was a fill when confirmed; now another value differs from what the file says.
        val row = f.suggestions.of(f.uri(0), f.stampOf(0)).first { it.item == SuggestionItem.ALBUM }
        f.suggestions.put(row.copy(kind = SuggestionKind.DIFFERS, ticked = true))
        f.run()
        assertEquals(all - SuggestionItem.ALBUM, f.held(0))
        assertEquals(setOf(SuggestionItem.ALBUM), f.waiting(0))
    }

    // ----- starting, and what is not queued ---------------------------------------------------

    @Test
    fun startedTwiceItIsOneRunAndNothingWaitingStartsNone() {
        val f = Fleet(3)
        val plan = f.plan()
        val first = f.starter().start(plan)
        assertTrue(first is Started.Run)
        assertEquals(Started.AlreadyRunning, f.starter().start(plan))
        assertEquals((first as Started.Run).run, f.store().load()!!.run)
        f.run()
        // After its end a new one may begin, with a number of its own.
        f.seed(0)
        val second = f.starter().start(f.plan())
        assertTrue(second is Started.Run)
        assertTrue((second as Started.Run).run > first.run)
        f.run()
        assertEquals(Started.NothingToWrite, f.starter().start(f.plan()))
        assertFalse(f.store().unfinished())
    }

    @Test
    fun twoTapsAtTheSameTimeStartOneRun() {
        val f = Fleet(3)
        val plan = f.plan()
        val pool = Executors.newFixedThreadPool(6)
        try {
            val go = CountDownLatch(1)
            val results =
                (1..6).map {
                    pool.submit<Started> {
                        go.await()
                        f.starter().start(plan)
                    }
                }
            go.countDown()
            val started = results.map { it.get(30, TimeUnit.SECONDS) }
            assertEquals(1, started.count { it is Started.Run })
            assertEquals(5, started.count { it == Started.AlreadyRunning })
        } finally {
            pool.shutdown()
            assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
        }
    }

    @Test
    fun theRunQueuesNoSongAndOnlyAnAcceptedNameStartsTheNewLookups() {
        val f = Fleet(4)
        f.suggestions.remove(f.uri(2), f.stampOf(2), SuggestionItem.NAME)
        f.suggestions.remove(f.uri(3), f.stampOf(3), SuggestionItem.NAME)
        f.begin()
        f.run()
        assertEquals(listOf(f.uri(0), f.uri(1)), f.newNames)
        assertEquals(emptySet<Uri>(), f.queue.queuedUris())
        assertTrue(f.songs.all { f.queue.state(it) == QueueState.DONE })
    }

    @Test
    fun theNewNamesAskForOneFollowUpRunAtTheEndAndNotOnePerSong() {
        var started = 0
        val once = FollowUpOnce { started++ }
        once.flush()
        assertEquals("nothing wanted, nothing started", 0, started)
        repeat(1_000) { once.wanted() }
        assertEquals(0, started)
        once.flush()
        once.flush()
        assertEquals(1, started)
        once.wanted()
        once.flush()
        assertEquals(2, started)
    }

    @Test
    fun aRunAtWorkIsToldToTheUndoAndEndsWhenItEnds() {
        val f = Fleet(2)
        assertFalse(f.store().unfinished())
        f.begin()
        assertTrue(f.store().unfinished())
        f.run()
        assertFalse(f.store().unfinished())
    }

    // ----- a run that cannot be read, a record that cannot be kept ---------------------------

    private fun Fleet.planFile() = File(root, "accept-all/plan")

    private fun Fleet.corrupt(change: (String) -> String) {
        planFile().writeText(change(planFile().readText()))
    }

    private fun Fleet.endsAsUnreadableAndALaterRunMayStartAtOnce() {
        assertEquals(Ran.Ended(AcceptAllEnd.UNREADABLE), run())
        assertFalse(store().unfinished())
        assertEquals(AcceptAllEnd.UNREADABLE, store().state()?.end)
        seed(0)
        assertTrue(starter().start(plan()) is Started.Run)
    }

    @Test
    fun aPlanOfAnotherVersionEndsTheRunAsUnreadable() {
        val f = Fleet(3)
        f.begin()
        f.corrupt { it.replaceFirst("v1", "v9") }
        f.endsAsUnreadableAndALaterRunMayStartAtOnce()
    }

    @Test
    fun aBadNumberInTheHeaderOrALineEndsTheRunAsUnreadable() {
        val a = Fleet(3)
        a.begin()
        a.corrupt { it.replaceFirst(Regex("^v1\t\\d+"), "v1\tx") }
        a.endsAsUnreadableAndALaterRunMayStartAtOnce()
        val b = Fleet(3)
        b.begin()
        b.corrupt { it.replace(Regex("\t(\\d+)\t(\\d+)\t(\\d+)\t"), "\t$1\tzz\t$3\t") }
        b.endsAsUnreadableAndALaterRunMayStartAtOnce()
    }

    @Test
    fun anUnknownItemOrACutLineEndsTheRunAsUnreadable() {
        val a = Fleet(3)
        a.begin()
        a.corrupt { it.replace("ALBUM=", "NO_SUCH_ITEM=") }
        a.endsAsUnreadableAndALaterRunMayStartAtOnce()
        val b = Fleet(3)
        b.begin()
        b.corrupt { it.lines().first() + "\ncontent://media/external/audio/media/1\t5\n" }
        b.endsAsUnreadableAndALaterRunMayStartAtOnce()
    }

    @Test
    fun aPlanThatIsGoneIsNoRunAndANewOneMayStart() {
        val f = Fleet(3)
        f.begin()
        f.planFile().delete()
        assertFalse(f.store().unfinished())
        assertEquals(Ran.NoRun, f.run())
        assertTrue(f.starter().start(f.plan()) is Started.Run)
    }

    @Test
    fun whatWasWrittenBeforeTheRunBecameUnreadableCanBeTakenBack() {
        val f = Fleet(6)
        f.begin()
        var clock = 0L
        f.onSongOf = { clock++ }
        assertEquals(Ran.MoreToDo, f.run(f.runner(budget = { WorkBudget({ clock }, 3L) })))
        assertEquals(3, f.steps().all().size)
        f.corrupt { it.replaceFirst("v1", "v9") }
        assertEquals(Ran.Ended(AcceptAllEnd.UNREADABLE), f.run())
        f.takeBackLastRun()
        assertEquals(0, f.steps().all().size)
        for (i in 0 until 3) assertArrayEquals(f.before.getValue(f.uri(i)), f.bytes(i))
    }

    @Test
    fun theStarterEndsAnUnreadableRunItselfWhenNoWorkOfItIsQueuedAndBeginsTheNewOne() {
        val f = Fleet(3)
        f.begin()
        f.corrupt { it.replaceFirst("v1", "v9") }
        assertFalse(f.store().readable())
        val starter =
            AcceptAllStarter(
                f.store(),
                f.steps(),
                { f.enqueued.incrementAndGet() },
                workQueued = { false },
            )
        assertTrue(starter.start(f.plan()) is Started.Run)
        assertTrue(f.store().readable())
    }

    @Test
    fun theStarterTakesTheGrantsOfAllSongsOfThePlanAtTheTapBeforeTheWorkIsEnqueued() {
        val f = Fleet(3)
        val events = mutableListOf<String>()
        val starter =
            AcceptAllStarter(
                f.store(),
                f.steps(),
                { events += "enqueue" },
                takeGrants = {
                    events +=
                        "take:${it.size}:${it.toSet() == f.plan().songs.map { s -> s.uri }.toSet()}"
                },
            )
        assertTrue(starter.start(f.plan()) is Started.Run)
        assertEquals(listOf("take:3:true", "enqueue"), events)
        // A second tap while the run is at work takes nothing and enqueues nothing new.
        events.clear()
        assertEquals(Started.AlreadyRunning, starter.start(f.plan()))
        assertEquals(emptyList<String>(), events.filter { it.startsWith("take") })
    }

    @Test
    fun aTakerThatThrowsDoesNotStopTheRunItsSongsAreRefusedAndTheirSuggestionsWait() {
        val f = Fleet(2)
        val starter =
            AcceptAllStarter(
                f.store(),
                f.steps(),
                { f.enqueued.incrementAndGet() },
                takeGrants = { error("the system said no") },
            )
        assertTrue(starter.start(f.plan()) is Started.Run)
        assertEquals(1, f.enqueued.get())
    }

    @Test
    fun theStarterTakesNothingWhenThePlanHasNoSong() {
        val f = Fleet(2)
        var taken = 0
        val starter = AcceptAllStarter(f.store(), f.steps(), {}, takeGrants = { taken++ })
        assertEquals(Started.NothingToWrite, starter.start(AcceptAllPlan(emptyList(), 0)))
        assertEquals(0, taken)
    }

    @Test
    fun theStarterLeavesAnUnreadableRunToItsWorkWhenThatIsQueued() {
        val f = Fleet(3)
        f.begin()
        f.corrupt { it.replaceFirst("v1", "v9") }
        val starter =
            AcceptAllStarter(
                f.store(),
                f.steps(),
                { f.enqueued.incrementAndGet() },
                workQueued = { true },
            )
        assertEquals(Started.AlreadyRunning, starter.start(f.plan()))
        // Nothing was ended or begun by the tap: the queued work ends the run itself.
        assertTrue(f.store().unfinished())
        assertFalse(f.store().readable())
        assertEquals(Ran.Ended(AcceptAllEnd.UNREADABLE), f.run())
        assertFalse(f.store().unfinished())
    }

    /** A store whose log cannot be read (a failing disk), whatever the log holds. */
    private class UnreadableLog(folder: File) : AcceptAllStore(folder) {
        var failing = false

        override fun readFile(file: File): String {
            if (failing && file.name == "log") throw java.io.IOException("I/O error")
            return super.readFile(file)
        }
    }

    @Test
    fun aLogThatCannotBeReadIsNoExceptionOutOfTheQuestionsAndTheRunEndsAsUnreadable() {
        val f = Fleet(6)
        f.begin()
        var clock = 0L
        f.onSongOf = { clock++ }
        assertEquals(Ran.MoreToDo, f.run(f.runner(budget = { WorkBudget({ clock }, 2L) })))
        val store = UnreadableLog(File(f.root, "accept-all"))
        store.failing = true
        // Whether the run is over is not known: it is not taken for over, and nothing throws.
        assertTrue(store.unfinished())
        assertNull(store.state())
        assertFalse(store.readable())
        try {
            store.load()
            error("a log that cannot be read is an unreadable run")
        } catch (_: UnreadableRun) {
            // told as the run's own kind of error
        }
        // The start of the app (resume) asks the same questions and must not crash.
        assertEquals(Ran.Ended(AcceptAllEnd.UNREADABLE), f.run(f.runner(store = store)))
        // The end could be written but not read back: the record goes, the run is over.
        assertFalse(store.unfinished())
        f.seed(0)
        assertTrue(
            AcceptAllStarter(
                    store,
                    f.steps(),
                    { f.enqueued.incrementAndGet() },
                    workQueued = { false },
                )
                .start(f.plan()) is Started.Run,
        )
    }

    @Test
    fun anErrorOfTheDatabaseForOneSongIsToldForThatSongAndTheRunGoesOn() {
        val f = Fleet(6)
        f.begin()
        f.onSongOf = {
            if (it == f.uri(2)) throw android.database.sqlite.SQLiteException("disk I/O")
        }
        val progress = AcceptAllProgress()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run(f.runner(progress = progress)))
        assertEquals(5, progress.now.value!!.written)
        assertEquals(mapOf(SongEnd.FAILED to 1), progress.now.value!!.notWritten)
        assertEquals(all, f.waiting(2))
    }

    @Test
    fun aCancellationOfTheRunIsNotTakenForAnErrorOfTheSong() {
        val f = Fleet(4)
        f.begin()
        f.onSongOf = {
            if (it == f.uri(1)) throw kotlin.coroutines.cancellation.CancellationException("stop")
        }
        try {
            f.run()
            error("the cancellation should pass")
        } catch (_: kotlin.coroutines.cancellation.CancellationException) {
            // passes
        }
        assertTrue(f.store().unfinished())
        assertEquals(1, checkNotNull(f.store().state()).done)
    }

    /** A store whose disk is full at the places it is told. */
    private class FullDisk(
        folder: File,
        val record: Boolean = false,
        val end: Boolean = false,
        val delete: Boolean = false,
        val begin: Boolean = false,
    ) : AcceptAllStore(folder) {
        override fun record(uri: Uri, end: SongEnd) {
            if (record) throw java.io.IOException("No space left on device")
            super.record(uri, end)
        }

        override fun end(reason: AcceptAllEnd) {
            if (end) throw java.io.IOException("No space left on device")
            super.end(reason)
        }

        override fun deleteFiles() {
            if (delete) throw java.io.IOException("cannot delete")
            super.deleteFiles()
        }

        override fun begin(plan: AcceptAllPlan, run: Long, startedAt: Long): Boolean {
            if (begin) throw java.io.IOException("No space left on device")
            return super.begin(plan, run, startedAt)
        }
    }

    @Test
    fun aFullDiskAtTheRecordEndsTheRunAfterThreeStartsWithoutProgress() {
        val f = Fleet(5)
        f.begin()
        val full = FullDisk(File(f.root, "accept-all"), record = true)
        repeat(3) { assertEquals(Ran.Failed, f.run(f.runner(store = full))) }
        assertTrue(f.store().unfinished())
        assertEquals(Ran.Ended(AcceptAllEnd.INTERRUPTED), f.run(f.runner(store = full)))
        assertFalse(f.store().unfinished())
        // What was written stays and can be taken back.
        assertTrue(f.steps().all().isNotEmpty())
        f.takeBackLastRun()
        assertEquals(0, f.steps().all().size)
        for (i in 0 until 5) assertArrayEquals(f.before.getValue(f.uri(i)), f.bytes(i))
        assertTrue(f.starter().start(f.plan()) is Started.Run)
    }

    @Test
    fun aFullDiskAtTheEndDeletesTheFilesAndIfThatFailsToo_TheRunCountsAsOver() {
        val a = Fleet(4)
        a.begin()
        val noEnd = FullDisk(File(a.root, "accept-all"), end = true)
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), a.run(a.runner(store = noEnd)))
        assertFalse(a.store().unfinished())
        assertFalse(File(a.root, "accept-all/plan").exists())
        assertEquals(4, a.steps().all().size)
        val b = Fleet(4)
        b.begin()
        val stuck = FullDisk(File(b.root, "accept-all"), end = true, delete = true)
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), b.run(b.runner(store = stuck)))
        assertFalse(b.store().unfinished())
        assertFalse(stuck.unfinished())
        assertEquals(AcceptAllEnd.DONE, b.store().state()?.end)
        assertEquals(Ran.NoRun, b.run())
        // A new run may begin over what could not be deleted.
        b.seed(0)
        assertTrue(b.starter().start(b.plan()) is Started.Run)
        assertTrue(b.store().unfinished())
    }

    @Test
    fun aFullDiskAtTheRecordAndAtTheEndStillEndsTheRunWhenTheFilesCannotGoEither() {
        val f = Fleet(3)
        f.begin()
        val full = FullDisk(File(f.root, "accept-all"), record = true, end = true, delete = true)
        repeat(3) { assertEquals(Ran.Failed, f.run(f.runner(store = full))) }
        assertEquals(Ran.Ended(AcceptAllEnd.INTERRUPTED), f.run(f.runner(store = full)))
        assertFalse(full.unfinished())
        assertFalse(f.store().unfinished())
    }

    @Test
    fun aFullDiskAtTheBeginAnswersWithAResultAndLeavesNoRun() {
        val f = Fleet(3)
        val full = FullDisk(File(f.root, "accept-all"), begin = true)
        val started =
            AcceptAllStarter(full, f.steps(), { f.enqueued.incrementAndGet() }).start(f.plan())
        assertEquals(Started.Failed, started)
        assertEquals(0, f.enqueued.get())
        assertFalse(f.store().unfinished())
        assertTrue(f.starter().start(f.plan()) is Started.Run)
    }

    @Test
    fun threeStartsThatDieAtTheSameSongWithoutProgressEndTheRun() {
        val f = Fleet(4)
        f.begin()
        f.phone.onOpenWrite = { if (it == f.uri(0)) throw Death() }
        repeat(3) {
            try {
                f.run()
                error("the process should have died")
            } catch (_: Death) {
                f.active = ActiveWrites()
            }
        }
        assertEquals(Ran.Ended(AcceptAllEnd.INTERRUPTED), f.run())
        assertFalse(f.store().unfinished())
    }

    @Test
    fun startsThatEachWriteAnotherSongNeverCountAsFruitless() {
        val f = Fleet(8)
        f.begin()
        var dying = 1
        f.phone.onOpenWrite = {
            if (it == f.uri(dying)) {
                dying++
                throw Death()
            }
        }
        var deaths = 0
        while (true) {
            try {
                assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
                break
            } catch (_: Death) {
                deaths++
                f.active = ActiveWrites()
            }
        }
        assertTrue(deaths >= 5)
        assertEquals(8, f.steps().all().size)
    }

    @Test
    fun anUnfinishedRunWithoutQueuedWorkIsResumedByTheNextTapAndNotAnsweredAlreadyRunningForEver() {
        val f = Fleet(3)
        val plan = f.plan()
        val queued = booleanArrayOf(true)
        fun starter() =
            AcceptAllStarter(
                f.store(),
                f.steps(),
                { f.enqueued.incrementAndGet() },
                workQueued = { queued[0] },
            )
        assertTrue(starter().start(plan) is Started.Run)
        assertEquals(1, f.enqueued.get())
        assertEquals(Started.AlreadyRunning, starter().start(plan))
        assertEquals(1, f.enqueued.get())
        queued[0] = false
        assertEquals(Started.AlreadyRunning, starter().start(plan))
        assertEquals(2, f.enqueued.get())
    }

    // ----- songs that are refused, songs that are too big -------------------------------------

    @Test
    fun manyRefusedSongsInARowDoNotStopTheRunWhileThePermissionIsThere() {
        val f = Fleet(9)
        f.begin()
        f.phone.granted = { it !in (0..4).map(f::uri) }
        val progress = AcceptAllProgress()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run(f.runner(progress = progress)))
        assertEquals(4, progress.now.value!!.written)
        assertEquals(mapOf(SongEnd.REFUSED to 5), progress.now.value!!.notWritten)
        assertTrue((0..4).all { f.waiting(it) == all })
        // The next run starts with the five that were refused, not with the whole plan.
        assertEquals(5, f.plan().numbers.toWrite)
    }

    @Test
    fun thePermissionWithdrawnInTheMiddleEndsTheRunAtTheNextRefusal() {
        val f = Fleet(8)
        f.begin()
        var permitted = true
        f.phone.granted = {
            if (it == f.uri(3)) permitted = false
            it != f.uri(3)
        }
        val progress = AcceptAllProgress()
        assertEquals(
            Ran.Ended(AcceptAllEnd.NO_WRITE_ACCESS),
            f.run(f.runner(progress = progress, permitted = { permitted })),
        )
        assertEquals(3, progress.now.value!!.written)
        assertEquals(mapOf(SongEnd.REFUSED to 1), progress.now.value!!.notWritten)
        assertEquals(4, progress.now.value!!.notReached)
    }

    @Test
    fun songsThatLackRoomOnlyBecauseOfTheirOwnSizeDoNotStopTheOthers() {
        val f = Fleet(10)
        f.begin()
        val poor = (0..4).map(f::uri).toSet()
        f.onSongOf = { f.copyRoom = if (it in poor) 0 else Long.MAX_VALUE }
        val progress = AcceptAllProgress()
        val size = f.stampOf(0).size
        assertEquals(
            Ran.Ended(AcceptAllEnd.DONE),
            f.run(
                f.runner(
                    progress = progress,
                    spaceLeft = { SafetyCopies.RESERVE_BYTES + 10 * size },
                ),
            ),
        )
        assertEquals(5, progress.now.value!!.written)
        assertEquals(mapOf(SongEnd.NO_ROOM to 5), progress.now.value!!.notWritten)
    }

    @Test
    fun noRoomInARowStopsTheRunWhenTheVolumeCouldNotTakeTheSmallestSongLeft() {
        val size = Fleet(1).stampOf(0).size
        val a = Fleet(10)
        a.begin()
        a.copyRoom = 0
        assertEquals(
            Ran.Ended(AcceptAllEnd.NO_ROOM),
            a.run(a.runner(spaceLeft = { SafetyCopies.RESERVE_BYTES + 2 * size - 1 })),
        )
        val b = Fleet(10)
        b.begin()
        b.copyRoom = 0
        val progress = AcceptAllProgress()
        assertEquals(
            Ran.Ended(AcceptAllEnd.DONE),
            b.run(
                b.runner(
                    progress = progress,
                    spaceLeft = { SafetyCopies.RESERVE_BYTES + 2 * size },
                ),
            ),
        )
        assertEquals(mapOf(SongEnd.NO_ROOM to 10), progress.now.value!!.notWritten)
    }

    // ----- the automatic mode writes what waits (app-shell-76)
    // ------------------------------------

    @Test
    fun aCoverRowTheSwitchesDoNotWantIsNeitherPlannedNorSweptAndStaysWaiting() {
        // Review fix F6: song 0 waits with every item, its cover among them; song 1 waits with a
        // cover row only. With the cover's switch off the plan holds song 0 without its cover, no
        // song 1 and no "only differs", and the sweep writes the same and leaves the cover waiting.
        val f = Fleet(2)
        val cover =
            f.suggestions.of(f.uri(0), f.stampOf(0)).first { it.item == SuggestionItem.COVER }
        val off =
            if (cover.kind == SuggestionKind.MENDS) {
                ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches(fill = true, improve = false)
            } else {
                ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches(fill = false, improve = true)
            }
        val only =
            f.suggestions.of(f.uri(1), f.stampOf(1)).first { it.item == SuggestionItem.COVER }
        f.suggestions.removeAll(f.uri(1), f.stampOf(1))
        f.suggestions.put(only, picture)

        assertEquals(
            "both are in the plan while the switches want the cover",
            2,
            f.plan().songs.size,
        )
        f.switches = off
        val plan = f.plan()
        assertEquals(listOf(f.uri(0)), plan.songs.map { it.uri })
        assertFalse(SuggestionItem.COVER in plan.songs.single().items)
        assertEquals(0, plan.onlyDiffers)

        f.steps().nextRun()
        assertEquals(SweepResult(1, 0), f.sweep())
        assertEquals("the row stays", setOf(SuggestionItem.COVER), f.waiting(0))
        assertEquals(setOf(SuggestionItem.COVER), f.waiting(1))
        f.nothingLeftBehind("sweep")
    }

    @Test
    fun aSuggestionThatCameBetweenTheCountAndTheSwitchIsWrittenByTheNextJobRun() {
        val f = Fleet(3)
        f.suggestions.removeAll(f.uri(2), f.stampOf(2))
        val plan = f.plan()
        assertEquals(2, plan.songs.size)
        f.begin(plan)
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        // Song 2 found its suggestions after the owner was asked: the run does not take them.
        f.seed(2)
        assertEquals(all, f.waiting(2))
        f.steps().nextRun()
        assertEquals(SweepResult(1, 0), f.sweep())
        assertEquals(all, f.held(2))
        assertEquals(emptySet<SuggestionItem>(), f.waiting(2))
        assertEquals(1, f.steps().all().count { it.uri == f.uri(2) })
        f.nothingLeftBehind("sweep")
    }

    @Test
    fun aCancelledRunFollowedByAJobRunWritesTheSongsTheRunDidNotReach() {
        val f = Fleet(6)
        f.begin()
        val store = f.store()
        f.phone.onOpenWrite = { if (it == f.uri(2)) store.requestCancel() }
        assertEquals(Ran.Ended(AcceptAllEnd.CANCELLED), f.run(f.runner(store)))
        f.phone.onOpenWrite = {}
        for (i in 3..5) assertArrayEquals(f.before.getValue(f.uri(i)), f.bytes(i))
        f.steps().nextRun()
        assertEquals(SweepResult(3, 0), f.sweep())
        for (i in 0..5) assertEquals("song $i", all, f.held(i))
        assertEquals(6, f.steps().all().size)
    }

    @Test
    fun aSongARunCouldNotWriteKeepsItsSuggestionsAndTheJobRunWritesThemLater() {
        val f = Fleet(3)
        f.phone.granted = { it != f.uri(1) }
        f.begin()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        assertEquals(all, f.waiting(1))
        f.phone.granted = { true }
        f.steps().nextRun()
        assertEquals(SweepResult(1, 0), f.sweep())
        assertEquals(all, f.held(1))
    }

    @Test
    fun aDifferenceStaysWaitingAndIsNeverWrittenWhateverItsTick() {
        val f = Fleet(2)
        f.differs(0, SuggestionItem.ALBUM, ticked = true)
        f.steps().nextRun()
        assertEquals(SweepResult(2, 0), f.sweep())
        assertEquals(setOf(SuggestionItem.ALBUM), f.waiting(0))
        assertFalse(SuggestionItem.ALBUM in f.held(0))
        assertTrue(f.held(0).containsAll(all - SuggestionItem.ALBUM))
        assertEquals(all, f.held(1))
        // A song with nothing but a difference is not touched at all.
        val g = Fleet(1)
        for (item in all - SuggestionItem.ALBUM) {
            g.suggestions.remove(g.uri(0), g.stampOf(0), item)
        }
        g.differs(0, SuggestionItem.ALBUM)
        g.steps().nextRun()
        assertEquals(SweepResult(0, 0), g.sweep())
        assertArrayEquals(g.before.getValue(g.uri(0)), g.bytes(0))
    }

    @Test
    fun aGenreThatDiffersStaysWaitingAndIsNeverWrittenWhateverItsTick() {
        val f = Fleet(2)
        f.differs(0, SuggestionItem.GENRE, ticked = true)
        f.steps().nextRun()
        assertEquals(SweepResult(2, 0), f.sweep())
        assertEquals(setOf(SuggestionItem.GENRE), f.waiting(0))
        assertFalse(SuggestionItem.GENRE in f.held(0))
        assertTrue(f.held(0).containsAll(all - SuggestionItem.GENRE))
        // A song with nothing but the genre that differs is not touched at all.
        val g = Fleet(1)
        for (item in all - SuggestionItem.GENRE) {
            g.suggestions.remove(g.uri(0), g.stampOf(0), item)
        }
        g.differs(0, SuggestionItem.GENRE)
        assertEquals(AcceptAllNumbers(toWrite = 0, onlyDiffers = 1), g.plan().numbers)
        g.steps().nextRun()
        assertEquals(SweepResult(0, 0), g.sweep())
        assertArrayEquals(g.before.getValue(g.uri(0)), g.bytes(0))
    }

    @Test
    fun aNoStaysAndItsItemIsNotWritten() {
        val f = Fleet(2)
        val row = f.suggestions.of(f.uri(0), f.stampOf(0)).first { it.item == SuggestionItem.BPM }
        f.declined.decline(f.uri(0), SuggestionItem.BPM, row.after, "100")
        f.suggestions.remove(f.uri(0), f.stampOf(0), SuggestionItem.BPM)
        f.steps().nextRun()
        assertEquals(SweepResult(2, 0), f.sweep())
        assertFalse(SuggestionItem.BPM in f.held(0))
        assertTrue(f.held(0).containsAll(all - SuggestionItem.BPM))
        assertEquals(setOf(SuggestionItem.BPM), f.noes(0))
    }

    @Test
    fun aSongTheOwnerTookBackIsLeftAloneAndKeepsItsSuggestions() {
        val f = Fleet(2)
        f.begin()
        assertEquals(Ran.Ended(AcceptAllEnd.DONE), f.run())
        assertEquals(2, f.takeBackLastRun().takenBack)
        for (i in 0..1) {
            f.reindex(i)
            f.seed(i)
        }
        // The suggestions wait at the stamp the file has now, in the index: the plan counts them.
        assertEquals(2, f.plan().songs.size)
        val bytes = f.bytes(0)
        f.steps().nextRun()
        assertEquals(SweepResult(0, 0), f.sweep())
        assertArrayEquals(bytes, f.bytes(0))
        assertEquals(all, f.waiting(0))
        assertEquals(all, f.waiting(1))
    }

    @Test
    fun theManualModeWritesNothingAtAll() {
        val f = Fleet(3)
        f.mode = WriteMode.MANUAL
        var asked = 0
        f.onSongOf = { asked++ }
        f.steps().nextRun()
        assertEquals(SweepResult(0, 0), f.sweep())
        assertEquals(0, asked)
        assertEquals(0, f.phone.writeOpens.size)
        for (i in 0..2) assertEquals(all, f.waiting(i))
    }

    @Test
    fun aSwitchBackToManualBeforeTheWriteStopsTheSweepAtThatSong() {
        val f = Fleet(3)
        // The owner switches while the sweep is at song 1: the check at the write itself sees it.
        f.onSongOf = { if (it == f.uri(1)) f.mode = WriteMode.MANUAL }
        f.steps().nextRun()
        assertEquals(1, f.sweep().written)
        assertEquals(all, f.held(0))
        for (i in 1..2) {
            assertArrayEquals(f.before.getValue(f.uri(i)), f.bytes(i))
            assertEquals(all, f.waiting(i))
        }
    }

    @Test
    fun theWriteItselfAsksTheModeAndWritesNothingWhenItSaysNo() {
        val f = Fleet(1)
        val rows = f.suggestions.of(f.uri(0), f.stampOf(0))
        val saw = f.accepting().sawOf(rows)
        val result = runBlocking {
            f.accepting().accept(f.songs[0], f.stampOf(0), saw, allowed = { false })
        }
        assertEquals(Accepted.Busy, result)
        assertEquals(0, f.phone.writeOpens.size)
        assertEquals(all, f.waiting(0))
        assertEquals(0, f.steps().all().size)
    }

    @Test
    fun aSweepNeverRunsBesideAnUnfinishedRunOfAcceptAll() {
        val f = Fleet(3)
        f.begin()
        assertTrue(f.store().unfinished())
        f.steps().nextRun()
        assertEquals(SweepResult(0, 0), f.sweep())
        assertEquals(0, f.phone.writeOpens.size)
        // And the other way: a run that begins while the sweep is at a song stops it there.
        val g = Fleet(3)
        g.onSongOf = { if (it == g.uri(1)) g.begin() }
        g.steps().nextRun()
        assertEquals(1, g.sweep().written)
        assertArrayEquals(g.before.getValue(g.uri(1)), g.bytes(1))
    }

    @Test
    fun withoutWriteAccessInPlaceTheSweepTriesNothing() {
        val f = Fleet(2)
        f.sweepPermitted = false
        var asked = 0
        f.onSongOf = { asked++ }
        f.steps().nextRun()
        assertEquals(SweepResult(0, 0), f.sweep())
        assertEquals(0, asked)
    }

    @Test
    fun theSweepSendsNoRequestWithoutManageMediaKeepsItsSuggestionsAndWritesAfterAPass() {
        // R4 (SPEC-write-grants): the sweep's library has the default taker. Its own check of the
        // permission says yes here (the permission went between that check and the write), so the
        // taker's gate is the only thing between the sweep and the system's dialog.
        val f = Fleet(1)
        f.defaultTaker = true
        f.phone.needsGrant = true
        f.phone.manage = false
        val waiting =
            SongsWaitingForTheApp(
                f.queue,
                f.memory,
                SafetyRows(f.db),
                f.phone::hasWriteGrant,
                { WriteMode.AUTOMATIC },
                sweepable = {
                    f.suggestions
                        .waitingKinds()
                        .filter { it.kind != SuggestionKind.DIFFERS }
                        .map { it.uri }
                        .distinct()
                },
            )
        AppOpen.started()
        try {
            f.steps().nextRun()
            assertEquals(SweepResult(0, 1), f.sweep())
            assertEquals(emptyList<List<Uri>>(), f.phone.requests)
            assertEquals(0, f.phone.writeOpens.size)
            assertArrayEquals(f.before.getValue(f.uri(0)), f.bytes(0))
            assertEquals(all, f.waiting(0))
            assertEquals(setOf(f.uri(0)), waiting.uris())

            // The owner gives the permission back, the app is open, a pass takes the grant.
            f.phone.manage = true
            val pass =
                GrantPass(
                    songs = { listOf(f.uri(0)) },
                    taker = appGrantTaker(f.phone),
                    queue = f.queue,
                    mayAsk = { f.phone.manage },
                    startRun = {},
                )
            runBlocking { pass.run() }
            assertEquals(listOf(listOf(f.uri(0))), f.phone.requests)
            assertEquals(emptySet<Uri>(), waiting.uris())

            f.steps().nextRun()
            assertEquals(SweepResult(1, 0), f.sweep())
            assertEquals(all, f.held(0))
            assertEquals(emptySet<Uri>(), waiting.uris())
        } finally {
            AppOpen.stopped()
        }
    }

    @Test
    fun aSongThatFailsKeepsItsSuggestionsDoesNotStopTheRunAndIsTriedOncePerRun() {
        val f = Fleet(3)
        f.libraryOf = { Throwing(it, f.uri(1)) }
        val tried = mutableListOf<Uri>()
        f.onSongOf = { tried += it }
        f.steps().nextRun()
        assertEquals(SweepResult(2, 1), f.sweep())
        assertEquals(1, tried.count { it == f.uri(1) })
        assertEquals(all, f.waiting(1))
        assertEquals(all, f.held(0))
        assertEquals(all, f.held(2))
        // The next run writes it once the fault is gone.
        f.libraryOf = { it }
        f.steps().nextRun()
        assertEquals(SweepResult(1, 0), f.sweep())
        assertEquals(all, f.held(1))
    }

    @Test
    fun aSongHeldByAnotherWriteIsKeptAndNotWaitedFor() {
        val f = Fleet(3)
        assertTrue(f.active.claimWrite(f.uri(1)))
        f.steps().nextRun()
        assertEquals(SweepResult(2, 1), f.sweep())
        assertEquals(all, f.waiting(1))
        f.active.releaseWrite(f.uri(1))
        f.steps().nextRun()
        assertEquals(SweepResult(1, 0), f.sweep())
    }

    @Test
    fun theSweepBelongsToTheJobsRunAndTheTakeBackOfTheLastRunTakesItBack() {
        val f = Fleet(3)
        f.steps().nextRun()
        val run = f.steps().counter("run")
        assertEquals(SweepResult(3, 0), f.sweep())
        assertEquals(setOf(run), f.steps().all().map { it.run }.toSet())
        assertEquals(3, f.takeBackLastRun().takenBack)
        for (i in 0..2) assertArrayEquals(f.before.getValue(f.uri(i)), f.bytes(i))
    }

    @Test
    fun twoRunsOneAfterTheOtherWriteEverySongOnce() {
        val f = Fleet(4)
        f.steps().nextRun()
        assertEquals(SweepResult(4, 0), f.sweep())
        val opens = f.phone.writeOpens.size
        f.steps().nextRun()
        assertEquals(SweepResult(0, 0), f.sweep())
        assertEquals(opens, f.phone.writeOpens.size)
        assertEquals(4, f.steps().all().size)
        for (i in 0..3) assertEquals(all, f.held(i))
    }

    @Test
    fun theSweepsOwnWriteStartsNothingAndNeedsNoRunOfItsOwn() {
        val f = Fleet(3)
        f.steps().nextRun()
        f.sweep()
        // No run of "Accept all" was asked for, nothing waits that would call for another run, and
        // the only follow-up is the one an accepted new name asks for (as for every accept).
        assertEquals(0, f.enqueued.get())
        assertEquals(0, f.plan().songs.size)
        assertEquals(0, f.plan().onlyDiffers)
    }

    @Test
    fun theBudgetEndsTheSweepBetweenTwoSongsAndTheNextRunGoesOn() {
        val f = Fleet(5)
        var left = 2
        f.steps().nextRun()
        assertEquals(SweepResult(2, 0), f.sweep { left-- > 0 })
        f.steps().nextRun()
        assertEquals(SweepResult(3, 0), f.sweep())
        for (i in 0..4) assertEquals(all, f.held(i))
    }

    @Test
    fun aProcessKilledDuringTheWriteLeavesTheSongAsItWasAndTheNextRunWritesIt() {
        val f = Fleet(3)
        var died = false
        f.phone.onOpenWrite = {
            if (it == f.uri(1) && !died) {
                died = true
                throw Death()
            }
        }
        f.steps().nextRun()
        try {
            f.sweep()
            error("the process should have died")
        } catch (_: Death) {
            // killed at the opening of song 1: song 0 is written, the rest wait
        }
        f.active = ActiveWrites()
        f.phone.onOpenWrite = {}
        assertArrayEquals(f.before.getValue(f.uri(1)), f.bytes(1))
        f.steps().nextRun()
        assertEquals(SweepResult(2, 0), f.sweep())
        for (i in 0..2) assertEquals(all, f.held(i))
        assertEquals(3, f.steps().all().size)
    }
}
