package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.cover.CoverOrigin
import ng.tshia.tiggidytaggidy.library.CoverNotes
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The job's one write per song with what `identify` and `cover` found (SPEC-cover rule 8). */
@RunWith(RobolectricTestRunner::class)
class PipelineExtrasTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "extras-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: PipelineMemory
    private val before = FileStamp(10, 20, 30)
    private val after = FileStamp(11, 21, 31)
    private val song =
        Song(Uri.parse("content://media/external/audio/media/7"), "Download/", "a.mp3", "", 1, 1)
    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_000u, "two"))
    private val basic = BasicTags(null, null, "LP", 1990u, 3u)
    private val cover = byteArrayOf(1, 2, 3)

    private inner class Files : Library {
        var stamp = before
        var result = WriteResult.WRITTEN

        /** Whether a write that did not go through put the copy back, which moves the stamp. */
        var putBack = false
        val batches = mutableListOf<SongResult>()
        var opened = 0

        override fun openForReading(song: Song): OpenedSong {
            opened++
            val file = File(folder.root, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return OpenedSong(song, descriptor, stamp)
        }

        /** What happens while the file is written. */
        var meanwhile: suspend () -> Unit = {}

        override suspend fun write(batch: List<SongResult>): WriteOutcome {
            batches += batch
            meanwhile()
            if (result != WriteResult.WRITTEN && !putBack) {
                return WriteOutcome(mapOf(song.uri to result))
            }
            stamp = after
            return WriteOutcome(mapOf(song.uri to result), after = mapOf(song.uri to after))
        }
    }

    private inner class Extras : SongExtras {
        var found: ExtrasFound = ExtrasFound.Write(basic, cover, null, emptyList())
        var wanted = true
        val written = mutableListOf<Triple<FileStamp, FileStamp?, ExtrasFound.Write?>>()
        var asked = 0

        /** What happens while the services are asked. */
        var meanwhile: () -> Unit = {}

        override fun wanted() = wanted

        override fun read(
            song: Song,
            stamp: FileStamp,
            fd: Int,
            names: NewNames?,
        ): PendingExtras? =
            if (!wanted) {
                null
            } else {
                PendingExtras {
                    asked++
                    calls += "extras"
                    meanwhile()
                    found
                }
            }

        override fun written(
            song: Song,
            before: FileStamp,
            after: FileStamp?,
            found: ExtrasFound.Write?,
        ) {
            written += Triple(before, after, found)
        }
    }

    private lateinit var files: Files
    private val extras = Extras()
    private var answer: LookupResult = LookupResult.Answer(Found.NotFound)
    private var lyricsWanted = true
    private var mode = WriteMode.AUTOMATIC
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private var asked = 0

    /** The order of the outside asks of a song: "lrclib" and "extras" (the pending find). */
    private val calls = mutableListOf<String>()
    private val queries = mutableListOf<List<String?>>()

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

    private var title: String? = "Song"
    private var artist: String? = "Band"

    private var lyricsDone = false
    private var stepsAtLookup: Map<WorkStep, StepState>? = null

    private fun tags() =
        SongTags(
            title,
            artist,
            null,
            null,
            200_000u,
            LyricsState(if (lyricsDone) lines else null, null, false),
        )

    private val atWork = SongAtWork()

    private var ownText = false

    private fun pipeline() =
        Pipeline(
            gated(files, { mode }, db, suggestions),
            { title, artist, album, _, _ ->
                asked++
                calls += "lrclib"
                stepsAtLookup = atWork.current.value?.steps
                queries += listOf(title, artist, album)
                answer
            },
            memory,
            readTags = { tags() },
            today = { 20_000 },
            lyricsWanted = { lyricsWanted },
            extras = extras,
            ownText = { ownText },
            atWork = atWork,
        )

    private fun process() = runBlocking { pipeline().process(song) }

    @Test
    fun lyricsTagsAndCoverGoInOneWrite() {
        answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        val write = files.batches.single()
        assertEquals(lines, write.lyrics)
        assertEquals(basic, write.basic)
        assertArrayEquals(cover, write.cover)
        val (from, to, found) = extras.written.single()
        assertEquals(before, from)
        assertEquals(after, to)
        assertArrayEquals(cover, found?.cover)
    }

    @Test
    fun aTextPastedWhileTheCoverIsLookedForKeepsLrclibsLyricsOutInBothModes() {
        answer = LookupResult.Answer(Found.Synced(lines))
        extras.meanwhile = { ownText = true }
        assertEquals(SinkResult.DONE, process())
        val write = files.batches.single()
        assertNull(write.lyrics)
        assertNull(write.lrc)
        // What the services found besides the lyrics is written all the same.
        assertEquals(basic, write.basic)
        mode = WriteMode.MANUAL
        ownText = false
        process()
        val kept = suggestions.all(song.uri).map { it.item }
        assertTrue(SuggestionItem.ALBUM in kept)
        assertFalse(SuggestionItem.LYRICS in kept)
    }

    @Test
    fun inTheManualModeTheWriteIsKeptAsSuggestionsAndTheSongCountsAsDone() {
        mode = WriteMode.MANUAL
        answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        // Nothing reached the library, and nothing it would have remembered of a write is true.
        assertEquals(emptyList<SongResult>(), files.batches)
        assertEquals(emptyList<Any>(), extras.written)
        assertEquals(Memory.New, memory.recall(song.uri, before))
        assertEquals(
            listOf(
                SuggestionItem.ALBUM,
                SuggestionItem.YEAR,
                SuggestionItem.TRACK,
                SuggestionItem.COVER,
                SuggestionItem.LYRICS,
            ),
            suggestions.of(song.uri, before).map { it.item },
        )
    }

    @Test
    fun theCoversBookkeepingIsInTheResultAndInTheSuggestionOfTheManualMode() {
        val others = listOf(Uri.parse("content://media/external/audio/media/8"))
        extras.found = ExtrasFound.Write(basic, cover, "release-1", others, standIn = "release-2")
        answer = LookupResult.Answer(Found.Synced(lines))
        process()
        val notes = CoverNotes("release-1", "release-2", others)
        assertEquals(notes, files.batches.single().coverNotes)
        // The same found write, kept: what comes back is what the automatic write handed over.
        mode = WriteMode.MANUAL
        process()
        val planned =
            SuggestionPlans.plannedOf(suggestions.of(song.uri, after)) { suggestions.cover(it) }
        assertEquals(notes, planned.coverNotes)
    }

    @Test
    fun aSuggestedCoverSaysWhereItIsFrom() {
        // The app's own smaller copy of a large cover said "Cover Art Archive" (phone, 2026-12-29).
        mode = WriteMode.MANUAL
        for (origin in CoverOrigin.entries) {
            suggestions.forget(song.uri)
            extras.found = ExtrasFound.Write(null, cover, null, emptyList(), coverOrigin = origin)
            process()
            val kept = suggestions.of(song.uri, before).single { it.item == SuggestionItem.COVER }
            assertEquals(origin.source, kept.source)
        }
    }

    @Test
    fun aResultWithoutACoverHasNoCoverNotes() {
        extras.found = ExtrasFound.Write(basic, null, "release-1", emptyList())
        process()
        assertNull(files.batches.single().coverNotes)
    }

    @Test
    fun aSongWithoutLyricsFoundStillGetsItsTagsAndCoverAndKeepsItsMemory() {
        assertEquals(SinkResult.SKIPPED, process())
        val write = files.batches.single()
        assertNull(write.lyrics)
        assertEquals(basic, write.basic)
        assertEquals(Memory.NoLyrics(1u, 20_000), memory.recall(song.uri, after))
    }

    @Test
    fun lyricsAloneAreWrittenAndTheExtrasMemoryFollows() {
        answer = LookupResult.Answer(Found.Synced(lines))
        extras.found = ExtrasFound.Nothing
        assertEquals(SinkResult.DONE, process())
        assertNull(files.batches.single().basic)
        assertEquals(Triple(before, after, null), extras.written.single())
    }

    @Test
    fun nothingToWriteWritesNothing() {
        extras.found = ExtrasFound.Nothing
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(emptyList<SongResult>(), files.batches)
        assertEquals(emptyList<Any>(), extras.written)
    }

    @Test
    fun noAnswerFromIdentifyOrCoverCostsTheSongOnlyWhatDependsOnIt() {
        answer = LookupResult.Answer(Found.Synced(lines))
        extras.found = ExtrasFound.TryLater("MusicBrainz: HTTP 503")
        assertEquals(SinkResult.DONE, process())
        // The lyrics are written in this run; nothing of the extras is, and nothing of it is
        // remembered as found or not found.
        val write = files.batches.single()
        assertEquals(lines, write.lyrics)
        assertNull(write.basic)
        assertNull(write.cover)
        assertEquals(Triple(before, after, null), extras.written.single())
        assertEquals(Memory.New, memory.recall(song.uri, after))
    }

    @Test
    fun whatIsFoundWithSomethingStillDueIsWrittenAndTheSongIsDoneForTheRun() {
        answer = LookupResult.Answer(Found.Synced(lines))
        extras.found =
            ExtrasFound.Write(basic, null, null, emptyList(), later = "Cover Art Archive: HTTP 503")
        assertEquals(SinkResult.DONE, process())
        val write = files.batches.single()
        assertEquals(lines, write.lyrics)
        assertEquals(basic, write.basic)
        assertNull(write.cover)
        assertEquals("Cover Art Archive: HTTP 503", extras.written.single().third?.later)
    }

    @Test
    fun noAnswerAndNothingElseFoundWritesNothingAndSkipsTheSongWithoutStoppingTheRun() {
        answer = LookupResult.Answer(Found.NotFound)
        extras.found = ExtrasFound.TryLater("MusicBrainz: HTTP 503")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(emptyList<SongResult>(), files.batches)
        // LRCLIB did answer: that "not found" is true and stays remembered.
        assertEquals(Memory.NoLyrics(1u, 20_000), memory.recall(song.uri, before))
    }

    @Test
    fun aSongWhoseLyricsAreDoneButWhoseExtrasHaveNoAnswerIsSkippedAndAsksLrclibNothing() {
        lyricsDone = true
        extras.found = ExtrasFound.TryLater("MusicBrainz: HTTP 503")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(0, asked)
        assertEquals(emptyList<SongResult>(), files.batches)
    }

    @Test
    fun withLyricsOffTheBarTheTagsAndCoverAreStillWorkedOnWithoutALookup() {
        lyricsWanted = false
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(0, asked)
        assertEquals(basic, files.batches.single().basic)
        assertNull(files.batches.single().lyrics)
    }

    @Test
    fun withNothingOfTheJobOnTheBarTheSongIsNotOpened() {
        lyricsWanted = false
        extras.wanted = false
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(0, files.opened)
    }

    @Test
    fun theGenresAndTheMoodsTheExtrasFoundAreInTheSongsOneWrite() {
        extras.found =
            ExtrasFound.Write(
                null,
                null,
                null,
                emptyList(),
                genres = listOf("Hardstyle"),
                moods = listOf("Dark", "Epic"),
            )
        assertEquals(SinkResult.SKIPPED, process())
        val write = files.batches.single()
        assertEquals(listOf("Hardstyle"), write.genres)
        assertEquals(listOf("Dark", "Epic"), write.moods)
    }

    @Test
    fun lyricsAreAskedForBeforeTheExtrasAndNoAnswerFromLrclibCostsTheSongOnlyItsLyrics() {
        answer = LookupResult.TryLater("LRCLIB: HTTP 503")
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(1, asked)
        assertEquals(1, extras.asked)
        assertEquals(listOf("lrclib", "extras"), calls)
        // The tags and the cover are written; nothing is remembered as "no lyrics".
        val write = files.batches.single()
        assertNull(write.lyrics)
        assertEquals(basic, write.basic)
        assertEquals(Memory.New, memory.recall(song.uri, after))
    }

    @Test
    fun withoutAnyNetworkTheSongIsNotReadyAsBeforeAndNothingIsRemembered() {
        // No network is no failure of a service: the run ends as it did (SPEC-pipeline).
        extras.found = ExtrasFound.TryLater("MusicBrainz: " + ServiceBreaker.NO_CONNECTION)
        answer = LookupResult.TryLater("LRCLIB: " + ServiceBreaker.NO_CONNECTION)
        assertEquals(SinkResult.NOT_READY, process())
        assertEquals(emptyList<SongResult>(), files.batches)
        assertEquals(Memory.New, memory.recall(song.uri, before))
    }

    @Test
    fun withoutAnyNetworkWhatIsWrittenStaysWrittenAndTheRestIsDueAgain() {
        extras.found =
            ExtrasFound.Write(
                basic,
                null,
                null,
                emptyList(),
                later = "Cover Art Archive: " + ServiceBreaker.NO_CONNECTION,
            )
        answer = LookupResult.TryLater("LRCLIB: " + ServiceBreaker.NO_CONNECTION)
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(basic, files.batches.single().basic)
    }

    @Test
    fun aSongWithoutTagsWhoseRecognitionHasNoAnswerAsksNoLyricsAndRemembersNoNothingFound() {
        title = null
        extras.found = ExtrasFound.TryLater("MusicBrainz: HTTP 503")
        memory.remember(song.uri, before, Memory.NoLyrics(2u, 19_000))
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(0, asked)
        assertEquals(emptyList<SongResult>(), files.batches)
        assertEquals(Memory.NoLyrics(2u, 19_000), memory.recall(song.uri, before))
    }

    @Test
    fun aSongWithoutTagsWhoseRecognitionHasNoAnswerStillGetsWhatDoesNotNeedIt() {
        title = null
        extras.found =
            ExtrasFound.Write(
                null,
                null,
                null,
                emptyList(),
                bpm = 120u,
                later = "MusicBrainz: HTTP 503",
            )
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(0, asked)
        val write = files.batches.single()
        assertEquals(120u, write.bpm)
        assertNull(write.lyrics)
        assertEquals(Memory.New, memory.recall(song.uri, after))
    }

    /** The song has no tags, and is recognised as "Found" by "Her" on "LP". */
    private fun untaggedButRecognised() {
        title = null
        artist = " "
        val all = BasicTags("Found", "Her", "LP", 1990u, 3u)
        extras.found = ExtrasFound.Write(all, cover, null, emptyList())
    }

    @Test
    fun aSongWithoutTagsIsLookedUpAsWhatItWasRecognisedAsInOneWrite() {
        untaggedButRecognised()
        answer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(SinkResult.DONE, process())
        assertEquals(listOf(listOf<String?>("Found", "Her", "LP")), queries)
        assertEquals(1, extras.asked)
        val write = files.batches.single()
        assertEquals(lines, write.lyrics)
        assertEquals("Found", write.basic?.title)
        assertArrayEquals(cover, write.cover)
    }

    @Test
    fun aTitleInTheFileIsKeptForTheLookupWhenOnlyTheArtistWasMissing() {
        artist = null
        val found = BasicTags(null, "Her", null, null, null)
        extras.found = ExtrasFound.Write(found, null, null, emptyList())
        process()
        assertEquals(listOf(listOf<String?>("Song", "Her", null)), queries)
    }

    @Test
    fun nothingFoundForWantOfTagsDoesNotHoldOnceTheSongIsRecognised() {
        untaggedButRecognised()
        memory.remember(song.uri, before, Memory.NoLyrics(3u, 19_999))
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(1, asked)
        // Now LRCLIB was asked, once.
        assertEquals(Memory.NoLyrics(1u, 20_000), memory.recall(song.uri, after))
    }

    @Test
    fun aRecognisedSongWithPlainLyricsWaitsForItsAlignmentUnderTheNewStamp() {
        untaggedButRecognised()
        answer = LookupResult.Answer(Found.Plain("one\ntwo"))
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Waiting("one\ntwo"), memory.recall(song.uri, after))
    }

    @Test
    fun aSongWithoutTagsThatIsNotRecognisedStaysNothingFound() {
        title = null
        extras.found = ExtrasFound.Nothing
        memory.remember(song.uri, before, Memory.NoLyrics(1u, 19_999))
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(0, asked)
        assertEquals(Memory.NoLyrics(1u, 19_999), memory.recall(song.uri, before))
    }

    @Test
    fun withLyricsOffTheBarARecognisedSongIsNotLookedUp() {
        untaggedButRecognised()
        lyricsWanted = false
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(0, asked)
        assertEquals("Found", files.batches.single().basic?.title)
    }

    @Test
    fun noLyricsAnswerAfterTheRecognitionStillWritesWhatTheRecognitionFound() {
        untaggedButRecognised()
        answer = LookupResult.TryLater("HTTP 503")
        assertEquals(SinkResult.SKIPPED, process())
        val write = files.batches.single()
        assertEquals("Found", write.basic?.title)
        assertNull(write.lyrics)
        assertEquals(Memory.New, memory.recall(song.uri, after))
    }

    @Test
    fun aFailedWriteOfTheExtrasIsRememberedAsFailed() {
        files.result = WriteResult.FAILED
        assertEquals(SinkResult.SKIPPED, process())
        assertEquals(Memory.Failed, memory.recall(song.uri, before))
        assertEquals(emptyList<Any>(), extras.written)
    }

    @Test
    fun aRunThatIsStoppedDuringAWriteStillRemembersIt() = runBlocking {
        val run =
            launch(start = CoroutineStart.LAZY) {
                val _ = pipeline().process(song)
            }
        files.meanwhile = {
            // The Wi-Fi goes: WorkManager stops the run, and the write is at its next suspension.
            run.cancel()
            yield()
        }
        run.join()
        assertEquals(1, files.batches.size)
        assertEquals(after, extras.written.single().second)
    }

    @Test
    fun theExtrasLearnTheStampOfACopyThatWentBackAndThatNothingOfTheirsIsInTheFile() {
        files.putBack = true
        for (result in listOf(WriteResult.FAILED, WriteResult.NO_ROOM)) {
            files.stamp = before
            files.result = result
            extras.written.clear()
            memory.remember(song.uri, before, Memory.New)
            assertEquals(SinkResult.SKIPPED, process())
            assertEquals("$result", listOf(Triple(before, after, null)), extras.written)
        }
    }

    private fun shown() = runBlocking { atWork.showing(pipeline()).process(song) }

    @Test
    fun theViewIsToldOfTheLyricsAndOfTheWriteAndTheSongIsEndedAsWritten() {
        answer = LookupResult.Answer(Found.Synced(lines))
        var atTheWrite: Map<WorkStep, StepState>? = null
        files.meanwhile = { atTheWrite = atWork.current.value?.steps }
        assertEquals(SinkResult.DONE, shown())
        assertEquals(mapOf(WorkStep.LYRICS to StepState.RUNNING), stepsAtLookup)
        assertEquals(
            mapOf(WorkStep.LYRICS to StepState.FOUND, WorkStep.SAVE to StepState.RUNNING),
            atTheWrite,
        )
        assertEquals(Outcome.WRITTEN, atWork.ended.value.single().outcome)
        assertNull(atWork.current.value)
    }

    @Test
    fun aWriteThatDidNotGoThroughIsNotShownAsAChange() {
        answer = LookupResult.Answer(Found.Synced(lines))
        files.result = WriteResult.FAILED
        shown()
        assertEquals(Outcome.UNCHANGED, atWork.ended.value.single().outcome)
    }

    @Test
    fun inTheManualModeTheSongIsEndedWithSuggestions() {
        mode = WriteMode.MANUAL
        answer = LookupResult.Answer(Found.Synced(lines))
        shown()
        assertEquals(Outcome.SUGGESTED, atWork.ended.value.single().outcome)
    }

    @Test
    fun theTextOfAnotherVersionCountsAsFoundAndATextOfTheOwnersHasNoLyricsStep() {
        var atTheWrite: Map<WorkStep, StepState>? = null
        files.meanwhile = { atTheWrite = atWork.current.value?.steps }
        answer = LookupResult.Answer(Found.OtherVersion("la la"))
        shown()
        assertEquals(StepState.FOUND, atTheWrite?.get(WorkStep.LYRICS))
        ownText = true
        stepsAtLookup = null
        shown()
        assertNull(stepsAtLookup)
        assertEquals(mapOf(WorkStep.SAVE to StepState.RUNNING), atTheWrite)
    }

    @Test
    fun withoutTheLyricsOnTheBarThereIsNoLyricsStep() {
        lyricsWanted = false
        extras.found = ExtrasFound.Nothing
        shown()
        assertNull(stepsAtLookup)
        assertEquals(Outcome.UNCHANGED, atWork.ended.value.single().outcome)
    }
}
