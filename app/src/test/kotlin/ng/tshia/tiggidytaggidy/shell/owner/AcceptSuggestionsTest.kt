package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.instrumentalLrc
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.core.readCover
import ng.tshia.tiggidytaggidy.core.readSongDetails
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.CoverNotes
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.GrantTaker
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.LrcChange
import ng.tshia.tiggidytaggidy.library.LrcFile
import ng.tshia.tiggidytaggidy.library.LrcPlacement
import ng.tshia.tiggidytaggidy.library.LrcResult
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
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.library.UndoParts
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.UndoStore
import ng.tshia.tiggidytaggidy.library.UndoTaker
import ng.tshia.tiggidytaggidy.library.WriteGuard
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.inspectWithCore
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
import ng.tshia.tiggidytaggidy.pipeline.ownersItemsEnd
import ng.tshia.tiggidytaggidy.pipeline.settledFollow
import ng.tshia.tiggidytaggidy.pipeline.undoFollow
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * "Accept" for one song (SPEC-suggestions 8, 11 to 13; library-30): the ticked suggestions are put
 * together into one write that goes the way of every write of the owner (copy, check, one undo
 * step, memories, .lrc, index), over real files of every format through the real core.
 */
@RunWith(RobolectricTestRunner::class)
class AcceptSuggestionsTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val worlds = mutableListOf<World>()

    @After
    fun tearDown() {
        worlds.forEach { it.close() }
        settingsStore(context).writeMode = WriteMode.DEFAULT
    }

    private class Format(val name: String, val bytes: () -> ByteArray)

    private val formats =
        listOf(
            Format("mp3") { silentMp3Bytes() },
            Format("flac") { minimalFlacBytes() },
            Format("m4a") { minimalM4aBytes() },
            Format("ogg") { minimalOggVorbisBytes() },
            Format("opus") { minimalOpusBytes() },
        )

    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_550u, "two"))
    private val picture =
        byteArrayOf(-119, 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10) +
            byteArrayOf(0, 0, 0, 13) +
            "IHDR".toByteArray() +
            byteArrayOf(0, 0, 2, 188.toByte(), 0, 0, 2, 188.toByte(), 8, 2, 0, 0, 0, 0)
    private val other = Uri.parse("content://media/external/audio/media/2")

    private fun sha256(bytes: ByteArray) =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(it)
        }

    /** The media index and the descriptors of the phone, with the .lrc of the song in memory. */
    private class Phone(val song: File) : MediaFiles {
        var generation = 1L
        private var opens = 0L
        var granted = true
        val requests = mutableListOf<List<Uri>>()
        val writeOpens = mutableListOf<Uri>()
        var lrcText: String? = null

        /** The .lrc is someone else's: the app may not touch it. */
        var lrcForeign = false
        var lrcCreates = 0

        /** The media index is late: it shows this stamp whatever the file has. */
        var frozen: FileStamp? = null

        /** Called when the song is opened for writing (a latch, a cancel). */
        var onOpenWrite: () -> Unit = {}

        override fun stamp(uri: Uri): FileStamp? =
            song.takeIf { it.exists() }?.let { frozen ?: FileStamp(it.length(), 1, generation) }

        override fun canSee() = true

        override fun openRead(uri: Uri): ParcelFileDescriptor =
            ParcelFileDescriptor.open(song, ParcelFileDescriptor.MODE_READ_ONLY)

        /** What the system has given after a request: the owner's tap grants it at once. */
        private val given = mutableSetOf<Uri>()

        override fun requestWriteAccess(uris: List<Uri>) {
            requests += uris
            given += uris
        }

        /** The pass at the app's start took the grant (SPEC-write-grants, second slice). */
        fun grantAtThePass(uri: Uri) {
            given += uri
        }

        override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = uris.filter { it in given }.toSet()

        override fun openWrite(uri: Uri): ParcelFileDescriptor? {
            if (!granted) return null
            if (!song.exists()) throw java.io.FileNotFoundException("gone")
            writeOpens += uri
            onOpenWrite()
            // The file's time is set to a value of its own, so that any write to it, even of the
            // same bytes (a copy put back), shows in it and a descriptor that wrote nothing does
            // not: the media index learns of a write when its descriptor is closed.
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
                    if (java.nio.file.Files.getLastModifiedTime(path) != marker) generation++
                }
            }
        }

        override fun findLrc(placement: LrcPlacement): LrcFile? = lrcText?.let {
            LrcFile(Uri.parse("content://media/external/file/9"), !lrcForeign)
        }

        override fun createLrc(placement: LrcPlacement, text: String): Uri? {
            lrcCreates++
            lrcText = text
            return Uri.parse("content://media/external/file/9")
        }

        override fun updateLrc(uri: Uri, text: String) {
            lrcText = text
        }

        override fun readLrc(uri: Uri): String? = lrcText

        override fun deleteLrc(uri: Uri) {
            lrcText = null
        }
    }

    private class Told(
        val song: Song,
        val before: FileStamp,
        val after: FileStamp?,
        val found: ExtrasFound.Write?,
    )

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
            written += Told(song, before, after, found)
        }
    }

    private inner class World(val format: Format) {
        val root = folder.newFolder()
        private val dbName = "accept-${System.nanoTime()}.db"
        private val handles = mutableListOf<QueueDatabase>()
        val file = File(root, "song.${format.name}")
        val uri: Uri = Uri.parse("content://media/external/audio/media/1")
        val song = Song(uri, "Music/", file.name, "audio/x", 1, 1)
        val before: ByteArray = format.bytes()
        val phone = Phone(file)
        /** What this process holds; a new start has none of it. */
        var active = ActiveWrites()
        val db = db()
        val suggestions = Suggestions(db, File(root, "suggestions"))
        val declined = Declined(db)
        val memory = PipelineMemory(db)
        val extras = RecordingExtras()
        val newNames = mutableListOf<Pair<Song, FileStamp>>()
        val index = SongIndex(db)
        val keptBefore = mutableListOf<Uri>()
        val remembered = mutableListOf<String>()
        var reindexed = 0
        var checkWanted = false
        var undoRoom = Long.MAX_VALUE
        var copyRoom = Long.MAX_VALUE

        /** From this many reads of the song on, the core "reads back" a wrong title. */
        var liarFrom = Int.MAX_VALUE
        private var inspects = 0

        /** The settling of a pending follow fails (the database, say). */
        var settleFails = false

        init {
            worlds += this
            file.writeBytes(before)
            SongQueue(db).enqueue("v", listOf(song), 1)
            SongQueue(db).markDone(song)
        }

        val stamp0: FileStamp
            get() = checkNotNull(phone.stamp(uri))

        fun db() = QueueDatabase(context, dbName).also { handles += it }

        fun close() {
            handles.forEach { it.close() }
            context.deleteDatabase(dbName)
        }

        fun parts() = UndoParts(File(root, "undo")) { undoRoom }

        fun steps() = UndoSteps(db)

        fun undoStore() = UndoStore(parts(), steps())

        fun guard(): WriteGuard =
            WriteGuard(
                SafetyCopies(File(root, "safety")) { copyRoom },
                SafetyRows(db),
                { d ->
                    inspectWithCore(d).let {
                        if (inspects++ >= liarFrom) it.copy(tags = it.tags.copy(title = "lie"))
                        else it
                    }
                },
                null,
                active,
                undo = undoStore(),
                settled = { r, a ->
                    check(!settleFails) { "the database" }
                    settledFollow(db)(r, a)
                },
                moved = { u, b, a -> Suggestions.moveRows(db, u, b, a) },
            )

        fun library(guard: WriteGuard = guard()): Library =
            MediaLibrary(
                phone,
                SongQueue(db),
                guard,
                settle = {},
                grants = GrantTaker(phone, { true }) {},
            )

        /** The owner's own changes, as the song view's write keeps them. */
        fun owners() =
            OwnersWrite(
                object : CoverArchive {
                    override fun front(groupId: String, releaseId: String) = FrontResult.NoneThere

                    override fun small(groupId: String) = FrontResult.NoneThere
                },
                current = { null },
                keepBefore = { u, _ -> keptBefore += u },
                remember = { _, s, c -> remembered += "cover $c at $s" },
                rememberTempo = { _, s, b -> remembered += "tempo $b at $s" },
                write = { error("Accept writes through the library") },
                follow = memoriesFollow(db),
                prepare = { it },
                newName = { s, a -> newNames += s to a },
                ended = ownersItemsEnd(db),
            )

        fun accepting(
            library: Library = library(),
            busy: (Uri) -> Boolean = { active.hasUri(it) },
            indexed: (Uri) -> IndexedSong? = index::get,
            owners: OwnersWrite? = null,
            held: ((Uri, () -> Unit) -> Boolean)? = null,
        ) =
            AcceptSuggestions(
                library,
                suggestions,
                indexed,
                memory,
                extras,
                { checkWanted },
                { s, a -> newNames += s to a },
                { reindexed++ },
                busy,
                held ?: { u, block -> active.whileIdle(u, block) },
                { SafetyRows(db).following(it).isNotEmpty() },
                memoriesFollow(db),
                owners,
                Dispatchers.IO,
                settle = { u -> guard().settlePending(u, phone) },
            )

        /** "Decline all" on the card [saw] (by default the card as it is at [at]). */
        fun declineAll(at: FileStamp = stamp0, saw: Saw = saw(at = at)): Accepted = runBlocking {
            accepting().declineAll(song, at, saw)
        }

        /**
         * What the card showed: the rows at [at] with the keys they carry, the ticks they have (or
         * [ticked]), and as touched what is not as the row had it by default.
         */
        fun saw(
            ticked: Set<SuggestionItem>? = null,
            touched: Set<SuggestionItem>? = null,
            own: OwnersChoice? = null,
            at: FileStamp = stamp0,
        ): Saw {
            val rows = suggestions.of(uri, at)
            val a = accepting()
            val keys = rows.mapNotNull { r -> a.keyOf(r)?.let { r.item to it } }.toMap()
            val on =
                (ticked ?: rows.filter { it.ticked }.map { it.item }.toSet()).intersect(keys.keys)
            val byDefault = rows.filter { (it.item in on) != (it.kind != SuggestionKind.DIFFERS) }
            return Saw(keys, on, touched ?: byDefault.map { it.item }.toSet(), own)
        }

        fun accept(
            ticked: Set<SuggestionItem>? = null,
            at: FileStamp = stamp0,
            touched: Set<SuggestionItem>? = null,
            own: OwnersChoice? = null,
            saw: Saw = saw(ticked, touched, own, at),
        ): Accepted = runBlocking {
            accepting(owners = if (saw.own != null) owners() else null).accept(song, at, saw)
        }

        /** What the file says in the index, as it says it before anything is written. */
        fun indexRow(codec: Codec = codecOf(format)) =
            TestRows.bare(1)
                .copy(
                    uri = uri,
                    stamp = stamp0,
                    displayName = file.name,
                    title = "Old Title",
                    artist = "Old Artist",
                    album = "Old Album",
                    year = 1990u.toUShort(),
                    trackNumber = 2u,
                    genre = "Old Genre",
                    mood = "Old Mood",
                    bpm = 100u,
                    cover = CoverInfo(300u, 300u, "image/jpeg"),
                    lyrics = LyricsStatus.NONE,
                    file = FileFacts(codec, 128u, 44_100u, null, 2u.toUByte()),
                )

        /** What the job would have kept in the manual mode: one suggestion per item. */
        fun seed(result: SongResult = fullResult(), codec: Codec? = codecOf(format)) {
            codec?.let { index.put(indexRow(it)) }
            SuggestionPlans(suggestions, declined, index::get).store(result)
        }

        fun fullResult(
            names: NewNames? = NewNames("Clean Title", "Clean Artist"),
            basic: BasicTags? =
                BasicTags(null, null, "Album", 1999u.toUShort(), 3u, "Album Artist", 2u),
            sources: Map<SuggestionItem, String> = mapOf(SuggestionItem.LYRICS to "lrclib"),
            notes: CoverNotes? = CoverNotes("rel-old", null, listOf(other)),
        ) =
            SongResult(
                song,
                stamp0,
                {},
                lrc = formatLrc(lines),
                lyrics = lines,
                basic = basic,
                cover = picture,
                bpm = 128u,
                names = names,
                genres = listOf("Hardstyle"),
                moods = listOf("energetic"),
                sources = sources,
                coverNotes = notes,
                trackGain = TrackGain(-650, 988_553u),
            )

        fun details(): SongDetails =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
                readSongDetails(it.fd)
            }

        fun cover(): ByteArray? =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
                readCover(it.fd)
            }

        fun has(item: SuggestionItem): Boolean {
            val d = details()
            return when (item) {
                SuggestionItem.NAME ->
                    d.tags.title == "Clean Title" && d.tags.artist == "Clean Artist"
                SuggestionItem.ALBUM -> d.tags.album == "Album"
                SuggestionItem.YEAR -> d.year == 1999.toUShort()
                SuggestionItem.TRACK -> d.trackNumber == 3u
                SuggestionItem.COVER -> cover()?.contentEquals(picture) == true
                SuggestionItem.LYRICS -> d.tags.lyrics.synced != null
                SuggestionItem.GENRE -> d.genre == "Hardstyle"
                SuggestionItem.MOOD -> d.mood == "energetic"
                SuggestionItem.BPM -> d.bpm == 128u
                SuggestionItem.ALBUM_ARTIST -> d.albumArtist == "Album Artist"
                SuggestionItem.DISC -> d.discNumber == 2u
                SuggestionItem.LOUDNESS -> d.trackGain == -650
            }
        }

        fun held() = SuggestionItem.entries.filter { has(it) }.toSet()

        fun waiting(at: FileStamp = stamp0): Set<SuggestionItem> =
            suggestions.of(uri, at).map { it.item }.toSet()

        fun noes() = SuggestionItem.entries.filter { declined.holds(uri, it, null) }.toSet()

        fun taker() =
            UndoTaker(
                phone,
                steps(),
                parts(),
                SafetyCopies(File(root, "safety")) { copyRoom },
                SafetyRows(db),
                SongQueue(db),
                active,
                settle = {},
                takingBack = memory::rememberTakingBack,
                moved = undoFollow(db),
            )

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

    private val all = SuggestionItem.entries.toSet()

    private fun codecOf(format: Format) =
        when (format.name) {
            "flac" -> Codec.FLAC
            "m4a" -> Codec.AAC
            "ogg" -> Codec.VORBIS
            "opus" -> Codec.OPUS
            "wav" -> Codec.OTHER
            else -> Codec.MP3
        }

    private val wav = Format("wav") { minimalWavBytes() }

    /** What the index row of a world says for an item, as a no keeps it (SPEC-suggestions 9). */
    private val said =
        mapOf(
            SuggestionItem.NAME to Declined.nameSaid("Old Title", "Old Artist"),
            SuggestionItem.ALBUM to "Old Album",
            SuggestionItem.YEAR to "1990",
            SuggestionItem.TRACK to "2",
            SuggestionItem.COVER to "300x300",
            SuggestionItem.LYRICS to "none",
            SuggestionItem.GENRE to "Old Genre",
            SuggestionItem.MOOD to "Old Mood",
            SuggestionItem.BPM to "100",
            SuggestionItem.ALBUM_ARTIST to "",
            SuggestionItem.DISC to "",
            SuggestionItem.LOUDNESS to "",
        )

    // ----- what is written -------------------------------------------------------------------

    @Test
    fun everyKindOfItemInEveryFormatIsWrittenWithOneStepAndTheUndoGivesTheSameBytes() {
        for (format in formats) {
            val w = World(format)
            val label = format.name
            for (item in all) assertFalse("$label starts with $item", w.has(item))
            w.seed()
            assertEquals(all, w.waiting())
            val result = w.accept()
            assertEquals(
                label,
                Accepted.Written(all, emptySet(), emptySet(), LrcResult.CREATED),
                result,
            )
            assertEquals("$label: the file holds it all", all, w.held())
            assertEquals("$label: one write, one step", 1, w.steps().all().size)
            assertEquals("$label: .lrc", formatLrc(lines), w.phone.lrcText)
            assertEquals("$label: nothing waits", emptySet<SuggestionItem>(), w.waiting())
            assertEquals("$label: no noes", emptySet<SuggestionItem>(), w.noes())
            assertEquals("$label: one request", 1, w.phone.requests.size)
            w.nothingLeftBehind(label)
            assertEquals("$label: kept stamp", w.stamp0, SongQueue(w.db).keptStamp(w.uri))
            assertEquals("$label: reindexed", 1, w.reindexed)
            // The undo gives the file back byte for byte, and takes the .lrc back.
            assertEquals(
                label,
                TakeBackResult.TAKEN_BACK,
                runBlocking { w.taker().takeBack(w.song) }.result,
            )
            assertArrayEquals("$label: undo", w.before, w.file.readBytes())
            assertNull("$label: .lrc taken back", w.phone.lrcText)
        }
    }

    @Test
    fun eachKindOfItemAloneIsWrittenAloneAndTheOthersAreDeclined() {
        for (format in listOf(formats[0], formats[1], formats[3])) {
            for (item in all) {
                val w = World(format)
                val label = "${format.name} $item"
                w.seed()
                val result = w.accept(setOf(item))
                assertEquals(
                    label,
                    Accepted.Written(
                        setOf(item),
                        all - item,
                        emptySet(),
                        if (item == SuggestionItem.LYRICS) LrcResult.CREATED else null,
                    ),
                    result,
                )
                assertEquals("$label: only this", setOf(item), w.held())
                assertEquals("$label: one step", 1, w.steps().all().size)
                assertEquals("$label: nothing waits", emptySet<SuggestionItem>(), w.waiting())
                assertEquals("$label: the others are noes", all - item, w.noes())
            }
        }
    }

    @Test
    fun partlyTickedWritesTheTickedDeclinesTheRestAndKeepsADifferenceNobodyTouched() {
        for (format in listOf(formats[0], formats[1])) {
            val w = World(format)
            w.seed()
            // The year and the album differ from what the file says: not ticked by default.
            for (item in listOf(SuggestionItem.ALBUM, SuggestionItem.YEAR)) {
                val row = w.suggestions.of(w.uri, w.stamp0).first { it.item == item }
                w.suggestions.put(row.copy(kind = SuggestionKind.DIFFERS, ticked = false))
            }
            // The owner ticks the year (a difference) and the lyrics and the genre, and leaves the
            // rest, the album (a difference) among it.
            val ticked = setOf(SuggestionItem.YEAR, SuggestionItem.LYRICS, SuggestionItem.GENRE)
            val result = w.accept(ticked)
            val declined =
                setOf(
                    SuggestionItem.NAME,
                    SuggestionItem.TRACK,
                    SuggestionItem.COVER,
                    SuggestionItem.MOOD,
                    SuggestionItem.BPM,
                    SuggestionItem.ALBUM_ARTIST,
                    SuggestionItem.DISC,
                    SuggestionItem.LOUDNESS,
                )
            assertEquals(
                format.name,
                Accepted.Written(ticked, declined, setOf(SuggestionItem.ALBUM), LrcResult.CREATED),
                result,
            )
            assertEquals(ticked, w.held())
            // The accepted year left its answer for the file's old year (identify-19): it holds
            // only if the file says that again.
            assertEquals(declined + SuggestionItem.YEAR, w.noes())
            // The difference nobody touched is still a suggestion, at the stamp the file has now,
            // and still not ticked.
            val left = w.suggestions.of(w.uri, w.stamp0)
            assertEquals(listOf(SuggestionItem.ALBUM), left.map { it.item })
            assertFalse(left.single().ticked)
            assertEquals(1, w.steps().all().size)
            w.nothingLeftBehind(format.name)
        }
    }

    @Test
    fun withoutAGivenSetTheTicksOfTheRowsDecide() {
        val w = World(formats[1])
        w.seed()
        val album = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.ALBUM }
        w.suggestions.put(album.copy(kind = SuggestionKind.DIFFERS, ticked = false))
        val result = w.accept()
        assertEquals(
            Accepted.Written(
                all - SuggestionItem.ALBUM,
                emptySet(),
                setOf(SuggestionItem.ALBUM),
                LrcResult.CREATED,
            ),
            result,
        )
        assertEquals(all - SuggestionItem.ALBUM, w.held())
    }

    @Test
    fun itWorksInBothModesAndWritesTheSameBytes() {
        val written = mutableListOf<ByteArray>()
        for (mode in listOf(WriteMode.MANUAL, WriteMode.AUTOMATIC)) {
            settingsStore(context).writeMode = mode
            val w = World(formats[0])
            w.seed()
            val result = w.accept()
            assertTrue("$mode: $result", result is Accepted.Written)
            assertEquals(all, w.held())
            written += w.file.readBytes()
        }
        assertArrayEquals(written[0], written[1])
    }

    @Test
    fun nothingTickedWritesAndDeclinesNothing() {
        val w = World(formats[0])
        w.seed()
        assertEquals(Accepted.NothingTicked, w.accept(emptySet()))
        assertArrayEquals(w.before, w.file.readBytes())
        assertEquals(all, w.waiting())
        assertEquals(emptySet<SuggestionItem>(), w.noes())
        assertEquals(0, w.phone.requests.size)
    }

    @Test
    fun nothingWaitingIsToldAndNothingIsDone() {
        val w = World(formats[0])
        assertEquals(Accepted.NothingWaiting, w.accept())
        assertEquals(0, w.phone.requests.size)
    }

    // ----- the bookkeeping of the write ------------------------------------------------------

    @Test
    fun theCoversBookkeepingGoesToTheExtrasAsAfterTheJobsOwnWrite() {
        val w = World(formats[1])
        w.seed()
        val before = w.stamp0
        w.accept()
        val told = w.extras.written.single()
        assertEquals(before, told.before)
        assertEquals(w.stamp0, told.after)
        val found = checkNotNull(told.found)
        assertArrayEquals(picture, found.cover)
        assertEquals("rel-old", found.replaced)
        assertEquals(listOf(other), found.album)
        assertNull(found.standIn)
        assertEquals(128u, found.bpm)
        assertEquals(listOf("Hardstyle"), found.genres)
        assertEquals(listOf("energetic"), found.moods)
    }

    @Test
    fun aStandInCoverKeepsItsReleaseToo() {
        val w = World(formats[1])
        w.seed(w.fullResult(notes = CoverNotes(null, "rel-stand", emptyList())))
        w.accept(setOf(SuggestionItem.COVER))
        val found = checkNotNull(w.extras.written.single().found)
        assertEquals("rel-stand", found.standIn)
        assertNull(found.replaced)
        assertNull(found.bpm)
    }

    @Test
    fun anAcceptedWriteWithoutExtrasTellsTheExtrasNothingOfThem() {
        val w = World(formats[0])
        w.seed()
        w.accept(setOf(SuggestionItem.LYRICS))
        assertNull(w.extras.written.single().found)
    }

    @Test
    fun theAcceptedWriteDoesNotQueueTheSongAndRemembersItsStamp() {
        val w = World(formats[0])
        SongQueue(w.db).enqueue("v", listOf(w.song), 1)
        SongQueue(w.db).markDone(w.song)
        w.seed()
        w.accept()
        val queue = SongQueue(w.db)
        assertEquals(QueueState.DONE, queue.state(w.song))
        assertEquals(emptySet<Uri>(), queue.queuedUris())
        assertEquals(w.stamp0, queue.keptStamp(w.uri))
    }

    @Test
    fun lyricsAreDoneWithAndAnAcceptedLrclibTextIsCheckedWhenTheOptionIsOn() {
        for (checked in listOf(true, false)) {
            val w = World(formats[0])
            w.checkWanted = checked
            w.memory.remember(w.uri, w.stamp0, Memory.Waiting("one\ntwo"))
            w.seed()
            w.accept(setOf(SuggestionItem.LYRICS))
            assertEquals(Memory.New, w.memory.recall(w.uri, w.stamp0))
            assertEquals(if (checked) 1 else 0, w.memory.checks().size)
            if (checked) assertEquals(lines, w.memory.checks().single().lines)
        }
    }

    @Test
    fun aTextThatWasAlignedOnThePhoneIsNotCheckedAgainstLrclib() {
        val w = World(formats[0])
        w.checkWanted = true
        w.seed(w.fullResult(sources = mapOf(SuggestionItem.LYRICS to "aligned")))
        w.accept(setOf(SuggestionItem.LYRICS))
        assertEquals(setOf(SuggestionItem.LYRICS), w.held())
        assertEquals(0, w.memory.checks().size)
    }

    @Test
    fun onlyAnAcceptedNameStartsTheNewLookups() {
        val w = World(formats[1])
        w.seed()
        w.accept(setOf(SuggestionItem.ALBUM, SuggestionItem.GENRE))
        assertEquals(emptyList<Any>(), w.newNames)
        val v = World(formats[1])
        v.seed()
        v.accept(setOf(SuggestionItem.NAME))
        assertEquals(listOf(v.song to v.stamp0), v.newNames)
        // A name only filled in from the basic tags is no new name of the owner's.
        val x = World(formats[1])
        x.seed(x.fullResult(names = null, basic = BasicTags("T", "A", null, null, null)))
        x.accept(setOf(SuggestionItem.NAME))
        assertEquals(emptyList<Any>(), x.newNames)
        assertEquals("T", x.details().tags.title)
    }

    // ----- what can go wrong -----------------------------------------------------------------

    private fun assertUntouched(w: World, label: String, items: Set<SuggestionItem> = all) {
        assertArrayEquals("$label: the file", w.before, w.file.readBytes())
        assertEquals("$label: no step", 0, w.steps().all().size)
        assertEquals("$label: no part", emptyList<String>(), w.parts().names())
        // At whatever stamp the file has: a descriptor closed without a write may still show as
        // one.
        assertEquals(
            "$label: the suggestions wait",
            items,
            w.suggestions.all(w.uri).map { it.item }.toSet(),
        )
        assertEquals("$label: nothing declined", emptySet<SuggestionItem>(), w.noes())
        assertNull("$label: no .lrc", w.phone.lrcText)
        w.nothingLeftBehind(label)
    }

    @Test
    fun refusedWriteAccessWritesNothingAndLosesNothing() {
        val w = World(formats[0])
        w.seed()
        w.phone.granted = false
        assertEquals(Accepted.Refused, w.accept())
        assertUntouched(w, "refused")
        // The next tap, with access, writes once.
        w.phone.granted = true
        assertTrue(w.accept() is Accepted.Written)
        assertEquals(1, w.steps().all().size)
    }

    @Test
    fun noRoomForTheUndoStepOrTheCopyWritesNothing() {
        val a = World(formats[0])
        a.seed()
        a.undoRoom = 0
        assertEquals(Accepted.NoRoom, a.accept())
        assertUntouched(a, "no room for the step")
        val b = World(formats[0])
        b.seed()
        b.copyRoom = 0
        assertEquals(Accepted.NoRoom, b.accept())
        assertUntouched(b, "no room for the copy")
    }

    @Test
    fun aSongThatTheJobTheServiceOrAnUndoHoldsIsLeftAloneAndTriedAgain() {
        val a = World(formats[0])
        a.seed()
        assertTrue(a.active.claimWrite(a.uri))
        assertEquals(Accepted.Busy, a.accept())
        assertUntouched(a, "a write holds it")
        a.active.releaseWrite(a.uri)
        assertTrue(a.accept() is Accepted.Written)
        val b = World(formats[0])
        b.seed()
        assertTrue(b.active.claimUndo(b.uri))
        assertEquals(Accepted.Busy, b.accept())
        assertUntouched(b, "an undo holds it")
        // Held after the look (the library's own claim finds it taken): nothing is written either.
        val c = World(formats[0])
        c.seed()
        val library = c.library()
        assertTrue(c.active.claimWrite(c.uri))
        // Not seen by the look at the song, only by the claim itself.
        val raced = runBlocking {
            c.accepting(library, busy = { false }).accept(c.song, c.stamp0, c.saw())
        }
        assertEquals(Accepted.Busy, raced)
        assertUntouched(c, "held meanwhile")
    }

    @Test
    fun aFileChangedFromOutsideIsNotWrittenAndItsSuggestionsOfThatStampGo() {
        val w = World(formats[0])
        w.seed()
        w.declined.decline(w.uri, SuggestionItem.GENRE, "x", "said")
        val seen = w.stamp0
        // Another program changed the file.
        w.file.appendBytes(byteArrayOf(0))
        w.phone.generation++
        val changed = w.file.readBytes()
        assertEquals(Accepted.Changed, w.accept(at = seen))
        assertArrayEquals(changed, w.file.readBytes())
        assertEquals(emptyList<Suggestion>(), w.suggestions.all(w.uri))
        // The owner's no stays; no step, nothing left behind.
        assertTrue(w.declined.holds(w.uri, SuggestionItem.GENRE, "said"))
        assertEquals(0, w.steps().all().size)
        w.nothingLeftBehind("changed")
        assertEquals(0, w.steps().all().size)
        assertEquals(0, w.parts().names().size)
    }

    @Test
    fun aViewThatIsBehindTheAppsOwnWriteDropsNothingAndSaysSo() {
        val w = World(formats[0])
        w.seed()
        val seen = w.stamp0
        // The job wrote the song since (its rows moved to the new stamp).
        w.phone.generation++
        val now = w.stamp0
        Suggestions.moveRows(w.db, w.uri, seen, now)
        assertEquals(Accepted.Behind, w.accept(at = seen))
        assertEquals(all, w.waiting(now))
        assertEquals(0, w.phone.writeOpens.size)
    }

    @Test
    fun aViewBehindAWriteWhoseFollowIsStillPendingDropsNothing() {
        val w = World(formats[0])
        w.seed()
        val seen = w.stamp0
        w.phone.generation++
        // The media index showed the write late: the small row waits, the rows are at the old
        // stamp, and its settling does not work now (it would move them as the write begins).
        val rows = SafetyRows(w.db)
        val id = rows.begin(w.uri, "", seen)
        rows.pend(id, w.uri, sha256(w.file.readBytes()))
        w.settleFails = true
        assertEquals(Accepted.Behind, w.accept(at = seen))
        assertEquals(all, w.waiting(seen))
        // Said before anything was opened for writing.
        assertEquals(0, w.phone.writeOpens.size)
        assertEquals(0, w.steps().all().size)
        assertArrayEquals(w.before, w.file.readBytes())
    }

    @Test
    fun aFileThatIsGoneIsToldAndTheSuggestionsStayForTheIndexerToJudge() {
        val w = World(formats[0])
        w.seed()
        val seen = w.stamp0
        w.file.delete()
        assertEquals(Accepted.Gone, w.accept(at = seen))
        assertEquals(all, w.waiting(seen))
        assertEquals(0, w.steps().all().size)
    }

    @Test
    fun aFailedCheckPutsTheCopyBackAndTheSuggestionsStayWaitingAtTheNewStamp() {
        val w = World(formats[1])
        w.seed()
        w.liarFrom = 1
        assertEquals(Accepted.Failed, w.accept())
        assertArrayEquals(w.before, w.file.readBytes())
        assertEquals(0, w.steps().all().size)
        assertEquals(all, w.waiting(w.stamp0))
        assertEquals(emptySet<SuggestionItem>(), w.noes())
        assertEquals(emptyList<String>(), w.parts().names())
        assertNull(w.phone.lrcText)
        w.nothingLeftBehind("failed check")
        // Nothing of it is in the file, so the extras are told nothing of it.
        assertEquals(0, w.extras.written.size)
        // It was tried: the file was opened for writing once, and the copy put back over it.
        assertEquals(1, w.phone.writeOpens.size)
    }

    @Test
    fun aTickedDifferenceOfAWriteThatWasPutBackLeavesNoAnswerAndIsOfferedOnce() {
        // identify-19: the answer for an accepted difference is made in the write's transaction, so
        // a write that ends put back has made none.
        val w = World(formats[1])
        w.seed()
        val year = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.YEAR }
        w.suggestions.put(year.copy(kind = SuggestionKind.DIFFERS, ticked = true))
        w.liarFrom = 1
        assertEquals(Accepted.Failed, w.accept())
        assertArrayEquals(w.before, w.file.readBytes())
        assertFalse(w.declined.holds(w.uri, SuggestionItem.YEAR, null))
        assertEquals(all, w.waiting(w.stamp0))
        w.liarFrom = Int.MAX_VALUE
        assertTrue(w.accept() is Accepted.Written)
        assertTrue(w.declined.isDeclined(w.uri, SuggestionItem.YEAR, year.after, "1990"))
    }

    @Test
    fun aTapThatIsCancelledWhileTheWriteRunsStillEndsWhole() {
        val w = World(formats[0])
        w.seed()
        runBlocking {
            val job = async { w.accepting().accept(w.song, w.stamp0, w.saw()) }
            w.phone.onOpenWrite = { job.cancel() }
            runCatching { job.await() }
        }
        // The caller's job is cancelled and never sees the answer; the tap itself ended whole.
        assertEquals(all, w.held())
        assertEquals(1, w.steps().all().size)
        assertEquals(1, w.extras.written.size)
        assertEquals(1, w.reindexed)
    }

    // ----- twice -----------------------------------------------------------------------------

    @Test
    fun aSecondTapAfterTheFirstFindsNothingToWriteAndWritesNothingTwice() {
        val w = World(formats[0])
        w.seed()
        val seen = w.stamp0
        assertTrue(w.accept(at = seen) is Accepted.Written)
        val bytes = w.file.readBytes()
        // The view still holds the old stamp, and nothing is left at it or at the new one.
        assertEquals(Accepted.NothingWaiting, w.accept(at = seen))
        assertEquals(Accepted.NothingWaiting, w.accept())
        assertArrayEquals(bytes, w.file.readBytes())
        assertEquals(1, w.steps().all().size)
        assertEquals(1, w.phone.writeOpens.size)
        // Something that waits at the new stamp makes the stale tap "behind", not "nothing".
        w.seed(SongResult(w.song, w.stamp0, {}, genres = listOf("Other")))
        assertEquals(Accepted.Behind, w.accept(at = seen))
    }

    @Test
    fun twoTapsAtOnceWriteOnceAndTheOtherIsToldBusy() {
        val w = World(formats[0])
        w.seed()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        w.phone.onOpenWrite = {
            entered.countDown()
            assertTrue(release.await(30, TimeUnit.SECONDS))
        }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val first = executor.submit<Accepted> { w.accept() }
            assertTrue(entered.await(30, TimeUnit.SECONDS))
            val second = w.accept()
            release.countDown()
            assertEquals(Accepted.Busy, second)
            assertTrue(first.get(60, TimeUnit.SECONDS) is Accepted.Written)
        } finally {
            release.countDown()
            executor.shutdown()
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS))
        }
        assertEquals(1, w.steps().all().size)
        assertEquals(1, w.phone.writeOpens.size)
        assertEquals(all, w.held())
    }

    // ----- the undo --------------------------------------------------------------------------

    @Test
    fun theUndoOfAnAcceptedWriteGivesTheFileBackAndLeavesWhatWaitedAndWhatWasDeclined() {
        val w = World(formats[1])
        w.seed()
        val album = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.ALBUM }
        w.suggestions.put(album.copy(kind = SuggestionKind.DIFFERS, ticked = false))
        val ticked = setOf(SuggestionItem.LYRICS, SuggestionItem.GENRE)
        w.accept(ticked)
        val declined = all - ticked - SuggestionItem.ALBUM
        assertEquals(declined, w.noes())
        assertEquals(TakeBackResult.TAKEN_BACK, runBlocking { w.taker().takeBack(w.song) }.result)
        assertArrayEquals(w.before, w.file.readBytes())
        // The accepted items have no row (a write consumes its row), the difference nobody touched
        // waits at the stamp the file has now, and the noes stay.
        assertEquals(setOf(SuggestionItem.ALBUM), w.waiting(w.stamp0))
        assertEquals(declined, w.noes())
        assertEquals(0, w.steps().all().size)
        assertTrue(w.memory.isTakenBack(w.uri, w.stamp0))
    }

    @Test
    fun aDifferenceTheOwnerAcceptedLeavesTheAnswerThatTheUndoNeedsAndAFillOrAWaitingOneNone() {
        // identify-19 (owner, 2026-12-18, "2. nein, nicht vorschlagen"): what he accepts and then
        // takes back is not offered again, so the answer is made with the write itself, for the
        // value the file had said: it holds when the file says that again (the undo), and for
        // nothing else.
        val w = World(formats[1])
        w.seed()
        val year = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.YEAR }
        val album = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.ALBUM }
        w.suggestions.put(year.copy(kind = SuggestionKind.DIFFERS, ticked = true))
        w.suggestions.put(album.copy(kind = SuggestionKind.DIFFERS, ticked = false))
        val fill = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.TRACK }
        assertEquals(SuggestionKind.MENDS, fill.kind)
        assertTrue(w.accept(setOf(SuggestionItem.YEAR, SuggestionItem.TRACK)) is Accepted.Written)
        // The year the file said (1990) and the year suggested: not to be offered for that file.
        assertTrue(w.declined.isDeclined(w.uri, SuggestionItem.YEAR, year.after, "1990"))
        // The file as it is after the write says the suggested year: nothing holds for it.
        assertFalse(w.declined.isDeclined(w.uri, SuggestionItem.YEAR, year.after, year.after))
        // Another year for the same file is judged afresh.
        assertFalse(w.declined.isDeclined(w.uri, SuggestionItem.YEAR, "1975", "1990"))
        // A mend (or a fill) leaves no answer (it is not a difference); a difference that waits
        // none either.
        assertFalse(w.declined.holds(w.uri, SuggestionItem.TRACK, null))
        assertFalse(w.declined.holds(w.uri, SuggestionItem.ALBUM, null))
        assertEquals(TakeBackResult.TAKEN_BACK, runBlocking { w.taker().takeBack(w.song) }.result)
        // The undo does not take the answer away.
        assertTrue(w.declined.isDeclined(w.uri, SuggestionItem.YEAR, year.after, "1990"))
    }

    // ----- what the owner saw ----------------------------------------------------------------

    @Test
    fun aRowThatWasNotOnTheCardIsLeftAloneNotWrittenAndNotDeclined() {
        val w = World(formats[0])
        w.seed()
        val mood = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.MOOD }
        w.suggestions.remove(w.uri, w.stamp0, SuggestionItem.MOOD)
        val saw = w.saw(setOf(SuggestionItem.LYRICS))
        // The job found the mood while the card was open.
        w.suggestions.put(mood)
        val result = w.accept(saw = saw)
        assertEquals(
            Accepted.Written(
                setOf(SuggestionItem.LYRICS),
                all - SuggestionItem.LYRICS - SuggestionItem.MOOD,
                setOf(SuggestionItem.MOOD),
                LrcResult.CREATED,
            ),
            result,
        )
        assertEquals(setOf(SuggestionItem.LYRICS), w.held())
        assertEquals(setOf(SuggestionItem.MOOD), w.waiting())
        assertFalse(w.declined.holds(w.uri, SuggestionItem.MOOD, null))
    }

    @Test
    fun aRowWhoseValueIsAnotherThanTheOwnerSawWritesNothingAtAll() {
        val w = World(formats[0])
        w.seed()
        val saw = w.saw()
        val genre = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.GENRE }
        // Replaced at the same stamp: the item is the same, the value is not.
        w.suggestions.put(genre.copy(after = "[\"Gabber\"]"))
        assertEquals(Accepted.CardChanged, w.accept(saw = saw))
        assertEquals(0, w.phone.writeOpens.size)
        assertArrayEquals(w.before, w.file.readBytes())
        assertEquals(0, w.steps().all().size)
        assertEquals(emptySet<SuggestionItem>(), w.noes())
        assertEquals(all, w.waiting())
        assertEquals(
            "[\"Gabber\"]",
            w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.GENRE }.after,
        )
        assertNull(w.phone.lrcText)
    }

    @Test
    fun aCoverIsComparedByItsPictureNotByTheNameOfItsFile() {
        val w = World(formats[0])
        w.seed()
        val saw = w.saw()
        val cover = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.COVER }
        // The same picture put again has another file: it is the card the owner saw.
        w.suggestions.put(cover, picture)
        assertTrue(w.accept(saw = saw) is Accepted.Written)
        assertTrue(w.has(SuggestionItem.COVER))
        // Another picture under the row is not.
        val x = World(formats[0])
        x.seed()
        val seen = x.saw()
        val row = x.suggestions.of(x.uri, x.stamp0).first { it.item == SuggestionItem.COVER }
        x.suggestions.put(row, picture + byteArrayOf(1, 2, 3))
        assertEquals(Accepted.CardChanged, x.accept(saw = seen))
        assertArrayEquals(x.before, x.file.readBytes())
        assertEquals(all, x.waiting())
    }

    @Test
    fun aShownRowThatIsGoneBeforeTheTapIsACardThatChanged() {
        val w = World(formats[0])
        w.seed()
        val saw = w.saw()
        w.suggestions.remove(w.uri, w.stamp0, SuggestionItem.TRACK)
        assertEquals(Accepted.CardChanged, w.accept(saw = saw))
        assertEquals(0, w.phone.writeOpens.size)
        assertEquals(all - SuggestionItem.TRACK, w.waiting())
        assertEquals(emptySet<SuggestionItem>(), w.noes())
    }

    @Test
    fun aRowReplacedBetweenTheLookAndTheClaimTakesNothingWithItAndTheFileIsPutBack() {
        val w = World(formats[1])
        w.seed()
        val saw = w.saw()
        val genre = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.GENRE }
        // Inside the claim, when the file is opened for writing: the card changes under the tap.
        w.phone.onOpenWrite = {
            w.suggestions.put(genre.copy(after = "[\"Gabber\"]"))
        }
        assertEquals(Accepted.CardChanged, w.accept(saw = saw))
        // Rolled back whole: the file as it was, no step, no part, no .lrc, no no.
        assertArrayEquals(w.before, w.file.readBytes())
        assertEquals(0, w.steps().all().size)
        assertEquals(emptyList<String>(), w.parts().names())
        assertNull(w.phone.lrcText)
        assertEquals(emptySet<SuggestionItem>(), w.noes())
        // Every row waits, the newer one among them.
        assertEquals(all, w.suggestions.all(w.uri).map { it.item }.toSet())
        assertEquals(
            "[\"Gabber\"]",
            w.suggestions.all(w.uri).first { it.item == SuggestionItem.GENRE }.after,
        )
        w.nothingLeftBehind("replaced in the claim")
    }

    @Test
    fun aDifferenceNobodyTouchedStaysAndAnUntouchedUntickedRowStaysToo() {
        val w = World(formats[0])
        w.seed()
        for (item in listOf(SuggestionItem.ALBUM, SuggestionItem.YEAR)) {
            val row = w.suggestions.of(w.uri, w.stamp0).first { it.item == item }
            w.suggestions.put(row.copy(kind = SuggestionKind.DIFFERS, ticked = false))
        }
        val ticked = setOf(SuggestionItem.LYRICS)
        // The owner touched the year (a difference, left unticked) and everything but the album and
        // the genre, which he did not.
        val touched = all - SuggestionItem.ALBUM - SuggestionItem.GENRE - SuggestionItem.LYRICS
        val result = w.accept(ticked, touched = touched)
        assertEquals(
            Accepted.Written(
                ticked,
                touched,
                setOf(SuggestionItem.ALBUM, SuggestionItem.GENRE),
                LrcResult.CREATED,
            ),
            result,
        )
        assertTrue(SuggestionItem.YEAR in w.noes())
        assertEquals(setOf(SuggestionItem.ALBUM, SuggestionItem.GENRE), w.waiting())
        assertFalse(w.declined.holds(w.uri, SuggestionItem.ALBUM, null))
        assertFalse(w.declined.holds(w.uri, SuggestionItem.GENRE, null))
    }

    @Test
    fun theNoesHoldTheStoredValuesAndWhatTheIndexRowSaid() {
        val w = World(formats[1])
        w.seed()
        val rows = w.suggestions.of(w.uri, w.stamp0).associateBy { it.item }
        w.accept(setOf(SuggestionItem.LYRICS))
        for (item in all - SuggestionItem.LYRICS) {
            // A cover is declined by its picture's checksum, not by the name of a file.
            val value =
                if (item == SuggestionItem.COVER) sha256(picture) else rows.getValue(item).after
            val label = "$item"
            assertTrue(label, w.declined.isDeclined(w.uri, item, value, said.getValue(item)))
            assertFalse(label, w.declined.isDeclined(w.uri, item, value, "not what it said"))
            assertFalse(
                label,
                w.declined.isDeclined(w.uri, item, "another value", said.getValue(item)),
            )
        }
        assertFalse(w.declined.holds(w.uri, SuggestionItem.LYRICS, null))
    }

    // ----- a kind of file whose tags the core does not write ---------------------------------

    @Test
    fun aKindOfFileTheCoreDoesNotWriteGetsItsLrcAndOnlyThat() {
        val w = World(wav)
        w.seed()
        assertEquals(Codec.OTHER, w.index.get(w.uri)?.file?.codec)
        // The core really reads such a file as the kind it does not write: the index row is no
        // invention of this test.
        assertEquals(Codec.OTHER, w.details().file.codec)
        val result = w.accept()
        // The .lrc is placed, as the automatic mode does; the lyrics are accepted with it. The
        // other items wait, nobody said no to them.
        assertEquals(
            Accepted.LrcOnly(LrcResult.CREATED, emptySet(), all - SuggestionItem.LYRICS),
            result,
        )
        assertArrayEquals(w.before, w.file.readBytes())
        assertEquals(formatLrc(lines), w.phone.lrcText)
        assertEquals(1, w.phone.lrcCreates)
        val step = w.steps().all().single()
        assertNull(step.part)
        assertEquals(LrcChange.CREATED, step.lrc)
        assertEquals(
            all - SuggestionItem.LYRICS,
            w.suggestions.all(w.uri).map { it.item }.toSet(),
        )
        assertEquals(emptySet<SuggestionItem>(), w.noes())
        assertEquals(Memory.New, w.memory.recall(w.uri, w.index.get(w.uri)!!.stamp))
        assertEquals(1, w.reindexed)
        w.nothingLeftBehind("wav")
    }

    @Test
    fun theLrcOfAFileTheCoreDoesNotWriteIsNotWrittenAgainAndUndoTakesItBack() {
        val w = World(wav)
        w.seed()
        val saw = w.saw()
        assertTrue(w.accept(saw = saw) is Accepted.LrcOnly)
        // The same card again: its lyrics row is gone, so it is a card that changed.
        assertEquals(Accepted.CardChanged, w.accept(saw = saw))
        // A card read afresh has nothing but what cannot be written: told so, nothing done.
        assertEquals(Accepted.Unsupported, w.accept())
        assertEquals(1, w.phone.lrcCreates)
        assertEquals(1, w.steps().all().size)
        // The undo of an .lrc of its own: the rule that exists for it.
        assertEquals(
            TakeBackResult.TAKEN_BACK,
            runBlocking { w.taker().takeBack(w.song) }.result,
        )
        assertNull(w.phone.lrcText)
        assertArrayEquals(w.before, w.file.readBytes())
        assertEquals(0, w.steps().all().size)
        // What waited still waits; what was accepted is not suggested again by the undo.
        assertEquals(
            all - SuggestionItem.LYRICS,
            w.suggestions.all(w.uri).map { it.item }.toSet(),
        )
    }

    @Test
    fun forAFileTheCoreDoesNotWriteWhatWasUntickedAndTouchedIsDeclinedAndTheRestWaits() {
        val w = World(wav)
        w.seed()
        val ticked = setOf(SuggestionItem.LYRICS, SuggestionItem.GENRE)
        val result = w.accept(ticked)
        val declined = all - ticked
        assertEquals(
            Accepted.LrcOnly(LrcResult.CREATED, declined, setOf(SuggestionItem.GENRE)),
            result,
        )
        assertEquals(declined, w.noes())
        assertEquals(setOf(SuggestionItem.GENRE), w.suggestions.all(w.uri).map { it.item }.toSet())
    }

    @Test
    fun withoutTickedLyricsAFileTheCoreDoesNotWriteIsToldSoAndNothingIsDone() {
        val w = World(wav)
        w.seed()
        val result = w.accept(all - SuggestionItem.LYRICS)
        assertEquals(Accepted.Unsupported, result)
        assertEquals(0, w.phone.writeOpens.size)
        assertEquals(0, w.phone.requests.size)
        assertNull(w.phone.lrcText)
        assertEquals(0, w.steps().all().size)
        assertEquals(emptySet<SuggestionItem>(), w.noes())
        assertEquals(all, w.suggestions.all(w.uri).map { it.item }.toSet())
    }

    @Test
    fun theCoreRefusingTheFileIsTheSameWithoutAnIndexRow() {
        val w = World(wav)
        w.seed(codec = null)
        assertEquals(null, w.index.get(w.uri))
        val result = w.accept()
        assertEquals(
            Accepted.LrcOnly(LrcResult.CREATED, emptySet(), all - SuggestionItem.LYRICS),
            result,
        )
        assertArrayEquals(w.before, w.file.readBytes())
        // And without ticked lyrics the core's refusal is Unsupported, with nothing consumed.
        val x = World(wav)
        x.seed(codec = null)
        assertEquals(Accepted.Unsupported, x.accept(all - SuggestionItem.LYRICS))
        assertEquals(all, x.suggestions.all(x.uri).map { it.item }.toSet())
        assertEquals(emptySet<SuggestionItem>(), x.noes())
        assertEquals(0, x.steps().all().size)
        x.nothingLeftBehind("wav without index")
    }

    @Test
    fun anLrcThatIsNotTheAppsOwnLeavesEverythingWaiting() {
        val w = World(wav)
        w.seed()
        w.phone.lrcText = "someone else's"
        w.phone.lrcForeign = true
        assertEquals(Accepted.Unsupported, w.accept())
        assertEquals("someone else's", w.phone.lrcText)
        assertEquals(0, w.steps().all().size)
        assertEquals(all, w.suggestions.all(w.uri).map { it.item }.toSet())
        assertEquals(emptySet<SuggestionItem>(), w.noes())
    }

    // ----- the owner's own changes of the same visit ----------------------------------------

    @Test
    fun theOwnersTempoBeatsTheSuggestedOneInTheSameWriteAndTheSameStep() {
        val w = World(formats[1])
        w.seed()
        val result = w.accept(own = OwnersChoice(bpm = 64u))
        assertEquals(
            Accepted.Written(
                all - SuggestionItem.BPM,
                emptySet(),
                emptySet(),
                LrcResult.CREATED,
                own = listOf(ChangedPart.BPM),
            ),
            result,
        )
        assertEquals(64u, w.details().bpm)
        assertEquals(all - SuggestionItem.BPM, w.held())
        assertEquals(1, w.steps().all().size)
        // The suggestion for the tempo is ended, as the owner's change ends it; it is no no.
        assertEquals(emptySet<SuggestionItem>(), w.waiting())
        assertFalse(w.declined.holds(w.uri, SuggestionItem.BPM, null))
        assertEquals(listOf("tempo 64 at ${w.stamp0}"), w.remembered)
        assertNull(w.extras.written.single().found?.bpm)
        // One undo step gives back all of it.
        assertEquals(TakeBackResult.TAKEN_BACK, runBlocking { w.taker().takeBack(w.song) }.result)
        assertArrayEquals(w.before, w.file.readBytes())
    }

    @Test
    fun theOwnersPictureBeatsTheSuggestedCoverAndIsKeptAsHis() {
        val w = World(formats[0])
        w.seed()
        val own = picture + byteArrayOf(9, 9)
        val result =
            w.accept(
                setOf(SuggestionItem.LYRICS, SuggestionItem.COVER),
                own = OwnersChoice(cover = Candidate.OwnPicture(own)),
            )
        assertTrue("$result", result is Accepted.Written)
        assertEquals(own.toList(), w.cover()?.toList())
        assertEquals(listOf(w.uri), w.keptBefore)
        assertEquals(1, w.remembered.size)
        assertTrue(
            w.remembered.single().let { "KeptByOwner" in it && it.endsWith("at ${w.stamp0}") },
        )
        // The cover suggestion is ended and no cover of the app's is in the write.
        assertNull(w.suggestions.all(w.uri).firstOrNull { it.item == SuggestionItem.COVER })
        assertFalse(w.declined.holds(w.uri, SuggestionItem.COVER, null))
        assertNull(w.extras.written.singleOrNull()?.found?.cover)
        assertEquals(1, w.steps().all().size)
    }

    @Test
    fun theOwnersMarkAndNameJoinTheWriteAndOnlyHisNameStartsTheLookups() {
        val w = World(formats[1])
        w.seed()
        val result =
            w.accept(
                setOf(SuggestionItem.LYRICS, SuggestionItem.NAME),
                own = OwnersChoice(explicit = true, names = NewNames("His Title", "His Artist")),
            )
        assertEquals(
            Accepted.Written(
                setOf(SuggestionItem.LYRICS),
                all - SuggestionItem.LYRICS - SuggestionItem.NAME,
                emptySet(),
                LrcResult.CREATED,
                own = listOf(ChangedPart.MARKED_EXPLICIT, ChangedPart.NAME),
            ),
            result,
        )
        assertEquals("His Title", w.details().tags.title)
        assertEquals("His Artist", w.details().tags.artist)
        assertTrue(w.details().explicit)
        assertEquals(listOf(w.song to w.stamp0), w.newNames)
        assertEquals(1, w.steps().all().size)
        assertFalse(w.declined.holds(w.uri, SuggestionItem.NAME, null))
    }

    @Test
    fun onlyTheOwnersChangesAndNothingTickedLeavesThemToTheWayOfAnOwnersChange() {
        val w = World(formats[0])
        w.seed()
        assertEquals(Accepted.NothingTicked, w.accept(emptySet(), own = OwnersChoice(bpm = 64u)))
        assertArrayEquals(w.before, w.file.readBytes())
        assertEquals(0, w.phone.writeOpens.size)
        assertEquals(all, w.waiting())
        assertEquals(emptySet<SuggestionItem>(), w.noes())
    }

    @Test
    fun anOwnersPictureThatCannotBeHadWritesNothing() {
        val w = World(formats[0])
        w.seed()
        val fromArchive = Candidate.FromArchive(byteArrayOf(1), "release/x", "T", 1999, false)
        assertEquals(
            Accepted.OwnersPictureMissing,
            w.accept(own = OwnersChoice(cover = fromArchive)),
        )
        assertEquals(0, w.phone.writeOpens.size)
        assertEquals(all, w.waiting())
        assertEquals(emptySet<SuggestionItem>(), w.noes())
    }

    @Test
    fun theOwnersChangesOfAFileTheCoreDoesNotWriteAreToldAsNotWritten() {
        val w = World(wav)
        w.seed()
        val result = w.accept(own = OwnersChoice(bpm = 64u, explicit = true))
        assertEquals(
            Accepted.LrcOnly(
                LrcResult.CREATED,
                emptySet(),
                all - SuggestionItem.LYRICS,
                ownNotWritten = listOf(ChangedPart.MARKED_EXPLICIT, ChangedPart.BPM),
            ),
            result,
        )
        assertEquals(emptyList<String>(), w.remembered)
        assertArrayEquals(w.before, w.file.readBytes())
    }

    // ----- the instrumental placeholder ------------------------------------------------------

    @Test
    fun anInstrumentalPlaceholderIsNeverQueuedForTheCheckOfLrclibsText() {
        for (source in listOf("instrumental", "lrclib")) {
            val w = World(formats[0])
            w.checkWanted = true
            val text = instrumentalLrc()
            val marker = checkNotNull(parseLrc(text)).lines
            val placeholder =
                w.fullResult(sources = mapOf(SuggestionItem.LYRICS to source)).let {
                    SongResult(
                        w.song,
                        w.stamp0,
                        {},
                        lrc = text,
                        lyrics = marker,
                        sources = it.sources,
                    )
                }
            w.seed(placeholder)
            assertTrue("$source", w.accept(setOf(SuggestionItem.LYRICS)) is Accepted.Written)
            assertEquals("$source", 0, w.memory.checks().size)
            assertEquals(Memory.New, w.memory.recall(w.uri, w.stamp0))
        }
    }

    // ----- what the tap does not take for granted --------------------------------------------

    @Test
    fun aSecondTapThatFindsTheStampMovedByTheFirstIsNotAChangeFromOutside() {
        val w = World(formats[0])
        w.seed()
        val saw = w.saw()
        var first: Accepted? = null
        // Between the second tap's look at the rows and its write, the first one is done.
        val second = runBlocking {
            w.accepting(
                    busy = {
                        if (first == null) first = w.accept(saw = saw)
                        false
                    },
                )
                .accept(w.song, w.stamp0, saw)
        }
        assertTrue("$first", first is Accepted.Written)
        assertEquals(Accepted.NothingWaiting, second)
        assertEquals(1, w.steps().all().size)
    }

    @Test
    fun aSecondTapBehindTheFirstWhoseSuggestionsRemainIsBehindNotChanged() {
        val w = World(formats[0])
        w.seed()
        val row = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.ALBUM }
        w.suggestions.put(row.copy(kind = SuggestionKind.DIFFERS, ticked = false))
        val saw = w.saw()
        var first: Accepted? = null
        val second = runBlocking {
            w.accepting(
                    busy = {
                        if (first == null) first = w.accept(saw = saw)
                        false
                    },
                )
                .accept(w.song, w.stamp0, saw)
        }
        assertTrue("$first", first is Accepted.Written)
        assertEquals(Accepted.Behind, second)
        assertEquals(setOf(SuggestionItem.ALBUM), w.waiting())
        assertEquals(1, w.steps().all().size)
    }

    @Test
    fun theSecondOfTwoTapsAtOnceIsRefusedAtTheClaimItself() {
        val w = World(formats[0])
        w.seed()
        val saw = w.saw()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        w.phone.onOpenWrite = {
            entered.countDown()
            assertTrue(release.await(30, TimeUnit.SECONDS))
        }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val first = executor.submit<Accepted> { w.accept(saw = saw) }
            assertTrue(entered.await(30, TimeUnit.SECONDS))
            // This tap does not ask whether the song is busy: only the claim can stop it.
            val second = runBlocking { w.accepting(busy = { false }).accept(w.song, w.stamp0, saw) }
            release.countDown()
            assertEquals(Accepted.Busy, second)
            assertTrue(first.get(60, TimeUnit.SECONDS) is Accepted.Written)
        } finally {
            release.countDown()
            executor.shutdown()
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS))
        }
        assertEquals(1, w.steps().all().size)
        assertEquals(1, w.phone.writeOpens.size)
    }

    @Test
    fun aPendingFollowIsAnsweredBeforeAnythingIsOpenedWhateverTheStampTheViewHolds() {
        val w = World(formats[0])
        w.seed()
        val rows = SafetyRows(w.db)
        val id = rows.begin(w.uri, "", w.stamp0)
        rows.pend(id, w.uri, sha256(w.file.readBytes()))
        assertEquals(Accepted.Behind, w.accept())
        assertEquals(0, w.phone.writeOpens.size)
        assertEquals(0, w.phone.requests.size)
        assertEquals(all, w.waiting())
        assertEquals(emptySet<SuggestionItem>(), w.noes())
    }

    @Test
    fun theFileAndDatabaseWorkRunsOffTheCallersThread() {
        val w = World(formats[0])
        w.seed()
        val callers = Thread.currentThread()
        val seen = mutableListOf<Thread>()
        val result = runBlocking {
            w.accepting(
                    indexed = { u ->
                        seen += Thread.currentThread()
                        w.index.get(u)
                    },
                )
                .accept(w.song, w.stamp0, w.saw())
        }
        assertTrue("$result", result is Accepted.Written)
        assertTrue(seen.isNotEmpty())
        assertTrue(seen.all { it !== callers && it.name.startsWith("DefaultDispatcher") })
    }

    // ----- an error out of the library -------------------------------------------------------

    /** A library that fails around the real one. */
    private class Failing(private val inner: Library, private val after: Boolean) : Library {
        override fun openForReading(song: Song) = inner.openForReading(song)

        override suspend fun write(
            batch: List<SongResult>,
        ): ng.tshia.tiggidytaggidy.library.WriteOutcome {
            if (!after) throw java.io.IOException("the store is gone")
            inner.write(batch)
            throw IllegalStateException("what the caller reads after")
        }
    }

    @Test
    fun anErrorBeforeAnythingWasWrittenIsToldAsUnclearNotAsTheFileAsItWas() {
        val w = World(formats[0])
        w.seed()
        val result = runBlocking {
            w.accepting(Failing(w.library(), after = false)).accept(w.song, w.stamp0, w.saw())
        }
        assertEquals(Accepted.Unclear, result)
        assertEquals(all, w.waiting())
        assertEquals(emptySet<SuggestionItem>(), w.noes())
    }

    @Test
    fun anErrorAfterTheWriteWasKeptIsToldFromTheDatabaseAsWritten() {
        val w = World(formats[0])
        w.seed()
        val result = runBlocking {
            w.accepting(Failing(w.library(), after = true)).accept(w.song, w.stamp0, w.saw())
        }
        // The step and the consumption are in the database: the write happened, whatever threw.
        assertTrue("$result", result is Accepted.Written)
        assertEquals(all, w.held())
        assertEquals(1, w.steps().all().size)
        assertEquals(emptySet<SuggestionItem>(), w.waiting())
        assertEquals(1, w.extras.written.size)
    }

    // ----- a media index that is late --------------------------------------------------------

    @Test
    fun aLateMediaIndexLeavesASmallRowAndWhatWaitsFollowsAtTheNextSettling() {
        val w = World(formats[1])
        w.seed()
        val row = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.ALBUM }
        w.suggestions.put(row.copy(kind = SuggestionKind.DIFFERS, ticked = false))
        val old = w.stamp0
        w.phone.frozen = old
        val result = w.accept()
        assertTrue("$result", result is Accepted.Written)
        assertEquals(all - SuggestionItem.ALBUM, w.held())
        assertEquals(1, w.steps().all().size)
        // Accepted rows are consumed with the step; what waits has not followed yet.
        assertEquals(setOf(SuggestionItem.ALBUM), w.waiting(old))
        assertEquals(1, SafetyRows(w.db).following().size)
        // The index catches up; the next start settles, and what waits is at the stamp now.
        w.phone.frozen = null
        w.active = ActiveWrites()
        runBlocking { w.guard().restoreInterrupted(w.phone) {} }
        assertEquals(setOf(SuggestionItem.ALBUM), w.waiting(w.stamp0))
        assertEquals(1, w.steps().all().size)
        w.nothingLeftBehind("late index")
    }

    // ----- a repair that waits, and the owner's tap ---------------------------------------------

    @Test
    fun aRepairThatWaitsRunsFirstAtTheTapAndTheSuggestionsAreFoundAtTheRepairedStamp() {
        // SPEC-write-grants, "As built in the third slice" 2 and review (5): a write that died in
        // the middle of its edit left the file damaged with its row and its copy, and no grant is
        // held. The owner taps "Accept" on the card he saw before: the tap takes the grant, the
        // repair puts the file back first, the edit meant for the old file is not made
        // (WriteResult.CHANGED), the accept ends as "behind" (the app's own repair moved the rows)
        // and the suggestions wait at the repaired file's stamp, none lost, none written.
        for (format in listOf(formats[0], formats[1])) {
            val w = World(format)
            val label = format.name
            w.seed()
            val seen = w.stamp0
            val card = w.saw(ticked)
            val d = checkNotNull(w.phone.openWrite(w.uri))
            checkNotNull(w.guard().begin(w.uri, d, seen))
            overwrite(d, ByteArray(w.before.size / 2) { 7 })
            d.close()
            // The next start holds nothing, and the repair has no grant (not taken yet).
            w.active = ActiveWrites()
            assertEquals(label, 1, SafetyRows(w.db).writing().size)
            assertFalse(label, w.file.readBytes().contentEquals(w.before))
            val waiting = w.waiting(seen)
            val result = runBlocking { w.accepting().accept(w.song, seen, card) }
            assertEquals(label, Accepted.Behind, result)
            assertEquals(label, listOf(listOf(w.uri)), w.phone.requests)
            assertArrayEquals("$label: the file is back as it was", w.before, w.file.readBytes())
            assertEquals(label, emptyList<Any>(), SafetyRows(w.db).writing())
            assertEquals(label, 0, w.steps().all().size)
            assertEquals(label, emptySet<SuggestionItem>(), w.noes())
            assertTrue(label, w.stamp0 != seen)
            assertEquals("$label: nothing lost, nothing written", waiting, w.waiting(w.stamp0))
            assertEquals(label, emptySet<SuggestionItem>(), w.held())
            w.nothingLeftBehind(label)
            // The suggestions are the owner's again: the new tap, on the new stamp, writes once.
            val again = w.accept(ticked, at = w.stamp0)
            assertTrue("$label: $again", again is Accepted.Written)
            assertEquals(label, 1, w.steps().all().size)
        }
    }

    // ----- a death at each point -------------------------------------------------------------

    private enum class End {
        AS_BEFORE,
        AS_EDITED,
    }

    private class Died(
        val name: String,
        val end: End,
        /** What waits at the stamp the file has after the next start. */
        val waiting: Set<SuggestionItem>,
        val noes: Set<SuggestionItem>,
        val steps: Int,
        val build: World.(Preparation.Ready) -> Unit,
    )

    private fun overwrite(descriptor: ParcelFileDescriptor, bytes: ByteArray) {
        val channel = FileOutputStream(descriptor.fileDescriptor).channel
        channel.truncate(0)
        channel.write(ByteBuffer.wrap(bytes), 0)
        channel.force(true)
    }

    /** The process dies where [Died.name] says, in a write that Accept made for these items. */
    private val ticked = setOf(SuggestionItem.LYRICS, SuggestionItem.GENRE, SuggestionItem.BPM)
    private val noesOfTheRest = all - ticked - SuggestionItem.ALBUM
    private val albumWaits = setOf(SuggestionItem.ALBUM)

    /** The write up to the edit, the way MediaLibrary does it. */
    private fun World.edited(
        p: Preparation.Ready,
    ): Triple<WriteGuard, WriteGuard.Ticket, ParcelFileDescriptor> {
        val guard = guard()
        val descriptor = checkNotNull(phone.openWrite(uri))
        val ticket = checkNotNull(guard.begin(uri, descriptor, stamp0))
        p.result.edit(descriptor)
        ticket.edited(descriptor)
        return Triple(guard, ticket, descriptor)
    }

    private val deaths =
        listOf(
            Died("before the write began", End.AS_BEFORE, all, emptySet(), 0) { _ -> },
            Died("in the middle of the edit", End.AS_BEFORE, all, emptySet(), 0) { _ ->
                val descriptor = checkNotNull(phone.openWrite(uri))
                checkNotNull(guard().begin(uri, descriptor, stamp0))
                overwrite(descriptor, ByteArray(before.size / 2) { 7 })
                descriptor.close()
            },
            Died("after the edit, before the check", End.AS_BEFORE, all, emptySet(), 0) { p ->
                edited(p).third.close()
            },
            Died("after the check, before the step", End.AS_BEFORE, all, emptySet(), 0) { p ->
                val (guard, ticket, descriptor) = edited(p)
                val r = p.result
                check(
                    guard.checks(
                        ticket,
                        descriptor,
                        r.lyrics,
                        r.basic,
                        r.cover,
                        null,
                        null,
                        r.bpm,
                        r.names,
                        r.genres,
                        r.moods,
                    ),
                )
                descriptor.close()
            },
            Died(
                "in the step, its part stored and its row not",
                End.AS_BEFORE,
                all,
                emptySet(),
                0,
            ) { p ->
                val (_, ticket, descriptor) = edited(p)
                val dying = runCatching {
                    ticket.keepStep(uri, descriptor) { throw Error("killed") }
                }
                assertTrue("${dying.exceptionOrNull()}", dying.exceptionOrNull() is Error)
                descriptor.close()
            },
            Died(
                "after the step, rows consumed and noes given, before the stamp is known",
                End.AS_EDITED,
                albumWaits,
                noesOfTheRest,
                1,
            ) { p ->
                val (_, ticket, descriptor) = edited(p)
                checkNotNull(ticket.keepStep(uri, descriptor, p.result.alongsideStep))
                ticket.passed()
                descriptor.close()
            },
            Died(
                "after the stamp is known, before what waits has followed",
                End.AS_EDITED,
                albumWaits,
                noesOfTheRest,
                1,
            ) { p ->
                val (guard, ticket, descriptor) = edited(p)
                val step = checkNotNull(ticket.keepStep(uri, descriptor, p.result.alongsideStep))
                ticket.passed()
                descriptor.close()
                checkNotNull(guard.undo).stampAfter(step, stamp0)
                SongQueue(db).keep(uri, stamp0)
            },
            Died(
                "after what waits has followed, before the safety row went",
                End.AS_EDITED,
                albumWaits,
                noesOfTheRest,
                1,
            ) { p ->
                val old = stamp0
                val (guard, ticket, descriptor) = edited(p)
                checkNotNull(ticket.keepStep(uri, descriptor, p.result.alongsideStep))
                ticket.passed()
                descriptor.close()
                guard.follow(uri, old, stamp0)
            },
            Died(
                "the follow threw, a small row waits",
                End.AS_EDITED,
                albumWaits,
                noesOfTheRest,
                1,
            ) { p ->
                val throwing =
                    WriteGuard(
                        SafetyCopies(File(root, "safety")) { copyRoom },
                        SafetyRows(db),
                        ::inspectWithCore,
                        null,
                        active,
                        undo = undoStore(),
                        settled = settledFollow(db),
                        moved = { _, _, _ -> throw IllegalStateException("db") },
                    )
                runBlocking { library(throwing).write(listOf(p.result)) }
                assertEquals(1, SafetyRows(db).following().size)
            },
            Died(
                "the media index is late, the small row waits",
                End.AS_EDITED,
                albumWaits,
                noesOfTheRest,
                1,
            ) { p ->
                phone.frozen = stamp0
                assertEquals(
                    WriteResult.WRITTEN,
                    runBlocking { library().write(listOf(p.result)) }.results.getValue(uri),
                )
                assertEquals(1, SafetyRows(db).following().size)
            },
            Died(
                "after the write ended, before the bookkeeping of Accept",
                End.AS_EDITED,
                albumWaits,
                noesOfTheRest,
                1,
            ) { p ->
                assertEquals(
                    WriteResult.WRITTEN,
                    runBlocking { library().write(listOf(p.result)) }.results.getValue(uri),
                )
            },
        )

    @Test
    fun aDeathAtEachPointLeavesTheFileWhoseStepWasKeptAndTheSuggestionsOfAWriteThatWasNot() {
        for (case in deaths) {
            for (format in listOf(formats[0], formats[1])) {
                val w = World(format)
                val label = "${case.name} (${format.name})"
                w.seed()
                val album =
                    w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.ALBUM }
                w.suggestions.put(album.copy(kind = SuggestionKind.DIFFERS, ticked = false))
                val prepared =
                    runBlocking { w.accepting().prepare(w.song, w.stamp0, w.saw(ticked)) }
                        as Preparation.Ready
                case.build(w, prepared)
                // The next start: new objects over the same database and files, holding nothing.
                w.phone.frozen = null
                w.active = ActiveWrites()
                // The repair only asks for the grant: the visible pass of the start has taken it.
                w.phone.grantAtThePass(w.uri)
                runBlocking { w.guard().restoreInterrupted(w.phone) {} }
                w.undoStore().sweep(w.phone)
                if (case.end == End.AS_BEFORE) {
                    assertArrayEquals("$label: the file", w.before, w.file.readBytes())
                } else {
                    assertEquals("$label: the file holds the ticked", ticked, w.held())
                }
                assertEquals("$label: what waits", case.waiting, w.waiting(w.stamp0))
                assertEquals("$label: the noes", case.noes, w.noes())
                assertEquals("$label: undo steps", case.steps, w.steps().all().size)
                assertEquals("$label: parts", case.steps, w.parts().names().size)
                w.nothingLeftBehind(label)
                // What was not written waits and is the owner's again: a new tap writes it, once.
                if (case.end == End.AS_BEFORE) {
                    val again = w.accept(ticked)
                    assertTrue("$label: $again", again is Accepted.Written)
                    assertEquals("$label: written once", 1, w.steps().all().size)
                    assertEquals(ticked, w.held())
                }
            }
        }
    }

    // ----- "Decline all" (library-31) --------------------------------------------------------

    private fun assertNothingWritten(w: World, label: String) {
        assertArrayEquals("$label: the file", w.before, w.file.readBytes())
        assertEquals("$label: no step", 0, w.steps().all().size)
        assertEquals("$label: no part", emptyList<String>(), w.parts().names())
        assertEquals("$label: no request for write access", 0, w.phone.requests.size)
        assertEquals("$label: nothing opened for writing", 0, w.phone.writeOpens.size)
        assertNull("$label: no .lrc", w.phone.lrcText)
        assertEquals("$label: no .lrc made", 0, w.phone.lrcCreates)
        w.nothingLeftBehind(label)
    }

    private fun differs(w: World, vararg items: SuggestionItem) {
        for (item in items) {
            val row = w.suggestions.of(w.uri, w.stamp0).first { it.item == item }
            w.suggestions.put(row.copy(kind = SuggestionKind.DIFFERS, ticked = false))
        }
    }

    private fun pictureFiles(w: World) = File(w.root, "suggestions").list().orEmpty().toList()

    @Test
    fun declineAllMakesEveryLineTheOwnerSawANoDifferencesIncludedAndWritesNothing() {
        for (format in formats) {
            val w = World(format)
            val label = format.name
            SongQueue(w.db).enqueue("v", listOf(w.song), 1)
            SongQueue(w.db).markDone(w.song)
            w.seed()
            differs(w, SuggestionItem.ALBUM, SuggestionItem.YEAR)
            assertEquals("$label: a picture waits as a file", 1, pictureFiles(w).size)
            val rows = w.suggestions.of(w.uri, w.stamp0).associateBy { it.item }
            assertEquals(label, Accepted.AllDeclined(all, emptySet()), w.declineAll())
            assertEquals("$label: every item is a no", all, w.noes())
            assertEquals("$label: nothing waits", emptyList<Suggestion>(), w.suggestions.all(w.uri))
            for (item in all) {
                // A cover is declined by its picture's checksum, whatever its file is called.
                val value =
                    if (item == SuggestionItem.COVER) sha256(picture) else rows.getValue(item).after
                assertTrue(
                    "$label $item",
                    w.declined.isDeclined(w.uri, item, value, said.getValue(item)),
                )
                assertFalse(
                    "$label $item: only while the file says the same",
                    w.declined.isDeclined(w.uri, item, value, "not what it said"),
                )
            }
            assertEquals(
                "$label: the declined picture is no file",
                emptyList<String>(),
                pictureFiles(w),
            )
            assertNothingWritten(w, label)
            // No run: the song is not queued, its stamp is not touched.
            assertEquals(label, QueueState.DONE, SongQueue(w.db).state(w.song))
            assertEquals(label, emptySet<Uri>(), SongQueue(w.db).queuedUris())
            assertEquals(label, 0, w.extras.written.size)
            assertEquals(label, 0, w.newNames.size)
        }
    }

    @Test
    fun declineAllWorksInBothModesAndForAFileTheCoreDoesNotWrite() {
        for (mode in WriteMode.entries) {
            settingsStore(context).writeMode = mode
            val w = World(wav)
            w.seed()
            assertEquals("$mode", Accepted.AllDeclined(all, emptySet()), w.declineAll())
            assertEquals("$mode", all, w.noes())
            assertNothingWritten(w, "$mode")
        }
    }

    @Test
    fun declineAllLeavesARowThatWasNotOnTheCardAlone() {
        val w = World(formats[0])
        w.seed()
        val mood = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.MOOD }
        w.suggestions.remove(w.uri, w.stamp0, SuggestionItem.MOOD)
        val saw = w.saw()
        // The job found the mood while the card was open.
        w.suggestions.put(mood)
        assertEquals(
            Accepted.AllDeclined(all - SuggestionItem.MOOD, setOf(SuggestionItem.MOOD)),
            w.declineAll(saw = saw),
        )
        assertEquals(setOf(SuggestionItem.MOOD), w.waiting())
        assertEquals(all - SuggestionItem.MOOD, w.noes())
        assertNothingWritten(w, "not shown")
    }

    @Test
    fun declineAllTouchesOnlyTheRowsOfTheStampTheViewHolds() {
        val w = World(formats[0])
        w.seed()
        val genre = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.GENRE }
        val elsewhere = FileStamp(777, 7, 7)
        w.suggestions.remove(w.uri, w.stamp0, SuggestionItem.GENRE)
        w.suggestions.put(genre.copy(stamp = elsewhere))
        assertEquals(Accepted.AllDeclined(all - SuggestionItem.GENRE, emptySet()), w.declineAll())
        assertEquals(listOf(SuggestionItem.GENRE), w.suggestions.all(w.uri).map { it.item })
        assertEquals(all - SuggestionItem.GENRE, w.noes())
    }

    @Test
    fun declineAllWhoseCardIsNotWhatWaitsDeclinesNothingAndTheCardMustBeReadAgain() {
        // A row replaced by another value, a shown row that is gone, a cover replaced by another
        // picture of the same file name's place: each ends the tap with nothing declined.
        val replaced = World(formats[0])
        replaced.seed()
        val saw1 = replaced.saw()
        val genre =
            replaced.suggestions.of(replaced.uri, replaced.stamp0).first {
                it.item == SuggestionItem.GENRE
            }
        replaced.suggestions.put(genre.copy(after = "[\"Other\"]"))
        assertEquals(Accepted.CardChanged, replaced.declineAll(saw = saw1))
        assertEquals(emptySet<SuggestionItem>(), replaced.noes())
        assertEquals(all, replaced.waiting())
        assertEquals(1, pictureFiles(replaced).size)

        val gone = World(formats[0])
        gone.seed()
        val saw2 = gone.saw()
        gone.suggestions.remove(gone.uri, gone.stamp0, SuggestionItem.GENRE)
        assertEquals(Accepted.CardChanged, gone.declineAll(saw = saw2))
        assertEquals(emptySet<SuggestionItem>(), gone.noes())
        assertEquals(all - SuggestionItem.GENRE, gone.waiting())

        val cover = World(formats[0])
        cover.seed()
        val saw3 = cover.saw()
        val row =
            cover.suggestions.of(cover.uri, cover.stamp0).first { it.item == SuggestionItem.COVER }
        cover.suggestions.put(row, picture + byteArrayOf(9))
        assertEquals(Accepted.CardChanged, cover.declineAll(saw = saw3))
        assertEquals(emptySet<SuggestionItem>(), cover.noes())
        assertEquals(all, cover.waiting())
        assertEquals("the newer picture is kept", 1, pictureFiles(cover).size)
    }

    @Test
    fun declineAllWhoseRowIsReplacedBetweenTheLookAndTheClaimDeclinesNothing() {
        val w = World(formats[0])
        w.seed()
        val saw = w.saw()
        val row = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.BPM }
        val result = runBlocking {
            w.accepting(
                    held = { u, block ->
                        w.suggestions.put(row.copy(after = "130"))
                        w.active.whileIdle(u, block)
                    },
                )
                .declineAll(w.song, w.stamp0, saw)
        }
        assertEquals(Accepted.CardChanged, result)
        assertEquals(emptySet<SuggestionItem>(), w.noes())
        assertEquals(all, w.waiting())
        assertEquals(
            "the newer row",
            "130",
            w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.BPM }.after,
        )
        assertEquals(1, pictureFiles(w).size)
    }

    @Test
    fun declineAllWhileAWriteOrAnUndoHoldsTheSongIsBusyAndDeclinesNothing() {
        val a = World(formats[0])
        a.seed()
        assertTrue(a.active.claimWrite(a.uri))
        assertEquals(Accepted.Busy, a.declineAll())
        assertEquals(emptySet<SuggestionItem>(), a.noes())
        assertEquals(all, a.waiting())
        a.active.releaseWrite(a.uri)
        assertTrue(a.declineAll() is Accepted.AllDeclined)
        val b = World(formats[0])
        b.seed()
        assertTrue(b.active.claimUndo(b.uri))
        assertEquals(Accepted.Busy, b.declineAll())
        assertEquals(emptySet<SuggestionItem>(), b.noes())
        assertEquals(all, b.waiting())
    }

    @Test
    fun declineAllFromAViewBehindTheAppsOwnWriteDeclinesNothingAndDropsNothing() {
        val w = World(formats[0])
        w.seed()
        val seen = w.stamp0
        val card = w.saw()
        w.phone.generation++
        val now = w.stamp0
        Suggestions.moveRows(w.db, w.uri, seen, now)
        assertEquals(Accepted.Behind, w.declineAll(at = seen, saw = card))
        assertEquals(all, w.waiting(now))
        assertEquals(emptySet<SuggestionItem>(), w.noes())
    }

    @Test
    fun declineAllOfAFileChangedFromOutsideDeclinesNothingAndTheViewsRowsGo() {
        val w = World(formats[0])
        w.seed()
        w.declined.decline(w.uri, SuggestionItem.GENRE, "x", "said")
        val seen = w.stamp0
        val card = w.saw()
        w.file.appendBytes(byteArrayOf(0))
        w.phone.generation++
        assertEquals(Accepted.Changed, w.declineAll(at = seen, saw = card))
        assertEquals(emptyList<Suggestion>(), w.suggestions.all(w.uri))
        // Only the owner's earlier no is there.
        assertEquals(setOf(SuggestionItem.GENRE), w.noes())
        assertTrue(w.declined.isDeclined(w.uri, SuggestionItem.GENRE, "x", "said"))
    }

    @Test
    fun declineAllOfAFileThatIsGoneIsToldAndNothingIsDroppedOrDeclined() {
        val w = World(formats[0])
        w.seed()
        val seen = w.stamp0
        val card = w.saw()
        w.file.delete()
        assertEquals(Accepted.Gone, w.declineAll(at = seen, saw = card))
        assertEquals(all, w.waiting(seen))
        assertEquals(emptySet<SuggestionItem>(), w.noes())
    }

    @Test
    fun aSecondDeclineAllFindsNothingWaiting() {
        val w = World(formats[0])
        w.seed()
        val card = w.saw()
        assertTrue(w.declineAll(saw = card) is Accepted.AllDeclined)
        assertEquals(Accepted.NothingWaiting, w.declineAll(saw = card))
        assertEquals(all, w.noes())
    }

    @Test
    fun declineAllThatTheDatabaseCannotKeepDeclinesNothingAndLosesNothing() {
        val w = World(formats[0])
        w.seed()
        w.db.writableDatabase.execSQL(
            "CREATE TRIGGER no_room BEFORE INSERT ON declined BEGIN SELECT RAISE(ABORT, 'no room'); END",
        )
        assertEquals(Accepted.NoRoom, w.declineAll())
        assertEquals(all, w.waiting())
        assertEquals(1, pictureFiles(w).size)
        w.db.writableDatabase.execSQL("DROP TRIGGER no_room")
        assertEquals(emptySet<SuggestionItem>(), w.noes())
        assertTrue(w.declineAll() is Accepted.AllDeclined)
    }

    @Test
    fun aNoTakesWhatTheRowSaidWhenNoRowOfTheIndexIsForTheStamp() {
        val w = World(formats[0])
        w.seed()
        // The index row is for another stamp: the file's own value is not known here.
        w.index.put(w.indexRow().copy(stamp = FileStamp(1, 2, 3)))
        assertTrue(w.declineAll() is Accepted.AllDeclined)
        for (item in all) {
            assertTrue("$item", w.declined.holds(w.uri, item, said.getValue(item)))
            assertFalse("$item", w.declined.holds(w.uri, item, "other"))
        }
    }

    @Test
    fun afterDeclineAllEveryItemIsSettledAndOnlyAChangeOfThatItemEndsIt() {
        val w = World(formats[0])
        w.seed()
        assertTrue(w.declineAll() is Accepted.AllDeclined)
        val settled =
            ng.tshia.tiggidytaggidy.pipeline.SettledItems(w.suggestions, w.declined, w.index::get)
        for (item in all) assertTrue("$item", settled.isThere(w.uri, w.stamp0, item))
        // Somebody changes the album in the file (and nothing else): only that no is over.
        w.index.put(w.indexRow().copy(album = "Somebody's Album"))
        for (item in all - SuggestionItem.ALBUM) assertTrue(
            "$item",
            settled.isThere(w.uri, w.stamp0, item),
        )
        assertFalse(settled.isThere(w.uri, w.stamp0, SuggestionItem.ALBUM))
    }

    // ----- a follow that waits is settled by the tap itself ----------------------------------

    /**
     * The app's own write moved the file on and the media index showed it late: a small row waits.
     */
    private fun lateFollow(w: World): FileStamp {
        val seen = w.stamp0
        w.phone.generation++
        val rows = SafetyRows(w.db)
        val id = rows.begin(w.uri, "", seen)
        rows.pend(id, w.uri, sha256(w.file.readBytes()))
        return seen
    }

    @Test
    fun aPendingFollowThatCanBeSettledIsSettledByTheTapAndTheTapGoesOn() {
        // The view holds the stamp the file has; its rows are still at the one before.
        val a = World(formats[0])
        a.seed()
        val cardA = a.saw()
        val seenA = lateFollow(a)
        val resultA = a.accept(at = a.stamp0, saw = cardA)
        assertTrue("$resultA", resultA is Accepted.Written)
        assertEquals(emptyList<Any>(), SafetyRows(a.db).following())
        assertEquals(1, a.steps().all().size)
        assertEquals(emptySet<SuggestionItem>(), a.waiting(seenA))

        val b = World(formats[0])
        b.seed()
        val cardB = b.saw()
        lateFollow(b)
        assertEquals(
            Accepted.AllDeclined(all, emptySet()),
            b.declineAll(at = b.stamp0, saw = cardB),
        )
        assertEquals(emptyList<Any>(), SafetyRows(b.db).following())
        assertEquals(all, b.noes())
        assertNothingWritten(b, "settled by the decline")
    }

    @Test
    fun aPendingFollowSettledByTheTapLeavesAViewThatIsBehindBehindWithTheRowsAtTheStampNow() {
        for (tap in listOf("accept", "decline")) {
            val w = World(formats[0])
            w.seed()
            val card = w.saw()
            val seen = lateFollow(w)
            val result =
                if (tap == "accept") w.accept(at = seen, saw = card)
                else w.declineAll(at = seen, saw = card)
            assertEquals(tap, Accepted.Behind, result)
            assertEquals(tap, emptyList<Any>(), SafetyRows(w.db).following())
            assertEquals(tap, all, w.waiting(w.stamp0))
            assertEquals(tap, emptySet<SuggestionItem>(), w.noes())
            assertEquals(tap, 0, w.steps().all().size)
            assertEquals(tap, 0, w.phone.writeOpens.size)
        }
    }

    @Test
    fun aPendingFollowThatStillWaitsIsBehindForAcceptAndDeclineAll() {
        for (tap in listOf("accept", "decline")) {
            // The settling does not work now ...
            val broken = World(formats[0])
            broken.seed()
            val cardBroken = broken.saw()
            lateFollow(broken)
            broken.settleFails = true
            val a =
                if (tap == "accept") broken.accept(at = broken.stamp0, saw = cardBroken)
                else broken.declineAll(at = broken.stamp0, saw = cardBroken)
            assertEquals("$tap: settling fails", Accepted.Behind, a)
            assertEquals("$tap", 1, SafetyRows(broken.db).following().size)
            assertEquals("$tap", emptySet<SuggestionItem>(), broken.noes())
            assertEquals("$tap", 0, broken.phone.writeOpens.size)
            // ... or the index still shows the stamp of the row: nothing to follow yet.
            val late = World(formats[0])
            late.seed()
            val cardLate = late.saw()
            val rows = SafetyRows(late.db)
            val id = rows.begin(late.uri, "", late.stamp0)
            rows.pend(id, late.uri, sha256(late.file.readBytes()))
            val b =
                if (tap == "accept") late.accept(saw = cardLate)
                else late.declineAll(saw = cardLate)
            assertEquals("$tap: not yet", Accepted.Behind, b)
            assertEquals("$tap", 1, SafetyRows(late.db).following().size)
            assertEquals("$tap", all, late.waiting())
        }
    }

    @Test
    fun aPendingFollowIsNotSettledWhileAWriteHoldsTheSongAndTheTapIsBusy() {
        for (tap in listOf("accept", "decline")) {
            val w = World(formats[0])
            w.seed()
            val card = w.saw()
            lateFollow(w)
            assertTrue(w.active.claimWrite(w.uri))
            val result =
                if (tap == "accept") w.accept(at = w.stamp0, saw = card)
                else w.declineAll(at = w.stamp0, saw = card)
            assertEquals(tap, Accepted.Busy, result)
            assertEquals(tap, 1, SafetyRows(w.db).following().size)
            assertEquals(tap, emptySet<SuggestionItem>(), w.noes())
        }
    }

    @Test
    fun aCoverThatWasAcceptedOrDeclinedByAcceptLeavesNoPictureFileBehind() {
        for (ticked in listOf(all, setOf(SuggestionItem.LYRICS))) {
            val w = World(formats[0])
            w.seed()
            assertEquals(1, pictureFiles(w).size)
            assertTrue(w.accept(ticked) is Accepted.Written)
            assertEquals("$ticked", emptyList<String>(), pictureFiles(w))
        }
        // The cover waits when it was not shown (not declined, not consumed): its file stays.
        val kept = World(formats[0])
        kept.seed()
        val saw = kept.saw(setOf(SuggestionItem.LYRICS))
        val noCover =
            Saw(saw.keys - SuggestionItem.COVER, saw.ticked, saw.touched - SuggestionItem.COVER)
        assertTrue(kept.accept(saw = noCover) is Accepted.Written)
        assertEquals(1, pictureFiles(kept).size)
        assertEquals(setOf(SuggestionItem.COVER), kept.waiting())
    }

    // ----- library-32: what "Accept all" asks of the tap ---------------------------------------

    @Test
    fun theEarlyBehindAndNothingWaitingAnswersReadTheIndexAgain() {
        // A view behind the app's own write: Behind, and the index is read again for the song.
        val a = World(formats[0])
        a.seed()
        val seen = a.stamp0
        val card = a.saw()
        a.phone.generation++
        Suggestions.moveRows(a.db, a.uri, seen, a.stamp0)
        assertEquals(Accepted.Behind, a.accept(at = seen))
        assertEquals("accept, behind", 1, a.reindexed)
        assertEquals(Accepted.Behind, a.declineAll(at = seen, saw = card))
        assertEquals("decline all, behind", 2, a.reindexed)
        // A second tap after the first: nothing waits, and the index is read again.
        val b = World(formats[0])
        b.seed()
        val first = b.stamp0
        val bCard = b.saw()
        assertTrue(b.accept(at = first) is Accepted.Written)
        assertEquals(1, b.reindexed)
        assertEquals(Accepted.NothingWaiting, b.accept(at = first))
        assertEquals("accept, nothing waiting", 2, b.reindexed)
        assertEquals(Accepted.NothingWaiting, b.declineAll(at = first, saw = bCard))
        assertEquals("decline all, nothing waiting", 3, b.reindexed)
    }

    @Test
    fun aPendingFollowThatStillWaitsReadsTheIndexAgainToo() {
        val w = World(formats[0])
        w.seed()
        val seen = w.stamp0
        val card = w.saw()
        w.phone.generation++
        val rows = SafetyRows(w.db)
        val id = rows.begin(w.uri, "", seen)
        rows.pend(id, w.uri, sha256(w.file.readBytes()))
        w.settleFails = true
        assertEquals(Accepted.Behind, w.accept(at = seen))
        assertEquals(1, w.reindexed)
        assertEquals(Accepted.Behind, w.declineAll(at = seen, saw = card))
        assertEquals(2, w.reindexed)
    }

    @Test
    fun aBusySongIsNotReadAgainByTheEarlyAnswers() {
        val w = World(formats[0])
        w.seed()
        val card = w.saw()
        assertTrue(w.active.claimWrite(w.uri))
        assertEquals(Accepted.Busy, w.declineAll(saw = card))
        assertEquals(0, w.reindexed)
    }

    @Test
    fun aTapThatNeverTakesADifferenceRefusesACardThatTicksOne() {
        val w = World(formats[0])
        w.seed()
        // The year differs from what the file says, and somebody ticked it.
        val row = w.suggestions.of(w.uri, w.stamp0).first { it.item == SuggestionItem.YEAR }
        w.suggestions.put(row.copy(kind = SuggestionKind.DIFFERS, ticked = true))
        val ticked = setOf(SuggestionItem.YEAR, SuggestionItem.LYRICS)
        val card = w.saw(ticked)
        val never = Saw(card.keys, card.ticked, card.touched, card.own, withoutDiffers = true)
        assertEquals(Accepted.CardChanged, w.accept(saw = never))
        assertEquals(all, w.waiting())
        assertEquals(0, w.phone.writeOpens.size)
        assertEquals(emptySet<SuggestionItem>(), w.noes())
        // Without the rule the same card is written, the difference included.
        assertTrue(w.accept(saw = card) is Accepted.Written)
    }

    @Test
    fun theStepOfAWriteCarriesTheRunItIsGiven() {
        for (format in listOf(formats[0], formats[1], wav)) {
            val w = World(format)
            w.seed(codec = codecOf(format))
            w.steps().nextRun()
            val saw = w.saw(if (format === wav) setOf(SuggestionItem.LYRICS) else null)
            val result = runBlocking { w.accepting().accept(w.song, w.stamp0, saw, 9L) }
            assertTrue(
                "${format.name}: $result",
                result is Accepted.Written || result is Accepted.LrcOnly,
            )
            assertEquals(format.name, listOf(9L), w.steps().all().map { it.run })
        }
    }
}
