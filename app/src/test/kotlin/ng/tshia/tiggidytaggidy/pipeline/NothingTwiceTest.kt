package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Aligned
import ng.tshia.tiggidytaggidy.core.AlignedLine
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.cover.AlbumSongs
import ng.tshia.tiggidytaggidy.cover.BeforeCovers
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.Coverer
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.GenreLookup
import ng.tshia.tiggidytaggidy.identify.Identifier
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.SearchResult
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.lyrics.CancelHandle
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * An item with a waiting suggestion counts as there (SPEC-suggestions 5, pipeline-27): in the
 * manual mode nothing is written, so the file keeps its gaps, and still nothing is looked up,
 * aligned, heard or measured twice. The job and the service run ten times over the same three
 * songs, every song handed over in every run (the worst case; the lists of what is due are asked
 * too), with the real steps, memories and lists around fakes for the services, and the counts of
 * the first run are the counts of the tenth.
 */
@RunWith(RobolectricTestRunner::class)
class NothingTwiceTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val memory = PipelineMemory(db)
    private val stamp = TestRows.stamp
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val index = SongIndex(db)

    private val there: ItemsThere by lazy {
        val settled = SettledItems(suggestions, Declined(db), index::get)
        settled::isThere
    }

    private val counts = linkedMapOf<String, Int>()

    private fun count(what: String) {
        counts[what] = (counts[what] ?: 0) + 1
    }

    private val identity =
        Identity(
            "r",
            "Song",
            "Band",
            Release("x", "g", "LP", 1990u, 3u),
            Via.TEXT,
            emptyList(),
            knowsDiscs = true,
        )
    private val front =
        ByteArrayOutputStream()
            .also { ImageIO.write(BufferedImage(700, 700, BufferedImage.TYPE_INT_RGB), "png", it) }
            .toByteArray()

    private fun song(id: Int) =
        Song(TestRows.uri(id), "Music/", "song$id.mp3", "audio/mpeg", 1, id.toLong())

    private val titles = mapOf(1 to "Song (Official Video)", 2 to "Song Two", 3 to "Song Three")

    private fun details(id: Int) =
        SongDetails(
            tags =
                SongTags(
                    titles[id],
                    "Band $id",
                    null,
                    null,
                    200_000u,
                    LyricsState(null, null, false),
                ),
            albumArtist = null,
            year = null,
            trackNumber = null,
            genre = null,
            mood = null,
            bpm = null,
            cover = null,
            explicit = false,
            file = FileFacts(Codec.MP3, 128u, 44_100u, null, 2u),
        )

    private val files =
        object : Library {
            val batches = mutableListOf<SongResult>()

            override fun openForReading(song: Song): OpenedSong {
                val file = File(folder.root, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
                return OpenedSong(
                    song,
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
                    stamp,
                )
            }

            override suspend fun write(batch: List<SongResult>): WriteOutcome {
                batches += batch
                error("nothing may be written in the manual mode")
            }
        }

    private val identities = IdentityMemory(db)
    private val covers = CoverMemory(db)
    private val genres = GenreMoodMemory(db)

    private val archive =
        object : CoverArchive {
            override fun front(groupId: String, releaseId: String): FrontResult {
                count("cover archive")
                return FrontResult.Found(front)
            }

            override fun small(groupId: String) = FrontResult.NoneThere
        }

    private fun id(uri: Uri) = uri.lastPathSegment!!.toInt()

    private val tagsAndCover by lazy {
        TagsAndCover(
            identifier =
                Identifier(
                    search = { clues, _ ->
                        count("musicbrainz search")
                        if (clues.title == "Song Three") {
                            SearchResult.Answer(Choice.NotFound)
                        } else {
                            SearchResult.Answer(Choice.Match(identity))
                        }
                    },
                    memory = identities,
                    today = { 20_000 },
                    lookUp = { null },
                ),
            identities = identities,
            coverer =
                Coverer(
                    archive,
                    covers,
                    BeforeCovers(File(folder.root, "before")),
                    readCover = { null },
                    minSide = { 600u },
                    maxSide = { null },
                    today = { 20_000 },
                ),
            covers = covers,
            coversFound = CoversFound(db, File(folder.root, "found")),
            quality = QualityMemory(db),
            genres = genres,
            albumSongs = AlbumSongs({ index.all() }) { _, _ -> null },
            indexed = index::get,
            allIndexed = index::all,
            requeue = {},
            bar = { BarItem.entries.toSet() },
            minSide = { 600u },
            readDetails = { details(current) },
            readCover = { null },
            emptyFields = { BarItem.entries.toList() },
            fingerprintOf = { null },
            fillable = { BarItem.entries.toList() },
            there = there,
        )
    }

    /** The song whose file is open: the fakes read it from here, as the file would tell. */
    private var current = 1

    private val tempoDue by lazy {
        TempoDue(
            TempoMemory(db),
            index::all,
            { _, _ -> false },
            { BarItem.entries.toSet() },
            there,
        )
    }
    private var plugged = true

    /** The mode the job and the service write in; the noes hold in both. */
    private var mode = WriteMode.MANUAL

    private val tempoStep by lazy {
        TempoStep(
            tagsAndCover,
            tagsAndCover::due,
            tempoDue,
            TempoMemory(db),
            { plugged },
            measure = {
                count("tempo measured")
                120.0
            },
            isOpen = { true },
        )
    }
    private val genreDue by lazy {
        GenreMoodDue(
            genres,
            identities::recall,
            index::all,
            { _, _ -> false },
            { BarItem.entries.toSet() },
            { true },
            { null },
            there,
        )
    }
    private val genreStep by lazy {
        GenreMoodStep(
            tempoStep,
            tempoStep::due,
            genreDue,
            genres,
            identities::recall,
            { _, _ ->
                count("musicbrainz genre")
                GenreLookup.Answer(listOf("Hardstyle"))
            },
            readDetails = { details(current) },
        )
    }
    private val namesDue by lazy {
        NamesDue(NameCleaning({ BarItem.entries.toSet() }), index::all, { _, _ -> false }, there)
    }

    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_000u, "two"))

    private val pipeline by lazy {
        Pipeline(
            gated(files, { mode }, db, suggestions),
            { title, _, _, _, _ ->
                count("lrclib")
                when (title) {
                    "Song" -> LookupResult.Answer(Found.Synced(lines))
                    "Song Two" -> LookupResult.Answer(Found.Plain("one\ntwo"))
                    else -> LookupResult.Answer(Found.NotFound)
                }
            },
            memory,
            readTags = { details(current).tags },
            today = { 20_000 },
            extras = genreStep,
            cleaning = NameCleaning({ BarItem.entries.toSet() }),
            there = there,
        )
    }

    private val loop by lazy {
        AlignmentLoop(
            gated(files, { mode }, db, suggestions),
            memory,
            { _, _, _, _, _ ->
                count("alignment")
                Aligned(
                    listOf(AlignedLine("one", 1_000u, 0.9), AlignedLine("two", 2_000u, 0.9)),
                    0.9f,
                )
            },
            { true },
            object : AlignmentNotice {
                override fun aligning(title: String, n: Int, m: Int, uri: String) = Unit

                override fun hearing(title: String, n: Int, m: Int, uri: String) = Unit

                override fun progress(done: Int, total: Int) = Unit

                override fun modelProblem(reason: String) = Unit

                override fun batteryLow(waiting: Int) = Unit

                override fun clear() = Unit
            },
            CancelHandle(),
            { 20_000 },
            genre =
                GenreHearing(
                    { includeBacklog ->
                        genreDue.toHear(includeBacklog).map {
                            SongToHear(song(id(it.uri)), it.stamp, it.origin)
                        }
                    },
                    { next -> index.get(next.song.uri)?.let { genreDue.hearable(it) } ?: false },
                    genres,
                    { "maest" },
                    { _, _ ->
                        count("genre heard")
                        listOf("Frenchcore")
                    },
                ),
        )
    }

    @After fun tearDown() = db.close()

    private fun setUp() {
        val songs = (1..3).map(::song)
        SongQueue(db).enqueue("external_primary", songs, 10)
        for (n in 1..3) {
            index.put(
                TestRows.bare(n).copy(title = titles[n], artist = "Band $n", origin = Origin.NEW),
            )
        }
    }

    /** One run of the job, every song handed over, then the service's loop. */
    private fun run() {
        genreStep.newRun()
        runBlocking {
            for (n in 1..3) {
                current = n
                pipeline.process(song(n))
            }
            loop.run()
        }
    }

    private fun due() =
        mapOf(
            "tags and cover" to tagsAndCover.due(),
            "tempo" to tempoDue.songs(),
            "genre and mood" to genreDue.songs(),
            "genre to hear" to genreDue.toHear().map { it.uri },
            "names" to namesDue.songs(),
            "to align" to List(memory.toAlign()) { TestRows.uri(0) },
        )

    @Test
    fun tenRunsOfTheJobAndTheServiceInTheManualModeAskMeasureAndAlignNothingTwice() {
        setUp()
        run()
        val first = counts.toMap()
        // The first run did all the work there is: every service was asked, every song's turn came.
        assertEquals(
            setOf(
                "lrclib",
                "musicbrainz search",
                "musicbrainz genre",
                "cover archive",
                "tempo measured",
                "genre heard",
                "alignment",
            ),
            first.keys,
        )
        repeat(9) { run() }
        assertEquals(first, counts.toMap())
        assertEquals(emptyList<Any>(), files.batches)
        // Nothing is due any more either: no list would hand a song over again.
        assertEquals(emptyMap<String, List<Uri>>(), due().filterValues { it.isNotEmpty() })
    }

    /** Every item of every song is a no, as the file says now. */
    private fun declineEverything() {
        for (n in 1..3) {
            val row = checkNotNull(index.get(TestRows.uri(n)))
            for (item in SuggestionItem.entries) {
                Declined(db)
                    .decline(row.uri, item, "a value", SuggestionPlans.said(row, item) ?: "")
            }
        }
    }

    private fun tenRunsWithEveryItemDeclined(mode: WriteMode) {
        this.mode = mode
        setUp()
        declineEverything()
        // No list hands a song over: a declined item does not make a song due.
        assertEquals(emptyMap<String, List<Uri>>(), due().filterValues { it.isNotEmpty() })
        repeat(10) { run() }
        // Nothing was asked, measured, aligned or heard, nothing was written, nothing is kept as
        // a suggestion, and still nothing is due.
        assertEquals(emptyMap<String, Int>(), counts.toMap())
        assertEquals(emptyList<Any>(), files.batches)
        for (n in 1..3) assertEquals(emptyList<Any>(), suggestions.all(TestRows.uri(n)))
        assertEquals(emptyMap<String, List<Uri>>(), due().filterValues { it.isNotEmpty() })
    }

    @Test
    fun tenRunsWithEveryItemDeclinedInTheManualModeAskNothingAndMakeNoSongDue() {
        tenRunsWithEveryItemDeclined(WriteMode.MANUAL)
    }

    @Test
    fun tenRunsWithEveryItemDeclinedInTheAutomaticModeAskNothingWriteNothingAndMakeNoSongDue() {
        tenRunsWithEveryItemDeclined(WriteMode.AUTOMATIC)
    }

    @Test
    fun aChangeOfThatVeryItemInTheFileMakesOnlyThatSongDueAgain() {
        setUp()
        declineEverything()
        assertEquals(emptyMap<String, List<Uri>>(), due().filterValues { it.isNotEmpty() })
        // Somebody puts another genre into song 2 (a top category: the bar still misses it).
        index.put(checkNotNull(index.get(TestRows.uri(2))).copy(genre = "Rock"))
        val due = due().filterValues { it.isNotEmpty() }
        // The genre search of tags and cover is where a genre is asked for.
        assertEquals(setOf("tags and cover"), due.keys)
        assertEquals(listOf(TestRows.uri(2)), due.getValue("tags and cover"))
    }

    @Test
    fun aFindThatComesLaterJoinsTheSuggestionsAlreadyWaitingAndNothingElseIsAskedAgain() {
        setUp()
        plugged = false
        run()
        val withoutTempo = counts.toMap()
        assertEquals(null, withoutTempo["tempo measured"])
        val itemsBefore =
            (1..3).map { n -> suggestions.all(TestRows.uri(n)).map { it.item }.toSet() }
        assertTrue(itemsBefore.all { SuggestionItem.BPM !in it && it.isNotEmpty() })
        // The charger is plugged in: only the tempo is measured, and it joins.
        plugged = true
        run()
        assertEquals(withoutTempo + ("tempo measured" to 3), counts.toMap())
        (1..3).forEach { n ->
            val items = suggestions.all(TestRows.uri(n)).map { it.item }.toSet()
            assertEquals(itemsBefore[n - 1] + SuggestionItem.BPM, items)
        }
        repeat(3) { run() }
        assertEquals(withoutTempo + ("tempo measured" to 3), counts.toMap())
    }
}
