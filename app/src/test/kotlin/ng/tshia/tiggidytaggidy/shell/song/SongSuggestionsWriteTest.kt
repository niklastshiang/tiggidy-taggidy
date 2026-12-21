package ng.tshia.tiggidytaggidy.shell.song

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.ImageBitmap
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.Edition
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Suggestion as Heard
import ng.tshia.tiggidytaggidy.core.SuggestionKind as HeardKind
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.core.readSongDetails
import ng.tshia.tiggidytaggidy.core.writeBasicTags
import ng.tshia.tiggidytaggidy.core.writeGenre
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.CoverNotes
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LrcFile
import ng.tshia.tiggidytaggidy.library.LrcPlacement
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.QueueDatabase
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
import ng.tshia.tiggidytaggidy.library.inspectWithCore
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.pipeline.Differs
import ng.tshia.tiggidytaggidy.pipeline.ExtrasFound
import ng.tshia.tiggidytaggidy.pipeline.NameDiffers
import ng.tshia.tiggidytaggidy.pipeline.NewName
import ng.tshia.tiggidytaggidy.pipeline.PendingExtras
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.SongExtras
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.pipeline.TagDiffers
import ng.tshia.tiggidytaggidy.pipeline.ownersItemsEnd
import ng.tshia.tiggidytaggidy.pipeline.settledFollow
import ng.tshia.tiggidytaggidy.pipeline.undoFollow
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.owner.AcceptSuggestions
import ng.tshia.tiggidytaggidy.shell.owner.Accepted
import ng.tshia.tiggidytaggidy.shell.owner.ChangedPart
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import ng.tshia.tiggidytaggidy.shell.owner.OwnersWrite
import ng.tshia.tiggidytaggidy.shell.owner.memoriesFollow
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.songsWithSuggestions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The song view's controller over the real [AcceptSuggestions], a real FLAC file, the real guard,
 * undo and index bookkeeping (app-shell-74): the owner's own changes in the same write, a card
 * partly ticked, a card that changed meanwhile, "Decline all", leaving during a write, a file
 * changed from outside, and a name that differs. The card's look is in the other tests.
 */
@RunWith(RobolectricTestRunner::class)
class SongSuggestionsWriteTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val dbName = "song-write-${System.nanoTime()}.db"
    private val db = QueueDatabase(context, dbName)
    private val root by lazy { folder.newFolder() }
    private val file by lazy { File(root, "song.flac") }
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val song by lazy { Song(uri, "Music/", file.name, "audio/flac", 1, 1) }

    private val job = SupervisorJob()

    @After
    fun tearDown() {
        runBlocking { withTimeout(60_000) { controller.tapJob?.join() } }
        // The controller's own coroutines end before the database goes.
        runBlocking { job.cancelAndJoin() }
        db.close()
        context.deleteDatabase(dbName)
    }

    /** The phone: one file whose stamp moves with every write that closes its descriptor. */
    private class Phone(val song: File) : MediaFiles {
        var generation = 1L
        private var opens = 0L
        var onOpenWrite: () -> Unit = {}

        override fun stamp(uri: Uri): FileStamp? =
            song.takeIf { it.exists() }?.let { FileStamp(it.length(), 1, generation) }

        override fun canSee() = true

        override fun openRead(uri: Uri): ParcelFileDescriptor =
            ParcelFileDescriptor.open(song, ParcelFileDescriptor.MODE_READ_ONLY)

        override fun requestWriteAccess(uris: List<Uri>) = Unit

        override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = uris.toSet()

        override fun openWrite(uri: Uri): ParcelFileDescriptor? {
            onOpenWrite()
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

        override fun findLrc(placement: LrcPlacement): LrcFile? = null

        override fun createLrc(placement: LrcPlacement, text: String): Uri? = null

        override fun updateLrc(uri: Uri, text: String) = Unit

        override fun readLrc(uri: Uri): String? = null

        override fun deleteLrc(uri: Uri) = Unit
    }

    /** No extras of its own; the write's follow of the identity is what the job's extras do. */
    private class NoExtras(
        private val followed: (Uri, FileStamp, FileStamp) -> Unit = { _, _, _ -> },
    ) : SongExtras {
        override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?): PendingExtras? =
            null

        override fun written(
            song: Song,
            before: FileStamp,
            after: FileStamp?,
            found: ExtrasFound.Write?,
        ) {
            if (after != null) followed(song.uri, before, after)
        }
    }

    private val phone by lazy { Phone(file) }
    private val active = ActiveWrites()
    private val suggestions by lazy { Suggestions(db, File(root, "suggestions")) }
    private val declined = Declined(db)
    private val memory = PipelineMemory(db)
    private val index = SongIndex(db)
    private val identities = IdentityMemory(db)
    private val differs by lazy {
        Differs(
            NameDiffers(identities, suggestions, declined, index::get) { index.all() },
            TagDiffers(identities, suggestions, declined, GenreMoodMemory(db), index::get) {
                index.all()
            },
        )
    }
    private val steps = UndoSteps(db)
    private val newNames = mutableListOf<Pair<Song, FileStamp>>()
    private val kept = mutableListOf<OwnersChoice>()
    private var reindexed = 0

    @Before
    fun build() {
        file.writeBytes(minimalFlacBytes())
        SongQueue(db).enqueue("v", listOf(song), 1)
        SongQueue(db).markDone(song)
    }

    private fun stamp() = checkNotNull(phone.stamp(uri))

    private fun guard() =
        WriteGuard(
            SafetyCopies(File(root, "safety")) { Long.MAX_VALUE },
            SafetyRows(db),
            { inspectWithCore(it) },
            null,
            active,
            undo = UndoStore(UndoParts(File(root, "undo")) { Long.MAX_VALUE }, steps),
            settled = settledFollow(db),
            moved = { u, b, a -> Suggestions.moveRows(db, u, b, a) },
        )

    private fun owners() =
        OwnersWrite(
            object : CoverArchive {
                override fun front(groupId: String, releaseId: String) = FrontResult.NoneThere

                override fun small(groupId: String) = FrontResult.NoneThere
            },
            current = { null },
            keepBefore = { _, _ -> },
            remember = { _, _, _ -> },
            rememberTempo = { _, _, _ -> },
            write = { error("Accept writes through the library") },
            follow = memoriesFollow(db),
            prepare = { it },
            newName = { s, a -> newNames += s to a },
            ended = ownersItemsEnd(db),
        )

    private var signals = 0

    private val accepting by lazy {
        AcceptSuggestions(
            MediaLibrary(phone, SongQueue(db), guard(), settle = {}),
            suggestions,
            index::get,
            memory,
            NoExtras { u, b, a -> identities.follow(u, b, a) },
            { false },
            // The real new-name step, as the song view wires it (it resets the count of failed
            // further LRCLIB requests); the pair is noted too.
            { s, a ->
                newNames += s to a
                NewName(memory, identities, CoverMemory(db), GenreMoodMemory(db), {}, {})
                    .written(s, a)
            },
            {
                reindexed++
                index.put(rowFromFile())
            },
            { active.hasUri(it) },
            { u, block -> active.whileIdle(u, block) },
            { SafetyRows(db).following(it).isNotEmpty() },
            memoriesFollow(db),
            owners(),
            Dispatchers.IO,
            settle = { u -> guard().settlePending(u, phone) },
        )
    }

    /** What the index would say after the file was read again. */
    private fun rowFromFile(): IndexedSong {
        val d =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
                readSongDetails(it.fd)
            }
        return TestRows.bare(1)
            .copy(
                uri = uri,
                stamp = stamp(),
                displayName = file.name,
                title = d.tags.title,
                artist = d.tags.artist,
                album = d.tags.album,
                year = d.year,
                trackNumber = d.trackNumber,
                genre = d.genre,
                mood = d.mood,
                bpm = d.bpm,
                cover = CoverInfo(300u, 300u, "image/jpeg"),
                lyrics = LyricsStatus.NONE,
                file = FileFacts(Codec.FLAC, 128u, 44_100u, null, 2u.toUByte()),
            )
    }

    private fun details() =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
            readSongDetails(it.fd)
        }

    private var named = false

    /** What the job would have kept in the manual mode, and a year that differs. */
    private fun seed(onlyNameDiffers: Boolean = false) {
        index.put(
            rowFromFile()
                .copy(title = "Old Title", artist = "Old Artist", genre = "Old Genre", bpm = 100u),
        )
        if (onlyNameDiffers) return
        val result =
            SongResult(
                song,
                stamp(),
                {},
                lrc = null,
                lyrics = null,
                basic = null,
                cover = null,
                bpm = 128u,
                names = NewNames("Clean Title", "Clean Artist"),
                genres = listOf("Hardstyle"),
                moods = listOf("energetic"),
                sources = emptyMap(),
                coverNotes = null as CoverNotes?,
            )
        SuggestionPlans(suggestions, declined, index::get).store(result)
        suggestions.put(
            Suggestion(
                uri,
                stamp(),
                SuggestionItem.YEAR,
                SuggestionKind.DIFFERS,
                "1990",
                "2016",
                "musicbrainz",
                false,
            ),
        )
    }

    /** Called every time the card's rows are read; a test makes the reading wait here. */
    @Volatile private var rowsGate: () -> Unit = {}

    private val controller by lazy {
        SongController(
            scope = CoroutineScope(Dispatchers.Unconfined + job),
            io = Dispatchers.IO,
            uri = uri,
            sources = SongSources(index::get, { song }, { false }, { SettingsSnapshot() }),
            builder = SongStateBuilder { _: Uri, _: FileStamp -> Memory.New },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song) = null
                },
            decode = { _, _ -> ImageBitmap(1, 1) },
            retry = {},
            keep = { choice, _ -> kept += choice },
            desk =
                suggestionDesk(
                        suggestions,
                        lazy { accepting },
                        sync = { differs.sync(it) },
                        signal = { signals++ },
                    )
                    .let { real ->
                        SuggestionDesk(
                            rows = { u, s ->
                                rowsGate()
                                real.rows(u, s)
                            },
                            keyOf = real.keyOf,
                            picture = real.picture,
                            accept = real.accept,
                            declineAll = real.declineAll,
                            sync = real.sync,
                        )
                    },
        )
    }

    private fun <T> waitFor(what: () -> kotlinx.coroutines.flow.Flow<T>, until: (T) -> Boolean) =
        runBlocking {
            withTimeout(60_000) { what().first(until) }
        }

    /** The view is open and shows the card. */
    private fun open(): SuggestionCard {
        controller.show(1080)
        return waitFor({ controller.suggestions }) { it != null && it.lines.isNotEmpty() }!!
    }

    /** A tap has ended: the card tells it. */
    private fun ended(): Accepted {
        val note =
            waitFor({ controller.suggestions }) { it != null && !it.working && it.note != null }!!
                .note!!
        // The end of the tap itself, not only of its card: what runs after the note is done too.
        runBlocking { withTimeout(60_000) { controller.tapJob?.join() } }
        return note
    }

    private fun read(title: String) {
        waitFor({ controller.state }) { it?.heading == title }
    }

    @Test
    fun ownChangesGoWithTheTickedLinesAsOneWriteAndOneStepAndTheFileIsReadAgain() {
        seed()
        open()
        controller.setTempo(TempoChoice(100).doubled()!!)
        controller.setExplicit(true)
        controller.accept(1080)
        val result = ended()
        assertTrue("§result", result is Accepted.Written)
        assertEquals(
            setOf(ChangedPart.MARKED_EXPLICIT, ChangedPart.BPM),
            (result as Accepted.Written).own.toSet(),
        )
        val d = details()
        assertEquals("Clean Title", d.tags.title)
        assertEquals("Hardstyle", d.genre)
        assertEquals("energetic", d.mood)
        // His own tempo, not the suggested 128.
        assertEquals(200u, d.bpm)
        assertEquals(1, steps.all().size)
        // The year only differed and was not touched: it waits, the file keeps its own.
        assertEquals(
            setOf(SuggestionItem.YEAR),
            suggestions.of(uri, stamp()).map { it.item }.toSet(),
        )
        read("Clean Title")
        assertEquals(
            listOf(SuggestionItem.YEAR),
            controller.suggestions.value!!.lines.map { it.item },
        )
        // Taken along: nothing is written again on leaving.
        controller.leave()
        assertEquals(emptyList<OwnersChoice>(), kept)
        assertTrue(reindexed >= 1)
    }

    @Test
    fun aLineThatIsUntickedIsDeclinedAndNotWritten() {
        seed()
        open()
        controller.tick(SuggestionItem.GENRE, false)
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        val d = details()
        assertEquals("Clean Title", d.tags.title)
        assertTrue(d.genre != "Hardstyle")
        assertTrue(declined.holds(uri, SuggestionItem.GENRE, null))
        assertEquals(1, steps.all().size)
        assertEquals(
            setOf(SuggestionItem.YEAR),
            suggestions.of(uri, stamp()).map { it.item }.toSet(),
        )
    }

    @Test
    fun aCardThatChangedMeanwhileIsReadAgainAndNothingIsWritten() {
        seed()
        open()
        controller.tick(SuggestionItem.GENRE, false)
        // A shown line has another value now.
        suggestions.put(
            Suggestion(
                uri,
                stamp(),
                SuggestionItem.BPM,
                SuggestionKind.MENDS,
                "100",
                "130",
                "measured",
                true,
            ),
        )
        val before = file.readBytes()
        controller.accept(1080)
        assertEquals(Accepted.CardChanged, ended())
        assertTrue(before.contentEquals(file.readBytes()))
        assertEquals(0, steps.all().size)
        // The card is read again after the tap.
        val card =
            waitFor({ controller.suggestions }) {
                it?.lines?.firstOrNull { l -> l.item == SuggestionItem.BPM }?.after ==
                    Said.Words("130")
            }!!
        assertEquals(
            "130",
            card.lines
                .first { it.item == SuggestionItem.BPM }
                .after
                .let { (it as Said.Words).text },
        )
        // The owner's tick stays where the line is the same.
        assertTrue(!card.isTicked(card.lines.first { it.item == SuggestionItem.GENRE }))
    }

    @Test
    fun aSuggestionFoundWhileTheViewIsOpenWaitsAndIsNotTaken() {
        seed()
        open()
        suggestions.put(
            Suggestion(
                uri,
                stamp(),
                SuggestionItem.ALBUM,
                SuggestionKind.FILLS,
                null,
                "Album",
                "musicbrainz",
                true,
            ),
        )
        controller.accept(1080)
        val result = ended() as Accepted.Written
        assertTrue(SuggestionItem.ALBUM in result.waiting)
        assertTrue(details().tags.album != "Album")
        assertTrue(SuggestionItem.ALBUM in suggestions.of(uri, stamp()).map { it.item })
    }

    @Test
    fun declineAllMakesNoesWritesNothingAndLeavesTheOwnersChanges() {
        seed()
        open()
        controller.setTempo(TempoChoice(100).doubled()!!)
        val before = file.readBytes()
        controller.declineAll(1080)
        assertTrue(ended() is Accepted.AllDeclined)
        assertTrue(before.contentEquals(file.readBytes()))
        assertEquals(0, steps.all().size)
        assertEquals(emptyList<Suggestion>(), suggestions.of(uri, stamp()))
        assertTrue(declined.holds(uri, SuggestionItem.NAME, null))
        // The list reads again: the answered suggestions no longer count there. (Nothing is
        // queued.)
        assertEquals(1, signals)
        controller.leave()
        assertEquals(listOf(OwnersChoice(bpm = 200u)), kept)
    }

    @Test
    fun leavingDuringTheWriteDoesNotCancelItAndTheOwnersChangesAreNotWrittenTwice() {
        seed()
        open()
        controller.setTempo(TempoChoice(100).doubled()!!)
        phone.onOpenWrite = { controller.leave() }
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        assertEquals(200u, details().bpm)
        assertEquals("Clean Title", details().tags.title)
        assertEquals(1, steps.all().size)
        assertEquals(emptyList<OwnersChoice>(), kept)
    }

    @Test
    fun aFileChangedFromOutsideIsNotWrittenOverAndItsRowsGo() {
        seed()
        open()
        phone.generation++
        controller.accept(1080)
        val result = ended()
        assertEquals(Accepted.Changed, result)
        assertEquals(emptyList<Suggestion>(), suggestions.all(uri))
        assertEquals(0, steps.all().size)
        assertTrue(details().tags.title != "Clean Title")
    }

    @Test
    fun aNameThatDiffersIsAcceptedByTickingItAndStartsTheLookupsOfTheNewName() {
        index.put(rowFromFile().copy(title = "Band", artist = "Song"))
        identities.remember(
            uri,
            stamp(),
            Recalled.NotFound(1u, 20_000, Heard("Song", "Band", HeardKind.SWAPPED)),
        )
        val differs = NameDiffers(identities, suggestions, declined, index::get) { index.all() }
        differs.sync(uri)
        assertEquals(setOf(uri), songsWithSuggestions(index.all(), suggestions))
        val card = open()
        assertEquals(listOf(SuggestionItem.NAME), card.lines.map { it.item })
        // Not ticked by itself: nothing to accept until the owner ticks it.
        assertTrue(!card.canAccept)
        controller.tick(SuggestionItem.NAME, true)
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        assertEquals("Song", details().tags.title)
        assertEquals("Band", details().tags.artist)
        assertEquals(1, newNames.size)
        assertEquals(emptySet<Uri>(), songsWithSuggestions(index.all(), suggestions))
        assertEquals(1, steps.all().size)
    }

    private fun furtherFailureCount(): Int =
        db.readableDatabase
            .rawQuery("SELECT later_failures FROM pipeline WHERE uri = ?", arrayOf(uri.toString()))
            .use { if (it.moveToFirst()) it.getInt(0) else -1 }

    private fun twoDaysCounted() {
        memory.beginAttempt(uri, stamp())
        memory.countFurtherFailure(uri, stamp(), 20_000L)
        memory.countFurtherFailure(uri, stamp(), 20_001L)
        memory.endAttempt(uri)
        assertEquals(2, furtherFailureCount())
    }

    @Test
    fun anAcceptedTitleOrArtistStartsTheCountOfFailedFurtherRequestsOver() {
        index.put(rowFromFile().copy(title = "Band", artist = "Song"))
        identities.remember(
            uri,
            stamp(),
            Recalled.NotFound(1u, 20_000, Heard("Song", "Band", HeardKind.SWAPPED)),
        )
        Differs(
                NameDiffers(identities, suggestions, declined, index::get) { index.all() },
                TagDiffers(identities, suggestions, declined, GenreMoodMemory(db), index::get) {
                    index.all()
                },
            )
            .sync(uri)
        twoDaysCounted()
        open()
        controller.tick(SuggestionItem.NAME, true)
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        // The count moved to the stamp after the write and was reset there, day included.
        assertEquals(0, furtherFailureCount())
        beginAndCount(stamp(), expected = 0)
    }

    @Test
    fun anAcceptedSuggestionThatIsNoNameKeepsTheCountAtTheStampAfterTheWrite() {
        fileWithBasicTags()
        suggestions.put(differing(SuggestionItem.YEAR, "2016", "1990"))
        twoDaysCounted()
        open()
        controller.tick(SuggestionItem.YEAR, true)
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        assertEquals(2016.toUShort(), details().year)
        assertEquals(2, furtherFailureCount())
        // The row is at the new stamp and the day moved along: the same day counts nothing.
        memory.beginAttempt(uri, stamp())
        assertEquals(null, memory.countFurtherFailure(uri, stamp(), 20_001L))
    }

    private fun beginAndCount(at: FileStamp, expected: Int) {
        memory.beginAttempt(uri, at)
        // A day that was counted before: after the reset it counts again, as the first.
        assertEquals(expected, memory.countFurtherFailure(uri, at, 20_001L))
    }

    /** The file has the album "LP", 1990 and track 5 before the owner ticks what differs. */
    private fun fileWithBasicTags() {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE).use {
            writeBasicTags(it.fd, BasicTags(null, null, "LP", 1990u, 5u))
        }
        index.put(rowFromFile())
    }

    private fun differing(item: SuggestionItem, after: String, before: String) =
        Suggestion(
            uri,
            stamp(),
            item,
            SuggestionKind.DIFFERS,
            before,
            after,
            "musicbrainz",
            false,
        )

    @Test
    fun aYearAndATrackThatDifferAreWrittenInPlaceOfTheOnesThereWhenTicked() {
        fileWithBasicTags()
        suggestions.put(differing(SuggestionItem.YEAR, "2016", "1990"))
        suggestions.put(differing(SuggestionItem.TRACK, "3", "5"))
        val card = open()
        assertTrue(!card.canAccept)
        controller.tick(SuggestionItem.YEAR, true)
        controller.tick(SuggestionItem.TRACK, true)
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        val d = details()
        assertEquals(2016.toUShort(), d.year)
        assertEquals(3u, d.trackNumber)
        // What was not ticked stays as it was.
        assertEquals("LP", d.tags.album)
        assertEquals(1, steps.all().size)
        assertEquals(emptyList<Suggestion>(), suggestions.all(uri))
    }

    /** MusicBrainz knows the song on "LP" too, of 2016 and its track 3. */
    private fun rememberedOnLp() {
        val identity =
            Identity(
                "r",
                "Title",
                "Artist",
                Release("x", "g", "LP", 2016u, 3u),
                Via.TEXT,
                emptyList(),
                editions = listOf(Edition(2016u, 3u, false)),
            )
        identities.remember(uri, stamp(), Recalled.Found(identity))
        assertTrue(differs.sync(uri))
    }

    /**
     * The desk's sync is the real one here: the song view judges again at every build, so a year
     * accepted comes back only if the app's own write brings it back (CLAUDE.md, "Triggers").
     */
    @Test
    fun aTickedYearIsNotBroughtBackByTheJudgingAfterTheWriteAndTheOtherDifferenceStaysOnce() {
        fileWithBasicTags()
        rememberedOnLp()
        assertEquals(
            setOf(SuggestionItem.YEAR, SuggestionItem.TRACK),
            suggestions.all(uri).map { it.item }.toSet(),
        )
        open()
        controller.tick(SuggestionItem.YEAR, true)
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        assertEquals(2016.toUShort(), details().year)
        // The build after the write reads the card with a real judging first.
        val card =
            waitFor({ controller.suggestions }) {
                it != null && it.lines.map { l -> l.item } == listOf(SuggestionItem.TRACK)
            }!!
        assertEquals(stamp(), card.stamp)
        assertTrue(identities.recall(uri, stamp()) is Recalled.Found)
        assertEquals(false, differs.sync(uri))
        val rows = suggestions.all(uri)
        assertEquals(listOf(SuggestionItem.TRACK), rows.map { it.item })
        assertEquals(listOf(stamp()), rows.map { it.stamp })
        assertEquals(1, steps.all().size)
    }

    private fun taker() =
        UndoTaker(
            phone,
            steps,
            UndoParts(File(root, "undo")) { Long.MAX_VALUE },
            SafetyCopies(File(root, "safety")) { Long.MAX_VALUE },
            SafetyRows(db),
            SongQueue(db),
            active,
            settle = {},
            takingBack = memory::rememberTakingBack,
            moved = undoFollow(db),
        )

    /** The same for the name that differs, through the real undo and the real judging. */
    @Test
    fun aNameAcceptedAndTakenBackByTheRealUndoIsNotOfferedAgain() {
        index.put(rowFromFile().copy(title = "Band", artist = "Song"))
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE).use {
            ng.tshia.tiggidytaggidy.core.writeNames(it.fd, "Band", "Song")
        }
        index.put(rowFromFile())
        identities.remember(
            uri,
            stamp(),
            Recalled.NotFound(1u, 20_000, Heard("Song", "Band", HeardKind.SWAPPED)),
        )
        val names = NameDiffers(identities, suggestions, declined, index::get) { index.all() }
        names.sync(uri)
        open()
        controller.tick(SuggestionItem.NAME, true)
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        assertEquals("Song", details().tags.title)
        index.put(rowFromFile())
        assertEquals(TakeBackResult.TAKEN_BACK, runBlocking { taker().takeBack(song) }.result)
        assertEquals("Band", details().tags.title)
        index.put(rowFromFile())
        names.sync(uri)
        assertTrue(
            "the name taken back is offered again",
            suggestions.all(uri).none { it.item == SuggestionItem.NAME },
        )
    }

    /**
     * The same for the genre. Protected twice: the genre memory is marked written by the accept,
     * and the answer holds: this test is not red without the answer.
     */
    @Test
    fun aGenreAcceptedAndTakenBackByTheRealUndoIsNotOfferedAgainButAnotherGenreIs() {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE).use {
            writeGenre(it.fd, listOf("Shoegaze"))
        }
        index.put(rowFromFile())
        val genres = GenreMoodMemory(db)
        genres.remember(
            uri,
            stamp(),
            genre = Field.found(listOf("Dream Pop"), GenreSource.MUSICBRAINZ),
        )
        assertTrue(differs.sync(uri))
        open()
        controller.tick(SuggestionItem.GENRE, true)
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        assertEquals("Dream Pop", details().genre)
        index.put(rowFromFile())
        assertEquals(TakeBackResult.TAKEN_BACK, runBlocking { taker().takeBack(song) }.result)
        assertEquals("Shoegaze", details().genre)
        index.put(rowFromFile())
        differs.sync(uri)
        differs.syncAll()
        assertTrue(
            "the genre taken back is offered again",
            suggestions.all(uri).none { it.item == SuggestionItem.GENRE },
        )
        genres.remember(
            uri,
            stamp(),
            genre = Field.found(listOf("Slowcore"), GenreSource.MUSICBRAINZ),
        )
        differs.sync(uri)
        assertEquals(
            1,
            suggestions.all(uri).count { it.item == SuggestionItem.GENRE },
        )
    }

    /**
     * identify-19 end to end (owner, 2026-12-18, "2. nein, nicht vorschlagen"): the year the owner
     * ticked is written, the real undo gives the file's own year back, and the real judging does
     * not offer the same year again; another year for the same file is not the one he said no to.
     */
    @Test
    fun aYearAcceptedAndTakenBackByTheRealUndoIsNotOfferedAgainButAnotherYearIs() {
        fileWithBasicTags()
        rememberedOnLp()
        open()
        controller.tick(SuggestionItem.YEAR, true)
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        assertEquals(2016.toUShort(), details().year)
        index.put(rowFromFile())
        assertEquals(TakeBackResult.TAKEN_BACK, runBlocking { taker().takeBack(song) }.result)
        assertEquals(1990.toUShort(), details().year)
        index.put(rowFromFile())
        differs.sync(uri)
        differs.syncAll()
        assertTrue(
            "the year taken back is offered again",
            suggestions.all(uri).none { it.item == SuggestionItem.YEAR },
        )
        // MusicBrainz now says another year: the owner said no to 2016, not to every year.
        identities.remember(
            uri,
            stamp(),
            Recalled.Found(
                Identity(
                    "r",
                    "Title",
                    "Artist",
                    Release("x", "g", "LP", 2020u, 3u),
                    Via.TEXT,
                    emptyList(),
                    editions = listOf(Edition(2020u, 3u, false)),
                ),
            ),
        )
        differs.sync(uri)
        assertEquals(
            listOf("2020"),
            suggestions.all(uri).filter { it.item == SuggestionItem.YEAR }.map { it.after },
        )
    }

    @Test
    fun anAlbumThatDiffersIsWrittenInPlaceOfTheOneThere() {
        fileWithBasicTags()
        suggestions.put(differing(SuggestionItem.ALBUM, "Other LP", "LP"))
        open()
        controller.tick(SuggestionItem.ALBUM, true)
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        val d = details()
        assertEquals("Other LP", d.tags.album)
        assertEquals(1990.toUShort(), d.year)
        assertEquals(5u, d.trackNumber)
    }

    /**
     * The genre MusicBrainz gave (kept beside the file's own precise one) is written in place of
     * the file's when ticked, and the judging after the write does not bring it back (CLAUDE.md,
     * "Triggers"): the memory still holds it, and the file says it now.
     */
    @Test
    fun aGenreThatDiffersIsWrittenInPlaceOfTheOneThereWhenTickedAndDoesNotComeBack() {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE).use {
            writeGenre(it.fd, listOf("Shoegaze"))
        }
        index.put(rowFromFile())
        GenreMoodMemory(db)
            .remember(
                uri,
                stamp(),
                genre = Field.found(listOf("Dream Pop"), GenreSource.MUSICBRAINZ),
            )
        assertTrue(differs.sync(uri))
        assertEquals(listOf(SuggestionItem.GENRE), suggestions.all(uri).map { it.item })
        val card = open()
        assertTrue(!card.canAccept)
        controller.tick(SuggestionItem.GENRE, true)
        controller.accept(1080)
        assertTrue(ended() is Accepted.Written)
        assertEquals("Dream Pop", details().genre)
        waitFor({ controller.suggestions }) { it != null && it.lines.isEmpty() }
        assertEquals(false, differs.sync(uri))
        assertEquals(emptyList<Suggestion>(), suggestions.all(uri))
        assertEquals(1, steps.all().size)
    }

    @Test
    fun theViewShowsTheNewStateOnlyWithTheCardThatGoesWithIt() {
        seed()
        open()
        val reading = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        rowsGate = {
            reading.countDown()
            assertTrue("released", release.await(30, java.util.concurrent.TimeUnit.SECONDS))
        }
        controller.setTempo(TempoChoice(100).doubled()!!)
        controller.accept(1080)
        ended()
        // The build after the write is at the point of reading the card's rows: the state it made
        // is not shown yet, so the card of the old file never stands beside the new file's state.
        assertTrue("reading", reading.await(30, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals("Old Title", controller.state.value?.heading)
        release.countDown()
        read("Clean Title")
        assertEquals(
            listOf(SuggestionItem.YEAR),
            controller.suggestions.value!!.lines.map { it.item },
        )
    }
}
