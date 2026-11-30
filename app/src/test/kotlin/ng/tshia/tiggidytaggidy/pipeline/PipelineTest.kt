package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.Step
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.instrumentalLrc
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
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

private val STAMP = FileStamp(10, 20, 30)
private const val DAY = 20_000L

private class FakeLibrary(private val folder: File) : Library {
    var openFails = false
    var outcome = WriteResult.WRITTEN
    var opened = 0
    val batches = mutableListOf<List<SongResult>>()

    override fun openForReading(song: Song): OpenedSong {
        opened++
        check(!openFails) { "gone: ${song.uri}" }
        val file = File(folder, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return OpenedSong(song, descriptor, STAMP)
    }

    override suspend fun write(batch: List<SongResult>): WriteOutcome {
        batches += batch
        return WriteOutcome(mapOf(batch.single().song.uri to outcome))
    }
}

private class FakeLookup : Lookup {
    var answer: LookupResult = LookupResult.Answer(Found.NotFound)
    val asked = mutableListOf<List<Any?>>()

    override fun lookup(
        title: String?,
        artist: String?,
        album: String?,
        durationMs: Long,
    ): LookupResult {
        asked += listOf(title, artist, album, durationMs)
        return answer
    }
}

@RunWith(RobolectricTestRunner::class)
class PipelineTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "pipeline-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: PipelineMemory
    private lateinit var library: FakeLibrary
    private val lrclib = FakeLookup()
    private var today = DAY
    private var tagsRead = 0
    private var tags = tags()
    private var tagsFail: TagsException? = null

    private val song =
        Song(
            Uri.parse("content://media/external/audio/media/7"),
            "Download/",
            "a.mp3",
            "audio/mpeg",
            1,
            1,
        )
    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(null, "two"))

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = PipelineMemory(db)
        library = FakeLibrary(folder.root)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun tags(
        title: String? = "Title",
        artist: String? = "Artist",
        synced: List<TimedLine>? = null,
        plain: String? = null,
    ) = SongTags(title, artist, "Album", 183_400u, LyricsState(synced, plain, false))

    private fun pipeline(decide: ((ng.tshia.tiggidytaggidy.core.SongFacts) -> Step)? = null) =
        if (decide == null) {
            Pipeline(library, lrclib, memory, ::readTags, { today })
        } else {
            Pipeline(library, lrclib, memory, ::readTags, { today }, decide)
        }

    private fun readTags(fd: Int): SongTags {
        assertTrue(fd >= 0)
        tagsRead++
        tagsFail?.let { throw it }
        return tags
    }

    private fun process(decide: ((ng.tshia.tiggidytaggidy.core.SongFacts) -> Step)? = null) =
        runBlocking {
            pipeline(decide).process(song)
        }

    private fun remembered() = memory.recall(song.uri, STAMP)

    @Test
    fun syncedLyricsFromLrclibAreWrittenAtOnce() {
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        assertEquals(listOf(listOf("Title", "Artist", "Album", 183_400L)), lrclib.asked)
        val written = library.batches.single().single()
        assertEquals(song, written.song)
        assertEquals(STAMP, written.stamp)
        assertEquals(formatLrc(lines), written.lrc)
        assertEquals(Memory.New, remembered())
    }

    @Test
    fun anInstrumentalSongGetsTheMarker() {
        lrclib.answer = LookupResult.Answer(Found.Instrumental)
        assertEquals(SinkResult.DONE, process())
        assertEquals(instrumentalLrc(), library.batches.single().single().lrc)
    }

    @Test
    fun aDoneSongIsNeitherLookedUpNorWrittenAndItsMemoryIsDropped() {
        memory.remember(song.uri, STAMP, Memory.NoLyrics(1u, DAY - 100))
        tags = tags(synced = lines)
        assertEquals(SinkResult.DONE, process())
        assertEquals(emptyList<Any>(), lrclib.asked)
        assertEquals(emptyList<Any>(), library.batches)
        assertEquals(Memory.New, remembered())
    }

    @Test
    fun plainLyricsMakeTheSongWaitForAlignmentWithoutStoppingTheRun() {
        lrclib.answer = LookupResult.Answer(Found.Plain("from lrclib"))
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Waiting("from lrclib"), remembered())
        assertEquals(emptyList<Any>(), library.batches)
    }

    @Test
    fun theSongsOwnPlainTextIsAlignedWhenLrclibHasNoSyncedLyrics() {
        tags = tags(plain = "own words")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Waiting("own words"), remembered())
    }

    @Test
    fun aWaitingSongIsNotLookedUpAgain() {
        memory.remember(song.uri, STAMP, Memory.Waiting("kept"))
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(emptyList<Any>(), lrclib.asked)
        assertEquals(Memory.Waiting("kept"), remembered())
    }

    @Test
    fun nothingFoundIsAskedAgainAfterSevenThenThirtyDaysThenNever() {
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.NoLyrics(1u, DAY), remembered())

        today = DAY + 6
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(1, lrclib.asked.size)

        today = DAY + 7
        process()
        assertEquals(2, lrclib.asked.size)
        assertEquals(Memory.NoLyrics(2u, DAY + 7), remembered())

        today = DAY + 37
        process()
        assertEquals(3, lrclib.asked.size)
        assertEquals(Memory.NoLyrics(3u, DAY + 37), remembered())

        today = DAY + 10_000
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(3, lrclib.asked.size)
    }

    @Test
    fun tryLaterEndsTheRunAndRemembersNothing() {
        lrclib.answer = LookupResult.TryLater("429 Too Many Requests")
        assertEquals(SinkResult.NOT_READY, process())
        assertEquals(Memory.New, remembered())
    }

    @Test
    fun withoutTitleOrArtistLrclibIsNotAsked() {
        tags = tags(artist = " ")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(emptyList<Any>(), lrclib.asked)
        assertEquals(Memory.NoLyrics(1u, DAY), remembered())
    }

    @Test
    fun aNoQueryAnswerCountsAsNotAskable() {
        lrclib.answer = LookupResult.NoQuery
        tags = tags(plain = "own words")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Waiting("own words"), remembered())
    }

    @Test
    fun aSongThatCannotBeOpenedIsSkipped() {
        library.openFails = true
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(0, tagsRead)
    }

    @Test
    fun anUnreadableSongIsRememberedAsFailedAndNotReadAgain() {
        tagsFail = TagsException.Unreadable("not audio")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Failed, remembered())
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(1, tagsRead)
        assertEquals(emptyList<Any>(), lrclib.asked)
    }

    @Test
    fun anIoErrorEndsTheRunWithoutParkingTheSong() {
        tagsFail = TagsException.Io("Permission denied (os error 13)")
        assertEquals(SinkResult.NOT_READY, process())
        assertEquals(Memory.New, remembered())
        tagsFail = null
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
    }

    @Test
    fun anUnsupportedFileIsRememberedAsFailed() {
        tagsFail = TagsException.Unsupported("WAVE")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Failed, remembered())
    }

    @Test
    fun everyWriteResultMapsToWhatTheRunNeeds() {
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        val table =
            listOf(
                WriteResult.CHANGED to SinkResult.SKIPPED,
                WriteResult.GONE to SinkResult.SKIPPED,
                WriteResult.REFUSED to SinkResult.NOT_READY,
                WriteResult.FAILED to SinkResult.SKIPPED,
            )
        for ((written, expected) in table) {
            memory.remember(song.uri, STAMP, Memory.New)
            library.outcome = written
            assertEquals("$written", expected, process())
        }
        assertEquals(Memory.Failed, remembered())
    }

    @Test
    fun aSecondLookupStepLeavesTheSongForTheNextRun() {
        assertEquals(SinkResult.SKIPPED, process { Step.Lookup })
        assertEquals(1, lrclib.asked.size)
    }

    @Test
    fun aSkipStepLeavesTheMemoryAlone() {
        memory.remember(song.uri, STAMP, Memory.NoLyrics(1u, DAY))
        assertEquals(SinkResult.SKIPPED, process { Step.Skip("because") })
        assertEquals(Memory.NoLyrics(1u, DAY), remembered())
    }
}
