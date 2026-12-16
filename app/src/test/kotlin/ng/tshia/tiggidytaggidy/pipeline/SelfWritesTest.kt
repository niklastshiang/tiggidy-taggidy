package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.CoverNotes
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The gate in front of the app's own writes (SPEC-suggestions 5, pipeline-26): the mode is asked at
 * the moment of the write; in the manual mode nothing reaches the library and the plan is kept as
 * suggestions, item by item.
 */
@RunWith(RobolectricTestRunner::class)
class SelfWritesTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val dir by lazy { File(folder.root, "suggestions") }
    private val suggestions by lazy { Suggestions(db, dir) }
    private val declined = Declined(db)
    private val stamp = FileStamp(10, 20, 30)
    private val song = Song(TestRows.uri(1), "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private var row: IndexedSong? = null
    private var mode = WriteMode.MANUAL
    private var stampNow: FileStamp? = stamp

    private val calls = mutableListOf<String>()

    private val library =
        object : Library {
            override fun openForReading(song: Song): OpenedSong {
                calls += "open"
                val now = checkNotNull(stampNow) { "gone" }
                val file = folder.newFile()
                return OpenedSong(
                    song,
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
                    now,
                )
            }

            override suspend fun write(batch: List<SongResult>): WriteOutcome {
                calls += "write"
                return WriteOutcome(batch.associate { it.song.uri to WriteResult.WRITTEN })
            }
        }

    private val gate by lazy {
        GatedLibrary(library, { mode }, SuggestionPlans(suggestions, declined) { row })
    }

    @After fun tearDown() = db.close()

    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(null, "two"))
    private val picture = byteArrayOf(1, 2, 3, 4)

    private fun everything(stamp: FileStamp = this.stamp) =
        SongResult(
            song,
            stamp,
            { error("an edit must never run in the manual mode") },
            lrc = "[00:01.00]one\ntwo",
            lyrics = lines,
            basic = BasicTags("Title", "Artist", "Album", 1999u.toUShort(), 7u),
            cover = picture,
            bpm = 128u,
            names = NewNames("Title", null),
            genres = listOf("Hardstyle", "Rawstyle"),
            moods = listOf("energetic"),
            sources =
                mapOf(
                    SuggestionItem.LYRICS to "lrclib",
                    SuggestionItem.COVER to "cover_archive",
                    SuggestionItem.NAME to "cleaning",
                ),
        )

    private fun write(result: SongResult) = runBlocking { gate.write(listOf(result)) }

    @Test
    fun theAutomaticModeGivesTheBatchToTheLibraryAsItIs() {
        mode = WriteMode.AUTOMATIC
        val outcome = write(everything())
        assertEquals(listOf("write"), calls)
        assertEquals(WriteResult.WRITTEN, outcome.outcome.results.getValue(song.uri))
        assertEquals(emptySet<Uri>(), outcome.stored)
        assertEquals(emptyList<Any>(), suggestions.all(song.uri))
    }

    @Test
    fun theManualModeNeverWritesAndKeepsEveryItemAsASuggestion() {
        val outcome = write(everything())
        // Only read, for the stamp: once by the gate, once inside the store's transaction; no
        // write, no request for write access (SPEC-suggestions, "Review of phase 2, races", 3).
        assertEquals(listOf("open", "open"), calls)
        assertEquals(setOf(song.uri), outcome.stored)
        assertEquals(
            listOf(
                SuggestionItem.NAME,
                SuggestionItem.ALBUM,
                SuggestionItem.YEAR,
                SuggestionItem.TRACK,
                SuggestionItem.COVER,
                SuggestionItem.LYRICS,
                SuggestionItem.GENRE,
                SuggestionItem.MOOD,
                SuggestionItem.BPM,
            ),
            suggestions.of(song.uri, stamp).map { it.item },
        )
        assertTrue(suggestions.of(song.uri, stamp).all { it.ticked && it.stamp == stamp })
    }

    @Test
    fun theSuggestionsHoldEverythingTheWriteWouldHaveCarried() {
        write(everything())
        val kept = suggestions.of(song.uri, stamp)
        val planned = SuggestionPlans.plannedOf(kept) { suggestions.cover(it) }
        assertEquals(lines, planned.lines)
        assertEquals("[00:01.00]one\ntwo", planned.lrc)
        assertEquals(BasicTags("Title", "Artist", "Album", 1999u.toUShort(), 7u), planned.basic)
        assertArrayEquals(picture, planned.cover)
        assertEquals(128u, planned.bpm)
        assertEquals(NewNames("Title", null), planned.names)
        assertEquals(listOf("Hardstyle", "Rawstyle"), planned.genres)
        assertEquals(listOf("energetic"), planned.moods)
        assertEquals("lrclib", kept.single { it.item == SuggestionItem.LYRICS }.source)
        assertEquals("cleaning", kept.single { it.item == SuggestionItem.NAME }.source)
        assertNull(kept.single { it.item == SuggestionItem.BPM }.source)
    }

    private val album = listOf(TestRows.uri(2), TestRows.uri(3))

    private fun withCover(notes: CoverNotes?) =
        SongResult(
            song,
            stamp,
            {},
            basic = BasicTags(null, null, "Album", null, null),
            cover = picture,
            coverNotes = notes,
        )

    /** What the automatic write hands to the library, which then tells the extras. */
    private fun handedOver(result: SongResult): CoverNotes? {
        mode = WriteMode.AUTOMATIC
        val seen = mutableListOf<CoverNotes?>()
        val spy =
            GatedLibrary(
                object : Library by library {
                    override suspend fun write(batch: List<SongResult>): WriteOutcome {
                        batch.forEach { seen += it.coverNotes }
                        return library.write(batch)
                    }
                },
                { mode },
                SuggestionPlans(suggestions, declined) { row },
            )
        runBlocking { spy.write(listOf(result)) }
        mode = WriteMode.MANUAL
        return seen.single()
    }

    private fun assertSameAsAutomatic(notes: CoverNotes) {
        val result = withCover(notes)
        val automatic = handedOver(result)
        write(result)
        val planned =
            SuggestionPlans.plannedOf(suggestions.of(song.uri, stamp)) { suggestions.cover(it) }
        assertEquals(automatic, planned.coverNotes)
        val found = planned.extrasFound()
        assertEquals(notes.replaced, found.replaced)
        assertEquals(notes.standIn, found.standIn)
        assertEquals(notes.album, found.album)
        assertArrayEquals(picture, found.cover)
    }

    @Test
    fun theBookkeepingOfAReplacedCoverIsKeptAsTheAutomaticWriteHasIt() =
        assertSameAsAutomatic(CoverNotes("release-1", null, album))

    @Test
    fun theBookkeepingOfAStandInIsKeptAsTheAutomaticWriteHasIt() =
        assertSameAsAutomatic(CoverNotes(null, "release-2", album))

    @Test
    fun aCoverWithoutNotesComesBackWithoutAndANewPlanTakesTheOldNotesAway() {
        write(withCover(CoverNotes("release-1", null, album)))
        write(withCover(null))
        val planned =
            SuggestionPlans.plannedOf(suggestions.of(song.uri, stamp)) { suggestions.cover(it) }
        assertNull(planned.coverNotes)
        assertEquals(emptyList<Uri>(), planned.extrasFound().album)
    }

    @Test
    fun theNotesGoAlongWhenTheFileGetsANewStamp() {
        write(withCover(CoverNotes("release-1", null, album)))
        val later = FileStamp(11, 21, 31)
        suggestions.follow(song.uri, stamp, later)
        val planned =
            SuggestionPlans.plannedOf(suggestions.of(song.uri, later)) { suggestions.cover(it) }
        assertEquals(CoverNotes("release-1", null, album), planned.coverNotes)
    }

    @Test
    fun nameFillsAndTheBasicTagsOfAFileComeBackAsBasic() {
        val result = SongResult(song, stamp, {}, basic = BasicTags("T", "A", null, null, null))
        write(result)
        val planned =
            SuggestionPlans.plannedOf(suggestions.of(song.uri, stamp)) { suggestions.cover(it) }
        assertEquals(BasicTags("T", "A", null, null, null), planned.basic)
        assertNull(planned.names)
        assertNull(planned.lines)
        assertNull(planned.cover)
    }

    @Test
    fun anItemTheFileLacksFillsAndOneThatIsThereMends() {
        row = TestRows.complete(1).copy(stamp = stamp, album = "Old", year = null, genre = "Rock")
        write(everything())
        val kinds = suggestions.of(song.uri, stamp).associate { it.item to it.kind }
        assertEquals(SuggestionKind.MENDS, kinds[SuggestionItem.ALBUM])
        assertEquals(SuggestionKind.FILLS, kinds[SuggestionItem.YEAR])
        assertEquals(SuggestionKind.MENDS, kinds[SuggestionItem.GENRE])
        // The name is mended by the cleaning, whatever the file says.
        assertEquals(SuggestionKind.MENDS, kinds[SuggestionItem.NAME])
        val album = suggestions.of(song.uri, stamp).single { it.item == SuggestionItem.ALBUM }
        assertEquals("Old", album.before)
        assertEquals("Album", album.after)
    }

    @Test
    fun theFilesFactsOfAnotherStampAreNotTakenForTheBefore() {
        row = TestRows.complete(1).copy(stamp = stamp.copy(size = 99), album = "Old")
        write(everything())
        val album = suggestions.of(song.uri, stamp).single { it.item == SuggestionItem.ALBUM }
        assertNull(album.before)
        assertEquals(SuggestionKind.FILLS, album.kind)
        row = row?.copy(lyrics = LyricsStatus.NONE)
    }

    @Test
    fun aFileThatChangedOrIsGoneKeepsNothingAndIsToldSo() {
        val changed = write(everything(stamp = stamp.copy(size = 11)))
        assertEquals(WriteResult.CHANGED, changed.outcome.results.getValue(song.uri))
        assertEquals(emptySet<Uri>(), changed.stored)
        stampNow = null
        val gone = write(everything())
        assertEquals(WriteResult.GONE, gone.outcome.results.getValue(song.uri))
        assertEquals(emptyList<Any>(), suggestions.all(song.uri))
    }

    @Test
    fun aPlanThatCannotBeKeptLeavesTheSongForALaterRun() {
        db.writableDatabase.execSQL("DROP TABLE suggestions")
        val outcome = write(everything())
        assertEquals(WriteResult.NO_ROOM, outcome.outcome.results.getValue(song.uri))
        assertEquals(emptySet<Uri>(), outcome.stored)
        assertEquals(emptyList<String>(), dir.listFiles().orEmpty().map { it.name })
    }

    @Test
    fun theModeIsReadAtTheMomentOfEveryWrite() {
        mode = WriteMode.AUTOMATIC
        write(everything())
        mode = WriteMode.MANUAL
        write(everything())
        mode = WriteMode.AUTOMATIC
        write(everything())
        // The manual write reads twice: the gate's look and the one inside the store's transaction.
        assertEquals(listOf("write", "open", "open", "write"), calls)
    }

    @Test
    fun theOwnersTapsAreNotThingsTheGateKeeps() {
        assertThrows(IllegalArgumentException::class.java) {
            write(SongResult(song, stamp, {}, explicit = true))
        }
    }

    @Test
    fun whatTheOwnerDeclinedForThisFileIsNotKeptAgainAndAnotherValueIs() {
        row = TestRows.complete(1).copy(stamp = stamp, album = "Old")
        declined.decline(song.uri, SuggestionItem.ALBUM, "Album", "Old")
        write(everything())
        assertFalse(suggestions.has(song.uri, stamp, SuggestionItem.ALBUM))
        assertTrue(suggestions.has(song.uri, stamp, SuggestionItem.YEAR))
        // The cover is declined by its picture's checksum, whatever its file is called.
        write(SongResult(song, stamp, {}, basic = BasicTags(null, null, "Other", null, null)))
        assertEquals(
            "Other",
            suggestions.of(song.uri, stamp).single { it.item == SuggestionItem.ALBUM }.after,
        )
    }

    @Test
    fun theNameKeptSinceRelease5HoldsAgainstEveryNameSuggestion() {
        row = TestRows.complete(1).copy(stamp = stamp, title = "T", artist = "A")
        declined.decline(song.uri, SuggestionItem.NAME, null, Declined.nameSaid("T", "A"))
        write(SongResult(song, stamp, {}, names = NewNames("T2", null)))
        assertFalse(suggestions.has(song.uri, stamp, SuggestionItem.NAME))
        // The file says another name now: the no is over.
        row = row?.copy(title = "T3")
        write(SongResult(song, stamp, {}, names = NewNames("T2", null)))
        assertTrue(suggestions.has(song.uri, stamp, SuggestionItem.NAME))
    }

    @Test
    fun aNewPlanTakesTheItemsItHasAndLeavesTheOthersOfTheSong() {
        write(SongResult(song, stamp, {}, bpm = 100u))
        write(SongResult(song, stamp, {}, basic = BasicTags(null, null, "A", null, null)))
        write(SongResult(song, stamp, {}, bpm = 120u))
        val kept = suggestions.of(song.uri, stamp)
        assertEquals(listOf(SuggestionItem.ALBUM, SuggestionItem.BPM), kept.map { it.item })
        assertEquals("120", kept.single { it.item == SuggestionItem.BPM }.after)
    }
}
