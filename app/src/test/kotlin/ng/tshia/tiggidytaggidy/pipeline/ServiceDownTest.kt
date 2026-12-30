package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Picture
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.cover.AlbumSongs
import ng.tshia.tiggidytaggidy.cover.BeforeCovers
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.Coverer
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.Identifier
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.MusicBrainzClient
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.identify.SearchResult
import ng.tshia.tiggidytaggidy.identify.TestClock
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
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
import ng.tshia.tiggidytaggidy.lyrics.HttpReply
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.settings.onAtFirst
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A service that does not answer (SPEC-pipeline, "A service that does not answer"): the whole job
 * path of three songs, a real `Pipeline`, `TagsAndCover`, `TempoStep`, the real memories, the real
 * MusicBrainz client behind its waits on a fake clock, and fake services behind the doors of one
 * run; without a network the run goes on with what needs none (SPEC-work-offline 3). Nothing
 * sleeps.
 */
@RunWith(RobolectricTestRunner::class)
class ServiceDownTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val dbName = "service-down-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: PipelineMemory
    private lateinit var identities: IdentityMemory
    private lateinit var covers: CoverMemory
    private lateinit var suggestions: Suggestions
    private lateinit var files: Files
    private lateinit var pipeline: Pipeline

    private val clock = TestClock()
    private var online = true
    private val breaker = ServiceBreaker({ online })
    private val songs =
        (1..3).map { Song(TestRows.uri(it), "Music/", "s$it.mp3", "audio/mpeg", 1, 1) }
    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_000u, "two"))
    private val identity =
        Identity("r", "Song", "Band", Release("x", "g", "LP", 1990u, 3u), Via.TEXT, emptyList())
    private val front =
        ByteArrayOutputStream()
            .also { ImageIO.write(BufferedImage(700, 700, BufferedImage.TYPE_INT_RGB), "png", it) }
            .toByteArray()

    // What the outside world does, changed by each test.
    private var musicBrainzUp = false
    private var musicBrainzNotFound = false
    private var musicBrainzFailure: IOException? = null
    private var retryAfter: String? = null
    private var archiveUp = true
    private var archiveFailure = "HTTP 503"
    private var lrclibAnswer: LookupResult = LookupResult.Answer(Found.Synced(lines))
    private var mode = WriteMode.AUTOMATIC

    // What was asked.
    private var musicBrainzRequests = 0
    private var identifiedByUp = 0
    private var archiveRequests = 0
    private var lyricsLookups = 0
    private var measured = 0

    /** The songs' files: what each holds after the writes, the stamp each has. */
    private inner class Files : Library {
        val stamps = mutableMapOf<Uri, FileStamp>()
        val batches = mutableMapOf<Uri, MutableList<SongResult>>()
        var current: Uri? = null

        fun of(song: Song) = batches[song.uri].orEmpty()

        fun has(uri: Uri, what: (SongResult) -> Boolean) = batches[uri].orEmpty().any(what)

        override fun openForReading(song: Song): OpenedSong {
            current = song.uri
            val file = File(folder.root, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return OpenedSong(
                song,
                descriptor,
                stamps.getOrPut(song.uri) { FileStamp(1_000, 1, 1) },
            )
        }

        override suspend fun write(batch: List<SongResult>): WriteOutcome {
            val result = batch.single()
            val uri = result.song.uri
            batches.getOrPut(uri) { mutableListOf() } += result
            val old = stamps.getValue(uri)
            val next = FileStamp(old.size + 1, old.dateModified + 1, old.generationModified + 1)
            stamps[uri] = next
            return WriteOutcome(mapOf(uri to WriteResult.WRITTEN), after = mapOf(uri to next))
        }
    }

    @Before
    fun open() {
        db = QueueDatabase(context, dbName)
        memory = PipelineMemory(db)
        identities = IdentityMemory(db)
        covers = CoverMemory(db)
        suggestions = Suggestions(db, File(folder.root, "suggestions"))
        files = Files()
        pipeline = pipeline()
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(dbName)
    }

    private fun details(uri: Uri): SongDetails {
        val basic = files.has(uri) { it.basic != null }
        val cover = files.has(uri) { it.cover != null }
        return SongDetails(
            tags =
                SongTags(
                    "Song",
                    "Band",
                    if (basic) "LP" else null,
                    null,
                    200_000u,
                    LyricsState(null, null, false),
                ),
            albumArtist = null,
            year = if (basic) 1990u.toUShort() else null,
            trackNumber = if (basic) 3u else null,
            genre = "Shoegaze",
            mood = null,
            bpm = null,
            cover = if (cover) CoverInfo(1200u, 1200u, "image/jpeg") else null,
            explicit = false,
            file = FileFacts(Codec.MP3, 320u, 44_100u, null, 2u),
        )
    }

    private fun pipeline(): Pipeline {
        val musicBrainz =
            MusicBrainzClient(
                { _ ->
                    musicBrainzRequests++
                    musicBrainzFailure?.let { throw it }
                    HttpReply(503, "", retryAfter)
                },
                clock.pacer(1_000),
                clock.sleep,
                userAgent = "UA/1",
            )
        val archive =
            object : CoverArchive {
                override fun front(groupId: String, releaseId: String): FrontResult {
                    archiveRequests++
                    return if (archiveUp) FrontResult.Found(front)
                    else FrontResult.TryLater(archiveFailure)
                }

                override fun small(groupId: String) = FrontResult.NoneThere
            }
        val database = db
        val tagsAndCover =
            TagsAndCover(
                identifier =
                    Identifier(
                        search =
                            breaker.guardingSearch { clues, heard ->
                                when {
                                    musicBrainzNotFound -> {
                                        identifiedByUp++
                                        SearchResult.Answer(Choice.NotFound)
                                    }
                                    musicBrainzUp -> {
                                        identifiedByUp++
                                        SearchResult.Answer(Choice.Match(identity))
                                    }
                                    else -> musicBrainz.search(clues, heard)
                                }
                            },
                        memory = identities,
                        today = { 20_000 },
                    ),
                identities = identities,
                coverer =
                    Coverer(
                        GuardedCoverArchive(archive, breaker),
                        covers,
                        BeforeCovers(File(folder.root, "before")),
                        readCover = { null },
                        minSide = { 600u },
                        maxSide = { null },
                        today = { 20_000 },
                    ),
                covers = covers,
                coversFound = CoversFound(database, File(folder.root, "found")),
                quality = QualityMemory(database),
                genres = GenreMoodMemory(database),
                albumSongs = AlbumSongs({ emptyList() }) { _, _ -> null },
                indexed = { null },
                allIndexed = { emptyList() },
                requeue = {},
                bar = { BarItem.entries.filter { it.onAtFirst }.toSet() },
                minSide = { 600u },
                readDetails = { details(checkNotNull(files.current)) },
                readCover = { null },
                emptyFields = { BarItem.entries.toList() },
                fillable = { BarItem.entries.toList() },
                pictureOf = { Picture(1200u, 1200u, 4u) },
                fingerprintOf = { null },
                there = there(),
            )
        val tempo =
            TempoStep(
                tagsAndCover,
                tagsAndCover::due,
                TempoDue(
                    TempoMemory(database),
                    { emptyList() },
                    { _, _ -> false },
                    { BarItem.entries.toSet() },
                    there(),
                ),
                TempoMemory(database),
                pluggedIn = { true },
                measure = {
                    measured++
                    120.0
                },
                isOpen = { !files.has(checkNotNull(files.current)) { it.bpm != null } },
            )
        return Pipeline(
            gated(files, { mode }, database, suggestions),
            breaker.guardingLyrics { _, _, _, _, _ ->
                lyricsLookups++
                lrclibAnswer
            },
            memory,
            readTags = {
                val uri = checkNotNull(files.current)
                val done = files.has(uri) { it.lyrics != null }
                SongTags(
                    "Song",
                    "Band",
                    null,
                    null,
                    200_000u,
                    LyricsState(if (done) lines else null, null, false),
                )
            },
            today = { 20_000 },
            extras = tempo,
            there = there(),
        )
    }

    private fun there(): ItemsThere {
        val settled = SettledItems(suggestions, Declined(db)) { null }
        return settled::isThere
    }

    /**
     * One run of the job over the songs, the front one first; a new run asks every service again.
     */
    private fun run(): List<SinkResult> {
        // Time passes between runs (the pacer counts from the last request).
        clock.now += 60_000
        breaker.reset()
        return songs.map { song -> runBlocking { pipeline.process(song) } }
    }

    private fun stampOf(song: Song) = files.stamps.getValue(song.uri)

    @Test
    fun aMusicBrainz503ForTheSongAtTheFrontCostsEverySongOnlyWhatNeedsIdentify() {
        val results = run()
        assertEquals(List(3) { SinkResult.DONE }, results)
        for (song in songs) {
            // Lyrics and BPM are written in this run; the tags and the cover wait.
            val write = files.of(song).single()
            assertEquals(lines, write.lyrics)
            assertEquals(120u, write.bpm)
            assertNull(write.basic)
            assertNull(write.cover)
            // Nothing is remembered as not found: it is all due again.
            assertEquals(Recalled.New, identities.recall(song.uri, stampOf(song)))
            assertEquals(CoverRecalled.New, covers.recall(song.uri, stampOf(song)))
            assertEquals(Memory.New, memory.recall(song.uri, stampOf(song)))
        }
        // The front song waited out MusicBrainz's 135 s once; the two behind did not wait or ask.
        assertEquals(6, musicBrainzRequests)
        assertEquals(135_000L, clock.sleeps.sum())
        assertEquals(3, lyricsLookups)
        assertEquals(3, measured)
        assertEquals(0, archiveRequests)
    }

    @Test
    fun aRetryAfterOfMusicBrainzIsRespectedAndTheWaitsStayWithin135Seconds() {
        retryAfter = "100"
        run()
        // Every refusal says 100 s: the first wait is that, the next would pass 135 s.
        assertEquals(listOf(100_000L), clock.sleeps)
        assertEquals(2, musicBrainzRequests)
        assertTrue(clock.sleeps.sum() <= 135_000L)
    }

    @Test
    fun aTimeoutOfMusicBrainzIsCountedAndTheThirdInARowClosesTheDoorWithoutAnyWait() {
        musicBrainzFailure = IOException("timeout")
        val results = run()
        assertEquals(List(3) { SinkResult.DONE }, results)
        // One request for each of the three songs (a timeout is the service's only after three in
        // a row); the only sleeps are the pacer's second between two requests, no wait of a 503.
        assertEquals(3, musicBrainzRequests)
        assertEquals(listOf(1_000L, 1_000L), clock.sleeps)
        for (song in songs) assertEquals(lines, files.of(song).single().lyrics)
        assertTrue(breaker.reasonClosed(Service.MUSICBRAINZ) != null)
    }

    @Test
    fun anArchiveThatAnswers503CostsTheSongsOnlyTheirCover() {
        musicBrainzUp = true
        archiveUp = false
        assertEquals(List(3) { SinkResult.DONE }, run())
        for (song in songs) {
            val write = files.of(song).single()
            assertEquals(lines, write.lyrics)
            assertEquals(120u, write.bpm)
            assertEquals(BasicTags(null, null, "LP", 1990u, 3u), write.basic)
            assertNull(write.cover)
            assertEquals(CoverRecalled.New, covers.recall(song.uri, stampOf(song)))
            // identify's memory moved along with the write.
            assertEquals(Recalled.Found(identity), identities.recall(song.uri, stampOf(song)))
        }
        // Asked once for the run, not at every song.
        assertEquals(1, archiveRequests)
        assertEquals(emptyList<Long>(), clock.sleeps)
    }

    @Test
    fun anArchiveWhoseHostCannotBeFoundCostsTheSongsOnlyTheirCoverToo() {
        musicBrainzUp = true
        archiveUp = false
        archiveFailure = "network: No route to host"
        // None waits for a network, so none keeps the songs behind it from their turn.
        assertEquals(List(3) { SinkResult.DONE }, run())
        for (song in songs) {
            val write = files.of(song).single()
            assertEquals(lines, write.lyrics)
            assertEquals(BasicTags(null, null, "LP", 1990u, 3u), write.basic)
            assertNull(write.cover)
            assertEquals(CoverRecalled.New, covers.recall(song.uri, stampOf(song)))
        }
        assertEquals(3, archiveRequests)
        assertTrue(breaker.reasonClosed(Service.COVER_ARCHIVE) != null)
    }

    @Test
    fun bothServicesDownCostTheCoverNoRequestAtAll() {
        archiveUp = false
        run()
        assertEquals(0, archiveRequests)
        assertEquals(6, musicBrainzRequests)
        for (song in songs) assertEquals(lines, files.of(song).single().lyrics)
    }

    @Test
    fun theArchiveComesBackInALaterRunAndOnlyTheCoverIsRequestedAndWritten() {
        musicBrainzUp = true
        archiveUp = false
        run()
        archiveUp = true
        archiveRequests = 0
        assertEquals(List(3) { SinkResult.DONE }, run())
        for (song in songs) {
            assertEquals(2, files.of(song).size)
            val second = files.of(song).last()
            assertNotNull(second.cover)
            assertNull(second.lyrics)
            assertNull(second.basic)
            assertNull(second.bpm)
        }
        // Not asked twice: lyrics, identity and tempo of the first run stand.
        assertEquals(3, lyricsLookups)
        assertEquals(3, identifiedByUp)
        assertEquals(3, measured)
        assertEquals(3, archiveRequests)
    }

    @Test
    fun tenRunsWithTheServiceDownRepeatNoFinishedRequest() {
        repeat(10) {
            clock.sleeps.clear()
            run()
            // Every run waits for MusicBrainz at most once, 135 s, and not at every song.
            assertTrue(clock.sleeps.sum() <= 135_000L)
        }
        assertEquals(60, musicBrainzRequests)
        assertEquals(3, lyricsLookups)
        assertEquals(3, measured)
        for (song in songs) assertEquals(1, files.of(song).size)
        // The service comes back: only the missing part is asked for and written.
        musicBrainzUp = true
        assertEquals(List(3) { SinkResult.DONE }, run())
        for (song in songs) {
            assertEquals(2, files.of(song).size)
            val second = files.of(song).last()
            assertEquals(BasicTags(null, null, "LP", 1990u, 3u), second.basic)
            assertNotNull(second.cover)
            assertNull(second.lyrics)
            assertNull(second.bpm)
        }
        assertEquals(3, lyricsLookups)
        assertEquals(3, measured)
        assertEquals(3, identifiedByUp)
    }

    @Test
    fun noAnswerFromLrclibCostsTheSongsOnlyTheirLyricsAndIsAskedOnce() {
        musicBrainzUp = true
        lrclibAnswer = LookupResult.TryLater("429 Too Many Requests")
        // The song had written something, so it is done for the run, but not the lyrics' result.
        assertEquals(List(3) { SinkResult.SKIPPED }, run())
        assertEquals(1, lyricsLookups)
        for (song in songs) {
            val write = files.of(song).single()
            assertNull(write.lyrics)
            assertEquals(120u, write.bpm)
            assertEquals(BasicTags(null, null, "LP", 1990u, 3u), write.basic)
            assertNotNull(write.cover)
            // Not "no lyrics": LRCLIB is asked again in the next run.
            assertEquals(Memory.New, memory.recall(song.uri, stampOf(song)))
        }
        lrclibAnswer = LookupResult.Answer(Found.Synced(lines))
        assertEquals(List(3) { SinkResult.DONE }, run())
        for (song in songs) {
            val second = files.of(song).last()
            assertEquals(lines, second.lyrics)
            assertNull(second.basic)
            assertNull(second.bpm)
        }
        assertEquals(4, lyricsLookups)
        assertEquals(3, identifiedByUp)
    }

    @Test
    fun aRealNotFoundIsRememberedAsBefore() {
        musicBrainzNotFound = true
        run()
        for (song in songs) {
            assertTrue(identities.recall(song.uri, stampOf(song)) is Recalled.NotFound)
        }
        // Not asked again until it is due.
        run()
        assertEquals(3, identifiedByUp)
        assertEquals(0, musicBrainzRequests)
    }

    @Test
    fun inTheManualModeWhatWasFoundWaitsAsSuggestionsAndLaterFindsJoinThemWithoutDoubling() {
        mode = WriteMode.MANUAL
        run()
        val stamp = stampOf(songs[0])
        for (song in songs) {
            assertEquals(emptyList<SongResult>(), files.of(song))
            assertEquals(
                setOf(SuggestionItem.LYRICS, SuggestionItem.BPM),
                suggestions.of(song.uri, stampOf(song)).map { it.item }.toSet(),
            )
        }
        // Down for ten runs: nothing finished is asked again, nothing doubles.
        repeat(9) { run() }
        assertEquals(3, lyricsLookups)
        assertEquals(3, measured)
        for (song in songs) assertEquals(2, suggestions.of(song.uri, stamp).size)
        musicBrainzUp = true
        run()
        for (song in songs) {
            val items = suggestions.of(song.uri, stamp).map { it.item }
            assertEquals(items.toSet().size, items.size)
            assertEquals(
                setOf(
                    SuggestionItem.LYRICS,
                    SuggestionItem.BPM,
                    SuggestionItem.ALBUM,
                    SuggestionItem.YEAR,
                    SuggestionItem.TRACK,
                    SuggestionItem.COVER,
                ),
                items.toSet(),
            )
            assertEquals(emptyList<SongResult>(), files.of(song))
        }
        assertEquals(3, lyricsLookups)
        assertEquals(3, measured)
    }

    @Test
    fun withoutANetworkWhatNeedsNoneIsWrittenAndTheLookupsWaitWithNothingRemembered() {
        online = false
        musicBrainzUp = true
        assertEquals(List(3) { SinkResult.WAITS_FOR_NETWORK }, run())
        assertEquals(0, lyricsLookups + musicBrainzRequests + identifiedByUp + archiveRequests)
        assertEquals(emptyList<Long>(), clock.sleeps)
        assertEquals(3, measured)
        for (song in songs) {
            val write = files.of(song).single()
            assertEquals(120u, write.bpm)
            assertNull(write.lyrics)
            assertNull(write.basic)
            assertNull(write.cover)
            assertEquals(Recalled.New, identities.recall(song.uri, stampOf(song)))
            assertEquals(CoverRecalled.New, covers.recall(song.uri, stampOf(song)))
            assertEquals(Memory.New, memory.recall(song.uri, stampOf(song)))
        }
        // Another run without one finds nothing to write and still waits.
        assertEquals(List(3) { SinkResult.WAITS_FOR_NETWORK }, run())
        for (song in songs) assertEquals(1, files.of(song).size)
        assertEquals(3, measured)
    }

    @Test
    fun theNetworkComesBackAndOnlyWhatWaitedForItIsLookedUpAndWritten() {
        online = false
        musicBrainzUp = true
        run()
        online = true
        assertEquals(List(3) { SinkResult.DONE }, run())
        for (song in songs) {
            assertEquals(2, files.of(song).size)
            val second = files.of(song).last()
            assertEquals(lines, second.lyrics)
            assertEquals(BasicTags(null, null, "LP", 1990u, 3u), second.basic)
            assertNotNull(second.cover)
            assertNull(second.bpm)
        }
        assertEquals(3, lyricsLookups)
        assertEquals(3, measured)
    }

    @Test
    fun aServiceThatIsDownWhileTheNetworkIsThereIsNoWaitForANetwork() {
        lrclibAnswer = LookupResult.TryLater("HTTP 503")
        musicBrainzUp = true
        assertEquals(List(3) { SinkResult.SKIPPED }, run())
    }
}
