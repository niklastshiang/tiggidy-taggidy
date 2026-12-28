package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.settings.onAtFirst
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The cleaning of title and artist in the job (SPEC-names 5, 10, 11), on the core's `clean_names`:
 * the lookups get the clean name, the song gets one write, and the app's own write of a name starts
 * no second one.
 */
@RunWith(RobolectricTestRunner::class)
class PipelineNamesTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "names-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: PipelineMemory
    private val before = FileStamp(10, 20, 30)
    private val after = FileStamp(11, 21, 31)
    private val song =
        Song(Uri.parse("content://media/external/audio/media/7"), "Download/", "a.mp3", "", 1, 1)
    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_000u, "two"))
    private val clean = NewNames("Song", "Band")

    private var title: String? = "Band - Song (Official Video)"
    private var artist: String? = "Band - Topic"
    private var bar = BarItem.entries.filter { it.onAtFirst }.toSet()
    private var lyricsWanted = true
    private var answer: LookupResult = LookupResult.Answer(Found.NotFound)
    private val queries = mutableListOf<Pair<String?, String?>>()

    /** A library whose write gives the file the names of the edit, as the real one does. */
    private inner class Files : Library {
        var stamp = before
        var result = WriteResult.WRITTEN
        val batches = mutableListOf<SongResult>()

        override fun openForReading(song: Song): OpenedSong {
            val file = File(folder.root, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return OpenedSong(song, descriptor, stamp)
        }

        override suspend fun write(batch: List<SongResult>): WriteOutcome {
            batches += batch
            if (result != WriteResult.WRITTEN) return WriteOutcome(mapOf(song.uri to result))
            batch.single().names?.let {
                title = it.title ?: title
                artist = it.artist ?: artist
            }
            stamp = after
            return WriteOutcome(mapOf(song.uri to result), after = mapOf(song.uri to after))
        }
    }

    private inner class Extras : SongExtras {
        val names = mutableListOf<NewNames?>()
        val written = mutableListOf<Pair<FileStamp, FileStamp?>>()

        override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?): PendingExtras? {
            this.names += names
            return null
        }

        override fun written(
            song: Song,
            before: FileStamp,
            after: FileStamp?,
            found: ExtrasFound.Write?,
        ) {
            written += before to after
        }
    }

    private lateinit var files: Files
    private var extras: Extras? = Extras()

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = PipelineMemory(db)
        files = Files()
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun process() = runBlocking {
        Pipeline(
                gated(files),
                { title, artist, _, _, _ ->
                    queries += title to artist
                    answer
                },
                memory,
                readTags = {
                    SongTags(title, artist, null, null, 200_000u, LyricsState(null, null, false))
                },
                today = { 20_000 },
                lyricsWanted = { lyricsWanted },
                extras = extras,
                cleaning = NameCleaning({ bar }),
            )
            .process(song)
    }

    @Test
    fun theLookupsGetTheCleanNameAndTheSongGetsOneWriteWithItsLyrics() {
        answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        assertEquals(listOf<Pair<String?, String?>>("Song" to "Band"), queries)
        assertEquals(listOf<NewNames?>(clean), extras?.names)
        val write = files.batches.single()
        assertEquals(clean, write.names)
        assertEquals(lines, write.lyrics)
        assertEquals(listOf(before to after), extras?.written)
    }

    @Test
    fun aNameAloneIsWrittenAndWhatIsRememberedGoesAlong() {
        assertEquals(SinkResult.SKIPPED, process())
        val write = files.batches.single()
        assertEquals(clean, write.names)
        assertNull(write.lyrics)
        assertEquals(Memory.NoLyrics(1u, 20_000), memory.recall(song.uri, after))
        assertEquals(listOf(before to after), extras?.written)
    }

    @Test
    fun aGoodNameIsLeftAlone() {
        title = "Song (Official Anthem)"
        artist = "Band"
        answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        assertEquals(listOf<Pair<String?, String?>>("Song (Official Anthem)" to "Band"), queries)
        assertNull(files.batches.single().names)
        assertEquals(listOf<NewNames?>(null), extras?.names)
        // Without anything found, such a song is not written at all.
        answer = LookupResult.Answer(Found.NotFound)
        files.stamp = FileStamp(1, 2, 3)
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(1, files.batches.size)
    }

    @Test
    fun onlyANameOnTheBarIsCleaned() {
        bar = bar - BarItem.ARTIST
        process()
        assertEquals(listOf<Pair<String?, String?>>("Song" to "Band - Topic"), queries)
        assertEquals(NewNames("Song", null), files.batches.single().names)
    }

    @Test
    fun withTheArtistAloneOnTheBarTheTitleStays() {
        bar = bar - BarItem.TITLE
        process()
        val junk = "Band - Song (Official Video)"
        assertEquals(listOf<Pair<String?, String?>>(junk to "Band"), queries)
        assertEquals(NewNames(null, "Band"), files.batches.single().names)
    }

    @Test
    fun withNeitherOnTheBarNoNameIsTouched() {
        bar = bar - BarItem.TITLE - BarItem.ARTIST
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(listOf(title to artist), queries)
        assertEquals(emptyList<SongResult>(), files.batches)
    }

    @Test
    fun withTheLyricsOffTheBarAndNoOtherWorkTheNameIsStillCleaned() {
        lyricsWanted = false
        extras = null
        process()
        assertEquals(emptyList<Pair<String?, String?>>(), queries)
        assertEquals(clean, files.batches.single().names)
    }

    @Test
    fun nothingFoundUnderTheOldNameIsAskedAgainWithTheNewOne() {
        memory.remember(song.uri, before, Memory.NoLyrics(2u, 20_000))
        answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        assertEquals(listOf<Pair<String?, String?>>("Song" to "Band"), queries)
        assertEquals(lines, files.batches.single().lyrics)
    }

    @Test
    fun nothingFoundForAGoodNameIsNotAskedAgainTheSameDay() {
        title = "Song"
        artist = "Band"
        memory.remember(song.uri, before, Memory.NoLyrics(1u, 20_000))
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(emptyList<Pair<String?, String?>>(), queries)
    }

    /** SPEC-names 10: the app's own write of a name starts work once, and not in a circle. */
    @Test
    fun theAppsOwnWriteOfANameStartsNoSecondOne() {
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals("Song" to "Band", title to artist)
        repeat(3) { assertEquals(SinkResult.SKIPPED, process()) }
        assertEquals(1, files.batches.size)
        // Nothing was found with the clean name: that is remembered, and not asked again today.
        assertEquals(1, queries.size)
        assertEquals(Memory.NoLyrics(1u, 20_000), memory.recall(song.uri, after))
    }

    /** SPEC-names 11: after an undo the old name is back, and it is not cleaned again. */
    @Test
    fun aSongWhoseWriteWasTakenBackKeepsItsName() {
        memory.rememberTakenBack(song.uri, before)
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(emptyList<SongResult>(), files.batches)
        assertEquals(emptyList<Pair<String?, String?>>(), queries)
    }

    @Test
    fun aNameThatCannotBeWrittenLeavesTheSongAloneUntilItChanges() {
        files.result = WriteResult.UNSUPPORTED
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Failed, memory.recall(song.uri, before))
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(1, files.batches.size)
    }

    private fun due(leftAlone: (Uri, FileStamp) -> Boolean = { _, _ -> false }): List<Uri> {
        val rows =
            listOf(
                TestRows.complete(1),
                TestRows.complete(2).copy(title = "Song [HD]"),
                TestRows.complete(3).copy(artist = "Band - Topic"),
                TestRows.bare(4),
            )
        return NamesDue(NameCleaning({ bar }), { rows }, leftAlone).songs()
    }

    @Test
    fun theSongsWhoseNameWouldBeCleanedAreDue() {
        assertEquals(listOf(TestRows.uri(2), TestRows.uri(3)), due())
        bar = bar - BarItem.ARTIST
        assertEquals(listOf(TestRows.uri(2)), due())
        bar = bar - BarItem.TITLE
        assertEquals(emptyList<Uri>(), due())
    }

    @Test
    fun aSongTheJobLeavesAloneIsNotDueForItsName() {
        assertEquals(listOf(TestRows.uri(3)), due { uri, _ -> uri == TestRows.uri(2) })
    }
}
