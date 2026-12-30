package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.CoverRelease
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Picture
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.cover.AlbumSongs
import ng.tshia.tiggidytaggidy.cover.BeforeCovers
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.Coverer
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.DoneFor
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.cover.Kept
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.AcoustIdResult
import ng.tshia.tiggidytaggidy.identify.Identifier
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.identify.SearchResult
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.onAtFirst
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What `identify` and `cover` add to a song's write in the job (SPEC-identify "pipeline",
 * SPEC-cover rules 4, 8 and 11), with a fake search and archive and the real memories.
 */
@RunWith(RobolectricTestRunner::class)
class TagsAndCoverTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "extras-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var identities: IdentityMemory
    private lateinit var covers: CoverMemory
    private lateinit var genres: GenreMoodMemory
    private lateinit var coversFound: CoversFound
    private lateinit var quality: QualityMemory
    private lateinit var folder: File
    private val searches = mutableListOf<SearchResult>()
    private var searched = 0
    private val searchedBy = mutableListOf<SongClues>()
    private val fronts = mutableMapOf<String, FrontResult>()
    private var bar = BarItem.entries.filter { it.onAtFirst }.toSet()
    private var details = details()
    private var current: ByteArray? = null
    private var step = 600u
    private var limit: UInt? = null
    private val index = mutableMapOf<Uri, IndexedSong>()
    private val requeued = mutableListOf<Uri>()

    private val song =
        Song(Uri.parse("content://media/external/audio/media/1"), "Download/", "a.mp3", "", 1, 1)
    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val after = FileStamp(1_200, 1_700_000_100, 43)
    private val identity =
        Identity("r", "Song", "Band", Release("x", "g", "LP", 1990u, 3u), Via.TEXT, emptyList())
    /** A real picture: what is written is a JPEG or PNG that can be read. */
    private val front =
        ByteArrayOutputStream()
            .also { ImageIO.write(BufferedImage(700, 700, BufferedImage.TYPE_INT_RGB), "png", it) }
            .toByteArray()

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        identities = IdentityMemory(db)
        covers = CoverMemory(db)
        genres = GenreMoodMemory(db)
        folder = File(context.filesDir, "extras-${System.nanoTime()}")
        coversFound = CoversFound(db, File(folder, "found"))
        quality = QualityMemory(db)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        folder.deleteRecursively()
    }

    private fun details(
        album: String? = null,
        year: UShort? = null,
        track: UInt? = null,
        cover: CoverInfo? = null,
    ) =
        SongDetails(
            tags = SongTags("Song", "Band", album, null, 200_000u, LyricsState(null, null, false)),
            albumArtist = null,
            year = year,
            trackNumber = track,
            // A precise genre: a song without one is recognised for it (SPEC-genre-mood 3).
            genre = "Shoegaze",
            mood = null,
            bpm = null,
            cover = cover,
            explicit = false,
            file = FileFacts(Codec.MP3, 320u, 44_100u, null, 2u),
        )

    private val complete = { details("LP", 1990u, 3u, CoverInfo(1200u, 1200u, "image/jpeg")) }

    private val archive =
        object : CoverArchive {
            override fun front(groupId: String, releaseId: String) =
                fronts[groupId] ?: FrontResult.NoneThere

            override fun small(groupId: String) = FrontResult.NoneThere
        }

    private val atWork = SongAtWork()

    private val extras by lazy {
        TagsAndCover(
            identifier =
                Identifier(
                    search = { clues, heard ->
                        searched++
                        searchedBy += clues
                        passedOn += heard
                        searches.removeAt(0)
                    },
                    memory = identities,
                    today = { 20_000 },
                    lookUp = { lookUp },
                ),
            identities = identities,
            coverer =
                Coverer(
                    archive,
                    covers,
                    BeforeCovers(folder),
                    readCover = { null },
                    minSide = { step },
                    maxSide = { limit },
                    today = { 20_000 },
                ),
            covers = covers,
            coversFound = coversFound,
            quality = quality,
            genres = genres,
            albumSongs = AlbumSongs({ index.values.toList() }) { _, _ -> null },
            indexed = { index[it] },
            allIndexed = { index.values.toList() },
            requeue = { requeued += it },
            bar = { bar },
            minSide = { step },
            readDetails = { details },
            readCover = { current },
            emptyFields = { emptyFields },
            fillable = { fillable },
            pictureOf = { writtenPicture },
            fingerprintOf = { fd ->
                printed += fd
                "AQAA"
            },
            leftAlone = { _, _ -> leftAlone },
            atWork = atWork,
        )
    }

    private var leftAlone = false

    private var emptyFields = BarItem.entries.toList()
    private var fillable = BarItem.entries.toList()
    private var writtenPicture: Picture? = Picture(1200u, 1200u, 4u)
    private val printed = mutableListOf<Int>()
    private val passedOn = mutableListOf<String?>()
    private var lookUp: ((String, Long) -> AcoustIdResult)? = null

    private fun find(at: FileStamp = stamp) = extras.read(song, at, -1)?.find()

    @Test
    fun aSongMissingItsAlbumYearAndTrackGetsThemFromItsRelease() {
        bar = bar - BarItem.COVER
        searches += SearchResult.Answer(Choice.Match(identity))
        val found = find() as ExtrasFound.Write
        assertEquals(BasicTags(null, null, "LP", 1990u, 3u), found.basic)
        assertNull(found.cover)
    }

    @Test
    fun anItemOffTheBarIsNotFilled() {
        bar = bar - BarItem.COVER - BarItem.YEAR
        searches += SearchResult.Answer(Choice.Match(identity))
        assertEquals(BasicTags(null, null, "LP", null, 3u), (find() as ExtrasFound.Write).basic)
    }

    @Test
    fun aFieldWithAValueThatCannotBeReadIsNotAskedFor() {
        // Review of release 3, finding 3: a track number "A1" reads as none, the core leaves it
        // alone, and the check after the write missed the number: the song got nothing at all.
        bar = bar - BarItem.COVER
        emptyFields = listOf(BarItem.ALBUM, BarItem.YEAR)
        searches += SearchResult.Answer(Choice.Match(identity))
        assertEquals(BasicTags(null, null, "LP", 1990u, null), (find() as ExtrasFound.Write).basic)
    }

    @Test
    fun aSongWhoseOnlyGapCannotBeFilledIsSearchedOnceAndNotWritten() {
        details = details("LP", 1990u, null)
        covers.remember(song.uri, stamp, CoverRecalled.Done(null))
        emptyFields = emptyList()
        searches += SearchResult.Answer(Choice.Match(identity))
        assertEquals(ExtrasFound.Nothing, find())
        assertEquals(Recalled.Found(identity), identities.recall(song.uri, stamp))
    }

    @Test
    fun withNoneOfItsItemsOnTheBarASongIsNotSearched() {
        bar = setOf(BarItem.SYNCED_LYRICS, BarItem.MOOD)
        assertNull(find())
        assertEquals(0, searched)
    }

    @Test
    fun aCompleteSongWhoseCoverIsDoneIsNotSearched() {
        details = complete()
        covers.remember(song.uri, stamp, CoverRecalled.Done(null))
        assertNull(find())
        assertEquals(0, searched)
    }

    @Test
    fun aCompleteSongWithoutACoverIsSearchedForItsRelease() {
        details = complete().copy(cover = null)
        searches += SearchResult.Answer(Choice.Match(identity))
        fronts["g"] = FrontResult.Found(front)
        val found = find() as ExtrasFound.Write
        assertNull(found.basic)
        assertArrayEquals(front, found.cover)
    }

    @Test
    fun withTheOwnersKeyASongToBeSearchedIsFingerprintedWhileItIsOpen() {
        lookUp = { _, _ -> AcoustIdResult.Answer("heard") }
        searches += SearchResult.Answer(Choice.Match(identity))
        val pending = extras.read(song, stamp, 7)
        assertEquals(listOf(7), printed)
        pending?.find()
        assertEquals(listOf<String?>("heard"), passedOn)
    }

    @Test
    fun aSongAlreadyIdentifiedIsNotFingerprinted() {
        lookUp = { _, _ -> AcoustIdResult.Answer("heard") }
        identities.remember(song.uri, stamp, Recalled.Found(identity))
        find()
        assertTrue(printed.isEmpty())
    }

    @Test
    fun withoutTheOwnersKeyNoSongIsFingerprinted() {
        searches += SearchResult.Answer(Choice.Match(identity))
        find()
        assertTrue(printed.isEmpty())
        assertEquals(listOf<String?>(null), passedOn)
    }

    @Test
    fun noAnswerFromTheSearchIsTryLater() {
        searches += SearchResult.TryLater("HTTP 503")
        assertEquals(ExtrasFound.TryLater("HTTP 503"), find())
    }

    @Test
    fun withoutIdentifysAnswerTheCoverIsNotAskedForAndNothingIsRemembered() {
        searches += SearchResult.TryLater("MusicBrainz: HTTP 503")
        fronts["g"] = FrontResult.Found(front)
        assertEquals(ExtrasFound.TryLater("MusicBrainz: HTTP 503"), find())
        // Neither "not recognised" nor "no cover found": the song stays due for both.
        assertEquals(Recalled.New, identities.recall(song.uri, stamp))
        assertEquals(CoverRecalled.New, covers.recall(song.uri, stamp))
    }

    @Test
    fun anArchiveWithoutAnAnswerCostsTheSongItsCoverOnlyAndWhatIdentifyFoundIsWritten() {
        searches += SearchResult.Answer(Choice.Match(identity))
        fronts["g"] = FrontResult.TryLater("Cover Art Archive: HTTP 503")
        val found = find() as ExtrasFound.Write
        assertEquals(BasicTags(null, null, "LP", 1990u, 3u), found.basic)
        assertNull(found.cover)
        assertEquals("Cover Art Archive: HTTP 503", found.later)
        assertEquals(Recalled.Found(identity), identities.recall(song.uri, stamp))
        assertEquals(CoverRecalled.New, covers.recall(song.uri, stamp))
    }

    @Test
    fun theCoverIsFetchedInALaterRunWithoutAskingIdentifyAgain() {
        searches += SearchResult.Answer(Choice.Match(identity))
        fronts["g"] = FrontResult.TryLater("Cover Art Archive: HTTP 503")
        find()
        fronts["g"] = FrontResult.Found(front)
        val found = find() as ExtrasFound.Write
        assertArrayEquals(front, found.cover)
        assertNull(found.later)
        assertEquals(1, searched)
    }

    @Test
    fun aRealNotFoundOfIdentifyIsStillRemembered() {
        searches += SearchResult.Answer(Choice.NotFound)
        find()
        assertTrue(identities.recall(song.uri, stamp) is Recalled.NotFound)
    }

    @Test
    fun theAppsOwnWriteDoesNotMakeTheSongBeWorkedOnAgain() {
        details = complete().copy(cover = null)
        searches += SearchResult.Answer(Choice.Match(identity))
        fronts["g"] = FrontResult.Found(front)
        val found = find() as ExtrasFound.Write
        extras.written(song, stamp, after, found)
        assertEquals(Recalled.Found(identity), identities.recall(song.uri, after))
        assertEquals(CoverRecalled.Done(null), covers.recall(song.uri, after))
        details = complete()
        assertNull(find(after))
        assertEquals(1, searched)
    }

    @Test
    fun theJobsWriteTakesTheDeepChecksVerdictAlongWithOrWithoutWhatItCarried() {
        // SPEC-quality-check 5 and 6, "Triggers": the app's own write, of lyrics or of anything
        // else, is no change from outside, so the checked song is not due again.
        val found = DeepCheck.Checked(16_100u, 0u, false)
        for (carried in listOf(null, ExtrasFound.Write(null, front, null, emptyList()))) {
            quality.remember(song.uri, stamp, found)
            extras.written(song, stamp, after, carried)
            assertEquals(Examined.Done(found), quality.recall(song.uri, after))
            assertEquals(Examined.NotYet, quality.recall(song.uri, stamp))
            quality.forget(song.uri)
        }
    }

    @Test
    fun theJobsWriteTakesTheCoversTheSwipeFoundAlongAndLeavesThemKept() {
        // SPEC-cover 13, from release 6 on, and "Triggers": the app's own write is no change from
        // outside, with or without something carried by it.
        for (carried in listOf(null, ExtrasFound.Write(null, front, null, emptyList()))) {
            val kept = Kept(Candidate.FromArchive(byteArrayOf(1), "release/r", "LP", 1990, false))
            coversFound.remember(song.uri, stamp, listOf(kept))
            extras.written(song, stamp, after, carried)
            assertEquals(1, coversFound.open(song.uri, after).size)
            assertEquals(0, coversFound.recall(song.uri, stamp).size)
            coversFound.drop(song.uri)
        }
    }

    @Test
    fun afterACoverIsWrittenTheAlbumsSongsWithoutAGoodCoverAreWorkedOnAgain() {
        val bare = TestRows.complete(2).copy(cover = null)
        val small = TestRows.complete(3).copy(cover = CoverInfo(300u, 300u, "image/jpeg"))
        val good = TestRows.complete(4)
        listOf(bare, small, good).forEach { index[it.uri] = it }
        covers.remember(bare.uri, bare.stamp, CoverRecalled.NoneFound(1u, 20_000))
        val found = ExtrasFound.Write(null, front, null, listOf(bare.uri, small.uri, good.uri))
        extras.written(song, stamp, after, found)
        assertEquals(listOf(bare.uri, small.uri), requeued)
        assertEquals(CoverRecalled.New, covers.recall(bare.uri, bare.stamp))
    }

    @Test
    fun aStandInIsRememberedAsOneAndSendsOnlySongsWithoutACoverRoundAgain() {
        val hits = CoverRelease("y", "hits", "Hits", 1999u, false, true)
        val samplersOnly = identity.copy(release = null, coverReleases = listOf(hits))
        searches += SearchResult.Answer(Choice.Match(samplersOnly))
        fronts["hits"] = FrontResult.Found(front)
        val bare = TestRows.complete(2).copy(cover = null)
        val small = TestRows.complete(3).copy(cover = CoverInfo(300u, 300u, "image/jpeg"))
        listOf(bare, small).forEach { index[it.uri] = it }
        val found = find() as ExtrasFound.Write
        assertEquals("Hits (1999)", found.standIn)
        // Its picture only: no album, year or track number of the sampler.
        assertNull(found.basic)
        val album = listOf(bare.uri, small.uri)
        val write = ExtrasFound.Write(null, found.cover, null, album, standIn = found.standIn)
        extras.written(song, stamp, after, write)
        assertEquals(CoverRecalled.StandIn("Hits (1999)"), covers.recall(song.uri, after))
        assertEquals(listOf(bare.uri), requeued)
        // The app's own write is no reason to work on the song again.
        details = complete()
        assertNull(find(after))
    }

    @Test
    fun aCoverThatIsNotGoodItselfDoesNotSendTheAlbumsSongsRoundAgain() {
        // Review of release 3, finding 4: 20 songs of one album took 210 passes.
        index[TestRows.uri(2)] = TestRows.complete(2).copy(cover = null)
        writtenPicture = Picture(1200u, 1100u, 4u)
        val found = ExtrasFound.Write(null, front, null, listOf(TestRows.uri(2)))
        extras.written(song, stamp, after, found)
        assertTrue(requeued.isEmpty())
    }

    @Test
    fun anAlbumSongWhoseCoverTheOwnerChoseIsLeftAlone() {
        // SPEC-cover 13: the job does not change a cover the owner chose, a small one included.
        val chosen = TestRows.complete(3).copy(cover = CoverInfo(300u, 300u, "image/jpeg"))
        index[chosen.uri] = chosen
        covers.remember(chosen.uri, chosen.stamp, CoverRecalled.KeptByOwner)
        extras.written(song, stamp, after, ExtrasFound.Write(null, front, null, listOf(chosen.uri)))
        assertTrue(requeued.isEmpty())
        assertEquals(CoverRecalled.KeptByOwner, covers.recall(chosen.uri, chosen.stamp))
    }

    @Test
    fun aWriteWithoutACoverMovesTheMemoriesAndRequeuesNothing() {
        identities.remember(song.uri, stamp, Recalled.Found(identity))
        covers.remember(song.uri, stamp, CoverRecalled.FromAnotherRelease("Hits (1999)"))
        index[TestRows.uri(2)] = TestRows.complete(2).copy(cover = null)
        extras.written(song, stamp, after, null)
        assertEquals(Recalled.Found(identity), identities.recall(song.uri, after))
        assertEquals(
            CoverRecalled.FromAnotherRelease("Hits (1999)"),
            covers.recall(song.uri, after),
        )
        assertTrue(requeued.isEmpty())
    }

    private fun indexed(row: IndexedSong) = row.also { index[it.uri] = it }

    private fun noYear(id: Int) = indexed(TestRows.complete(id).copy(year = null))

    /** [row] with its cover done: only its tags can make it due. */
    private fun coverDone(row: IndexedSong) = row.also {
        covers.remember(it.uri, it.stamp, CoverRecalled.Done(null))
    }

    @Test
    fun aSongNeitherModuleHasSeenIsDue() {
        // As after the update from release 2: the rows are there, the memories empty.
        val row = indexed(TestRows.complete(2))
        assertEquals(listOf(row.uri), extras.due())
    }

    @Test
    fun aSongWhoseCoverIsDoneAndTagsAreFilledIsNotDue() {
        coverDone(indexed(TestRows.complete(2)))
        assertTrue(extras.due().isEmpty())
    }

    @Test
    fun aLargerStepMakesOnlyTheSongsBelowItDue() {
        // SPEC-cover-steps 3: done for 600 px; rows from before release 10 know no step.
        fun row(id: Int, side: UInt?, doneFor: UInt): IndexedSong {
            val cover = side?.let { CoverInfo(it, it, "image/png") }
            val row = indexed(TestRows.complete(id).copy(cover = cover))
            covers.remember(row.uri, row.stamp, CoverRecalled.Done(null), DoneFor(doneFor, null))
            return row
        }
        val small = row(2, 700u, 600u)
        val old = row(3, 700u, 0u)
        row(4, 1200u, 600u)
        row(5, 1200u, 0u)
        row(6, null, 600u)
        val chosen = row(7, 700u, 600u)
        covers.remember(chosen.uri, chosen.stamp, CoverRecalled.KeptByOwner)
        assertTrue(extras.due().isEmpty())
        step = 800u
        assertEquals(setOf(small.uri, old.uri), extras.due().toSet())
        step = 500u
        assertTrue(extras.due().isEmpty())
    }

    @Test
    fun aLimitTurnedOnMakesTheSongsOverItDueWhileCoversAreImproved() {
        // SPEC-cover-steps 7: every song was done without a limit, as after the update.
        fun row(id: Int, side: UInt): IndexedSong {
            val cover = CoverInfo(side, side, "image/png")
            return coverDone(indexed(TestRows.complete(id).copy(cover = cover)))
        }
        val large = row(1, 3000u)
        row(3, 1200u)
        val chosen = row(4, 3000u)
        covers.remember(chosen.uri, chosen.stamp, CoverRecalled.KeptByOwner)
        assertTrue(extras.due().isEmpty())
        limit = 1200u
        assertEquals(listOf(large.uri), extras.due())
        // The app's own write is within the limit and remembered for it.
        val write = ExtrasFound.Write(null, front, null, emptyList())
        extras.written(song, large.stamp, after, write)
        assertEquals(DoneFor(600u, 1200u), covers.doneFor(song.uri, after))
        indexed(large.copy(stamp = after))
        assertTrue(extras.due().isEmpty())
    }

    @Test
    fun theAppsOwnWriteIsDoneForTheStepOfToday() {
        // CLAUDE.md "Triggers": the best cover there was may be below the step; the write that put
        // it in does not make the song due again, only a larger step does.
        step = 800u
        writtenPicture = Picture(700u, 700u, 4u)
        extras.written(song, stamp, after, ExtrasFound.Write(null, front, null, emptyList()))
        assertEquals(DoneFor(800u, null), covers.doneFor(song.uri, after))
        val cover = CoverInfo(700u, 700u, "image/png")
        indexed(TestRows.complete(1).copy(stamp = after, cover = cover))
        assertTrue(extras.due().isEmpty())
        step = 1000u
        assertEquals(listOf(song.uri), extras.due())
    }

    @Test
    fun aSongMissingATagIsDueUntilItWasSearched() {
        val row = coverDone(noYear(2))
        assertEquals(listOf(row.uri), extras.due())
        identities.remember(row.uri, row.stamp, Recalled.Found(identity))
        assertTrue(extras.due().isEmpty())
        identities.remember(row.uri, row.stamp, Recalled.Unsure("two songs"))
        assertTrue(extras.due().isEmpty())
    }

    @Test
    fun aSongNotFoundIsDueAgainAfterSevenDays() {
        val row = coverDone(noYear(2))
        identities.remember(row.uri, row.stamp, Recalled.NotFound(1u, 20_000 - 6))
        assertTrue(extras.due().isEmpty())
        identities.remember(row.uri, row.stamp, Recalled.NotFound(1u, 20_000 - 7))
        assertEquals(listOf(row.uri), extras.due())
    }

    @Test
    fun aSongWithoutACoverFoundIsDueAgainAfterThirtyDays() {
        val row = indexed(TestRows.complete(2).copy(cover = null))
        covers.remember(row.uri, row.stamp, CoverRecalled.NoneFound(1u, 20_000 - 29))
        assertTrue(extras.due().isEmpty())
        covers.remember(row.uri, row.stamp, CoverRecalled.NoneFound(1u, 20_000 - 30))
        assertEquals(listOf(row.uri), extras.due())
    }

    @Test
    fun aNewKeyMakesASongNotFoundDue() {
        val row = coverDone(noYear(2))
        identities.remember(row.uri, row.stamp, Recalled.NotFound(1u, 20_000))
        assertTrue(extras.due().isEmpty())
        identities.newChanceForNotFound()
        assertEquals(listOf(row.uri), extras.due())
    }

    @Test
    fun onlyTheItemsOnTheBarMakeASongDue() {
        noYear(2)
        bar = setOf(BarItem.SYNCED_LYRICS, BarItem.TITLE)
        assertTrue(extras.due().isEmpty())
        bar = setOf(BarItem.SYNCED_LYRICS)
        assertTrue(extras.due().isEmpty())
        bar = setOf(BarItem.YEAR)
        assertEquals(listOf(TestRows.uri(2)), extras.due())
    }

    @Test
    fun theAppsOwnWriteDoesNotMakeTheSongDue() {
        details = complete().copy(cover = null)
        searches += SearchResult.Answer(Choice.Match(identity))
        fronts["g"] = FrontResult.Found(front)
        extras.written(song, stamp, after, find() as ExtrasFound.Write)
        // The index read the file again after the write.
        indexed(TestRows.complete(1).copy(uri = song.uri, stamp = after))
        assertTrue(extras.due().isEmpty())
    }

    private fun downloaded() =
        details.copy(
            tags =
                details.tags.copy(title = "Band - Song (Official Video)", artist = "Band - Topic"),
        )

    @Test
    fun aSongIsSearchedByTheNamesItsWriteGivesIt() {
        bar = bar - BarItem.COVER
        details = downloaded()
        searches += SearchResult.Answer(Choice.Match(identity))
        extras.read(song, stamp, -1, NewNames("Song", null))?.find()
        assertEquals("Song" to "Band - Topic", searchedBy.single().let { it.title to it.artist })
        searches += SearchResult.Answer(Choice.Match(identity))
        identities.forget(song.uri)
        extras.read(song, stamp, -1, NewNames("Song", "Band"))?.find()
        assertEquals("Song" to "Band", searchedBy.last().let { it.title to it.artist })
    }

    @Test
    fun notRecognisedAndNoCoverFoundAreForgottenForANewName() {
        details = downloaded()
        for (recalled in listOf(Recalled.NotFound(1u, 20_000), Recalled.Unsure("two fit"))) {
            identities.remember(song.uri, stamp, recalled)
            covers.remember(song.uri, stamp, CoverRecalled.NoneFound(1u, 20_000))
            // The name stays: neither is asked again today.
            assertEquals("$recalled", ExtrasFound.Nothing, find())
            assertEquals("$recalled", 0, searched)
            fronts["g"] = FrontResult.Found(front)
            searches += SearchResult.Answer(Choice.Match(identity))
            val found = extras.read(song, stamp, -1, NewNames("Song", "Band"))?.find()
            assertEquals("$recalled", 1, searched)
            assertArrayEquals("$recalled", front, (found as ExtrasFound.Write).cover)
            searched = 0
            identities.forget(song.uri)
            covers.forget(song.uri)
        }
    }

    @Test
    fun anAskedGenreIsForgottenForANewNameAndOnlyThen() {
        details = downloaded()
        genres.remember(song.uri, stamp, genre = Field.asked(), mood = Field.found(listOf("Dark")))
        extras.read(song, stamp, -1, null)
        assertEquals(FieldState.Asked, genres.recall(song.uri, stamp).genre.state)
        extras.read(song, stamp, -1, NewNames("Song", "Band"))
        assertEquals(FieldState.NotYet, genres.recall(song.uri, stamp).genre.state)
        assertEquals(Field.found(listOf("Dark")), genres.recall(song.uri, stamp).mood)
    }

    @Test
    fun whatWasFoundBeforeStaysForANewName() {
        details = downloaded()
        identities.remember(song.uri, stamp, Recalled.Found(identity))
        covers.remember(song.uri, stamp, CoverRecalled.Done(null))
        val found = extras.read(song, stamp, -1, NewNames("Song", "Band"))?.find()
        assertEquals(0, searched)
        assertEquals(BasicTags(null, null, "LP", 1990u, 3u), (found as ExtrasFound.Write).basic)
        assertNull(found.cover)
        assertEquals(CoverRecalled.Done(null), covers.recall(song.uri, stamp))
    }

    // ---- recognised for its genre (SPEC-genre-mood 3, identify-16) ----

    @Test
    fun aSongThatMissesOnlyItsGenreIsRecognisedForIt() {
        details = complete().copy(genre = null)
        covers.remember(song.uri, stamp, CoverRecalled.Done(null))
        searches += SearchResult.Answer(Choice.Match(identity))
        // Nothing of it is written here: the identity is what the genre's lookup needs.
        assertEquals(ExtrasFound.Nothing, find())
        assertEquals(1, searched)
        assertEquals(Recalled.Found(identity), identities.recall(song.uri, stamp))
    }

    @Test
    fun aTopCategoryAloneIsNoGenre() {
        details = complete().copy(genre = "Electronic")
        covers.remember(song.uri, stamp, CoverRecalled.Done(null))
        searches += SearchResult.Answer(Choice.Match(identity))
        assertEquals(ExtrasFound.Nothing, find())
        assertEquals(1, searched)
    }

    @Test
    fun aSongWithAPreciseGenreIsNotRecognisedForIt() {
        details = complete().copy(genre = "Electronic; Hardstyle")
        covers.remember(song.uri, stamp, CoverRecalled.Done(null))
        assertNull(extras.read(song, stamp, -1))
    }

    @Test
    fun withSubgenreOffTheBarNoSongIsRecognisedForItsGenre() {
        details = complete().copy(genre = null)
        covers.remember(song.uri, stamp, CoverRecalled.Done(null))
        bar = bar - BarItem.SUBGENRE
        assertNull(extras.read(song, stamp, -1))
    }

    @Test
    fun whileTheJobCannotFillTheGenreNoSongIsRecognisedForIt() {
        // Until the genre is wired into the job (pipeline-23) the search would be for nothing.
        fillable = fillable - BarItem.SUBGENRE
        details = complete().copy(genre = null)
        covers.remember(song.uri, stamp, CoverRecalled.Done(null))
        assertNull(extras.read(song, stamp, -1))
        coverDone(indexed(TestRows.complete(2).copy(genre = null)))
        assertTrue(extras.due().isEmpty())
        bar = setOf(BarItem.SUBGENRE)
        assertTrue(!extras.wanted())
    }

    @Test
    fun aSongRecognisedForItsGenreIsNotAskedAboutAgain() {
        details = complete().copy(genre = null)
        covers.remember(song.uri, stamp, CoverRecalled.Done(null))
        searches += SearchResult.Answer(Choice.Match(identity))
        find()
        assertNull(extras.read(song, stamp, -1))
        assertEquals(1, searched)
    }

    @Test
    fun subgenreAloneOnTheBarIsWorkForTheStep() {
        bar = setOf(BarItem.SUBGENRE)
        assertTrue(extras.wanted())
        bar = setOf(BarItem.MOOD, BarItem.BPM)
        assertTrue(!extras.wanted())
    }

    @Test
    fun aDoneSongWithoutAGenreIsDueUntilItWasSearched() {
        val row = coverDone(indexed(TestRows.complete(2).copy(genre = "Rock")))
        assertEquals(listOf(row.uri), extras.due())
        identities.remember(row.uri, row.stamp, Recalled.Found(identity))
        assertTrue(extras.due().isEmpty())
    }

    @Test
    fun aDoneSongWithoutAGenreIsNotDueWhileSubgenreIsOffTheBar() {
        coverDone(indexed(TestRows.complete(2).copy(genre = null)))
        bar = bar - BarItem.SUBGENRE
        assertTrue(extras.due().isEmpty())
        bar = setOf(BarItem.SUBGENRE)
        assertEquals(listOf(TestRows.uri(2)), extras.due())
    }

    @Test
    fun aGenreTheAppWroteDoesNotMakeTheSongDue() {
        // Who changes the field: the job's and the service's write, the owner, another app. With a
        // precise genre in it the song is not due, whoever wrote it.
        val row = coverDone(indexed(TestRows.complete(2).copy(genre = null)))
        assertEquals(listOf(row.uri), extras.due())
        index[row.uri] = row.copy(genre = "Hardstyle", stamp = after)
        covers.remember(row.uri, after, CoverRecalled.Done(null))
        assertTrue(extras.due().isEmpty())
    }

    private val withDisc =
        identity.copy(
            release = Release("x", "g", "LP", 1990u, 3u, albumArtist = "VA", discNumber = 2u),
            knowsDiscs = true,
        )
    private val both = setOf(BarItem.ALBUM_ARTIST, BarItem.DISC_NUMBER)

    private fun hasNeither(row: IndexedSong = TestRows.bare(1)) {
        index[song.uri] = row.copy(uri = song.uri, stamp = stamp, title = "Song", artist = "Band")
    }

    @Test
    fun theAlbumArtistAndTheDiscComeWithTheReleaseWhenTheyAreOnTheBar() {
        bar = both
        searches += SearchResult.Answer(Choice.Match(withDisc))
        assertEquals(
            BasicTags(null, null, null, null, null, "VA", 2u),
            (find() as ExtrasFound.Write).basic,
        )
        // Off the bar, as they are at first, they are not filled.
        bar = setOf(BarItem.ALBUM, BarItem.DISC_NUMBER)
        assertEquals(
            BasicTags(null, null, "LP", null, null, null, 2u),
            (find() as ExtrasFound.Write).basic,
        )
        assertEquals(1, searched)
    }

    @Test
    fun theAlbumsOtherSongsAreFoundByTheAlbumArtistTheWriteGivesTheSong() {
        bar = both + BarItem.COVER
        details = details("LP", 1990u, 3u)
        val same = TestRows.complete(2).copy(album = "LP", albumArtist = "VA", artist = "Other")
        index[same.uri] = same
        fronts["g"] = FrontResult.Found(front)
        searches += SearchResult.Answer(Choice.Match(withDisc))
        val found = find() as ExtrasFound.Write
        assertEquals("VA", found.basic?.albumArtist)
        assertEquals(listOf(same.uri), found.album)
    }

    @Test
    fun aSongRecognisedBeforeTheSwitchIsDueOnceTheItemIsOnTheBarAndNotAfterTheWrite() {
        hasNeither()
        bar = setOf(BarItem.TITLE)
        identities.remember(song.uri, stamp, Recalled.Found(withDisc))
        assertEquals(emptyList<Uri>(), extras.due())
        bar = both
        assertEquals(listOf(song.uri), extras.due())
        assertEquals("VA", (find() as ExtrasFound.Write).basic?.albumArtist)
        assertEquals(0, searched)
        // The app's own write: the memory goes along, the row has the two, nothing starts.
        extras.written(song, stamp, after, null)
        index[song.uri] =
            index.getValue(song.uri).copy(stamp = after, albumArtist = "VA", discNumber = 2u)
        assertEquals(emptyList<Uri>(), extras.due())
    }

    @Test
    fun aSongRecognisedByAnOlderReleaseOfTheAppIsSearchedOnceForTheTwo() {
        hasNeither()
        bar = both
        identities.remember(song.uri, stamp, Recalled.Found(identity))
        assertEquals(listOf(song.uri), extras.due())
        searches += SearchResult.Answer(Choice.Match(withDisc))
        assertEquals(2u, (find() as ExtrasFound.Write).basic?.discNumber)
        // An answer that has neither ends it: the song is not due for ever.
        identities.remember(song.uri, stamp, Recalled.Found(identity))
        searches += SearchResult.Answer(Choice.NotFound)
        assertEquals(ExtrasFound.Nothing, find())
        assertEquals(emptyList<Uri>(), extras.due())
        assertEquals(2, searched)
    }

    @Test
    fun withoutAnAnswerForTheTwoTheOldReleaseStillFillsTheRestAndTheSongStaysDue() {
        hasNeither()
        bar = both + BarItem.ALBUM
        identities.remember(song.uri, stamp, Recalled.Found(identity))
        searches += SearchResult.TryLater("HTTP 503")
        val found = find() as ExtrasFound.Write
        assertEquals("LP", found.basic?.album)
        assertEquals("HTTP 503", found.later)
        assertEquals(listOf(song.uri), extras.due())
    }

    @Test
    fun aFieldThatCannotBeReadIsNotWrittenAndDoesNotKeepTheSongDue() {
        hasNeither()
        bar = both
        emptyFields = listOf(BarItem.ALBUM_ARTIST)
        identities.remember(song.uri, stamp, Recalled.Found(withDisc))
        assertEquals(
            BasicTags(null, null, null, null, null, "VA", null),
            (find() as ExtrasFound.Write).basic,
        )
        index[song.uri] = index.getValue(song.uri).copy(albumArtist = "VA")
        assertEquals(emptyList<Uri>(), extras.due())
    }

    @Test
    fun aSongTheJobLeavesAloneIsNotDueForTheTwo() {
        hasNeither()
        bar = both
        leftAlone = true
        for (recalled in listOf(identity, withDisc)) {
            identities.remember(song.uri, stamp, Recalled.Found(recalled))
            assertEquals(emptyList<Uri>(), extras.due())
        }
    }

    @Test
    fun theViewIsToldOfTheTagsAndTheCoverBeforeAndAfterTheLookups() {
        searches += SearchResult.Answer(Choice.Match(identity))
        fronts["g"] = FrontResult.Found(front)
        var pending: PendingExtras? = null
        val planned = atWork.during(song) { pending = extras.read(song, stamp, -1) }
        assertEquals(
            mapOf(WorkStep.TAGS to StepState.PLANNED, WorkStep.COVER to StepState.PLANNED),
            planned,
        )
        assertEquals(
            mapOf(WorkStep.TAGS to StepState.FOUND, WorkStep.COVER to StepState.FOUND),
            atWork.during(song) { pending?.find() },
        )
    }

    @Test
    fun theViewIsToldWhichServiceDidNotAnswer() {
        searches += SearchResult.Answer(Choice.Match(identity))
        fronts["g"] = FrontResult.TryLater("Cover Art Archive: HTTP 503")
        assertEquals(
            mapOf(WorkStep.TAGS to StepState.FOUND, WorkStep.COVER to StepState.LATER),
            atWork.during(song) { find() },
        )
    }

    @Test
    fun aSongThatWaitsForANetworkSaysSoForBoth() {
        searches += SearchResult.TryLater("MusicBrainz: ${ServiceBreaker.WAITS_FOR_NETWORK}")
        assertEquals(
            mapOf(WorkStep.TAGS to StepState.NO_NETWORK, WorkStep.COVER to StepState.NO_NETWORK),
            atWork.during(song) { find() },
        )
    }

    @Test
    fun aCompleteSongHasNoStepOfTagsOrCover() {
        details = complete()
        covers.remember(song.uri, stamp, CoverRecalled.Done(null))
        assertEquals(emptyMap<WorkStep, StepState>(), atWork.during(song) { find() })
    }
}
