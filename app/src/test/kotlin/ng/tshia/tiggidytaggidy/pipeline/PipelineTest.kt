package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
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
import ng.tshia.tiggidytaggidy.core.nextStep
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.lyrics.HttpReply
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.lyrics.LrclibClient
import ng.tshia.tiggidytaggidy.lyrics.LrclibHttp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private val STAMP = FileStamp(10, 20, 30)
private val AFTER_WRITE = FileStamp(11, 21, 31)
private const val DAY = 20_000L

private class FakeLibrary(private val folder: File) : Library {
    var openFails = false
    var outcome = WriteResult.WRITTEN
    var opened = 0

    /** What the file's stamp reads as now; a successful write moves it to [stampAfterWrite]. */
    var stamp = STAMP
    var stampAfterWrite = AFTER_WRITE
    var openFailsAfterWrite = false
    var writeFails: Exception? = null
    val batches = mutableListOf<List<SongResult>>()

    override fun openForReading(song: Song): OpenedSong {
        opened++
        check(!openFails) { "gone: ${song.uri}" }
        val file = File(folder, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return OpenedSong(song, descriptor, stamp)
    }

    override suspend fun write(batch: List<SongResult>): WriteOutcome {
        batches += batch
        writeFails?.let { throw it }
        if (outcome == WriteResult.WRITTEN) {
            stamp = stampAfterWrite
            openFails = openFailsAfterWrite
        }
        val uri = batch.single().song.uri
        val restored = stampAfterRestore
        if (outcome != WriteResult.WRITTEN && restored != null) {
            // The real library writes the copy back, which gives the file a new stamp.
            stamp = restored
            return WriteOutcome(mapOf(uri to outcome), after = mapOf(uri to restored))
        }
        return WriteOutcome(mapOf(uri to outcome))
    }

    /** The stamp the file has after the copy went back over it; null: it does not move. */
    var stampAfterRestore: FileStamp? = null
}

/**
 * LRCLIB as it answered on 2026-12-19 for "Go Nuts!": plain for the whole tag, synced for
 * "Matstubs".
 */
private class FakeLrclib : LrclibHttp {
    val urls = mutableListOf<String>()

    override fun get(url: String, userAgent: String): HttpReply {
        urls += url
        return when {
            "/api/get" in url ->
                HttpReply(
                    200,
                    """{"duration":184,"instrumental":false,"plainLyrics":"we run it up\nall night long","syncedLyrics":null}""",
                )
            url.endsWith("artist_name=Matstubs") ->
                HttpReply(
                    200,
                    """[{"id":9,"trackName":"Go Nuts!","artistName":"Matstubs","albumName":"Sonder","duration":186,"instrumental":false,"plainLyrics":"we run it up\nall night long","syncedLyrics":"[00:01.00] we run it up\n[00:03.00] all night long"}]""",
                )
            else -> HttpReply(404, "{}")
        }
    }
}

private class FakeLookup : Lookup {
    var answer: LookupResult = LookupResult.Answer(Found.NotFound)
    var fails: Exception? = null
    val asked = mutableListOf<List<Any?>>()
    val albumArtists = mutableListOf<String?>()

    override fun lookup(
        title: String?,
        artist: String?,
        album: String?,
        durationMs: Long,
        albumArtist: String?,
    ): LookupResult {
        asked += listOf(title, artist, album, durationMs)
        albumArtists += albumArtist
        fails?.let { throw it }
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
    private var tagsFail: Exception? = null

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
        albumArtist: String? = null,
    ) = SongTags(title, artist, "Album", albumArtist, 183_400u, LyricsState(synced, plain, false))

    private var checkWanted = false
    private var hasGrant = true
    private val lyricsLater = LyricsLater()

    private var lookup: Lookup = lrclib

    private var ownText: (Uri) -> Boolean = { false }

    private fun pipeline(decide: ((ng.tshia.tiggidytaggidy.core.SongFacts) -> Step)? = null) =
        Pipeline(
            gated(library, grants = { hasGrant }),
            lookup,
            memory,
            ::readTags,
            { today },
            decide ?: ::nextStep,
            checkWanted = { checkWanted },
            ownText = { ownText(it) },
            lyricsLater = lyricsLater,
        )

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
    fun aSongWithATextOfTheOwnersIsNotLookedUpAndNotWritten() {
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        ownText = { it == song.uri }
        assertEquals(SinkResult.DONE, process())
        assertEquals(emptyList<List<Any?>>(), lrclib.asked)
        assertEquals(emptyList<List<SongResult>>(), library.batches)
        assertEquals(Memory.New, remembered())
    }

    @Test
    fun aTextPastedWhileLrclibIsAskedKeepsItsAnswerOutOfTheFile() {
        var pasted = false
        ownText = { pasted }
        lookup = Lookup { title, artist, album, durationMs, albumArtist ->
            lrclib.lookup(title, artist, album, durationMs, albumArtist).also { pasted = true }
        }
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        assertEquals(1, lrclib.asked.size)
        assertEquals(emptyList<List<SongResult>>(), library.batches)
    }

    @Test
    fun theTextOfAnotherVersionWaitsWithTheMissesItCameAfter() {
        memory.remember(song.uri, STAMP, Memory.NoLyrics(1u, DAY - 7))
        lrclib.answer = LookupResult.Answer(Found.OtherVersion("la la"))
        process()
        assertEquals(Memory.WaitingOther("la la", 1u), remembered())
        assertEquals(emptyList<List<SongResult>>(), library.batches)
    }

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

    private fun queueTheSong() =
        SongQueue(db).enqueue("external_primary", listOf(song), song.generationAdded)

    @Test
    fun withTheOptionOffNoCheckIsRemembered() {
        queueTheSong()
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        assertEquals(emptyList<CheckSong>(), memory.checks())
    }

    @Test
    fun withTheOptionOnLrclibsLinesAreRememberedForACheckWithTheStampAfterTheWrite() {
        queueTheSong()
        checkWanted = true
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        assertEquals(listOf(CheckSong(song, AFTER_WRITE, lines)), memory.checks())
        // The stamp the next reader sees is the one the row is for.
        assertEquals(AFTER_WRITE, library.stamp)
        assertEquals(Memory.New, memory.recall(song.uri, AFTER_WRITE))
    }

    @Test
    fun noCheckIsRememberedForTheMarkerOrAWriteThatDidNotHappenOrAFileThatCannotBeReadAgain() {
        queueTheSong()
        checkWanted = true
        lrclib.answer = LookupResult.Answer(Found.Instrumental)
        process()
        assertEquals(emptyList<CheckSong>(), memory.checks())

        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        library.outcome = WriteResult.CHANGED
        process()
        assertEquals(emptyList<CheckSong>(), memory.checks())

        library.outcome = WriteResult.WRITTEN
        library.openFailsAfterWrite = true
        assertEquals(SinkResult.DONE, process())
        assertEquals(emptyList<CheckSong>(), memory.checks())
    }

    @Test
    fun theJobLeavesACheckAloneAndMarksTheSongDone() {
        queueTheSong()
        library.stamp = AFTER_WRITE
        memory.rememberCheck(song.uri, AFTER_WRITE, lines)
        tags = tags(synced = lines)
        checkWanted = true
        assertEquals(SinkResult.DONE, process())
        assertEquals(emptyList<Any>(), lrclib.asked)
        assertEquals(emptyList<Any>(), library.batches)
        assertEquals(listOf(CheckSong(song, AFTER_WRITE, lines)), memory.checks())
    }

    @Test
    fun aCheckOfAnOlderFileIsDroppedWhenTheSongIsDone() {
        queueTheSong()
        memory.rememberCheck(song.uri, STAMP, lines)
        library.stamp = AFTER_WRITE
        tags = tags(synced = lines)
        assertEquals(SinkResult.DONE, process())
        assertEquals(emptyList<CheckSong>(), memory.checks())
    }

    @Test
    fun afterAReplaceTheSongIsQueuedFoundDoneAndNotCheckedAgain() {
        queueTheSong()
        checkWanted = true
        // Run 1: LRCLIB's lyrics are written and remembered for a check.
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        assertEquals(1, memory.checks().size)
        // The service replaces them: it writes (the stamp moves) and drops the row.
        library.stamp = FileStamp(12, 22, 32)
        memory.remember(song.uri, AFTER_WRITE, Memory.New)
        // Runs 2 and 3: the song is queued again, found done, and nothing is remembered.
        tags = tags(synced = lines)
        lrclib.asked.clear()
        repeat(2) {
            assertEquals(SinkResult.DONE, process())
            assertEquals(emptyList<CheckSong>(), memory.checks())
        }
        assertEquals(emptyList<Any>(), lrclib.asked)
        assertEquals(1, library.batches.size)
    }

    @Test
    fun theAlbumArtistOfTheFileGoesToTheLookup() {
        tags = tags(albumArtist = "Matstubs")
        process()
        assertEquals(listOf<String?>("Matstubs"), lrclib.albumArtists)
    }

    private val goNuts =
        SongTags(
            "Go Nuts!",
            "Matstubs, Chain\$aw Huey",
            "Sonder",
            "Matstubs",
            185_977u,
            LyricsState(null, null, false),
        )

    private fun lookingAt(http: LrclibHttp) {
        val client = LrclibClient(http, { 0L }, {}, userAgent = "UA/1")
        lookup = Lookup { title, artist, album, durationMs, albumArtist ->
            client.lookup(title, artist, album, durationMs, albumArtist)
        }
    }

    @Test
    fun goNutsEndsWithSyncedLyricsWrittenNotWaitingForTheAlignment() {
        val http = FakeLrclib()
        lookingAt(http)
        tags = goNuts
        assertEquals(SinkResult.DONE, process())
        val written = library.batches.single().single()
        assertEquals(
            formatLrc(
                listOf(TimedLine(1_000u, "we run it up"), TimedLine(3_000u, "all night long")),
            ),
            written.lrc,
        )
        assertEquals(Memory.New, remembered())
        assertEquals(2, http.urls.size)
        assertTrue(http.urls[1].endsWith("/api/search?track_name=Go+Nuts%21&artist_name=Matstubs"))
    }

    @Test
    fun theAlbumArtistIsAskedWhenTheArtistTagHasNoSeparator() {
        val http = FakeLrclib()
        lookingAt(http)
        tags = goNuts.copy(artist = "Matstubs x Huey")
        assertEquals(SinkResult.DONE, process())
        assertTrue(http.urls.last().endsWith("artist_name=Matstubs"))
    }

    @Test
    fun aRememberedMissIsNotAskedEarlierBecauseOfTheFurtherNames() {
        val http = FakeLrclib()
        lookingAt(http)
        tags = goNuts
        memory.remember(song.uri, STAMP, Memory.NoLyrics(1u, DAY))
        today = DAY + 6
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(emptyList<String>(), http.urls)
        assertEquals(Memory.NoLyrics(1u, DAY), remembered())
        // When its wait is over, it is asked, and now finds the synced lyrics.
        today = DAY + 7
        assertEquals(SinkResult.DONE, process())
        assertEquals(2, http.urls.size)
    }

    @Test
    fun anInstrumentalSongGetsTheMarker() {
        lrclib.answer = LookupResult.Answer(Found.Instrumental)
        assertEquals(SinkResult.DONE, process())
        assertEquals(instrumentalLrc(), library.batches.single().single().lrc)
    }

    @Test
    fun theInstrumentalMarkerIsKeptAsItsOwnSourceNotAsLrclibs() {
        lrclib.answer = LookupResult.Answer(Found.Instrumental)
        process()
        assertEquals(
            "instrumental",
            library.batches.single().single().sources[SuggestionItem.LYRICS],
        )
    }

    @Test
    fun lrclibsTextIsKeptAsLrclibsSource() {
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        process()
        assertEquals("lrclib", library.batches.single().single().sources[SuggestionItem.LYRICS])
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

    private val sung =
        listOf("a lamp", "a boat", "the water").mapIndexed { i, text ->
            TimedLine((i + 2).toUInt() * 1_000u, text)
        }
    private val credit = TimedLine(1_000u, "Written by Jane Doe")

    @Test
    fun lrclibsSyncedLyricsAreWrittenAndCheckedWithoutTheirCredits() {
        queueTheSong()
        checkWanted = true
        lrclib.answer = LookupResult.Answer(Found.Synced(listOf(credit) + sung))
        assertEquals(SinkResult.DONE, process())
        val written = library.batches.single().single()
        assertEquals(sung, written.lyrics)
        assertEquals(formatLrc(sung), written.lrc)
        // What is checked on the phone is what was written (SPEC-lyrics-cleanup 10).
        assertEquals(sung, memory.checks().single().lines)
    }

    @Test
    fun lrclibsPlainLyricsWaitForTheirAlignmentWithoutTheirCredits() {
        lrclib.answer = LookupResult.Answer(Found.Plain("Title\nMixed by X\none\ntwo\nthree"))
        assertEquals(SinkResult.SKIPPED, process())
        // The title is the song's own, so it stays, and the credit behind it is found.
        assertEquals(Memory.Waiting("Title\none\ntwo\nthree"), remembered())
    }

    @Test
    fun theSongsOwnTextIsNotCleanedWithoutATap() {
        val own = "one\ntwo\nthree\nMixed by X"
        tags = tags(plain = own)
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Waiting(own), remembered())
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
    fun tryLaterSkipsTheSongAndRemembersNothing() {
        lrclib.answer = LookupResult.TryLater("429 Too Many Requests")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.New, remembered())
    }

    @Test
    fun aSongWhoseLyricsWaitForLrclibIsNotedForTheFollowUpAndForgottenWhenItIsAnswered() {
        lrclib.answer = LookupResult.TryLater("LRCLIB: HTTP 503")
        assertEquals(SinkResult.SKIPPED, process())
        assertTrue(!lyricsLater.isEmpty())
        // Asked again, answered: no longer waiting.
        lrclib.answer = LookupResult.Answer(Found.NotFound)
        process()
        assertTrue(lyricsLater.isEmpty())
    }

    @Test
    fun lyricsThatAreNotFoundOrNotWantedAreNotNotedAsWaitingForAService() {
        lrclib.answer = LookupResult.Answer(Found.NotFound)
        process()
        assertTrue(lyricsLater.isEmpty())
        lrclib.answer = LookupResult.TryLater("LRCLIB: " + ServiceBreaker.NO_CONNECTION)
        today = DAY + 10_000
        // No network at all stays a matter of the queue (the song is not ready), not of this.
        process()
        // Both passes reached the lookup: the song was asked twice, not skipped before it.
        assertEquals(2, lrclib.asked.size)
        assertTrue(lyricsLater.isEmpty())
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
    fun aSongTheOwnerTookBackIsNeitherReadNorLookedUp() {
        memory.rememberTakenBack(song.uri, STAMP)
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(0, tagsRead)
        assertEquals(emptyList<Any>(), lrclib.asked)
        // Retry: the memory is cleared and the song is worked on again.
        memory.forget(song.uri)
        process()
        assertEquals(1, tagsRead)
    }

    @Test
    fun aSongWhoseUndoDiedBeforeItsStampWasKeptIsLeftAloneByTheNextRun() {
        // The undo began (the memory was written first) and the process died before the stamp
        // the undo gave the file was known; the file now reads with a new stamp.
        memory.rememberTakingBack(song.uri)
        library.stamp = FileStamp(12, 22, 32)
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(0, tagsRead)
        assertEquals(emptyList<Any>(), lrclib.asked)
        assertEquals(true, memory.isTakenBack(song.uri, FileStamp(12, 22, 32)))
        // It holds for that stamp: a change from outside afterwards makes the song new again.
        library.stamp = FileStamp(13, 23, 33)
        process()
        assertEquals(1, tagsRead)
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
    fun anIoErrorIsReportedForThatSongAndItsAttemptIsCounted() {
        tagsFail = TagsException.Io("Permission denied (os error 13)")
        assertEquals(SinkResult.IO_ERROR, process())
        assertEquals(Memory.New, remembered())
        tagsFail = null
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
    }

    @Test
    fun anIoErrorThatKeepsComingParksTheSongAfterThreeAttempts() {
        tagsFail = TagsException.Io("Permission denied (os error 13)")
        repeat(2) {
            assertEquals(SinkResult.IO_ERROR, process())
            assertEquals(Memory.New, remembered())
        }
        assertEquals(SinkResult.IO_ERROR, process())
        assertEquals(Memory.Failed, remembered())
        assertEquals(3, tagsRead)
        // Parked: left alone without reading, so no I/O error any more.
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(3, tagsRead)
    }

    @Test
    fun anAttemptThatEndsWellClearsTheCountSoOnlyThreeInARowCount() {
        tagsFail = TagsException.Io("busy")
        repeat(2) { process() }
        tagsFail = null
        lrclib.answer = LookupResult.Answer(Found.NotFound)
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.NoLyrics(1u, DAY), remembered())
        memory.remember(song.uri, STAMP, Memory.New)
        tagsFail = TagsException.Io("busy")
        repeat(2) { process() }
        assertEquals(Memory.New, remembered())
    }

    @Test
    fun anErrorOfTheCoreThatIsNotOneOfItsKindsIsCaughtForThatSong() {
        // What UniFFI throws after a panic in Rust is not a TagsException.
        tagsFail = IllegalStateException("panic in the core")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.New, remembered())
        repeat(2) { process() }
        assertEquals(Memory.Failed, remembered())
    }

    @Test
    fun aLookupThatThrowsIsCaughtForThatSong() {
        lrclib.fails = IllegalStateException("odd")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.New, remembered())
        assertEquals(emptyList<Any>(), library.batches)
    }

    @Test
    fun aWriteThatThrowsIsCaughtForThatSong() {
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        library.writeFails = java.io.FileNotFoundException("deleted meanwhile")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.New, remembered())
        repeat(2) { process() }
        assertEquals(Memory.Failed, remembered())
    }

    @Test
    fun aSongFoundWithThreeCountedAttemptsIsFailedWithoutBeingReadAgain() {
        // The process died three times in this step.
        repeat(3) { memory.beginAttempt(song.uri, STAMP) }
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(0, tagsRead)
        assertEquals(emptyList<Any>(), lrclib.asked)
        assertEquals(Memory.Failed, remembered())
    }

    @Test
    fun twoCountedAttemptsLeaveRoomForOneMore() {
        repeat(2) { memory.beginAttempt(song.uri, STAMP) }
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        // A file that changed starts over, and so does a Retry.
        repeat(3) { memory.beginAttempt(song.uri, FileStamp(1, 2, 3)) }
        memory.forget(song.uri)
        assertEquals(SinkResult.DONE, process())
    }

    @Test
    fun cancellingIsNotAnErrorAndCountsForNothing() {
        tagsFail = CancellationException("cancelled")
        repeat(4) { assertThrows(CancellationException::class.java) { process() } }
        assertEquals(Memory.New, remembered())
        tagsFail = null
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
    }

    @Test
    fun passingConditionsNeverParkASong() {
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        for (written in listOf(WriteResult.CHANGED, WriteResult.GONE)) {
            library.outcome = written
            repeat(5) { assertEquals("$written", SinkResult.SKIPPED, process()) }
            assertEquals("$written", Memory.New, remembered())
        }
        library.outcome = WriteResult.REFUSED
        repeat(5) { assertEquals(SinkResult.WAITS, process()) }
        lrclib.answer = LookupResult.TryLater("429 Too Many Requests")
        repeat(5) { assertEquals(SinkResult.SKIPPED, process()) }
        library.openFails = true
        repeat(5) { assertEquals(SinkResult.SKIPPED, process()) }
        library.openFails = false
        library.outcome = WriteResult.WRITTEN
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
    }

    @Test
    fun aSongWithoutAWriteGrantWaitsAndNothingIsLookedUpReadOpenedOrRemembered() {
        hasGrant = false
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.WAITS, process())
        assertEquals(emptyList<List<Any?>>(), lrclib.asked)
        assertEquals(0, tagsRead)
        assertEquals(0, library.opened)
        assertEquals(emptyList<List<SongResult>>(), library.batches)
        assertEquals(Memory.New, remembered())
        // The grant comes (the app was opened): the same song is handled as any other.
        hasGrant = true
        assertEquals(SinkResult.DONE, process())
        assertEquals(1, lrclib.asked.size)
    }

    @Test
    fun aGrantThatWentBetweenTheCheckAndTheWriteMakesTheSongWaitWithoutEndingAnything() {
        // The check said yes, the open found no grant: no copy was made (the library says REFUSED
        // before it), the memory is as it was, and the song waits.
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        library.outcome = WriteResult.REFUSED
        assertEquals(SinkResult.WAITS, process())
        assertEquals(Memory.New, remembered())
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
                WriteResult.NO_ROOM to SinkResult.SKIPPED,
                WriteResult.REFUSED to SinkResult.WAITS,
                WriteResult.FAILED to SinkResult.SKIPPED,
                WriteResult.UNSUPPORTED to SinkResult.SKIPPED,
            )
        for ((written, expected) in table) {
            memory.remember(song.uri, STAMP, Memory.New)
            library.outcome = written
            assertEquals("$written", expected, process())
        }
        assertEquals(Memory.Failed, remembered())
    }

    @Test
    fun aFailedWriteWhoseCopyWentBackIsNotTriedAgainAlthoughTheStampMoved() {
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        library.outcome = WriteResult.FAILED
        library.stampAfterRestore = FileStamp(10, 25, 35)
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Failed, memory.recall(song.uri, FileStamp(10, 25, 35)))
        // The next run finds the file with its new stamp: the app's own doing, not a new song.
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(1, library.batches.size)
        assertEquals(1, lrclib.asked.size)
    }

    @Test
    fun whatIsRememberedOfTheLyricsFollowsACopyThatWentBackForWantOfRoom() {
        memory.remember(song.uri, STAMP, Memory.NoLyrics(1u, DAY - 1_000))
        lrclib.answer = LookupResult.Answer(Found.Synced(lines))
        library.outcome = WriteResult.NO_ROOM
        library.stampAfterRestore = FileStamp(10, 25, 35)
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(1, library.batches.size)
        assertEquals(
            Memory.NoLyrics(1u, DAY - 1_000),
            memory.recall(song.uri, FileStamp(10, 25, 35)),
        )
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

    // A further request that fails at every run (SPEC-lyrics-artist-fallback 9).

    private fun furtherFailed(whole: Found) {
        lrclib.answer = LookupResult.TryLater("LRCLIB: HTTP 503", whole)
    }

    /** Two failing runs, on two days, end "try later": the song stays new and due. */
    private fun twoDaysEndTryLater() {
        repeat(2) {
            assertEquals(SinkResult.SKIPPED, process())
            assertEquals(Memory.New, remembered())
            assertTrue(!lyricsLater.isEmpty())
            today++
        }
    }

    @Test
    fun onTheThirdDayOfAFailedFurtherRequestThePlainLyricsGoOnToTheAlignment() {
        furtherFailed(Found.Plain("from lrclib"))
        twoDaysEndTryLater()
        // The third counted failure keeps the whole tag's result, not the fourth.
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Waiting("from lrclib"), remembered())
        assertEquals(3, lrclib.asked.size)
        assertTrue(lyricsLater.isEmpty())
    }

    @Test
    fun onTheThirdDayOfAFailedFurtherRequestNothingFoundBecomesTheRememberedMiss() {
        furtherFailed(Found.NotFound)
        twoDaysEndTryLater()
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.NoLyrics(1u, today), remembered())
        assertTrue(lyricsLater.isEmpty())
    }

    @Test
    fun onTheThirdDayOfAFailedFurtherRequestTheInstrumentalMarkerIsWritten() {
        furtherFailed(Found.Instrumental)
        twoDaysEndTryLater()
        assertEquals(SinkResult.DONE, process())
        assertEquals(1, library.batches.size)
        assertEquals(Memory.New, remembered())
    }

    @Test
    fun aFailureOfTheWholeTagIsNeverCounted() {
        lrclib.answer = LookupResult.TryLater("LRCLIB: HTTP 503")
        repeat(8) {
            assertEquals(SinkResult.SKIPPED, process())
            assertEquals(Memory.New, remembered())
        }
        // The eight did not count: the further failures start from nothing.
        furtherFailed(Found.Plain("p"))
        twoDaysEndTryLater()
        process()
        assertEquals(Memory.Waiting("p"), remembered())
    }

    @Test
    fun anAnsweredLookupInBetweenStartsTheCountOver() {
        furtherFailed(Found.Plain("p"))
        repeat(2) {
            process()
            today++
        }
        // Answered, but nothing of it could be written: no outcome replaces the row.
        lrclib.answer = LookupResult.Answer(Found.Instrumental)
        library.outcome = WriteResult.CHANGED
        process()
        library.outcome = WriteResult.WRITTEN
        furtherFailed(Found.Plain("p"))
        twoDaysEndTryLater()
        process()
        assertEquals(Memory.Waiting("p"), remembered())
    }

    @Test
    fun theCountIsOfTheFileAChangeFromOutsideStartsItOver() {
        furtherFailed(Found.Plain("p"))
        repeat(2) {
            process()
            today++
        }
        val changed = FileStamp(12, 22, 32)
        library.stamp = changed
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.New, memory.recall(song.uri, changed))
    }

    @Test
    fun theCountMovesWithTheAppsOwnWriteOfTheFile() {
        furtherFailed(Found.Plain("p"))
        repeat(2) {
            process()
            today++
        }
        // The app's own doing moved the stamp (a write of tags, a safety copy put back).
        memory.follow(song.uri, STAMP, AFTER_WRITE)
        library.stamp = AFTER_WRITE
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Waiting("p"), memory.recall(song.uri, AFTER_WRITE))
    }

    @Test
    fun aSongWhoseFurtherRequestFailsOnThreeDaysWaitsForTheAlignmentOnTheThirdWithTheRealClient() {
        val http =
            object : LrclibHttp {
                val urls = mutableListOf<String>()

                override fun get(url: String, userAgent: String): HttpReply {
                    urls += url
                    return when {
                        "/api/get" in url ->
                            HttpReply(
                                200,
                                """{"duration":184,"instrumental":false,"plainLyrics":"we run it up\nall night long","syncedLyrics":null}""",
                            )
                        url.endsWith("artist_name=Matstubs") -> HttpReply(503, "")
                        else -> HttpReply(404, "{}")
                    }
                }
            }
        val client = LrclibClient(http, { 0L }, {}, userAgent = "UA/1")
        val breaker = ServiceBreaker()
        val guarded = breaker.guardingLyrics(client::lookup)
        lookup = Lookup { title, artist, album, durationMs, albumArtist ->
            breaker.reset()
            guarded.lookup(title, artist, album, durationMs, albumArtist)
        }
        tags = goNuts
        twoDaysEndTryLater()
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Waiting("we run it up\nall night long"), remembered())
        // Each run asked the further name once (the album artist and the first name are one).
        assertEquals(3, http.urls.count { it.endsWith("artist_name=Matstubs") })
    }

    @Test
    fun anOutageOverManyLookupsOfOneDayCountsOnce() {
        furtherFailed(Found.Plain("p"))
        // Downloads, "Work on songs now", follow-ups: every lookup fails, all on one day.
        repeat(6) {
            assertEquals(SinkResult.SKIPPED, process())
            assertEquals(Memory.New, remembered())
        }
        assertEquals(6, lrclib.asked.size)
        // One day counted so far: the second day still ends "try later", the third keeps.
        today++
        process()
        assertEquals(Memory.New, remembered())
        today++
        process()
        assertEquals(Memory.Waiting("p"), remembered())
    }

    @Test
    fun aClockSetBackCountsThatDayOnceAndNeverBlocksTheCount() {
        furtherFailed(Found.Plain("p"))
        today = DAY + 10
        process()
        // Set back by ten days: it counts, once.
        today = DAY
        process()
        process()
        assertEquals(Memory.New, remembered())
        // Two are counted, the third counted failure keeps whatever day it is.
        today = DAY + 1
        process()
        assertEquals(Memory.Waiting("p"), remembered())
    }

    @Test
    fun anAnsweredLookupForgetsTheDayOfTheCountToo() {
        furtherFailed(Found.Plain("p"))
        process()
        // Answered the same day, but nothing of it could be written: no outcome replaces the row.
        lrclib.answer = LookupResult.Answer(Found.Instrumental)
        library.outcome = WriteResult.CHANGED
        process()
        library.outcome = WriteResult.WRITTEN
        furtherFailed(Found.Plain("p"))
        // The failure of this day counts again, as the first.
        process()
        today++
        process()
        assertEquals(Memory.New, remembered())
        today++
        process()
        assertEquals(Memory.Waiting("p"), remembered())
    }
}
